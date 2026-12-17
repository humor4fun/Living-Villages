"""Bounded owned Popen supervision. No saved PID control, shell, retry or engine policy."""
import os
import errno
import resource
import selectors
import signal
import subprocess
import time
from pathlib import Path
from .protocol import EvidenceError
from .native_directories import validate_native_directories
from .native_output import inspect_native_output


def process_rss_kib(pid):
    """Current live owned process-group RSS, including child native workers."""
    total = 0
    for entry in Path("/proc").iterdir():
        if not entry.name.isdigit():
            continue
        try:
            stat = (entry / "stat").read_text().rsplit(")", 1)[1].split()
            if int(stat[2]) != pid:  # pgrp, after pid/comm
                continue
            readings = [line.split() for line in (entry / "status").read_text().splitlines() if line.startswith("VmRSS:")]
            if not readings:
                # Recheck state: a process can become a zero-RSS zombie between
                # stat and status. Missing data on a live member is not zero.
                state = (entry / "stat").read_text().rsplit(")", 1)[1].split()[0]
                if state not in ("Z", "X"): raise EvidenceError("owned RSS missing for " + entry.name)
            elif len(readings) != 1 or len(readings[0]) != 3 or readings[0][2] != "kB" or not readings[0][1].isdigit():
                raise EvidenceError("invalid owned RSS for " + entry.name)
            else:
                total += int(readings[0][1])
        except OSError as exc:
            if exc.errno in (errno.ENOENT, errno.ESRCH):
                continue  # Benign /proc disappearance, not an unreadable member.
            raise EvidenceError("cannot read process RSS for " + entry.name + ": " + str(exc)) from exc
        except (ValueError, IndexError) as exc:
            raise EvidenceError("invalid process accounting for " + entry.name) from exc
    return total


def stop_owned(proc, grace):
    # Only the still-live Popen created here can authorize this group cleanup.
    # No PID is read from a receipt, file, older attempt or foreign process.
    if proc.poll() is not None:
        return "already-exited"
    try:
        proc.stdin.write(b"stop\n"); proc.stdin.flush()
        proc.wait(timeout=grace)
        return "console-stop"
    except (BrokenPipeError, OSError, subprocess.TimeoutExpired):
        pass
    if proc.poll() is not None:
        return "exited-during-stop"
    os.killpg(proc.pid, signal.SIGTERM)
    try:
        proc.wait(timeout=grace)
        return "SIGTERM-owned-group"
    except subprocess.TimeoutExpired:
        if proc.poll() is None:
            os.killpg(proc.pid, signal.SIGKILL)
        proc.wait(timeout=grace)
        return "SIGKILL-owned-group"


def private_disk_bytes(root):
    return sum(p.stat().st_size for p in Path(root).rglob("*") if not p.is_symlink() and p.is_file())


def supervise(argv, cwd, log, protocol, start_command, limits, allow_existing_native_output=False):
    if not argv or not all(isinstance(x, str) and "\0" not in x for x in argv):
        raise EvidenceError("invalid fixed argv")
    inspect_native_output(cwd, require_absent=not allow_existing_native_output)
    validate_native_directories(cwd)
    wall, rss, maxlog = limits["wall_seconds"], limits["rss_kib"], limits["log_bytes"]
    if not (0 < wall <= 600 and 0 < rss <= 4 * 1024 * 1024 and 0 < maxlog <= 16 * 1024 * 1024):
        raise EvidenceError("invalid finite resource limits")
    cpus = limits.get("cpus", 2)
    if type(cpus) is not int or not 1 <= cpus <= 2:
        raise EvidenceError("invalid CPU bound")
    affinity = sorted(os.sched_getaffinity(0))[:cpus]
    def child_limits():
        resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
        resource.setrlimit(resource.RLIMIT_NOFILE, (1024, 1024))
        resource.setrlimit(resource.RLIMIT_FSIZE, (64 * 1024 * 1024, 64 * 1024 * 1024))
        os.sched_setaffinity(0, affinity)
    begin = time.monotonic()
    proc = subprocess.Popen(argv, cwd=cwd, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, start_new_session=True,
                            env={"PATH": "/usr/bin:/bin", "LANG": "C.UTF-8"}, preexec_fn=child_limits)
    selector = selectors.DefaultSelector()
    selector.register(proc.stdout, selectors.EVENT_READ)
    pending = b""
    written = peak = 0
    started = stopped = False
    stop_at = None
    error = None; disk_at = begin
    cleanup_errors = []
    try:
        with open(log, "xb") as output:
            while True:
                elapsed = time.monotonic() - begin
                if elapsed > wall:
                    raise EvidenceError("wall timeout")
                inspect_native_output(cwd)
                validate_native_directories(cwd)
                peak = max(peak, process_rss_kib(proc.pid))
                if peak > rss:
                    raise EvidenceError("owned process-tree RSS limit")
                if time.monotonic() - disk_at > .25:
                    disk_at = time.monotonic()
                    if private_disk_bytes(cwd) > limits.get("disk_bytes", 256 * 1024 * 1024):
                        raise EvidenceError("private disk budget")
                if stopped and proc.poll() is None and time.monotonic() - stop_at > limits.get("stop_seconds", 20):
                    raise EvidenceError("clean stop did not exit")
                for key, _ in selector.select(.05):
                    chunk = os.read(key.fd, 16384)
                    if not chunk:
                        selector.unregister(proc.stdout)
                        continue
                    written += len(chunk)
                    if written > maxlog:
                        raise EvidenceError("log limit/truncation")
                    output.write(chunk); output.flush()
                    pending += chunk
                    if len(pending) > 65536 and b"\n" not in pending:
                        raise EvidenceError("oversized log line")
                    while b"\n" in pending:
                        raw, pending = pending.split(b"\n", 1)
                        if len(raw) > 65536:
                            raise EvidenceError("oversized log line")
                        protocol.line(raw.decode("utf-8", errors="strict"))
                if protocol.ready and protocol.version_seen and protocol.isolated and not started:
                    proc.stdin.write((start_command + "\n").encode()); proc.stdin.flush(); started = True
                if protocol.terminal and not stopped:
                    proc.stdin.write(b"stop\n"); proc.stdin.flush(); stopped = True; stop_at = time.monotonic()
                if proc.poll() is not None and not selector.get_map():
                    break
            if pending:
                raise EvidenceError("truncated final log line")
            if proc.returncode != 0:
                raise EvidenceError("native process exit " + str(proc.returncode))
            protocol.complete()
    except (Exception, KeyboardInterrupt) as exc:
        error = str(exc)
    finally:
        selector.close()
        cleanup = stop_owned(proc, limits.get("stop_seconds", 20))
        for stream in [proc.stdin, proc.stdout]:
            try: stream.close()
            except OSError as exc:
                cleanup_errors.append(str(exc))
                error = error or "owned stream close failed: " + str(exc)
    native_directories = []; native_directory_error = None
    try: native_directories = validate_native_directories(cwd)
    except Exception as exc:
        native_directory_error = str(exc); error = error or native_directory_error
    native_outputs = []; native_output_error = None
    try: native_outputs = inspect_native_output(cwd, capture=True)
    except Exception as exc:
        native_output_error = str(exc)
        error = error or native_output_error
    result = {"argv": argv, "exit": proc.returncode, "error": error,
              "wall_seconds": round(time.monotonic() - begin, 3), "peak_rss_kib": peak,
              "log_bytes": written, "clean_stop_waited": stopped and error is None,
              "records": protocol.records, "cleanup_action": cleanup,
              "cleanup_errors": cleanup_errors,
              "native_outputs": native_outputs, "native_output_error": native_output_error}
    result["native_directories"] = native_directories
    result["native_directory_error"] = native_directory_error
    result["native_output_absent_preflight"] = not allow_existing_native_output
    return result
