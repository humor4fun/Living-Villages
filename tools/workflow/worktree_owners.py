#!/usr/bin/env python3
"""Read-only, repository-scoped inventory of observed Codex worktree ownership."""
import argparse
import json
import os
from pathlib import Path
import re
import stat
import subprocess
import sys

UUID = re.compile(r'[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}', re.I)


def owner_id(value):
    if not isinstance(value, str) or not UUID.fullmatch(value):
        raise ValueError('owner must be a real UUID, never a client-new-thread placeholder')
    return value.lower()


def plain_path(value):
    path = Path(value)
    if not path.is_absolute() or '..' in path.parts:
        raise ValueError('expected an absolute path without parent traversal')
    for part in [*reversed(path.parents), path]:
        if part.is_symlink():
            raise ValueError('symlink path is not trusted: ' + str(part))
    return path


def read_bytes(path):
    # Walk with no-follow directory handles, including the final file, to avoid
    # following a swapped symlink while reading local ownership/snapshot metadata.
    path = plain_path(Path(path).absolute())
    fd = os.open(path.anchor, os.O_RDONLY | os.O_DIRECTORY)
    try:
        for part in path.parts[1:-1]:
            child = os.open(part, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW, dir_fd=fd)
            os.close(fd)
            fd = child
        leaf = os.open(path.name, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK, dir_fd=fd)
        with os.fdopen(leaf, 'rb') as stream:
            info = os.fstat(stream.fileno())
            if not stat.S_ISREG(info.st_mode) or info.st_size > 1024 * 1024:
                raise ValueError('metadata must be a regular JSON file of at most 1 MiB')
            return stream.read(1024 * 1024 + 1)
    finally:
        os.close(fd)


def read_json(path):
    def pairs(items):
        result = {}
        for key, value in items:
            if key in result:
                raise ValueError('duplicate JSON key: ' + key)
            result[key] = value
        return result
    return json.loads(read_bytes(path), object_pairs_hook=pairs)


def git(root, *args):
    env = {k: v for k, v in os.environ.items() if not k.startswith('GIT_')}
    return subprocess.check_output(['git', '-C', str(root), *args], env=env, stderr=subprocess.PIPE)


def records(raw):
    result = []
    for block in raw.split(b'\0\0'):
        if not block:
            continue
        row = {}
        for field in block.rstrip(b'\0').split(b'\0'):
            key, _, value = os.fsdecode(field).partition(' ')
            if key in row or key not in {'worktree', 'HEAD', 'branch', 'detached', 'bare', 'locked', 'prunable'}:
                raise ValueError('unsupported or duplicate Git worktree field: ' + key)
            row[key] = value
        plain_path(row['worktree'])
        if 'bare' not in row:
            if not re.fullmatch(r'(?:[0-9a-f]{40}|[0-9a-f]{64})', row.get('HEAD', '')):
                raise ValueError('invalid worktree HEAD')
            if ('branch' in row) == ('detached' in row):
                raise ValueError('worktree must have one branch or detached HEAD')
        result.append(row)
    paths = [r['worktree'] for r in result]
    if not result or len(set(paths)) != len(paths):
        raise ValueError('missing or ambiguous Git worktree inventory')
    return result


def inventory(root):
    root = plain_path(Path(root).absolute())
    common = plain_path(os.fsdecode(git(root, 'rev-parse', '--path-format=absolute', '--git-common-dir')).removesuffix('\n'))
    items = records(git(root, 'worktree', 'list', '--porcelain', '-z'))
    checkout = os.fsdecode(git(root, 'rev-parse', '--show-toplevel')).removesuffix('\n')
    if checkout not in {item['worktree'] for item in items}:
        raise ValueError('requested checkout is not registered in this repository')
    # Git lists the primary checkout first, independently of marker validity.
    primary = items[0]['worktree']
    rows = []
    for item in items:
        row = {'path': item['worktree'], 'head': item.get('HEAD'), 'branch': item.get('branch'),
               'git_dir': None, 'owner_thread_id': None, 'status': 'unknown'}
        try:
            if 'bare' in item:
                raise ValueError('bare worktrees have no supported owner marker')
            path = plain_path(item['worktree'])
            dot_git = plain_path(path / '.git')
            if not (dot_git.is_file() or dot_git.is_dir()):
                raise ValueError('Git pointer must be a regular file or directory')
            actual_common = plain_path(os.fsdecode(git(path, 'rev-parse', '--path-format=absolute', '--git-common-dir')).removesuffix('\n'))
            admin = plain_path(os.fsdecode(git(path, 'rev-parse', '--absolute-git-dir')).removesuffix('\n'))
            if actual_common != common or (str(path) == primary) != (admin == common) or not (admin == common or admin.parent == common / 'worktrees'):
                raise ValueError('foreign Git administrative directory')
            if admin != common:
                backref = os.fsdecode(read_bytes(admin / 'gitdir').removesuffix(b'\n'))
                if plain_path(backref) != path / '.git':
                    raise ValueError('Git administrative directory belongs to another worktree')
            row['git_dir'] = str(admin)
            marker = read_json(admin / 'codex-thread.json')
            if not isinstance(marker, dict) or set(marker) != {'version', 'ownerThreadId'} or type(marker['version']) is not int or marker['version'] != 1:
                raise ValueError('unsupported ownership marker schema (observed version 1 only)')
            row['owner_thread_id'] = owner_id(marker['ownerThreadId'])
            row['status'] = 'observed_owner'
        except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as exc:
            row['problem'] = str(exc)
        rows.append(row)
    for row in rows:
        if row['owner_thread_id'] and sum(r['owner_thread_id'] == row['owner_thread_id'] for r in rows) > 1:
            row['status'] = 'ambiguous_owner'
    for row in rows:
        if row['status'] == 'ambiguous_owner':
            row['owner_thread_id'] = None
            row['problem'] = 'owner UUID occurs on multiple registered worktrees'
    return {'version': 1, 'common_git_dir': str(common), 'primary_worktree': primary, 'worktrees': rows}


def before_paths(before, current):
    if not isinstance(before, dict) or type(before.get('version')) is not int or before['version'] != 1 or before.get('common_git_dir') != current['common_git_dir']:
        raise ValueError('unsupported or foreign before-snapshot')
    rows = before.get('worktrees')
    if not isinstance(rows, list) or not rows:
        raise ValueError('before-snapshot needs worktree records')
    paths, owners = {}, set()
    live_paths = {row['path'] for row in current['worktrees']}
    for row in rows:
        path = str(plain_path(row['path']))
        if path not in live_paths:
            raise ValueError('before-snapshot path is foreign or removed')
        if path in paths or row.get('status') not in {'observed_owner', 'unknown', 'ambiguous_owner'}:
            raise ValueError('ambiguous or unsupported before-snapshot record')
        owner = row.get('owner_thread_id')
        if row['status'] == 'observed_owner':
            owner = owner_id(owner)
            if owner in owners:
                raise ValueError('ambiguous snapshot ownership')
            owners.add(owner)
        elif owner is not None:
            raise ValueError('unknown snapshot owner must not contain an ID')
        admin = row.get('git_dir')
        common = Path(current['common_git_dir'])
        if admin is not None:
            admin = plain_path(admin)
            if not (admin == common or admin.parent == common / 'worktrees'):
                raise ValueError('foreign snapshot administrative directory')
        paths[path] = (str(admin) if admin else None, owner)
    for row in current['worktrees']:
        old = paths.get(row['path'])
        if old and old != (row['git_dir'], row['owner_thread_id']):
            raise ValueError('existing worktree ownership changed; take a fresh snapshot')
    return set(paths)


def registry_paths(registry, current):
    if not isinstance(registry, dict) or not isinstance(registry.get('workers'), dict) or not isinstance(registry.get('workerWorktrees'), dict):
        raise ValueError('registry needs workers and workerWorktrees maps')
    workers, paths = registry['workers'], registry['workerWorktrees']
    if workers.keys() != paths.keys():
        raise ValueError('registry worker/path keys differ')
    registered, owners = set(), set()
    live = {r['path']: r for r in current['worktrees']}
    for key, value in workers.items():
        owner, path = owner_id(value), str(plain_path(paths[key]))
        if path in registered or owner in owners:
            raise ValueError('ambiguous registry ownership')
        if path not in live or live[path]['status'] != 'observed_owner' or live[path]['owner_thread_id'] != owner:
            raise ValueError('registry path is foreign, stale or has unverified ownership: ' + path)
        registered.add(path)
        owners.add(owner)
    return registered


def compare(current, before=None, registry=None):
    known = before_paths(before, current) if before is not None else set()
    registered = registry_paths(registry, current) if registry is not None else set()
    excluded = known if before is not None else registered
    candidates = [r for r in current['worktrees'] if r['path'] not in excluded and r['path'] != current['primary_worktree']]
    # Count ALL new worktrees, including unreadable markers. Never choose one
    # valid owner while silently ignoring a second unresolved fork.
    status = 'no_candidates' if not candidates else 'ambiguous' if len(candidates) != 1 else 'unique_observed_owner' if candidates[0]['status'] == 'observed_owner' else 'unknown_owner'
    return {'status': status, 'candidates': candidates,
            'owner_thread_id': candidates[0]['owner_thread_id'] if status == 'unique_observed_owner' else None}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('--root', type=Path, default=Path.cwd(), help='a checkout in the repository to inspect')
    parser.add_argument('--before', type=Path, help='JSON output saved before an explicitly authorized isolated fork')
    parser.add_argument('--registry', type=Path, help='existing workers/workerWorktrees JSON; never modified')
    args = parser.parse_args(argv)
    try:
        result = inventory(args.root)
        if args.before or args.registry:
            result['comparison'] = compare(result, read_json(args.before) if args.before else None,
                                           read_json(args.registry) if args.registry else None)
        print(json.dumps(result, indent=2))
        return 0 if 'comparison' not in result or result['comparison']['status'] == 'unique_observed_owner' else 1
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError) as exc:
        print(json.dumps({'error': str(exc), 'owner_thread_id': None}), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
