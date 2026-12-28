#!/usr/bin/env python3
"""One-attempt whole-command observer; admission and strict npm verification stay external."""
import argparse
import json
import math
import os
from pathlib import Path
import selectors
import signal
import subprocess
import sys
import time

from runner import digest, process_tree


def descendants(pid):
    """Witness only the owned descendant tree, without reading memory counters."""
    found = {}
    def visit(current):
        if current in found:
            return
        found[current] = 0
        try:
            for task in Path(f"/proc/{current}/task").iterdir():
                try:
                    children = (task / "children").read_text().split()
                except (FileNotFoundError, ProcessLookupError):
                    continue
                for child in children:
                    visit(int(child))
        except (FileNotFoundError, ProcessLookupError):
            pass
    visit(pid)
    return found


def identity(pid):
    """Only a witnessed PID's starttime/state; never used for signalling."""
    try:
        fields = Path(f'/proc/{pid}/stat').read_text().rsplit(')', 1)[1].split()
        return fields[19], fields[0]
    except (FileNotFoundError, ProcessLookupError):
        return None


def preflight(argv, cwd, output, *, bindings, node, timeout, cleanup_timeout,
              rss_limit_mib, per_stream_limit_bytes, total_limit_bytes,
              sample=process_tree, measure_rss=True, contract=None, prelaunch=True):
    """Read-only actual-call validation, shared by static planners and execution.

    No subprocess, SDK import, directory inventory or callback is executed. Legacy
    calls retain their schema; strict contracts describe the fixed native route.
    """
    def require(ok, message):
        if not ok:
            raise ValueError(message)
    def directory(value):
        require(isinstance(value, str) and Path(value).is_absolute() and
                str(Path(value)) == value and '..' not in Path(value).parts,
                'Noncanonical directory: ' + str(value))
        p = Path(value)
        require(p.is_dir() and not p.is_symlink() and
                all(not a.is_symlink() for a in p.parents), 'Unsafe/missing directory: ' + value)
        return p
    require(isinstance(argv, list) and argv and all(isinstance(a, str) and '\x00' not in a for a in argv),
            'Invalid actual argv')
    require(Path(cwd).is_absolute() and Path(cwd).is_dir(), 'Absolute existing working directory required')
    require(all(type(v) in (int, float) and math.isfinite(v) and v > 0
                for v in (timeout, cleanup_timeout)), 'Finite positive timeout/cleanup bounds required')
    require(not measure_rss or (type(rss_limit_mib) in (int, float) and
            math.isfinite(rss_limit_mib) and rss_limit_mib > 0), 'Finite positive RSS bound required')
    require(all(type(v) is int and v > 0 for v in (per_stream_limit_bytes, total_limit_bytes)),
            'Output ceilings must be positive integers')
    require(Path(argv[0]).is_absolute() and Path(node).is_absolute(), 'Absolute executable and Node paths required')
    require(isinstance(bindings, dict) and argv[0] in bindings and node in bindings,
            'Actual executable and Node bytes must be bound')
    for path, expected in bindings.items():
        require(Path(path).is_absolute() and Path(path).is_file() and digest(Path(path)) == expected,
                'Input binding mismatch: ' + path)
    for path in (argv[0], node):
        require(os.access(path, os.X_OK), 'Nonexecutable actual runtime: ' + path)
    require(Path(output).is_absolute(), 'Absolute observer output required')
    if prelaunch:
        require(not os.path.lexists(output), 'Observer output already exists')
    # An env -i route declares directories and nested executable bytes even for
    # legacy observers; signature binding alone cannot establish these facts.
    environment = {}
    rest = argv
    if Path(argv[0]).name == 'env' and len(argv) > 1 and argv[1] == '-i':
        pos = 2
        while pos < len(argv) and '=' in argv[pos] and not argv[pos].startswith('-'):
            key, value = argv[pos].split('=', 1)
            require(key not in environment, 'Duplicate actual environment key')
            environment[key] = value
            pos += 1
        rest = argv[pos:]
        require(rest and rest[0] in bindings and Path(rest[0]).is_file() and os.access(rest[0], os.X_OK),
                'Unbound/nonexecutable nested runtime')
        for key in ('HOME', 'TMPDIR', 'JAVA_HOME', 'GRADLE_USER_HOME'):
            if key in environment:
                directory(environment[key])
    import shlex
    tokens = list(rest)
    for key, value in environment.items():
        if key in ('JAVA_OPTS', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', 'GRADLE_OPTS'):
            tokens.extend(shlex.split(value))
    roles = {'-Djava.io.tmpdir=': 'TMPDIR', '-Duser.home=': 'HOME',
             '-Dorg.gradle.java.home=': 'JAVA_HOME', '-Djava.home=': 'JAVA_HOME',
             '-Dorg.gradle.java.installations.paths=': 'JAVA_HOME', '-PlvTempDir=': 'TMPDIR', '-PlvHomeDir=': 'HOME'}
    # org.gradle.jvmargs itself contains quoted/spaced -D flags.
    tokens += [t for a in rest if a.startswith('-Dorg.gradle.jvmargs=')
               for t in shlex.split(a.split('=', 1)[1])]
    for token in tokens:
        for prefix, role in roles.items():
            if token.startswith(prefix):
                value = token[len(prefix):]
                directory(value)
                require(role not in environment or value == environment[role],
                        'Embedded Java path disagrees with ' + role)
    for pos, arg in enumerate(rest):
        init = None
        if arg in ('--init-script', '-I'):
            require(pos + 1 < len(rest), 'Missing init script')
            init = rest[pos + 1]
        elif arg.startswith('--init-script='):
            init = arg.split('=', 1)[1]
        elif arg.startswith('-I') and len(arg) > 2:
            init = arg[2:]
        if init is not None:
            require(init in bindings and Path(init).is_file(), 'Unbound/missing init script')
    if contract is not None:
        require(set(contract) == {'argv', 'environment', 'directories', 'files', 'executables', 'empty_directories'},
                'Unknown observer contract fields')
        require(argv == contract['argv'] and environment == contract['environment'], 'Actual argv/environment contract mismatch')
        directories = {key: directory(value) for key, value in contract['directories'].items()}
        require(str(directories['cwd']) == os.fspath(cwd), 'Working directory contract mismatch')
        for role in ('HOME', 'TMPDIR', 'JAVA_HOME', 'GRADLE_USER_HOME'):
            require(role not in environment or str(directories[role]) == environment[role], 'Directory role mismatch: ' + role)
        for path in contract['files'] + contract['executables']:
            p = Path(path)
            require(path in bindings and p.is_file() and not p.is_symlink() and
                    all(not a.is_symlink() for a in p.parents), 'Unbound/unsafe declared actual file: ' + path)
        for path in contract['executables']:
            require(os.access(path, os.X_OK), 'Nonexecutable declared actual file: ' + path)
        require(node in contract['executables'] and argv[0] in contract['executables'], 'Missing actual runtime roles')
        for arg in rest:
            if arg.startswith('/'):
                require(arg in contract['files'] or arg in contract['executables'] or
                        arg in contract['directories'].values(), 'Undeclared actual path: ' + arg)
        if prelaunch:
            for role in contract['empty_directories']:
                require(role in directories and not list(directories[role].iterdir()),
                        'First-writer directory reused: ' + role)
    return {'status': 'preflight_validated', 'runtime_execution': 'NOT_RUN'}


def observe(argv, cwd, output, *, bindings, node, timeout, cleanup_timeout,
            rss_limit_mib, per_stream_limit_bytes, total_limit_bytes, sample=process_tree, measure_rss=True, contract=None):
    """Capture to private pipes, reap the launched child, then seal logs and receipt.

    bindings is an explicit absolute-path/SHA256 mapping supplied by a frozen
    manager plan. Include runtime, freeze, reservation and all immutable inputs;
    mutable process ledgers must instead be guarded by their existing admission.
    """
    if sys.platform != 'linux' or not Path('/proc/self/status').is_file():
        raise ValueError('Linux /proc required')
    preflight(argv, cwd, output, bindings=bindings, node=node, timeout=timeout,
              cleanup_timeout=cleanup_timeout, rss_limit_mib=rss_limit_mib,
              per_stream_limit_bytes=per_stream_limit_bytes,
              total_limit_bytes=total_limit_bytes, measure_rss=measure_rss, contract=contract)
    if not measure_rss:
        sample = descendants
    output = Path(output)
    output.mkdir(parents=True, exist_ok=False)
    started, wall = time.monotonic(), time.time()
    proc = None
    selector = selectors.DefaultSelector()
    logs = {}
    read_bytes = dict(stdout=0, stderr=0)
    written_bytes = dict(stdout=0, stderr=0)
    output_overflow = False
    known = {}
    errors = []
    stop_at = None
    pending_signal = None
    peak = count = nodes = samples = 0
    residual = []
    sampling_complete = True
    cleanup_complete = False
    eof = False

    def interrupted(sig, frame):
        nonlocal pending_signal
        if pending_signal is None:
            pending_signal = signal.Signals(sig).name

    def stop(reason):
        nonlocal stop_at
        errors.append(reason)
        if stop_at is None:
            stop_at = time.monotonic()
            # Only the live Popen-owned group. The npm dispatcher relays this to
            # its detached coordinator, which owns worker cleanup and leases.
            if proc is not None and proc.poll() is None:
                try:
                    os.killpg(proc.pid, signal.SIGTERM)
                except ProcessLookupError:
                    pass

    def alive():
        return [pid for pid, stamp in known.items()
                if (value := identity(pid)) and value[0] == stamp and value[1] != 'Z']

    previous = {sig: signal.signal(sig, interrupted) for sig in (signal.SIGINT, signal.SIGTERM)}
    try:
        for name in ('stdout', 'stderr'):
            logs[name] = (output / (name + '.log')).open('xb')
        proc = subprocess.Popen(argv, cwd=cwd, start_new_session=True,
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        for name in logs:
            stream = getattr(proc, name)
            os.set_blocking(stream.fileno(), False)
            selector.register(stream, selectors.EVENT_READ, name)
        while True:
            if pending_signal and stop_at is None:
                stop(pending_signal)
            if stop_at is None and time.monotonic() - started > timeout:
                stop('timeout')
            if sampling_complete:
                try:
                    scoped = sample(proc.pid) if proc.poll() is None else {}
                    for pid in alive():
                        scoped.update(sample(pid))
                    for pid in scoped:
                        value = identity(pid)
                        if value:
                            known[pid] = value[0]
                    peak = max(peak, sum(scoped.values()))
                    count = max(count, len(scoped))
                    node_count = 0
                    for pid in scoped:
                        try:
                            node_count += str(Path(f'/proc/{pid}/exe').readlink()) == node
                        except (FileNotFoundError, ProcessLookupError):
                            pass
                    nodes = max(nodes, node_count)
                    samples += 1
                    residual = alive()
                    if measure_rss and sum(scoped.values()) > rss_limit_mib * 1024 and stop_at is None:
                        stop('RSS limit')
                except Exception as exc:
                    sampling_complete = False
                    stop('observer: ' + type(exc).__name__ + ': ' + str(exc))
            # Bounded reads keep sampling and deadlines live even with noisy output.
            for key, _ in selector.select(.02):
                chunk = os.read(key.fileobj.fileno(), 65536)
                if chunk:
                    name = key.data
                    read_bytes[name] += len(chunk)
                    if not output_overflow:
                        remaining = min(per_stream_limit_bytes - written_bytes[name],
                                        total_limit_bytes - sum(written_bytes.values()))
                        retained = chunk[:remaining]
                        logs[name].write(retained)
                        written_bytes[name] += len(retained)
                        if len(retained) != len(chunk):
                            output_overflow = True
                            stop('output byte ceiling exceeded: ' + name)
                    # Continue draining/discarding during owned cleanup. No more
                    # bytes go to disk after overflow; neither pipe can deadlock.
                else:
                    selector.unregister(key.fileobj)
                    key.fileobj.close()
            eof = not selector.get_map()
            if proc.poll() is not None and eof:
                residual = alive()
                if not residual:
                    cleanup_complete = True
                    break
            if stop_at is not None and time.monotonic() - stop_at > cleanup_timeout:
                errors.append('cleanup timeout; detached descendants require owner inspection')
                # No recorded/witnessed PID kills. Escalate only a still-live
                # launched group; detached children are explicitly unsupported.
                if proc.poll() is None:
                    try:
                        os.killpg(proc.pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass
                break
    except Exception as exc:
        stop(type(exc).__name__ + ': ' + str(exc))
    finally:
        # Unexpected capture/setup errors still retain ownership through cleanup.
        if proc is not None and proc.poll() is None:
            try:
                proc.wait(timeout=cleanup_timeout)
            except subprocess.TimeoutExpired:
                errors.append('reap timeout')
                try:
                    os.killpg(proc.pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass
                proc.wait()
        if proc is not None:
            proc.wait()
            for name in ('stdout', 'stderr'):
                stream = getattr(proc, name)
                if stream is not None:
                    stream.close()
        selector.close()
        for stream in logs.values():
            stream.close()
        for sig, handler in previous.items():
            signal.signal(sig, handler)
    # No child ever inherited the workflow log or these regular log descriptors.
    # Closing pipe readers prevents late detached output from changing sealed logs.
    try:
        residual = alive()
    except Exception as exc:
        errors.append('residual inspection: ' + repr(exc))
        cleanup_complete = False
    try:
        unchanged = all(digest(Path(p)) == h for p, h in bindings.items())
    except Exception as exc:
        errors.append('binding verification: ' + repr(exc))
        unchanged = False
    if pending_signal and pending_signal not in errors:
        errors.append(pending_signal)
    code = proc.returncode if proc is not None else None
    result = dict(schema=1, status='failed', argv=argv, cwd=str(cwd), bindings=bindings,
                  binding_unchanged=unchanged, started_unix=wall, ended_unix=time.time(),
                  wall_ms=(time.monotonic() - started) * 1000, exit_code=code,
                  errors=errors, sampling_complete=sampling_complete,
                  cleanup_complete=cleanup_complete, captured_eof=eof,
                  residual_witnessed_descendants=residual,
                  peak_tree_rss_kib=peak, max_observed_processes=count,
                  max_observed_node_processes=nodes, samples=samples,
                  sample_interval_ms=20, timeout=timeout, cleanup_timeout=cleanup_timeout,
                  whole_tree_rss_limit_mib=rss_limit_mib,
                  per_stream_limit_bytes=per_stream_limit_bytes,
                  total_limit_bytes=total_limit_bytes, output_overflow=output_overflow,
                  captured_output_complete=eof and not output_overflow,
                  read_bytes=read_bytes, written_bytes=written_bytes,
                  scope='Launched npm subtree; excludes observer/workflow/agent ancestry',
                  sampling_limits='Sampled RSS can double-count shared pages and miss short-lived peaks; no host-wide claim',
                  logs={name: {'path': name + '.log', 'sha256': digest(output / (name + '.log'))}
                        for name in logs})
    if contract is not None:
        result['requested_contract'] = contract
    if code == 0 and not output_overflow and not errors and unchanged and cleanup_complete and sampling_complete and eof and not residual:
        result['status'] = 'passed'
    if not measure_rss:
        for key in ('peak_tree_rss_kib', 'max_observed_processes', 'max_observed_node_processes',
                    'samples', 'sample_interval_ms', 'whole_tree_rss_limit_mib', 'sampling_limits',
                    'sampling_complete'):
            result.pop(key)
        result['rss_scope'] = 'NOT_MEASURED'
        result['scope'] = 'Owned child capture and descendant cleanup; no profiling lease'
    # A write failure propagates; no successful invocation without a receipt.
    with (output / 'receipt.json').open('x') as stream:
        json.dump(result, stream, indent=2, sort_keys=True)
        stream.write('\n')
        stream.flush()
        os.fsync(stream.fileno())
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plan', type=Path, required=True,
                        help='Frozen JSON kwargs for observe; supplying it grants no admission')
    args = parser.parse_args()
    plan = json.loads(args.plan.read_text())
    result = observe(**plan)
    print(json.dumps(result), flush=True)
    return 0 if result['status'] == 'passed' else 1


if __name__ == '__main__':
    sys.exit(main())
