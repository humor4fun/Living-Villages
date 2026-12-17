#!/usr/bin/env python3
"""Opt-in Linux Node 22 suite profiler. No default/adoption or readiness changes."""
import argparse
from collections import Counter
from contextlib import contextmanager
import fcntl
import hashlib
import json
import math
import os
from pathlib import Path
import shutil
import signal
import stat
import subprocess
import sys
import time
import uuid

HERE = Path(__file__).resolve().parent
MAX_REPORT = 128 * 1024 * 1024


def require(condition, message):
    if not condition:
        raise ValueError(message)


def positive_finite(value):
    number = float(value)
    if not math.isfinite(number) or number <= 0:
        raise argparse.ArgumentTypeError('must be finite and positive')
    return number


def digest(path):
    h = hashlib.sha256()
    with open(path, 'rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()


def write_json(path, data):
    path.write_text(json.dumps(data, indent=2, sort_keys=True) + '\n')


def source_identity(root):
    def git(*args):
        return subprocess.check_output(['git', '-C', str(root), *args])
    require(not git('status', '--porcelain', '--untracked-files=normal').strip(),
            'Source must be committed and clean before profiling')
    files = {}
    for item in git('ls-files', '-z').decode().split('\0'):
        if not item:
            continue
        p = root / item
        require(stat.S_ISREG(p.lstat().st_mode), f'Nonregular source: {item}')
        files[item] = digest(p)
    return {'head': git('rev-parse', 'HEAD').decode().strip(),
            'tree': git('rev-parse', 'HEAD^{tree}').decode().strip(), 'files': files}


def inventory(root, file):
    rows = json.loads(file.read_text())
    require(isinstance(rows, list) and rows, 'Empty/malformed inventory')
    seen = set()
    for row in rows:
        require(isinstance(row, dict) and set(row) == {'path', 'weight'}, 'Malformed inventory row')
        p, weight = row['path'], row['weight']
        require(isinstance(p, str) and not Path(p).is_absolute() and '..' not in Path(p).parts,
                'Unsafe inventory path')
        require(p not in seen, f'Duplicate inventory file: {p}')
        seen.add(p)
        require(type(weight) is int and 1 <= weight <= 4, f'Invalid weight: {p}')
        require((root / p).is_file() and not (root / p).is_symlink(), f'Missing/nonregular file: {p}')
    return rows


def parse_events(file, root, expected):
    """Require complete native execution accounting, including suites and nested paths."""
    require(0 < file.stat().st_size <= MAX_REPORT, 'Missing/oversized report')
    raw = file.read_text()
    require(raw.endswith('\n'), 'Truncated report')
    events = [json.loads(line) for line in raw.splitlines()]
    require(events and events[-1] == {'type': 'lv:report:end', 'events': len(events) - 1},
            'Missing/truncated terminal report')
    summaries = [e['data'] for e in events[:-1] if e.get('type') == 'test:summary']
    require(len(summaries) == 1, 'Missing/duplicate summary')
    summary = summaries[0]
    require(summary.get('success') is True, 'Child summary failed')
    counts = summary['counts']
    require(all(counts[k] == 0 for k in ['failed', 'cancelled', 'skipped', 'todo']),
            'Failed/skipped/todo/cancelled cases')
    stacks, cases, seen = [], [], set()
    accounting = {k: Counter() for k in ['test:enqueue', 'test:dequeue', 'test:complete', 'test:start', 'test:pass']}
    def identity(d):
        p = Path(d['file']).resolve().relative_to(root).as_posix()
        return (p, d['line'], d['column'], d['nesting'], d['name'])
    for e in events[:-1]:
        kind, d = e['type'], e.get('data', {})
        require(kind != 'lv:report:end', 'Duplicate terminal report')
        require(kind != 'test:fail', 'Child case failed')
        if kind not in accounting:
            continue
        key = identity(d)
        accounting[kind][key] += 1
        if kind == 'test:start':
            depth = d['nesting']
            require(0 <= depth <= len(stacks), 'Missing parent case')
            stacks[depth:] = [d['name']]
        if kind == 'test:pass':
            depth = d['nesting']
            require(len(stacks) > depth and stacks[depth] == d['name'], 'Missing/misordered case start')
            require(not d.get('skip') and not d.get('todo'), 'Skipped/todo case')
            case = {'file': key[0], 'line': key[1], 'column': key[2],
                    'path': stacks[:depth + 1], 'name': d['name'],
                    'kind': d['details']['type'], 'status': 'passed'}
            marker = json.dumps(case, sort_keys=True)
            require(marker not in seen, 'Duplicate case identity')
            seen.add(marker)
            cases.append({**case, 'duration_ms': d['details']['duration_ms']})
    require(all(c == accounting['test:pass'] for c in accounting.values()), 'Incomplete case event accounting')
    require(cases and {c['file'] for c in cases} == set(expected), 'Missing/unexpected file cases')
    tests = sum(c['kind'] == 'test' for c in cases)
    suites = sum(c['kind'] == 'suite' for c in cases)
    require(tests + suites == len(cases), 'Unknown case kind')
    require(counts['tests'] == tests and counts['passed'] == tests and counts['suites'] == suites,
            'Case/summary count mismatch')
    require(counts['topLevel'] == sum(len(c['path']) == 1 for c in cases), 'Top-level count mismatch')
    plans = [e['data']['count'] for e in events[:-1]
             if e['type'] == 'test:plan' and e['data']['nesting'] == 0]
    require(plans == [counts['topLevel']], 'Missing/duplicate/inconsistent root plan')
    return cases


class Budget:
    """One manager-created ledger shared by ALL outer jobs, not one per worker.

    Nonparticipating legacy jobs must occupy external_weight. Stale reservations
    fail closed; only the manager may inspect/remove them, never kill by stored PID.
    """
    def __init__(self, path, grant):
        self.path, self.grant = path, grant
        self.tokens = set()
        with self.locked() as state:
            self.validate(state)
            self.total = state['total']
            self.external_weight = state['external_weight']

    def validate(self, state):
        require(state.get('schema') == 1 and state.get('grant') == self.grant and self.grant,
                'Manager ledger/grant mismatch')
        require(type(state.get('total')) is int and 1 <= state['total'] <= 4, 'TOTAL budget must be 1..4')
        require(type(state.get('external_weight')) is int and 0 <= state['external_weight'] <= state['total'],
                'Invalid external weight')
        require(isinstance(state.get('leases'), dict), 'Malformed leases')
        for row in state['leases'].values():
            require(type(row.get('weight')) is int and 1 <= row['weight'] <= state['total'], 'Invalid lease')
        require(sum(r['weight'] for r in state['leases'].values()) + state['external_weight'] <= state['total'],
                'Global TOTAL budget exceeded')

    @contextmanager
    def locked(self):
        # Never replace/unlink this inode while admitted jobs exist (flock invariant).
        fd = os.open(self.path, os.O_RDWR | os.O_NOFOLLOW)
        with os.fdopen(fd, 'r+') as stream:
            fcntl.flock(stream, fcntl.LOCK_EX)
            state = json.load(stream)
            yield state
            stream.seek(0)
            json.dump(state, stream, sort_keys=True)
            stream.truncate()
            stream.flush()
            os.fsync(stream.fileno())

    def acquire(self, weight):
        with self.locked() as state:
            self.validate(state)
            require(state['total'] == self.total and state['external_weight'] == self.external_weight,
                    'Admission changed during run')
            if weight + state['external_weight'] + sum(r['weight'] for r in state['leases'].values()) > self.total:
                return None
            token = uuid.uuid4().hex
            state['leases'][token] = {'weight': weight, 'owner_pid': os.getpid()}
            self.tokens.add(token)
            self.last_admission = {'external_weight': state['external_weight'],
                'reserved_weight': sum(r['weight'] for r in state['leases'].values()),
                'total': state['total']}
            return token

    def release(self, token):
        with self.locked() as state:
            require(token in self.tokens and token in state['leases'], 'Lost own lease')
            del state['leases'][token]
            self.tokens.remove(token)


def process_tree(pid):
    """Read only this process and its descendants: no ps, argv, settings or history."""
    found = {}
    def visit(current):
        try:
            status = Path(f'/proc/{current}/status').read_text()
            rss = next((int(line.split()[1]) for line in status.splitlines() if line.startswith('VmRSS:')), 0)
            found[current] = rss
            # Include children of every thread (not just the group leader).
            for task in Path(f'/proc/{current}/task').iterdir():
                try:
                    children = (task / 'children').read_text().split()
                except (FileNotFoundError, ProcessLookupError):
                    continue  # A vanished thread must not hide surviving siblings.
                for child in children:
                    if int(child) not in found:
                        visit(int(child))
        except (FileNotFoundError, ProcessLookupError):
            pass  # ENOENT/ESRCH only: exit between /proc reads
    visit(pid)
    return found


def stop(job):
    # Live Popen-owned group only, never a PID recovered from an evidence file.
    residual = job['process'].poll() is not None
    try:
        os.killpg(job['process'].pid, signal.SIGKILL)
    except ProcessLookupError:
        residual = False
    job['process'].wait()
    return residual


def run(root, mode, output, ledger, grant, timeout=900, admission_timeout=30, workers=2, rss_limit_mib=4096):
    require(sys.platform == 'linux' and Path('/proc/self/status').exists(), 'Linux /proc required')
    require(workers == 2, 'Initial isolated policy requires exactly two worker slots')
    require(all(math.isfinite(value) and value > 0
                for value in [timeout, admission_timeout, rss_limit_mib]),
            'Timeouts/RSS limit must be finite and positive')
    root = root.resolve()
    output = output.resolve()
    require(not output.exists(), 'Evidence directory already exists')
    before = source_identity(root)
    rows = inventory(root, root / 'tests/inventory.json')
    node = Path(shutil.which('node')).resolve()
    version = subprocess.check_output([str(node), '--version'], text=True).strip()
    require(version.startswith('v22.'), 'Pinned Node 22 runtime required')
    require(not any(os.environ.get(k) for k in ['NODE_OPTIONS', 'NODE_TEST_CONTEXT', 'NODE_V8_COVERAGE']),
            'Ambient Node options/test/coverage context not allowed')
    runtime = {'node': str(node), 'node_version': version, 'node_sha256': digest(node),
               'python': str(Path(sys.executable).resolve()), 'python_sha256': digest(sys.executable),
               'python_version': sys.version, 'host': list(os.uname())}
    budget = Budget(ledger, grant)
    # Reserve source-check's full chain even in serial. Isolated source-check runs
    # alone inside this invocation; the ledger also constrains all other outer jobs.
    jobs = [{'files': [r['path'] for r in rows], 'weight': max(r['weight'] for r in rows),
             'entry': 'tests/run.mjs'}] if mode == 'serial' else [
        {'files': [r['path']], 'weight': r['weight'], 'entry': r['path']} for r in rows]
    require(all(j['weight'] <= budget.total - budget.external_weight for j in jobs),
            'Admission cannot accommodate heaviest validator chain')
    output.mkdir(parents=True)
    report = {'schema': 1, 'root': str(root), 'tools': {str(HERE / 'runner.py'): digest(HERE / 'runner.py'),
              'events.mjs': digest(root / 'tools/test-runner/events.mjs')}, 'mode': mode, 'status': 'failed', 'source': before, 'runtime': runtime,
              'inventory': rows, 'budget': {'ledger': str(ledger.resolve()), 'grant': grant,
              'total': budget.total, 'external_weight': budget.external_weight, 'workers': workers},
              'sampling': {'interval_ms': 20, 'scope': 'own coordinator and live descendant tree',
                           'rss': 'sampled simultaneous RSS KiB; short-lived peaks may be missed',
                           'limit_mib': rss_limit_mib,
                           'process_count_guard': 'job root plus ALL descendants, including npm/shell if present; '
                                                  'Python coordinator excluded; profiler launches Node directly'},
              'started_unix': time.time(), 'jobs': [], 'cases': []}
    active, peak, max_processes = [], 0, 0
    completed_cases = {}
    started = time.monotonic()
    waiting_since = started
    error = None
    try:
        while jobs or active:
            exclusive = any(j['weight'] >= 3 for j in active)
            while jobs and len(active) < (1 if mode == 'serial' else workers) and not exclusive:
                j = jobs[0]
                if j['weight'] >= 3 and active:
                    break
                token = budget.acquire(j['weight'])
                if token is None:
                    break
                jobs.pop(0)
                index = len(report['jobs'])
                record = {'files': j['files'], 'weight': j['weight'], 'entry': j['entry'],
                          'stdout': f'{index}.stdout.log', 'stderr': f'{index}.stderr.log',
                          'events': f'{index}.events.jsonl', 'started_unix': time.time(),
                          'source_sha256': {p: before['files'][p] for p in j['files']},
                          'global_admission': budget.last_admission}
                argv = [str(node), '--test-reporter=' + str(root / 'tools/test-runner/events.mjs'),
                        '--test-reporter-destination=' + str(output / record['events']), j['entry']]
                record['argv'] = argv
                report['jobs'].append(record)
                handles = []
                try:
                    handles = [open(output / record[k], 'wb') for k in ['stdout', 'stderr']]
                    proc = subprocess.Popen(argv, cwd=root, stdout=handles[0], stderr=handles[1],
                                            start_new_session=True)
                except BaseException:
                    for handle in handles:
                        handle.close()
                    budget.release(token)
                    raise
                active.append({**j, 'process': proc, 'token': token, 'record': record,
                               'handles': handles, 'start': time.monotonic(), 'peak': 0, 'max_processes': 0})
                exclusive = j['weight'] >= 3
                waiting_since = time.monotonic()
            own = process_tree(os.getpid())
            peak = max(peak, sum(own.values()))
            max_processes = max(max_processes, len(own))
            require(sum(own.values()) / 1024 <= rss_limit_mib, 'Own process-tree RSS limit exceeded')
            for job in list(active):
                proc, record = job['process'], job['record']
                for key in ['stdout', 'stderr', 'events']:
                    p = output / record[key]
                    require(not p.exists() or p.stat().st_size <= MAX_REPORT, 'Output/report size limit exceeded')
                tree = process_tree(proc.pid)
                job['peak'] = max(job['peak'], sum(tree.values()))
                job['max_processes'] = max(job['max_processes'], len(tree))
                require(len(tree) <= job['weight'], 'Observed descendant process count exceeds reserved weight')
                require(time.monotonic() - job['start'] < timeout, 'Child timeout')
                if proc.poll() is None:
                    continue
                # Kill residual same-group descendants before releasing their weight.
                residual = stop(job)
                for handle in job['handles']:
                    handle.close()
                record.update(exit=proc.returncode, wall_ms=(time.monotonic()-job['start'])*1000,
                              peak_tree_rss_kib=job['peak'], ended_unix=time.time(),
                              max_observed_descendant_processes=job['max_processes'])
                for key in ['stdout', 'stderr', 'events']:
                    require((output / record[key]).is_file(), f'Missing {key} report/log')
                    record[key + '_sha256'] = digest(output / record[key])
                budget.release(job['token'])
                active.remove(job)
                require(not residual, 'Residual child process group after completion')
                require(proc.returncode == 0, f'Child failure: {proc.returncode}')
                cases = parse_events(output / record['events'], root, job['files'])
                record.update(case_count=len(cases), summed_case_ms=sum(c['duration_ms'] for c in cases))
                completed_cases[record['events']] = cases
                report['cases'].extend(cases)
                waiting_since = time.monotonic()
            require(active or not jobs or time.monotonic() - waiting_since < admission_timeout,
                    'Timed out waiting for global admission')
            if jobs or active:
                time.sleep(.02)
        try:
            after = source_identity(root)
        except ValueError as exc:
            raise ValueError('Source changed during run: ' + str(exc)) from exc
        require(after == before, 'Source changed during run')
        require(digest(HERE / 'runner.py') == report['tools'][str(HERE / 'runner.py')], 'Runner changed during run')
        require(digest(node) == runtime['node_sha256'] and digest(sys.executable) == runtime['python_sha256'],
                'Runtime changed during run')
        require(len(report['jobs']) == (1 if mode == 'serial' else len(rows)), 'Incomplete jobs')
        # Verify/archive in launch order, independent of parallel completion order.
        report['cases'] = [case for record in report['jobs']
                           for case in completed_cases[record['events']]]
        report['status'] = 'passed'
    except BaseException as exc:
        error = exc
        report['error'] = f'{type(exc).__name__}: {exc}'
    finally:
        for job in active:
            stop(job)
            for handle in job['handles']:
                handle.close()
            record = job['record']
            record.update(exit=job['process'].returncode, interrupted=True,
                          wall_ms=(time.monotonic()-job['start'])*1000, peak_tree_rss_kib=job['peak'],
                          max_observed_descendant_processes=job['max_processes'])
            for key in ['stdout', 'stderr', 'events']:
                p = output / record[key]
                if p.exists():
                    record[key + '_sha256'] = digest(p)
            budget.release(job['token'])
        report.update(wall_ms=(time.monotonic()-started)*1000, peak_tree_rss_kib=peak,
                      max_observed_processes=max_processes, ended_unix=time.time(), case_count=len(report['cases']))
        write_json(output / 'report.json', report)
    if error:
        raise error
    return report


def verify_report(file):
    report = json.loads(file.read_text())
    require(report['status'] == 'passed', 'Nonpassing report')
    require(report['mode'] in ['serial', 'isolated'], 'Unknown mode')
    expected = [r['path'] for r in report['inventory']]
    require(len(set(expected)) == len(expected), 'Duplicate inventory')
    cases, files = [], []
    for j in report['jobs']:
        require(j['exit'] == 0 and not j.get('interrupted'), 'Failed/incomplete job')
        for key in ['stdout', 'stderr', 'events']:
            p = file.parent / j[key]
            require(p.parent.resolve() == file.parent.resolve(), 'Unsafe evidence path')
            require(digest(p) == j[key + '_sha256'], f'Changed {key}')
        # Source root is the original absolute cwd, bound below via case file events.
        root = Path(report['root'])
        cases.extend(parse_events(file.parent / j['events'], root, j['files']))
        files.extend(j['files'])
    require(Counter(files) == Counter(expected), 'Missing/duplicate job file')
    require(cases == report['cases'] and len(cases) == report['case_count'], 'Changed aggregate cases')
    return report


def parity(serial, isolated):
    a, b = verify_report(serial), verify_report(isolated)
    require(a['mode'] == 'serial' and b['mode'] == 'isolated', 'Require serial then isolated reports')
    for key in ['source', 'runtime', 'inventory', 'tools', 'budget', 'sampling', 'root']:
        require(a[key] == b[key], f'Same-source/runtime/inventory mismatch: {key}')
    def multiset(r):
        return Counter(json.dumps({k: v for k, v in c.items() if k != 'duration_ms'}, sort_keys=True)
                       for c in r['cases'])
    require(multiset(a) == multiset(b), 'Full case path/name/count/status multiset mismatch')
    return {'schema': 1, 'status': 'passed', 'case_count': a['case_count'],
            'serial_report_sha256': digest(serial), 'isolated_report_sha256': digest(isolated),
            'serial_wall_ms': a['wall_ms'], 'isolated_wall_ms': b['wall_ms'],
            'admission': a['budget'], 'sampling': a['sampling'],
            'serial_peak_tree_rss_kib': a['peak_tree_rss_kib'],
            'isolated_peak_tree_rss_kib': b['peak_tree_rss_kib'],
            'adoption': 'No automatic adoption; manager reviews host admission and sampled RSS limits'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='command', required=True)
    profile = commands.add_parser('run')
    profile.add_argument('--root', type=Path, default=HERE.parent.parent)
    profile.add_argument('--mode', choices=['serial', 'isolated'], required=True)
    profile.add_argument('--output', type=Path, required=True)
    profile.add_argument('--budget-file', type=Path, required=True)
    profile.add_argument('--slot-grant', required=True)
    profile.add_argument('--timeout', type=positive_finite, default=900)
    profile.add_argument('--admission-timeout', type=positive_finite, default=30)
    profile.add_argument('--workers', type=int, default=2)
    profile.add_argument('--rss-limit-mib', type=positive_finite, required=True)
    compare = commands.add_parser('parity')
    compare.add_argument('serial', type=Path)
    compare.add_argument('isolated', type=Path)
    args = parser.parse_args()
    # Only kill this invocation's live children on interruption.
    def interrupted(signum, frame):
        raise KeyboardInterrupt(f'Signal {signum}')
    signal.signal(signal.SIGTERM, interrupted)
    try:
        if args.command == 'parity':
            print(json.dumps(parity(args.serial, args.isolated), indent=2))
        else:
            result = run(args.root, args.mode, args.output, args.budget_file, args.slot_grant,
                         args.timeout, args.admission_timeout, args.workers, args.rss_limit_mib)
            print(json.dumps({k: result[k] for k in ['status', 'case_count', 'wall_ms', 'peak_tree_rss_kib']}))
    except (Exception, KeyboardInterrupt) as exc:
        print(f'FAIL CLOSED: {type(exc).__name__}: {exc}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
