"""Pure temp-Git and owned subprocess fixtures; no npm/host/SDK gate is run."""
import copy
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import ordinary_executor as e


class ExecutionTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='lv-executor-')
        self.addCleanup(self.tmp.cleanup)
        self.home = Path(self.tmp.name).resolve()
        self.root = self.home / 'repo'; self.root.mkdir()
        self.git('init', '-q'); self.git('config', 'user.name', 'Fixture')
        self.git('config', 'user.email', 'fixture@example.invalid')
        (self.root / '.gitignore').write_text('.build-cache/\n')
        (self.root / 'tracked').write_text('unchanged')
        self.git('add', '.'); self.git('commit', '-qm', 'fixture')
        self.source = e.p.c.r.source_identity(self.root)
        self.spec = dict(cwd=str(self.root), source=self.source,
            base={'ref': self.source['head'], 'commit': self.source['head']}, dependencies={},
            python=str(Path(sys.executable).resolve()), node=str(Path(sys.executable).resolve()),
            limits=dict(timeout=2, cleanup_timeout=.5, per_stream_limit_bytes=4096, total_limit_bytes=8192))
        self.spec['bindings'] = {self.spec['python']: e.p.c.r.digest(self.spec['python'])}
        self.bundle = self.home / 'bundle'; self.bundle.mkdir()
        self.contract_path = self.home / 'contract.json'
        self.ctx = self.context('source')
        self.host = patch.object(e, 'assert_host'); self.host.start(); self.addCleanup(self.host.stop)
        self.admission = patch.object(e.p.admission, 'check'); self.admission.start(); self.addCleanup(self.admission.stop)
        self.selection = patch.object(e.p.admission, 'load_selection', return_value={})
        self.selection.start(); self.addCleanup(self.selection.stop)
        # Only immutable synthetic freeze equality is delegated. Real source/tool
        # files and actual subprocess capture/cleanup remain unmocked below.
        self.workflow = e.p.canonical.workflow_module()
        self.workflow.unchanged = lambda f: all(e.p.c.r.digest(k) == v for k, v in f['tools_sha256'].items())
        self.wpatch = patch.object(e.p.canonical, 'workflow_module', return_value=self.workflow)
        self.wpatch.start(); self.addCleanup(self.wpatch.stop)

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], stderr=subprocess.PIPE).decode().strip()

    def save(self, path, value):
        path.write_text(json.dumps(value)); return e.reference(path)

    def context(self, mode):
        primary, finals, freezes = [], [], {}
        for name in (*e.STAGES[mode], mode + '-runtime-final', mode + '-host-final'):
            script = self.home / (name + '.py')
            script.write_text('print("fixture ' + name + '")\n')
            freeze = self.home / (name + '-freeze.json')
            frozen = {'plan': [{'argv': ['fixture']}],
                      'tools_sha256': {**self.spec['bindings'], str(script): e.p.c.r.digest(script)}}
            row = dict(name=name, argv=[self.spec['python'], '-B', str(script)], freeze=self.save(freeze, frozen))
            (finals if name.endswith('-final') else primary).append(row)
            freezes[name] = frozen
        h = self.bundle / 'handoff.json'; href = self.save(h, {'synthetic': True})
        contract = dict(mode=mode, cwd=str(self.root), source={'head': self.source['head'], 'tree': self.source['tree']},
            owner={'worker': 'synthetic'}, handoff=href, selection={'path': str(h), 'sha256': href['sha256']},
            primary=primary, finally_=finals, host_assertions={})
        contract['finally'] = contract.pop('finally_')
        return dict(contract=contract, contract_ref=self.save(self.contract_path, contract),
                    handoff={'synthetic': True}, spec=self.spec, freezes=freezes)

    def program(self, name, text):
        row = next(r for r in self.ctx['contract']['primary'] + self.ctx['contract']['finally'] if r['name'] == name)
        path = Path(row['argv'][-1]); path.write_text(text)
        frozen = self.ctx['freezes'][name]
        frozen['tools_sha256'][str(path)] = e.p.c.r.digest(path)
        row['freeze'] = self.save(Path(row['freeze']['path']), frozen)
        self.ctx['contract_ref'] = self.save(self.contract_path, self.ctx['contract'])

    def run_fixture(self):
        return e.run_context(self.ctx, self.home / 'output')

    def names(self, result):
        return [r['name'] for r in result['phases']]

    def test_source_success_retains_bounded_logs_reap_and_secret_digest_only(self):
        with patch.dict(os.environ, {'LV_FIXTURE_SECRET': 'do-not-record-this-value'}):
            result = self.run_fixture()
        self.assertEqual(result['status'], 'passed')
        self.assertEqual(self.names(result), ['source', 'source-runtime-final', 'source-host-final'])
        self.assertTrue(all(r['launched_child_reaped'] and r['owned_capture_terminal'] for r in result['phases']))
        raw = (self.home / 'output/terminal.json').read_text()
        self.assertNotIn('do-not-record-this-value', raw)
        self.assertEqual(len(result['environment_sha256']), 64)
        for row in result['phases']:
            receipt = json.loads(Path(row['capture']['path']).read_text())
            self.assertTrue(receipt['captured_eof']); self.assertTrue(receipt['binding_unchanged'])
            self.assertEqual(receipt['rss_scope'], 'NOT_MEASURED')

    def literal_unittest_group(self):
        suite = self.root / 'tools/workflow/tests'; suite.mkdir(parents=True)
        module = suite / 'test_literal_group.py'
        marker = self.home / 'literal-unittest-ran'
        module.write_text('import unittest\nfrom pathlib import Path\n'
            'class LiteralGroup(unittest.TestCase):\n'
            '    def test_literal(self):\n        Path(' + repr(str(marker)) + ').touch()\n')
        self.git('add', '.'); self.git('commit', '-qm', 'literal unittest fixture')
        self.source = e.p.c.r.source_identity(self.root)
        self.spec.update(source=self.source, base={'ref':self.source['head'], 'commit':self.source['head']})
        self.ctx = self.context('source')
        literal = [self.spec['python'], '-B', '-m', 'unittest', 'discover', '-s', 'tools/workflow/tests', '-v']
        # The outer controller is a script; only its child executes the literal
        # module payload. The controller never imports candidate modules itself.
        self.program('source', 'import subprocess\nraise SystemExit(subprocess.run(' + repr(literal) + ').returncode)')
        row = self.ctx['contract']['primary'][0]
        frozen = self.ctx['freezes']['source']
        frozen['tools_sha256'][str(module)] = e.p.c.r.digest(module)
        row['freeze'] = self.save(Path(row['freeze']['path']), frozen)
        self.ctx['contract_ref'] = self.save(self.contract_path, self.ctx['contract'])
        return module, marker

    def test_literal_nested_unittest_group_binds_and_launches_without_controller_import(self):
        module, marker = self.literal_unittest_group()
        binding = e.capture_bindings(self.ctx, self.ctx['contract']['primary'][0])
        self.assertEqual(binding[str(module)], e.p.c.r.digest(module))
        self.assertEqual(self.run_fixture()['status'], 'passed')
        self.assertTrue(marker.exists())
        log = (self.home / 'output/source/stderr.log').read_text()
        self.assertIn('Ran 1 test', log)

    def test_literal_unittest_module_mutation_prevents_launch_and_still_attempts_finals(self):
        module, marker = self.literal_unittest_group()
        unsafe = self.home / 'changed-module-imported'
        original = e.capture
        def mutate_then_capture(ctx, row, output):
            if row['name'] == 'source':
                module.write_text('from pathlib import Path\nPath(' + repr(str(unsafe)) + ').touch()')
            return original(ctx, row, output)
        with patch.object(e, 'capture', side_effect=mutate_then_capture):
            result = self.run_fixture()
        self.assertFalse(unsafe.exists()); self.assertFalse(marker.exists())
        self.assertIn('Input binding mismatch', result['phases'][0]['error'])
        self.assertEqual(self.names(result), ['source','source-runtime-final','source-host-final'])
        self.assertEqual([r['status'] for r in result['phases'][-2:]], ['passed','passed'])
        self.assertEqual(result['status'], 'failed')

    def test_primary_failure_still_both_final_guards(self):
        self.program('source', 'raise SystemExit(7)')
        result = self.run_fixture()
        self.assertEqual(result['status'], 'failed'); self.assertTrue(result['finals_due'])
        self.assertEqual([r['exit_code'] for r in result['phases']], [7, 0, 0])

    def test_canonical_before_failure_never_launches_canonical_but_closes(self):
        self.ctx = self.context('canonical')
        self.program('canonical-before', 'raise SystemExit(2)')
        result = self.run_fixture()
        self.assertEqual(self.names(result), ['canonical-before', 'canonical-runtime-final', 'canonical-host-final'])
        self.assertFalse((self.home / 'output/canonical').exists())

    def test_canonical_success_preserves_before_capture_verify_boundary(self):
        self.ctx = self.context('canonical')
        result = self.run_fixture()
        self.assertEqual(result['status'], 'passed')
        self.assertEqual(self.names(result), ['canonical-before', 'canonical', 'canonical-runtime-final', 'canonical-host-final'])

    def test_revocation_between_primaries_stops_continuation_and_closes(self):
        self.ctx = self.context('canonical')
        self.admission.stop()
        with patch.object(e.p.admission, 'check', side_effect=[{}, ValueError('revoked')]):
            result = self.run_fixture()
        self.assertEqual(result['status'], 'failed')
        self.assertEqual(self.names(result), ['canonical-before', 'canonical', 'canonical-runtime-final', 'canonical-host-final'])
        self.assertIsNone(result['phases'][1]['capture'])
        self.assertFalse((self.home / 'output/canonical').exists())

    def test_each_final_failure_is_terminal_without_skipping_the_other(self):
        self.program('source-runtime-final', 'raise SystemExit(3)')
        self.program('source-host-final', 'raise SystemExit(4)')
        result = self.run_fixture()
        self.assertEqual(result['status'], 'failed')
        self.assertEqual([r['exit_code'] for r in result['phases']], [0, 3, 4])

    def test_source_drift_during_primary_fails_after_both_guards(self):
        self.program('source', 'from pathlib import Path\nPath("tracked").write_text("changed")')
        result = self.run_fixture()
        self.assertFalse(result['source_unchanged']); self.assertEqual(result['status'], 'failed')
        self.assertEqual(self.names(result)[-2:], ['source-runtime-final', 'source-host-final'])

    def test_tool_drift_after_before_stops_canonical_and_attempts_finals(self):
        self.ctx = self.context('canonical')
        tool = self.home / 'canonical.py'
        self.program('canonical-before', 'from pathlib import Path\nPath(' + repr(str(tool)) + ').write_text("changed")')
        result = self.run_fixture()
        self.assertFalse(result['bindings_unchanged']); self.assertEqual(result['status'], 'failed')
        self.assertIsNone(result['phases'][1]['capture'])
        self.assertEqual(self.names(result)[-2:], ['canonical-runtime-final', 'canonical-host-final'])

    def test_contract_drift_does_not_replace_finals_or_skip_them(self):
        self.program('source', 'from pathlib import Path\nPath(' + repr(str(self.contract_path)) + ').write_text("{}")')
        result = self.run_fixture()
        self.assertFalse(result['bindings_unchanged'])
        self.assertEqual(self.names(result), ['source', 'source-runtime-final', 'source-host-final'])

    def test_overflow_is_bounded_drained_and_final_guards_still_run(self):
        self.program('source', 'import os\nos.write(1, b"x" * 65536)')
        result = self.run_fixture()
        receipt = json.loads((self.home / 'output/source/receipt.json').read_text())
        self.assertTrue(receipt['output_overflow']); self.assertFalse(receipt['captured_output_complete'])
        self.assertLessEqual((self.home / 'output/source/stdout.log').stat().st_size, 4096)
        self.assertEqual(self.names(result)[-2:], ['source-runtime-final', 'source-host-final'])
        self.assertEqual(result['status'], 'failed')

    def test_signal_cancel_reaps_owned_group_then_attempts_both_guards(self):
        # Actual SIGTERM to this fixture's live observer, never a saved PID.
        self.program('source', 'import os, signal, time, subprocess, sys\n'
            'child = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(10)"])\n'
            'time.sleep(.1)\nos.kill(os.getppid(), signal.SIGTERM)\ntime.sleep(10)')
        result = self.run_fixture()
        receipt = json.loads((self.home / 'output/source/receipt.json').read_text())
        self.assertIn('SIGTERM', receipt['errors'])
        self.assertTrue(receipt['cleanup_complete']); self.assertEqual(receipt['residual_witnessed_descendants'], [])
        self.assertEqual(result['status'], 'failed')
        self.assertEqual(self.names(result)[-2:], ['source-runtime-final', 'source-host-final'])

    def test_changed_final_helper_never_executes_and_second_final_is_attempted(self):
        marker = self.home / 'unsafe-helper-ran'
        safe = self.home / 'safe-final-ran'
        self.program('source-host-final', 'from pathlib import Path\nPath(' + repr(str(safe)) + ').touch()')
        helper = self.home / 'source-runtime-final.py'
        altered = 'from pathlib import Path\nPath(' + repr(str(marker)) + ').touch()'
        self.program('source', 'from pathlib import Path\nPath(' + repr(str(helper)) + ').write_text(' + repr(altered) + ')')
        result = self.run_fixture()
        self.assertFalse(marker.exists(), 'Changed helper was executed')
        self.assertTrue(safe.exists(), 'Independent second final was not executed')
        self.assertEqual(self.names(result), ['source', 'source-runtime-final', 'source-host-final'])
        self.assertIn('Input binding mismatch', result['phases'][1]['error'])
        self.assertIsNone(result['phases'][1]['capture'])
        self.assertEqual(result['status'], 'failed')

    def test_changed_final_manifest_blocks_helper_before_popen_but_not_second_attempt(self):
        marker = self.home / 'manifest-helper-ran'
        safe = self.home / 'safe-final-ran'
        self.program('source-runtime-final', 'from pathlib import Path\nPath(' + repr(str(marker)) + ').touch()')
        self.program('source-host-final', 'from pathlib import Path\nPath(' + repr(str(safe)) + ').touch()')
        manifest = self.home / 'runtime-manifest.json'; manifest.write_text('{"version":1}')
        row = self.ctx['contract']['finally'][0]
        frozen = self.ctx['freezes'][row['name']]
        frozen['tools_sha256'][str(manifest)] = e.p.c.r.digest(manifest)
        row['freeze'] = self.save(Path(row['freeze']['path']), frozen)
        self.program('source', 'from pathlib import Path\nPath(' + repr(str(manifest)) + ').write_text("changed")')
        result = self.run_fixture()
        self.assertFalse(marker.exists(), 'Helper launched after its manifest changed')
        self.assertIn('Input binding mismatch', result['phases'][1]['error'])
        self.assertIsNone(result['phases'][1]['capture'])
        self.assertTrue(safe.exists())
        self.assertEqual(self.names(result)[-2:], ['source-runtime-final', 'source-host-final'])
        self.assertEqual(result['status'], 'failed')

    def test_production_snapshot_drift_alone_does_not_block_safe_final_launch(self):
        safe = self.home / 'safe-final-ran'
        self.program('source-runtime-final', 'from pathlib import Path\nPath(' + repr(str(safe)) + ').touch()')
        for row in self.ctx['contract']['finally']:
            frozen = self.ctx['freezes'][row['name']]
            frozen['tools_sha256'][str(self.root / 'tracked')] = self.source['files']['tracked']
            row['freeze'] = self.save(Path(row['freeze']['path']), frozen)
        self.program('source', 'from pathlib import Path\nPath("tracked").write_text("changed")')
        result = self.run_fixture()
        self.assertTrue(safe.exists())
        self.assertFalse(result['source_unchanged'])
        self.assertEqual([r['status'] for r in result['phases'][-2:]], ['passed', 'passed'])

    def test_final_capture_exception_does_not_skip_second(self):
        real = e.capture
        def capture(ctx, row, output):
            if row['name'] == 'source-runtime-final':
                raise OSError('fixture capture failure')
            return real(ctx, row, output)
        with patch.object(e, 'capture', side_effect=capture):
            result = self.run_fixture()
        self.assertEqual(self.names(result)[-1], 'source-host-final')
        self.assertEqual(result['phases'][-1]['status'], 'passed')
        self.assertEqual(result['status'], 'failed')

    def test_final_receipt_write_failure_still_attempts_second(self):
        original = e.atomic
        failed = False
        def atomic(path, value):
            nonlocal failed
            if not failed and value['phases'] and value['phases'][-1]['name'] == 'source-runtime-final':
                failed = True
                raise OSError('synthetic disk failure')
            return original(path, value)
        with patch.object(e, 'atomic', side_effect=atomic):
            result = self.run_fixture()
        self.assertTrue(failed)
        self.assertEqual(self.names(result)[-1], 'source-host-final')
        self.assertEqual(result['phases'][-1]['status'], 'passed')
        self.assertEqual(result['status'], 'failed')

    def test_prelaunch_source_drift_runs_no_payload_or_unowed_finals(self):
        (self.root / 'tracked').write_text('already changed')
        result = self.run_fixture()
        self.assertFalse(result['finals_due'])
        self.assertEqual(self.names(result), ['source'])
        self.assertIsNone(result['phases'][0]['capture'])

    def test_no_retry_even_with_fresh_output(self):
        self.assertEqual(self.run_fixture()['status'], 'passed')
        result = e.run_context(self.ctx, self.home / 'output-two')
        self.assertEqual(result['status'], 'failed'); self.assertFalse(result['finals_due'])
        self.assertEqual(result['phases'], [])

    def test_host_cleanup_does_not_enforce_primary_memory_floor(self):
        with patch.object(e, 'assert_host') as check:
            self.run_fixture()
        self.assertEqual([c.args[1] for c in check.call_args_list], [True, False, False])


class ContractTests(unittest.TestCase):
    """Reuse pure preparation fixtures; every child remains Git-only."""
    def setUp(self):
        from test_ordinary_plan import OrdinaryPlanTests
        self.helpers = patch.object(e.p, 'HELPERS', (*e.p.HELPERS, 'tools/workflow/ordinary_executor.py'))
        self.helpers.start(); self.addCleanup(self.helpers.stop)
        self.fixture = OrdinaryPlanTests()
        self.fixture.setUp(); self.addCleanup(self.fixture.doCleanups)
        f = self.fixture
        self.prepared = f.prepare()
        self.filepatch = patch.object(e, '__file__', str(f.root / 'tools/workflow/ordinary_executor.py'))
        self.filepatch.start(); self.addCleanup(self.filepatch.stop)
        self.cwd = Path.cwd(); os.chdir(f.root); self.addCleanup(os.chdir, self.cwd)
        self.hpath = f.output / 'handoff.json'
        self.h = json.loads(self.hpath.read_text())
        selected = dict(f.selection, phase='ordinary', grant='fresh-execution')
        f.save(f.authority, {'schema_version': 1, 'slots': {'R1': dict(state='reserved', worker='298',
            execution_owner='worker298', grant=selected['grant'], source_head=selected['head'],
            tree=selected['tree'], phase='ordinary', new_execution_authorized=True)}})
        self.selection = f.home / 'execution-selection.json'; f.save(self.selection, selected)
        host = dict(uid=1000, gid=1000, namespaces=dict(mnt=11,pid=12,user=13,net=14),
            RLIMIT_AS='unlimited', umask='0022', PYTHONDONTWRITEBYTECODE='1',
            PATH=str(f.node.parent)+':/usr/bin:/bin', MemAvailable_before_primary_KiB_minimum=1)
        self.contract = dict(version=1, mode='canonical', cwd=str(f.root),
            source=dict(head=f.spec['source']['head'], tree=f.spec['source']['tree'],
                        base=f.spec['base']['commit'], dependencies={}), owner=self.h['owner'],
            handoff=f.ref(self.hpath), selection=f.ref(self.selection), primary=[], host_assertions=host)
        self.contract['finally'] = []
        self.render()
        self.path = f.home / 'execution-contract.json'

    def render(self):
        selected = self.fixture.selection
        ctx = {**self.contract, 'selection_data': dict(selected, phase='ordinary', grant='fresh-execution')}
        for name in ('canonical-before', 'canonical'):
            self.contract['primary'].append(dict(name=name, argv=e.rendered(self.h, name, ctx),
                                                freeze=self.h['freezes'][name]))
        for name in ('canonical-runtime-final', 'canonical-host-final'):
            self.contract['finally'].append(dict(name=name, argv=self.h['commands'][name],
                                                freeze=self.h['freezes'][name]))

    def validate(self):
        self.fixture.save(self.path, self.contract)
        return e.validate(str(self.path), e.p.c.r.digest(self.path))

    def test_real_prepared_contract_static_validation_never_executes_payloads(self):
        ctx = self.validate()
        self.assertEqual(ctx['contract']['source']['head'], self.fixture.spec['source']['head'])
        self.assertFalse((self.fixture.output / 'npm/capture').exists())

    def test_source_contract_uses_only_source_and_its_two_finals(self):
        self.contract['mode'] = 'source'
        ctx = {**self.contract, 'selection_data': dict(self.fixture.selection, grant='fresh-execution')}
        self.contract['primary'] = [dict(name='source', argv=e.rendered(self.h, 'source', ctx),
                                        freeze=self.h['freezes']['source'])]
        self.contract['finally'] = [dict(name=name, argv=self.h['commands'][name], freeze=self.h['freezes'][name])
            for name in ('source-runtime-final', 'source-host-final')]
        self.assertEqual(self.validate()['contract']['mode'], 'source')

    def test_canonical_accepts_prior_source_outputs_without_loosening_its_freshness(self):
        for name in ('source-runtime-before', 'source-host-before', 'source-result-0',
                     'source-runtime-final', 'source-host-final'):
            (self.fixture.output / (name if name.startswith('source-result') else name + '-result')).mkdir()
        self.validate()
        with self.assertRaises(ValueError):
            e.p.validate(str(self.hpath), e.p.c.r.digest(self.hpath))
        (self.fixture.output / 'canonical-host-final-result').mkdir()
        with self.assertRaises(ValueError): self.validate()

    def test_prepared_python_module_group_is_nested_not_an_outer_capture_script(self):
        self.contract['mode'] = 'source'
        render_ctx = {**self.contract, 'selection_data':dict(self.fixture.selection, grant='fresh-execution')}
        self.contract['primary'] = [dict(name='source', argv=e.rendered(self.h, 'source', render_ctx),
                                        freeze=self.h['freezes']['source'])]
        self.contract['finally'] = [dict(name=name, argv=self.h['commands'][name], freeze=self.h['freezes'][name])
            for name in ('source-runtime-final', 'source-host-final')]
        ctx = self.validate()
        row = ctx['contract']['primary'][0]
        self.assertEqual(row['argv'][1:3], ['-B',str(self.fixture.root/e.p.WORKFLOW)])
        self.assertNotIn('-m', row['argv'])
        bound = e.capture_bindings(ctx, row)
        self.assertIn(row['argv'][2], bound)
        nested = next(c for c in ctx['freezes']['source']['plan'] if c['name']=='python-workflow')
        config = json.loads(Path(nested['argv'][-1]).read_text())
        self.assertEqual(config['argv'], [self.fixture.spec['python'],'-B','-m','unittest','discover','-s',
                                          'tools/workflow/tests','-v'])
        self.assertIn(nested['argv'][-1], bound)

    def test_reject_prior_attempt_and_stale_outputs(self):
        state = Path(self.contract['primary'][0]['freeze']['path']).parent
        attempts = state / 'attempts'; attempts.mkdir()
        self.fixture.save(attempts / 'prior.json', {'status': 'failed'})
        with self.assertRaises(ValueError): self.validate()
        (attempts / 'prior.json').unlink()
        output = self.fixture.output / 'canonical-runtime-before-result'; output.mkdir()
        with self.assertRaises(ValueError): self.validate()

    def test_reject_changed_contract_hash_before_any_preparation(self):
        self.fixture.save(self.path, self.contract)
        with self.assertRaisesRegex(ValueError, 'JSON binding changed'):
            e.validate(str(self.path), 'f' * 64)

    def test_reject_unsupported_flags_order_freezes_and_missing_final(self):
        original = copy.deepcopy(self.contract)
        mutations = [lambda c: c['primary'][0]['argv'].extend(['--root', c['cwd']]),
            lambda c: c['primary'].reverse(), lambda c: c['finally'].pop(),
            lambda c: c['finally'][0].update(freeze=c['finally'][1]['freeze']),
            lambda c: c.update(unapproved_limit=120)]
        for mutate in mutations:
            self.contract = copy.deepcopy(original); mutate(self.contract)
            with self.subTest(contract=self.contract), self.assertRaises(ValueError): self.validate()

    def test_reject_source_owner_base_dependency_and_host_policy_substitution(self):
        original = copy.deepcopy(self.contract)
        mutations = [lambda c: c['source'].update(head='a'*40),
            lambda c: c['source'].update(base='b'*40),
            lambda c: c['source'].update(dependencies={'invented':'c'*40}),
            lambda c: c['owner'].update(worker='other'),
            lambda c: c['host_assertions'].update(RLIMIT_AS='512MiB'),
            lambda c: c['host_assertions']['namespaces'].update(mnt=123),
            lambda c: c['host_assertions'].update(PATH='/unapproved/bin')]
        for mutate in mutations:
            self.contract = copy.deepcopy(original); mutate(self.contract)
            with self.subTest(contract=self.contract), self.assertRaises(ValueError): self.validate()

    def test_reject_old_preparation_grant_and_revoked_execution(self):
        self.contract['selection'] = self.fixture.ref(self.fixture.selector)
        with self.assertRaises(ValueError): self.validate()
        self.contract['selection'] = self.fixture.ref(self.selection)
        authority = json.loads(self.fixture.authority.read_text())
        authority['slots']['R1']['new_execution_authorized'] = False
        self.fixture.save(self.fixture.authority, authority)
        with self.assertRaises(ValueError): self.validate()

    def test_reject_source_tool_and_frozen_nested_configuration_drift(self):
        target = self.fixture.root / 'tools/test-runner/observe.py'
        raw = target.read_bytes(); target.write_bytes(raw + b'\n# changed\n')
        with self.assertRaises(ValueError): self.validate()
        target.write_bytes(raw)
        target = self.fixture.output / 'source-runtime-before.json'
        raw = target.read_bytes(); target.write_bytes(raw + b'\n')
        with self.assertRaises(ValueError): self.validate()
        target.write_bytes(raw)
        self.validate()

    def test_real_final_capture_closure_contains_helper_config_and_all_explicit_inputs(self):
        ctx = self.validate()
        for row in ctx['contract']['finally']:
            bound = e.capture_bindings(ctx, row)
            frozen = ctx['freezes'][row['name']]
            self.assertIn(str(self.fixture.root / 'tools/test-runner/observe.py'), bound)
            self.assertIn(str(self.fixture.root / 'tools/workflow/verify_inputs.py'), bound)
            self.assertIn(str(self.fixture.root / 'tools/workflow/host_metadata.py'), bound)
            self.assertIn(row['argv'][-1], bound)
            self.assertEqual(bound[row['freeze']['path']], row['freeze']['sha256'])
            for path, sha in ctx['spec']['bindings'].items(): self.assertEqual(bound[path], sha)
            for path, sha in frozen['tools_sha256'].items():
                if path not in {str(self.fixture.root / rel) for rel in ctx['spec']['source']['files']}:
                    self.assertEqual(bound[path], sha)
            self.assertNotIn(str(self.fixture.root / 'tests/a.test.js'), bound)

    def test_frozen_limits_are_used_without_prose_or_new_defaults(self):
        ctx = self.validate()
        bounds = e.outer_limits(ctx, 'canonical-before')
        self.assertEqual(bounds, dict(timeout=6, cleanup_timeout=2,
                                     per_stream_limit_bytes=1000, total_limit_bytes=2000))
        before = json.loads(Path(ctx['contract']['primary'][0]['freeze']['path']).read_text())
        self.assertEqual(len(before['plan']), 2)


class HostAssertionTests(unittest.TestCase):
    def test_actual_context_is_asserted_and_low_memory_cannot_skip_cleanup(self):
        host = dict(uid=1000, gid=1000, namespaces=dict(mnt=1,pid=2,user=3,net=4),
            RLIMIT_AS='unlimited', umask='0022', PYTHONDONTWRITEBYTECODE='1', PATH='/fixture/bin:/usr/bin:/bin',
            MemAvailable_before_primary_KiB_minimum=1000)
        def read(path):
            if str(path) == '/proc/self/status': return 'Umask: 0022\n'
            if str(path) == '/proc/meminfo': return 'MemAvailable: 1 kB\n'
            raise AssertionError('unexpected host path')
        with patch.object(e.os, 'getuid', return_value=1000), patch.object(e.os, 'getgid', return_value=1000), \
             patch.object(e.os, 'readlink', side_effect=lambda x: x.rsplit('/',1)[1]+':['+str(host['namespaces'][x.rsplit('/',1)[1]])+']'), \
             patch.object(e.resource, 'getrlimit', return_value=(-1,-1)), \
             patch.object(Path, 'read_text', read), patch.dict(os.environ, {'PATH':host['PATH'], 'PYTHONDONTWRITEBYTECODE':'1'}):
            with self.assertRaisesRegex(ValueError, 'Insufficient MemAvailable'): e.assert_host(host, True)
            e.assert_host(host, False)
            with patch.object(e.os, 'getuid', return_value=0):
                with self.assertRaisesRegex(ValueError, 'uid/gid'): e.assert_host(host, False)
            with patch.dict(os.environ, {'PYTHONDONTWRITEBYTECODE':'0'}):
                with self.assertRaisesRegex(ValueError, 'environment'): e.assert_host(host, False)


if __name__ == '__main__':
    unittest.main()
