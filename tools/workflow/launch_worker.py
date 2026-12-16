#!/usr/bin/env python3
"""Launch one explicitly authorized isolated worker; never retry or register it."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import selectors
import signal
import stat
import subprocess
from subprocess import Popen as launch_process
import sys
import time

import worktree_owners as owners
from worker_control import ControlError, decode, ledger, require

REPOSITORY = 'humor4fun/Living-Villages'
MAX_LINE = 1024 * 1024
MAX_BYTES = 64 * MAX_LINE
MAX_EVENTS = 100000


def safe_path(path):
    path = owners.plain_path(path)
    for parent in path.parents:
        info = parent.stat()
        require(not info.st_mode & 0o022 or info.st_mode & stat.S_ISVTX or
                (info.st_uid == os.getuid() and not info.st_mode & 0o002),
                'untrusted path ancestor')
    return path


def private_message(path):
    path = safe_path(path)
    info = path.lstat()
    require(stat.S_ISREG(info.st_mode) and info.st_uid == os.getuid() and
            info.st_nlink == 1 and not info.st_mode & 0o077, 'message file must be private and owned')
    raw = owners.read_bytes(path)
    require(0 < len(raw) <= 32768 and raw.strip(), 'message must be nonempty and at most 32 KiB')
    return raw.decode('utf-8')


def repository(root, registry):
    root = safe_path(root)
    remote = os.fsdecode(owners.git(root, 'remote', 'get-url', 'origin')).rstrip('\n')
    require(remote in {'https://github.com/' + REPOSITORY, 'https://github.com/' + REPOSITORY + '.git',
                       'git@github.com:' + REPOSITORY + '.git'}, 'foreign repository')
    current = owners.inventory(root)
    require(str(root) in {row['path'] for row in current['worktrees']}, 'root must be an exact registered checkout')
    primary = safe_path(Path(current['primary_worktree']))
    owners.git(primary, 'check-ignore', '--quiet', '--no-index', '.build-cache/management/worker-control/probe')
    require(not owners.git(primary, 'ls-files', '--', '.build-cache/management/worker-control'),
            'receipt ledger must not be tracked')
    data = owners.read_json(safe_path(registry))
    require(isinstance(data, dict) and data.get('repository') == REPOSITORY, 'foreign registry')
    owners.registry_paths(data, current)
    # Helper diagnostics can contain untrusted marker keys; snapshot metadata only.
    for row in current['worktrees']:
        row.pop('problem', None)
    return current


def verified(root, before, thread):
    require(thread is not None, 'no CLI thread acknowledgement')
    after = owners.inventory(root)
    comparison = owners.compare(after, before=before)
    require(comparison['status'] == 'unique_observed_owner' and comparison['owner_thread_id'] == thread,
            'new worktree identity is ambiguous or mismatched')
    row = comparison['candidates'][0]
    require(row['path'] != after['primary_worktree'], 'primary checkout cannot be a worker')
    identity = pinned_identity(row['path'], after['common_git_dir'], thread)
    require(identity['git_dir'] == row['git_dir'], 'administrative identity changed')
    return {**identity, 'head': row['head'], 'branch': row['branch']}


def pinned_identity(cwd, common, thread, expected=None):
    """Verify only this reconciled worker, without reinterpreting the before snapshot."""
    path, common = owners.plain_path(cwd), owners.plain_path(common)
    require(os.fsdecode(owners.git(path, 'rev-parse', '--show-toplevel')).rstrip('\n') == str(path),
            'worker CWD changed')
    actual_common = os.fsdecode(owners.git(path, 'rev-parse', '--path-format=absolute', '--git-common-dir')).rstrip('\n')
    admin = owners.plain_path(os.fsdecode(owners.git(path, 'rev-parse', '--absolute-git-dir')).rstrip('\n'))
    require(actual_common == str(common) and admin.parent == common / 'worktrees', 'foreign worker Git directory')
    require(owners.read_bytes(path / '.git') == ('gitdir: ' + str(admin) + '\n').encode(), 'worker Git pointer changed')
    require(owners.read_bytes(admin / 'gitdir') == (str(path / '.git') + '\n').encode(), 'worker backreference changed')
    marker = owners.read_json(admin / 'codex-thread.json')
    require(marker == {'version': 1, 'ownerThreadId': thread} and type(marker['version']) is int,
            'worker owner changed')
    # Pin object identity as well as content: replacement with matching text fails closed.
    objects = [path, path / '.git', admin, admin / 'gitdir', admin / 'codex-thread.json']
    pins = []
    for obj in objects:
        info = owners.plain_path(obj).lstat()
        require(stat.S_ISDIR(info.st_mode) if obj in (path, admin) else stat.S_ISREG(info.st_mode),
                'invalid worker identity object')
        pins.append([info.st_dev, info.st_ino])
    result = {'thread_id': thread, 'cwd': str(path), 'git_dir': str(admin),
              'common_git_dir': str(common), 'objects': pins}
    require(expected is None or all(expected.get(key) == value for key, value in result.items()),
            'pinned worker identity replaced')
    return result


def event(raw, state):
    """Validate bounded JSON, persist ONLY normalized lifecycle fields, never payloads."""
    require(len(raw) <= MAX_LINE, 'oversized event')
    value = decode(raw.decode('utf-8'))
    require(isinstance(value, dict) and isinstance(value.get('type'), str), 'malformed event')
    kind = value['type']
    if kind == 'thread.started':
        require(state['thread_id'] is None and not state['turn_started'], 'duplicate/out-of-order thread')
        state['thread_id'] = owners.owner_id(value.get('thread_id'))
        return {'type': kind, 'thread_id': state['thread_id']}
    if kind == 'turn.started':
        require(state['thread_id'] and not state['turn_started'], 'duplicate/out-of-order turn')
        state['turn_started'] = True
    elif kind in {'turn.completed', 'turn.failed'}:
        require(state['turn_started'] and state['terminal'] is None, 'duplicate/out-of-order terminal event')
        state['terminal'] = kind
    elif kind == 'error':
        state['error'] = True
    elif kind in {'item.started', 'item.updated', 'item.completed'}:
        require(state['turn_started'] and state['terminal'] is None and isinstance(value.get('item'), dict),
                'malformed/out-of-order item')
        return None
    else:
        raise ControlError('unsupported lifecycle event')
    # Error messages, usage, item text, tool output and unknown extra fields are discarded.
    return {'type': kind}


def reserve_task(directory, issue, operation):
    # Called inside the repository-wide launch lock. The permanent token also blocks
    # a new operation UUID after uncertain delivery. No retry/unlock command exists.
    directory = owners.plain_path(directory)
    fd = os.open(directory, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        out = os.open('launch-issue-' + str(issue) + '.json',
                      os.O_CREAT | os.O_EXCL | os.O_WRONLY | os.O_NOFOLLOW, 0o600, dir_fd=fd)
        with os.fdopen(out, 'w') as stream:
            json.dump({'operation': operation, 'issue': issue}, stream)
            stream.flush()
            os.fsync(stream.fileno())
        os.fsync(fd)
    finally:
        os.close(fd)


def collect(process, receipt, save, log, root, before, release_creation):
    """Foreground supervisor: keep draining until exit, even on interrupt/ack timeout.

    No stored PID control and no child signals. Use nohup/the manager's existing
    terminal job supervisor for a long-lived invocation, never a second launch.
    """
    state = {'thread_id': None, 'turn_started': False, 'terminal': None, 'error': False}
    count = total = 0
    buffer = b''
    bad = False
    timed_out = False
    interrupted = False
    deadline = time.monotonic() + 30
    def interrupt(_signum, _frame):
        nonlocal interrupted
        interrupted = True
    def acknowledge():
        if state['thread_id'] and 'identity' not in receipt and not bad:
            try:
                identity = verified(root, before, state['thread_id'])
            except (ValueError, OSError, subprocess.SubprocessError):
                return  # Marker can lag the event; retain creation exclusion.
            receipt['identity'] = identity
            save(receipt)
            release_creation()
    previous = {s: signal.signal(s, interrupt) for s in (signal.SIGINT, signal.SIGTERM)}
    selector = selectors.DefaultSelector()
    selector.register(process.stdout, selectors.EVENT_READ)
    try:
        while selector.get_map():
            acknowledge()
            if interrupted or (not timed_out and not state['thread_id'] and time.monotonic() > deadline):
                timed_out = True
                receipt['observation'] = 'interrupted' if interrupted else 'ack-timeout'
                save(receipt)
                interrupted = False
            for key, _ in selector.select(0.5):
                chunk = os.read(key.fd, 65536)
                if not chunk:
                    selector.unregister(key.fileobj)
                    continue
                total += len(chunk)
                if bad:
                    continue  # Drain without retaining any further raw bytes.
                buffer += chunk
                if total > MAX_BYTES:
                    bad = True
                while not bad and b'\n' in buffer:
                    line, buffer = buffer.split(b'\n', 1)
                    count += 1
                    try:
                        require(count <= MAX_EVENTS, 'too many events')
                        clean = event(line, state)
                        if clean:
                            log.write(json.dumps(clean) + '\n')
                            log.flush()
                            os.fsync(log.fileno())
                        receipt['thread_id'] = state['thread_id']
                        receipt['start_acknowledged'] = bool(state['thread_id'])
                        acknowledge()
                        save(receipt)
                    except (ValueError, TypeError, RecursionError):
                        bad = True
                if len(buffer) > MAX_LINE or bad:
                    bad = True
                    buffer = b''
        rc = process.wait()
        receipt['exit_code'] = rc
        receipt['protocol_valid'] = not bad and not buffer
        if state['thread_id']:
            try:
                if 'identity' in receipt:
                    pinned_identity(receipt['identity']['cwd'], before['common_git_dir'],
                                    state['thread_id'], receipt['identity'])
                elif receipt['protocol_valid']:
                    receipt['identity'] = verified(root, before, state['thread_id'])
                    save(receipt)
                    release_creation()
            except (ValueError, OSError, subprocess.SubprocessError):
                receipt.pop('identity', None)
        if not receipt['protocol_valid'] or 'identity' not in receipt:
            receipt.pop('identity', None)
            receipt['outcome'] = 'ambiguous'
        elif rc != 0 or state['terminal'] == 'turn.failed' or state['error']:
            receipt['outcome'] = 'failed'
        elif state['terminal'] == 'turn.completed':
            receipt['outcome'] = 'completed'
        else:
            receipt['outcome'] = 'pending'
        # A terminal CLI turn does not prove issue implementation/tests completed.
        receipt['task_completion_verified'] = False
        save(receipt)
    finally:
        selector.close()
        process.stdout.close()
        for s, handler in previous.items():
            signal.signal(s, handler)


def launch(args):
    require(args.authorized_manager and args.authorization and len(args.authorization) <= 512,
            'explicit human manager authorization required')
    require(type(args.issue) is int and args.issue > 0, 'one positive exact issue required')
    operation = owners.owner_id(args.operation)
    message = private_message(args.message_file)
    before = repository(args.root, args.registry)
    require(str(args.registry).startswith(before['primary_worktree'] + '/'), 'registry must be repository-local')
    # Reuse the canonical private ledger and lock semantics; no registry writes.
    target = {'primary': before['primary_worktree'], 'thread_id': 'launch'}
    with ledger(target, operation, releasable=True) as (save, path, release):
        receipt = {'version': 1, 'action': 'launch', 'operation': operation, 'issue': args.issue,
                   'authorization': args.authorization, 'message_sha256': hashlib.sha256(message.encode()).hexdigest(),
                   'outcome': 'not-sent', 'start_acknowledged': False, 'task_completion_verified': False}
        save(receipt)
        directory = Path(path).parent
        # A crashed/unverified creation remains exclusive after flock ownership ends.
        barrier = directory / 'launch-creation.json'
        require(not barrier.exists(), 'unresolved creation requires manager inspection')
        before = repository(args.root, args.registry)  # Fresh snapshot INSIDE creation exclusion.
        reserve_task(directory, args.issue, operation)
        # Snapshot is immutable, private and recorded before any CLI delivery.
        snapshot = directory / (operation + '.before.json')
        with os.fdopen(os.open(snapshot, os.O_CREAT | os.O_EXCL | os.O_WRONLY | os.O_NOFOLLOW, 0o600), 'w') as stream:
            json.dump(before, stream, indent=2)
            stream.flush()
            os.fsync(stream.fileno())
        receipt['snapshot_sha256'] = hashlib.sha256(owners.read_bytes(snapshot)).hexdigest()
        with os.fdopen(os.open(barrier, os.O_CREAT | os.O_EXCL | os.O_WRONLY | os.O_NOFOLLOW, 0o600), 'w') as stream:
            json.dump({'operation': operation, 'issue': args.issue}, stream)
            stream.flush()
            os.fsync(stream.fileno())
        receipt['outcome'] = 'ambiguous'
        save(receipt)  # Durable write-ahead evidence; even Popen errors must never retry.
        events = directory / (operation + '.events.jsonl')
        with os.fdopen(os.open(events, os.O_CREAT | os.O_EXCL | os.O_WRONLY | os.O_NOFOLLOW, 0o600), 'w') as log:
            process = launch_process(['codex', '--approve-for-me', 'exec', '--worktree', '--json',
                                        '-c', 'model_reasoning_effort="medium"', '--', message],
                                       cwd=args.root, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                                       stderr=subprocess.DEVNULL, start_new_session=True,
                                       env={k: v for k, v in os.environ.items() if not k.startswith('GIT_')})
            def release_creation():
                barrier.unlink()
                # save fsyncs the same ledger directory after the barrier removal.
                receipt['creation_verified'] = True
                save(receipt)
                release()
            collect(process, receipt, save, log, args.root, before, release_creation)
        return {**receipt, 'receipt_path': path}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('--root', type=Path, required=True)
    parser.add_argument('--registry', type=Path, required=True)
    parser.add_argument('--issue', type=int, required=True)
    parser.add_argument('--message-file', type=Path, required=True)
    parser.add_argument('--operation', required=True)
    parser.add_argument('--authorized-manager', action='store_true')
    parser.add_argument('--authorization', required=True, help='nonsecret reference to actual human authorization')
    args = parser.parse_args(argv)
    try:
        result = launch(args)
        print(json.dumps(result, indent=2))
        return 0 if result['outcome'] == 'completed' else 1
    except (OSError, ValueError, TypeError, KeyError, RecursionError, subprocess.SubprocessError):
        print(json.dumps({'outcome': 'unknown', 'retry': False,
                          'message': 'launch validation/observation failed; inspect private receipts'}), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
