import importlib.util
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

CLI = Path(__file__).resolve().parents[1] / 'scripts/workflow.py'
REPO = Path(__file__).resolve().parents[3]
PUBLISHER = REPO / 'tools/workflow/publish_queue.py'
spec = importlib.util.spec_from_file_location('workflow', CLI)
workflow = importlib.util.module_from_spec(spec)
spec.loader.exec_module(workflow)


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value))


class PreflightTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.state = self.root / '.build-cache/evidence'
        self.git('init', '-q')
        self.git('config', 'user.email', 'fixture@example.invalid')
        self.git('config', 'user.name', 'Fixture')
        (self.root / '.gitignore').write_text('.build-cache/\nignored/\n__pycache__/\n')
        (self.root / 'source.txt').write_text('original')
        self.git('add', '.')
        self.git('commit', '-qm', 'fixture')
        self.git('branch', 'base')
        self.tool = self.root / '.build-cache/checker.py'
        self.tool.parent.mkdir(exist_ok=True)
        self.tool.write_text('checker-v1')
        self.plan = self.root / '.build-cache/plan.json'

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args]).decode().strip()

    def cli(self, *args, expected=0):
        result = subprocess.run([sys.executable, str(CLI), *map(str, args)], cwd=self.root, capture_output=True, text=True)
        self.assertEqual(result.returncode, expected, result.stdout + result.stderr)
        return json.loads(result.stdout) if result.stdout else None

    def freeze(self, scripts=None, extra=()):
        scripts = scripts or ["print('passed')"]
        write(self.plan, [{'name': str(i), 'argv': [sys.executable, '-c', script], 'platform': 'fixture'} for i, script in enumerate(scripts)])
        return self.cli('freeze', '--root', self.root, '--state', self.state, '--base', 'base', '--plan', self.plan, '--tool', self.tool, '--tool-root', self.tool.parent, *extra)

    def run_plan(self, *extra, expected=0):
        return self.cli('run', '--state', self.state, '--slot-grant', 'isolated fixture grant', *extra, expected=expected)

    def test_manifest_includes_untracked_deleted_and_tracked_ignored(self):
        (self.root / 'untracked.txt').write_text('include')
        (self.root / 'source.txt').unlink()
        (self.root / 'ignored').mkdir()
        (self.root / 'ignored/tracked').write_text('tracked even when ignored')
        self.git('add', '-f', 'ignored/tracked')
        (self.root / 'ignored/noise').write_text('exclude')
        self.freeze()
        rows = {r['path']: r for r in workflow.read(self.state / 'freeze.json')['binding']['source']}
        self.assertIn('untracked.txt', rows)
        self.assertEqual(rows['source.txt']['kind'], 'deleted')
        self.assertIn('ignored/tracked', rows)
        self.assertNotIn('ignored/noise', rows)
        (self.root / 'ignored/noise').write_text('changed ignored output')
        self.run_plan()

    def test_source_drift_is_superseded_and_retains_pass(self):
        self.freeze()
        self.run_plan()
        (self.root / 'source.txt').write_text('drift')
        result = self.run_plan('--resume', expected=1)
        self.assertEqual(result['status'], 'superseded')
        self.assertFalse(result['results'])
        result = self.cli('verify', '--state', self.state, expected=1)
        self.assertEqual(result['attempts'][0]['recorded_status'], 'passed')
        self.assertEqual(result['attempts'][0]['status'], 'superseded')

    def test_live_tool_changes_do_not_change_bundle_and_bundle_drift_prevents_reuse(self):
        self.freeze()
        self.run_plan()
        self.tool.write_text('live owner rebased')
        self.assertTrue(self.run_plan('--resume')['results'][0]['reused'])
        bundle_file = self.state / 'tool-bundle/checker.py'
        bundle_file.chmod(0o644)
        bundle_file.write_text('corrupted bundle')
        self.assertEqual(self.run_plan('--resume', expected=1)['status'], 'superseded')

    def test_bundle_executes_complete_relative_dependency_closure(self):
        self.tool.write_text('import helper; print(helper.VALUE)')
        helper = self.tool.parent / 'helper.py'
        helper.write_text('VALUE=42')
        self.freeze(["print('placeholder')"], extra=('--tool', helper))
        frozen = workflow.read(self.state / 'freeze.json')
        self.assertEqual(len(frozen['tool_bundle']['closure']), 2)
        # A second freeze records the actual external invocation, rewritten to the bundle.
        self.state = self.root / '.build-cache/bundled-run'
        write(self.plan, [{'name': 'checker', 'argv': [sys.executable, str(self.tool)], 'platform': 'fixture'}])
        self.cli('freeze', '--root', self.root, '--state', self.state, '--base', 'base', '--plan', self.plan,
                 '--tool', self.tool, '--tool', helper, '--tool-root', self.tool.parent)
        helper.write_text('VALUE=99')
        self.tool.write_text('raise RuntimeError("live owner changed")')
        result = self.run_plan()
        self.assertEqual((self.state / result['results'][0]['log_path']).read_text().strip(), '42')

    def test_missing_tool_closure_fails_truthfully(self):
        self.tool.write_text('import missing_helper')
        write(self.plan, [{'name': 'checker', 'argv': [sys.executable, str(self.tool)], 'platform': 'fixture'}])
        self.cli('freeze', '--root', self.root, '--state', self.state, '--base', 'base', '--plan', self.plan,
                 '--tool', self.tool, '--tool-root', self.tool.parent)
        self.assertEqual(self.run_plan(expected=1)['status'], 'failed')

    def test_resume_reuses_only_success_and_retries_failure(self):
        flag = self.root / '.build-cache/flag'
        counter = self.root / '.build-cache/counter'
        self.freeze([f"from pathlib import Path; p=Path({str(counter)!r}); p.write_text(p.read_text()+'x' if p.exists() else 'x')",
                     f"from pathlib import Path; import sys; sys.exit(0 if Path({str(flag)!r}).exists() else 7)"])
        first = self.run_plan(expected=1)
        self.assertEqual(first['results'][1]['exit_code'], 7)
        flag.touch()
        second = self.run_plan('--resume')
        self.assertTrue(second['results'][0]['reused'])
        self.assertFalse(second['results'][1]['reused'])
        self.assertEqual(counter.read_text(), 'x')
        self.assertEqual(self.cli('verify', '--state', self.state)['status'], 'passed')

    def test_changed_command_new_freeze_never_reuses(self):
        self.freeze()
        self.run_plan()
        self.state = self.root / '.build-cache/new-evidence'
        self.freeze(["print('different command')"])
        self.assertFalse(self.run_plan('--resume')['results'][0]['reused'])

    def test_corrupt_log_never_reused_or_verified(self):
        self.freeze()
        result = self.run_plan()
        (self.state / result['results'][0]['log_path']).write_text('corrupted')
        self.assertEqual(self.cli('verify', '--state', self.state, expected=1)['status'], 'invalid_evidence')
        self.assertFalse(self.run_plan('--resume')['results'][0]['reused'])

    def test_run_source_edit_cannot_pass(self):
        self.freeze(["from pathlib import Path; Path('source.txt').write_text('edited')"])
        result = self.run_plan(expected=1)
        self.assertEqual(result['status'], 'superseded')
        self.assertFalse(result['results'][0]['source_unchanged'])

    def test_binding_and_dependency_hashes(self):
        binding = self.root / '.build-cache/binding.json'
        write(binding, {'tools_sha256': {str(self.tool): workflow.file_hash(self.tool)}})
        self.freeze(extra=('--tool-binding', binding, '--dependency', 'pr=base'))
        self.run_plan()
        write(binding, {'tools_sha256': {str(self.tool): '0' * 64}})
        self.assertTrue(self.run_plan('--resume')['results'][0]['reused'])
        self.state = self.root / '.build-cache/stale-binding'
        with self.assertRaises(AssertionError):
            self.freeze(extra=('--tool-binding', binding))

    def test_base_ref_drift(self):
        self.freeze()
        (self.root / 'new').write_text('change')
        self.git('add', '.')
        self.git('commit', '-qm', 'change')
        self.git('branch', '-f', 'base', 'HEAD')
        self.assertEqual(self.run_plan(expected=1)['status'], 'superseded')

    def test_unignored_state_and_symlinks_rejected(self):
        self.state = self.root / 'unignored'
        with self.assertRaises(AssertionError):
            self.freeze()
        self.state = self.root / '.build-cache/evidence'
        (self.root / 'linked').symlink_to(self.tool)
        with self.assertRaises(AssertionError):
            self.freeze()

    def test_cancellation_preserves_unrelated_process(self):
        ready = self.root / '.build-cache/ready'
        self.freeze([f"from pathlib import Path; import time; Path({str(ready)!r}).touch(); time.sleep(30)"])
        unrelated = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(30)'], start_new_session=True)
        process = subprocess.Popen([sys.executable, str(CLI), 'run', '--state', str(self.state), '--slot-grant', 'fixture'], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        try:
            deadline = time.monotonic() + 5
            while not ready.exists() and time.monotonic() < deadline:
                time.sleep(.02)
            self.assertTrue(ready.exists())
            process.send_signal(signal.SIGTERM)
            stdout, stderr = process.communicate(timeout=6)
            self.assertEqual(process.returncode, 1, stderr)
            self.assertEqual(json.loads(stdout)['status'], 'interrupted')
            self.assertIsNone(unrelated.poll())
            result = self.cli('report', '--state', self.state, expected=1)
            self.assertEqual(result['attempts'][0]['status'], 'interrupted')
        finally:
            if process.poll() is None:
                process.kill()
                process.communicate()
            unrelated.terminate()
            unrelated.wait()

    def test_lost_runner_recovery_retains_interruption(self):
        self.freeze()
        old = {'id': '0-old', 'status': 'running', 'results': [], 'started_at': workflow.now()}
        workflow.atomic(self.state / 'attempts/0-old.json', old)
        self.assertEqual(self.cli('report', '--state', self.state, expected=1)['status'], 'interrupted')
        self.run_plan('--resume')
        self.assertEqual(workflow.read(self.state / 'attempts/0-old.json')['status'], 'interrupted')

    def test_dependency_head_drift_without_source_drift(self):
        self.git('branch', 'dependency')
        self.freeze(extra=('--dependency', 'worker=dependency'))
        self.run_plan()
        self.git('commit', '--allow-empty', '-qm', 'dependency identity changed')
        self.git('branch', '-f', 'dependency', 'HEAD')
        result = self.run_plan('--resume', expected=1)
        self.assertEqual(result['status'], 'superseded')
        self.assertFalse(result['results'])

    def test_archived_manager_binding_verified_and_copied(self):
        manifest = self.tool.parent / 'manifest.json'
        archive = self.tool.parent / 'tool.tar.gz'
        manifest.write_text('manifest')
        archive.write_text('archive')
        binding = self.tool.parent / 'archived-binding.json'
        write(binding, {'bundle_path': str(self.tool.parent),
                        'tool_sha256': [{'path': self.tool.name, 'sha256': workflow.file_hash(self.tool)}],
                        'archive_path': str(archive), 'archive_sha256': workflow.file_hash(archive),
                        'manifest_sha256': workflow.file_hash(manifest)})
        self.freeze(extra=('--tool-binding', binding))
        self.run_plan()
        archive.write_text('upstream archive replaced')
        self.assertTrue(self.run_plan('--resume')['results'][0]['reused'])
        self.state = self.root / '.build-cache/bad-archive'
        with self.assertRaises(AssertionError):
            self.freeze(extra=('--tool-binding', binding))

    def test_stale_partial_bundle_rejected(self):
        stale = self.state / 'tool-bundle/helper.py'
        stale.parent.mkdir(parents=True)
        stale.write_text('undeclared dependency')
        with self.assertRaises(AssertionError):
            self.freeze()
        self.assertFalse((self.state / 'freeze.json').exists())

    def test_extra_file_in_bundle_prevents_reuse(self):
        self.freeze()
        self.run_plan()
        (self.state / 'tool-bundle/undeclared').write_text('added')
        self.assertEqual(self.run_plan('--resume', expected=1)['status'], 'superseded')

    def test_freeze_checksum_drift_fails_closed(self):
        self.freeze()
        frozen = workflow.read(self.state / 'freeze.json')
        frozen['plan'][0]['argv'][-1] = "print('unbound command')"
        workflow.atomic(self.state / 'freeze.json', frozen)
        self.assertEqual(self.run_plan('--resume', expected=1)['status'], 'superseded')

    def test_runtime_binary_drift_with_identical_source_argv_and_environment(self):
        runtime = self.root / '.build-cache/runtime'
        runtime.write_text('#!/bin/sh\necho runtime-v1\n')
        runtime.chmod(0o755)
        self.freeze(extra=('--runtime', str(runtime)))
        self.run_plan()
        frozen = workflow.read(self.state / 'freeze.json')
        runtime.write_text('#!/bin/sh\necho runtime-v2\n')
        self.assertEqual(workflow.source(self.root), frozen['binding']['source'])
        result = self.run_plan('--resume', expected=1)
        self.assertEqual(result['status'], 'superseded')
        self.assertEqual(result['results'], [])

    def test_concurrent_runner_refused(self):
        self.freeze()
        with workflow.lock(self.state):
            self.cli('run', '--state', self.state, '--slot-grant', 'fixture', expected=2)


class QueueTest(unittest.TestCase):
    def test_github_pagination_works_without_new_gh_flags(self):
        def fake(command):
            self.assertEqual(command[:2], ['gh', 'api'])
            self.assertEqual(len(command), 3)
            endpoint = command[2]
            if endpoint.endswith('/git/ref/heads/main'):
                return json.dumps({'object': {'sha': 'main'}}).encode()
            if '/issues?' in endpoint:
                return json.dumps([{'number': n} for n in range(100)] if endpoint.endswith('page=1') else [{'number': 101}]).encode()
            return json.dumps([{'number': 102, 'head': {'sha': 'head'}}]).encode()
        with patch.object(workflow.subprocess, 'check_output', side_effect=fake):
            result = workflow.github('fake/repo')
        self.assertEqual(len(result['issues']), 101)
        self.assertEqual(result['prs'][0]['head']['sha'], 'head')

    def test_readonly_reconciliation_and_changes(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            management = root / 'management'
            write(management / 'builds/queue.json', {'remote_main_sha': 'old', 'regular_admissions': {'R1': 'owned'}, 'entries': [
                {'pr': 9, 'issue': 8, 'head_sha': 'old', 'own_preflight_passed': True, 'draft': False,
                 'dependencies': [7], 'dependency_heads': [{'pr': 7, 'head_sha': 'old'}], 'worker_preflight': {'source_head': 'old'}}]})
            write(management / 'worker-chats.json', {'repository': 'fake/repo', 'workers': {'8': 'worker'}, 'workerWorktrees': {'8': '/fake'}})
            write(management / 'builds/artifact-policy.json', {'artifact_work': 'paused', 'next_group_milestone': {'target_total_closed': 26}})
            fixture = root / 'github.json'
            write(fixture, {'main_sha': 'new', 'issues': [{'number': 8, 'state': 'closed', 'labels': [{'name': 'lv:ready'}]}],
                            'prs': [{'number': 9, 'head': {'sha': 'new'}, 'state': 'open', 'draft': True}]})
            before = {p: p.read_bytes() for p in management.rglob('*.json')}
            cmd = [sys.executable, str(CLI), 'queue', '--management', str(management), '--github-fixture', str(fixture)]
            result = json.loads(subprocess.check_output(cmd))
            self.assertTrue(result['main_drift'])
            self.assertEqual(len(result['observations']['entries'][0]['blockers']), 6)
            prior = root / 'prior.json'
            write(prior, result)
            self.assertFalse(json.loads(subprocess.check_output(cmd + ['--previous', str(prior)]))['changed'])
            self.assertEqual(before, {p: p.read_bytes() for p in management.rglob('*.json')})
            remote = workflow.read(fixture)
            remote['main_sha'] = 'another'
            write(fixture, remote)
            self.assertIn('main_sha', json.loads(subprocess.check_output(cmd + ['--previous', str(prior)]))['changed'])

    def test_authoritative_admissions_override_stale_queue_alias_and_missing_data(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            management = root / 'management'
            write(management / 'builds/queue.json', {
                'schema_version': 1, 'updated_at': '2000-01-01T00:00:00Z', 'entries': [],
                'regular_admissions': {'R1': 'free; outdated alias'}, 'remote_main_sha': 'main'})
            # Shape copied from the active manager admissions schema; fixture identities sanitized.
            slots = {'R1': {'state': 'running_reconciled_frozen_fullnpm', 'issue': 999,
                            'source_tree': 'a'*40, 'base_sha': 'b'*40, 'scope': 'source checks'},
                     'H1': {'state': 'revoked_no_guide_reservation', 'policy': 'artifact-policy.json'},
                     'N1': {'state': 'held_tooling_priority', 'feature_queue': [998]}}
            write(management / 'builds/preflights/admissions.json', {
                'schema_version': 1, 'updated_at': workflow.now(),
                'capacity': {'regular_npm_suites': 4, 'guide_render_pdf_slots': 0, 'native_only_slots': 1},
                'slots': slots, 'waiting': [{'issue': 998, 'slot': 'N1'}],
                'history': [{'slot': 'R1', 'state': 'released_superseded_no_pass'}]})
            write(management / 'worker-chats.json', {'repository': 'fake/repo', 'workers': {}, 'workerWorktrees': {}})
            write(management / 'builds/artifact-policy.json', {'artifact_work': 'paused', 'next_group_milestone': {'target_total_closed': 26}})
            fixture = root / 'github.json'
            write(fixture, {'main_sha': 'main', 'issues': [], 'prs': []})
            cmd = [sys.executable, str(CLI), 'queue', '--management', str(management), '--github-fixture', str(fixture)]
            result = json.loads(subprocess.check_output(cmd))
            self.assertEqual(result['observations']['admissions'], slots)
            self.assertEqual(result['observations']['regular_admissions']['R1']['issue'], 999)
            self.assertTrue(any('stale' in warning for warning in result['warnings']))
            (management / 'builds/preflights/admissions.json').unlink()
            result = json.loads(subprocess.check_output(cmd))
            self.assertEqual(result['observations']['regular_admissions'], {})
            self.assertTrue(any('no slot availability inferred' in warning for warning in result['warnings']))
            result = json.loads(subprocess.check_output([sys.executable, str(CLI), 'queue', '--management', str(root / 'absent'), '--github-fixture', str(fixture)]))
            self.assertEqual(result['observations']['admissions'], {})
            self.assertTrue(result['warnings'])


class PublisherTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.checkpoint = self.root / 'checkpoint.json'
        self.fixture = self.root / 'github.json'
        self.writes = self.root / 'writes.json'
        state = workflow.read(REPO / 'docs/implementation/issues.json')
        self.state = state
        plans = sum([workflow.read(REPO / 'docs/implementation' / name) for name in ('systems.json', 'professions.json', 'buildings.json')], [])
        self.plans = plans
        rows = [{'number': state['master']['number'], 'html_url': state['master']['url'], 'body': '<!-- living-villages-master-plan -->', 'state': 'open'}]
        rows += [dict(state['issues'][p['key']], html_url=state['issues'][p['key']]['url'], body='<!-- living-villages-plan:'+p['key']+' -->', state='open') for p in plans]
        self.rows = rows
        self.labels = [{'name': label} for label in ('lv:ready', 'lv:blocked', 'lv:in-progress', 'lv:tracking', 'lv:foundation', 'lv:profession', 'lv:building', 'lv:system', 'lv:guide')]
        write(self.fixture, {'issues': rows, 'labels': self.labels})
        self.cmd = [sys.executable, str(PUBLISHER), '--root', str(REPO), '--checkpoint', str(self.checkpoint), '--github-fixture', str(self.fixture), '--fixture-output', str(self.writes)]

    def test_default_is_readonly_and_refresh_needs_publish(self):
        result = subprocess.run(self.cmd, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertFalse(self.checkpoint.exists())
        self.assertFalse(self.writes.exists())
        result = subprocess.run(self.cmd + ['--refresh', self.plans[0]['key']], capture_output=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(self.writes.exists())

    def test_lost_checkpoint_reconciles_master_and_all_children(self):
        subprocess.run(self.cmd + ['--publish'], check=True, capture_output=True)
        saved = workflow.read(self.checkpoint)
        self.assertEqual(saved['master']['number'], self.state['master']['number'])
        self.assertEqual(len(saved['issues']), len(self.plans))
        writes = workflow.read(self.writes)
        self.assertEqual(len(writes), 1)  # Existing child bodies untouched; master inventory only.
        self.assertEqual(writes[0]['method'], 'PATCH')
        subprocess.run(self.cmd + ['--publish'], check=True, capture_output=True)
        self.assertEqual(len(workflow.read(self.writes)), 1)

    def test_partial_publish_resumes_and_refreshes_only_named_issue(self):
        missing = self.plans[-1]['key']
        rows = [row for row in self.rows if row.get('body') != '<!-- living-villages-plan:'+missing+' -->']
        write(self.fixture, {'issues': rows, 'labels': self.labels})
        subprocess.run(self.cmd + ['--publish', '--refresh', self.plans[0]['key']], check=True, capture_output=True)
        writes = workflow.read(self.writes)
        creates = [row for row in writes if row['method'] == 'POST']
        self.assertEqual(len(creates), 1)
        self.assertIn('living-villages-plan:'+missing, creates[0]['data']['body'])
        self.assertIn('source-only', creates[0]['data']['body'])
        self.assertEqual(len([row for row in writes if row['method'] == 'PATCH']), 2)

    def test_duplicate_marker_fails_without_creating_issues(self):
        duplicate = dict(self.rows[-1], number=99999)
        write(self.fixture, {'issues': self.rows + [duplicate], 'labels': self.labels})
        result = subprocess.run(self.cmd + ['--publish'], capture_output=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(self.writes.exists())


if __name__ == '__main__':
    unittest.main()
