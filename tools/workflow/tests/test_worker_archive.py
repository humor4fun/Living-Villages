"""Issue291: offline exact-selected archive boundaries; no live Codex access."""
import argparse
import json
from pathlib import Path
import sys
import time
import unittest
from unittest import mock
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_worker_control import Fixture, OWNER, OTHER, OP, packet, control


class ArchiveTests(Fixture):
    def setUp(self):
        super().setUp()
        self.args.action = 'archive'
        self.args.message_file = None
        self.args.expected_terminal_turn = OTHER
        self.args.expected_completed_at = 1234567890
        self.terminal = {'id': OTHER, 'status': 'completed', 'completedAt': 1234567890,
                         'itemsView': 'notLoaded', 'items': []}
        self.turn_reads = 0
        self.ack = {}

    def receipt(self):
        return json.loads((self.root / '.build-cache/management/worker-control' /
                           (self.args.operation + '.json')).read_text())

    def reply(self, daemon, sock, request):
        method = request['method']
        if method == 'thread/turns/list':
            self.assertEqual(request['params'], {'threadId': OWNER, 'limit': 1,
                             'sortDirection': 'desc', 'itemsView': 'notLoaded'})
            self.turn_reads += 1
            daemon.reply(sock, {'id': request['id'], 'result': {'data': [self.terminal]}})
        elif method == 'thread/archive':
            self.assertEqual(request['params'], {'threadId': OWNER})
            receipt = self.receipt()
            self.assertEqual(receipt['outcome'], 'ambiguous')
            self.assertEqual(receipt['stage'], 'archive')
            self.assertEqual(receipt['terminal_turn'], {k: self.terminal[k] for k in ('id', 'status', 'completedAt')})
            # Archive uses the same exclusion as every existing helper operation.
            with self.assertRaises(ValueError):
                with control.ledger(self.target, str(uuid.uuid4())):
                    self.fail('archive released worker lock before delivery')
            daemon.reply(sock, {'id': request['id'], 'result': self.ack})
        else:
            super().reply(daemon, sock, request)

    def run_archive(self, handler=None):
        with self.connected(handler) as (daemon, ws):
            result = control.archive_completed(self.args, self.target, ws,
                                               control.archive_snapshot(ws, self.target))
        return daemon, result

    def assert_no_archive(self, daemon):
        self.assertFalse(any(r['method'] == 'thread/archive' for r in daemon.requests))

    def test_idle_and_positively_completed_unloaded_exact_one_shot_no_history(self):
        for state in ['idle', 'notLoaded']:
            self.state = state
            self.args.operation = str(uuid.uuid4())
            daemon, result = self.run_archive()
            self.assertEqual(result['outcome'], 'archived')
            self.assertTrue(result['archive_acknowledged'])
            self.assertFalse(result['completed_work'])
            self.assertNotIn('message_sha256', result)
            self.assertNotIn('PRIVATE', json.dumps(result))
            self.assertEqual([r['method'] for r in daemon.requests],
                             ['initialize', 'initialized', 'thread/read', 'thread/read',
                              'thread/turns/list', 'thread/read', 'thread/turns/list', 'thread/archive'])
            with self.assertRaises(FileExistsError):
                self.run_archive()  # Same operation cannot archive twice.

    def test_authorization_exclusivity_message_and_positive_timestamp_required(self):
        for field, value in [('authorized_manager', False), ('authorization', ''),
                             ('authorization', ' '), ('authorization', 'x' * 513),
                             ('operation', None), ('exclusive_control', False),
                             ('expected_terminal_turn', None), ('expected_terminal_turn', 'fake'),
                             ('expected_completed_at', None), ('expected_completed_at', True),
                             ('expected_completed_at', 0), ('expected_completed_at', -1),
                             ('message_file', self.message)]:
            args = argparse.Namespace(**vars(self.args))
            setattr(args, field, value)
            with self.subTest(field=field, value=value), self.assertRaises(ValueError):
                control.archive_completed(args, self.target, None, {})

    def test_reject_active_wait_unknown_and_nonexact_idle(self):
        for status in [{'type': 'active', 'activeFlags': []},
                       {'type': 'active', 'activeFlags': ['waitingOnApproval']},
                       {'type': 'active', 'activeFlags': ['waitingOnUserInput']},
                       {'type': 'systemError'}, {'type': 'future'},
                       {'type': 'idle', 'activeFlags': []}, {'type': 'notLoaded', 'extra': True}]:
            def handler(daemon, sock, request):
                daemon.reply(sock, {'id': request['id'], 'result': {'thread': {
                    'id': OWNER, 'cwd': str(self.worktree), 'status': status}}})
            with self.subTest(status=status), self.connected(handler) as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.archive_snapshot(ws, self.target)
            self.assert_no_archive(daemon)

    def test_only_exact_completed_newest_metadata(self):
        original = dict(self.terminal)
        for key, value in [('id', OP), ('status', 'failed'), ('status', 'interrupted'),
                           ('status', 'inProgress'), ('status', 'unknown'),
                           ('completedAt', None), ('completedAt', True), ('completedAt', 0),
                           ('completedAt', -1), ('completedAt', 1234567891),
                           ('itemsView', 'full'), ('items', [{'private': 'forbidden'}])]:
            self.terminal = dict(original, **{key: value})
            self.args.operation = str(uuid.uuid4())
            with self.subTest(key=key, value=value), self.assertRaises(ValueError):
                self.run_archive()
            self.assertEqual(self.receipt()['outcome'], 'not-sent')

    def test_absent_ambiguous_or_unavailable_history_fails_without_fallback(self):
        for response in [{'result': {'data': []}}, {'result': {'data': [self.terminal] * 2}},
                         {'result': {}}, {'error': {'code': -32601, 'message': 'unavailable'}}]:
            self.args.operation = str(uuid.uuid4())
            def handler(daemon, sock, request):
                if request['method'] == 'thread/turns/list':
                    daemon.reply(sock, {'id': request['id'], **response})
                else:
                    self.reply(daemon, sock, request)
            with self.subTest(response=response), self.connected(handler) as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.archive_completed(self.args, self.target, ws, control.archive_snapshot(ws, self.target))
            self.assert_no_archive(daemon)
            self.assertTrue(all(r['method'] in {'initialize', 'initialized', 'thread/read', 'thread/turns/list'}
                                for r in daemon.requests))
            self.assertEqual(self.receipt()['outcome'], 'not-sent')

    def test_terminal_and_runtime_races_fail_closed(self):
        for race in ['terminal', 'runtime', 'notification', 'owner', 'registry', 'socket']:
            self.args.operation = str(uuid.uuid4())
            self.reads = self.turn_reads = 0
            self.state = 'idle'
            def handler(daemon, sock, request):
                if request['method'] == 'thread/turns/list' and self.turn_reads == 1:
                    if race == 'terminal':
                        self.terminal['completedAt'] += 1
                    elif race == 'runtime':
                        self.state = 'active'
                        sock.sendall(packet({'method': 'thread/status/changed', 'params': {'threadId': OWNER, 'status': {'type': 'active', 'activeFlags': []}}}))
                    elif race == 'notification':
                        sock.sendall(packet({'method': 'turn/completed', 'params': {'threadId': OWNER}}))
                    elif race == 'owner':
                        self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OP}))
                    elif race == 'registry':
                        self.registry.write_text('{}')
                    elif race == 'socket':
                        daemon.path.unlink()
                        daemon.path.write_text('replacement')
                self.reply(daemon, sock, request)
            with self.subTest(race=race), self.connected(handler) as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.archive_completed(self.args, self.target, ws, control.archive_snapshot(ws, self.target))
            self.assert_no_archive(daemon)
            self.assertEqual(self.receipt()['outcome'], 'not-sent')
            self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OWNER}))
            self.registry.write_text(json.dumps(self.data))
            self.target = control.selected(self.root, self.registry, '203')
            self.terminal['completedAt'] = 1234567890
            if daemon.path.exists():
                daemon.path.unlink()  # Only synthetic test replacement.

    def test_changed_state_before_lock_and_foreign_cwd_refused(self):
        for race in ['state', 'cwd']:
            self.args.operation = str(uuid.uuid4())
            with self.connected() as (daemon, ws):
                first = control.archive_snapshot(ws, self.target)
                if race == 'state':
                    self.state = 'notLoaded'
                else:
                    self.target = dict(self.target, cwd=str(self.root))
                with self.assertRaises(ValueError):
                    control.archive_completed(self.args, self.target, ws, first)
            self.assert_no_archive(daemon)
            self.state = 'idle'
            self.target = control.selected(self.root, self.registry, '203')

    def test_timeout_disconnect_error_and_nonempty_ack_stay_ambiguous_once(self):
        for failure in ['timeout', 'disconnect', 'error', None, [], False, {'ok': True}]:
            self.args.operation = str(uuid.uuid4())
            def handler(daemon, sock, request):
                if request['method'] != 'thread/archive':
                    return self.reply(daemon, sock, request)
                self.assertEqual(self.receipt()['outcome'], 'ambiguous')
                if failure == 'timeout':
                    time.sleep(.4)
                elif failure == 'disconnect':
                    sock.shutdown(2)
                elif failure == 'error':
                    daemon.reply(sock, {'id': request['id'], 'error': {'code': -1}})
                else:
                    daemon.reply(sock, {'id': request['id'], 'result': failure})
            with self.subTest(failure=failure), self.connected(handler) as (daemon, ws):
                first = control.archive_snapshot(ws, self.target)
                ws.deadline = time.monotonic() + .3
                with self.assertRaises((ValueError, OSError)):
                    control.archive_completed(self.args, self.target, ws, first)
            self.assertEqual(self.receipt()['outcome'], 'ambiguous')
            self.assertEqual(sum(r['method'] == 'thread/archive' for r in daemon.requests), 1)
            with self.assertRaises(FileExistsError):
                self.run_archive()

    def test_writeahead_failure_never_sends(self):
        with self.connected() as (daemon, ws), mock.patch.object(control.os, 'fsync', side_effect=OSError('offline disk failure')):
            with self.assertRaises(OSError):
                control.archive_completed(self.args, self.target, ws, control.archive_snapshot(ws, self.target))
        self.assert_no_archive(daemon)

    def test_cli_archive_and_legacy_default_dispatch(self):
        args = ['archive', '--root', str(self.root), '--registry', str(self.registry), '--worker', '203',
                '--socket', str(self.directory / 'unused'), '--authorized-manager', '--authorization', 'human',
                '--operation', OP, '--exclusive-control', '--expected-terminal-turn', OTHER,
                '--expected-completed-at', '1234567890']
        with mock.patch.object(control, 'WebSocket') as ws, mock.patch.object(control, 'archive_snapshot', return_value={}), \
                mock.patch.object(control, 'archive_completed', return_value={'outcome': 'archived'}) as archive, \
                mock.patch('sys.stdout'):
            self.assertEqual(control.main(args), 0)
            archive.assert_called_once()
        with mock.patch.object(control, 'WebSocket'), mock.patch.object(control, 'snapshot', return_value={'state': 'idle'}) as snap, \
                mock.patch.object(control, 'archive_completed') as archive, mock.patch('sys.stdout'):
            self.assertEqual(control.main(args[1:9]), 0)
            snap.assert_called_once()
            archive.assert_not_called()


if __name__ == '__main__':
    unittest.main()
