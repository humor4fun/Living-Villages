"""Bounded synthetic preparation/validation/report fixtures; no native command execution."""
import copy
import json
import os
import platform
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import types
import unittest
from unittest.mock import patch

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import native_plan as p


class NativePlanTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='lv-native-plan-')
        self.addCleanup(self.tmp.cleanup)
        self.home = Path(self.tmp.name)
        self.root = self.home / 'checkout'
        self.root.mkdir()
        for rel in p.HELPERS:
            path = self.root / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text('# synthetic tracked helper')
        sources = {
            'java/src/gametest/resources/fabric.mod.json': '{"entrypoints":{"fabric-gametest":["demo.Server"]}}',
            'java/src/gametest/java/demo/Server.java': 'package demo; class Server implements FabricGameTest { @GameTest void server() {} }',
            'java/src/test/java/demo/Unit.java': 'package demo; class Unit { @Test void unit() {} }',
            '.gitignore': 'java/build/\n.build-cache/\n'}
        for rel, text in sources.items():
            path = self.root / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
        self.git('init', '-q')
        self.git('add', '.')
        self.git('-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.invalid', 'commit', '-qm', 'fixture')
        head = p.c.r.source_identity(self.root)['head']
        exes = {'python': str(Path(sys.executable).resolve())}
        for name in ('env', 'bash', 'java', 'gradle', 'node'):
            path = self.home / ('jdk/bin/java' if name == 'java' else 'bin/' + name)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text('#!/bin/sh\nexit 99\n')
            path.chmod(0o664 if name == 'gradle' else 0o700)
            exes[name] = str(path)
        self.guard = self.home / 'guard.json'
        self.cache = self.home / 'cache'
        self.cache.mkdir()
        self.baseline = self.home / 'cache-baseline.json'
        runtime_roots = [self.home / 'bin', self.home / 'jdk']
        directories = [*runtime_roots, self.home / 'jdk/bin']
        self.guard.write_text(json.dumps({'version': 1, 'roots': [str(x) for x in runtime_roots],
            'files': [exes['python']], 'inventory':
            [{'path': str(x), 'kind': 'directory'} for x in directories] +
            [{'path': x, 'kind': 'file', 'sha256': p.c.r.digest(x)} for x in exes.values()]}))
        self.baseline.write_text(json.dumps({'version': 1, 'roots': [str(self.cache)], 'files': [],
            'inventory': [{'path': str(self.cache), 'kind': 'directory'}]}))
        for name in ('private-home', 'private-tmp'):
            (self.home / name).mkdir()
        self.spec = dict(cwd=str(self.root), base={'ref': head, 'commit': head}, dependencies={},
            bindings={x: p.c.r.digest(x) for x in [*exes.values(), str(self.guard), str(self.baseline)]},
            guards=[{'manifest': str(self.guard), 'sha256': p.c.r.digest(self.guard)}],
            cache_baseline={'manifest': str(self.baseline), 'sha256': p.c.r.digest(self.baseline)},
            executables=exes, environment=dict(PATH=str(self.home / 'bin'), JAVA_HOME=str(self.home / 'jdk'),
                GRADLE_USER_HOME=str(self.cache), HOME=str(self.home / 'private-home'), TMPDIR=str(self.home / 'private-tmp')),
            units=['java/src/test/java/demo/Unit.java'], run_id='fixture', not_before=time.time() - 10,
            jobs=[dict(name=name, tasks=tasks, output=str(self.home / (name + '-capture')),
                reports=[] if name == 'compile' else [{'kind': name, 'path': str(self.root / ('java/build/' + name + '.xml'))}],
                timeout=2, cleanup_timeout=1, per_stream_limit_bytes=1000, total_limit_bytes=2000)
                for name, tasks in [('compile', ['compileJava', 'compileTestJava']), ('unit', ['test']), ('server', ['runGameTest'])]])
        self.output = self.home / 'prepared'
        self.w = p.cp.workflow_module()
        # The entire operation may use Git read-only; no test/runtime process may start.
        real = subprocess.Popen
        def git_only(argv, *args, **kwargs):
            self.assertEqual(argv[0], 'git', 'Attempted native/test/network execution')
            self.assertTrue(set(argv[3:4]) <= {'status', 'ls-files', 'rev-parse', 'check-ignore'})
            return real(argv, *args, **kwargs)
        host = patch.object(platform, 'platform', return_value='synthetic-linux')
        host.start()
        self.addCleanup(host.stop)
        self.process_guard = patch.object(subprocess, 'Popen', side_effect=git_only)
        self.process_guard.start()
        self.addCleanup(self.process_guard.stop)

    def git(self, *args):
        subprocess.run(['git', '-C', str(self.root), *args], check=True,
                       stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, timeout=5)

    def prepare(self):
        return p.prepare(self.spec, self.output)

    def freeze(self, extra=(), omit=()):
        tools = [str(x) for x in self.output.glob('*.json') if x.name != 'workflow-plan.json']
        tools += [x for x in self.spec['bindings'] if x != self.spec['executables']['python']] + list(extra)
        self.w.freeze(types.SimpleNamespace(root=str(self.root), state=str(self.home / 'freeze'),
            plan=str(self.output / 'workflow-plan.json'), tool=[x for x in tools if x not in omit],
            tool_root='/', tool_binding=None, runtime=[], dependency=[], base=self.spec['base']['ref']))
        return self.home / 'freeze/freeze.json'

    def reseal(self, path, frozen):
        frozen['manifest_sha256'] = self.w.digest({'binding': frozen['binding'], 'plan': frozen['plan'],
                                                   'environment': frozen['environment']})
        path.write_text(json.dumps(frozen))
        return p.c.r.digest(path)

    def test_positive_actual_copied_configs_and_no_execution(self):
        self.prepare()
        freeze = self.freeze()
        frozen = json.loads(freeze.read_text())
        self.assertNotEqual(frozen['plan'][2]['argv'][3], str(self.output / 'observer-0.json'))
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
        self.assertFalse(Path(self.spec['jobs'][0]['output']).exists())

    def test_readable_nonexecutable_gradle_is_a_bash_input(self):
        script = Path(self.spec['executables']['gradle'])
        original = script.read_bytes()
        self.assertEqual(script.stat().st_mode & 0o777, 0o664)
        self.assertTrue(os.access(script, os.R_OK))
        self.assertFalse(os.access(script, os.X_OK))
        self.prepare()
        config = json.loads((self.output / 'observer-0.json').read_text())
        index = config['argv'].index(self.spec['executables']['bash'])
        self.assertEqual(config['argv'][index + 1], str(script))
        freeze = self.freeze()
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
        self.assertEqual(script.read_bytes(), original)
        self.assertEqual(script.stat().st_mode & 0o777, 0o664)

    def test_direct_launchers_still_need_execute_and_script_needs_read(self):
        for role in ('env', 'bash', 'node', 'java'):
            with self.subTest(role=role):
                path = Path(self.spec['executables'][role])
                mode = path.stat().st_mode & 0o777
                path.chmod(0o664)
                try:
                    with self.assertRaisesRegex(ValueError, 'nonexecutable runtime: ' + role):
                        self.prepare()
                    self.assertFalse(self.output.exists())
                finally:
                    path.chmod(mode)
        # Never chmod the real fixture interpreter: model its denied execute access.
        access = os.access
        for role, denied in (('python', os.X_OK), ('gradle', os.R_OK)):
            target = self.spec['executables'][role]
            with patch.object(os, 'access', side_effect=lambda path, mode:
                              False if str(path) == target and mode == denied else access(path, mode)):
                with self.assertRaisesRegex(ValueError, 'nonexecutable runtime: python|unreadable Gradle'):
                    self.prepare()
                self.assertFalse(self.output.exists())

    def test_private_directories_must_preexist_empty_before_any_outputs(self):
        for key in ('HOME', 'TMPDIR'):
            path = Path(self.spec['environment'][key])
            for kind in ('missing', 'file', 'symlink', 'linked-parent', 'nonempty', 'unignored'):
                with self.subTest(key=key, kind=kind):
                    spec = copy.deepcopy(self.spec)
                    path.rmdir()
                    if kind == 'file':
                        path.write_text('not a directory')
                    elif kind == 'symlink':
                        path.symlink_to(self.home / ('private-tmp' if key == 'HOME' else 'private-home'), target_is_directory=True)
                    elif kind == 'linked-parent':
                        path.mkdir()
                        link = self.home / 'parent-link'
                        link.symlink_to(self.home, target_is_directory=True)
                        spec['environment'][key] = str(link / path.name)
                    elif kind == 'nonempty':
                        path.mkdir()
                        (path / 'old').write_text('reused')
                    elif kind == 'unignored':
                        path.mkdir()
                        other = self.root / 'unignored-private'
                        other.mkdir()
                        spec['environment'][key] = str(other)
                    try:
                        with self.assertRaises(ValueError):
                            p.prepare(spec, self.output)
                        self.assertFalse(self.output.exists())
                        self.assertFalse(any(Path(j['output']).exists() for j in spec['jobs']))
                    finally:
                        if kind == 'linked-parent': link.unlink()
                        if kind == 'unignored': other.rmdir()
                        if path.is_symlink() or path.is_file(): path.unlink()
                        if path.exists():
                            for child in path.iterdir(): child.unlink()
                            path.rmdir()
                        path.mkdir()
        self.prepare()  # Existing empty canonical private directories are accepted.

    def test_stale_manifest_token_and_unused_correct_config(self):
        self.prepare()
        freeze = self.freeze()
        good = json.loads(freeze.read_text())
        for mutate in (
            lambda x: x['plan'][0]['argv'].__setitem__(5, '0' * 64),
            lambda x: x['plan'][2]['argv'].__setitem__(3, str(self.home / 'native-typed3-typed2/observer-0.json')),
            lambda x: x['plan'][3]['argv'].__setitem__(3, x['plan'][2]['argv'][3]),
            lambda x: x['plan'][0]['argv'].__setitem__(3, '/nonexistent/guard.json')):
            bad = copy.deepcopy(good)
            mutate(bad)
            with self.assertRaisesRegex(ValueError, 'Actual frozen argv'):
                p.validate(freeze, self.reseal(freeze, bad))

    def test_manifest_data_changed_but_guard_kept_previous_hash(self):
        old = self.spec['guards'][0]['sha256']
        self.guard.write_bytes(self.guard.read_bytes() + bytes([10]))
        new = p.c.r.digest(self.guard)
        self.spec['guards'][0]['sha256'] = new
        self.spec['bindings'][str(self.guard)] = new
        self.prepare()
        path = self.output / 'workflow-plan.json'
        argv = json.loads(path.read_text())
        self.assertEqual(argv[0]['argv'][5], new)
        argv[0]['argv'][5] = old
        path.write_text(json.dumps(argv))
        freeze = self.freeze()
        with self.assertRaisesRegex(ValueError, 'Actual frozen argv'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_nested_config_mutation_even_with_bound_unused_correct_copy(self):
        self.prepare()
        wrong = self.home / 'unused-correct.json'
        wrong.write_bytes((self.output / 'observer-0.json').read_bytes())
        # Explicitly hash-bound wrong nested argv cannot be substituted for specification.
        config = self.output / 'observer-0.json'
        raw = json.loads(config.read_text())
        raw['argv'][-1] = 'build'
        config.write_text(json.dumps(raw))
        freeze = self.freeze(extra=[str(wrong)])
        with self.assertRaisesRegex(ValueError, 'Actual observer config mismatch'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_missing_frozen_input_and_copied_helper(self):
        self.prepare()
        freeze = self.freeze(omit=[str(self.output / 'observer-1.json')])
        with self.assertRaises(ValueError):
            p.validate(freeze, p.c.r.digest(freeze))
        # New fixture state for a copied source helper closure.
        import shutil
        shutil.rmtree(self.home / 'freeze')
        freeze = self.freeze(extra=[str(self.root / p.HELPERS[0])])
        with self.assertRaisesRegex(ValueError, 'Copied checkout helper'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_unknown_stale_unbound_reused_and_inconsistent_spec(self):
        mutations = [
            lambda x: x.update(unknown=True),
            lambda x: x['guards'][0].update(sha256='0' * 64),
            lambda x: x['bindings'].pop(x['executables']['java']),
            lambda x: x['base'].update(ref='HEAD'),
            lambda x: x['jobs'][0].update(timeout=float('inf')),
            lambda x: x['jobs'][1].update(output=x['jobs'][0]['output']),
            lambda x: x['jobs'][1].update(tasks=['build']),
            lambda x: x['environment'].update(JAVA_TOOL_OPTIONS='--bad'),
            lambda x: x.update(units=[]),
            lambda x: x['environment'].update(JAVA_HOME='/wrong'),
            lambda x: x['dependencies'].update(base=x['base']),
        ]
        # A dependency named base is rejected explicitly rather than shadowing source identity.
        for mutation in mutations:
            with self.subTest(mutation=mutation):
                spec = copy.deepcopy(self.spec)
                mutation(spec)
                with self.assertRaises((ValueError, KeyError)):
                    p.prepare(spec, self.output)
        self.prepare()
        with self.assertRaises(ValueError):
            self.prepare()
        Path(self.spec['jobs'][0]['output']).mkdir()
        freeze = self.freeze()
        with self.assertRaisesRegex(ValueError, 'Reused/unsafe'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_changed_source_and_dependency_freeze(self):
        self.prepare()
        freeze = self.freeze()
        source = self.root / 'java/src/test/java/demo/Unit.java'
        original = source.read_bytes()
        source.write_bytes(original + b'// edit')
        with self.assertRaises(ValueError):
            p.validate(freeze, p.c.r.digest(freeze))
        source.write_bytes(original)
        frozen = json.loads(freeze.read_text())
        frozen['base_ref'] = 'HEAD'
        # Even a separately resealed workflow with the same resolved base is inconsistent.
        frozen['binding'] = self.w.snapshot(frozen)
        with self.assertRaisesRegex(ValueError, 'Source/base/dependency'):
            p.validate(freeze, self.reseal(freeze, frozen))

    def test_undeclared_frozen_script_and_private_temp_reuse(self):
        self.prepare()
        extra = self.home / 'private-runner.py'
        extra.write_text('raise RuntimeError("never execute")')
        freeze = self.freeze(extra=[str(extra)])
        with self.assertRaisesRegex(ValueError, 'Undeclared frozen input'):
            p.validate(freeze, p.c.r.digest(freeze))
        (self.home / 'private-tmp/old').write_text('old')
        with self.assertRaisesRegex(ValueError, 'temporary directory reused'):
            p.check(json.loads((self.output / 'native.json').read_text()))

    def test_stale_payload_and_dirty_source_fail_without_writes(self):
        self.guard.write_text('{}')
        with self.assertRaises(ValueError):
            self.prepare()
        self.assertFalse(self.output.exists())

    def test_duplicate_json_hash_and_symlink_paths(self):
        path = self.home / 'bad.json'
        path.write_text('{"a":1,"a":2}')
        with self.assertRaisesRegex(ValueError, 'duplicate JSON'):
            p.c.load(path, p.c.r.digest(path))
        with self.assertRaisesRegex(ValueError, 'Plan hash'):
            p.c.load(path, '0' * 64)
        link = self.home / 'linked'
        link.symlink_to(self.home / 'private-tmp', target_is_directory=True)
        with self.assertRaises(ValueError):
            p.prepare(self.spec, str(link / 'output'))
        with self.assertRaises(ValueError):
            p.prepare(self.spec, str(self.root / 'source-output'))

    def fake_reports(self):
        self.prepare()
        plan = json.loads((self.output / 'native.json').read_text())
        for i, job in enumerate(plan['jobs']):
            out = Path(job['output'])
            out.mkdir()
            start = time.time() - 4 + i
            end = start + .5
            for row in job['reports']:
                path = Path(row['path'])
                path.parent.mkdir(parents=True, exist_ok=True)
                method = row['kind']
                path.write_text('<testsuite tests="1"><testcase classname="demo.' +
                                ('Unit' if method == 'unit' else 'Server') + '" name="' + method +
                                ('()' if method == 'unit' else '') + '"/></testsuite>')
                os.utime(path, (start + .1, start + .1))
            raw = {k: v for k, v in p.observer(plan, job).items()
                   if k not in ('output', 'measure_rss', 'rss_limit_mib', 'node')}
            raw.update(status='passed', exit_code=0, errors=[], binding_unchanged=True,
                cleanup_complete=True, captured_eof=True, captured_output_complete=True,
                output_overflow=False, residual_witnessed_descendants=[], started_unix=start, ended_unix=end)
            raw['logs'] = {}
            for name in ('stdout', 'stderr'):
                path = out / (name + '.log')
                path.write_text('fixture log')
                raw['logs'][name] = {'path': path.name, 'sha256': p.c.r.digest(path)}
            (out / 'receipt.json').write_text(json.dumps(raw))
        generated = self.root / 'java/build/resources/gametest/fabric.mod.json'
        generated.parent.mkdir(parents=True)
        generated.write_text('{"entrypoints":{"fabric-gametest":["demo.Server"]}}')
        start = json.loads((Path(plan['jobs'][0]['output']) / 'receipt.json').read_text())['started_unix']
        os.utime(generated, (start + .1, start + .1))
        return plan

    def test_source_derived_reports_freshness_hash_and_case_accounting(self):
        plan = self.fake_reports()
        result = p.reports(plan)
        self.assertEqual(result['required_cases'], 2)
        self.assertEqual(result['generated_registration']['sha256'],
                         p.c.r.digest(self.root / 'java/build/resources/gametest/fabric.mod.json'))
        # Cache growth is allowed only after the exact baseline was checked prelaunch.
        (self.cache / 'new-state').write_text('mutable')
        self.assertEqual(p.reports(plan)['status'], 'passed')
        log = Path(plan['jobs'][0]['output']) / 'stdout.log'
        log.write_text('changed')
        with self.assertRaisesRegex(ValueError, 'Changed raw log'):
            p.reports(plan)

    def test_reports_reject_stale_missing_and_duplicate_case(self):
        plan = self.fake_reports()
        path = Path(plan['jobs'][1]['reports'][0]['path'])
        original = path.read_bytes()
        os.utime(path, (1, 1))
        with self.assertRaisesRegex(ValueError, 'outside job'):
            p.reports(plan)
        raw = json.loads((Path(plan['jobs'][1]['output']) / 'receipt.json').read_text())
        path.write_bytes(original.replace(b'unit()', b'wrong()'))
        os.utime(path, (raw['started_unix'] + .1, raw['started_unix'] + .1))
        with self.assertRaisesRegex(ValueError, 'case identity'):
            p.reports(plan)
        path.unlink()
        with self.assertRaises(ValueError):
            p.reports(plan)

    def test_generated_descriptor_cannot_drop_add_or_duplicate_registered_classes(self):
        plan = self.fake_reports()
        path = self.root / 'java/build/resources/gametest/fabric.mod.json'
        stamp = path.stat().st_mtime
        for entries in ([], ['demo.Other'], ['demo.Server', 'demo.Other'], ['demo.Server', 'demo.Server']):
            with self.subTest(entries=entries):
                path.write_text(json.dumps({'entrypoints': {'fabric-gametest': entries}}))
                os.utime(path, (stamp, stamp))
                with self.assertRaisesRegex(ValueError, 'entrypoints|registration mismatch'):
                    p.reports(plan)
        path.write_text('{"entrypoints":{"fabric-gametest":["demo.Server"]}}')
        os.utime(path, (1, 1))
        with self.assertRaisesRegex(ValueError, 'registration outside native start/end'):
            p.reports(plan)
        path.unlink()
        with self.assertRaises(ValueError):
            p.reports(plan)

    def test_generated_descriptor_is_a_fresh_output_before_prepare(self):
        path = self.root / 'java/build/resources/gametest/fabric.mod.json'
        path.parent.mkdir(parents=True)
        path.write_text('{"entrypoints":{"fabric-gametest":["demo.Server"]}}')
        with self.assertRaisesRegex(ValueError, 'Reused/unsafe output'):
            self.prepare()
        self.assertFalse(self.output.exists())


if __name__ == '__main__':
    unittest.main()
