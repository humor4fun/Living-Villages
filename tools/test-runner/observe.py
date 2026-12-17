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


def observe(argv, cwd, output, *, bindings, node, timeout, cleanup_timeout,
            rss_limit_mib, per_stream_limit_bytes, total_limit_bytes, sample=process_tree, measure_rss=True):
    """Capture to private pipes, reap the launched child, then seal logs and receipt.

    bindings is an explicit absolute-path/SHA256 mapping supplied by a frozen
    manager plan. Include runtime, freeze, reservation and all immutable inputs;
    mutable process ledgers must instead be guarded by their existing admission.
    """
    if sys.platform != 'linux' or not Path('/proc/self/status').is_file():
        raise ValueError('Linux /proc required')
    if not Path(cwd).is_absolute() or not Path(cwd).is_dir():
        raise ValueError('Absolute existing working directory required')
    if not all(math.isfinite(v) and v > 0 for v in (timeout, cleanup_timeout)) or (
            measure_rss and (rss_limit_mib is None or not math.isfinite(rss_limit_mib) or rss_limit_mib <= 0)):
        raise ValueError('Finite positive timeout/cleanup/RSS bounds required')
    if not all(type(v) is int and v > 0 for v in (per_stream_limit_bytes, total_limit_bytes)):
        raise ValueError('Output ceilings must be strictly positive integers in bytes')
    if not argv or not Path(argv[0]).is_absolute() or not Path(node).is_absolute():
        raise ValueError('Absolute executable and Node paths required')
    if not bindings or str(Path(argv[0])) not in bindings or node not in bindings:
        raise ValueError('Executable and Node bytes must be bound')
    for path, expected in bindings.items():
        if not Path(path).is_absolute() or digest(Path(path)) != expected:
            raise ValueError('Input binding mismatch: ' + path)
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
