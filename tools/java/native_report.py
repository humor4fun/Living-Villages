#!/usr/bin/env python3
"""Read-only source-derived native cases and V9 JVM evidence audit. Never runs an SDK."""
import argparse
import datetime
import hashlib
import io
import importlib.util
import json
import os
from pathlib import Path
import re
import shlex
import stat
import sys
import time

sys.dont_write_bytecode = True
import jvm_contract
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'workflow'))
import verify_inputs as inputs
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'test-runner'))
import observe

CONTROL_LIMIT = 8 * 1024 * 1024
LOG_LIMIT = 64 * 1024 * 1024
XML_LIMIT = 16 * 1024 * 1024
FIELDS = {'version', 'root', 'head', 'tree', 'base', 'bindings', 'primary_freeze',
          'primary_freeze_sha256', 'required_cases', 'required_cases_sha256', 'unit_sources',
          'not_before', 'caps', 'java', 'jdk', 'tmpdir', 'home', 'daemon_directory',
          'jobs', 'prefix_observers', 'absence_receipt', 'init_script', 'init_script_sha256',
          'run_id', 'observer_rss_mib', 'build_root', 'report_root', 'unit_report_dir'}
RECEIPT_KEYS = ('argv', 'cwd', 'bindings', 'timeout', 'cleanup_timeout',
                'per_stream_limit_bytes', 'total_limit_bytes')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def regular(value, limit=LOG_LIMIT):
    p = inputs.path_name(str(value))
    inputs.no_link_parents(p)
    require(p.is_absolute() and not p.is_symlink() and p.is_file() and
            stat.S_ISREG(p.stat().st_mode), 'Unsafe/nonregular report input')
    require(limit is None or p.stat().st_size <= limit, 'Oversized bounded report input')
    return p


def bound_digest(value):
    """Explicit immutable bindings stream independently of raw log/XML limits."""
    p = regular(value, None)
    before = p.stat()
    h = hashlib.sha256()
    with p.open('rb') as stream:
        remaining = before.st_size
        while remaining:
            block = stream.read(min(1024 * 1024, remaining))
            require(block, 'Immutable input truncated while hashing')
            h.update(block)
            remaining -= len(block)
        require(not stream.read(1), 'Immutable input grew while hashing')
    after = p.stat()
    require((before.st_dev, before.st_ino, before.st_size, before.st_mtime_ns, before.st_ctime_ns) ==
            (after.st_dev, after.st_ino, after.st_size, after.st_mtime_ns, after.st_ctime_ns),
            'Immutable input changed while hashing')
    return h.hexdigest()


def digest(value, limit=LOG_LIMIT):
    return bound_digest(regular(value, limit))


def read_text(value, limit):
    with regular(value, limit).open('rb') as stream:
        data = stream.read(limit + 1)
    require(len(data) <= limit, 'Oversized bounded input during read')
    return data.decode('utf8')


def load(value):
    return json.loads(read_text(value, CONTROL_LIMIT), object_pairs_hook=inputs.unique_object,
                      parse_constant=lambda value: require(False, 'Nonfinite JSON'))


def bindings(rows):
    require(type(rows) is dict and rows, 'Explicit immutable bindings required')
    for p, h in rows.items():
        inputs.sha(h)
        require(bound_digest(p) == h, 'Changed bound input: ' + p)


def wanted(c, role):
    return {key: [value] for key, value in c['caps'][role].items()}


def numeric_evidence(c, texts, role):
    # Iterate XML/log inputs one at a time; never join all 35/37 XML blobs.
    matches = []
    proof_bytes = 0
    for text in texts:
        for line in io.StringIO(text):
            require(len(line) <= 1024 * 1024, 'Oversized JVM proof line')
            if '-XX:MaxHeapSize=' not in line or 'Command:' in line or 'Picked up' in line:
                continue
            tokens = re.findall(r'-XX:[A-Za-z]+=[0-9]+[kKmMgG]?', line)
            if jvm_contract.parsed_flags(tokens) == wanted(c, role):
                proof_bytes += len(line.encode('utf8'))
                require(proof_bytes <= CONTROL_LIMIT, 'Oversized aggregate JVM proof')
                matches.append(line.rstrip('\n'))
                require(len(matches) <= 1024, 'Too many JVM proof lines')
    require(matches, 'Missing numeric effective flag tuple: ' + role)
    return {'role': role, 'numeric_effective_flags': True, 'lines': matches}


def numeric_proof(c, text, role):
    return numeric_evidence(c, (text,), role)


def driver_proof(c, stdout, receipt):
    matches = re.findall(r"^Starting process 'Gradle build daemon'\. Working directory: (.+?) Command: (.+)$", stdout, re.M)
    require(len(matches) == 1, 'Expected one actual driver launch')
    work, command = matches[0]
    argv = shlex.split(command)
    require(argv and argv[0] == c['java'] and work == c['daemon_directory'], 'Wrong driver Java/work directory')
    require(argv[-2:] == ['org.gradle.launcher.daemon.bootstrap.GradleDaemon', '8.12.1'], 'Wrong driver entrypoint')
    require(jvm_contract.parsed_flags(argv[1:]) == wanted(c, 'driver'), 'Missing/duplicate/overridden driver caps')
    require('-Djava.io.tmpdir=' + c['tmpdir'] in argv, 'Wrong driver tmpdir')
    emitted = re.findall(r'^The client will now receive all logging from the daemon \(pid: ([0-9]+)\)\. The daemon log file: (.+)$', stdout, re.M)
    require(len(emitted) == 1, 'Expected one actual daemon PID/log')
    pid, name = emitted[0]
    p = regular(name)
    require(p.parent == Path(c['daemon_directory']) and p.name == 'daemon-' + pid + '.out.log', 'Driver PID/log mismatch')
    info = p.stat()
    require(receipt['started_unix'] <= info.st_mtime <= receipt['ended_unix'], 'Stale/late daemon log')
    before = digest(p)
    text = read_text(p, LOG_LIMIT)
    contexts = [line.rstrip('\r\n') for line in io.StringIO(text) if 'start() called on daemon - DefaultDaemonContext[' in line]
    require(len(contexts) == 1, 'Expected one started driver context')
    line = contexts[0]
    stamp = datetime.datetime.fromisoformat(line.split(' ', 1)[0]).timestamp()
    require(receipt['started_unix'] <= stamp <= receipt['ended_unix'], 'Stale/late driver context')
    context = line.split('DefaultDaemonContext[', 1)[1]
    require(',pid=' + pid + ',' in context and ',javaHome=' + c['jdk'] + ',' in context, 'Driver context PID/JDK mismatch')
    opts = context.split('daemonOpts=', 1)[1].removesuffix(']').split(',')
    require(jvm_contract.parsed_flags(opts) == wanted(c, 'driver') and '-Djava.io.tmpdir=' + c['tmpdir'] in opts,
            'Driver context caps/tmp mismatch')
    require(digest(p) == before and (p.stat().st_dev, p.stat().st_ino) == (info.st_dev, info.st_ino), 'Driver log changed while reading')
    return {'evidence': 'Exact launched argv plus fresh same-PID started context; configuration only',
            'numeric_effective_flags': False, 'driver_user_home': 'UNPROVEN', 'pid': pid,
            'path': str(p), 'sha256': before, 'argv': argv, 'context_time': stamp}


def receipt_proof(row, c):
    require(digest(row['config']) == row['config_sha256'], 'Changed observer config')
    cfg = load(row['config'])
    require(cfg['output'] == row['output'], 'Wrong observer output')
    bindings(cfg['bindings'])
    observe.preflight(**cfg, prelaunch=False)
    p = Path(cfg['output'])
    receipt = load(p / 'receipt.json')
    require(all(receipt[k] == cfg[k] for k in RECEIPT_KEYS), 'Observer receipt mismatch')
    require(receipt['status'] == 'passed' and receipt['exit_code'] == 0 and not receipt['errors'] and
            receipt['binding_unchanged'] and receipt['cleanup_complete'] and receipt['captured_eof'] and
            receipt['captured_output_complete'] and not receipt['output_overflow'] and
            not receipt['residual_witnessed_descendants'], 'Failed observer/EOF/cleanup/bindings')
    require(c['not_before'] <= receipt['started_unix'] <= receipt['ended_unix'] <= time.time(), 'Invalid observer freshness')
    raw = {}
    for stream in ('stdout', 'stderr'):
        require(receipt['logs'][stream]['path'] == stream + '.log', 'Wrong raw log path')
        path = regular(p / (stream + '.log'), min(LOG_LIMIT, cfg['per_stream_limit_bytes']))
        require(digest(path) == receipt['logs'][stream]['sha256'], 'Changed raw log hash')
        raw[stream] = read_text(path, min(LOG_LIMIT, cfg['per_stream_limit_bytes']))
    require(sum((p / (s + '.log')).stat().st_size for s in raw) <= cfg['total_limit_bytes'], 'Total raw log overflow')
    return cfg, receipt, raw


def validate(c):
    inputs.keys(c, FIELDS)
    require(type(c['version']) is int and c['version'] == 1, 'Unsupported native report contract version')
    for name in ('head', 'tree', 'base'):
        require(type(c[name]) is str and re.fullmatch('[0-9a-f]{40}', c[name]), 'Literal source identity required')
    require(type(c['caps']) is dict and set(c['caps']) == jvm_contract.ROLES, 'All four cap roles required')
    for cap in c['caps'].values():
        require(type(cap) is dict and set(cap) == jvm_contract.CAP_FIELDS and
                all(type(v) is int and v > 0 for v in cap.values()), 'Complete numeric cap tuple required')
    for key in ('root', 'java', 'jdk', 'tmpdir', 'home', 'daemon_directory', 'build_root', 'report_root', 'unit_report_dir'):
        p = inputs.path_name(c[key])
        inputs.no_link_parents(p)
        require(p.is_absolute() and not p.is_symlink(), 'Unsafe report path role')
    for key in ('tmpdir', 'home', 'daemon_directory', 'build_root', 'report_root', 'unit_report_dir'):
        path, jdk = Path(c[key]), Path(c['jdk'])
        require(not path.is_relative_to(jdk) and not jdk.is_relative_to(path), 'Report/mutable role overlaps approved JDK')
    require(c['java'] == str(Path(c['jdk']) / 'bin/java') and c['java'] in c['bindings'], 'Report Java/JDK mismatch or unbound runtime')
    require(type(c['observer_rss_mib']) is int and c['observer_rss_mib'] > 0, 'Explicit observer RSS bound required')
    require(type(c['not_before']) in (int, float) and 0 < c['not_before'] <= time.time(), 'Invalid run start')
    require(type(c['run_id']) is str and c['run_id'], 'Run identity required')
    require(type(c['jobs']) is list and [j['name'] for j in c['jobs']] == ['compile', 'unit', 'server'], 'Exact compile/unit/server jobs required')
    require(type(c['prefix_observers']) is list and c['prefix_observers'], 'Prefix observations required')
    outputs = set()
    for row in [*c['jobs'], *c['prefix_observers']]:
        inputs.keys(row, {'name', 'config', 'config_sha256', 'output'} | ({'reports'} if row in c['jobs'] else set()))
        require(row['output'] not in outputs, 'Duplicate observer output')
        outputs.add(row['output'])
    require(Path(c['unit_report_dir']).is_relative_to(c['report_root']), 'Unit report directory outside report root')
    return c


def verify(c):
    validate(c)
    for helper in (Path(__file__), Path(jvm_contract.__file__), Path(observe.__file__),
                   Path(observe.__file__).with_name('runner.py'), Path(inputs.__file__),
                   Path(__file__).with_name('verify-required-cases.py')):
        require(c['bindings'].get(str(helper)) == bound_digest(helper), 'Unbound/changed tracked report helper')
    bindings(c['bindings'])
    require(digest(c['primary_freeze']) == c['primary_freeze_sha256'], 'Changed primary freeze')
    frozen = load(c['primary_freeze'])
    require((frozen['head_at_freeze'], frozen['head_tree_at_freeze'], frozen['base_ref']) ==
            (c['head'], c['tree'], c['base']), 'Primary source/base mismatch')
    require(c['bindings'].get(c['init_script']) == c['init_script_sha256'] == bound_digest(c['init_script']), 'Changed/unbound init script')
    required_path = Path(__file__).with_name('verify-required-cases.py')
    spec = importlib.util.spec_from_file_location('tracked_native_cases', required_path)
    cases = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(cases)  # Reviewed local helper only, never contract-selected code.
    root = Path(c['root'])
    require(bound_digest(root / 'tools/java/verify-required-cases.py') == bound_digest(required_path), 'Wrong tracked case helper')
    manifest = load(c['required_cases'])
    require(digest(c['required_cases']) == c['required_cases_sha256'], 'Changed required-case inventory')
    require(type(c['unit_sources']) is list and len(c['unit_sources']) == len(set(c['unit_sources'])), 'Duplicate/invalid unit sources')
    all_units = set()
    for path in (root / 'java/src/test/java').rglob('*.java'):
        text = read_text(path, CONTROL_LIMIT)
        require(not re.search(r'@(?:[\w$]+\.)*(?:ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b', text), 'Unsupported unit source template')
        if re.search(r'@(?:[\w$]+\.)*Test\b', text):
            all_units.add(path.relative_to(root).as_posix())
    require(set(c['unit_sources']) == all_units, 'Incomplete full unit source selection')
    require(cases.inventory(root, c['unit_sources']) == manifest, 'Full source-derived case drift')
    ends, reports, receipts, proofs = [], [], [], {}
    prefixes = []
    for row in c['prefix_observers']:
        _, rec, _ = receipt_proof(row, c)
        prefixes.append(rec)
    require(str(Path(c['absence_receipt'])) in {str(Path(x['output']) / 'receipt.json') for x in c['prefix_observers']}, 'Absence receipt is not an audited prefix')
    for job in c['jobs']:
        cfg, rec, raw = receipt_proof(job, c)
        require(cfg['measure_rss'] is True and cfg['rss_limit_mib'] == c['observer_rss_mib'], 'Wrong native RSS contract')
        require(not ends or ends[-1] <= rec['started_unix'], 'Out-of-order native jobs')
        require(all(p['ended_unix'] <= rec['started_unix'] for p in prefixes), 'Prefix after native start')
        ends.append(rec['ended_unix'])
        receipts.append({'path': str(Path(cfg['output']) / 'receipt.json'), 'sha256': digest(Path(cfg['output']) / 'receipt.json')})
        proofs[job['name']] = {'driver': driver_proof(c, raw['stdout'], rec),
                             'launcher': numeric_evidence(c, (raw['stdout'], raw['stderr']), 'launcher')}
        require(type(job['reports']) is list and bool(job['reports']) == (job['name'] != 'compile'), 'Report/task mismatch')
        for report in job['reports']:
            inputs.keys(report, {'kind', 'path'})
            require(report['kind'] == ('unit' if job['name'] == 'unit' else 'server') and
                    Path(report['path']).is_relative_to(c['report_root']), 'Wrong report role/path')
            p = regular(report['path'], XML_LIMIT)
            require(rec['started_unix'] <= p.stat().st_mtime <= rec['ended_unix'], 'Report outside actual job window')
            reports.append({**report, 'sha256': digest(p, XML_LIMIT)})
        if job['name'] in ('unit', 'server'):
            role = job['name']
            markers = re.findall(r'^LV_ROLE_CAP role=' + role + r' maxHeapSize=([0-9]+[kKmMgG]?)\b', raw['stdout'], re.M)
            require(len(markers) == 1 and jvm_contract.size(markers[0]) == c['caps'][role]['heap'], 'Missing/wrong explicit role marker')
            if role == 'unit':
                expected = {Path(x['path']) for x in job['reports']}
                require(len(expected) == len(job['reports']) and set(Path(c['unit_report_dir']).glob('TEST-*.xml')) == expected, 'Unexpected/missing/duplicate exact unit XML list')
                fork = re.findall(r"^Starting process 'Gradle Test Executor[^']*'\. Working directory: .+? Command: (.+)$", raw['stdout'], re.M)
                require(fork, 'Missing actual unit fork')
                for command in fork:
                    args = shlex.split(command)
                    require(args[0] == c['java'] and jvm_contract.parsed_flags(args)['heap'] == [c['caps']['unit']['heap']], 'Wrong/overridden unit Java/heap')
            else:
                commands = [line.split('Command: ', 1)[1] for line in raw['stdout'].splitlines()
                            if 'Command: ' in line and 'net.fabricmc.devlaunchinjector.Main' in line]
                require(commands and all(shlex.split(line)[0] == c['java'] for line in commands), 'Missing/wrong actual pinned server launch')
            def proof_inputs():
                yield raw['stdout']
                yield raw['stderr']
                if role == 'unit':
                    for path in sorted(expected):
                        yield read_text(path, XML_LIMIT)
            proofs[role]['child'] = numeric_evidence(c, proof_inputs(), role)
    result = cases.verify(root, manifest, reports, c['not_before'])
    source = root / 'java/src/gametest/resources/fabric.mod.json'
    generated = Path(c['build_root']) / 'resources/gametest/fabric.mod.json'
    require(bound_digest(source) == manifest['registration_sha256'], 'Source registration changed')
    require(load(c['absence_receipt'])['started_unix'] <= generated.stat().st_mtime <= ends[-1], 'Generated descriptor outside fresh window')
    def entries(p):
        values = load(p)['entrypoints']['fabric-gametest']
        require(type(values) is list and values and all(type(x) is str and x for x in values) and len(values) == len(set(values)), 'Invalid/duplicate generated entrypoints')
        return set(values)
    require(entries(source) == entries(generated), 'Generated/source registration mismatch')
    result['descriptor'] = {'path': str(generated), 'sha256': digest(generated), 'source_sha256': digest(source)}
    bindings(c['bindings'])
    return {'status': 'PASS', 'scope': 'Exact native cases and recorded JVM evidence only; no device/BDS/endpoint inference',
            'cases': result, 'caps_evidence': proofs, 'receipts': receipts}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--contract', required=True)
    parser.add_argument('--contract-sha256', required=True)
    a = parser.parse_args()
    try:
        require(digest(a.contract, CONTROL_LIMIT) == a.contract_sha256, 'Contract binding mismatch')
        result = verify(load(a.contract))
    except Exception as error:
        print('FAIL CLOSED: ' + str(error), file=sys.stderr)
        return 1
    print(json.dumps(result, indent=2, sort_keys=True))
    return 0


if __name__ == '__main__':
    sys.exit(main())
