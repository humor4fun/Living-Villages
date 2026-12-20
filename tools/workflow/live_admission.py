#!/usr/bin/env python3
"""Read a selected current admission; no lease, writes, launch or Git retargeting."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import sys
import subprocess

import worker_control as control
import worktree_owners as owners

FIELDS = {'version', 'admissions', 'registry', 'repository', 'worktree', 'owner_thread_id',
          'worker', 'execution_owner', 'slot', 'grant', 'head', 'tree', 'phase', 'state', 'kind'}
ACTIVE = {'reserved', 'admitted', 'running'}
QUIET = {'free', 'released', 'terminal_passed', 'terminal_failed'}


def require(ok, message):
    if not ok:
        raise ValueError('live admission: ' + message)


def load_selection(path, sha256):
    raw = owners.read_bytes(owners.plain_path(path))
    require(isinstance(sha256, str) and re.fullmatch('[0-9a-f]{64}', sha256) and
            hashlib.sha256(raw).hexdigest() == sha256, 'selection hash mismatch')
    # Use the same duplicate-key rejecting reader as repository ownership metadata.
    data = owners.read_json(path)
    require(hashlib.sha256(owners.read_bytes(Path(path))).hexdigest() == sha256,
            'selection changed while reading')
    validate(data)
    return data


def validate(s):
    require(isinstance(s, dict) and set(s) == FIELDS, 'invalid selection fields')
    require(type(s['version']) is int and s['version'] == 1 and
            s['repository'] == 'humor4fun/Living-Villages', 'invalid repository/version')
    require(all(isinstance(s[k], str) and s[k].strip() for k in FIELDS - {'version'}),
            'selection values must be nonempty strings')
    require(s['kind'] in {'ordinary', 'native-preparation'} and s['state'] in ACTIVE,
            'invalid kind or primary state')
    for key in ('head', 'tree'):
        require(re.fullmatch('[0-9a-f]{40}', s[key]), 'literal source ' + key + ' required')
    owners.owner_id(s['owner_thread_id'])
    for key in ('admissions', 'registry', 'worktree'):
        require(str(owners.plain_path(s[key])) == s[key], 'noncanonical ' + key)


def check(s, root=None):
    """Re-read authority each time. Only selected slot affects ordinary admission."""
    validate(s)
    require(root is None or str(Path(root).absolute()) == s['worktree'], 'wrong workflow worktree')
    target = control.selected(s['worktree'], s['registry'], s['worker'])
    require(target['cwd'] == s['worktree'] and target['thread_id'] == s['owner_thread_id'],
            'worktree/owner mismatch')
    primary = Path(target['primary']) / '.build-cache/management'
    require(s['registry'] == str(primary / 'worker-chats.json') and
            s['admissions'] == str(primary / 'builds/preflights/admissions.json'),
            'explicit canonical repository management paths required')
    require(owners.git(s['worktree'], 'rev-parse', 'HEAD').decode().strip() == s['head'] and
            owners.git(s['worktree'], 'rev-parse', 'HEAD^{tree}').decode().strip() == s['tree'],
            'current checkout head/tree mismatch; never retarget to fit a grant')
    data = owners.read_json(s['admissions'])
    require(isinstance(data, dict) and type(data.get('schema_version')) is int and
            data['schema_version'] == 1 and isinstance(data.get('slots'), dict), 'malformed authority')
    require(data.get('repository', s['repository']) == s['repository'], 'foreign authority')
    row = data['slots'].get(s['slot'])
    require(isinstance(row, dict), 'selected slot absent')
    for field, key in [('execution_owner', 'execution_owner'), ('grant', 'grant'),
                       ('source_head', 'head'), ('tree', 'tree'), ('phase', 'phase'), ('state', 'state')]:
        require(row.get(field) == s[key], 'selected slot ' + field + ' mismatch')
    require(row.get('new_execution_authorized') is True, 'explicit new execution authorization required')
    # Registry worker and executor are distinct names in the existing manager format.
    require(row.get('worker', str(row.get('issue', ''))) == s['worker'], 'selected worker mismatch')
    if s['kind'] == 'native-preparation':
        require(s['phase'] == 'native-preparation' and s['state'] in {'reserved', 'admitted'}, 'finite preparation phase required')
        writer = data['slots'].get('N1')
        require(isinstance(writer, dict), 'Native writer state unknown')
        require((s['slot'] == 'N1' and writer == row) or writer.get('state') in QUIET,
                'another Native writer may be active; refuse mutable S/P traversal')
        hold = data.get('native_project_context_hold')
        require(isinstance(hold, dict) and hold.get('state') == 'released',
                'mutable Native project context held or unknown')
    return {'status': 'passed', 'slot': s['slot'], 'phase': s['phase'], 'head': s['head'], 'tree': s['tree']}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--selection', required=True)
    p.add_argument('--selection-sha256', required=True)
    args = p.parse_args()
    try:
        print(json.dumps(check(load_selection(args.selection, args.selection_sha256)), sort_keys=True))
        return 0
    except (ValueError, OSError, KeyError, TypeError, subprocess.CalledProcessError) as error:
        print(str(error), file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
