#!/usr/bin/env python3
"""Ordinary zero-argument npm capture and strict TAP verification; never grants admission."""
import argparse
from collections import Counter
import json
import math
import os
from pathlib import Path
import re
import shutil
import sys
import time

sys.dont_write_bytecode = True
import observe
import runner as r
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'workflow'))
import verify_inputs as inputs


def load(path, expected):
    r.require(r.digest(path) == expected, 'Plan hash mismatch')
    return json.loads(Path(path).read_text(), object_pairs_hook=inputs.unique_object)


def guard(plan):
    inputs.keys(plan, ['cwd', 'source', 'base', 'dependencies', 'guards', 'inventory', 'node', 'npm_cli',
                       'run_id', 'not_before', 'timeout', 'cleanup_timeout', 'per_stream_limit_bytes',
                       'total_limit_bytes', 'bindings'])
    root = Path(plan['cwd'])
    r.require(root.is_absolute() and r.source_identity(root) == plan['source'], 'Source changed')
    for row in [plan['base'], *plan['dependencies'].values()]:
        inputs.keys(row, ['ref', 'commit'])
        import subprocess
        actual = subprocess.check_output(['git', '-C', str(root), 'rev-parse', row['ref'] + '^{commit}'], text=True).strip()
        r.require(actual == row['commit'], 'Dependency/base changed')
    for row in plan['guards']:
        inputs.verify(inputs.load_bound(row['manifest'], row['sha256']))
    rows = r.inventory(root, root / 'tests/inventory.json')
    r.require(rows == plan['inventory'] and {x['path'] for x in rows} ==
              {p.relative_to(root).as_posix() for p in (root / 'tests').glob('*.test.js')}, 'Full inventory mismatch')
    r.require(not any(os.environ.get(k) for k in ('NODE_OPTIONS', 'NODE_TEST_CONTEXT', 'NODE_V8_COVERAGE')),
              'Unexpected Node environment')
    return rows


def bindings(plan, path, sha):
    result = dict(plan['bindings'])
    r.require(str(Path(shutil.which('node')).resolve()) == plan['node'], 'npm script Node/PATH mismatch')
    for name in ('node', 'npm_cli'):
        r.require(str(Path(plan[name])) in result, 'Unbound runtime: ' + name)
    # This is the full implementation closure; workflow additionally freezes all source.
    for p in (Path(__file__), Path(observe.__file__), Path(r.__file__), Path(inputs.__file__)):
        r.require(result.get(str(p.resolve())) == r.digest(p), 'Unbound/changed helper: ' + p.name)
    result[str(Path(path).resolve())] = sha
    for row in plan['guards']:
        r.require(result.get(row['manifest']) == row['sha256'], 'Unbound guard manifest')
    r.require(all(Path(p).is_absolute() and r.digest(p) == h for p, h in result.items()), 'Changed input')
    return result


def tap(raw):
    """Parse the successful Node TAP dialect, including every nested plan/result.

    Unknown syntax fails rather than silently accepting a new reporter dialect.
    No summary-only or numeric minimum can stand in for case execution.
    """
    r.require(raw.endswith('\n'), 'Truncated TAP')
    lines = raw.splitlines()
    r.require(lines.count('TAP version 13') == 1, 'Missing/duplicate TAP header')
    header = lines.index('TAP version 13')
    r.require(not any(re.match(r'(?:\s*(?:not )?ok \d|\s*1\.\.|# (?:tests|suites|pass|fail|cancelled|skipped|todo) )', x)
                      for x in lines[:header]), 'TAP fragment before header')
    frames = {0: {'ids': [], 'pending': None, 'closed': False}}
    cases, summary = [], {}
    diagnostic = False
    last = None
    for line in lines[header + 1:]:
        if not line:
            continue
        if diagnostic:
            if line == ' ' * (last['depth'] * 4 + 2) + '...':
                r.require(last.get('kind') in ('test', 'suite') and 'duration' in last, 'Incomplete result diagnostic')
                diagnostic = False
                continue
            r.require(line.startswith(' ' * (last['depth'] * 4 + 2)) and
                      not line[last['depth'] * 4 + 2:].startswith(' '), 'Invalid diagnostic indentation')
            m = re.fullmatch(r'\s+(duration_ms: ([0-9]+(?:\.[0-9]+)?)|type: [\'\"]?(test|suite)[\'\"]?)', line)
            r.require(m is not None, 'Unexpected success diagnostic')
            key = 'duration' if m[2] is not None else 'kind'
            r.require(key not in last, 'Duplicate diagnostic')
            last[key] = float(m[2]) if key == 'duration' else m[3]
            r.require(key != 'duration' or math.isfinite(last[key]), 'Invalid duration')
            continue
        if last and line == ' ' * (last['depth'] * 4 + 2) + '---':
            r.require('kind' not in last, 'Duplicate result diagnostic')
            diagnostic = True
            continue
        m = re.fullmatch(r'# (tests|suites|pass|fail|cancelled|skipped|todo|duration_ms) ([0-9]+(?:\.[0-9]+)?)', line)
        if m:
            r.require(frames[0]['closed'] and m[1] not in summary, 'Early/duplicate summary')
            r.require(m[1] == 'duration_ms' or m[2].isdigit(), 'Noninteger case count')
            summary[m[1]] = float(m[2])
            r.require(math.isfinite(summary[m[1]]), 'Invalid summary number')
            continue
        r.require(not summary, 'Content after summary')
        spaces = len(line) - len(line.lstrip(' '))
        r.require(spaces % 4 == 0, 'Invalid TAP indentation')
        depth = spaces // 4
        text = line[spaces:]
        r.require(depth in frames and not frames[depth]['closed'], 'Unexpected/closed TAP scope')
        frame = frames[depth]
        if text.startswith('# Subtest: '):
            r.require(frame['pending'] is None, 'Unfinished subtest')
            frame['pending'] = text[len('# Subtest: '):]
            frames[depth + 1] = {'ids': [], 'pending': None, 'closed': False}
        elif (m := re.fullmatch(r'ok ([1-9][0-9]*) - (.+)', text)):
            child = frames.get(depth + 1)
            r.require(frame['pending'] == m[2] and (not child['ids'] or child['closed']) and child['pending'] is None,
                      'Missing/mismatched/incomplete subtest')
            r.require('# SKIP' not in text.upper() and '# TODO' not in text.upper(), 'Skipped/todo')
            frame['ids'].append(int(m[1]))
            r.require(frame['ids'] == list(range(1, len(frame['ids']) + 1)), 'Case numbering mismatch')
            last = {'depth': depth, 'name': m[2]}
            cases.append(last)
            del frames[depth + 1]
            frame['pending'] = None
        elif (m := re.fullmatch(r'1\.\.([0-9]+)', text)):
            r.require(frame['pending'] is None and len(frame['ids']) == int(m[1]), 'Incomplete TAP plan')
            frame['closed'] = True
        else:
            raise ValueError('Unexpected TAP line: ' + text[:120])
    r.require(not diagnostic and len(frames) == 1 and frames[0]['closed'] and cases and
              all('kind' in c for c in cases), 'Incomplete TAP')
    expected = {'tests', 'suites', 'pass', 'fail', 'cancelled', 'skipped', 'todo', 'duration_ms'}
    r.require(set(summary) == expected, 'Missing summary')
    counts = Counter(c['kind'] for c in cases)
    r.require(counts['test'] > 0 and summary['tests'] == summary['pass'] == counts['test'] and summary['suites'] == counts['suite'] and
              all(summary[k] == 0 for k in ('fail', 'cancelled', 'skipped', 'todo')), 'Contradictory/failing summary')
    return {'summary': summary, 'cases': cases}


def capture(plan, path, sha, output):
    guard(plan)
    bound = bindings(plan, path, sha)
    r.require(math.isfinite(plan['not_before']) and 0 < plan['not_before'] <= time.time() and
              isinstance(plan['run_id'], str) and bool(plan['run_id']), 'Invalid freshness binding')
    result = observe.observe([plan['node'], plan['npm_cli'], 'test'], plan['cwd'], output,
        bindings=bound, node=plan['node'], timeout=plan['timeout'], cleanup_timeout=plan['cleanup_timeout'],
        rss_limit_mib=None, per_stream_limit_bytes=plan['per_stream_limit_bytes'],
        total_limit_bytes=plan['total_limit_bytes'], measure_rss=False)
    errors = []
    try:
        guard(plan)
    except Exception as exc:
        errors.append(str(exc))
    receipt = {'schema': 1, 'plan_sha256': sha, 'run_id': plan['run_id'],
               'capture_sha256': r.digest(Path(output) / 'receipt.json'), 'source_errors': errors}
    with (Path(output) / 'canonical.json').open('x') as stream:
        json.dump(receipt, stream, indent=2); stream.write('\n'); stream.flush(); os.fsync(stream.fileno())
    return result['status'] == 'passed' and not errors


def verify(plan, path, sha, output):
    guard(plan)
    bound = bindings(plan, path, sha)
    output = Path(output)
    meta = json.loads((output / 'canonical.json').read_text(), object_pairs_hook=inputs.unique_object)
    r.require(meta == {'schema': 1, 'plan_sha256': sha, 'run_id': plan['run_id'],
                      'capture_sha256': r.digest(output / 'receipt.json'), 'source_errors': []}, 'Wrong canonical receipt')
    receipt = json.loads((output / 'receipt.json').read_text(), object_pairs_hook=inputs.unique_object)
    r.require(receipt['status'] == 'passed' and receipt['exit_code'] == 0 and not receipt['errors'] and
              receipt['binding_unchanged'] and receipt['cleanup_complete'] and receipt['captured_output_complete'] and
              receipt['captured_eof'] and not receipt['output_overflow'] and not receipt['residual_witnessed_descendants'], 'Capture failed')
    r.require(receipt['bindings'] == bound and receipt['argv'] == [plan['node'], plan['npm_cli'], 'test'] and
              receipt['cwd'] == plan['cwd'] and receipt['rss_scope'] == 'NOT_MEASURED', 'Wrong invocation')
    r.require(math.isfinite(plan['not_before']) and 0 < plan['not_before'] <= receipt['started_unix'] <= receipt['ended_unix'] <= time.time(), 'Stale/future capture')
    for name in ('stdout', 'stderr'):
        r.require((output / (name + '.log')).stat().st_size <= min(plan['per_stream_limit_bytes'], r.MAX_REPORT), 'Oversized log')
        row = receipt['logs'][name]
        r.require(row == {'path': name + '.log', 'sha256': r.digest(output / (name + '.log'))}, 'Log hash mismatch')
    result = tap((output / 'stdout.log').read_text())
    return {'status': 'passed', 'run_id': plan['run_id'], 'plan_sha256': sha,
            'capture_sha256': meta['capture_sha256'], 'tap': result, 'rss_scope': 'NOT_MEASURED'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['capture', 'verify'])
    parser.add_argument('--plan', required=True, type=Path)
    parser.add_argument('--plan-sha256', required=True)
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    try:
        plan = load(args.plan, args.plan_sha256)
        if args.action == 'capture':
            return 0 if capture(plan, args.plan, args.plan_sha256, args.output) else 1
        print(json.dumps(verify(plan, args.plan, args.plan_sha256, args.output), sort_keys=True))
        return 0
    except Exception as exc:
        print('FAIL CLOSED: ' + str(exc), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
