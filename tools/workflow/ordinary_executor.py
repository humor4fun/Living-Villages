#!/usr/bin/env python3
"""Execute one admitted prepared ordinary phase; never allocate authority or retry."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import resource
import signal
import sys
import time

sys.dont_write_bytecode = True
import ordinary_plan as p

require = p.require
FIELDS = {'version', 'mode', 'cwd', 'source', 'owner', 'handoff', 'selection',
          'primary', 'finally', 'host_assertions'}
HOST_FIELDS = {'uid', 'gid', 'namespaces', 'RLIMIT_AS', 'umask', 'PYTHONDONTWRITEBYTECODE',
               'PATH', 'MemAvailable_before_primary_KiB_minimum'}
STAGES = {'source': ('source',), 'canonical': ('canonical-before', 'canonical')}


def sha_json(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True, separators=(',', ':'),
                                    allow_nan=False).encode()).hexdigest()


def atomic(path, value):
    p.canonical.workflow_module().atomic(path, value)


def reference(path):
    return {'path': str(path), 'sha256': p.c.r.digest(path)}


def host_schema(h, spec):
    p.c.inputs.keys(h, HOST_FIELDS)
    snapshot = p.load(*p.ref(spec['host']['manifest']))
    require(type(h['uid']) is int and h['uid'] == snapshot['effective_uid'] and
            type(h['gid']) is int and h['gid'] == snapshot['effective_gid'], 'Wrong qualified uid/gid')
    p.c.inputs.keys(h['namespaces'], {'mnt', 'pid', 'user', 'net'})
    for name, number in h['namespaces'].items():
        require(type(number) is int and number > 0, 'Invalid namespace')
        if name != 'net':
            require(snapshot['namespace'][name] == name + ':[' + str(number) + ']',
                    'Wrong qualified namespace')
    require(h['RLIMIT_AS'] == 'unlimited' and h['umask'] == '0022' and
            h['PYTHONDONTWRITEBYTECODE'] == '1' and
            h['PATH'] == str(Path(spec['node']).parent) + ':/usr/bin:/bin', 'Wrong pinned host policy')
    require(type(h['MemAvailable_before_primary_KiB_minimum']) is int and
            h['MemAvailable_before_primary_KiB_minimum'] > 0, 'Explicit positive memory floor required')


def assert_host(h, primary):
    """Assert, never repair, the actual launch context. Cleanup has no memory floor."""
    require(os.getuid() == h['uid'] and os.getgid() == h['gid'], 'Actual uid/gid mismatch')
    for name, number in h['namespaces'].items():
        require(os.readlink('/proc/self/ns/' + name) == name + ':[' + str(number) + ']',
                'Actual namespace mismatch: ' + name)
    require(resource.getrlimit(resource.RLIMIT_AS) == (resource.RLIM_INFINITY, resource.RLIM_INFINITY),
            'Actual RLIMIT_AS must be unlimited')
    status = dict(line.split(':', 1) for line in Path('/proc/self/status').read_text().splitlines() if ':' in line)
    require(status['Umask'].strip() == h['umask'], 'Actual umask mismatch')
    for name in ('PYTHONDONTWRITEBYTECODE', 'PATH'):
        require(os.environ.get(name) == h[name], 'Actual environment mismatch: ' + name)
    if primary:
        rows = dict(line.split(':', 1) for line in Path('/proc/meminfo').read_text().splitlines())
        require(int(rows['MemAvailable'].split()[0]) >= h['MemAvailable_before_primary_KiB_minimum'],
                'Insufficient MemAvailable for primary')


def rendered(handoff, name, contract):
    values = {'<ROOT_EXECUTION_GRANT>': contract['selection_data']['grant'],
              '<ROOT_EXECUTION_SELECTION>': contract['selection']['path'],
              '<ROOT_EXECUTION_SELECTION_SHA256>': contract['selection']['sha256']}
    return [values.get(x, x) for x in handoff['commands'][name]['argv_template']]


def validate(path, sha):
    contract = p.load(path, sha)
    p.c.inputs.keys(contract, FIELDS)
    require(type(contract['version']) is int and contract['version'] == 1 and
            type(contract['mode']) is str and contract['mode'] in STAGES, 'Unsupported executor contract')
    hpath, hsha = p.ref(contract['handoff'])
    p.validate(hpath, hsha, execution_mode=contract['mode'])  # All semantics; selected phase outputs fresh.
    handoff = p.load(hpath, hsha)
    spec = p.load(*p.ref(handoff['spec']))
    root = p.source_check(spec)
    require(Path(__file__).resolve() == root / 'tools/workflow/ordinary_executor.py' and
            p.ROOT == root and spec['source']['files'].get('tools/workflow/ordinary_executor.py') ==
            p.c.r.digest(Path(__file__)), 'Run the bound checkout executor')
    require(str(root) == contract['cwd'] and Path.cwd() == root, 'Run in exact worker checkout')
    require(contract['source'] == {'head': spec['source']['head'], 'tree': spec['source']['tree'],
            'base': spec['base']['commit'],
            'dependencies': {k: v['commit'] for k, v in spec['dependencies'].items()}}, 'Wrong source/base/dependencies')
    require(contract['owner'] == handoff['owner'], 'Wrong owner')
    selector = p.admission.load_selection(*p.ref(contract['selection']))
    require(selector['kind'] == 'ordinary' and selector['phase'] == 'ordinary' and
            all(selector[k] == contract['owner'][k] for k in contract['owner']) and
            selector['head'] == contract['source']['head'] and selector['tree'] == contract['source']['tree'],
            'Fresh ordinary execution selection required')
    require(spec['python'] == str(Path(sys.executable).resolve()), 'Use exact pinned Python')
    host_schema(contract['host_assertions'], spec)
    ctx = {**contract, 'selection_data': selector}
    stages = STAGES[contract['mode']]
    final_names = tuple(contract['mode'] + '-' + kind + '-final' for kind in ('runtime', 'host'))
    require(type(contract['primary']) is list and len(contract['primary']) == len(stages), 'Wrong primary stages')
    require(type(contract['finally']) is list and len(contract['finally']) == 2, 'Exactly two independent finals required')
    freezes = {}
    for rows, names, primary in ((contract['primary'], stages, True), (contract['finally'], final_names, False)):
        for row, name in zip(rows, names):
            p.c.inputs.keys(row, {'name', 'argv', 'freeze'})
            require(row['name'] == name and row['freeze'] == handoff['freezes'][name], 'Wrong stage/freeze')
            expected = rendered(handoff, name, ctx) if primary else handoff['commands'][name]
            require(row['argv'] == expected, 'Command must equal literal prepared argv: ' + name)
            frozen = p.load(*p.ref(row['freeze']))
            require(p.canonical.workflow_module().unchanged(frozen), 'Changed stage freeze')
            require(not list((Path(row['freeze']['path']).parent / 'attempts').glob('*.json')),
                    'Prior workflow attempt; no retry/resume')
            freezes[name] = frozen
    p.admission.check(selector, str(root))
    return dict(contract=contract, contract_ref={'path': str(path), 'sha256': sha},
                handoff=handoff, spec=spec, freezes=freezes)


def current(ctx):
    """Immutable and live admission checks before every primary boundary."""
    contract, spec = ctx['contract'], ctx['spec']
    require(p.load(*p.ref(ctx['contract_ref'])) == contract, 'Contract drift')
    require(p.load(*p.ref(contract['handoff'])) == ctx['handoff'], 'Handoff drift')
    p.source_check(spec)
    for row in contract['primary'] + contract['finally']:
        f = p.load(*p.ref(row['freeze']))
        require(f == ctx['freezes'][row['name']] and p.canonical.workflow_module().unchanged(f), 'Frozen input/tool drift')
    p.admission.check(p.admission.load_selection(*p.ref(contract['selection'])), contract['cwd'])


def outer_limits(ctx, name):
    """Only an outer orchestration deadline; nested test/guard limits stay literal."""
    limits = ctx['spec']['limits']
    n = len(ctx['freezes'][name]['plan'])
    return dict(timeout=n * (limits['timeout'] + limits['cleanup_timeout']),
                cleanup_timeout=2 * limits['cleanup_timeout'],
                per_stream_limit_bytes=limits['per_stream_limit_bytes'], total_limit_bytes=limits['total_limit_bytes'])


def capture_bindings(ctx, row):
    """Pin executable helpers/inputs before Popen, without a final readiness gate.

    Ordinary freezes additionally contain every production source file as a
    snapshot. Finals retain the complete *tool/input* closure, not an implicit
    requirement that production is still ready for primary work. Explicit spec
    bindings remain immutable even when a path is also tracked production source.
    """
    spec = ctx['spec']
    frozen = ctx['freezes'][row['name']]
    source = {str(Path(spec['cwd']) / rel) for rel in spec['source']['files']}
    helpers = {str(Path(spec['cwd']) / rel) for rel in
               (*p.HELPERS, 'tools/workflow/ordinary_executor.py')}
    final = row['name'].endswith('-final')
    bindings = {path: sha for path, sha in frozen['tools_sha256'].items()
                if not final or path not in source or path in helpers or path in spec['bindings']}
    bindings[row['freeze']['path']] = row['freeze']['sha256']
    # These are outer workflow/observer commands, never spec.groups payloads.
    # A permitted `python -B -m unittest ...` group stays in the frozen observer
    # config and full primary closure; do not import/resolve it in this controller.
    # The strict handoff pins the actual outer script and interpreter.
    script = row['argv'][2 if row['argv'][1] == '-B' else 1]
    require(Path(script).is_absolute(), 'Prepared outer script required; module groups are nested payloads')
    for path in (row['argv'][0], script, spec['python'], spec['node']):
        require(path in bindings, 'Missing executable/helper capture binding: ' + path)
    for path, sha in spec['bindings'].items():
        require(bindings.get(path) == sha, 'Missing explicit input capture binding: ' + path)
    for path in bindings:
        p.canonical.regular(path)  # Reject replaced symlinks/nonregular helper inputs too.
    return bindings


def capture(ctx, row, output):
    spec = ctx['spec']
    bindings = capture_bindings(ctx, row)
    return p.c.observe.observe(row['argv'], ctx['contract']['cwd'], output, bindings=bindings,
        node=spec['node'], rss_limit_mib=None, measure_rss=False, **outer_limits(ctx, row['name']))


def run_context(ctx, output):
    """Internal orchestration seam; CLI always obtains ctx through validate()."""
    contract = ctx['contract']
    output = Path(output)
    p.c.inputs.no_link_parents(output)
    require(output.is_absolute() and output == output.resolve(), 'Absolute canonical output required')
    p.canonical.workflow_module().stable_state(Path(contract['cwd']), output)
    output.mkdir(mode=0o700, exist_ok=False)
    # A durable one-attempt phase claim, shared across output/contract names.
    claim = Path(contract['handoff']['path']).parent / ('executor-' + contract['mode'] + '-once.json')
    started = False
    result = dict(version=1, status='failed', contract=ctx['contract_ref'], source=contract['source'],
                  owner=contract['owner'], mode=contract['mode'], started_unix=time.time(),
                  environment_sha256=sha_json(dict(os.environ)), phases=[], errors=[],
                  limitation='Local ordinary evidence only; no RSS, native, hosted or device acceptance.')
    stopped = None
    def cancel(sig, frame):
        nonlocal stopped
        stopped = signal.Signals(sig).name
    old = {sig: signal.signal(sig, cancel) for sig in (signal.SIGINT, signal.SIGTERM)}
    def attempt(row, primary):
        nonlocal started, stopped
        record = dict(name=row['name'], argv=row['argv'], freeze=row['freeze'], primary=primary,
                      status='failed', attempted=True, capture=None)
        result['phases'].append(record)
        atomic(output / 'terminal.json', result)
        try:
            if primary:
                require(stopped is None, 'Canceled before primary')
                current(ctx)
            assert_host(contract['host_assertions'], primary)
            # Started is conservative: owed finals even if Popen fails or a
            # just-revoked workflow rejects authority without starting its payload.
            if primary:
                started = True
            record['capture_bindings_sha256'] = sha_json(capture_bindings(ctx, row))
            receipt = capture(ctx, row, output / row['name'])
            record['capture'] = reference(output / row['name'] / 'receipt.json')
            record['status'] = receipt['status']
            record['exit_code'] = receipt['exit_code']
            record['launched_child_reaped'] = receipt['exit_code'] is not None
            record['owned_capture_terminal'] = (receipt['captured_eof'] and receipt['cleanup_complete'] and
                not receipt['residual_witnessed_descendants'])
            if any(x in receipt['errors'] for x in ('SIGINT', 'SIGTERM')):
                stopped = 'capture interrupted'
        except Exception as error:
            record['error'] = type(error).__name__ + ': ' + str(error)
        finally:
            atomic(output / 'terminal.json', result)
        return record['status'] == 'passed' and stopped is None
    try:
        with claim.open('x') as stream:
            json.dump({'contract': ctx['contract_ref'], 'output': str(output), 'started_unix': result['started_unix']}, stream)
            stream.flush(); os.fsync(stream.fileno())
        directory = os.open(claim.parent, os.O_RDONLY)
        try:
            os.fsync(directory)
        finally:
            os.close(directory)
        for row in contract['primary']:
            if not attempt(row, True):
                break
    except Exception as error:
        result['errors'].append(type(error).__name__ + ': ' + str(error))
    finally:
        if started:
            # Never use workflow.run for this list, gate it on admission/memory,
            # or skip guard two because guard one failed or cancellation arrived.
            for row in contract['finally']:
                try:
                    attempt(row, False)
                except Exception as error:
                    result['errors'].append('Final attempt: ' + row['name'] + ': ' + str(error))
        for sig, handler in old.items():
            signal.signal(sig, handler)
        try:
            p.source_check(ctx['spec'])
            result['source_unchanged'] = True
        except Exception as error:
            result['source_unchanged'] = False
            result['errors'].append('Postrun source: ' + str(error))
        try:
            require(p.load(*p.ref(ctx['contract_ref'])) == contract, 'Contract changed')
            require(p.load(*p.ref(contract['handoff'])) == ctx['handoff'], 'Handoff changed')
            for row in contract['primary'] + contract['finally']:
                f = p.load(*p.ref(row['freeze']))
                require(f == ctx['freezes'][row['name']] and p.canonical.workflow_module().unchanged(f), 'Frozen input/tool drift')
            result['bindings_unchanged'] = True
        except Exception as error:
            result['bindings_unchanged'] = False
            result['errors'].append('Postrun binding: ' + str(error))
        if stopped:
            result['errors'].append(stopped)
        expected = [r['name'] for r in contract['primary'] + contract['finally']]
        if (started and result['source_unchanged'] and result['bindings_unchanged'] and not result['errors'] and
                [r['name'] for r in result['phases']] == expected and
                all(r['status'] == 'passed' and r.get('owned_capture_terminal') for r in result['phases'])):
            result['status'] = 'passed'
        result.update(ended_unix=time.time(), finals_due=started, terminal=True)
        atomic(output / 'terminal.json', result)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--contract', required=True)
    parser.add_argument('--contract-sha256', required=True)
    parser.add_argument('--output', required=True)
    args = parser.parse_args()
    try:
        ctx = validate(args.contract, args.contract_sha256)
        result = run_context(ctx, args.output)
        print(json.dumps({'status': result['status'], 'receipt': reference(Path(args.output) / 'terminal.json')}))
        return 0 if result['status'] == 'passed' else 1
    except Exception as error:
        print('FAIL CLOSED: ' + str(error), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
