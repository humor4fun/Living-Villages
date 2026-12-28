"""Offline real-Git ordinary preparation; only Git child processes are permitted."""
import argparse
import copy
import json
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import ordinary_plan as p

OWNER = '01234567-89ab-4def-8123-456789abcdef'


class OrdinaryPlanTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='lv-ordinary-')
        self.addCleanup(self.tmp.cleanup)
        self.home = Path(self.tmp.name).resolve()
        primary = self.home / 'primary'; primary.mkdir()
        self.root = self.home / 'worker'
        self.git(primary, 'init', '-q')
        self.git(primary, 'config', 'user.name', 'Fixture')
        self.git(primary, 'config', 'user.email', 'fixture@example.invalid')
        self.git(primary, 'remote', 'add', 'origin', 'https://github.com/humor4fun/Living-Villages.git')
        for rel in p.HELPERS:
            target = primary / rel; target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(p.ROOT / rel, target)
        (primary / 'tests').mkdir()
        (primary / 'tests/a.test.js').write_text('// never executed')
        (primary / 'tests/inventory.json').write_text('[{"path":"tests/a.test.js","weight":1}]')
        (primary / '.gitignore').write_text('.build-cache/\n')
        self.git(primary, 'add', '.')
        self.git(primary, 'commit', '-qm', 'synthetic fixture')
        self.git(primary, 'worktree', 'add', '-qb', 'worker', str(self.root))
        admin = Path(self.git(self.root, 'rev-parse', '--absolute-git-dir'))
        self.save(admin / 'codex-thread.json', {'version': 1, 'ownerThreadId': OWNER})
        management = primary / '.build-cache/management'
        registry = management / 'worker-chats.json'
        self.authority = management / 'builds/preflights/admissions.json'
        self.save(registry, {'repository': 'humor4fun/Living-Villages', 'workers': {'298': OWNER},
                             'workerWorktrees': {'298': str(self.root)}})
        source = p.c.r.source_identity(self.root)
        self.selection = dict(version=1, repository='humor4fun/Living-Villages',
            admissions=str(self.authority), registry=str(registry), worktree=str(self.root),
            owner_thread_id=OWNER, worker='298', execution_owner='worker298', slot='R1',
            grant='synthetic-only', head=source['head'], tree=source['tree'], phase='ordinary-preparation',
            state='reserved', kind='ordinary')
        self.save(self.authority, {'schema_version': 1, 'slots': {'R1': dict(state='reserved',
            worker='298', execution_owner='worker298', grant='synthetic-only', source_head=source['head'],
            tree=source['tree'], phase='ordinary-preparation', new_execution_authorized=True)}})
        self.selector = self.home / 'selector.json'; self.save(self.selector, self.selection)
        self.node = self.home / 'node'; self.node.write_bytes(b'synthetic never launched'); self.node.chmod(0o700)
        self.npm = self.home / 'npm.js'; self.npm.write_bytes(b'synthetic never launched')
        python = Path(sys.executable).resolve()
        runtime = self.home / 'runtime.json'
        files = [python, self.node, self.npm]
        self.save(runtime, dict(version=1, roots=[], files=list(map(str, files)),
            inventory=[dict(path=str(x), kind='file', sha256=p.c.r.digest(x)) for x in files]))
        targets = [dict(name=name, path=str(self.home / ('host-' + name)),
                        role='bash-readable' if name == 'gradle' else 'exec') for name in p.host.TARGETS]
        # Host schema only; no observe, host comparison, executable launch or template substitution.
        rows = [dict(path=row['path'], role=row['role'], mode=0o750, uid=1000, gid=1000,
                     kind='file', link_target=None, realpath=row['path'], target_mode=0o750,
                     target_uid=1000, target_gid=1000, readable=True, executable=True,
                     sha256=p.host.GRADLE_SHA256 if row['name'] == 'gradle' else 'a' * 64,
                     current_original_assertions_pass=True) for row in targets]
        for key, path in (('python', python), ('node', self.node)):
            rows[p.host.TARGETS.index(key)].update(realpath=str(path), sha256=p.c.r.digest(path))
        manifest = self.home / 'host.json'
        self.save(manifest, dict(schema_version=1, selected_count=11, rows=rows,
            namespace={'mnt': 'mnt:[11]', 'pid': 'pid:[12]', 'user': 'user:[13]'},
            effective_uid=1000, effective_gid=1000, capture_inputs_manifest_sha256='b' * 64,
            source_freeze_sha256='c' * 64, source_plan_command='synthetic', status='synthetic',
            corrected_prior_proposal='/provenance/not-opened', corrected_ownership_rows=[]))
        policy = self.home / 'policy.json'
        self.save(policy, dict(version=1, contract=p.host.CONTRACT, manifest_sha256=p.c.r.digest(manifest), targets=targets))
        bound = [python, self.node, self.npm, runtime, manifest, policy, self.selector]
        self.spec = dict(version=1, cwd=str(self.root), source=source,
            base=dict(ref=source['head'], commit=source['head']), dependencies={}, python=str(python),
            node=str(self.node), npm_cli=str(self.npm), bindings={str(x): p.c.r.digest(x) for x in bound},
            runtime=self.ref(runtime), host=dict(manifest=self.ref(manifest), policy=self.ref(policy)),
            selection=self.ref(self.selector), run_id='synthetic-ordinary', not_before=time.time() - 1,
            limits=dict(timeout=2, cleanup_timeout=1, per_stream_limit_bytes=1000, total_limit_bytes=2000),
            groups=[p.command('source-only', [str(self.node), str(self.npm), 'run', 'check:source']),
                    p.command('python-workflow', [str(python), '-B', '-m', 'unittest', 'discover', '-s',
                                                 'tools/workflow/tests', '-v'])])
        self.spec_path = self.home / 'spec.json'
        self.output = self.home / 'prepared'
        self.patch(p, 'ROOT', self.root)
        self.patch(platform, 'platform', lambda: 'synthetic-platform-no-host-proof')
        which = shutil.which
        self.patch(p.c.shutil, 'which', lambda name: str(self.node) if name == 'node' else which(name))
        self.patch(p.c.observe, 'observe', unittest.mock.Mock(side_effect=AssertionError('no execution')))
        self.patch(p.host, 'verify', unittest.mock.Mock(side_effect=AssertionError('no live host comparison')))
        popen = subprocess.Popen
        def git_only(argv, *args, **kwargs):
            self.assertEqual(argv[0], 'git', 'Preparation attempted a non-Git child')
            return popen(argv, *args, **kwargs)
        self.patch(subprocess, 'Popen', git_only)

    def patch(self, obj, name, value):
        item = patch.object(obj, name, value); item.start(); self.addCleanup(item.stop)

    @staticmethod
    def save(path, value):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(value))

    @staticmethod
    def ref(path):
        return dict(path=str(path), sha256=p.c.r.digest(path))

    @staticmethod
    def git(root, *args):
        return subprocess.check_output(['git', '-C', str(root), *args], stderr=subprocess.PIPE,
                                       text=True, timeout=5).strip()

    def prepare(self):
        self.save(self.spec_path, self.spec)
        return p.prepare(str(self.spec_path), p.c.r.digest(self.spec_path), str(self.output))

    def validate(self):
        path = self.output / 'handoff.json'
        return p.validate(path, p.c.r.digest(path))

    def test_complete_static_preparation_exact_argv_and_four_independent_closers(self):
        result = self.prepare()
        self.assertEqual(result['status'], 'static_validated')
        self.assertEqual(set(result['freezes']), set(p.STAGES))
        self.assertEqual(result['owner']['worker'], '298')
        for stage in p.STAGES:
            f = json.loads(Path(result['freezes'][stage]['path']).read_text())
            self.assertIsNone(f['tool_bundle'])
            if stage.endswith('-final'):
                self.assertEqual(len(f['plan']), 1)
            elif stage == 'source':
                self.assertEqual([row['name'] for row in f['plan'][:2]],
                                 ['source-runtime-before', 'source-host-before'])
                self.assertEqual(len(f['plan']), len(self.spec['groups']) + 2)
            elif stage == 'canonical-before':
                self.assertEqual([row['name'] for row in f['plan']],
                                 ['canonical-runtime-before', 'canonical-host-before'])
            else:
                self.assertEqual([row['name'] for row in f['plan']], ['capture', 'verify'])
        self.assertFalse((self.output / 'npm/capture').exists())
        self.assertFalse(any(self.output.glob('*-result*')))
        self.assertEqual(self.git(self.root, 'status', '--porcelain'), '')

    def test_reject_missing_duplicated_closers_and_wrong_owner(self):
        self.prepare(); path = self.output / 'handoff.json'
        good = json.loads(path.read_text())
        mutations = [lambda h: h['owner'].update(worker='other')]
        for stage in p.STAGES:
            if stage.endswith('-final'):
                mutations.extend((lambda h, key=stage: h['freezes'].pop(key),
                    lambda h, key=stage: h['freezes'].__setitem__(key, h['freezes']['canonical-before'])))
        for mutate in mutations:
            bad = copy.deepcopy(good); mutate(bad); self.save(path, bad)
            with self.assertRaises(ValueError): self.validate()
        self.save(path, good)
        self.assertEqual(self.validate()['status'], 'static_validated')

    def test_large_immutable_binding_streamed_but_parsed_control_is_bounded(self):
        large = self.home / 'large.bin'
        with large.open('wb') as stream:
            for _ in range(12): stream.write(b'x' * 1024 * 1024)
        self.spec['bindings'][str(large)] = p.c.r.digest(large)
        self.prepare()
        self.assertFalse(any(x.name == large.name for x in self.output.rglob('*')))
        with self.assertRaisesRegex(ValueError, 'Parsed JSON exceeds'):
            p.load(large, p.c.r.digest(large))
        large.write_bytes(b'changed')
        with self.assertRaisesRegex(ValueError, 'Changed immutable binding'): self.validate()

    def test_interruption_retains_partial_output_and_never_reuses_it(self):
        with patch.object(p, 'freeze', side_effect=KeyboardInterrupt):
            with self.assertRaises(KeyboardInterrupt): self.prepare()
        self.assertTrue((self.output / 'primary.json').exists())
        self.assertFalse((self.output / 'handoff.json').exists())
        before = {str(x): x.read_bytes() for x in self.output.rglob('*') if x.is_file()}
        with self.assertRaises(FileExistsError): self.prepare()
        self.assertEqual(before, {str(x): x.read_bytes() for x in self.output.rglob('*') if x.is_file()})

    def test_existing_outputs_and_stale_capture_are_preserved(self):
        self.prepare()
        before = (self.output / 'handoff.json').read_bytes()
        with self.assertRaises(FileExistsError): self.prepare()
        self.assertEqual(before, (self.output / 'handoff.json').read_bytes())
        (self.output / 'source-runtime-final-result').mkdir()
        with self.assertRaisesRegex(ValueError, 'stale observer output'): self.validate()

    def test_wrong_source_revocation_inputs_and_strict_spec_fail_before_output(self):
        good = copy.deepcopy(self.spec)
        for mutate in (lambda s: s.update(version=True), lambda s: s.update(extra='unknown'),
                       lambda s: s['source'].update(head='0' * 40),
                       lambda s: s['bindings'].pop(str(self.node)),
                       lambda s: s['limits'].update(timeout=float('inf')),
                       lambda s: s['groups'][0]['argv'].append('--unsafe'),
                       lambda s: s.update(groups=[])):
            self.spec = copy.deepcopy(good); mutate(self.spec)
            with self.assertRaises(ValueError): self.prepare()
            self.assertFalse(self.output.exists())
        self.spec = good
        data = json.loads(self.authority.read_text()); data['slots']['R1']['new_execution_authorized'] = False
        self.save(self.authority, data)
        with self.assertRaisesRegex(ValueError, 'authorization'): self.prepare()
        self.assertFalse(self.output.exists())

    def test_changed_nested_argv_and_missing_binding_even_resealed_freeze(self):
        self.prepare()
        path = self.output / 'source-runtime-final/freeze.json'
        good = json.loads(path.read_text())
        for mutate in (lambda f: f['plan'][0]['argv'].__setitem__(1, '/wrong/observe.py'),
                       lambda f: f['tools_sha256'].pop(str(self.node))):
            f = copy.deepcopy(good); mutate(f)
            w = p.canonical.workflow_module()
            f['binding'] = w.snapshot(f)
            f['manifest_sha256'] = w.digest(dict(binding=f['binding'], plan=f['plan'], environment=f['environment']))
            self.save(path, f)
            hpath = self.output / 'handoff.json'; h = json.loads(hpath.read_text())
            h['freezes']['source-runtime-final']['sha256'] = p.c.r.digest(path); self.save(hpath, h)
            with self.assertRaises(ValueError): self.validate()
        self.save(path, good)

    def test_resealed_nested_configuration_cannot_weaken_argv_bounds_or_binding(self):
        self.prepare()
        config_path = self.output / 'canonical-host-final.json'
        original_bytes = config_path.read_bytes()
        original = json.loads(original_bytes)
        handoff = self.output / 'handoff.json'
        good_h = json.loads(handoff.read_text())
        original_freezes = {name: Path(row['path']).read_bytes() for name, row in good_h['freezes'].items()}
        good_freezes = {name: json.loads(Path(row['path']).read_text())
                        for name, row in good_h['freezes'].items()}
        for mutate in (lambda x: x['argv'].__setitem__(2, '/wrong/host_metadata.py'),
                       lambda x: x['bindings'].pop(str(self.node)),
                       lambda x: x.update(timeout=999),
                       lambda x: x.update(output=str(self.output / 'source-result-0'))):
            bad = copy.deepcopy(original); mutate(bad); self.save(config_path, bad)
            h = copy.deepcopy(good_h)
            for name, good_f in good_freezes.items():
                f = copy.deepcopy(good_f)
                f['tools_sha256'][str(config_path)] = p.c.r.digest(config_path)
                w = p.canonical.workflow_module(); f['binding'] = w.snapshot(f)
                f['manifest_sha256'] = w.digest(dict(binding=f['binding'], plan=f['plan'], environment=f['environment']))
                fpath = Path(h['freezes'][name]['path']); self.save(fpath, f)
                h['freezes'][name]['sha256'] = p.c.r.digest(fpath)
            self.save(handoff, h)
            with self.assertRaisesRegex(ValueError, 'nested argv/configuration'): self.validate()
        config_path.write_bytes(original_bytes)
        for name, raw in original_freezes.items():
            Path(good_h['freezes'][name]['path']).write_bytes(raw)
        self.save(handoff, good_h)
        self.assertEqual(self.validate()['status'], 'static_validated')

    def test_canonical_generation_and_actual_canonical_validator_are_required(self):
        with patch.object(p.canonical, 'prepare', side_effect=RuntimeError('merged planner sentinel')):
            with self.assertRaisesRegex(RuntimeError, 'merged planner sentinel'): self.prepare()
        # Preserve this intentionally partial output, use a fresh uniquely named attempt.
        self.output = self.home / 'second-preparation'
        self.prepare()
        with patch.object(p.canonical, 'validate', side_effect=RuntimeError('actual argv sentinel')):
            with self.assertRaisesRegex(RuntimeError, 'actual argv sentinel'): self.validate()
        plan = self.output / 'npm/canonical.json'
        value = json.loads(plan.read_text()); value['run_id'] = 'manual-substitute'
        self.save(plan, value)
        with self.assertRaisesRegex(ValueError, 'canonical substitute'): self.validate()

    def test_all_original_inputs_and_source_changes_fail_without_recapture(self):
        self.prepare()
        for path in (self.selector, self.root / 'tests/a.test.js',
                     Path(self.spec['runtime']['path']), Path(self.spec['host']['manifest']['path']),
                     Path(self.spec['host']['policy']['path'])):
            with self.subTest(path=path):
                original = path.read_bytes(); path.write_bytes(original + b' ')
                with self.assertRaises(ValueError): self.validate()
                path.write_bytes(original)
        self.assertEqual(self.validate()['status'], 'static_validated')

    def test_reference_only_freezer_detects_changed_input_and_rejects_symlinks(self):
        self.prepare()
        fpath = self.output / 'source/freeze.json'
        f = json.loads(fpath.read_text()); w = p.canonical.workflow_module()
        self.assertTrue(w.unchanged(f))
        self.node.write_bytes(b'drift')
        self.assertFalse(w.unchanged(f))
        linked = self.home / 'linked'; linked.symlink_to(self.npm)
        with self.assertRaisesRegex(ValueError, 'canonical regular file'):
            p.freeze(self.spec, self.output, 'bad-reference', [p.command('x', [self.spec['python']])], [str(linked)])

    def reseal_freeze(self, stage, mutate):
        hpath = self.output / 'handoff.json'; h = json.loads(hpath.read_text())
        path = Path(h['freezes'][stage]['path']); f = json.loads(path.read_text())
        mutate(f)
        w = p.canonical.workflow_module(); f['binding'] = w.snapshot(f)
        f['manifest_sha256'] = w.digest(dict(binding=f['binding'], plan=f['plan'], environment=f['environment']))
        self.save(path, f); h['freezes'][stage]['sha256'] = p.c.r.digest(path)
        self.save(hpath, h)

    def test_all_four_before_guards_reject_missing_wrong_alias_order_and_unbound(self):
        self.prepare()
        originals = {path: path.read_bytes() for path in self.output.rglob('*') if path.is_file()}
        for stage in ('source', 'canonical-before'):
            for index in (0, 1):
                for mutation in ('missing', 'wrong', 'alias', 'order', 'unbound'):
                    with self.subTest(stage=stage, index=index, mutation=mutation):
                        def change(f):
                            if mutation == 'missing':
                                f['plan'].pop(index)
                            elif mutation == 'wrong':
                                f['plan'][index]['argv'][1] = '/wrong/observe.py'
                            elif mutation == 'alias':
                                f['plan'][index] = copy.deepcopy(f['plan'][1-index])
                            elif mutation == 'order':
                                f['plan'][0], f['plan'][1] = f['plan'][1], f['plan'][0]
                            else:
                                f['tools_sha256'].pop(f['plan'][index]['argv'][-1])
                        self.reseal_freeze(stage, change)
                        with self.assertRaises(ValueError): self.validate()
                        for path, raw in originals.items(): path.write_bytes(raw)
        self.assertEqual(self.validate()['status'], 'static_validated')

    def test_before_and_final_nested_configs_cannot_share_or_change_outputs(self):
        self.prepare()
        for stage in ('source', 'canonical-before', 'source-runtime-final', 'source-host-final',
                      'canonical-runtime-final', 'canonical-host-final'):
            keys = [key for key, _ in p.observer_layout(self.spec)[stage]]
            for key in keys:
                if key.startswith('source-') and key[7:].isdigit(): continue
                with self.subTest(key=key):
                    path = self.output / (key + '.json'); raw = path.read_bytes()
                    config = json.loads(raw)
                    config['output'] = str(self.output / 'npm/capture')
                    self.save(path, config)
                    with self.assertRaisesRegex(ValueError, 'nested argv/configuration'): self.validate()
                    path.write_bytes(raw)
        dangling = self.output / 'source-runtime-before-result'
        dangling.symlink_to(self.output / 'absent-result')
        with self.assertRaisesRegex(ValueError, 'stale observer output'): self.validate()
        dangling.unlink()
        # Missing config/state is a blocker, including canonical-before.
        path = self.output / 'canonical-host-before.json'; raw = path.read_bytes(); path.unlink()
        with self.assertRaises((ValueError, OSError)): self.validate()
        path.write_bytes(raw)
        hpath = self.output / 'handoff.json'; raw = hpath.read_bytes(); h = json.loads(raw)
        del h['freezes']['canonical-before']; self.save(hpath, h)
        with self.assertRaisesRegex(ValueError, 'Missing/extra'): self.validate()
        hpath.write_bytes(raw)
        self.assertEqual(self.validate()['status'], 'static_validated')

    def test_preparation_authority_is_provenance_and_templates_are_not_runnable(self):
        result = self.prepare()
        for stage in ('source', 'canonical-before', 'canonical'):
            template = result['commands'][stage]
            self.assertEqual(template['status'], 'not_runnable')
            self.assertEqual(template['required_phase'], 'ordinary')
            self.assertNotIn('argv', template)
            self.assertIn('<ROOT_EXECUTION_GRANT>', template['argv_template'])
            self.assertIn('<ROOT_EXECUTION_SELECTION>', template['argv_template'])
            self.assertIn('<ROOT_EXECUTION_SELECTION_SHA256>', template['argv_template'])
            self.assertNotIn(self.selection['grant'], json.dumps(template))
            self.assertNotIn(str(self.selector), json.dumps(template))
            f = json.loads(Path(result['freezes'][stage]['path']).read_text())
            for row in f['plan']:
                self.assertNotIn(self.selection['grant'], row['argv'])
                self.assertNotIn(str(self.selector), row['argv'])
        data = json.loads(self.authority.read_text())
        data['slots']['R1'].update(new_execution_authorized=False, state='released', phase='ordinary', grant='different')
        self.save(self.authority, data)
        with patch.object(p.admission, 'check', side_effect=AssertionError('Static data is not live authority')):
            self.assertEqual(self.validate()['status'], 'static_validated')
        # Even re-hashing a handoff must not smuggle the old runnable grant back in.
        hpath = self.output / 'handoff.json'; good = hpath.read_bytes(); h = json.loads(good)
        h['commands']['source'] = [self.spec['python'], 'workflow.py', 'run', '--slot-grant',
                                    self.selection['grant'], '--admission-selection', str(self.selector)]
        self.save(hpath, h)
        with self.assertRaisesRegex(ValueError, 'handoff commands'): self.validate()
        hpath.write_bytes(good)
        self.authority.unlink()
        self.assertEqual(self.validate()['status'], 'static_validated')

    def test_historical_default_freeze_without_input_and_ordinary_freeze_unchanged(self):
        w = p.canonical.workflow_module()
        plan = self.home / 'default-plan.json'
        argv = [self.spec['python'], '-B', '-c', 'raise SystemExit("must never execute")']
        self.save(plan, [p.command('historical-command', argv)])
        args = argparse.Namespace(root=str(self.root), state=str(self.home / 'historical-freeze'),
            plan=str(plan), base=self.spec['base']['ref'], dependency=[], tool=[], tool_root=None,
            tool_binding=None, runtime=[])
        self.assertFalse(hasattr(args, 'input'))
        w.freeze(args)
        first_path = Path(args.state) / 'freeze.json'; original = first_path.read_bytes()
        first = json.loads(original)
        self.assertEqual(first['plan'], [p.command('historical-command', argv)])
        self.assertIsNone(first['tool_bundle'])
        self.assertEqual(first['kind'], 'worker_preflight')
        self.assertEqual(first['binding']['bundle_inventory'], [])
        self.assertEqual(set(first['tools_sha256']), {str(Path(w.__file__).resolve()), self.spec['python'],
            *[str(Path(w.__file__).resolve().parents[3] / 'tools/workflow' / name)
              for name in ('live_admission.py', 'worker_control.py', 'worktree_owners.py')]})
        self.assertTrue(w.unchanged(first))
        args.state = str(self.home / 'ordinary-freeze'); args.input = []
        w.freeze(args)
        second = json.loads((Path(args.state) / 'freeze.json').read_text())
        # Existing defaults, snapshot and command identity do not gain --input semantics.
        self.assertEqual(first['binding'], second['binding'])
        self.assertEqual(first['manifest_sha256'], second['manifest_sha256'])
        self.assertEqual(first['environment'], second['environment'])
        self.assertEqual(first['plan'], second['plan'])
        self.assertEqual(first_path.read_bytes(), original)
        with self.assertRaisesRegex(ValueError, 'freeze exists'): w.freeze(args)
        self.assertEqual(first_path.read_bytes(), original)
        self.assertTrue(w.unchanged(first))

    def test_partial_frozen_source_state_is_preserved_after_interruption(self):
        original_freeze = p.freeze
        def stop_after_source(spec, output, name, plan, inputs):
            if name == 'canonical-before': raise KeyboardInterrupt
            return original_freeze(spec, output, name, plan, inputs)
        with patch.object(p, 'freeze', side_effect=stop_after_source):
            with self.assertRaises(KeyboardInterrupt): self.prepare()
        self.assertTrue((self.output / 'source/freeze.json').exists())
        self.assertFalse((self.output / 'handoff.json').exists())
        before = {path: path.read_bytes() for path in self.output.rglob('*') if path.is_file()}
        with self.assertRaises(FileExistsError): self.prepare()
        self.assertEqual(before, {path: path.read_bytes() for path in self.output.rglob('*') if path.is_file()})

    def test_duplicate_json_symlinks_copied_helpers_and_nonignored_output(self):
        duplicate = self.home / 'duplicate.json'; duplicate.write_text('{"version":1,"version":1}')
        with self.assertRaisesRegex(ValueError, 'duplicate JSON'): p.load(duplicate, p.c.r.digest(duplicate))
        link = self.home / 'link'; link.symlink_to(self.node)
        with self.assertRaises(ValueError): p.load(link, p.c.r.digest(link))
        copied = self.home / 'observe.py'; copied.write_text('copied')
        self.spec['bindings'][str(copied)] = p.c.r.digest(copied)
        with self.assertRaisesRegex(ValueError, 'Copied checkout helper'): self.prepare()
        del self.spec['bindings'][str(copied)]
        self.output = self.root / 'untracked-output'
        with self.assertRaisesRegex(ValueError, 'ignored or outside'): self.prepare()


if __name__ == '__main__':
    unittest.main()
