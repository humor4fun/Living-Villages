#!/usr/bin/env python3
"""Strict fresh npm report verification; no execution, retry or fallback."""
import json
import math
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time

# Verification must not create an untracked __pycache__ in a clean source tree.
sys.dont_write_bytecode = True
import runner as r

ROOT = Path(__file__).resolve().parents[2]


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        r.require(key not in result, 'Duplicate JSON key')
        result[key] = value
    return result


def invalid_constant(value):
    raise ValueError('Nonfinite JSON constant: ' + value)


def verify(output, started, node, ledger, grant, reservation, reservation_hash,
           timeout, admission_timeout, rss_limit, python, python_hash, binding, binding_hash):
    r.require(r.digest(binding) == binding_hash, 'Frozen runtime binding changed')
    frozen = json.loads(binding.read_text(), object_pairs_hook=unique_object)
    r.require(frozen['schema_version'] == 1 and
              frozen['binding']['runtime']['python_path'] == python and
              frozen['binding']['runtime']['python_sha256'] == python_hash, 'Wrong declared Python binding')
    r.require(str(Path(sys.executable).resolve()) == python and r.digest(sys.executable) == python_hash,
              'Wrong pinned Python runtime')
    report_file = output / 'report.json'
    r.require(report_file.is_file() and not report_file.is_symlink() and
              0 < report_file.stat().st_size <= r.MAX_REPORT, 'Missing/nonregular/oversized report')
    raw = report_file.read_text()
    r.require(raw.endswith('\n'), 'Truncated report JSON')
    claimed = json.loads(raw, object_pairs_hook=unique_object, parse_constant=invalid_constant)
    r.require(claimed['root'] == str(ROOT), 'Wrong source root')
    report = r.verify_report(report_file)
    r.require(report['schema'] == 1 and report['mode'] == 'isolated', 'Wrong report schema/mode')
    r.require(report['root'] == str(ROOT), 'Wrong source root')
    r.require(started <= report['started_unix'] <= report['ended_unix'] <= time.time(), 'Stale/future report')
    source = r.source_identity(ROOT)
    r.require(report['source'] == source, 'Wrong/current source mismatch')
    rows = r.inventory(ROOT, ROOT / 'tests/inventory.json')
    r.require({row['path'] for row in rows} ==
              {p.relative_to(ROOT).as_posix() for p in (ROOT / 'tests').glob('*.test.js')},
              'Full canonical inventory required')
    r.require(report['inventory'] == rows, 'Wrong canonical inventory')
    r.require(all(isinstance(c['duration_ms'], (int, float)) and math.isfinite(c['duration_ms'])
                  and c['duration_ms'] >= 0 for c in report['cases']), 'Invalid case timing')
    node = Path(node).resolve()
    r.require(node == Path(shutil.which('node')).resolve(), 'Dispatcher/worker Node mismatch')
    runtime = {'node': str(node), 'node_version': subprocess.check_output([str(node), '--version'], text=True).strip(),
               'node_sha256': r.digest(node), 'python': str(Path(sys.executable).resolve()),
               'python_sha256': r.digest(sys.executable), 'python_version': sys.version, 'host': list(os.uname())}
    r.require(report['runtime'] == runtime, 'Wrong current runtime')
    tools = {str(r.HERE / 'runner.py'): r.digest(r.HERE / 'runner.py'),
             'events.mjs': r.digest(ROOT / 'tools/test-runner/events.mjs')}
    r.require(report['tools'] == tools, 'Wrong current tools')
    budget = r.Budget(ledger, grant)
    r.require(report['budget'] == {'ledger': str(ledger.resolve()), 'grant': grant,
              'total': budget.total, 'external_weight': budget.external_weight, 'workers': 2}, 'Wrong admission')
    r.require(report['sampling']['limit_mib'] == rss_limit, 'Wrong RSS bound')
    r.require(len(report['jobs']) == len(rows), 'Incomplete isolated jobs')
    for job, row in zip(report['jobs'], rows):
        r.require(job['files'] == [row['path']] and job['entry'] == row['path'] and
                  job['weight'] == row['weight'], 'Wrong isolated job inventory/weight/order')
        r.require(job['source_sha256'] == {row['path']: source['files'][row['path']]}, 'Wrong job source')
        argv = [str(node), '--test-reporter=' + str(ROOT / 'tools/test-runner/events.mjs'),
                '--test-reporter-destination=' + str(output / job['events']), row['path']]
        r.require(job['argv'] == argv, 'Wrong job argv')
        r.require(report['started_unix'] <= job['started_unix'] <= job['ended_unix'] <= report['ended_unix'],
                  'Stale job')
    r.require(r.digest(reservation) == reservation_hash, 'Wrapper reservation changed')
    wrappers = json.loads(reservation.read_text(), object_pairs_hook=unique_object)
    r.require(wrappers['schema'] == 1 and wrappers['grant'] == grant and wrappers['npm_node_wrappers'] == 2
              and r.positive_finite(wrappers['reserved_memory_mib']), 'Invalid separate wrapper reservation')
    r.write_json(output / 'npm-verification.json', {
        'schema': 1, 'status': 'passed', 'report_sha256': r.digest(report_file),
        'source': {'head': source['head'], 'tree': source['tree']},
        'pinned_python': {'path': python, 'sha256': python_hash,
                          'binding': str(binding), 'binding_sha256': binding_hash},
        'wrapper_reservation': wrappers, 'wrapper_reservation_sha256': reservation_hash,
        'wrapper_reservation_path': str(reservation), 'passive_outer_node_wrappers': 2,
        'wrapper_memory_scope': 'Separately manager-reserved; not sampled by direct runner RSS',
        'bounds': {'timeout': timeout, 'admission_timeout': admission_timeout, 'rss_limit_mib': rss_limit},
        'bridge_tools': {p: r.digest(ROOT / p) for p in ['tests/run.mjs',
            'tools/test-runner/npm-isolated.mjs', 'tools/test-runner/verify-current.py']}})
    print(f'Verified fresh full isolated report: {report["case_count"]} cases; two separately reserved outer Node wrappers')


if __name__ == '__main__':
    try:
        (output, started, node, ledger, grant, reservation, reservation_hash, timeout, admission, rss,
         python, python_hash, binding, binding_hash) = sys.argv[1:]
        verify(Path(output), float(started), node, Path(ledger), grant, Path(reservation), reservation_hash,
               r.positive_finite(timeout), r.positive_finite(admission), r.positive_finite(rss),
               python, python_hash, Path(binding), binding_hash)
    except (Exception, KeyboardInterrupt) as exc:
        print(f'FAIL CLOSED: {type(exc).__name__}: {exc}', file=sys.stderr)
        sys.exit(1)
