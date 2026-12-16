#!/usr/bin/env python3
"""Read-only, caller-hash-bound payload and retirement verification (stdlib only)."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import zipfile


def digest(data):
    return hashlib.sha256(data).hexdigest()


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError('duplicate JSON key: ' + key)
        result[key] = value
    return result


def keys(value, expected):
    if not isinstance(value, dict) or set(value) != set(expected):
        raise ValueError('unexpected schema fields')


def sha(value):
    if not isinstance(value, str) or not re.fullmatch('[0-9a-f]{64}', value):
        raise ValueError('invalid SHA-256')


def path_name(value):
    if not isinstance(value, str) or not value or '\\' in value:
        raise ValueError('invalid path')
    p = Path(value)
    if '..' in p.parts or str(p) != value:
        raise ValueError('noncanonical path: ' + value)
    return p


def no_link_parents(path):
    for parent in path.absolute().parents:
        if parent.is_symlink():
            raise ValueError('symlink ancestor: ' + str(parent))


def rows_by_path(rows):
    if not isinstance(rows, list):
        raise ValueError('inventory must be a list')
    result = {}
    for row in rows:
        if not isinstance(row, dict):
            raise ValueError('invalid inventory row')
        path_name(row.get('path'))
        kind = row.get('kind')
        fields = {'file': ['path', 'kind', 'sha256'],
                  'directory': ['path', 'kind'],
                  'symlink': ['path', 'kind', 'target'],
                  'zip': ['path', 'kind', 'entries']}
        if kind not in fields:
            raise ValueError('unsupported inventory kind')
        keys(row, fields[kind])
        if kind == 'file':
            sha(row['sha256'])
        if kind == 'symlink' and (not isinstance(row['target'], str) or not row['target']):
            raise ValueError('invalid link target')
        if kind == 'zip':
            entries = row['entries']
            if not isinstance(entries, dict):
                raise ValueError('invalid ZIP inventory')
            for name, value in entries.items():
                if not name or name.startswith('/') or '..' in name.split('/') or '\\' in name:
                    raise ValueError('invalid ZIP entry name')
                sha(value)
        if row['path'] in result:
            raise ValueError('duplicate inventory path')
        result[row['path']] = row
    return result


def load_bound(path, expected):
    sha(expected)
    data = Path(path).read_bytes()
    if digest(data) != expected:
        raise ValueError('manifest hash mismatch')
    manifest = json.loads(data, object_pairs_hook=unique_object)
    keys(manifest, ['version', 'roots', 'files', 'inventory'])
    if type(manifest['version']) is not int or manifest['version'] != 1:
        raise ValueError('unsupported version')
    selectors = []
    for field in ('roots', 'files'):
        values = manifest[field]
        if not isinstance(values, list):
            raise ValueError('selectors must be lists')
        for value in values:
            path_name(value)
        selectors.extend(values)
    if len(set(selectors)) != len(selectors):
        raise ValueError('duplicate selector')
    rows_by_path(manifest['inventory'])
    return manifest


def selected_paths(manifest):
    paths = set()

    def add(path, descend):
        no_link_parents(path)
        mode = path.lstat().st_mode  # Missing inputs fail, including explicit roots.
        name = str(path)
        if name in paths:
            raise ValueError('overlapping selectors: ' + name)
        paths.add(name)
        if descend and stat.S_ISDIR(mode):
            for child in sorted(path.iterdir()):
                add(child, True)

    for value in manifest['roots']:
        root = path_name(value)
        if root.is_symlink() or not root.is_dir():
            raise ValueError('root must be a real directory')
        add(root, True)
    for value in manifest['files']:
        path = path_name(value)
        if path.is_dir() and not path.is_symlink():
            raise ValueError('explicit files cannot be directories')
        add(path, False)
    return paths


def observe(path, declared):
    no_link_parents(path)
    mode = path.lstat().st_mode
    row = {'path': str(path)}
    if stat.S_ISLNK(mode):
        return dict(row, kind='symlink', target=os.readlink(path))
    if stat.S_ISDIR(mode):
        return dict(row, kind='directory')
    if not stat.S_ISREG(mode):
        raise ValueError('unsupported payload: ' + str(path))
    if declared['kind'] == 'zip':
        with zipfile.ZipFile(path) as archive:
            names = archive.namelist()
            if len(names) != len(set(names)):
                raise ValueError('duplicate ZIP entry')
            entries = {name: digest(archive.read(name)) for name in names}
        return dict(row, kind='zip', entries=entries)
    return dict(row, kind='file', sha256=digest(path.read_bytes()))


def verify(manifest):
    expected = rows_by_path(manifest['inventory'])
    actual = selected_paths(manifest)
    if actual != set(expected):
        raise ValueError('missing/extra inventory paths')
    for name, row in expected.items():
        if observe(Path(name), row) != row:
            raise ValueError('payload changed: ' + name)
    return len(expected)


def retire(prior, current, removed):
    """Require an exact partition of prior rows, unchanged survivors, and absence."""
    old = rows_by_path(prior['inventory'])
    protected = rows_by_path(current['inventory'])
    gone = rows_by_path(removed)
    if set(gone) & set(protected) or set(old) != set(gone) | set(protected):
        raise ValueError('retirement must partition prior inventory')
    for name, row in {**gone, **protected}.items():
        if old[name] != row:
            raise ValueError('retirement lacks prior-hash attribution: ' + name)
    for name in gone:
        path = Path(name)
        no_link_parents(path)
        if os.path.lexists(path):
            raise ValueError('retired path still exists: ' + name)
    return verify(current)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--manifest', required=True)
    parser.add_argument('--manifest-sha256', required=True)
    parser.add_argument('--retirement', help='hash-bound JSON with prior/current/removed bindings')
    parser.add_argument('--retirement-sha256')
    args = parser.parse_args()
    try:
        current = load_bound(args.manifest, args.manifest_sha256)
        if args.retirement:
            sha(args.retirement_sha256)
            data = Path(args.retirement).read_bytes()
            if digest(data) != args.retirement_sha256:
                raise ValueError('retirement hash mismatch')
            audit = json.loads(data, object_pairs_hook=unique_object)
            keys(audit, ['prior', 'prior_sha256', 'current_sha256', 'removed'])
            if audit['current_sha256'] != args.manifest_sha256:
                raise ValueError('current binding mismatch')
            count = retire(load_bound(audit['prior'], audit['prior_sha256']), current, audit['removed'])
        else:
            if args.retirement_sha256:
                raise ValueError('retirement path required')
            count = verify(current)
        print(json.dumps({'status': 'unchanged', 'protected_paths': count}, sort_keys=True))
    except (ValueError, OSError, TypeError, zipfile.BadZipFile, RuntimeError) as error:
        parser.exit(1, 'verification failed: ' + str(error) + '\n')


if __name__ == '__main__':
    main()
