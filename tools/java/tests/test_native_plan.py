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
import zipfile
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
            'java/src/gametest/java/demo/Server.java': 'package demo; class Server implements FabricGameTest { @GameTest(templateName="fabric-gametest-api-v1:empty") void server() {} }',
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
        support = {}
        for name in ('uname', 'xargs', 'sed', 'tr', 'echo'):
            path = self.home / 'bin' / name
            path.write_text('#!/bin/sh\nexit 99\n')
            path.chmod(0o700)
            support[name] = str(path)
        # A synthetic reviewed template is installed only within this fixture;
        # no fixture shell/helper is ever launched by preparation or validation.
        launcher = patch.dict(p.LINUX_LAUNCHERS, {
            p.c.r.digest(exes['gradle']): frozenset(support)})
        launcher.start()
        self.addCleanup(launcher.stop)
        self.guard = self.home / 'guard.json'
        self.cache = self.home / 'cache'
        self.cache.mkdir()
        self.baseline = self.home / 'cache-baseline.json'
        runtime_roots = [self.home / 'bin', self.home / 'jdk']
        directories = [*runtime_roots, self.home / 'jdk/bin']
        self.guard.write_text(json.dumps({'version': 1, 'roots': [str(x) for x in runtime_roots],
            'files': [exes['python']], 'inventory':
            [{'path': str(x), 'kind': 'directory'} for x in directories] +
            [{'path': x, 'kind': 'file', 'sha256': p.c.r.digest(x)} for x in [*exes.values(), *support.values()]]}))
        self.baseline.write_text(json.dumps({'version': 1, 'roots': [str(self.cache)], 'files': [],
            'inventory': [{'path': str(self.cache), 'kind': 'directory'}]}))
        for name in ('private-home', 'private-tmp'):
            (self.home / name).mkdir()
        path_dirs = list(dict.fromkeys([self.home / 'bin', self.home / 'jdk/bin', Path(exes['python']).parent]))
        self.spec = dict(cwd=str(self.root), base={'ref': head, 'commit': head}, dependencies={},
            bindings={x: p.c.r.digest(x) for x in [*exes.values(), *support.values(), str(self.guard), str(self.baseline)]},
            guards=[{'manifest': str(self.guard), 'sha256': p.c.r.digest(self.guard)}],
            cache_baseline={'manifest': str(self.baseline), 'sha256': p.c.r.digest(self.baseline)},
            executables=exes, environment=dict(PATH=':'.join(map(str, path_dirs)), JAVA_HOME=str(self.home / 'jdk'),
                GRADLE_USER_HOME=str(self.cache), HOME=str(self.home / 'private-home'), TMPDIR=str(self.home / 'private-tmp')),
            path_directories=[{'path': str(x), 'real_path': str(x), 'target': None} for x in path_dirs],
            path_commands={**{Path(value).name: value for role, value in exes.items() if role != 'gradle'}, **support},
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

    def extra_guard(self, name, rows):
        path = self.home / (name + '.json')
        path.write_text(json.dumps(dict(version=1, roots=[],
            files=[row['path'] for row in rows], inventory=rows)))
        sha = p.c.r.digest(path)
        self.spec['guards'].append(dict(manifest=str(path), sha256=sha))
        self.spec['bindings'][str(path)] = sha
        return path

    def dual_view_fixture(self, reverse=False, command=False):
        archive = Path(self.spec['executables']['node']) if command else self.home / 'support.jar'
        with zipfile.ZipFile(archive, 'w') as jar:
            jar.writestr('demo/One.class', b'first')
            jar.writestr('demo/Two.class', b'second')
        raw = dict(path=str(archive), kind='file', sha256=p.c.r.digest(archive))
        zipped = p.c.inputs.observe(archive, dict(kind='zip'))
        if command:
            manifest = json.loads(self.guard.read_text())
            next(row for row in manifest['inventory'] if row['path'] == str(archive)).update(raw)
            self.guard.write_text(json.dumps(manifest))
            sha = p.c.r.digest(self.guard)
            self.spec['guards'][0]['sha256'] = sha
            self.spec['bindings'][str(self.guard)] = sha
            self.spec['bindings'][str(archive)] = raw['sha256']
        else:
            self.extra_guard('raw', [raw])
        self.extra_guard('zip', [zipped])
        if reverse:
            self.spec['guards'].reverse()
        return archive, raw, zipped

    def assert_dual_view_roundtrip(self, reverse):
        # Use a pinned PATH executable to ensure ZIP-first ordering cannot
        # displace its raw SHA claim. Fake runtime bytes are never executed.
        archive, raw, zipped = self.dual_view_fixture(reverse, command=True)
        self.extra_guard('same-raw', [raw])
        self.extra_guard('same-zip', [zipped])
        with patch.object(p.c.inputs, 'verify', wraps=p.c.inputs.verify) as verify:
            self.prepare()
            self.assertEqual(verify.call_count, len(self.spec['guards']) + 1)
            freeze = self.freeze()
            verify.reset_mock()
            self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
            self.assertEqual(verify.call_count, len(self.spec['guards']) + 1)
        frozen = json.loads(freeze.read_text())
        for phase in ('before', 'after'):
            commands = [row for row in frozen['plan'] if row['name'].startswith(phase + '-')]
            guards = self.spec['guards'] + ([self.spec['cache_baseline']] if phase == 'before' else [])
            self.assertEqual([row['argv'][-1] for row in commands], [row['sha256'] for row in guards])
            self.assertTrue(all(row['argv'][3] != guard['manifest'] for row, guard in zip(commands, guards)))
        self.assertFalse(Path(self.spec['jobs'][0]['output']).exists())

    def test_raw_then_zip_actual_prepare_and_frozen_validate(self):
        self.assert_dual_view_roundtrip(False)

    def test_zip_then_raw_actual_prepare_and_frozen_validate(self):
        self.assert_dual_view_roundtrip(True)

    def test_dual_view_payload_tampering_prepare_and_frozen_validate(self):
        archive, raw, zipped = self.dual_view_fixture()
        self.prepare()
        freeze = self.freeze()
        original = archive.read_bytes()
        for change in ('container', 'entry', 'missing', 'extra', 'symlink', 'directory'):
            with self.subTest(change=change):
                archive.unlink()
                if change == 'symlink':
                    target = self.home / 'same-bytes.jar'
                    target.write_bytes(original)
                    archive.symlink_to(target)
                elif change == 'directory':
                    archive.mkdir()
                else:
                    archive.write_bytes(original)
                    with zipfile.ZipFile(archive, 'w' if change in ('missing', 'entry') else 'a') as jar:
                        if change == 'container':
                            jar.comment = b'changed container, same entries'
                        elif change == 'entry':
                            jar.writestr('demo/One.class', b'tampered')
                            jar.writestr('demo/Two.class', b'second')
                        elif change == 'extra':
                            jar.writestr('extra.class', b'extra')
                for operation in (lambda: p.prepare(self.spec, self.home / 'rejected'),
                                  lambda: p.validate(freeze, p.c.r.digest(freeze))):
                    with self.assertRaises((ValueError, OSError)):
                        operation()
                archive.rmdir() if change == 'directory' else archive.unlink()
                archive.write_bytes(original)

    def test_conflicting_guard_claims_prepare_and_frozen_validate(self):
        archive, raw, zipped = self.dual_view_fixture(reverse=True)
        self.prepare()
        native = self.output / 'native.json'
        original = json.loads(native.read_text())
        spec = copy.deepcopy(self.spec)
        bad_zip = copy.deepcopy(zipped)
        bad_zip['entries']['demo/One.class'] = '0' * 64
        missing_zip = copy.deepcopy(zipped)
        missing_zip['entries'].pop('demo/Two.class')
        claims = [dict(raw, sha256='0' * 64), bad_zip, missing_zip,
                  dict(path=str(archive), kind='symlink', target='somewhere'),
                  dict(path=str(archive), kind='directory')]
        for i, claim in enumerate(claims):
            with self.subTest(claim=claim):
                self.spec = copy.deepcopy(spec)
                self.extra_guard('conflict-' + str(i), [claim])
                with self.assertRaises(ValueError):
                    p.prepare(self.spec, self.home / 'rejected')
                # Seal the bad claims into a fresh workflow so validate must
                # reject them in the actual native config, not an unused file.
                plan = copy.deepcopy(original)
                plan['guards'] = self.spec['guards']
                plan['bindings'].update(self.spec['bindings'])
                native.write_text(json.dumps(plan))
                argv = p.commands(plan, native, p.c.r.digest(native),
                    [self.output / ('observer-' + str(j) + '.json') for j in range(3)])
                (self.output / 'workflow-plan.json').write_text(json.dumps(argv))
                freeze = self.freeze(state='conflict-freeze-' + str(i))
                with self.assertRaises(ValueError):
                    p.validate(freeze, p.c.r.digest(freeze))

    def test_zip_view_cannot_replace_raw_path_command_claim(self):
        archive, raw, zipped = self.dual_view_fixture(command=True)
        self.prepare()
        manifest = json.loads(self.guard.read_text())
        manifest['inventory'] = [zipped if row['path'] == str(archive) else row
                                 for row in manifest['inventory']]
        self.guard.write_text(json.dumps(manifest))
        sha = p.c.r.digest(self.guard)
        self.spec['guards'][0]['sha256'] = sha
        self.spec['bindings'][str(self.guard)] = sha
        with self.assertRaisesRegex(ValueError, 'Unbound/shadowed PATH command'):
            p.prepare(self.spec, self.home / 'rejected')
        native = self.output / 'native.json'
        plan = json.loads(native.read_text())
        plan['guards'] = self.spec['guards']
        plan['bindings'].update(self.spec['bindings'])
        native.write_text(json.dumps(plan))
        (self.output / 'workflow-plan.json').write_text(json.dumps(p.commands(
            plan, native, p.c.r.digest(native),
            [self.output / ('observer-' + str(j) + '.json') for j in range(3)])))
        freeze = self.freeze()
        with self.assertRaisesRegex(ValueError, 'Unbound/shadowed PATH command'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_claim_merge_retains_both_kinds_and_rejects_third_conflict(self):
        raw = dict(path='/synthetic.jar', kind='file', sha256='1' * 64)
        zipped = dict(path='/synthetic.jar', kind='zip', entries={'one': '2' * 64})
        for first, second in ((raw, zipped), (zipped, raw)):
            claims = {}
            p.add_immutable_claim(claims, first)
            p.add_immutable_claim(claims, second)
            self.assertEqual(claims[raw['path']], {'file': raw, 'zip': zipped})
            for bad in (dict(raw, sha256='3' * 64), dict(zipped, entries={}),
                        dict(path=raw['path'], kind='directory'),
                        dict(path=raw['path'], kind='symlink', target='other')):
                with self.assertRaisesRegex(ValueError, 'Inconsistent immutable inventory overlap'):
                    p.add_immutable_claim(claims, bad)

    def guard_rows(self, rows):
        """Explicit fixture input rows only; never capture an ambient directory."""
        manifest = json.loads(self.guard.read_text())
        manifest['files'] += [row['path'] for row in rows]
        manifest['inventory'] += rows
        self.guard.write_text(json.dumps(manifest))
        h = p.c.r.digest(self.guard)
        self.spec['guards'][0]['sha256'] = h
        self.spec['bindings'][str(self.guard)] = h

    def curated_path_fixture(self):
        # Same contract as Node/bin:JDK/bin:/usr/bin:/bin: full distro trees,
        # selected system files + symlink/referent rows, and a directory alias.
        system = self.home / 'usr/bin'
        system.mkdir(parents=True)
        alias = self.home / 'system-bin'
        alias.symlink_to('usr/bin', target_is_directory=True)
        rows = []
        for role in ('env', 'bash', 'python'):
            target = self.spec['executables'][role]
            link = system / Path(target).name
            link.symlink_to(target)
            rows.append({'path': str(link), 'kind': 'symlink', 'target': target})
        self.guard_rows(rows)
        dirs = [self.home / 'bin', self.home / 'jdk/bin', system, alias]
        self.spec['environment']['PATH'] = ':'.join(map(str, dirs))
        self.spec['path_directories'] = [
            {'path': str(x), 'real_path': str(system if x == alias else x),
             'target': 'usr/bin' if x == alias else None} for x in dirs]
        return system, alias

    def test_tree_descendants_curated_commands_and_directory_alias(self):
        system, alias = self.curated_path_fixture()
        iterdir = Path.iterdir
        def no_system_scan(path):
            self.assertNotIn(path, (system, alias), 'Curated PATH directories must not be scanned')
            return iterdir(path)
        with patch.object(Path, 'iterdir', no_system_scan):
            self.prepare()
            freeze = self.freeze()
            self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
        self.assertFalse(Path(self.spec['jobs'][0]['output']).exists())

    def test_partial_launcher_command_map_is_not_complete_coverage(self):
        for command in ('uname', 'xargs', 'sed', 'tr', 'echo'):
            with self.subTest(command=command):
                spec = copy.deepcopy(self.spec)
                spec['path_commands'].pop(command)
                with self.assertRaisesRegex(ValueError, 'Incomplete launcher PATH commands: ' + command):
                    p.prepare(spec, self.output)
                self.assertFalse(self.output.exists())
        self.prepare()
        freeze = self.freeze()
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')

    def test_unknown_launcher_and_alternate_java_route_fail_closed(self):
        with patch.dict(p.LINUX_LAUNCHERS, {}, clear=True):
            with self.assertRaisesRegex(ValueError, 'Unsupported Linux Gradle launcher template'):
                self.prepare()
        path = self.home / 'jdk/jre/sh/java'
        path.parent.mkdir(parents=True)
        path.write_text('alternate Java, never executed')
        path.chmod(0o700)
        # Explicitly declaring the new tree member still cannot change the
        # supported launcher's bound JAVA_HOME/bin/java selection.
        manifest = json.loads(self.guard.read_text())
        manifest['inventory'] += [{'path': str(self.home / 'jdk/jre'), 'kind': 'directory'},
            {'path': str(path.parent), 'kind': 'directory'},
            {'path': str(path), 'kind': 'file', 'sha256': p.c.r.digest(path)}]
        self.guard.write_text(json.dumps(manifest))
        h = p.c.r.digest(self.guard)
        self.spec['guards'][0]['sha256'] = h; self.spec['bindings'][str(self.guard)] = h
        with self.assertRaisesRegex(ValueError, 'Unsupported alternate launcher Java route'):
            self.prepare()
        self.assertFalse(self.output.exists())

    def test_curated_alias_resolution_uses_explicit_link_and_bound_referent(self):
        system, alias = self.curated_path_fixture()
        # Ensure all three curated links are actually used, rather than just
        # belonging to a bundle after resolution succeeded in an earlier tree.
        dirs = self.spec['path_directories']
        self.spec['path_directories'] = [dirs[3], dirs[1], dirs[0], dirs[2]]
        self.spec['environment']['PATH'] = ':'.join(x['path'] for x in self.spec['path_directories'])
        self.prepare()
        freeze = self.freeze()
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
        alias.unlink()
        wrong = self.home / 'other-system'; wrong.mkdir()
        alias.symlink_to(wrong, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, 'Changed PATH directory alias'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_unbound_and_bound_wrong_shadow_commands_fail(self):
        system, alias = self.curated_path_fixture()
        shadow = system / 'node'
        shadow.write_text('# synthetic shadow, never executed')
        shadow.chmod(0o700)
        dirs = self.spec['path_directories']
        self.spec['path_directories'] = [dirs[2], dirs[1], dirs[0], dirs[3]]
        self.spec['environment']['PATH'] = ':'.join(x['path'] for x in self.spec['path_directories'])
        with self.assertRaisesRegex(ValueError, 'Unbound/shadowed PATH command'):
            self.prepare()
        self.assertFalse(self.output.exists())
        # Bundle/guard membership does not make a different executable the pin.
        self.guard_rows([{'path': str(shadow), 'kind': 'file', 'sha256': p.c.r.digest(shadow)}])
        with self.assertRaisesRegex(ValueError, 'Incorrect/shadowed PATH command referent'):
            self.prepare()
        self.assertFalse(self.output.exists())

    def test_incorrect_link_referent_and_incomplete_link_closure_fail(self):
        system, alias = self.curated_path_fixture()
        dirs = self.spec['path_directories']
        self.spec['path_directories'] = [dirs[2], dirs[1], dirs[0], dirs[3]]
        self.spec['environment']['PATH'] = ':'.join(x['path'] for x in self.spec['path_directories'])
        link = system / 'node'
        wrong = self.spec['executables']['bash']
        link.symlink_to(wrong)
        self.guard_rows([{'path': str(link), 'kind': 'symlink', 'target': wrong}])
        with self.assertRaisesRegex(ValueError, 'Incorrect/shadowed PATH command referent'):
            self.prepare()
        # An approved link pointing to an unbound byte-identical target is also invalid.
        link.unlink()
        target = self.home / 'unbound-node'
        target.write_bytes(Path(self.spec['executables']['node']).read_bytes())
        target.chmod(0o700)
        link.symlink_to(target)
        manifest = json.loads(self.guard.read_text())
        next(x for x in manifest['inventory'] if x['path'] == str(link))['target'] = str(target)
        self.guard.write_text(json.dumps(manifest))
        h = p.c.r.digest(self.guard)
        self.spec['guards'][0]['sha256'] = h; self.spec['bindings'][str(self.guard)] = h
        with self.assertRaisesRegex(ValueError, 'Unbound/shadowed PATH command'):
            self.prepare()

    def test_unbound_unsafe_directory_and_missing_pin_contract_fail(self):
        self.curated_path_fixture()
        for change in ('unbound', 'alias', 'parent-link', 'missing-pin'):
            with self.subTest(change=change):
                spec = copy.deepcopy(self.spec)
                extra = self.home / change
                if change == 'missing-pin':
                    spec['path_commands'].pop('java')
                else:
                    extra.mkdir()
                    row = {'path': str(extra), 'real_path': str(extra), 'target': None}
                    if change == 'alias':
                        extra.rmdir(); extra.symlink_to(self.home / 'bin', target_is_directory=True)
                        row['real_path'] = str(self.home / 'bin')
                    elif change == 'parent-link':
                        extra.rmdir(); extra.symlink_to(self.home, target_is_directory=True)
                        row['path'] = str(extra / 'bin'); row['real_path'] = str(self.home / 'bin')
                    spec['path_directories'].insert(0, row)
                    spec['environment']['PATH'] = ':'.join(x['path'] for x in spec['path_directories'])
                with self.assertRaises(ValueError):
                    p.prepare(spec, self.output)
                self.assertFalse(self.output.exists())

    def freeze(self, extra=(), omit=(), state='freeze'):
        tools = [str(x) for x in self.output.glob('*.json') if x.name != 'workflow-plan.json']
        tools += [x for x in self.spec['bindings'] if x != self.spec['executables']['python']] + list(extra)
        self.w.freeze(types.SimpleNamespace(root=str(self.root), state=str(self.home / state),
            plan=str(self.output / 'workflow-plan.json'), tool=[x for x in tools if x not in omit],
            tool_root='/', tool_binding=None, runtime=[], dependency=[], base=self.spec['base']['ref']))
        return self.home / state / 'freeze.json'

    def reseal(self, path, frozen):
        frozen['manifest_sha256'] = self.w.digest({'binding': frozen['binding'], 'plan': frozen['plan'],
                                                   'environment': frozen['environment']})
        path.write_text(json.dumps(frozen))
        return p.c.r.digest(path)

    def test_typed_caps_all_roles_actual_observer_and_requested_report(self):
        self.spec['jvm_caps'] = dict(launcher=96, driver=192, unit=256, server=384)
        self.prepare()
        frozen = self.freeze()
        result = p.validate(frozen, p.c.r.digest(frozen))
        self.assertEqual(result['jvm_contract']['requested_max_heap_mib'], self.spec['jvm_caps'])
        self.assertIn('UNPROVEN', result['jvm_contract']['driver_user_home'])
        plan = json.loads((self.output / 'native.json').read_text())
        o = p.observer(plan, plan['jobs'][0])
        self.assertIn('JAVA_OPTS=-Xmx96m -Djava.io.tmpdir=' + self.spec['environment']['TMPDIR'] + ' -Duser.home=' + self.spec['environment']['HOME'], o['argv'])
        self.assertIn('JAVA_TOOL_OPTIONS=-Duser.home=' + self.spec['environment']['HOME'] + ' -Djava.io.tmpdir=' + self.spec['environment']['TMPDIR'], o['argv'])
        self.assertEqual(o['contract']['environment']['JAVA_TOOL_OPTIONS'], result['jvm_contract']['requested_startup_environment']['JAVA_TOOL_OPTIONS'])
        self.assertIn('-Dorg.gradle.jvmargs=-Xmx192m -Djava.io.tmpdir=' + self.spec['environment']['TMPDIR'], o['argv'])
        self.assertIn('-PlvUnitMaxHeapMiB=256', o['argv'])
        self.assertIn('-PlvServerMaxHeapMiB=384', o['argv'])
        self.assertEqual(p.c.observe.preflight(**o)['runtime_execution'], 'NOT_RUN')

    def test_typed_startup_environment_is_derived_not_an_input_override(self):
        self.spec['jvm_caps'] = dict(launcher=96, driver=192, unit=256, server=384)
        self.spec['environment']['JAVA_TOOL_OPTIONS'] = '-Duser.home=/foreign'
        with self.assertRaises(ValueError):
            p.prepare(self.spec, self.output)
        with self.assertRaisesRegex(ValueError, 'quoting'):
            p.jvm_contract.startup_environment('/safe', '/tmp/$(id)')

    def test_caps_reject_arbitrary_options_and_report_runtime_paths(self):
        for caps in ({'launcher': '64m -javaagent:evil'},
                     dict(launcher=True, driver=64, unit=64, server=64),
                     dict(launcher=64, driver=0, unit=64, server=64),
                     dict(launcher=64, driver=64, unit=64, server=64, extra='--bad')):
            with self.subTest(caps=caps), self.assertRaises(ValueError):
                p.jvm_contract.validate(caps)
        with self.assertRaisesRegex(ValueError, 'quoting'):
            p.jvm_contract.options(dict(launcher=64, driver=64, unit=64, server=64), '/safe', '/tmp/$(id)')
        spec = copy.deepcopy(self.spec)
        spec['environment']['JAVA_HOME'] = str(self.home / 'wrong-jdk')
        with self.assertRaisesRegex(ValueError, 'JAVA_HOME'):
            p.prepare(spec, self.output)
        spec = copy.deepcopy(self.spec)
        spec['jobs'][1]['reports'][0]['path'] = str(self.home / 'jdk' / 'unit.xml')
        with self.assertRaisesRegex(ValueError, 'Report outside'):
            p.prepare(spec, self.output)

    def add_host_guard(self):
        h = p.native_guards.host
        targets = []
        for name in h.TARGETS:
            value = self.spec['executables'].get(name, self.spec['path_commands'].get(name))
            targets.append(dict(name=name, path=value, role='bash-readable' if name == 'gradle' else 'exec'))
        template = patch.object(h, 'GRADLE_SHA256', p.c.r.digest(self.spec['executables']['gradle']))
        template.start(); self.addCleanup(template.stop)
        snapshot = dict(schema_version=1, selected_count=11, rows=[h.observe(x) for x in targets],
            namespace=dict(mnt='mnt:[1]', pid='pid:[2]', user='user:[3]'), effective_uid=1000, effective_gid=1000,
            capture_inputs_manifest_sha256='1'*64, source_freeze_sha256='2'*64,
            source_plan_command='inert-fixture', status='inert-fixture', corrected_prior_proposal='/provenance/not-read',
            corrected_ownership_rows=[])
        manifest = self.home / 'host.json'; manifest.write_text(json.dumps(snapshot))
        policy = self.home / 'host-policy.json'; policy.write_text(json.dumps(dict(version=1,
            contract=h.CONTRACT, manifest_sha256=p.c.r.digest(manifest), targets=targets)))
        row = dict(kind='host_metadata', manifest=str(manifest), sha256=p.c.r.digest(manifest),
                   policy=str(policy), policy_sha256=p.c.r.digest(policy))
        self.spec['bindings'].update({str(manifest):row['sha256'], str(policy):row['policy_sha256']})
        self.spec['guards'].append(row)
        return row

    def test_host_guard_dispatch_preserves_schema_policy_and_static_purity(self):
        row = self.add_host_guard()
        with patch.object(p.native_guards.host, 'verify', side_effect=AssertionError('live host probe')):
            self.prepare(); frozen = self.freeze(); p.validate(frozen, p.c.r.digest(frozen))
        commands = json.loads((self.output / 'workflow-plan.json').read_text())
        host = [c for c in commands if 'host_metadata.py' in ' '.join(c['argv'])]
        self.assertEqual(len(host), 2)
        for c in host:
            self.assertIn('--policy', c['argv']); self.assertIn(row['policy_sha256'], c['argv'])
        actual = json.loads(frozen.read_text())
        selected = next(c for c in actual['plan'] if 'host_metadata.py' in ' '.join(c['argv']))
        selected['argv'][1] = str(self.root / 'tools/workflow/verify_inputs.py')
        changed = self.reseal(frozen, actual)
        with self.assertRaisesRegex(ValueError, 'Actual frozen argv'):
            p.validate(frozen, changed)
        raw = {k:row[k] for k in ('manifest', 'sha256')}
        with self.assertRaisesRegex(ValueError, 'schema fields'):
            p.native_guards.validate(raw)

    def test_host_guard_cannot_be_dropped_retyped_or_point_at_another_runtime(self):
        row = self.add_host_guard()
        for change in ('kind', 'policy'):
            bad = dict(row)
            if change == 'kind': bad['kind'] = 'verify_inputs'
            else: bad['policy_sha256'] = '0'*64
            with self.subTest(change=change), self.assertRaises(ValueError):
                p.native_guards.validate(bad)
        snapshot = json.loads(Path(row['manifest']).read_text())
        snapshot['rows'][p.native_guards.host.TARGETS.index('java')]['realpath'] = '/wrong/jdk/bin/java'
        Path(row['manifest']).write_text(json.dumps(snapshot)); row['sha256'] = p.c.r.digest(row['manifest'])
        policy = json.loads(Path(row['policy']).read_text()); policy['manifest_sha256'] = row['sha256']
        Path(row['policy']).write_text(json.dumps(policy)); row['policy_sha256'] = p.c.r.digest(row['policy'])
        self.spec['bindings'].update({row['manifest']:row['sha256'], row['policy']:row['policy_sha256']})
        with self.assertRaisesRegex(ValueError, 'Host/report runtime mismatch'):
            self.prepare()

    def test_positive_actual_copied_configs_and_no_execution(self):
        self.prepare()
        freeze = self.freeze()
        frozen = json.loads(freeze.read_text())
        self.assertNotEqual(frozen['plan'][2]['argv'][3], str(self.output / 'observer-0.json'))
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
        self.assertFalse(Path(self.spec['jobs'][0]['output']).exists())

    def project_cache_fixture(self, path=None):
        path = path or self.home / 'project-cache'
        path.mkdir(parents=True, exist_ok=True)
        self.spec['project_cache_dir'] = str(path)
        baseline = json.loads(self.baseline.read_text())
        baseline['roots'].append(str(path))
        baseline['inventory'].append({'path': str(path), 'kind': 'directory'})
        self.baseline.write_text(json.dumps(baseline))
        h = p.c.r.digest(self.baseline)
        self.spec['cache_baseline']['sha256'] = h
        self.spec['bindings'][str(self.baseline)] = h
        return path

    def assert_project_cache_dual_view(self, reverse):
        cache = self.project_cache_fixture()
        self.assert_dual_view_roundtrip(reverse)
        freeze = self.home / 'freeze/freeze.json'
        frozen = json.loads(freeze.read_text())
        for name in ('compile', 'unit', 'server'):
            command = next(row for row in frozen['plan'] if row['name'] == name)
            config = json.loads(Path(command['argv'][3]).read_text())
            argv = config['argv']
            self.assertEqual(argv.count('--project-cache-dir'), 1)
            self.assertEqual(argv[argv.index('--project-cache-dir') + 1], str(cache))

    def test_project_cache_with_raw_then_zip_guards(self):
        self.assert_project_cache_dual_view(False)

    def test_project_cache_with_zip_then_raw_guards(self):
        self.assert_project_cache_dual_view(True)

    def test_project_cache_exact_binding_and_before_only_baseline(self):
        cache = self.project_cache_fixture()
        (cache / 'state').write_text('existing serial cache')
        baseline = json.loads(self.baseline.read_text())
        baseline['inventory'].append({'path': str(cache / 'state'), 'kind': 'file',
                                      'sha256': p.c.r.digest(cache / 'state')})
        self.baseline.write_text(json.dumps(baseline))
        h = p.c.r.digest(self.baseline)
        self.spec['cache_baseline']['sha256'] = h
        self.spec['bindings'][str(self.baseline)] = h
        self.prepare()
        freeze = self.freeze()
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
        frozen = json.loads(freeze.read_text())
        for job in ('compile', 'unit', 'server'):
            command = next(x for x in frozen['plan'] if x['name'] == job)
            config = json.loads(Path(command['argv'][3]).read_text())
            argv = config['argv']
            self.assertEqual(argv.count('--project-cache-dir'), 1)
            self.assertEqual(argv[argv.index('--project-cache-dir') + 1], str(cache))
        baseline_commands = [x for x in frozen['plan'] if '--manifest-sha256' in x['argv']
                             and x['argv'][-1] == h]
        self.assertEqual(len(baseline_commands), 1)
        self.assertTrue(baseline_commands[0]['name'].startswith('before-'))
        (cache / 'state').write_text('mutated cache')
        with self.assertRaises(ValueError):
            p.validate(freeze, p.c.r.digest(freeze))
        # Runtime report validation retains immutable checks but permits cache changes.
        plan = json.loads((self.output / 'native.json').read_text())
        p.check(plan, prelaunch=False)

    def test_project_cache_omitted_retains_plan_and_argv(self):
        self.prepare()
        self.assertNotIn('project_cache_dir', json.loads((self.output / 'native.json').read_text()))
        for i in range(3):
            argv = json.loads((self.output / ('observer-' + str(i) + '.json')).read_text())['argv']
            self.assertNotIn('--project-cache-dir', argv)
            self.assertEqual(argv[argv.index('--project-dir') + 1], str(self.root / 'java'))
        freeze = self.freeze()
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')

    def test_project_cache_rejects_invalid_or_unbound_paths(self):
        cache = self.project_cache_fixture()
        link = self.home / 'cache-link'
        link.symlink_to(cache, target_is_directory=True)
        alias = self.home / 'parent-link'
        alias.symlink_to(self.home, target_is_directory=True)
        wrong = self.home / 'wrong-cache'
        wrong.mkdir()
        for value in (None, '', 'relative', str(self.home / 'missing'), str(link),
                      str(alias / cache.name), str(cache) + '/.', str(wrong),
                      str(cache / 'child'), str(self.root / 'java/.gradle')):
            with self.subTest(value=value):
                self.spec['project_cache_dir'] = value
                with self.assertRaises(ValueError):
                    self.prepare()
                self.assertFalse(self.output.exists())
        self.spec['project_cache_dir'] = str(cache)
        self.prepare()
        freeze = self.freeze()
        cache.rmdir()
        cache.symlink_to(wrong, target_is_directory=True)
        with self.assertRaises(ValueError):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_project_cache_requires_exact_complete_baseline_root(self):
        cache = self.project_cache_fixture()
        child = cache / 'child'
        child.mkdir()
        self.spec['project_cache_dir'] = str(child)
        with self.assertRaises(ValueError):
            self.prepare()
        self.spec['project_cache_dir'] = str(cache)
        (cache / 'unlisted').write_text('not in complete baseline')
        with self.assertRaises(ValueError):
            self.prepare()
        self.assertFalse(self.output.exists())

    def test_project_cache_rejects_source_and_immutable_overlap(self):
        # Each is an explicitly inventoried cache root; baseline membership alone
        # cannot authorize sharing source or immutable runtime bytes.
        for path in (self.root / '.build-cache/cache', self.home / 'bin/cache'):
            with self.subTest(path=path):
                self.project_cache_fixture(path)
                if path.is_relative_to(self.home / 'bin'):
                    manifest = json.loads(self.guard.read_text())
                    manifest['inventory'].append({'path': str(path), 'kind': 'directory'})
                    self.guard.write_text(json.dumps(manifest))
                    h = p.c.r.digest(self.guard)
                    self.spec['guards'][0]['sha256'] = h
                    self.spec['bindings'][str(self.guard)] = h
                with self.assertRaisesRegex(ValueError, 'Project cache overlaps'):
                    self.prepare()
                self.assertFalse(self.output.exists())
                path.rmdir()
                # Restore baseline for the next independent candidate.
                self.baseline.write_text(json.dumps({'version': 1, 'roots': [str(self.cache)],
                    'files': [], 'inventory': [{'path': str(self.cache), 'kind': 'directory'}]}))

    def test_project_cache_rejects_mutable_and_preparation_overlaps(self):
        cache = self.project_cache_fixture()
        for key in ('HOME', 'TMPDIR', 'GRADLE_USER_HOME'):
            with self.subTest(key=key):
                old = self.spec['environment'][key]
                self.spec['environment'][key] = str(cache)
                with self.assertRaisesRegex(ValueError, 'Overlapping'):
                    self.prepare()
                self.spec['environment'][key] = old
                self.assertFalse(self.output.exists())
        for path in (cache / 'observer', self.home):
            with self.subTest(output=path):
                old = self.spec['jobs'][0]['output']
                self.spec['jobs'][0]['output'] = str(path)
                with self.assertRaises(ValueError):
                    self.prepare()
                self.spec['jobs'][0]['output'] = old
        with self.assertRaisesRegex(ValueError, 'preparation output'):
            p.prepare(self.spec, cache / 'prepared')
        self.assertFalse((cache / 'prepared').exists())

    def test_project_cache_tampered_nested_argv_is_rejected(self):
        cache = self.project_cache_fixture()
        self.prepare()
        for i, mutation in enumerate(('wrong', 'omitted', 'duplicate')):
            config = self.output / ('observer-' + str(i) + '.json')
            raw = json.loads(config.read_text())
            argv = raw['argv']
            index = argv.index('--project-cache-dir')
            if mutation == 'wrong':
                argv[index + 1] = str(self.cache)
            elif mutation == 'omitted':
                del argv[index:index + 2]
            else:
                argv[index:index] = ['--project-cache-dir', str(cache)]
            config.write_text(json.dumps(raw))
        freeze = self.freeze()
        # Check each actual frozen config independently, retaining valid peers.
        bad = [(self.output / ('observer-' + str(i) + '.json')).read_bytes() for i in range(3)]
        for i in range(3):
            import shutil
            shutil.rmtree(self.home / 'freeze')
            for n in range(3):
                config = self.output / ('observer-' + str(n) + '.json')
                config.write_bytes(bad[n] if n == i else
                    json.dumps(p.observer(json.loads((self.output / 'native.json').read_text()),
                                         self.spec['jobs'][n])).encode())
            freeze = self.freeze()
            with self.assertRaisesRegex(ValueError, 'Actual observer config mismatch'):
                p.validate(freeze, p.c.r.digest(freeze))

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
