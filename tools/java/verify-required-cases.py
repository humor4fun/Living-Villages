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


def unit_parameters(raw):
    """Only the reviewed JUnit authored styles; never infer types from XML."""
    if not raw.strip():
        return []
    require(re.fullmatch(r'\s*@org\.junit\.jupiter\.api\.io\.TempDir\s+'
                         r'java\.nio\.file\.Path\s+[A-Za-z_$][\w$]*\s*', raw) is not None,
            'Unsupported/ambiguous JUnit parameter signature')
    return ['java.nio.file.Path']


JAVA_NONCODE = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|/\*[\s\S]*?\*/|//[^\n]*')


def java_views(source):
    """Position-preserving code and comment-free views, not a Java evaluator."""
    # JLS3.3 translates eligible Unicode escapes BEFORE tokenization. Permit
    # payload-only escapes without changing raw offsets; never let a translated
    # delimiter/backslash/newline or an escape in code/comments alter our tokens.
    # Since translated backslashes are refused, raw contiguous-backslash parity
    # exactly determines eligibility for every accepted source prefix.
    tokens = list(JAVA_NONCODE.finditer(source))
    index = token_index = backslashes = 0
    while index < len(source):
        if source[index] != '\\':
            backslashes = 0
            index += 1
            continue
        if backslashes % 2 == 0 and source[index + 1:index + 2] == 'u':
            end = index + 1
            while end < len(source) and source[end] == 'u':
                end += 1
            digits = source[end:end + 4]
            require(re.fullmatch('[0-9a-fA-F]{4}', digits) is not None,
                    'Malformed eligible Java Unicode escape')
            while token_index < len(tokens) and tokens[token_index].end() <= index:
                token_index += 1
            token = tokens[token_index] if token_index < len(tokens) else None
            require(token is not None and token.start() < index < token.end() and
                    token[0][0] in ('"', "'"), 'Unsupported structural Java Unicode escape')
            decoded = chr(int(digits, 16))
            require(decoded not in ('\\', '\r', '\n', token[0][0]),
                    'Unsupported boundary-changing Java Unicode escape')
            index = end + 4
            backslashes = 0
        else:
            backslashes += 1
            index += 1
    blank = lambda match: re.sub(r'[^\n]', ' ', match[0])
    return (JAVA_NONCODE.sub(blank, source),
            JAVA_NONCODE.sub(lambda match: blank(match) if match[0].startswith('/') else match[0], source))


def server_template(raw, code, source_code):
    """Explicit template literal or the imported pinned Fabric constant only."""
    # Split on code commas, not commas inside a string literal. Both views have
    # identical offsets; quoted URLs and comment-like text remain literal data.
    ends = [m.start() for m in re.finditer(',', code)] + [len(code)]
    start, arguments = 0, {}
    for end in ends:
        part = raw[start:end].strip()
        start = end + 1
        match = re.fullmatch(r'([A-Za-z_$][\w$]*)\s*=\s*([\s\S]+)', part)
        require(match is not None, 'Unsupported GameTest annotation arguments')
        key, value = match.groups()
        require(key not in arguments and key in ('templateName', 'batchId', 'tickLimit'),
                'Duplicate/unsupported GameTest annotation member')
        if key == 'templateName':
            if value == 'FabricGameTest.EMPTY_STRUCTURE':
                require(re.findall(r'\bimport\s+([\w.]+\.FabricGameTest)\s*;', source_code) ==
                        ['net.fabricmc.fabric.api.gametest.v1.FabricGameTest'],
                        'Fabric template constant needs its explicit API import')
                require(not re.search(r'\b(?:class|interface|enum|record)\s+FabricGameTest\b|'
                                      r'\b[\w$<>.\[\]?]+\s+FabricGameTest\s*(?:[=;,)]|\[)', source_code),
                        'Shadowed Fabric template constant')
                arguments[key] = 'fabric-gametest-api-v1:empty'
            else:
                literal = re.fullmatch(r'"([a-z0-9_.-]+:[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*)"', value)
                require(literal is not None and all(p not in ('.', '..') for p in literal[1].split(':', 1)[1].split('/')),
                        'Unsupported explicit GameTest templateName')
                arguments[key] = literal[1]
        else:
            grammar = r'"(?:\\.|[^"\\\r\n])*"' if key == 'batchId' else r'[0-9]+'
            require(re.fullmatch(grammar, value) is not None, 'Unsupported GameTest annotation value')
            arguments[key] = value
    require('templateName' in arguments, 'Missing explicit GameTest templateName')
    return arguments['templateName']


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
        text, authored = java_views(path.read_text())
        package = re.search(r'\bpackage\s+([\w.]+)\s*;', text)
        require(package is not None, 'Missing package')
        clazz = package[1] + '.' + path.stem
        if kind == 'server':
            registered.append(clazz)
            declarations = list(re.finditer(r'\b(?:public\s+)?(?:final\s+)?class\s+(\w+)\s+implements\s+FabricGameTest\s*\{', text))
            require(len(declarations) == 1 and declarations[0][1] == path.stem,
                    'Unsupported/ambiguous server class declaration')
            declaration = declarations[0]
            before_class = text[:declaration.start()]
            require(before_class.count('{') == before_class.count('}'), 'Nested server class unsupported')
            depth, class_end = 1, None
            for index in range(declaration.end(), len(text)):
                depth += (text[index] == '{') - (text[index] == '}')
                if depth == 0:
                    class_end = index
                    break
            require(class_end is not None, 'Unclosed server class')
        annotation = 'GameTest' if kind == 'server' else 'Test'
        marks = re.findall(r'@(?:[\w$]+\.)*' + annotation + r'\b', text)
        methods = list(re.finditer(r'@' + annotation + r'\b\s*(?:\((?P<arguments>[^)]*)\)\s*)?(?:public\s+)?void\s+'
                                  r'(?P<name>\w+)\s*\((?P<parameters>[^()]*)\)', text))
        names = [method['name'] for method in methods]
        require(names and len(names) == len(marks) and len(names) == len(set(names)), 'Unsupported/missing/duplicate source cases')
        sources.append({'kind': kind, 'path': path.relative_to(root).as_posix(), 'sha256': sha(path)})
        for method in methods:
            name, parameters = method['name'], method['parameters']
            case = {'kind': kind, 'class': clazz, 'name': name}
            if kind == 'server':
                require(declaration.end() <= method.start() < class_end, 'Test outside its registered class')
                prefix = text[declaration.end():method.start()]
                require(prefix.count('{') == prefix.count('}'), 'Nested/unsupported server test method')
                require(method['arguments'] is not None, 'Missing explicit GameTest templateName')
                first, last = method.span('arguments')
                case['template_name'] = server_template(authored[first:last], text[first:last], text)
            else:
                case['parameter_types'] = unit_parameters(parameters)
                case['display_name'] = name + '(' + ', '.join(
                    p.rsplit('.', 1)[-1] for p in case['parameter_types']) + ')'
            cases.append(case)
    require(set(entries) == set(registered) and len(registered) == len(set(registered)), 'Registration/source drift')
    identities = [(c['kind'], c['class'].lower(), c['name'].lower()) for c in cases]
    require(len(identities) == len(set(identities)), 'Colliding native case identity')
    return {'version': 3, 'registration_sha256': sha(registration), 'sources': sources, 'cases': cases}


def verify(root, manifest, reports, not_before):
    require(manifest == inventory(root, [r['path'] for r in manifest['sources'] if r['kind'] == 'unit']), 'Source/manifest drift')
    require(0 < not_before <= time.time(), 'Invalid freshness bound')
    expected = manifest['cases']
    short_server_ids = Counter((c['class'].rsplit('.', 1)[-1].lower(), c['name'].lower())
                               for c in expected if c['kind'] == 'server')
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
            reported_name = case.get('name', '')
            clazz = case.get('classname', '').lower()
            matches = []
            for i, wanted in enumerate(expected):
                if wanted['kind'] != row['kind']:
                    continue
                full, short, method = wanted['class'].lower(), wanted['class'].rsplit('.', 1)[-1].lower(), wanted['name'].lower()
                if row['kind'] == 'unit':
                    if clazz in (full, short) and reported_name == wanted['display_name']:
                        matches.append(i)
                    continue
                name = reported_name.lower().removesuffix('()')
                # Custom-template qualification needs BOTH the exact authored
                # template classname and a unique qualified Java case identity.
                # Only the pinned default-empty template retains legacy Java /
                # absent-class report compatibility. JUnit never uses this path.
                qualified = name == full + '.' + method or (
                    name == short + '.' + method and short_server_ids[short, method] == 1)
                fabric_template = case.get('classname') == wanted['template_name']
                default_template = wanted['template_name'] == 'fabric-gametest-api-v1:empty'
                legacy_default = default_template and (
                    (clazz in (full, short) and name == method) or
                    (qualified and clazz in ('', full, short)))
                if (qualified and fabric_template) or legacy_default:
                    matches.append(i)
            require(len(matches) == 1, 'Missing/ambiguous/unexpected case identity: ' + reported_name)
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
    parser.add_argument('--unit', action='append', default=[],
                        help='Unit source: @Test void no-arg or reviewed fully qualified @TempDir Path signature')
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
