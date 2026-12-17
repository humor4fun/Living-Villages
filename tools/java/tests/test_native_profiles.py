"""Bounded offline fixtures. No resolver, Gradle, Java or server invocation."""
import copy
import importlib.util
import json
import os
import shutil
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location('profile', Path(__file__).parents[1] / 'native-profile.py')
p = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(p)


class Profiles(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='lv-profile-fixture-')
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.source = self.root / 'source'
        self.source.mkdir()
        files = {
            'java/src/gametest/resources/fabric.mod.json': json.dumps({'entrypoints': {'fabric-gametest': ['example.Tests']}}),
            'java/src/gametest/java/example/Tests.java': 'package example; public class Tests implements FabricGameTest { @GameTest public void realCase(TestContext ctx) {} }',
            'java/src/test/java/example/Unit.java': 'package example; class Unit { @Test void works() {} }',
            'tools/java/gradle.sh': 'DO NOT EXECUTE\n',
        }
        for name, text in files.items():
            dest = self.source / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(text)
        def git(*args):
            return subprocess.check_output(['git', '-C', str(self.source), *args], stderr=subprocess.DEVNULL, text=True).strip()
        git('init', '-q')
        git('add', '.')
        git('-c', 'user.email=fixture@example.invalid', '-c', 'user.name=Fixture', 'commit', '-qm', 'fixture')
        self.base = git('rev-parse', 'HEAD')
        self.runtime = self.root / 'runtime'
        for name in ('jdk/bin/java', 'gradle/bin/gradle', 'commands/bash', 'commands/node', 'commands/python3', 'provider.jar'):
            path = self.runtime / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text('fixture-only: never execute ' + name)
        (self.runtime / 'provider.jar').chmod(0o444)
        self.guard = self.root / 'guard.json'
        inventory = [p.inputs.observe(path, {'kind': 'file'}) for path in [self.runtime, *sorted(self.runtime.rglob('*'))]]
        self.guard.write_text(json.dumps({'version': 1, 'roots': [str(self.runtime)], 'files': [], 'inventory': inventory}))
        self.config = {
            'version': 1, 'source': str(self.source), 'base': self.base,
            'paths': {name: str(self.root / 'one' / name) for name in p.MUTABLE},
            'guards': [{'manifest': str(self.guard), 'sha256': p.runner.digest(self.guard)}],
            'commands': {name: str(self.runtime / 'commands' / name) for name in ('bash', 'node', 'python3')},
            'jdk': str(self.runtime / 'jdk'), 'gradle': str(self.runtime / 'gradle/bin/gradle'),
            'seeds': [{'input': str(self.runtime / 'provider.jar'), 'destination': 'caches/modules/provider.jar'}],
            'limits': {'timeout': 1, 'cleanup_timeout': 1, 'per_stream_limit_bytes': 4096, 'total_limit_bytes': 8192},
        }

    def prepare(self, config=None, name='one'):
        config = config or self.config
        path = self.root / (name + '.config.json')
        path.write_text(json.dumps(config))
        plan_path = self.root / (name + '.plan.json')
        with patch.object(p.observe, 'observe', side_effect=AssertionError('implicit execution')):
            plan = p.prepare(str(path), p.runner.digest(path), plan_path)
        return plan, plan_path

    def test_separate_profiles_copy_regular_bytes_without_execution(self):
        one, _ = self.prepare()
        config = copy.deepcopy(self.config)
        config['paths'] = {name: str(self.root / 'two' / name) for name in p.MUTABLE}
        two, _ = self.prepare(config, 'two')
        p.verify(one)
        p.verify(two)
        a = Path(self.config['paths']['gradle_home']) / 'caches/modules/provider.jar'
        b = Path(config['paths']['gradle_home']) / 'caches/modules/provider.jar'
        self.assertEqual(a.read_bytes(), b.read_bytes())
        self.assertEqual(a.stat().st_nlink, 1)
        self.assertNotEqual(a.stat().st_ino, b.stat().st_ino)
        self.assertNotEqual(a.stat().st_ino, (self.runtime / 'provider.jar').stat().st_ino)
        a.write_text('private mutation')
        self.assertNotEqual(a.read_bytes(), b.read_bytes())
        self.assertIn('--offline', one['argv'])
        self.assertEqual(one['argv'][-1], 'check')
        self.assertEqual(set(one['environment']), {'HOME', 'JAVA_HOME', 'GRADLE_USER_HOME', 'TMPDIR', 'PATH', 'LANG', 'LV_NATIVE_PROJECT', 'LV_NATIVE_GRADLE'})
        self.assertEqual(len(one['required_cases']['cases']), 2)
        self.assertNotEqual(one['environment']['PATH'], two['environment']['PATH'])

    def test_entrypoint_explicit_project_and_gradle_with_inert_fixture(self):
        project = self.root / 'entrypoint-project'
        (project / 'java').mkdir(parents=True)
        fake = self.root / 'inert-gradle'
        fake.write_text('printf "%s\\n" "$PWD" "$GRADLE_USER_HOME" "$@"\n')
        env = {**os.environ, 'LV_NATIVE_PROJECT': str(project), 'LV_NATIVE_GRADLE': str(fake),
               'JAVA_HOME': str(self.runtime / 'jdk'), 'GRADLE_USER_HOME': str(self.root / 'private-cache')}
        result = subprocess.run([shutil.which('bash'), str(Path(__file__).parents[1] / 'gradle.sh'), 'fixture-task', 'argument with spaces'],
                                env=env, text=True, capture_output=True, timeout=3, check=True)
        self.assertEqual(result.stdout.splitlines(), [str(project / 'java'), str(self.root / 'private-cache'), 'fixture-task', 'argument with spaces'])

    def test_changed_config_rejected(self):
        plan, _ = self.prepare()
        Path(plan['config']).write_text('{}')
        with self.assertRaisesRegex(ValueError, 'changed pinned JSON'):
            p.verify(plan)

    def test_changed_execution_config_rejected(self):
        plan, _ = self.prepare()
        plan['environment']['JAVA_TOOL_OPTIONS'] = '-javaagent:unbound'
        with self.assertRaisesRegex(ValueError, 'execution configuration'):
            p.verify(plan)

    def test_changed_runtime_and_corrupt_guard(self):
        (self.runtime / 'commands/node').write_text('corrupt')
        with self.assertRaisesRegex(ValueError, 'payload changed'):
            self.prepare()
        self.assertFalse(Path(self.config['paths']['project']).exists())
        self.guard.write_text('{}')
        with self.assertRaisesRegex(ValueError, 'hash mismatch'):
            self.prepare()

    def test_missing_provider(self):
        (self.runtime / 'provider.jar').unlink()
        with self.assertRaisesRegex(ValueError, 'missing/extra'):
            self.prepare()

    def test_mutable_outputs_cannot_overlap(self):
        for bad in (self.config['paths']['world'], str(Path(self.config['paths']['world']) / 'nested')):
            config = copy.deepcopy(self.config)
            config['paths']['temp'] = bad
            with self.assertRaisesRegex(ValueError, 'collision'):
                self.prepare(config)

    def test_aliases_and_source_overlap(self):
        for bad in (str(self.root / 'one/../world'), str(self.source / 'out')):
            config = copy.deepcopy(self.config)
            config['paths']['world'] = bad
            with self.assertRaises(ValueError):
                self.prepare(config)
        alias = self.root / 'alias'
        alias.symlink_to(self.root, target_is_directory=True)
        self.config['paths']['world'] = str(alias / 'world')
        with self.assertRaisesRegex(ValueError, 'symlink ancestor'):
            self.prepare()

    def test_outputs_cannot_overlap_provider_or_config(self):
        self.config['paths']['temp'] = str(self.runtime / 'new-temp')
        with self.assertRaisesRegex(ValueError, 'pinned input'):
            self.prepare()
        self.config['paths']['temp'] = str(self.root / 'one.config.json')
        with self.assertRaises(ValueError):
            self.prepare()

    def test_existing_output_or_plan_never_reused(self):
        _, path = self.prepare()
        original = path.read_bytes()
        with self.assertRaisesRegex(ValueError, 'plan already exists'):
            self.prepare()
        self.assertEqual(path.read_bytes(), original)
        path.unlink()
        with self.assertRaisesRegex(ValueError, 'must all be new'):
            self.prepare()

    def test_seed_traversal_undeclared_and_writable_provider(self):
        for dest in ('../escape', '/tmp/escape', 'init.d/injection.gradle', 'caches/../init.d/foo'):
            config = copy.deepcopy(self.config)
            config['seeds'][0]['destination'] = dest
            with self.assertRaises(ValueError):
                self.prepare(config)
        self.config['commands']['unbound'] = str(self.root / 'missing')
        with self.assertRaisesRegex(ValueError, 'undeclared runtime'):
            self.prepare()
        del self.config['commands']['unbound']
        (self.runtime / 'provider.jar').chmod(0o644)
        with self.assertRaisesRegex(ValueError, 'read-only raw'):
            self.prepare()

    def test_project_or_command_changed(self):
        plan, _ = self.prepare()
        (Path(self.config['paths']['project']) / 'tools/java/gradle.sh').write_text('changed')
        with self.assertRaisesRegex(ValueError, 'project source changed'):
            p.verify(plan)

    def test_command_alias_extra_or_changed(self):
        plan, _ = self.prepare()
        binary = Path(self.config['paths']['bin']) / 'node'
        binary.unlink()
        binary.symlink_to('/unbound')
        with self.assertRaisesRegex(ValueError, 'command alias changed'):
            p.verify(plan)

    def test_extra_mutable_input_rejected_before_native_execution(self):
        plan, path = self.prepare()
        (Path(self.config['paths']['gradle_home']) / 'init.gradle').write_text('unbound injected code')
        with patch.object(p.observe, 'observe', side_effect=AssertionError('must not run')):
            with self.assertRaisesRegex(ValueError, 'profile changed since preparation'):
                p.execute(path, p.runner.digest(path), 'offline fixture only')

    def test_hard_linked_mutable_file_and_symlink_rejected(self):
        plan, _ = self.prepare()
        root = Path(self.config['paths']['temp'])
        file = root / 'one'
        file.write_text('private')
        (root / 'two').hardlink_to(file)
        with self.assertRaisesRegex(ValueError, 'hard-linked mutable'):
            p.mutable_inventory({name: Path(value) for name, value in self.config['paths'].items()})
        (root / 'two').unlink()
        (root / 'escape').symlink_to(self.runtime, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, 'unsupported mutable'):
            p.mutable_inventory({name: Path(value) for name, value in self.config['paths'].items()})

    def test_source_and_case_identity_drift(self):
        plan, _ = self.prepare()
        plan['required_cases']['cases'][0]['name'] = 'invented'
        with self.assertRaisesRegex(ValueError, 'required inventory changed'):
            p.verify(plan)
        (self.source / 'tools/java/gradle.sh').write_text('dirty')
        with self.assertRaisesRegex(ValueError, 'committed and clean'):
            p.verify(plan)

    def test_plan_hash_and_admission_fail_before_execution(self):
        plan, path = self.prepare()
        with self.assertRaisesRegex(ValueError, 'admission'):
            p.execute(path, p.runner.digest(path), '')
        with self.assertRaisesRegex(ValueError, 'changed pinned JSON'):
            p.execute(path, '0' * 64, 'fixture is not a real grant')


if __name__ == '__main__':
    unittest.main()
