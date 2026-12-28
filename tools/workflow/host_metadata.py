#!/usr/bin/env python3
"""Finite, read-only original-eleven Native host comparison (stdlib only)."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import sys


CONTRACT = 'native-original11-v1'
TARGETS = ('env', 'uname', 'xargs', 'echo', 'sed', 'tr', 'bash', 'python', 'node', 'java', 'gradle')
GRADLE_SHA256 = '294480fb29076e476edd9b940ad60ec79930863572cf3a9a99b5721e349a4f7f'
ROW_KEYS = {'path', 'role', 'mode', 'uid', 'gid', 'kind', 'link_target', 'realpath',
            'target_mode', 'target_uid', 'target_gid', 'readable', 'executable',
            'sha256', 'current_original_assertions_pass'}
SNAPSHOT_KEYS = {'schema_version', 'selected_count', 'rows', 'namespace',
                 'effective_uid', 'effective_gid', 'capture_inputs_manifest_sha256',
                 'source_freeze_sha256', 'source_plan_command', 'status',
                 'corrected_prior_proposal', 'corrected_ownership_rows'}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def keys(value, fields):
    require(type(value) is dict and set(value) == set(fields), 'unexpected schema fields')


def sha(value):
    require(type(value) is str and re.fullmatch('[0-9a-f]{64}', value), 'invalid SHA-256')


def integer(value, maximum=None):
    require(type(value) is int and value >= 0 and (maximum is None or value <= maximum),
            'invalid integer')


def text(value):
    require(type(value) is str and bool(value) and '\0' not in value, 'invalid text')


def absolute(value):
    text(value)
    path = Path(value)
    require(path.is_absolute() and str(path) == value and '..' not in path.parts
            and not value.startswith('//'), 'nonliteral absolute path')
    return path


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, 'duplicate JSON key: ' + key)
        result[key] = value
    return result


def load_bound(path, expected):
    sha(expected)
    path = absolute(path)
    require(stat.S_ISREG(path.lstat().st_mode), 'input must be a regular file')
    raw = path.read_bytes()
    require(hashlib.sha256(raw).hexdigest() == expected, 'input hash mismatch: ' + str(path))
    return json.loads(raw, object_pairs_hook=unique_object,
                      parse_constant=lambda value: require(False, 'invalid JSON constant: ' + value))


def validate_policy(policy, manifest_sha256):
    keys(policy, {'version', 'contract', 'manifest_sha256', 'targets'})
    require(type(policy['version']) is int and policy['version'] == 1, 'unsupported policy version')
    require(policy['contract'] == CONTRACT, 'unsupported policy contract')
    sha(policy['manifest_sha256'])
    require(policy['manifest_sha256'] == manifest_sha256, 'policy/manifest hash mismatch')
    targets = policy['targets']
    require(type(targets) is list and len(targets) == len(TARGETS), 'required eleven targets')
    paths = []
    for name, row in zip(TARGETS, targets):
        keys(row, {'name', 'path', 'role'})
        require(row['name'] == name, 'exact ordered original11 names')
        require(row['role'] == ('bash-readable' if name == 'gradle' else 'exec'),
                'exact original11 roles')
        absolute(row['path'])
        paths.append(row['path'])
    require(len(set(paths)) == len(TARGETS), 'duplicate policy path')


def validate_snapshot(snapshot, policy):
    """Accept the qualified v1 legacy schema literally, including provenance."""
    keys(snapshot, SNAPSHOT_KEYS)
    require(type(snapshot['schema_version']) is int and snapshot['schema_version'] == 1,
            'unsupported snapshot version')
    require(type(snapshot['selected_count']) is int and snapshot['selected_count'] == len(TARGETS),
            'required eleven targets')
    keys(snapshot['namespace'], {'mnt', 'pid', 'user'})
    for name, value in snapshot['namespace'].items():
        require(type(value) is str and re.fullmatch(name + r':\[[0-9]+\]', value),
                'invalid namespace identity')
    for field in ('effective_uid', 'effective_gid'):
        integer(snapshot[field])
    for field in ('capture_inputs_manifest_sha256', 'source_freeze_sha256'):
        sha(snapshot[field])
    for field in ('source_plan_command', 'status'):
        text(snapshot[field])
    absolute(snapshot['corrected_prior_proposal'])  # Provenance only; never opened.
    corrections = snapshot['corrected_ownership_rows']
    require(type(corrections) is list, 'invalid ownership provenance')
    seen = set()
    for row in corrections:
        keys(row, {'path', 'ownership_diff'})
        absolute(row['path'])
        require(row['path'] not in seen, 'duplicate ownership provenance')
        seen.add(row['path'])
        diff = row['ownership_diff']
        require(type(diff) is dict and bool(diff) and
                set(diff) <= {'uid', 'gid', 'target_uid', 'target_gid'}, 'invalid ownership diff')
        for value in diff.values():
            keys(value, {'old', 'corrected'})
            integer(value['old'])
            integer(value['corrected'])
    rows = snapshot['rows']
    require(type(rows) is list and len(rows) == len(TARGETS), 'required eleven rows')
    for expected, selected in zip(rows, policy['targets']):
        keys(expected, ROW_KEYS)
        require((expected['path'], expected['role']) == (selected['path'], selected['role']),
                'exact ordered original11 targets/roles')
        absolute(expected['path'])
        absolute(expected['realpath'])
        require(expected['kind'] in ('file', 'symlink'), 'unsupported target kind')
        if expected['kind'] == 'symlink':
            text(expected['link_target'])
        else:
            require(expected['link_target'] is None, 'file has link target')
        for field in ('mode', 'target_mode'):
            integer(expected[field], 0o7777)
        for field in ('uid', 'gid', 'target_uid', 'target_gid'):
            integer(expected[field])
        sha(expected['sha256'])
        for field in ('readable', 'executable', 'current_original_assertions_pass'):
            require(type(expected[field]) is bool, 'invalid boolean')
        require(expected['readable'] and expected['current_original_assertions_pass'],
                'snapshot fails original role assertion')
        require(expected['executable'] if expected['role'] == 'exec'
                else expected['sha256'] == GRADLE_SHA256, 'snapshot fails original role assertion')
    require(seen <= {r['path'] for r in rows}, 'unselected ownership provenance')


def host_identity():
    return ({name: os.readlink('/proc/self/ns/' + name) for name in ('mnt', 'pid', 'user')},
            os.geteuid(), os.getegid())


def observe(expected):
    path = Path(expected['path'])
    ls, ts = path.lstat(), path.stat()
    require(stat.S_ISREG(ts.st_mode), 'target not regular: ' + str(path))
    require(stat.S_ISREG(ls.st_mode) or stat.S_ISLNK(ls.st_mode), 'unsupported target kind')
    # Preserve original os.access semantics (real IDs), alongside effective-ID checks.
    readable, executable = os.access(path, os.R_OK), os.access(path, os.X_OK)
    with path.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    valid = readable and (executable if expected['role'] == 'exec' else digest == GRADLE_SHA256)
    return {'path': str(path), 'role': expected['role'], 'mode': stat.S_IMODE(ls.st_mode),
            'uid': ls.st_uid, 'gid': ls.st_gid,
            'kind': 'symlink' if stat.S_ISLNK(ls.st_mode) else 'file',
            'link_target': os.readlink(path) if stat.S_ISLNK(ls.st_mode) else None,
            'realpath': str(path.resolve(strict=True)), 'target_mode': stat.S_IMODE(ts.st_mode),
            'target_uid': ts.st_uid, 'target_gid': ts.st_gid,
            'readable': readable, 'executable': executable, 'sha256': digest,
            'current_original_assertions_pass': bool(valid)}


def verify(*, manifest, manifest_sha256, policy, policy_sha256):
    """No capture/approval defaults: both immutable inputs need caller-approved hashes."""
    selected = load_bound(policy, policy_sha256)
    validate_policy(selected, manifest_sha256)
    snapshot = load_bound(manifest, manifest_sha256)
    validate_snapshot(snapshot, selected)
    identity = host_identity()
    require(identity == (snapshot['namespace'], snapshot['effective_uid'], snapshot['effective_gid']),
            'host namespaces/effective ids mismatch')
    rows = []
    for expected in snapshot['rows']:
        actual = observe(expected)
        require(actual == expected, 'metadata/alias/bytes mismatch: ' + expected['path'])
        require(actual['current_original_assertions_pass'], 'original role assertion')
        rows.append(actual)
    require(host_identity() == identity, 'host identity changed during comparison')
    # Recheck selected input bytes too; never update their expected hashes.
    load_bound(policy, policy_sha256)
    load_bound(manifest, manifest_sha256)
    return {'status': 'PASS', 'targets': rows, 'namespace': identity[0],
            'effective_uid': identity[1], 'effective_gid': identity[2],
            'approved_snapshot_sha256': manifest_sha256, 'approved_policy_sha256': policy_sha256,
            'contract': CONTRACT}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('manifest', 'manifest-sha256', 'policy', 'policy-sha256'):
        parser.add_argument('--' + name, required=True)
    args = parser.parse_args(argv)
    try:
        result = verify(**vars(args))
    except (ValueError, OSError, TypeError) as error:
        print(json.dumps({'status': 'FAIL', 'error': str(error)}, sort_keys=True), file=sys.stderr)
        return 1
    print(json.dumps(result, sort_keys=True))
    return 0


if __name__ == '__main__':
    sys.exit(main())
