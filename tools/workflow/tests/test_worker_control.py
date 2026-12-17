"""Offline: temporary Git repositories and synthetic Unix WebSocket daemon only."""
import argparse
import base64
from contextlib import contextmanager
import errno
import hashlib
import io
import json
import os
import select
from pathlib import Path
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import worker_control as control

OWNER = '01234567-1234-7123-8123-0123456789ab'
OTHER = '01234567-1234-7123-8123-0123456789ac'
OP = '01234567-1234-7123-8123-0123456789ad'


def packet(raw, opcode=1, final=True):
    if isinstance(raw, dict):
        raw = json.dumps(raw).encode()
    size = len(raw)
    prefix = bytes([(128 if final else 0) | opcode, size if size < 126 else 126 if size < 65536 else 127])
    if size >= 126:
        prefix += struct.pack('!H' if size < 65536 else '!Q', size)
    return prefix + raw


def read_exact(sock, size):
    raw = b''
    while len(raw) < size:
        chunk = sock.recv(size - len(raw))
        if not chunk:
            raise EOFError()
        raw += chunk
    return raw


def client_frame(sock):
    a, b = read_exact(sock, 2)
    if not b & 128:
        raise AssertionError('client frame must be masked')
    size = b & 127
    if size == 126:
        size = struct.unpack('!H', read_exact(sock, 2))[0]
    elif size == 127:
        size = struct.unpack('!Q', read_exact(sock, 8))[0]
    mask = read_exact(sock, 4)
    raw = read_exact(sock, size)
    return a & 15, bytes(c ^ mask[i % 4] for i, c in enumerate(raw))


class Daemon:
    def __init__(self, directory, handler=None, handshake='good', fragmented=False):
        self.path = directory / 'daemon.sock'
        self.listener = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self.listener.bind(str(self.path))
        os.chmod(self.path, 0o600)
        info = self.path.lstat()
        self.path_identity = (info.st_dev, info.st_ino)
        self.listener.listen()
        self.listener.settimeout(2)
        self.handler, self.handshake, self.fragmented = handler, handshake, fragmented
        self.requests, self.errors, self.pongs = [], [], []
        self.stopping = threading.Event()
        self.wake_read, self.wake_write = socket.socketpair()
        self.thread = threading.Thread(target=self.run, daemon=True)
        self.thread.start()

    def run(self):
        try:
            ready, _, _ = select.select([self.listener, self.wake_read], [], [], 2)
            if self.wake_read in ready:
                return
            if self.listener not in ready:
                raise TimeoutError('offline server received no connection or stop request')
            sock, _ = self.listener.accept()
            with sock:
                # A connection may already be queued when close() requests stop.
                if self.stopping.is_set():
                    return
                sock.settimeout(2)
                request = b''
                while not request.endswith(b'\r\n\r\n'):
                    request += read_exact(sock, 1)
                key = next(line.split(b': ', 1)[1] for line in request.split(b'\r\n') if line.startswith(b'Sec-WebSocket-Key:'))
                accept = base64.b64encode(hashlib.sha1(key + control.GUID.encode()).digest())
                response = (b'HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: keep-alive, Upgrade\r\nSec-WebSocket-Accept: ' + accept + b'\r\n\r\n')
                if self.handshake == 'bad-accept':
                    response = response.replace(accept, b'wrong')
                elif self.handshake == 'bad-status':
                    response = response.replace(b'101', b'200')
                elif self.handshake == 'oversize':
                    response = b'X' * 17000
                elif self.handshake == 'duplicate':
                    response = response.replace(b'\r\n\r\n', b'\r\nUpgrade: websocket\r\n\r\n')
                # Exercise split HTTP headers and a reply coalesced with following frames.
                sock.sendall(response[:10])
                sock.sendall(response[10:])
                if self.handshake != 'good':
                    return
                while True:
                    opcode, raw = client_frame(sock)
                    if opcode == 10:
                        self.pongs.append(raw)
                        continue
                    obj = json.loads(raw)
                    self.requests.append(obj)
                    if obj['method'] == 'initialize':
                        self.reply(sock, {'id': obj['id'], 'result': {'userAgent': 'offline'}})
                    elif obj['method'] == 'initialized':
                        if obj.get('params') != {}:
                            raise AssertionError('observed server requires explicit empty params')
                    elif self.handler:
                        self.handler(self, sock, obj)
        except (EOFError, BrokenPipeError, ConnectionResetError):
            pass
        except Exception as exc:
            self.errors.append(exc)

    def reply(self, sock, obj):
        raw = json.dumps(obj).encode()
        if self.fragmented:
            cut = len(raw) // 2
            sock.sendall(packet(raw[:cut], final=False) + packet(b'probe', opcode=9) + packet(raw[cut:], opcode=0))
        else:
            sock.sendall(packet(raw))

    def close(self):
        # Wake only our private descriptor: the public path may be replaced by
        # an identity/security test. Never connect to or unlink its replacement.
        self.stopping.set()
        try:
            self.wake_write.sendall(b'stop')
            self.thread.join(3)
        finally:
            self.listener.close()
            self.wake_read.close()
            self.wake_write.close()
            try:
                info = self.path.lstat()
            except FileNotFoundError:
                info = None
            if info is not None and (info.st_dev, info.st_ino) == self.path_identity:
                self.path.unlink()
        if self.thread.is_alive():
            raise AssertionError('offline server did not stop')
        if self.errors:
            raise self.errors[0]


class DaemonShutdownTests(unittest.TestCase):
    def close_while_accept_paused(self, accept_error=None, replacement=None):
        entered, release = threading.Event(), threading.Event()
        close_errors = []
        real_accept = socket.socket.accept

        def paused_accept(listener):
            entered.set()
            if not release.wait(3):
                raise AssertionError('accept regression was not released')
            if accept_error is not None:
                raise accept_error
            return real_accept(listener)

        with tempfile.TemporaryDirectory(prefix='lv-offline-shutdown-') as directory:
            with mock.patch.object(socket.socket, 'accept', paused_accept), \
                    socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as client, \
                    socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as replacement_listener:
                daemon = Daemon(Path(directory))
                def close():
                    try:
                        daemon.close()
                    except Exception as exc:
                        close_errors.append(exc)
                closer = threading.Thread(target=close, daemon=True)
                try:
                    # Queue a connection on the original listener so select is
                    # ready, then hold the actual accept until stop is requested.
                    client.connect(str(daemon.path))
                    self.assertTrue(entered.wait(3), 'server did not reach accept')
                    if replacement is not None:
                        daemon.path.unlink()
                        if replacement == 'file':
                            daemon.path.write_text('replacement')
                        else:
                            replacement_listener.bind(str(daemon.path))
                            replacement_listener.listen()
                    closer.start()
                    self.assertTrue(daemon.stopping.wait(3), 'close did not request stop')
                    # Force teardown to precede the actual accept syscall. Closing
                    # the listener first (the old implementation) is invalid here.
                    self.assertNotEqual(daemon.listener.fileno(), -1)
                finally:
                    release.set()
                    if closer.ident is None:
                        closer.start()
                    closer.join(5)
                    daemon.thread.join(5)
                    self.assertFalse(closer.is_alive(), 'close did not finish')
                    self.assertFalse(daemon.thread.is_alive(), 'server did not finish')
                self.assertEqual(daemon.path.exists(), replacement is not None)
                if replacement == 'listener':
                    replacement_listener.setblocking(False)
                    with self.assertRaises(BlockingIOError):
                        replacement_listener.accept()  # No teardown connection.
                elif replacement == 'file':
                    self.assertEqual(daemon.path.read_text(), 'replacement')
                self.assertEqual(daemon.listener.fileno(), -1)
                self.assertEqual(daemon.wake_read.fileno(), -1)
                self.assertEqual(daemon.wake_write.fileno(), -1)
                return daemon, close_errors

    def test_close_before_accept_uses_wakeup_not_closed_descriptor(self):
        daemon, errors = self.close_while_accept_paused()
        self.assertEqual(errors, [])
        self.assertEqual(daemon.errors, [])
        self.assertEqual(daemon.requests, [])

    def test_replaced_path_is_not_contacted_or_unlinked(self):
        for replacement in ['file', 'listener']:
            with self.subTest(replacement=replacement):
                daemon, errors = self.close_while_accept_paused(replacement=replacement)
                self.assertEqual(errors, [])
                self.assertEqual(daemon.errors, [])

    def test_stop_without_client_or_public_path(self):
        with tempfile.TemporaryDirectory(prefix='lv-offline-wakeup-') as directory:
            daemon = Daemon(Path(directory))
            daemon.path.unlink()
            daemon.close()
            self.assertFalse(daemon.thread.is_alive())
            self.assertEqual(daemon.errors, [])

    def test_accept_ebadf_during_stop_still_propagates(self):
        failure = OSError(errno.EBADF, 'synthetic genuine accept failure')
        daemon, errors = self.close_while_accept_paused(failure)
        self.assertEqual(errors, [failure])
        self.assertEqual(daemon.errors, [failure])

    def test_handler_error_still_propagates(self):
        failure = RuntimeError('synthetic server handler failure')
        def handler(daemon, sock, request):
            raise failure
        with tempfile.TemporaryDirectory(prefix='lv-offline-handler-') as directory:
            daemon = Daemon(Path(directory), handler)
            ws = None
            try:
                ws = control.WebSocket(daemon.path, timeout=1)
                with self.assertRaises(ValueError):
                    ws.rpc('thread/read', {})
            finally:
                if ws:
                    ws.close()
                with self.assertRaises(RuntimeError) as raised:
                    daemon.close()
            self.assertIs(raised.exception, failure)


class Fixture(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix='lv203-')
        self.directory = Path(self.temp.name)
        self.root = self.directory / 'repo'
        self.worktree = self.directory / 'worker'
        self.root.mkdir()
        self.git(self.root, 'init', '-q')
        self.git(self.root, 'remote', 'add', 'origin', 'https://github.com/humor4fun/Living-Villages.git')
        self.git(self.root, '-c', 'user.name=Offline', '-c', 'user.email=offline@example.invalid', 'commit', '--allow-empty', '-qm', 'fixture')
        self.git(self.root, 'worktree', 'add', '-qb', 'worker', str(self.worktree))
        self.admin = Path(self.git(self.worktree, 'rev-parse', '--absolute-git-dir').strip())
        self.marker = self.admin / 'codex-thread.json'
        self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OWNER}))
        self.registry = self.directory / 'registry.json'
        self.data = {'repository': 'humor4fun/Living-Villages', 'workers': {'203': OWNER},
                     'workerWorktrees': {'203': str(self.worktree)}}
        self.registry.write_text(json.dumps(self.data))
        self.target = control.selected(self.root, self.registry, '203')
        self.message = self.directory / 'message.txt'
        self.message.write_text('Perform only the authorized offline task.\n')
        self.args = argparse.Namespace(root=self.root, registry=self.registry, worker='203', socket=None,
                                      action='start', authorized_manager=True, authorization='synthetic human grant',
                                      exclusive_control=True, operation=OP, message_file=self.message)
        self.state = 'idle'
        self.reads = 0

    def tearDown(self):
        self.temp.cleanup()

    @staticmethod
    def git(root, *args):
        return subprocess.check_output(['git', '-C', str(root), *args], stderr=subprocess.PIPE).decode()

    def reply(self, daemon, sock, request):
        if request['method'] == 'thread/read':
            self.assertEqual(request['params'], {'threadId': OWNER, 'includeTurns': False})
            self.reads += 1
            status = {'type': self.state}
            if self.state == 'active':
                status['activeFlags'] = []
            if self.state == 'waiting-approval':
                status = {'type': 'active', 'activeFlags': ['waitingOnApproval']}
            daemon.reply(sock, {'id': request['id'], 'result': {'thread': {'id': OWNER,
                         'cwd': str(self.worktree), 'status': status, 'preview': 'PRIVATE', 'turns': []}}})
        elif request['method'] == 'turn/start':
            self.assertEqual(set(request['params']), {'threadId', 'input', 'effort'})
            self.assertEqual(request['params']['effort'], 'medium')
            daemon.reply(sock, {'id': request['id'], 'result': {'turn': {'id': 'synthetic-turn', 'status': 'inProgress'}}})
        else:
            self.fail('unexpected method')

    @contextmanager
    def connected(self, handler=None, **kwargs):
        daemon = Daemon(self.directory, handler or self.reply, **kwargs)
        ws = None
        try:
            self.args.socket = daemon.path
            ws = control.WebSocket(daemon.path, timeout=1)
            yield daemon, ws
        finally:
            if ws:
                ws.close()
            daemon.close()

    def receipt(self):
        return json.loads((self.root / '.build-cache/management/worker-control' / (OP + '.json')).read_text())


class OwnershipTests(Fixture):
    def test_selected_exact_owner(self):
        self.assertEqual(self.target['thread_id'], OWNER)
        self.assertEqual(self.target['cwd'], str(self.worktree))

    def test_unknown_worker(self):
        with self.assertRaises(ValueError):
            control.selected(self.root, self.registry, 'unknown')

    def test_registry_mismatches(self):
        for change in ['repository', 'keys', 'owner', 'path', 'duplicate', 'primary']:
            with self.subTest(change=change):
                data = json.loads(json.dumps(self.data))
                if change == 'repository':
                    data['repository'] = 'foreign/repo'
                elif change == 'keys':
                    data['workerWorktrees'] = {}
                elif change == 'owner':
                    data['workers']['203'] = OTHER
                elif change == 'path':
                    data['workerWorktrees']['203'] = str(self.directory)
                elif change == 'duplicate':
                    data['workers']['204'] = OWNER
                    data['workerWorktrees']['204'] = str(self.worktree)
                else:
                    data['workerWorktrees']['203'] = str(self.root)
                self.registry.write_text(json.dumps(data))
                with self.assertRaises(ValueError):
                    control.selected(self.root, self.registry, '203')

    def test_marker_symlink_version_owner(self):
        for marker in [{'version': 2, 'ownerThreadId': OWNER}, {'version': True, 'ownerThreadId': OWNER},
                       {'version': 1, 'ownerThreadId': OTHER}, {'version': 1, 'ownerThreadId': 'client-new-thread:fake'}]:
            self.marker.write_text(json.dumps(marker))
            with self.assertRaises(ValueError):
                control.selected(self.root, self.registry, '203')
        self.marker.unlink()
        self.marker.symlink_to(self.registry)
        with self.assertRaises(ValueError):
            control.selected(self.root, self.registry, '203')

    def test_foreign_git_worktree(self):
        foreign = self.directory / 'foreign'
        foreign.mkdir()
        self.git(foreign, 'init', '-q')
        self.data['workerWorktrees']['203'] = str(foreign)
        self.registry.write_text(json.dumps(self.data))
        with self.assertRaises(ValueError):
            control.selected(self.root, self.registry, '203')

    def test_foreign_root_origin(self):
        self.git(self.root, 'remote', 'set-url', 'origin', 'https://example.invalid/foreign.git')
        with self.assertRaises(ValueError):
            control.selected(self.root, self.registry, '203')

    def test_backreference_mismatch(self):
        (self.admin / 'gitdir').write_text(str(self.root / '.git'))
        with self.assertRaises(ValueError):
            control.selected(self.root, self.registry, '203')

    def test_other_markers_are_not_read(self):
        other = self.directory / 'other'
        self.git(self.root, 'worktree', 'add', '-qb', 'other', str(other))
        # An unselected worktree's malformed ownership must not cause a scan/read.
        admin = Path(self.git(other, 'rev-parse', '--absolute-git-dir').strip())
        (admin / 'codex-thread.json').write_text('not json')
        self.assertEqual(control.selected(self.root, self.registry, '203'), self.target)


class TransportTests(Fixture):
    def test_fragment_ping_and_empty_params(self):
        with self.connected(fragmented=True) as (daemon, ws):
            result = control.snapshot(ws, self.target)
            self.assertEqual(result['state'], 'idle')
            self.assertNotIn('PRIVATE', json.dumps(result))
        self.assertIn(b'probe', daemon.pongs)
        self.assertEqual(daemon.requests[1], {'method': 'initialized', 'params': {}})

    def test_handshake_rejected(self):
        for handshake in ['bad-accept', 'bad-status', 'oversize', 'duplicate']:
            with self.subTest(handshake=handshake), self.assertRaises((ValueError, OSError)):
                with self.connected(handshake=handshake):
                    self.fail('bad handshake accepted')

    def test_invalid_frames(self):
        frames = [b'\x81\x7f' + struct.pack('!Q', control.MAX_MESSAGE + 1),
                  b'\x81\x80', b'\xc1\x00', packet(b'x', opcode=0), packet(b'x', opcode=2),
                  packet(b'bad', opcode=9, final=False), packet(b'\xff'), packet(b'[]'),
                  packet(b'{"id":3,"id":4}'), b'\x81\x7e\x00\x01', packet(b'', opcode=8),
                  packet(b'a', final=False) + packet(b'b', opcode=1)]
        for frame in frames:
            def handler(daemon, sock, request):
                sock.sendall(frame)
            with self.subTest(frame=frame[:10]), self.assertRaises(ValueError):
                with self.connected(handler) as (_, ws):
                    control.snapshot(ws, self.target)

    def test_timeout_and_eof_are_unknown(self):
        def handler(daemon, sock, request):
            time.sleep(0.06)
        with self.connected(handler) as (_, ws):
            ws.deadline = time.monotonic() + 0.02
            with self.assertRaises(TimeoutError):
                control.snapshot(ws, self.target)

    def test_absolute_deadline_bounds_ping_stream(self):
        def handler(daemon, sock, request):
            for _ in range(50):
                sock.sendall(packet(b'p', opcode=9))
                time.sleep(0.002)
        with self.connected(handler) as (_, ws):
            ws.deadline = time.monotonic() + 0.02
            with self.assertRaises(TimeoutError):
                control.snapshot(ws, self.target)

    def test_invalid_timeout(self):
        for value in [0, -1, float('nan'), float('inf'), 31]:
            with self.assertRaises(ValueError):
                control.WebSocket(self.directory / 'missing', value)

    def test_socket_validation(self):
        plain = self.directory / 'plain'
        plain.write_text('not socket')
        with self.assertRaises(ValueError):
            control.trusted_socket(plain)
        with self.connected() as (daemon, _):
            link = self.directory / 'link'
            link.symlink_to(daemon.path)
            with self.assertRaises(ValueError):
                control.trusted_socket(link)
            os.chmod(daemon.path, 0o666)
            with self.assertRaises(ValueError):
                control.trusted_socket(daemon.path)

    def test_wrong_peer_uid(self):
        with mock.patch.object(control.os, 'getuid', return_value=os.getuid() + 1):
            with self.assertRaises(ValueError):
                control.trusted_socket(self.root)

    def test_peer_uid_checked_after_connect(self):
        daemon = Daemon(self.directory)
        try:
            # Keep real path ownership, simulate a different socket peer UID.
            real_unpack = struct.unpack
            def unpack(fmt, raw):
                return (1, os.getuid() + 1, 1) if fmt == '3i' else real_unpack(fmt, raw)
            with mock.patch.object(control.struct, 'unpack', side_effect=unpack), self.assertRaises(ValueError):
                control.WebSocket(daemon.path, 1)
        finally:
            daemon.close()

    def test_aggregate_fragment_size_and_notification_bounds(self):
        def oversize(daemon, sock, request):
            sock.sendall(packet(b'a' * control.MAX_MESSAGE, final=False) + packet(b'b', opcode=0))
        def flood(daemon, sock, request):
            sock.sendall(packet({'method': 'event', 'params': {}}) * 130)
        for handler in [oversize, flood]:
            with self.subTest(handler=handler.__name__), self.connected(handler) as (_, ws):
                with self.assertRaises(ValueError):
                    control.snapshot(ws, self.target)

    def test_maximum_valid_message_with_interleaved_ping(self):
        def handler(daemon, sock, request):
            reply = {'id': request['id'], 'result': {'thread': {'id': OWNER, 'cwd': str(self.worktree),
                     'status': {'type': 'idle'}}, 'ignored': ''}}
            empty = json.dumps(reply).encode()
            reply['result']['ignored'] = 'x' * (control.MAX_MESSAGE - len(empty))
            raw = json.dumps(reply).encode()
            self.assertEqual(len(raw), control.MAX_MESSAGE)
            sock.sendall(packet(raw[:-1], final=False) + packet(b'ping', opcode=9) + packet(raw[-1:], opcode=0))
        with self.connected(handler) as (_, ws):
            self.assertEqual(control.snapshot(ws, self.target)['state'], 'idle')

    def test_rpc_rejects_malformed_and_server_requests(self):
        for response in [{'id': 999, 'result': {}}, {'id': True, 'result': {}}, {'id': 2},
                         {'id': 2, 'result': {}, 'error': {}}, {'id': 2, 'method': 'approval/request', 'params': {}},
                         {'method': 'event'}, {'id': 2, 'error': {'message': 'PRIVATE'}}]:
            def handler(daemon, sock, request):
                daemon.reply(sock, response)
            with self.subTest(response=response), self.assertRaises(ValueError):
                with self.connected(handler) as (_, ws):
                    control.snapshot(ws, self.target)


class StateTests(Fixture):
    def test_state_mapping(self):
        for state, expected in [('idle', 'idle'), ('active', 'active'), ('waiting-approval', 'waiting-approval'),
                                ('notLoaded', 'not-loaded'), ('systemError', 'unknown'), ('future', 'unknown')]:
            self.state = state
            with self.subTest(state=state), self.connected() as (_, ws):
                self.assertEqual(control.snapshot(ws, self.target)['state'], expected)

    def test_malformed_or_wrong_identity(self):
        for thread in [{}, {'id': OTHER, 'cwd': str(self.worktree), 'status': {'type': 'idle'}},
                       {'id': OWNER, 'cwd': str(self.root), 'status': {'type': 'idle'}},
                       {'id': OWNER, 'cwd': str(self.worktree), 'status': {'type': 'active'}},
                       {'id': OWNER, 'cwd': str(self.worktree), 'status': {'type': 'idle', 'activeFlags': ['waitingOnApproval']}}]:
            def handler(daemon, sock, request):
                daemon.reply(sock, {'id': request['id'], 'result': {'thread': thread}})
            with self.subTest(thread=thread), self.assertRaises(ValueError):
                with self.connected(handler) as (_, ws):
                    control.snapshot(ws, self.target)

    def test_default_cli_is_readonly(self):
        daemon = Daemon(self.directory, self.reply)
        try:
            with mock.patch('sys.stdout', new_callable=io.StringIO) as output:
                result = control.main(['--root', str(self.root), '--registry', str(self.registry),
                                       '--worker', '203', '--socket', str(daemon.path)])
            self.assertEqual(result, 0)
            self.assertEqual(json.loads(output.getvalue())['state'], 'idle')
        finally:
            daemon.close()
        self.assertEqual([r['method'] for r in daemon.requests], ['initialize', 'initialized', 'thread/read'])
        self.assertFalse((self.root / '.build-cache').exists())

    def test_waiting_input_or_future_flags_are_unknown(self):
        for flag in ['waitingOnUserInput', 'futureFlag']:
            def handler(daemon, sock, request):
                daemon.reply(sock, {'id': request['id'], 'result': {'thread': {'id': OWNER,
                             'cwd': str(self.worktree), 'status': {'type': 'active', 'activeFlags': [flag]}}}})
            with self.subTest(flag=flag), self.connected(handler) as (_, ws):
                self.assertEqual(control.snapshot(ws, self.target)['state'], 'unknown')


class MutationTests(Fixture):
    def test_start_receipt_and_never_retry_operation(self):
        with self.connected() as (daemon, ws):
            result = control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            self.assertEqual(result['outcome'], 'started')
            self.assertFalse(result['completed_work'])
            self.assertEqual(self.receipt()['turn_id'], 'synthetic-turn')
            with self.assertRaises(FileExistsError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(sum(r['method'] == 'turn/start' for r in daemon.requests), 1)
        self.assertNotIn(self.message.read_text(), json.dumps(self.receipt()))

    def test_authorization_and_exclusive_control_required(self):
        for field in ['authorized_manager', 'authorization', 'operation', 'message_file', 'exclusive_control']:
            args = argparse.Namespace(**vars(self.args))
            setattr(args, field, None)
            with self.subTest(field=field), self.assertRaises(ValueError):
                control.mutate(args, self.target, None, {'state': 'idle'})

    def test_disallowed_states_never_mutate(self):
        for state in ['active', 'waiting-approval', 'notLoaded', 'systemError', 'future']:
            for action in ['start', 'queue']:
                if action == 'queue' and state == 'active':
                    continue
                self.state = state
                self.args.action = action
                self.args.operation = str(__import__('uuid').uuid4())
                with self.subTest(state=state, action=action), self.connected() as (daemon, ws):
                    with mock.patch.object(control, 'queue_run') as run, self.assertRaises(ValueError):
                        control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
                    run.assert_not_called()
                self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_idle_to_active_race(self):
        def handler(daemon, sock, request):
            self.state = 'idle' if self.reads == 0 else 'active'
            self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'not-sent')
        self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_status_notification_race_even_if_idle_again(self):
        def handler(daemon, sock, request):
            if self.reads:
                sock.sendall(packet({'method': 'thread/status/changed', 'params': {'threadId': OWNER, 'status': {'type': 'active'}}}))
            self.reply(daemon, sock, request)
        with self.connected(handler) as (_, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'not-sent')

    def test_owner_changed_between_read_and_mutation(self):
        with self.connected() as (_, ws):
            first = control.snapshot(ws, self.target)
            self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OTHER}))
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, first)
        self.assertEqual(self.receipt()['outcome'], 'not-sent')

    def test_concurrent_manager_lock(self):
        with control.ledger(self.target, OP):
            with self.assertRaises(ValueError):
                with control.ledger(self.target, OTHER):
                    self.fail('concurrent manager acquired lock')

    def test_private_ledger_symlink_and_existing_operation_refusal(self):
        directory = self.root / '.build-cache/management/worker-control'
        directory.parent.mkdir(parents=True)
        directory.symlink_to(self.directory)
        with self.assertRaises(ValueError):
            with control.ledger(self.target, OP):
                self.fail('symlink ledger accepted')
        directory.unlink()
        directory.mkdir(mode=0o755)
        with self.assertRaises(ValueError):
            with control.ledger(self.target, OP):
                self.fail('public ledger accepted')
        directory.chmod(0o700)
        (directory / (OP + '.json')).write_text('')
        with self.assertRaises(FileExistsError):
            with control.ledger(self.target, OP):
                self.fail('empty uncertain receipt overwritten')

    def test_socket_path_change_prevents_mutation(self):
        with self.connected() as (daemon, ws):
            first = control.snapshot(ws, self.target)
            daemon.path.unlink()
            daemon.path.write_text('replaced')
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, first)
        self.assertEqual(self.receipt()['outcome'], 'not-sent')

    def test_owner_changed_during_second_read(self):
        def handler(daemon, sock, request):
            if self.reads:
                self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OTHER}))
            self.reply(daemon, sock, request)
        with self.connected(handler) as (_, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'not-sent')

    def test_timeout_mutation_ambiguous_no_retry(self):
        def handler(daemon, sock, request):
            if request['method'] == 'turn/start':
                self.assertEqual(self.receipt()['outcome'], 'ambiguous')
                time.sleep(0.06)
            else:
                self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            first = control.snapshot(ws, self.target)
            ws.deadline = time.monotonic() + 0.03
            with self.assertRaises(TimeoutError):
                control.mutate(self.args, self.target, ws, first)
        self.assertEqual(self.receipt()['outcome'], 'ambiguous')
        self.assertEqual(sum(r['method'] == 'turn/start' for r in daemon.requests), 1)

    def test_malformed_or_error_start_is_ambiguous(self):
        for result in [{}, {'turn': {'id': '', 'status': 'inProgress'}}, {'turn': {'id': 'x', 'status': 'completed'}}]:
            self.args.operation = str(__import__('uuid').uuid4())
            def handler(daemon, sock, request):
                if request['method'] == 'turn/start':
                    daemon.reply(sock, {'id': request['id'], 'result': result})
                else:
                    self.reply(daemon, sock, request)
            with self.subTest(result=result), self.connected(handler) as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            path = self.root / '.build-cache/management/worker-control' / (self.args.operation + '.json')
            self.assertEqual(json.loads(path.read_text())['outcome'], 'ambiguous')
            self.assertEqual(sum(r['method'] == 'turn/start' for r in daemon.requests), 1)

    def test_queue_exact_cli_no_resume_or_overrides(self):
        self.args.action = 'queue'
        self.state = 'active'
        with self.connected() as (_, ws), mock.patch.object(control, 'queue_run', return_value=subprocess.CompletedProcess([], 0)) as run:
            result = control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            self.assertEqual(result['outcome'], 'queued')
            argv = run.call_args.args[0]
            self.assertEqual(argv, ['codex', 'queue', '--remote', 'unix://' + str(self.args.socket),
                                   '--thread', OWNER, '--message', self.message.read_text()])
            self.assertEqual(run.call_args.kwargs['cwd'], str(self.worktree))
            self.assertFalse(result['completed_work'])

    def test_queue_failure_timeout_ambiguous_and_single_attempt(self):
        self.args.action = 'queue'
        for failure in [subprocess.CompletedProcess([], 1), subprocess.TimeoutExpired('codex', 1)]:
            self.args.operation = str(__import__('uuid').uuid4())
            with self.connected() as (_, ws):
                kwargs = {'side_effect': failure} if isinstance(failure, Exception) else {'return_value': failure}
                with mock.patch.object(control, 'queue_run', **kwargs) as run:
                    with self.assertRaises((ValueError, subprocess.TimeoutExpired)):
                        control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
                    self.assertEqual(run.call_count, 1)
            path = self.root / '.build-cache/management/worker-control' / (self.args.operation + '.json')
            self.assertEqual(json.loads(path.read_text())['outcome'], 'ambiguous')


class ResumeStartTests(Fixture):
    def setUp(self):
        super().setUp()
        self.state = 'notLoaded'
        self.args.action = 'resume-start'
        self.args.expected_terminal_turn = OTHER
        self.terminal = {'id': OTHER, 'status': 'completed', 'completedAt': 1234567890,
                         'items': [], 'itemsView': 'notLoaded'}
        self.resume_count = 0
        self.turn_reads = 0
        self.policy = {'approvalPolicy': 'on-request', 'approvalsReviewer': 'auto_review',
                       'sandbox': {'type': 'workspaceWrite', 'writableRoots': [str(self.worktree)], 'networkAccess': False},
                       'model': 'configured-default'}

    def reply(self, daemon, sock, request):
        method = request['method']
        if method == 'thread/turns/list':
            self.assertEqual(request['params'], {'threadId': OWNER, 'limit': 1,
                             'sortDirection': 'desc', 'itemsView': 'notLoaded'})
            self.turn_reads += 1
            daemon.reply(sock, {'id': request['id'], 'result': {'data': [self.terminal], 'nextCursor': None}})
        elif method == 'thread/resume':
            self.assertEqual(request['params'], {'threadId': OWNER, 'excludeTurns': True})
            self.assertEqual(self.receipt()['outcome'], 'ambiguous')
            self.assertEqual(self.receipt()['stage'], 'resume')
            self.resume_count += 1
            self.state = 'idle'
            # This expected notification must not hide an intervening active/queue event.
            sock.sendall(packet({'method': 'thread/status/changed',
                                'params': {'threadId': OWNER, 'status': {'type': 'idle'}}}))
            daemon.reply(sock, {'id': request['id'], 'result': {**self.policy, 'cwd': str(self.worktree),
                         'thread': {'id': OWNER, 'cwd': str(self.worktree), 'status': {'type': 'idle'}, 'turns': []}}})
        else:
            super().reply(daemon, sock, request)

    def receipt(self):
        return json.loads((self.root / '.build-cache/management/worker-control' / (self.args.operation + '.json')).read_text())

    def run_resume(self, handler=None):
        with self.connected(handler) as (daemon, ws):
            result = control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        return daemon, result

    def test_completed_unloaded_resume_then_start_preserves_runtime(self):
        daemon, result = self.run_resume()
        self.assertEqual(result['outcome'], 'started')
        self.assertTrue(result['resume_acknowledged'])
        self.assertFalse(result['completed_work'])
        self.assertEqual(result['terminal_turn'], {'id': OTHER, 'status': 'completed', 'completedAt': 1234567890})
        methods = [r['method'] for r in daemon.requests]
        self.assertEqual(methods.count('thread/resume'), 1)
        self.assertEqual(methods.count('turn/start'), 1)
        self.assertLess(methods.index('thread/resume'), methods.index('turn/start'))
        self.assertEqual(self.turn_reads, 3)
        self.assertEqual(self.reads, 4)
        for request in daemon.requests:
            if request['method'] in {'thread/resume', 'turn/start'}:
                self.assertFalse({'model', 'sandbox', 'sandboxPolicy', 'approvalPolicy', 'approvalsReviewer', 'config'} & request['params'].keys())

    def test_terminal_failures_and_interruptions_are_explicitly_resumable(self):
        for status in ['failed', 'interrupted']:
            self.args.operation = str(__import__('uuid').uuid4())
            self.state = 'notLoaded'
            self.terminal['status'] = status
            with self.connected() as (_, ws):
                result = control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            self.assertEqual(result['outcome'], 'started')

    def test_nonterminal_unknown_empty_or_stale_turn_never_resumes(self):
        cases = [dict(self.terminal, status='inProgress'), dict(self.terminal, status='unknown'),
                 dict(self.terminal, completedAt=None), dict(self.terminal, completedAt=True),
                 dict(self.terminal, id=OP), dict(self.terminal, itemsView='full'),
                 dict(self.terminal, items=[{'private': 'must not hydrate'}])]
        for turn in cases:
            self.args.operation = str(__import__('uuid').uuid4())
            self.terminal = turn
            with self.subTest(turn=turn), self.connected() as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            self.assertFalse(any(r['method'] in {'thread/resume', 'turn/start'} for r in daemon.requests))

    def test_missing_terminal_page_and_provider_read_error_refuse_before_resume(self):
        for response in [{'result': {'data': []}}, {'error': {'code': -32600, 'message': 'synthetic provider mismatch', 'data': {'type': 'modelProviderMismatch'}}}]:
            self.args.operation = str(__import__('uuid').uuid4())
            def handler(daemon, sock, request):
                if request['method'] == 'thread/turns/list':
                    daemon.reply(sock, {'id': request['id'], **response})
                else:
                    self.reply(daemon, sock, request)
            with self.subTest(response=response), self.connected(handler) as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            self.assertFalse(any(r['method'] in {'thread/resume', 'turn/start'} for r in daemon.requests))

    def test_resume_requires_explicit_terminal_and_exclusive_control(self):
        for field in ['expected_terminal_turn', 'exclusive_control']:
            args = argparse.Namespace(**vars(self.args))
            setattr(args, field, None)
            with self.subTest(field=field), self.assertRaises(ValueError):
                control.mutate(args, self.target, None, {'state': 'not-loaded'})

    def test_private_cli_inprogress_latest_refused_even_if_not_loaded(self):
        self.terminal['status'] = 'inProgress'
        with self.connected() as (daemon, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'not-sent')
        self.assertEqual(self.resume_count, 0)

    def test_resume_provider_error_ambiguous_single_attempt(self):
        def handler(daemon, sock, request):
            if request['method'] == 'thread/resume':
                daemon.reply(sock, {'id': request['id'], 'error': {'code': -32600, 'message': 'synthetic provider mismatch', 'data': {'type': 'modelProviderMismatch'}}})
            else:
                self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            first = control.snapshot(ws, self.target)
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, first)
            with self.assertRaises(FileExistsError):
                control.mutate(self.args, self.target, ws, first)
        self.assertEqual(self.receipt()['outcome'], 'ambiguous')
        self.assertEqual(self.receipt()['stage'], 'resume')
        self.assertEqual(sum(r['method'] == 'thread/resume' for r in daemon.requests), 1)
        self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_resume_timeout_ambiguous_no_start(self):
        def handler(daemon, sock, request):
            if request['method'] == 'thread/resume':
                time.sleep(0.12)
            else:
                self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            first = control.snapshot(ws, self.target)
            ws.deadline = time.monotonic() + 0.09
            with self.assertRaises(TimeoutError):
                control.mutate(self.args, self.target, ws, first)
        self.assertEqual(self.receipt()['outcome'], 'ambiguous')
        self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_resume_runtime_policy_mismatch_never_changes_permissions(self):
        self.policy['approvalPolicy'] = 'never'
        with self.connected() as (daemon, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'resumed')
        self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_activity_or_terminal_race_after_resume_never_starts_duplicate(self):
        for race in ['active', 'approval', 'notification', 'queue', 'latest-turn']:
            self.args.operation = str(__import__('uuid').uuid4())
            self.state, self.resume_count, self.turn_reads = 'notLoaded', 0, 0
            self.terminal = {'id': OTHER, 'status': 'completed', 'completedAt': 1234567890,
                             'items': [], 'itemsView': 'notLoaded'}
            def handler(daemon, sock, request):
                if self.resume_count:
                    if race == 'active':
                        self.state = 'active'
                    elif race == 'approval':
                        self.state = 'waiting-approval'
                    elif race in {'notification', 'queue'}:
                        method = 'turn/started' if race == 'notification' else 'thread/queue/changed'
                        sock.sendall(packet({'method': method, 'params': {'threadId': OWNER}}))
                    elif race == 'latest-turn':
                        self.terminal['id'] = OP
                self.reply(daemon, sock, request)
            with self.subTest(race=race), self.connected(handler) as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            self.assertEqual(self.receipt()['outcome'], 'resumed')
            self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_start_provider_error_after_resume_keeps_ambiguous_start(self):
        def handler(daemon, sock, request):
            if request['method'] == 'turn/start':
                daemon.reply(sock, {'id': request['id'], 'error': {'code': -32600, 'message': 'synthetic provider mismatch', 'data': {'type': 'modelProviderMismatch'}}})
            else:
                self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        receipt = self.receipt()
        self.assertEqual((receipt['outcome'], receipt['stage']), ('ambiguous', 'start'))
        self.assertTrue(receipt['resume_acknowledged'])
        self.assertEqual(sum(r['method'] == 'turn/start' for r in daemon.requests), 1)

    def test_latest_turn_changes_before_resume(self):
        def handler(daemon, sock, request):
            if request['method'] == 'thread/turns/list' and self.turn_reads:
                self.terminal['status'] = 'inProgress'
            self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'not-sent')
        self.assertFalse(any(r['method'] in {'thread/resume', 'turn/start'} for r in daemon.requests))

    def test_activity_during_final_terminal_check_prevents_resume(self):
        def handler(daemon, sock, request):
            if request['method'] == 'thread/turns/list' and self.turn_reads:
                sock.sendall(packet({'method': 'thread/status/changed',
                                    'params': {'threadId': OWNER, 'status': {'type': 'active', 'activeFlags': []}}}))
            self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'not-sent')
        self.assertFalse(any(r['method'] in {'thread/resume', 'turn/start'} for r in daemon.requests))

    def test_resume_reply_active_foreign_or_malformed_never_starts(self):
        for case in ['active', 'foreign', 'history', 'malformed']:
            self.state = 'notLoaded'
            self.args.operation = str(__import__('uuid').uuid4())
            def handler(daemon, sock, request):
                if request['method'] == 'thread/resume':
                    reply = {**self.policy, 'cwd': str(self.worktree), 'thread': {'id': OWNER,
                             'cwd': str(self.worktree), 'status': {'type': 'idle'}, 'turns': []}}
                    if case == 'active':
                        reply['thread']['status'] = {'type': 'active', 'activeFlags': []}
                    elif case == 'foreign':
                        reply['cwd'] = str(self.root)
                    elif case == 'history':
                        reply['thread']['turns'] = [{'private': 'unexpected hydration'}]
                    else:
                        reply = {}
                    daemon.reply(sock, {'id': request['id'], 'result': reply})
                else:
                    self.reply(daemon, sock, request)
            with self.subTest(case=case), self.connected(handler) as (daemon, ws):
                with self.assertRaises(ValueError):
                    control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
            self.assertEqual(self.receipt()['outcome'], 'resumed' if case == 'active' else 'ambiguous')
            self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_binding_changes_after_resume_never_starts(self):
        def handler(daemon, sock, request):
            if self.resume_count:
                self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OP}))
            self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            with self.assertRaises(ValueError):
                control.mutate(self.args, self.target, ws, control.snapshot(ws, self.target))
        self.assertEqual(self.receipt()['outcome'], 'resumed')
        self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_start_timeout_after_resume_retains_both_stages(self):
        def handler(daemon, sock, request):
            if request['method'] == 'turn/start':
                time.sleep(0.25)
            else:
                self.reply(daemon, sock, request)
        with self.connected(handler) as (daemon, ws):
            first = control.snapshot(ws, self.target)
            ws.deadline = time.monotonic() + 0.2
            with self.assertRaises(TimeoutError):
                control.mutate(self.args, self.target, ws, first)
        self.assertEqual((self.receipt()['outcome'], self.receipt()['stage']), ('ambiguous', 'start'))
        self.assertTrue(self.receipt()['resume_acknowledged'])
        self.assertEqual(sum(r['method'] == 'turn/start' for r in daemon.requests), 1)


class FailedRecoveryTests(Fixture):
    def setUp(self):
        super().setUp()
        self.state = 'systemError'
        self.args.action = 'recover-failed-start'
        self.args.expected_terminal_turn = OTHER
        self.terminal = {'id': OTHER, 'status': 'failed', 'completedAt': 1234567890,
                         'items': [], 'itemsView': 'notLoaded'}
        self.turn_reads = 0

    def receipt(self):
        return json.loads((self.root / '.build-cache/management/worker-control' /
                           (self.args.operation + '.json')).read_text())

    def reply(self, daemon, sock, request):
        if request['method'] == 'thread/turns/list':
            self.assertEqual(request['params'], {'threadId': OWNER, 'limit': 1,
                             'sortDirection': 'desc', 'itemsView': 'notLoaded'})
            self.turn_reads += 1
            daemon.reply(sock, {'id': request['id'], 'result': {'data': [self.terminal]}})
        else:
            if request['method'] == 'turn/start':
                self.assertEqual(self.receipt()['outcome'], 'ambiguous')
                self.assertEqual(self.receipt()['stage'], 'start')
            super().reply(daemon, sock, request)

    def run_recovery(self, handler=None, error=None):
        with self.connected(handler) as (daemon, ws):
            first = control.snapshot(ws, self.target, failed_recovery=True)
            if error:
                with self.assertRaises(error):
                    control.mutate(self.args, self.target, ws, first)
                result = None
            else:
                result = control.mutate(self.args, self.target, ws, first)
        return daemon, result

    def assert_unsent(self, daemon):
        self.assertFalse(any(r['method'] in {'thread/resume', 'turn/start'} for r in daemon.requests))
        self.assertEqual(self.receipt()['outcome'], 'not-sent')

    def fresh_operation(self):
        self.args.operation = str(__import__('uuid').uuid4())

    def test_exact_failed_recovery_payload_and_status_remains_unknown(self):
        daemon, result = self.run_recovery()
        self.assertEqual(result['outcome'], 'started')
        self.assertFalse(result['completed_work'])
        self.assertNotIn('resume_acknowledged', result)
        self.assertEqual(result['terminal_turn'], {'id': OTHER, 'status': 'failed', 'completedAt': 1234567890})
        methods = [r['method'] for r in daemon.requests]
        self.assertNotIn('thread/resume', methods)
        self.assertEqual(methods.count('thread/read'), 4)
        self.assertEqual(methods.count('thread/turns/list'), 2)
        starts = [r['params'] for r in daemon.requests if r['method'] == 'turn/start']
        self.assertEqual(starts, [{'threadId': OWNER, 'effort': 'medium',
                                 'input': [{'type': 'text', 'text': self.message.read_text()}]}])
        with self.connected() as (_, ws):
            self.assertEqual(control.snapshot(ws, self.target)['state'], 'unknown')

    def test_all_authority_and_exact_turn_arguments_required(self):
        for field in ['authorized_manager', 'authorization', 'operation', 'message_file',
                      'exclusive_control', 'expected_terminal_turn']:
            args = argparse.Namespace(**vars(self.args))
            setattr(args, field, None)
            with self.subTest(field=field), self.assertRaises(ValueError):
                control.mutate(args, self.target, None, {'state': 'unknown'})

    def test_nonfailed_stale_or_malformed_metadata(self):
        original = dict(self.terminal)
        for patch in [{'status': s} for s in ['completed', 'interrupted', 'inProgress', 'future']] + [
                {'id': OP}, {'completedAt': None}, {'completedAt': True}, {'completedAt': 0},
                {'completedAt': 1.5}, {'itemsView': 'full'}, {'items': [{'private': 'never read'}]}]:
            self.fresh_operation()
            self.terminal = dict(original, **patch)
            with self.subTest(patch=patch):
                daemon, _ = self.run_recovery(error=ValueError)
                self.assert_unsent(daemon)

    def test_empty_malformed_or_unsupported_terminal_reply(self):
        for reply in [{'result': {'data': []}}, {'result': {'data': [self.terminal, self.terminal]}},
                      {'result': {}}, {'error': {'code': -32601, 'message': 'unsupported'}}]:
            self.fresh_operation()
            def handler(daemon, sock, request):
                if request['method'] == 'thread/turns/list':
                    daemon.reply(sock, {'id': request['id'], **reply})
                else:
                    self.reply(daemon, sock, request)
            daemon, _ = self.run_recovery(handler, ValueError)
            self.assert_unsent(daemon)

    def test_only_exact_runtime_without_flags_is_eligible(self):
        for state in ['idle', 'notLoaded', 'active', 'waiting-approval', 'future', 'unknown']:
            self.fresh_operation()
            self.state = 'systemError'
            def handler(daemon, sock, request):
                if self.reads:
                    self.state = state
                self.reply(daemon, sock, request)
            self.reads = 0
            daemon, _ = self.run_recovery(handler, error=ValueError)
            self.assert_unsent(daemon)
        for flags in [[], ['waitingOnApproval'], ['future']]:
            self.fresh_operation()
            def handler(daemon, sock, request):
                if request['method'] == 'thread/read' and self.reads:
                    daemon.reply(sock, {'id': request['id'], 'result': {'thread': {
                        'id': OWNER, 'cwd': str(self.worktree),
                        'status': {'type': 'systemError', 'activeFlags': flags}}}})
                else:
                    self.reply(daemon, sock, request)
            self.reads, self.state = 0, 'systemError'
            daemon, _ = self.run_recovery(handler, ValueError)
            self.assert_unsent(daemon)

    def test_newer_or_changed_failed_turn_and_final_runtime_race(self):
        for drift in ['id', 'timestamp', 'inProgress', 'active', 'future']:
            self.fresh_operation()
            self.turn_reads, self.reads, self.state = 0, 0, 'systemError'
            self.terminal = {'id': OTHER, 'status': 'failed', 'completedAt': 1234567890,
                             'items': [], 'itemsView': 'notLoaded'}
            def handler(daemon, sock, request):
                if request['method'] == 'thread/turns/list' and self.turn_reads:
                    if drift == 'id':
                        self.terminal['id'] = OP
                    elif drift == 'timestamp':
                        self.terminal['completedAt'] += 1
                    elif drift == 'inProgress':
                        self.terminal['status'] = 'inProgress'
                if request['method'] == 'thread/read' and self.turn_reads and drift in {'active', 'future'}:
                    self.state = drift
                self.reply(daemon, sock, request)
            daemon, _ = self.run_recovery(handler, ValueError)
            self.assert_unsent(daemon)

    def test_any_selected_notification_at_final_metadata_read_refuses(self):
        for method in ['thread/status/changed', 'thread/queue/changed', 'turn/started',
                       'turn/completed', 'item/started', 'thread/closed', 'future/event']:
            self.fresh_operation()
            self.turn_reads = 0
            def handler(daemon, sock, request):
                if request['method'] == 'thread/turns/list' and self.turn_reads:
                    sock.sendall(packet({'method': method, 'params': {'threadId': OWNER,
                                        'status': {'type': 'systemError'}}}))
                self.reply(daemon, sock, request)
            daemon, _ = self.run_recovery(handler, ValueError)
            self.assert_unsent(daemon)

    def test_final_ownership_cwd_or_socket_drift(self):
        for drift in ['owner', 'cwd', 'socket']:
            self.fresh_operation()
            self.turn_reads = 0
            def handler(daemon, sock, request):
                if request['method'] == 'thread/turns/list' and self.turn_reads:
                    if drift == 'owner':
                        self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OTHER}))
                    elif drift == 'socket':
                        daemon.path.unlink()
                        daemon.path.write_text('replacement')
                if request['method'] == 'thread/read' and self.turn_reads and drift == 'cwd':
                    daemon.reply(sock, {'id': request['id'], 'result': {'thread': {
                        'id': OWNER, 'cwd': str(self.root), 'status': {'type': 'systemError'}}}})
                else:
                    self.reply(daemon, sock, request)
            daemon, _ = self.run_recovery(handler, ValueError)
            self.assert_unsent(daemon)
            self.marker.write_text(json.dumps({'version': 1, 'ownerThreadId': OWNER}))
            if drift == 'socket':
                daemon.path.unlink()

    def test_concurrent_manager_and_duplicate_or_empty_operation_refused(self):
        with control.ledger(self.target, OP):
            self.fresh_operation()
            daemon, _ = self.run_recovery(error=ValueError)
            self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))
        self.args.operation = OP
        daemon, _ = self.run_recovery(error=FileExistsError)
        self.assertFalse(any(r['method'] == 'turn/start' for r in daemon.requests))

    def test_uncertain_delivery_is_once_only_and_never_resumes(self):
        for failure in ['error', 'malformed', 'old-turn', 'disconnect', 'timeout']:
            self.fresh_operation()
            def handler(daemon, sock, request):
                if request['method'] != 'turn/start':
                    self.reply(daemon, sock, request)
                else:
                    self.assertEqual(self.receipt()['outcome'], 'ambiguous')
                    if failure == 'error':
                        daemon.reply(sock, {'id': request['id'], 'error': {'code': -32601, 'message': 'unsupported'}})
                    elif failure == 'malformed':
                        daemon.reply(sock, {'id': request['id'], 'result': {}})
                    elif failure == 'old-turn':
                        daemon.reply(sock, {'id': request['id'], 'result': {
                            'turn': {'id': OTHER, 'status': 'inProgress'}}})
                    elif failure == 'disconnect':
                        sock.shutdown(socket.SHUT_RDWR)
                    else:
                        time.sleep(0.1)
            with self.connected(handler) as (daemon, ws):
                first = control.snapshot(ws, self.target, failed_recovery=True)
                if failure == 'timeout':
                    # Exclude test Git/metadata setup time from delivery timeout.
                    real_save = control.verify_failed_start
                    def bounded(*args):
                        real_save(*args)
                        ws.deadline = time.monotonic() + 0.03
                    patch = mock.patch.object(control, 'verify_failed_start', bounded)
                else:
                    patch = mock.patch.object(control, 'MAX_TEXT', control.MAX_TEXT)
                with patch, self.assertRaises((ValueError, OSError)):
                    control.mutate(self.args, self.target, ws, first)
                with self.assertRaises(FileExistsError):
                    control.mutate(self.args, self.target, ws, first)
            self.assertEqual(self.receipt()['outcome'], 'ambiguous')
            self.assertEqual(self.receipt()['stage'], 'start')
            self.assertEqual(sum(r['method'] == 'turn/start' for r in daemon.requests), 1)
            self.assertFalse(any(r['method'] == 'thread/resume' for r in daemon.requests))


if __name__ == '__main__':
    unittest.main()
