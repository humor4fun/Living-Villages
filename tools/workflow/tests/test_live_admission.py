"""Offline selected-admission and workflow boundary tests; no live jobs."""
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from types import SimpleNamespace
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'tools/workflow'))
import live_admission as admission

WORKFLOW = ROOT / 'skills/living-villages-workflow/scripts/workflow.py'
OWNER = '01234567-89ab-4def-8123-456789abcdef'


class AdmissionTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.base = Path(self.tmp.name)
        self.primary, self.worker = self.base / 'primary', self.base / 'worker'
        self.primary.mkdir()
        self.git(self.primary, 'init', '-q')
        self.git(self.primary, 'config', 'user.email', 'fixture@example.invalid')
        self.git(self.primary, 'config', 'user.name', 'Fixture')
        self.git(self.primary, 'remote', 'add', 'origin', 'https://github.com/humor4fun/Living-Villages.git')
        (self.primary / '.gitignore').write_text('.build-cache/\n')
        (self.primary / 'source').write_text('chosen source')
        self.git(self.primary, 'add', '.')
        self.git(self.primary, 'commit', '-qm', 'fixture')
        self.git(self.primary, 'worktree', 'add', '-qb', 'worker', str(self.worker))
        admin = Path(self.git(self.worker, 'rev-parse', '--absolute-git-dir'))
        self.write(admin / 'codex-thread.json', {'version': 1, 'ownerThreadId': OWNER})
        management = self.primary / '.build-cache/management'
        registry = management / 'worker-chats.json'
        self.authority = management / 'builds/preflights/admissions.json'
        self.write(registry, {'repository': 'humor4fun/Living-Villages',
                             'workers': {'288': OWNER}, 'workerWorktrees': {'288': str(self.worker)}})
        self.selection = dict(version=1, repository='humor4fun/Living-Villages',
                              admissions=str(self.authority), registry=str(registry),
                              worktree=str(self.worker), owner_thread_id=OWNER, worker='288',
                              execution_owner='worker288', slot='R1', grant='current-exact-grant',
                              head=self.git(self.worker, 'rev-parse', 'HEAD'),
                              tree=self.git(self.worker, 'rev-parse', 'HEAD^{tree}'),
                              phase='source', state='reserved', kind='ordinary')
        self.data = {'schema_version': 1, 'slots': {'R1': dict(
            state='reserved', issue=288, execution_owner='worker288', grant=self.selection['grant'],
            source_head=self.selection['head'], tree=self.selection['tree'], phase='source',
            new_execution_authorized=True),
            'N1': {'state': 'released'}}, 'native_project_context_hold': {'state': 'released'}}
        self.save()
        self.local = self.worker / '.build-cache'
        self.local.mkdir()
        self.selector = self.local / 'selection.json'
        self.write(self.selector, self.selection)
        self.selector_sha = hashlib.sha256(self.selector.read_bytes()).hexdigest()
        self.state = self.local / 'state'

    def git(self, root, *args):
        return subprocess.check_output(['git', '-C', str(root), *args], stderr=subprocess.PIPE).decode().strip()

    def write(self, path, data):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(data))

    def save(self):
        self.write(self.authority, self.data)

    def cli(self, *args):
        return subprocess.run([sys.executable, str(WORKFLOW), *map(str, args)],
                              cwd=self.worker, capture_output=True, text=True)

    def freeze(self, scripts):
        plan = self.local / 'plan.json'
        self.write(plan, [{'name': str(i), 'argv': [sys.executable, '-c', script], 'platform': 'fake'}
                          for i, script in enumerate(scripts)])
        result = self.cli('freeze', '--state', self.state, '--base', self.selection['head'], '--plan', plan)
        self.assertEqual(result.returncode, 0, result.stderr)

    def launch(self, resume=False):
        return self.cli('run', '--state', self.state, '--slot-grant', self.selection['grant'],
                        '--admission-selection', self.selector, '--admission-selection-sha256', self.selector_sha,
                        *(['--resume'] if resume else []))

    def marker(self, name):
        return 'from pathlib import Path; Path(' + repr(str(self.local / name)) + ').touch()'

    def mutate_child(self, code):
        return ("import json; from pathlib import Path; p=Path(" + repr(str(self.authority)) +
                "); d=json.loads(p.read_text()); " + code + "; p.write_text(json.dumps(d))")

    def test_valid_and_unrelated_updates(self):
        admission.check(self.selection)
        self.data['slots']['R2'] = {'state': 'revoked', 'grant': 'unrelated'}
        self.data['updated_at'] = 123
        self.save()
        admission.check(self.selection)
        self.freeze([self.mutate_child("d['slots']['R2']={'state':'running'}"), self.marker('second')])
        self.assertEqual(self.launch().returncode, 0)
        self.assertTrue((self.local / 'second').exists())

    def test_rejections_start_no_child(self):
        self.freeze([self.marker('started')])
        original = json.loads(json.dumps(self.data))
        mutations = [('grant', 'superseded-old9f'), ('source_head', '9' * 40), ('tree', '8' * 40),
                     ('execution_owner', 'worker54'), ('issue', 54), ('phase', 'canonical'),
                     ('state', 'revoked'), ('new_execution_authorized', False)]
        for key, value in mutations:
            with self.subTest(key=key):
                self.data = json.loads(json.dumps(original))
                self.data['slots']['R1'][key] = value
                self.save()
                self.assertNotEqual(self.launch().returncode, 0)
                self.assertFalse((self.local / 'started').exists())
        self.assertFalse((self.state / 'attempts').exists())

    def test_explicit_boolean_authorization_required_before_any_child(self):
        self.freeze([self.marker('forbidden')])
        # Every other selected field still matches. Omission and JSON truthy
        # values must never substitute for the authority's literal boolean true.
        for omitted, value in [(True, None)] + [(False, v) for v in
                                               (False, None, 0, 1, 'true', 'false', [], {}, [True])]:
            with self.subTest(omitted=omitted, value=value):
                if omitted:
                    self.data['slots']['R1'].pop('new_execution_authorized')
                else:
                    self.data['slots']['R1']['new_execution_authorized'] = value
                self.save()
                result = self.launch()
                self.assertNotEqual(result.returncode, 0)
                self.assertIn('explicit new execution authorization required', result.stderr)
                self.assertFalse((self.local / 'forbidden').exists())
                self.assertFalse((self.state / 'attempts').exists())

    def test_malformed_missing_foreign_and_duplicate_authority(self):
        for value in [None, [], {}, {'schema_version': True, 'slots': {}},
                      {'schema_version': 1, 'slots': {'R1': []}},
                      dict(self.data, repository='foreign/repository')]:
            self.write(self.authority, value)
            with self.assertRaises((ValueError, TypeError)):
                admission.check(self.selection)
        self.authority.write_text('{"schema_version":1,"schema_version":1,"slots":{}}')
        with self.assertRaises(ValueError):
            admission.check(self.selection)
        self.authority.unlink()
        with self.assertRaises(OSError):
            admission.check(self.selection)

    def test_wrong_checkout_owner_paths_selector_hash(self):
        for key, value in [('head', '0' * 40), ('owner_thread_id', '11234567-89ab-4def-8123-456789abcdef'),
                           ('worker', '54'), ('admissions', str(self.base / 'fake.json'))]:
            with self.subTest(key=key), self.assertRaises(ValueError):
                admission.check(dict(self.selection, **{key: value}))
        self.selector.write_text(self.selector.read_text() + ' ')
        with self.assertRaises(ValueError):
            admission.load_selection(str(self.selector), self.selector_sha)
        with self.assertRaises(ValueError):
            admission.check(self.selection, self.primary)

    def test_revocation_between_stages_and_independent_closers(self):
        self.freeze([self.mutate_child("d['slots']['R1']['state']='revoked'"), self.marker('forbidden')])
        # Closing guards are independent owner invocations, never admitted primary
        # commands disguised by a cleanup flag. A failed first closer cannot skip the next.
        try:
            result = self.launch()
            self.assertNotEqual(result.returncode, 0)
        finally:
            exits = [subprocess.run([sys.executable, '-c', script]).returncode for script in
                     [self.marker('closer1') + '; raise SystemExit(7)', self.marker('closer2')]]
        self.assertEqual(exits, [7, 0])
        self.assertFalse((self.local / 'forbidden').exists())
        self.assertTrue((self.local / 'closer2').exists())
        attempts = list((self.state / 'attempts').glob('*.json'))
        record = json.loads(attempts[0].read_text())
        self.assertEqual(record['status'], 'interrupted')
        self.assertEqual(len(record['results']), 1)
        self.assertEqual(record['results'][0]['exit_code'], 0)

    def test_revoked_resume_and_terminal_recheck(self):
        self.freeze([self.mutate_child("d['slots']['R1']['grant']='replacement'")])
        self.assertNotEqual(self.launch().returncode, 0)
        self.assertNotEqual(self.launch(resume=True).returncode, 0)

    def test_failed_primary_keeps_independent_guards_available(self):
        self.freeze(['raise SystemExit(9)', self.marker('forbidden')])
        result = self.launch()
        self.assertEqual(result.returncode, 1)
        closers = [subprocess.run([sys.executable, '-c', self.marker(name)]).returncode
                   for name in ('after-runtime', 'after-host')]
        self.assertEqual(closers, [0, 0])
        self.assertFalse((self.local / 'forbidden').exists())

    def test_last_prelaunch_recheck_blocks_child(self):
        self.freeze([self.marker('forbidden')])
        spec = importlib.util.spec_from_file_location('issue288_workflow', WORKFLOW)
        workflow = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(workflow)
        args = SimpleNamespace(state=str(self.state), slot_grant=self.selection['grant'],
                               admission_selection=str(self.selector),
                               admission_selection_sha256=self.selector_sha, resume=False)
        original = workflow.admission_check
        checks = []
        def revoke_at_launch(*values):
            checks.append(1)
            if len(checks) == 4:
                self.data['slots']['R1']['state'] = 'revoked'
                self.save()
            return original(*values)
        with patch.object(workflow, 'admission_check', side_effect=revoke_at_launch):
            with self.assertRaises(ValueError):
                workflow.run(args)
        self.assertEqual(len(checks), 4)
        self.assertFalse((self.local / 'forbidden').exists())

    def test_freeze_rejects_stale_before_runtime_probe(self):
        plan = self.local / 'plan.json'
        self.write(plan, [{'name': 'fake', 'argv': [sys.executable, '-c', self.marker('forbidden')],
                           'platform': 'fake'}])
        self.data['slots']['R1']['grant'] = 'replacement'
        self.save()
        spec = importlib.util.spec_from_file_location('issue288_freeze', WORKFLOW)
        workflow = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(workflow)
        args = SimpleNamespace(root=str(self.worker), state=str(self.state), plan=str(plan),
                               admission_selection=str(self.selector),
                               admission_selection_sha256=self.selector_sha)
        with patch.object(workflow, 'runtime_identity') as runtime:
            with self.assertRaises(ValueError):
                workflow.freeze(args)
            runtime.assert_not_called()
        self.assertFalse(self.state.exists())

    def test_native_preparation_refuses_writer_or_unknown_hold(self):
        selected = dict(self.selection, kind='native-preparation', phase='native-preparation')
        self.data['slots']['R1']['phase'] = 'native-preparation'
        self.save()
        admission.check(selected)
        for state in ['running', 'reserved', 'terminal_failed_pending_independent_audit', 'unknown']:
            self.data['slots']['N1']['state'] = state
            self.save()
            with self.assertRaisesRegex(ValueError, 'writer'):
                admission.check(selected)
        self.data['slots']['N1']['state'] = 'released'
        del self.data['native_project_context_hold']
        self.save()
        with self.assertRaisesRegex(ValueError, 'context'):
            admission.check(selected)


if __name__ == '__main__':
    unittest.main()
