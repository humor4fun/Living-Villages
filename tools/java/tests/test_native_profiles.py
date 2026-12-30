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

    def add_readonly_alias(self, *, pin_target=True, relative=False):
        target = self.root / 'referents' / 'data'
        target.parent.mkdir()
        target.write_text('pinned read-only host data')
        target.chmod(0o444)
        alias = self.root / 'aliases' / 'host-data'
        alias.parent.mkdir()
        alias.symlink_to('../referents/data' if relative else str(target))
        manifest = json.loads(self.guard.read_text())
        manifest['files'].append(str(alias))
        manifest['inventory'].append(p.inputs.observe(alias, {'kind': 'file'}))
        if pin_target:
            manifest['files'].append(str(target))
            manifest['inventory'].append(p.inputs.observe(target, {'kind': 'file'}))
        self.save_guard(manifest)
        return alias, target

    def save_guard(self, manifest):
        self.guard.write_text(json.dumps(manifest))
        self.config['guards'][0]['sha256'] = p.runner.digest(self.guard)

    def assert_not_materialized(self):
        self.assertTrue(all(not Path(path).exists() for path in self.config['paths'].values()))
        self.assertFalse((self.root / 'one.plan.json').exists())

    def test_typed_role_caps_and_report_runtime_contract(self):
        self.config['jvm_caps'] = dict(launcher=96, driver=192, unit=256, server=384)
        for path in [*self.config['commands'].values(), self.config['jdk'] + '/bin/java']:
            Path(path).chmod(0o700)
        plan, _ = self.prepare()
        p.verify(plan)
        self.assertIn('-Xmx96m', plan['environment']['JAVA_OPTS'])
        self.assertIn('-Duser.home=' + self.config['paths']['home'], plan['environment']['JAVA_OPTS'])
        self.assertEqual(plan['environment']['JAVA_TOOL_OPTIONS'],
                         '-Duser.home=' + self.config['paths']['home'] + ' -Djava.io.tmpdir=' + self.config['paths']['temp'])
        self.assertEqual(plan['jvm_contract']['requested_startup_environment'],
                         {'JAVA_TOOL_OPTIONS': plan['environment']['JAVA_TOOL_OPTIONS']})
        self.assertIn('-PlvUnitMaxHeapMiB=256', plan['argv'])
        self.assertIn('-PlvServerMaxHeapMiB=384', plan['argv'])
        self.assertIn('UNPROVEN', plan['jvm_contract']['driver_user_home'])
        plan['jvm_contract']['approved_jdk'] = str(self.root / 'foreign-jdk')
        with self.assertRaisesRegex(ValueError, 'JVM report/runtime'):
            p.verify(plan)

    def test_typed_startup_properties_cannot_be_removed_changed_or_injected(self):
        self.config['jvm_caps'] = dict(launcher=96, driver=192, unit=256, server=384)
        for path in [*self.config['commands'].values(), self.config['jdk'] + '/bin/java']:
            Path(path).chmod(0o700)
        plan, _ = self.prepare()
        for value in (None, '-Duser.home=/foreign',
                      plan['environment']['JAVA_TOOL_OPTIONS'] + ' -javaagent:unbound'):
            with self.subTest(value=value):
                broken = copy.deepcopy(plan)
                if value is None:
                    broken['environment'].pop('JAVA_TOOL_OPTIONS')
                else:
                    broken['environment']['JAVA_TOOL_OPTIONS'] = value
                with self.assertRaisesRegex(ValueError, 'execution configuration'):
                    p.verify(broken)

    def test_capless_legacy_profile_has_no_derived_jvm_startup_environment(self):
        plan, _ = self.prepare()
        p.verify(plan)
        self.assertNotIn('JAVA_OPTS', plan['environment'])
        self.assertNotIn('JAVA_TOOL_OPTIONS', plan['environment'])
        self.assertNotIn('jvm_contract', plan)

    def test_declared_file_leaf_alias_and_pinned_target_prepare(self):
        alias, target = self.add_readonly_alias(relative=True)
        before = (os.readlink(alias), target.read_bytes(), target.stat().st_mode)
        plan, _ = self.prepare()
        p.verify(plan)
        self.assertEqual(before, (os.readlink(alias), target.read_bytes(), target.stat().st_mode))
        self.assertEqual(target.stat().st_mode & 0o222, 0)

    def test_alias_target_may_be_separately_pinned_in_another_guard(self):
        alias, target = self.add_readonly_alias(pin_target=False)
        second = self.root / 'target-guard.json'
        second.write_text(json.dumps({'version': 1, 'roots': [], 'files': [str(target)],
            'inventory': [p.inputs.observe(target, {'kind': 'file'})]}))
        self.config['guards'].append({'manifest': str(second), 'sha256': p.runner.digest(second)})
        plan, _ = self.prepare()
        p.verify(plan)

    def test_unpinned_link_target_rejected_before_materialization(self):
        self.add_readonly_alias(pin_target=False)
        with self.assertRaisesRegex(ValueError, 'undeclared input link target'):
            self.prepare()
        self.assert_not_materialized()

    def test_missing_pinned_link_target_rejected(self):
        _, target = self.add_readonly_alias()
        target.unlink()
        with self.assertRaises((ValueError, OSError)):
            self.prepare()
        self.assert_not_materialized()

    def test_changed_pinned_target_rejected(self):
        _, target = self.add_readonly_alias()
        target.chmod(0o644)
        target.write_text('changed target bytes')
        with self.assertRaisesRegex(ValueError, 'payload changed'):
            self.prepare()
        self.assert_not_materialized()

    def test_retargeted_declared_link_rejected(self):
        alias, target = self.add_readonly_alias()
        other = target.with_name('different')
        other.write_bytes(target.read_bytes())
        alias.unlink()
        alias.symlink_to(other)
        with self.assertRaisesRegex(ValueError, 'payload changed'):
            self.prepare()
        self.assert_not_materialized()

    def test_undeclared_intermediate_leaf_alias_not_silently_resolved(self):
        alias, target = self.add_readonly_alias()
        intermediate = self.root / 'unrecognized-alias'
        intermediate.symlink_to(target)
        alias.unlink()
        alias.symlink_to(intermediate)
        manifest = json.loads(self.guard.read_text())
        for row in manifest['inventory']:
            if row['path'] == str(alias):
                row['target'] = str(intermediate)
        self.save_guard(manifest)  # Approved outer link text alone cannot bind another alias.
        with self.assertRaisesRegex(ValueError, 'undeclared input link target'):
            self.prepare()
        self.assert_not_materialized()

    def test_dangling_declared_link_without_referent_row_rejected(self):
        _, target = self.add_readonly_alias(pin_target=False)
        target.unlink()
        with self.assertRaisesRegex(ValueError, 'undeclared input link target'):
            self.prepare()
        self.assert_not_materialized()

    def test_declared_dotdot_target_cannot_hide_linked_or_missing_parent(self):
        alias, target = self.add_readonly_alias()
        hop = self.root / 'linked-hop'
        elsewhere = self.root / 'elsewhere'
        elsewhere.mkdir()
        hop.symlink_to(elsewhere, target_is_directory=True)
        for parent, error in ((hop, 'symlink ancestor'), (self.root / 'missing-hop', 'missing input link target parent')):
            alias.unlink()
            alias.symlink_to(str(parent) + '/../referents/data')
            manifest = json.loads(self.guard.read_text())
            for row in manifest['inventory']:
                if row['path'] == str(alias):
                    row['target'] = os.readlink(alias)
            self.save_guard(manifest)
            with self.subTest(parent=parent):
                with self.assertRaisesRegex(ValueError, error):
                    self.prepare()
                self.assert_not_materialized()

    def test_declared_link_cycle_rejected(self):
        alias, target = self.add_readonly_alias(pin_target=False)
        target.unlink()
        target.symlink_to(alias)
        manifest = json.loads(self.guard.read_text())
        manifest['files'].append(str(target))
        manifest['inventory'].append(p.inputs.observe(target, {'kind': 'file'}))
        self.save_guard(manifest)
        with self.assertRaisesRegex(ValueError, 'input link cycle'):
            self.prepare()
        self.assert_not_materialized()

    def test_declared_directory_alias_requires_complete_referent_inventory(self):
        alias, target = self.add_readonly_alias(pin_target=False)
        target.unlink()
        target.mkdir()
        (target / 'child').write_text('inventoried directory data')
        manifest = json.loads(self.guard.read_text())
        manifest['roots'].append(str(target))
        manifest['inventory'].extend(p.inputs.observe(path, {'kind': 'file'}) for path in (target, target / 'child'))
        self.save_guard(manifest)
        plan, _ = self.prepare()
        p.verify(plan)
        (target / 'extra').write_text('undeclared directory data')
        with self.assertRaisesRegex(ValueError, 'missing/extra inventory'):
            p.verify(plan)

    def test_declared_alias_cannot_replace_regular_raw_seed(self):
        alias, _ = self.add_readonly_alias()
        self.config['seeds'][0]['input'] = str(alias)
        with self.assertRaisesRegex(ValueError, 'symlink path'):
            self.prepare()
        self.assert_not_materialized()

    def test_prepared_alias_or_target_drift_is_rechecked(self):
        alias, target = self.add_readonly_alias()
        plan, _ = self.prepare()
        target.chmod(0o644)
        original = target.read_bytes()
        target.write_text('changed after preparation')
        with self.assertRaisesRegex(ValueError, 'payload changed'):
            p.verify(plan)
        target.write_bytes(original)
        alias.unlink()
        alias.symlink_to(target.with_name('unrecognized'))
        with self.assertRaisesRegex(ValueError, 'payload changed'):
            p.verify(plan)

    def test_plan_collision_with_lexical_alias_and_resolved_target(self):
        alias, target = self.add_readonly_alias()
        config_path = self.root / 'collision.config.json'
        config_path.write_text(json.dumps(self.config))
        for output in (alias.parent, target, target.parent):
            with self.subTest(output=output):
                with self.assertRaisesRegex(ValueError, 'plan overlaps pinned input'):
                    p.prepare(str(config_path), p.runner.digest(config_path), output)
                self.assert_not_materialized()

    def test_mutable_collision_with_alias_and_resolved_target(self):
        alias, target = self.add_readonly_alias()
        for value in (alias.parent, target, target.parent):
            config = copy.deepcopy(self.config)
            config['paths']['temp'] = str(value)
            with self.subTest(value=value):
                with self.assertRaisesRegex(ValueError, 'output overlaps pinned input'):
                    self.prepare(config)
                self.assert_not_materialized()

    def test_source_config_output_and_parent_links_still_rejected(self):
        self.add_readonly_alias()
        source_alias = self.root / 'source-alias'
        source_alias.symlink_to(self.source, target_is_directory=True)
        config = copy.deepcopy(self.config)
        config['source'] = str(source_alias)
        with self.assertRaisesRegex(ValueError, 'symlink path'):
            self.prepare(config)
        config_path = self.root / 'real.config.json'
        config_path.write_text(json.dumps(self.config))
        config_alias = self.root / 'config-alias.json'
        config_alias.symlink_to(config_path)
        with self.assertRaisesRegex(ValueError, 'symlink path'):
            p.prepare(str(config_alias), p.runner.digest(config_path), self.root / 'out.json')
        output_alias = self.root / 'output-alias'
        output_alias.symlink_to(self.root / 'absent-output')
        with self.assertRaisesRegex(ValueError, 'symlink path'):
            p.prepare(str(config_path), p.runner.digest(config_path), output_alias)
        config['source'] = str(self.source)
        config['paths']['world'] = str(output_alias)
        with self.assertRaisesRegex(ValueError, 'symlink path'):
            self.prepare(config)
        parent_alias = self.root / 'parent-alias'
        parent_alias.symlink_to(self.root, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, 'symlink ancestor'):
            p.prepare(str(config_path), p.runner.digest(config_path), parent_alias / 'new.json')
        # Even an inventoried link may not introduce an undeclared linked parent.
        guard = json.loads(self.guard.read_text())
        link = next(row for row in guard['inventory'] if row['kind'] == 'symlink')
        alias = Path(link['path'])
        alias.unlink()
        alias.symlink_to(parent_alias / 'referents/data')
        link['target'] = str(parent_alias / 'referents/data')
        self.save_guard(guard)
        with self.assertRaisesRegex(ValueError, 'symlink ancestor'):
            self.prepare()
        self.assert_not_materialized()

    def test_missing_plan_parent_cli_rejects_before_any_profile_mutation(self):
        config = self.root / 'first-copy.config.json'
        config.write_text(json.dumps(self.config))
        parent = self.root / 'absent-evidence'
        result = subprocess.run([p.sys.executable, '-B', str(Path(p.__file__)), 'prepare',
                                 '--config', str(config), '--config-sha256', p.runner.digest(config),
                                 '--plan', str(parent / 'np.json')],
                                text=True, capture_output=True, timeout=5)
        self.assertEqual(result.returncode, 1)
        self.assertIn('plan parent must be a pre-existing directory', result.stderr)
        self.assertNotIn('Traceback', result.stderr)
        self.assertFalse(parent.exists())
        self.assertFalse((self.root / 'one').exists())
        self.assert_not_materialized()

    def test_existing_private_plan_parent_succeeds_without_extra_outputs(self):
        config = self.root / 'first-copy.config.json'
        config.write_text(json.dumps(self.config))
        parent = self.root / 'approved-evidence'
        parent.mkdir(mode=0o700)
        output = parent / 'np.json'
        plan = p.prepare(str(config), p.runner.digest(config), output)
        self.assertEqual(list(parent.iterdir()), [output])
        self.assertEqual(parent.stat().st_mode & 0o777, 0o700)
        p.verify(plan)

    def test_preexisting_plan_rejected_before_profile_reservation(self):
        config = self.root / 'first-copy.config.json'
        config.write_text(json.dumps(self.config))
        output = self.root / 'already-sealed.json'
        output.write_bytes(b'preserve existing plan exactly')
        with self.assertRaisesRegex(ValueError, 'plan already exists'):
            p.prepare(str(config), p.runner.digest(config), output)
        self.assertEqual(output.read_bytes(), b'preserve existing plan exactly')
        self.assertFalse((self.root / 'one').exists())
        self.assert_not_materialized()

    def test_regular_file_plan_parent_rejected_before_reservation(self):
        config = self.root / 'first-copy.config.json'
        config.write_text(json.dumps(self.config))
        parent = self.root / 'not-a-directory'
        parent.write_bytes(b'preserve parent file')
        with self.assertRaisesRegex(ValueError, 'plan parent must be a pre-existing directory'):
            p.prepare(str(config), p.runner.digest(config), parent / 'np.json')
        self.assertEqual(parent.read_bytes(), b'preserve parent file')
        self.assert_not_materialized()

    def test_nonprivate_or_nonwritable_plan_parent_rejected_without_chmod(self):
        config = self.root / 'first-copy.config.json'
        config.write_text(json.dumps(self.config))
        parent = self.root / 'unapproved-evidence'
        parent.mkdir(mode=0o700)
        for mode in (0o755, 0o770, 0o777, 0o500):
            parent.chmod(mode)
            with self.subTest(mode=oct(mode)):
                with self.assertRaisesRegex(ValueError, 'plan parent must have mode 0700'):
                    p.prepare(str(config), p.runner.digest(config), parent / 'np.json')
                self.assertEqual(parent.stat().st_mode & 0o777, mode)
                self.assertEqual(list(parent.iterdir()), [])
                self.assert_not_materialized()
        parent.chmod(0o700)

    def test_overlong_plan_name_rejected_before_profile_mutation(self):
        config = self.root / 'first-copy.config.json'
        config.write_text(json.dumps(self.config))
        maximum = os.pathconf(self.root, 'PC_NAME_MAX')
        self.assertGreater(maximum, 0)
        with self.assertRaisesRegex(ValueError, 'plan filename exceeds parent name limit'):
            p.prepare(str(config), p.runner.digest(config), self.root / ('x' * (maximum + 1)))
        self.assertFalse((self.root / 'one').exists())
        self.assert_not_materialized()

    def test_foreign_owned_plan_parent_is_rejected_without_mutation(self):
        config = self.root / 'first-copy.config.json'
        config.write_text(json.dumps(self.config))
        parent = self.root / 'foreign-evidence'
        parent.mkdir(mode=0o700)
        # Model a different invoking UID without chown or needing privilege.
        with patch.object(p.os, 'geteuid', return_value=parent.stat().st_uid + 1):
            with self.assertRaisesRegex(ValueError, 'plan parent must be owned by the invoking user'):
                p.prepare(str(config), p.runner.digest(config), parent / 'np.json')
        self.assertEqual(list(parent.iterdir()), [])
        self.assert_not_materialized()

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
