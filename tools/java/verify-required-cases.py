#!/usr/bin/env python3
"""Source-derived exact native inventory and fresh report verification. Runs no tests."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import sys
import time
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'workflow'))
import verify_inputs as inputs


def require(value, message):
    if not value:
        raise ValueError(message)


def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def inventory(root, units=()):
    root = Path(root)
    registration = root / 'java/src/gametest/resources/fabric.mod.json'
    entries = json.loads(registration.read_text(), object_pairs_hook=inputs.unique_object)['entrypoints']['fabric-gametest']
    require(entries and len(entries) == len(set(entries)), 'Missing/duplicate registration')
    sources, cases = [], []
    files = [('server', p) for p in sorted((root / 'java/src/gametest/java').rglob('*.java'))
             if re.search(r'implements\s+FabricGameTest\b', p.read_text())]
    files += [('unit', root / inputs.path_name(p)) for p in units]
    registered = []
    for kind, path in files:
        require(path.is_file() and not path.is_symlink() and path.resolve().is_relative_to(root.resolve()), 'Unsafe source')
        text = path.read_text()
        # Supported authored style only; comments cannot register phantom tests.
        text = re.sub(r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|/\*[\s\S]*?\*/|//[^\n]*',
                      lambda m: re.sub(r'[^\n]', ' ', m[0]), text)
        package = re.search(r'\bpackage\s+([\w.]+)\s*;', text)
        require(package is not None, 'Missing package')
        clazz = package[1] + '.' + path.stem
        if kind == 'server':
            registered.append(clazz)
        annotation = 'GameTest' if kind == 'server' else 'Test'
        marks = re.findall(r'@' + annotation + r'\b', text)
        names = re.findall(r'@' + annotation + r'\b\s*(?:\([^)]*\)\s*)?(?:public\s+)?void\s+(\w+)\s*\(', text)
        require(names and len(names) == len(marks) and len(names) == len(set(names)), 'Unsupported/missing/duplicate source cases')
        sources.append({'kind': kind, 'path': path.relative_to(root).as_posix(), 'sha256': sha(path)})
        cases.extend({'kind': kind, 'class': clazz, 'name': name} for name in names)
    require(set(entries) == set(registered) and len(registered) == len(set(registered)), 'Registration/source drift')
    identities = [(c['kind'], c['class'].lower(), c['name'].lower()) for c in cases]
    require(len(identities) == len(set(identities)), 'Colliding native case identity')
    return {'version': 1, 'registration_sha256': sha(registration), 'sources': sources, 'cases': cases}


def verify(root, manifest, reports, not_before):
    require(manifest == inventory(root, [r['path'] for r in manifest['sources'] if r['kind'] == 'unit']), 'Source/manifest drift')
    require(0 < not_before <= time.time(), 'Invalid freshness bound')
    expected = manifest['cases']
    seen, paths, records = Counter(), set(), []
    require(reports, 'Missing reports')
    for row in reports:
        inputs.keys(row, ['kind', 'path', 'sha256'])
        path = Path(row['path'])
        require(row['kind'] in ('unit', 'server') and path.resolve() not in paths, 'Duplicate/invalid report')
        paths.add(path.resolve())
        inputs.no_link_parents(path)
        require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= 16 * 1024 * 1024,
                'Missing/nonregular/oversized report')
        require(not_before <= path.stat().st_mtime <= time.time() and sha(path) == row['sha256'], 'Stale/changed report')
        raw = path.read_bytes()
        require(b'<!DOCTYPE' not in raw.upper() and b'<!ENTITY' not in raw.upper(), 'XML declarations unsupported')
        xml = ET.fromstring(raw)
        require(xml.tag in ('testsuite', 'testsuites'), 'Invalid report root')
        for suite in xml.iter():
            if suite.tag in ('testsuite', 'testsuites'):
                for field in ('failures', 'errors', 'skipped', 'disabled'):
                    require(int(suite.get(field, '0')) == 0, 'Unsuccessful suite')
                if 'tests' in suite.attrib:
                    require(int(suite.get('tests')) == len(list(suite.iter('testcase'))), 'Contradictory suite count')
        actual = list(xml.iter('testcase'))
        require(actual, 'Empty report')
        for case in actual:
            require(case.get('status', '').lower() in ('', 'run', 'passed') and
                    not any(list(case.iter(tag)) for tag in ('failure', 'error', 'skipped')), 'Unsuccessful case')
            name = case.get('name', '').lower().removesuffix('()')
            clazz = case.get('classname', '').lower()
            matches = []
            for i, wanted in enumerate(expected):
                if wanted['kind'] != row['kind']:
                    continue
                full, short, method = wanted['class'].lower(), wanted['class'].rsplit('.', 1)[-1].lower(), wanted['name'].lower()
                # Fabric classname is a structure template, not a Java class.
                # Support only the observed pinned template and an exact qualified
                # name; the common len(matches) check still rejects short-class
                # collisions across registered packages. Never allow unit fallback.
                qualified = name in (full + '.' + method, short + '.' + method)
                fabric_template = (row['kind'] == 'server' and
                                   case.get('classname') == 'fabric-gametest-api-v1:empty')
                if (clazz in (full, short) and name == method) or (
                        qualified and (clazz in ('', full, short) or fabric_template)):
                    matches.append(i)
            require(len(matches) == 1, 'Missing/ambiguous/unexpected case identity: ' + name)
            seen[matches[0]] += 1
        records.append(row)
    require(seen == Counter({i: 1 for i in range(len(expected))}), 'Missing/duplicate required case')
    return {'status': 'passed', 'required_cases': len(expected), 'reports': records,
            'source_manifest_sha256': hashlib.sha256(json.dumps(manifest, sort_keys=True).encode()).hexdigest()}


def bound(path, expected):
    require(sha(path) == expected, 'Manifest/report inventory hash mismatch')
    return json.loads(Path(path).read_text(), object_pairs_hook=inputs.unique_object)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['inventory', 'verify'])
    parser.add_argument('--root', type=Path, default=Path('.'))
    parser.add_argument('--unit', action='append', default=[], help='Unit source relative to root; supported @Test void methods')
    parser.add_argument('--manifest')
    parser.add_argument('--manifest-sha256')
    parser.add_argument('--reports')
    parser.add_argument('--reports-sha256')
    parser.add_argument('--not-before', type=float)
    args = parser.parse_args()
    try:
        result = inventory(args.root, args.unit) if args.action == 'inventory' else verify(args.root,
            bound(args.manifest, args.manifest_sha256), bound(args.reports, args.reports_sha256), args.not_before)
        print(json.dumps(result, indent=2, sort_keys=True))
        return 0
    except Exception as exc:
        print('FAIL CLOSED: ' + str(exc), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
