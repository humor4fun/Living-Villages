"""Offline CLI simulation only: never invoke Codex or launch real workers."""
import argparse
import json
import multiprocessing
import time
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import launch_worker as launch

THREAD = '12345678-1234-4234-8234-123456789abc'
OTHER = '12345678-1234-4234-8234-123456789abd'
SECRET = 'DO-NOT-RECORD-private-tool-output'


class LaunchTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / 'repo'
        self.root.mkdir()
        self.git('init', '-q')
        self.git('config', 'user.name', 'Test')
        self.git('config', 'user.email', 'test@example.invalid')
        (self.root / '.gitignore').write_text('.build-cache/\n')
        self.git('add', '.gitignore')
        self.git('commit', '-qm', 'initial')
        self.git('remote', 'add', 'origin', 'https://github.com/humor4fun/Living-Villages.git')
        self.registry = self.root / '.build-cache/registry.json'
        self.registry.parent.mkdir()
        self.registry.write_text(json.dumps({'repository': launch.REPOSITORY, 'workers': {}, 'workerWorktrees': {}}))
        self.message = Path(self.temp.name) / 'message'
        self.message.write_text('exact authorized task ' + SECRET)
        self.message.chmod(0o600)
        self.args = argparse.Namespace(root=self.root, registry=self.registry, issue=42,
                                       message_file=self.message, operation=str(uuid.uuid4()),
                                       authorized_manager=True, authorization='human test authorization')

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], stderr=subprocess.DEVNULL)

    def worktree(self, owner=THREAD, suffix='worker'):
        path = Path(self.temp.name) / suffix
        self.git('worktree', 'add', '--detach', str(path))
        admin = Path(subprocess.check_output(['git', '-C', str(path), 'rev-parse', '--absolute-git-dir']).decode().strip())
        (admin / 'codex-thread.json').write_text(json.dumps({'version': 1, 'ownerThreadId': owner}))
        return path

    def fake(self, data=None, rc=0, owner=THREAD, extra=False):
        if data is None:
            data = '\n'.join(json.dumps(v) for v in [
                {'type': 'thread.started', 'thread_id': THREAD, 'secret': SECRET},
                {'type': 'turn.started'},
                {'type': 'item.completed', 'item': {'type': 'agent_message', 'text': SECRET}},
                {'type': 'turn.completed', 'usage': {'secret': SECRET}}]) + '\n'
        def popen(argv, **kwargs):
            self.assertEqual(argv, ['codex', '--approve-for-me', 'exec', '--worktree', '--json',
                                    '-c', 'model_reasoning_effort="medium"', '--', self.message.read_text()])
            self.assertEqual(kwargs['cwd'], self.root)
            self.assertEqual(kwargs['stderr'], subprocess.DEVNULL)
            self.assertEqual(kwargs['stdin'], subprocess.DEVNULL)
            self.assertTrue(kwargs['start_new_session'])
            if owner:
                self.worktree(owner)
            if extra:
                self.worktree(OTHER, 'other')
            # A real OS pipe exercises the production bounded collector, no process.
            read, write = os.pipe()
            import threading
            def feed():
                with os.fdopen(write, 'wb') as stream:
                    stream.write(data.encode())
            writer = threading.Thread(target=feed)
            writer.start()
            self.addCleanup(writer.join)
            return type('Fake', (), {'stdout': os.fdopen(read, 'rb'), 'wait': lambda _: rc})()
        return patch.object(launch, 'launch_process', side_effect=popen)

    def run_fake(self, **kwargs):
        with self.fake(**kwargs):
            return launch.launch(self.args)

    def held_collector(self, args, owner=THREAD, suffix='worker', acknowledge=True):
        """Separate collector process + fake Python CLI; no Codex invocation."""
        gate = Path(self.temp.name) / (suffix + '.exit')
        result_path = Path(self.temp.name) / (suffix + '.result')
        def run():
            def fake_cli(argv, **kwargs):
                self.worktree(owner, suffix)
                script = ("import json,time,pathlib; "
                          "print(json.dumps({'type':'thread.started','thread_id':" + repr(owner) + "}),flush=True); "
                          "print(json.dumps({'type':'turn.started'}),flush=True); "
                          "gate=pathlib.Path(" + repr(str(gate)) + "); "
                          "exec('while not gate.exists(): time.sleep(0.01)'); "
                          "print(json.dumps({'type':'turn.completed'}),flush=True)")
                if not acknowledge:
                    script = "import time,pathlib; gate=pathlib.Path(" + repr(str(gate)) + "); exec('while not gate.exists(): time.sleep(0.01)')"
                return subprocess.Popen([sys.executable, '-c', script], **kwargs)
            with patch.object(launch, 'launch_process', side_effect=fake_cli):
                result_path.write_text(json.dumps(launch.launch(args)))
        process = multiprocessing.get_context('fork').Process(target=run)
        process.start()
        def finish():
            gate.touch()
            process.join(10)
            self.assertFalse(process.is_alive(), 'fake collector did not finish')
            self.assertEqual(process.exitcode, 0)
        self.addCleanup(finish)
        receipt = self.root / '.build-cache/management/worker-control' / (args.operation + '.json')
        def ready():
            try:
                data = json.loads(receipt.read_text())
                return data.get('creation_verified') if acknowledge else (Path(self.temp.name) / suffix).exists()
            except (OSError, ValueError):
                return False
        deadline = time.monotonic() + 10
        while not ready() and time.monotonic() < deadline:
            time.sleep(0.01)
        self.assertTrue(ready(), 'fake collector never reached requested phase')
        self.assertTrue(process.is_alive())
        return gate, process, result_path, receipt

    def test_two_live_collectors_and_permanent_same_issue_reservation(self):
        first = self.held_collector(self.args)
        original_snapshot = first[3].with_suffix('.before.json').read_bytes()
        second_args = argparse.Namespace(**vars(self.args))
        second_args.issue += 1
        second_args.operation = str(uuid.uuid4())
        second = self.held_collector(second_args, OTHER, 'second')
        self.assertTrue(first[1].is_alive())
        self.assertNotEqual(first[3], second[3])
        with patch.object(launch, 'launch_process') as cli:
            self.args.operation = str(uuid.uuid4())
            with self.assertRaises(FileExistsError):
                launch.launch(self.args)
            cli.assert_not_called()
        for gate, process, result, _ in (first, second):
            gate.touch()
            process.join(10)
            self.assertEqual(json.loads(result.read_text())['outcome'], 'completed')
        self.assertEqual(first[3].with_suffix('.before.json').read_bytes(), original_snapshot)

    def test_unverified_creation_blocks_different_issue_live_and_after_exit(self):
        gate, process, result, _ = self.held_collector(self.args, acknowledge=False)
        for after_exit in (False, True):
            if after_exit:
                gate.touch()
                process.join(10)
                self.assertEqual(json.loads(result.read_text())['outcome'], 'ambiguous')
            self.args.issue += 1
            self.args.operation = str(uuid.uuid4())
            with patch.object(launch, 'launch_process') as cli:
                with self.assertRaises(ValueError):
                    launch.launch(self.args)
                cli.assert_not_called()

    def test_unrelated_removal_does_not_invalidate_pinned_collector(self):
        unrelated = self.worktree(OTHER, 'old')
        gate, process, result, _ = self.held_collector(self.args)
        self.git('worktree', 'remove', '--force', str(unrelated))
        gate.touch()
        process.join(10)
        self.assertEqual(json.loads(result.read_text())['outcome'], 'completed')

    def test_own_identity_replacement_or_unlink_fails_closed(self):
        for change in ('marker', 'path', 'cwd', 'backref', 'unlink'):
            with self.subTest(change=change):
                self.setUp()
                gate, process, result, receipt = self.held_collector(self.args)
                identity = json.loads(receipt.read_text())['identity']
                path, admin = Path(identity['cwd']), Path(identity['git_dir'])
                if change == 'unlink':
                    self.git('worktree', 'remove', '--force', str(path))
                elif change == 'cwd':
                    path.rename(path.with_name('old-worker'))
                    path.mkdir()
                    (path / '.git').write_text('gitdir: ' + str(admin) + '\n')
                else:
                    target = {'marker': admin / 'codex-thread.json', 'path': path / '.git',
                              'backref': admin / 'gitdir'}[change]
                    replacement = target.with_name(target.name + '.replacement')
                    replacement.write_bytes(target.read_bytes())
                    replacement.replace(target)
                gate.touch()
                process.join(10)
                data = json.loads(result.read_text())
                self.assertEqual(data['outcome'], 'ambiguous')
                self.assertNotIn('identity', data)

    def test_option_looking_prompts_are_one_literal_argument(self):
        for prompt in ('--help', '--model=unrequested-model',
                       '--config=sandbox_mode="danger-full-access"'):
            with self.subTest(prompt=prompt):
                self.message.write_text(prompt)
                with self.fake() as process:
                    result = launch.launch(self.args)
                process.assert_called_once()
                argv = process.call_args.args[0]
                separator = argv.index('--')
                self.assertEqual(argv[:separator], [
                    'codex', '--approve-for-me', 'exec', '--worktree', '--json',
                    '-c', 'model_reasoning_effort="medium"'])
                self.assertEqual(argv[separator + 1:], [prompt])
                self.assertEqual(argv.count('--'), 1)
                self.assertEqual(result['outcome'], 'completed')
                self.args.issue += 1
                self.args.operation = str(uuid.uuid4())
                self.git('worktree', 'remove', '--force', str(Path(self.temp.name) / 'worker'))

    def test_verified_identity_private_redacted_receipts(self):
        result = self.run_fake()
        self.assertEqual(result['outcome'], 'completed')
        self.assertTrue(result['start_acknowledged'])
        self.assertFalse(result['task_completion_verified'])
        self.assertEqual(result['identity']['thread_id'], THREAD)
        self.assertEqual(result['identity']['cwd'], str(Path(self.temp.name) / 'worker'))
        directory = Path(result['receipt_path']).parent
        self.assertEqual(directory.stat().st_mode & 0o777, 0o700)
        for path in directory.iterdir():
            self.assertEqual(path.stat().st_mode & 0o777, 0o600)
            self.assertNotIn(SECRET, path.read_text())
        snapshot = directory / (self.args.operation + '.before.json')
        self.assertEqual(len(json.loads(snapshot.read_text())['worktrees']), 1)
        events = (directory / (self.args.operation + '.events.jsonl')).read_text()
        self.assertNotIn('item.completed', events)

    def test_duplicate_operation_and_new_id_same_issue_never_launch(self):
        self.run_fake(rc=1)
        with patch.object(launch, 'launch_process') as popen:
            with self.assertRaises(FileExistsError):
                launch.launch(self.args)
            self.args.operation = str(uuid.uuid4())
            with self.assertRaises(FileExistsError):
                launch.launch(self.args)
            popen.assert_not_called()

    def test_mismatch_and_multiple_new_worktrees(self):
        for kwargs in ({'owner': OTHER}, {'extra': True}, {'owner': None}):
            with self.subTest(kwargs=kwargs):
                self.setUp()  # Independent repo: uncertain creation is permanently exclusive.
                with self.fake(**kwargs):
                    result = launch.launch(self.args)
                self.assertEqual(result['outcome'], 'ambiguous')
                self.assertNotIn('identity', result)
                # Fresh fixture/issue for the next simulated independent operation.
                self.args.issue += 1
                self.args.operation = str(uuid.uuid4())
                for row in launch.owners.inventory(self.root)['worktrees'][1:]:
                    self.git('worktree', 'remove', '--force', row['path'])

    def test_nonzero_failed_and_pending_not_completion(self):
        result = self.run_fake(rc=3)
        self.assertEqual(result['outcome'], 'failed')
        self.assertEqual(result['exit_code'], 3)

    def test_failure_and_error_payload_redaction(self):
        data = '\n'.join(json.dumps(v) for v in [
            {'type': 'thread.started', 'thread_id': THREAD}, {'type': 'turn.started'},
            {'type': 'error', 'message': SECRET}, {'type': 'turn.failed', 'error': {'message': SECRET}}]) + '\n'
        result = self.run_fake(data=data)
        self.assertEqual(result['outcome'], 'failed')
        for path in Path(result['receipt_path']).parent.iterdir():
            self.assertNotIn(SECRET, path.read_text())

    def test_pending_without_terminal(self):
        result = self.run_fake(data=json.dumps({'type': 'thread.started', 'thread_id': THREAD}) + '\n')
        self.assertEqual(result['outcome'], 'pending')

    def test_malformed_oversized_duplicate_and_out_of_order_events(self):
        for raw in ('not JSON\n', '{"type":"error","type":"turn.completed"}\n',
                    '{"type":"turn.completed"}\n', 'x' * (launch.MAX_LINE + 1) + '\n',
                    '{"type":"thread.started","thread_id":"client-new-thread:foo"}\n',
                    '{"type":"unknown"}\n', '{"type":"error"}',
                    '{"type":"item.completed","item":{}}\n'):
            with self.subTest(raw=raw[:70]):
                self.setUp()
                result = self.run_fake(data=raw)
                self.assertEqual(result['outcome'], 'ambiguous')
                self.assertFalse(result['protocol_valid'])
                self.args.issue += 1
                self.args.operation = str(uuid.uuid4())
                self.git('worktree', 'remove', '--force', str(Path(self.temp.name) / 'worker'))

    def test_message_permissions_size_symlink_and_authority(self):
        for invalid in ('public', 'oversize', 'symlink', 'unauthorized'):
            with self.subTest(invalid=invalid):
                self.message.chmod(0o600)
                self.message.write_text('authorized')
                self.args.authorized_manager = True
                if invalid == 'public':
                    self.message.chmod(0o644)
                elif invalid == 'oversize':
                    self.message.write_text('x' * 32769)
                elif invalid == 'symlink':
                    target = self.message.with_name('target')
                    self.message.rename(target)
                    self.message.symlink_to(target)
                else:
                    self.args.authorized_manager = False
                with patch.object(launch, 'launch_process') as popen:
                    with self.assertRaises(ValueError):
                        launch.launch(self.args)
                    popen.assert_not_called()
                if self.message.is_symlink():
                    self.message.unlink()
                    target.rename(self.message)

    def test_foreign_repo_and_registry(self):
        self.git('remote', 'set-url', 'origin', 'https://example.invalid/foreign')
        with self.assertRaises(ValueError):
            launch.launch(self.args)

    def test_ack_timeout_keeps_draining_without_relaunch(self):
        with patch.object(launch.time, 'monotonic', side_effect=[0, 31, 32, 33, 34, 35]):
            result = self.run_fake(data=json.dumps({'type': 'error', 'message': SECRET}) + '\n')
        self.assertEqual(result['observation'], 'ack-timeout')
        self.assertEqual(result['outcome'], 'ambiguous')

    def test_interrupt_does_not_signal_or_restart_child(self):
        import signal
        selector_class = launch.selectors.DefaultSelector
        class InterruptSelector(selector_class):
            def select(self, timeout=None):
                signal.raise_signal(signal.SIGTERM)
                return super().select(timeout)
        with patch.object(launch.selectors, 'DefaultSelector', InterruptSelector):
            result = self.run_fake()
        self.assertEqual(result['observation'], 'interrupted')
        self.assertEqual(result['outcome'], 'completed')
        self.assertFalse(result['task_completion_verified'])

    def test_registry_symlink_foreign_binding_and_root_subdirectory(self):
        target = self.registry.with_name('real.json')
        self.registry.rename(target)
        self.registry.symlink_to(target)
        with self.assertRaises(ValueError):
            launch.launch(self.args)
        self.registry.unlink()
        target.rename(self.registry)
        self.registry.write_text(json.dumps({'repository': 'foreign', 'workers': {}, 'workerWorktrees': {}}))
        with self.assertRaises(ValueError):
            launch.launch(self.args)
        self.args.root = self.registry.parent
        with self.assertRaises(ValueError):
            launch.launch(self.args)

    def test_parser_byte_and_event_budgets(self):
        for budget in ('MAX_BYTES', 'MAX_EVENTS'):
            self.setUp()
            with patch.object(launch, budget, 1):
                result = self.run_fake()
            self.assertEqual(result['outcome'], 'ambiguous')
            self.assertNotIn('identity', result)
            self.args.issue += 1
            self.args.operation = str(uuid.uuid4())
            self.git('worktree', 'remove', '--force', str(Path(self.temp.name) / 'worker'))

    def test_unsafe_message_ancestor(self):
        unsafe = Path(self.temp.name) / 'unsafe'
        unsafe.mkdir(mode=0o777)
        unsafe.chmod(0o777)
        self.message.rename(unsafe / 'message')
        self.args.message_file = unsafe / 'message'
        with self.assertRaises(ValueError):
            launch.launch(self.args)

    def test_primary_owner_cannot_satisfy_launch_identity(self):
        admin = Path(self.git('rev-parse', '--absolute-git-dir').decode().strip())
        (admin / 'codex-thread.json').write_text(json.dumps({'version': 1, 'ownerThreadId': THREAD}))
        result = self.run_fake(owner=None)
        self.assertEqual(result['outcome'], 'ambiguous')
        self.assertNotIn('identity', result)

    def test_spawn_failure_preserves_uncertain_receipt(self):
        with patch.object(launch, 'launch_process', side_effect=OSError(SECRET)):
            with self.assertRaises(OSError):
                launch.launch(self.args)
        directory = self.root / '.build-cache/management/worker-control'
        receipt = json.loads((directory / (self.args.operation + '.json')).read_text())
        self.assertEqual(receipt['outcome'], 'ambiguous')
        self.assertNotIn(SECRET, json.dumps(receipt))


if __name__ == '__main__':
    unittest.main()
