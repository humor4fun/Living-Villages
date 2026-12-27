#!/usr/bin/env python3
"""Tracked finite first-writer absence check; no source generation or SDK execution."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import stat
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'workflow'))
import verify_inputs as inputs

FIELDS = {'version', 'root', 'run_id', 'absent', 'empty_unit_directory', 'private_empty'}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def validate(c):
    inputs.keys(c, FIELDS)
    require(type(c['version']) is int and c['version'] == 1, 'Unsupported absence contract')
    require(type(c['run_id']) is str and c['run_id'], 'Missing absence run identity')
    require(type(c['absent']) is list and len(c['absent']) == len(set(c['absent'])) and
            type(c['private_empty']) is list and len(c['private_empty']) == 2 and
            len(set(c['private_empty'])) == 2, 'Invalid absence paths')
    for name in [c['root'], c['empty_unit_directory'], *c['absent'], *c['private_empty']]:
        p = inputs.path_name(name)
        inputs.no_link_parents(p)
        require(p.is_absolute() and not p.is_symlink(), 'Unsafe absence path')
    return c


def evidence(c, sha):
    return {'status': 'ABSENCE_PASSED', 'contract_sha256': sha, **c}


def check(c, sha):
    validate(c)
    for name in c['absent']:
        require(not os.path.lexists(name), 'Fresh native output already exists: ' + name)
    unit = Path(c['empty_unit_directory'])
    require(not unit.exists() or unit.is_dir() and not list(unit.glob('TEST-*.xml')),
            'Unit XML directory reused')
    for name in c['private_empty']:
        p = Path(name)
        info = p.stat()
        require(p.is_dir() and info.st_uid == os.geteuid() and stat.S_IMODE(info.st_mode) == 0o700 and
                not list(p.iterdir()), 'Private first-writer directory reused/unsafe')
    return evidence(c, sha)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--contract', required=True)
    parser.add_argument('--contract-sha256', required=True)
    a = parser.parse_args()
    try:
        p = Path(a.contract)
        inputs.no_link_parents(p)
        require(p.is_absolute() and p.is_file() and not p.is_symlink(), 'Unsafe absence control')
        with p.open('rb') as f:
            raw = f.read(8 * 1024 * 1024 + 1)
        require(len(raw) <= 8 * 1024 * 1024 and hashlib.sha256(raw).hexdigest() == a.contract_sha256,
                'Absence control binding/limit mismatch')
        c = json.loads(raw, object_pairs_hook=inputs.unique_object)
        print(json.dumps(check(c, a.contract_sha256), sort_keys=True))
    except Exception as error:
        print('FAIL CLOSED: ' + str(error), file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
