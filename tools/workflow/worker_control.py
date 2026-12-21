#!/usr/bin/env python3
"""Explicit, repository-scoped local Codex fallback. Default: read-only status."""
import argparse
import base64
from contextlib import contextmanager
import fcntl
import hashlib
import json
import math
import os
from pathlib import Path
import socket
import stat
import struct
import subprocess
import sys
import time
from subprocess import run as queue_run

import worktree_owners as owners

MAX_MESSAGE = 1024 * 1024
MAX_TEXT = 32768
GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11'


class ControlError(ValueError):
    pass


def require(ok, message):
    if not ok:
        raise ControlError(message)


def decode(raw):
    def pairs(items):
        result = {}
        for key, value in items:
            require(key not in result, 'duplicate JSON key')
            result[key] = value
        return result
    return json.loads(raw, object_pairs_hook=pairs,
                      parse_constant=lambda _: (_ for _ in ()).throw(ControlError('invalid JSON number')))


def selected(root, registry, worker):
    """Read ownership markers only for the explicitly selected repository worker."""
    root = owners.plain_path(Path(root).absolute())
    remote = os.fsdecode(owners.git(root, 'remote', 'get-url', 'origin')).rstrip('\n')
    require(remote in {'https://github.com/humor4fun/Living-Villages.git',
                       'https://github.com/humor4fun/Living-Villages',
                       'git@github.com:humor4fun/Living-Villages.git'}, 'root is not the Living Villages origin repository')
    data = owners.read_json(registry)
    require(isinstance(data, dict) and data.get('repository') == 'humor4fun/Living-Villages',
            'registry must identify humor4fun/Living-Villages')
    workers, paths = data.get('workers'), data.get('workerWorktrees')
    require(isinstance(workers, dict) and isinstance(paths, dict) and workers.keys() == paths.keys(),
            'registry needs matching workers/workerWorktrees maps')
    require(worker in workers, 'worker is not in the repository registry')
    owner = owners.owner_id(workers[worker])
    path = owners.plain_path(paths[worker])
    require(sum(owners.owner_id(v) == owner for v in workers.values()) == 1 and
            sum(v == paths[worker] for v in paths.values()) == 1,
            'ambiguous registry ownership')
    common = owners.plain_path(os.fsdecode(owners.git(root, 'rev-parse', '--path-format=absolute', '--git-common-dir')).rstrip('\n'))
    rows = owners.records(owners.git(root, 'worktree', 'list', '--porcelain', '-z'))
    require(str(root) in {r['worktree'] for r in rows}, 'root is not a registered repository checkout')
    primary = rows[0]['worktree']
    require(str(path) != primary and sum(r['worktree'] == str(path) for r in rows) == 1,
            'worker must be an isolated registered worktree')
    owners.read_bytes(owners.plain_path(path / '.git'))
    actual_common = owners.plain_path(os.fsdecode(owners.git(path, 'rev-parse', '--path-format=absolute', '--git-common-dir')).rstrip('\n'))
    admin = owners.plain_path(os.fsdecode(owners.git(path, 'rev-parse', '--absolute-git-dir')).rstrip('\n'))
    require(actual_common == common and admin.parent == common / 'worktrees', 'foreign worktree administrative directory')
    require(owners.plain_path(os.fsdecode(owners.read_bytes(admin / 'gitdir').removesuffix(b'\n'))) == path / '.git',
            'worktree administrative backreference mismatch')
    marker = owners.read_json(admin / 'codex-thread.json')
    require(isinstance(marker, dict) and set(marker) == {'version', 'ownerThreadId'} and
            type(marker['version']) is int and marker['version'] == 1 and
            owners.owner_id(marker['ownerThreadId']) == owner, 'worktree owner does not match registry')
    return {'worker': worker, 'thread_id': owner, 'cwd': str(path),
            'common_git_dir': str(common), 'primary': primary}


def trusted_socket(path):
    path = owners.plain_path(path)
    info = path.lstat()
    require(stat.S_ISSOCK(info.st_mode) and info.st_uid == os.getuid(), 'socket must exist and belong to current UID')
    require(not info.st_mode & 0o022, 'socket must not be group/world writable')
    for parent in path.parents:
        mode = parent.stat()
        # A root-owned sticky /tmp is safe; writable nonsticky ancestors are not.
        require(mode.st_uid in {0, os.getuid()} and
                (not mode.st_mode & 0o022 or (mode.st_uid == 0 and mode.st_mode & stat.S_ISVTX)),
                'untrusted socket directory')
    return (info.st_dev, info.st_ino, info.st_uid)


class WebSocket:
    """RFC6455 client with one absolute deadline, bounded headers/messages/events."""
    def __init__(self, path, timeout=8):
        require(math.isfinite(timeout) and 0 < timeout <= 30, 'timeout must be in (0, 30] seconds')
        identity = trusted_socket(path)
        self.path, self.identity = path, identity
        self.deadline = time.monotonic() + timeout
        self.sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self.buf = b''
        self.serial = 0
        self.events = 0
        self.changed = set()
        self.activity = set()
        self.observed = set()
        try:
            self.budget()
            self.sock.connect(str(path))
            require(trusted_socket(path) == identity, 'socket changed during connection')
            require(hasattr(socket, 'SO_PEERCRED'), 'peer UID verification is unavailable on this platform')
            _, uid, _ = struct.unpack('3i', self.sock.getsockopt(socket.SOL_SOCKET, socket.SO_PEERCRED, 12))
            require(uid == os.getuid(), 'daemon peer UID mismatch')
            key = base64.b64encode(os.urandom(16)).decode('ascii')
            self.write(('GET / HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n'
                        'Sec-WebSocket-Version: 13\r\nSec-WebSocket-Key: ' + key + '\r\n\r\n').encode('ascii'))
            while b'\r\n\r\n' not in self.buf:
                require(len(self.buf) < 16384, 'oversize handshake')
                self.fill()
            header, self.buf = self.buf.split(b'\r\n\r\n', 1)
            require(len(header) <= 16384, 'oversize handshake')
            lines = header.decode('ascii').split('\r\n')
            require(lines[0].split(' ', 2)[:2] == ['HTTP/1.1', '101'], 'invalid WebSocket upgrade status')
            headers = {}
            for line in lines[1:]:
                name, sep, value = line.partition(':')
                require(sep and name.lower() not in headers, 'invalid/duplicate upgrade header')
                headers[name.lower()] = value.strip()
            expected = base64.b64encode(hashlib.sha1((key + GUID).encode('ascii')).digest()).decode('ascii')
            require(headers.get('sec-websocket-accept') == expected and headers.get('upgrade', '').lower() == 'websocket' and
                    'upgrade' in {s.strip().lower() for s in headers.get('connection', '').split(',')}, 'invalid WebSocket handshake')
            result = self.rpc('initialize', {'clientInfo': {'name': 'living_villages_manager', 'version': '1'}})
            require(isinstance(result, dict) and isinstance(result.get('userAgent'), str), 'invalid initialize response')
            self.send({'method': 'initialized', 'params': {}})
        except BaseException:
            self.close()
            raise

    def budget(self):
        left = self.deadline - time.monotonic()
        if left <= 0:
            raise TimeoutError('daemon deadline expired')
        self.sock.settimeout(left)

    def write(self, raw):
        self.budget()
        self.sock.sendall(raw)

    def fill(self):
        self.budget()
        raw = self.sock.recv(4096)
        require(raw, 'daemon disconnected')
        self.buf += raw

    def read(self, size):
        while len(self.buf) < size:
            self.fill()
        raw, self.buf = self.buf[:size], self.buf[size:]
        return raw

    def frame(self, raw, opcode=1):
        require(len(raw) <= MAX_MESSAGE, 'oversize outbound message')
        size = len(raw)
        header = bytes([0x80 | opcode, 0x80 | (size if size < 126 else 126 if size < 65536 else 127)])
        if size >= 126:
            header += struct.pack('!H' if size < 65536 else '!Q', size)
        mask = os.urandom(4)
        self.write(header + mask + bytes(b ^ mask[i % 4] for i, b in enumerate(raw)))

    def send(self, value):
        self.frame(json.dumps(value, allow_nan=False, separators=(',', ':')).encode('utf-8'))

    def receive(self):
        parts = bytearray()
        fragmented = False
        while True:
            self.events += 1
            require(self.events <= 512, 'too many daemon frames')
            a, b = self.read(2)
            opcode, final, size = a & 15, bool(a & 128), b & 127
            require(not a & 0x70 and not b & 128, 'reserved bits or masked server frame')
            if size == 126:
                size = struct.unpack('!H', self.read(2))[0]
                require(size >= 126, 'noncanonical frame length')
            elif size == 127:
                size = struct.unpack('!Q', self.read(8))[0]
                require(size >= 65536 and size < 2 ** 63, 'invalid frame length')
            require(size <= MAX_MESSAGE, 'oversize WebSocket frame')
            if opcode in {8, 9, 10}:
                require(final and size <= 125, 'invalid control frame')
                raw = self.read(size)
                if opcode == 8:
                    raise ControlError('daemon closed WebSocket')
                if opcode == 9:
                    self.frame(raw, 10)
                continue
            require((opcode == 1 and not fragmented) or (opcode == 0 and fragmented), 'invalid text fragmentation/opcode')
            require(len(parts) + size <= MAX_MESSAGE, 'oversize WebSocket message')
            parts.extend(self.read(size))
            if final:
                value = decode(parts.decode('utf-8'))
                require(isinstance(value, dict), 'RPC message must be an object')
                return value
            fragmented = True

    def rpc(self, method, params):
        require(method in {'initialize', 'thread/read', 'thread/turns/list', 'thread/resume', 'turn/start', 'thread/archive'}, 'method outside allowlist')
        self.serial += 1
        request = self.serial
        self.send({'id': request, 'method': method, 'params': params})
        for _ in range(128):
            value = self.receive()
            if 'id' in value:
                require(type(value['id']) is int and value['id'] == request and
                        ('result' in value) != ('error' in value) and 'method' not in value, 'unexpected/malformed RPC response or server request')
                require('error' not in value, 'daemon rejected request (no automatic retry)')
                return value['result']
            require(isinstance(value.get('method'), str) and isinstance(value.get('params'), dict), 'malformed RPC notification')
            params = value['params']
            self.observed.add(params.get('threadId'))
            if isinstance(params.get('thread'), dict):
                self.observed.add(params['thread'].get('id'))
            if value['method'] in {'thread/status/changed', 'thread/queue/changed', 'turn/started'}:
                self.changed.add(params.get('threadId'))
                if value['method'] != 'thread/status/changed' or params.get('status') != {'type': 'idle'}:
                    self.activity.add(params.get('threadId'))
            # Never log payloads, respond to approvals, or inspect unrelated thread data.
        raise ControlError('too many daemon notifications')

    def close(self):
        self.sock.close()


def snapshot(ws, target, *, failed_recovery=False):
    reply = ws.rpc('thread/read', {'threadId': target['thread_id'], 'includeTurns': False})
    result = thread_snapshot(reply, target)
    if failed_recovery:
        require(reply['thread']['status'] == {'type': 'systemError'},
                'failed recovery requires exact systemError runtime without flags')
        # Internal precondition token only; status output remains unknown.
        result['state'] = 'failed-system-error'
    return result


def thread_snapshot(reply, target):
    require(isinstance(reply, dict) and isinstance(reply.get('thread'), dict), 'malformed thread reply')
    thread = reply['thread']
    require(thread.get('id') == target['thread_id'] and thread.get('cwd') == target['cwd'], 'daemon thread identity/CWD mismatch')
    status = thread.get('status')
    require(isinstance(status, dict) and isinstance(status.get('type'), str), 'malformed runtime status')
    kind = status['type']
    flags = status.get('activeFlags', [])
    require(isinstance(flags, list) and all(isinstance(x, str) for x in flags), 'malformed active flags')
    if kind == 'active':
        require('activeFlags' in status, 'active status missing flags')
        state = ('waiting-approval' if 'waitingOnApproval' in flags else
                 'unknown' if flags else 'active')
    else:
        require(not flags, 'unexpected inactive flags')
        state = {'idle': 'idle', 'notLoaded': 'not-loaded', 'systemError': 'unknown'}.get(kind, 'unknown')
    return {'worker': target['worker'], 'thread_id': target['thread_id'], 'cwd': target['cwd'], 'state': state}


def terminal_turn(ws, target, expected, *, failed_only=False):
    """Only the selected thread's newest turn metadata; never hydrate item/history pages."""
    reply = ws.rpc('thread/turns/list', {'threadId': target['thread_id'], 'limit': 1,
                   'sortDirection': 'desc', 'itemsView': 'notLoaded'})
    require(isinstance(reply, dict) and isinstance(reply.get('data'), list) and len(reply['data']) == 1,
            'latest terminal turn is unavailable or ambiguous')
    turn = reply['data'][0]
    require(isinstance(turn, dict) and turn.get('id') == expected and
            turn.get('status') in ({'failed'} if failed_only else {'completed', 'failed', 'interrupted'}) and
            type(turn.get('completedAt')) is int and turn['completedAt'] > 0 and
            turn.get('itemsView') == 'notLoaded' and turn.get('items') == [],
            'latest turn must match the expected authoritative terminal metadata; private work may still be active')
    return {key: turn[key] for key in ('id', 'status', 'completedAt')}


def verify_binding(args, target, ws):
    require(selected(args.root, args.registry, args.worker) == target, 'ownership changed during status check')
    require(trusted_socket(ws.path) == ws.identity, 'socket changed before mutation')


def archive_authorization(args):
    """Archive has no message and cannot implicitly become a start/queue action."""
    require(args.authorized_manager and args.authorization and args.authorization.strip() and
            len(args.authorization) <= 512 and args.operation,
            'archive requires explicit human manager authorization and fresh operation UUID')
    owners.owner_id(args.operation)
    require(args.exclusive_control, 'archive requires exclusive sender/executor control')
    owners.owner_id(args.expected_terminal_turn)
    require(type(args.expected_completed_at) is int and args.expected_completed_at > 0,
            'archive requires --expected-completed-at positive integer')
    require(args.message_file is None, 'archive does not accept a message')


def archive_snapshot(ws, target):
    reply = ws.rpc('thread/read', {'threadId': target['thread_id'], 'includeTurns': False})
    result = thread_snapshot(reply, target)
    require(reply['thread']['status'] in ({'type': 'idle'}, {'type': 'notLoaded'}),
            'archive requires exact idle or positively completed not-loaded runtime')
    return result


def archive_completed(args, target, ws, first):
    """Once-only archive under the existing worker lock; never resume or retry."""
    archive_authorization(args)
    operation = owners.owner_id(args.operation)
    expected = {'id': owners.owner_id(args.expected_terminal_turn), 'status': 'completed',
                'completedAt': args.expected_completed_at}
    with ledger(target, operation) as (save, receipt_path):
        receipt = {'version': 1, 'operation': operation, 'action': 'archive',
                   'worker': target['worker'], 'thread_id': target['thread_id'], 'cwd': target['cwd'],
                   'authorization': args.authorization, 'terminal_turn': expected,
                   'outcome': 'not-sent', 'completed_work': False, 'time': time.time()}
        save(receipt)
        try:
            # Repeated exact metadata/state/binding checks remain under the shared lock.
            # An external executor cannot be locked by this daemon: exclusivity is essential.
            for _ in range(2):
                verify_binding(args, target, ws)
                require(archive_snapshot(ws, target) == first, 'worker changed before archive')
                require(terminal_turn(ws, target, expected['id']) == expected,
                        'archive requires exact newest completed turn UUID and timestamp')
            require(target['thread_id'] not in ws.observed,
                    'selected worker activity observed; no archive sent')
            verify_binding(args, target, ws)
            receipt.update(outcome='ambiguous', stage='archive')
            save(receipt)
            reply = ws.rpc('thread/archive', {'threadId': target['thread_id']})
            require(type(reply) is dict and reply == {}, 'archive requires empty acknowledgement; no retry')
            receipt.update(outcome='archived', archive_acknowledged=True)
            save(receipt)
        except BaseException:
            save(receipt)
            raise
        return {**receipt, 'receipt_path': receipt_path}


def failed_runtime(ws, target):
    """An exact recovery precondition, never an idle classification."""
    snapshot(ws, target, failed_recovery=True)


def verify_failed_start(args, target, ws, receipt):
    expected = owners.owner_id(args.expected_terminal_turn)
    failed_runtime(ws, target)
    terminal = terminal_turn(ws, target, expected, failed_only=True)
    verify_binding(args, target, ws)
    failed_runtime(ws, target)
    require(terminal_turn(ws, target, expected, failed_only=True) == terminal,
            'latest failed turn changed before recovery')
    require(target['thread_id'] not in ws.observed,
            'worker activity observed during failed recovery; no start sent')
    verify_binding(args, target, ws)
    receipt['terminal_turn'] = terminal


def resume_for_start(args, target, ws, receipt, save):
    expected = owners.owner_id(args.expected_terminal_turn)
    terminal = terminal_turn(ws, target, expected)
    require(snapshot(ws, target)['state'] == 'not-loaded' and target['thread_id'] not in ws.changed,
            'worker changed before resume; not-loaded is not proof of stopped work')
    require(terminal_turn(ws, target, expected) == terminal, 'latest terminal turn changed before resume')
    require(target['thread_id'] not in ws.changed, 'worker activity observed during final terminal check; no resume sent')
    verify_binding(args, target, ws)
    receipt.update(outcome='ambiguous', stage='resume', terminal_turn=terminal)
    save(receipt)
    reply = ws.rpc('thread/resume', {'threadId': target['thread_id'], 'excludeTurns': True})
    # No config/model/sandbox/reviewer overrides. Treat any invalid reply as ambiguous.
    resumed = thread_snapshot(reply, target)
    require(reply.get('cwd') == target['cwd'] and reply['thread'].get('turns') == [],
            'resume returned foreign CWD or unexpected history')
    receipt.update(outcome='resumed', stage='post-resume-validation', resume_acknowledged=True)
    save(receipt)
    require(reply.get('approvalPolicy') == 'on-request' and reply.get('approvalsReviewer') == 'auto_review' and
            isinstance(reply.get('sandbox'), dict) and reply['sandbox'].get('type') == 'workspaceWrite' and
            isinstance(reply.get('model'), str) and bool(reply['model']),
            'resumed runtime does not confirm the project on-request auto_review workspace-write route; stop without changing permissions')
    require(resumed['state'] == 'idle', 'resumed worker is not idle; no start sent')
    require(terminal_turn(ws, target, expected) == terminal, 'latest turn changed after resume; no start sent')
    require(snapshot(ws, target)['state'] == 'idle' and target['thread_id'] not in ws.activity,
            'worker became active or queued after resume; no start sent')
    verify_binding(args, target, ws)


@contextmanager
def ledger(target, operation, *, releasable=False):
    """One shared repo ledger, nonblocking worker lock, private durable receipts."""
    directory = Path(target['primary']) / '.build-cache/management/worker-control'
    owners.plain_path(directory)
    directory.mkdir(parents=True, mode=0o700, exist_ok=True)
    owners.plain_path(directory)
    require(directory.stat().st_uid == os.getuid() and not directory.stat().st_mode & 0o077,
            'receipt directory must be private and owned by current UID')
    # Hold no-follow directory handles so a pathname swap cannot redirect receipts.
    directory_fd = os.open(directory.anchor, os.O_RDONLY | os.O_DIRECTORY)
    try:
        for part in directory.parts[1:]:
            child = os.open(part, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW, dir_fd=directory_fd)
            os.close(directory_fd)
            directory_fd = child
    except BaseException:
        os.close(directory_fd)
        raise
    fd = None
    try:
        info = os.fstat(directory_fd)
        require(info.st_uid == os.getuid() and not info.st_mode & 0o077, 'receipt directory changed')
        fd = os.open(target['thread_id'] + '.lock', os.O_CREAT | os.O_RDWR | os.O_NOFOLLOW, 0o600, dir_fd=directory_fd)
        info = os.fstat(fd)
        require(stat.S_ISREG(info.st_mode) and info.st_uid == os.getuid() and info.st_nlink == 1 and
                not info.st_mode & 0o077, 'invalid lock file')
        try:
            fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise ControlError('another manager invocation owns this worker') from None
        receipt_path = directory / (operation + '.json')
        out = os.open(receipt_path.name, os.O_CREAT | os.O_EXCL | os.O_WRONLY | os.O_NOFOLLOW, 0o600, dir_fd=directory_fd)
        os.close(out)
        def save(receipt):
            # Operation remains exclusive even if creation lock was released; no message contents.
            temp = operation + '.tmp'
            temp_fd = os.open(temp, os.O_CREAT | os.O_EXCL | os.O_WRONLY | os.O_NOFOLLOW, 0o600, dir_fd=directory_fd)
            try:
                with os.fdopen(temp_fd, 'w') as stream:
                    json.dump(receipt, stream, indent=2, allow_nan=False)
                    stream.write('\n')
                    stream.flush()
                    os.fsync(stream.fileno())
                os.replace(temp, receipt_path.name, src_dir_fd=directory_fd, dst_dir_fd=directory_fd)
                os.fsync(directory_fd)
            finally:
                try:
                    os.unlink(temp, dir_fd=directory_fd)
                except FileNotFoundError:
                    pass
        def release():
            # Keep the private receipt directory open for this operation's collector.
            nonlocal fd
            if fd is not None:
                os.close(fd)
                fd = None
        yield (save, str(receipt_path), release) if releasable else (save, str(receipt_path))
    finally:
        if fd is not None:
            os.close(fd)
        os.close(directory_fd)


def mutate(args, target, ws, first):
    require(args.authorized_manager and args.authorization and args.operation and args.message_file,
            'mutation requires --authorized-manager, --authorization, --operation and --message-file')
    operation = owners.owner_id(args.operation)
    text = owners.read_bytes(args.message_file).decode('utf-8')
    require(text.strip() and len(text.encode('utf-8')) <= MAX_TEXT, 'message must be nonempty UTF-8, at most 32 KiB')
    require(len(args.authorization) <= 512, 'authorization reference too long')
    if args.action in {'start', 'resume-start', 'recover-failed-start'}:
        require(args.exclusive_control, 'start requires --exclusive-control; daemon has no atomic idle guard')
    if args.action in {'resume-start', 'recover-failed-start'}:
        require(getattr(args, 'expected_terminal_turn', None), 'recovery requires --expected-terminal-turn')
        owners.owner_id(args.expected_terminal_turn)
    else:
        require(not getattr(args, 'expected_terminal_turn', None), 'expected terminal turn is only valid for explicit recovery')
    with ledger(target, operation) as (save, receipt_path):
        receipt = {'version': 1, 'operation': operation, 'action': args.action,
                   'worker': target['worker'], 'thread_id': target['thread_id'], 'cwd': target['cwd'],
                   'authorization': args.authorization, 'message_sha256': hashlib.sha256(text.encode()).hexdigest(),
                   'outcome': 'not-sent', 'completed_work': False, 'time': time.time()}
        save(receipt)
        try:
            require(selected(args.root, args.registry, args.worker) == target, 'ownership changed before mutation')
            second = snapshot(ws, target, failed_recovery=args.action == 'recover-failed-start')
            require(second == first and target['thread_id'] not in ws.changed, 'worker state changed before mutation')
            allowed = ({'failed-system-error'} if args.action == 'recover-failed-start' else
                       {'not-loaded'} if args.action == 'resume-start' else
                       {'idle'} if args.action == 'start' else {'active', 'idle'})
            require(second['state'] in allowed, 'worker is not in an allowed state; unknown/approval is never idle')
            verify_binding(args, target, ws)
            if args.action == 'resume-start':
                resume_for_start(args, target, ws, receipt, save)
            elif args.action == 'recover-failed-start':
                verify_failed_start(args, target, ws, receipt)
            # This write-ahead receipt also covers a process crash during delivery.
            receipt['outcome'] = 'ambiguous'
            receipt['stage'] = 'start' if args.action in {'start', 'resume-start', 'recover-failed-start'} else 'queue'
            save(receipt)
            if args.action in {'start', 'resume-start', 'recover-failed-start'}:
                reply = ws.rpc('turn/start', {'threadId': target['thread_id'],
                               'input': [{'type': 'text', 'text': text}], 'effort': 'medium'})
                turn = reply.get('turn') if isinstance(reply, dict) else None
                require(isinstance(turn, dict) and isinstance(turn.get('id'), str) and turn['id'] and
                        turn.get('status') == 'inProgress', 'malformed start acknowledgement; inspect evidence before any new invocation')
                if args.action == 'recover-failed-start':
                    require(turn['id'] != args.expected_terminal_turn,
                            'recovery acknowledged the failed turn again; delivery remains ambiguous')
                receipt.update(outcome='started', turn_id=turn['id'])
            else:
                # Documented CLI queue; no --resume, model, sandbox or approval overrides.
                # Kill/timeout is ambiguous: the server may already have accepted it.
                ws.budget()
                result = queue_run(['codex', 'queue', '--remote', 'unix://' + str(args.socket),
                                         '--thread', target['thread_id'], '--message', text],
                                        cwd=target['cwd'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                                        timeout=max(0.001, ws.deadline - time.monotonic()), check=False)
                require(result.returncode == 0, 'queue command failed; delivery may have occurred')
                receipt['outcome'] = 'queued'
            save(receipt)
        except BaseException:
            save(receipt)
            raise
        return {**receipt, 'receipt_path': receipt_path}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('action', choices=['status', 'queue', 'start', 'resume-start', 'recover-failed-start', 'archive'], nargs='?', default='status')
    parser.add_argument('--root', type=Path, default=Path.cwd())
    parser.add_argument('--registry', type=Path, required=True)
    parser.add_argument('--worker', required=True, help='exact key in repository workers registry')
    parser.add_argument('--socket', type=Path, required=True, help='explicit existing Unix socket; never discovered or started')
    parser.add_argument('--timeout', type=float, default=8)
    parser.add_argument('--authorized-manager', action='store_true', help='attest human authorization for this exact invocation')
    parser.add_argument('--authorization', help='nonsecret human/task authorization reference; not a permission grant')
    parser.add_argument('--exclusive-control', action='store_true', help='attest no competing sender/executor can act on this worker during invocation')
    parser.add_argument('--operation', help='new UUID; existing receipts are never retried')
    parser.add_argument('--message-file', type=Path)
    parser.add_argument('--expected-terminal-turn', help='exact newest terminal turn UUID for recovery or archive (completed only)')
    parser.add_argument('--expected-completed-at', type=int, help='archive only: exact positive newest completedAt timestamp')
    args = parser.parse_args(argv)
    ws = None
    try:
        if args.action == 'status':
            require(not any([args.authorized_manager, args.authorization, args.exclusive_control, args.operation, args.message_file,
                             args.expected_terminal_turn, args.expected_completed_at is not None]),
                    'status does not accept mutation options')
        elif args.action == 'archive':
            archive_authorization(args)
        else:
            require(args.expected_completed_at is None, 'completion timestamp is only valid for archive')
            require(args.authorized_manager and args.authorization and args.operation and args.message_file,
                    'explicit manager authorization and message required')
        target = selected(args.root, args.registry, args.worker)
        ws = WebSocket(args.socket, args.timeout)
        first = (archive_snapshot(ws, target) if args.action == 'archive' else
                 snapshot(ws, target, failed_recovery=args.action == 'recover-failed-start'))
        result = (first if args.action == 'status' else archive_completed(args, target, ws, first)
                  if args.action == 'archive' else mutate(args, target, ws, first))
        print(json.dumps(result, indent=2))
        return 0
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as exc:
        # Remote content is intentionally never echoed. Receipts carry delivery state.
        print(json.dumps({'state': 'unknown', 'error_type': type(exc).__name__,
                          'message': str(exc) if isinstance(exc, ControlError) else 'local/transport validation failed',
                          'retry': False}), file=sys.stderr)
        return 1
    finally:
        if ws:
            ws.close()


if __name__ == '__main__':
    sys.exit(main())
