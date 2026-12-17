"""Bounded, offline proc races and owned observer lifecycle fixtures."""
import errno
import json
import os
from pathlib import Path
import signal
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE))
import runner
import observe as observer


class ProcTests(unittest.TestCase):
    def test_vanished_reads_and_unrelated_errors(self):
        for location in ('status', 'task', 'children'):
            for number in (errno.ENOENT, errno.ESRCH, errno.EACCES, errno.EIO, errno.EINVAL):
                with self.subTest(location=location, errno=number):
                    def read(path):
                        if str(path) == '/proc/12/' + location:
                            raise OSError(number, 'fixture')
                        if path.name == 'status':
                            return 'VmRSS: 11 kB\n'
                        if path.name == 'children':
                            if location == 'children' and path.parent.name == '12':
                                raise OSError(number, 'fixture')
                            return '13' if path.parent.name == '14' else ''
                        raise AssertionError(path)
                    def tasks(path):
                        if location == 'task' and str(path) == '/proc/12/task':
                            raise OSError(number, 'fixture')
                        return iter([path / '12', path / '14']) if str(path) == '/proc/12/task' else iter([])
                    with patch.object(Path, 'read_text', read), patch.object(Path, 'iterdir', tasks):
                        if number in (errno.ENOENT, errno.ESRCH):
                            value = runner.process_tree(12)
                            if location == 'children':
                                self.assertEqual(value, {12: 11, 13: 11})
                        else:
                            with self.assertRaises(OSError) as error:
                                runner.process_tree(12)
                            self.assertEqual(error.exception.errno, number)

    def test_identity_vanished_and_unexpected(self):
        for number in (errno.ENOENT, errno.ESRCH, errno.EACCES, errno.EIO):
            with patch.object(Path, 'read_text', side_effect=OSError(number, 'fixture')):
                if number in (errno.ENOENT, errno.ESRCH):
                    self.assertIsNone(observer.identity(12))
                else:
                    with self.assertRaises(OSError):
                        observer.identity(12)


# Dispatcher analogue: its detached coordinator owns a worker and a fixture lease.
# All PIDs used for signalling come directly from current Popen objects.
FIXTURE = r'''
import json, os, select, signal, subprocess, sys, time
from pathlib import Path
lease = Path(sys.argv[1])
sys.path.insert(0, sys.argv[2])
from runner import Budget
ledger = lease.with_suffix('.json')
mode = sys.argv[3] if len(sys.argv) > 3 else 'normal'
pending = None
def event(role, name, **values):
    with lease.with_suffix('.' + role + '.jsonl').open('a') as stream:
        stream.write(json.dumps(dict(event=name, **values)) + '\n')
def latch(sig, frame):
    global pending
    if pending is None:
        pending = sig
def reap(handle):
    # Only live Popen handles owned by this process; never saved evidence PIDs.
    if handle is None:
        return None
    if handle.poll() is None:
        handle.terminate()
    try:
        return handle.wait(timeout=.3)
    except subprocess.TimeoutExpired:
        handle.kill()
        return handle.wait(timeout=.3)
signal.signal(signal.SIGTERM, latch)
signal.signal(signal.SIGINT, latch)
if mode == 'coordinator':
    control = int(sys.argv[4])
    budget, token, worker = Budget(ledger, 'fixture'), None, None
    event('coordinator', 'handlers-installed')
    try:
        token = budget.acquire(1)
        assert token
        worker = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(4)'])
        lease.write_text(token)
        event('coordinator', 'worker-and-lease-ready')
        deadline = time.monotonic() + 4
        while pending is None and time.monotonic() < deadline:
            if lease.with_suffix('.stop').exists():
                break  # Test-owned cooperative failure cleanup in this private directory.
            if select.select([control], [], [], .005)[0] and not os.read(control, 1):
                event('coordinator', 'parent-eof')
                break  # Dispatcher death cannot strand detached ownership.
    finally:
        code = reap(worker)
        if token is not None:
            budget.release(token)
            if lease.exists() and lease.read_text() == token:
                lease.unlink()
        os.close(control)
        event('coordinator', 'cleaned', worker_exit=code, signal=pending)
        lease.with_suffix('.done').write_text('worker reaped and own lease released')
        print('coordinator cleaned', flush=True)
    sys.exit(0)

child = None
read_fd = write_fd = None
event('dispatcher', 'relay-installed')
lease.with_suffix('.relay-ready').write_text('handlers installed before spawn')
if mode == 'before-spawn':
    os.kill(os.getpid(), signal.SIGTERM)
    event('dispatcher', 'early-signal-latched', child_assigned=child is not None)
def launch():
    owned = subprocess.Popen([sys.executable, __file__, str(lease), sys.argv[2],
                              'coordinator', str(read_fd)],
                             start_new_session=True, pass_fds=(read_fd,))
    try:
        if mode in ('spawn-gap', 'unhandled-spawn-gap'):
            # Force the old gap: coordinator ready while Popen's handle has not
            # yet been assigned to child, before the old relay-install point.
            deadline = time.monotonic() + 2
            while not lease.exists() and owned.poll() is None and time.monotonic() < deadline:
                time.sleep(.005)
            assert lease.exists(), 'coordinator did not become ready'
            if mode == 'unhandled-spawn-gap':
                # Negative control: model the old missing relay at exactly this
                # schedule. Parent-death EOF still bounds fixture cleanup.
                signal.signal(signal.SIGTERM, signal.SIG_DFL)
            os.kill(os.getpid(), signal.SIGTERM)
            event('dispatcher', 'spawn-gap-signal-latched', child_assigned=child is not None)
        return owned
    except BaseException:
        reap(owned)
        raise
try:
    read_fd, write_fd = os.pipe()
    child = launch()
    os.close(read_fd); read_fd = None
    deadline = time.monotonic() + 2
    while not lease.exists() and child.poll() is None and time.monotonic() < deadline:
        time.sleep(.005)
    assert lease.exists(), 'coordinator did not become ready'
    event('dispatcher', 'relay-and-worker-ready')
    lease.with_suffix('.ready').write_text('relay, child handle, worker and lease ready')
    print('ready', flush=True)
    deadline = time.monotonic() + 4
    while child.poll() is None and time.monotonic() < deadline:
        if pending is not None:
            child.send_signal(pending)
            event('dispatcher', 'relayed', signal=pending)
            break
        time.sleep(.005)
    code = child.wait(timeout=.3)
    event('dispatcher', 'reaped', child_exit=code)
    print('dispatcher reaped', flush=True)
finally:
    if read_fd is not None:
        os.close(read_fd)
    if write_fd is not None:
        os.close(write_fd)
    code = reap(child)
    event('dispatcher', 'finally', child_exit=code, signal=pending)
'''


class ObserverTests(unittest.TestCase):
    def setUp(self):
        # Keep the actual inner evidence if any assertion/subtest/cleanup fails.
        # TemporaryDirectory finalization previously destroyed those diagnostics.
        self.root = Path(tempfile.mkdtemp(prefix='lv-observer-'))
        self.results, self.handles = [], []
        self.addCleanup(self.cleanup_fixture)
        self.python = str(Path(sys.executable).resolve())
        self.script = self.root / 'fixture.py'
        self.script.write_text(FIXTURE)
        self.lease = self.root / 'lease'
        self.relay_ready = self.lease.with_suffix('.relay-ready')
        self.ready = self.lease.with_suffix('.ready')
        self.output = self.root / 'evidence'
        self.ledger = self.lease.with_suffix('.json')
        self.ledger.write_text(json.dumps(dict(schema=1, grant='fixture', total=4, external_weight=0, leases={})))
        self.sentinel = subprocess.Popen([self.python, '-c', 'import time; time.sleep(30)'])

    def failed(self):
        result = self._outcome.result
        return any(test is self or getattr(test, 'test_case', None) is self
                   for test, _ in result.failures + result.errors)

    def cleanup_fixture(self):
        before = {'sentinel_returncode': self.sentinel.poll(),
                  'popen_returncodes': [p.poll() for p in self.handles]}
        # Cooperative shutdown is confined to this invocation's private root.
        # The coordinator also owns a parent-death pipe and finite watchdog.
        self.lease.with_suffix('.stop').write_text('stop')
        cleanup_errors, process_output = [], []
        for handle in self.handles:
            try:
                if handle.poll() is None:
                    handle.terminate()
                try:
                    stdout, stderr = handle.communicate(timeout=.3)
                except subprocess.TimeoutExpired:
                    handle.kill()
                    stdout, stderr = handle.communicate(timeout=.3)
                process_output.append(dict(returncode=handle.returncode,
                                           stdout=stdout.decode(errors='replace'),
                                           stderr=stderr.decode(errors='replace')))
            except Exception as exc:
                cleanup_errors.append(repr(exc))
        deadline = time.monotonic() + 4
        while (self.lease.exists() and not self.lease.with_suffix('.done').exists()
               and time.monotonic() < deadline):
            time.sleep(.005)
        cleanup_failed = self.lease.exists()
        try:
            self.stop_sentinel()
        except Exception as exc:
            cleanup_errors.append(repr(exc))
        if self.failed() or cleanup_failed or cleanup_errors:
            state = dict(before=before, results=self.results, lease_still_present=cleanup_failed,
                         cleanup_errors=cleanup_errors, owned_process_output=process_output,
                         evidence_files=sorted(str(p.relative_to(self.root))
                                               for p in self.root.rglob('*') if p.is_file()))
            (self.root / 'failure-diagnostics.json').write_text(json.dumps(state, indent=2) + '\n')
            print('OBSERVER FIXTURE DIAGNOSTICS retained at ' + str(self.root), file=sys.stderr)
        else:
            shutil.rmtree(self.root)
        if cleanup_failed or cleanup_errors:
            raise AssertionError('Fixture cleanup unresolved; diagnostics retained: ' + str(self.root))

    def stop_sentinel(self):
        if self.sentinel.poll() is None:
            self.sentinel.terminate()
        try:
            self.sentinel.wait(timeout=.3)
        except subprocess.TimeoutExpired:
            self.sentinel.kill()
            self.sentinel.wait(timeout=.3)

    def observe(self, **options):
        result = observer.observe(**options)
        self.results.append(result)
        return result

    def options(self, argv=None):
        if argv is None:
            for path in (self.ready, self.relay_ready, self.lease.with_suffix('.done')):
                path.unlink(missing_ok=True)
        return dict(argv=argv or [self.python, str(self.script), str(self.lease), str(HERE)],
                    cwd=str(self.root), output=str(self.output),
                    node=self.python, bindings={self.python: runner.digest(Path(self.python)),
                    str(self.script): runner.digest(self.script)},
                    timeout=2, cleanup_timeout=.5, rss_limit_mib=128,
                    per_stream_limit_bytes=1048576, total_limit_bytes=2097152)

    def sealed(self, result):
        self.assertIsNone(self.sentinel.poll(), result)
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {}, result)
        receipt_hash = runner.digest(self.output / 'receipt.json')
        before = {name: runner.digest(self.output / (name + '.log')) for name in ('stdout', 'stderr')}
        time.sleep(.1)
        for name, value in before.items():
            self.assertEqual(value, result['logs'][name]['sha256'], result)
            self.assertEqual(value, runner.digest(self.output / (name + '.log')), result)
        self.assertEqual(json.loads((self.output / 'receipt.json').read_text()), result, result)
        self.assertEqual(receipt_hash, runner.digest(self.output / 'receipt.json'), result)

    def test_observer_exception_relays_reaps_closes_and_releases_lease(self):
        def sample(pid):
            if self.relay_ready.exists() and self.ready.exists() and self.lease.exists():
                raise PermissionError(errno.EACCES, 'injected observer failure')
            return runner.process_tree(pid)
        result = self.observe(**self.options(), sample=sample)
        self.assertEqual(result['status'], 'failed', result)
        self.assertFalse(result['sampling_complete'], result)
        self.assertTrue(result['cleanup_complete'], result)
        self.assertTrue(result['captured_eof'], result)
        self.assertFalse(result['residual_witnessed_descendants'], result)
        self.assertFalse(self.lease.exists(), result)
        self.assertIn('dispatcher reaped', (self.output / 'stdout.log').read_text(), result)
        self.sealed(result)

    def test_forced_early_signals_are_latched_and_reaped(self):
        for mode, marker in [('before-spawn', 'early-signal-latched'),
                             ('spawn-gap', 'spawn-gap-signal-latched')]:
            with self.subTest(mode=mode):
                self.output = self.root / mode
                options = self.options()
                options['argv'].append(mode)
                result = self.observe(**options)
                self.assertEqual(result['status'], 'passed', result)
                self.assertTrue(result['cleanup_complete'], result)
                self.assertTrue(result['captured_eof'], result)
                self.assertFalse(result['residual_witnessed_descendants'], result)
                self.assertFalse(self.lease.exists(), result)
                events = [json.loads(line) for line in self.lease.with_suffix('.dispatcher.jsonl').read_text().splitlines()]
                current = events[max(i for i, e in enumerate(events) if e['event'] == 'relay-installed'):]
                early = next(e for e in current if e['event'] == marker)
                self.assertFalse(early['child_assigned'], result)
                self.assertEqual([e['event'] for e in current],
                                 ['relay-installed', marker, 'relay-and-worker-ready', 'relayed', 'reaped', 'finally'], result)
                self.assertEqual(current[-1]['child_exit'], 0, result)
                self.assertIn('dispatcher reaped', (self.output / 'stdout.log').read_text(), result)
                self.sealed(result)

    def test_forced_old_gap_fails_and_parent_eof_cleans_owned_resources(self):
        options = self.options()
        options['argv'].append('unhandled-spawn-gap')
        result = self.observe(**options)
        self.assertEqual(result['status'], 'failed', result)
        self.assertEqual(result['exit_code'], -signal.SIGTERM, result)
        self.assertTrue(result['cleanup_complete'], result)
        self.assertTrue(result['captured_eof'], result)
        self.assertFalse(result['residual_witnessed_descendants'], result)
        self.assertFalse(self.lease.exists(), result)
        events = [json.loads(line)['event'] for line in
                  self.lease.with_suffix('.coordinator.jsonl').read_text().splitlines()]
        self.assertIn('parent-eof', events, result)
        self.assertEqual(events[-1], 'cleaned', result)
        self.assertNotIn('dispatcher reaped', (self.output / 'stdout.log').read_text(), result)
        self.sealed(result)

    def test_failed_assertion_retains_inner_diagnostics(self):
        class Probe(ObserverTests):
            def runTest(probe):
                result = probe.observe(**probe.options([probe.python, '-c', "print('diagnostic probe')"]))
                probe.assertTrue(False, result)  # Deliberately fail only the private TestResult.
        probe = Probe('runTest')
        outcome = unittest.TestResult()
        with (self.root / 'retention-probe.log').open('w') as stream, patch.object(sys, 'stderr', stream):
            probe.run(outcome)
        self.results.append({'retention_probe_root': str(probe.root)})
        self.assertEqual(len(outcome.failures), 1)
        self.assertFalse(outcome.errors)
        self.assertIn('OBSERVER FIXTURE DIAGNOSTICS retained at', (self.root / 'retention-probe.log').read_text())
        state = json.loads((probe.root / 'failure-diagnostics.json').read_text())
        self.assertIsNone(state['before']['sentinel_returncode'])
        self.assertEqual(state['results'][0]['exit_code'], 0)
        self.assertIn('diagnostic probe', (probe.output / 'stdout.log').read_text())
        self.assertEqual(json.loads((probe.output / 'receipt.json').read_text()), state['results'][0])
        self.assertEqual(json.loads(probe.ledger.read_text())['leases'], {})
        shutil.rmtree(probe.root)  # Only the deliberately failed, fully reaped probe.

    def test_timeout_cleanup(self):
        options = self.options()
        options['timeout'] = .2
        result = self.observe(**options)
        self.assertEqual(result['status'], 'failed')
        self.assertIn('timeout', result['errors'])
        self.assertFalse(self.lease.exists())
        self.assertTrue(result['cleanup_complete'])
        self.sealed(result)

    def test_signal_cleanup(self):
        for sig in (signal.SIGINT, signal.SIGTERM):
            with self.subTest(sig=sig):
                self.output = self.root / sig.name
                plan = self.root / 'plan.json'
                plan.write_text(json.dumps(self.options()))
                proc = subprocess.Popen([self.python, str(HERE / 'observe.py'), '--plan', str(plan)],
                                        stdout=subprocess.PIPE, stderr=subprocess.PIPE)
                self.handles.append(proc)
                try:
                    deadline = time.monotonic() + 2
                    while not (self.relay_ready.exists() and self.ready.exists() and self.lease.exists()) and time.monotonic() < deadline:
                        time.sleep(.01)
                    self.assertTrue(self.relay_ready.exists() and self.ready.exists() and self.lease.exists())
                    proc.send_signal(sig)
                    stdout, stderr = proc.communicate(timeout=3)
                    self.assertEqual(proc.returncode, 1, stderr)
                    result = json.loads(stdout)
                    self.results.append(result)
                    self.assertIn(sig.name, result['errors'])
                    self.assertTrue(result['cleanup_complete'])
                    self.assertFalse(self.lease.exists())
                    self.sealed(result)
                finally:
                    if proc.poll() is None:
                        proc.terminate()
                        proc.communicate(timeout=3)

    def test_cleanup_timeout_late_detached_output_cannot_append(self):
        # A finite unsupported detached writer ignores TERM; it exits naturally.
        # The observer must neither signal its witnessed PID nor claim cleanup.
        child = "import time; time.sleep(.7); print('late', flush=True)"
        code = ('import subprocess,sys,time,signal; '
                'signal.signal(signal.SIGTERM,signal.SIG_IGN); '
                f'subprocess.Popen([sys.executable,"-c",{child!r}],start_new_session=True); '
                'time.sleep(20)')
        options = self.options([self.python, '-c', code])
        options.update(timeout=.15, cleanup_timeout=.15)
        result = self.observe(**options)
        self.assertEqual(result['status'], 'failed')
        self.assertFalse(result['cleanup_complete'])
        self.assertFalse(result['captured_eof'])
        time.sleep(.8)
        self.assertNotIn('late', (self.output / 'stdout.log').read_text())
        self.sealed(result)

    def test_success_child_failure_binding_change_and_receipt_failure(self):
        for kind in ('success', 'exit', 'binding', 'receipt'):
            with self.subTest(kind=kind):
                self.output = self.root / kind
                code = "print('captured')"
                if kind == 'exit':
                    code += '; raise SystemExit(7)'
                if kind == 'binding':
                    code += f'; open({str(self.script)!r},"a").write("#changed")'
                if kind == 'receipt':
                    code += f'; open({str(self.output / "receipt.json")!r},"w").write("existing")'
                if kind == 'receipt':
                    with self.assertRaises(FileExistsError):
                        self.observe(**self.options([self.python, '-c', code]))
                    continue
                result = self.observe(**self.options([self.python, '-c', code]))
                self.assertEqual(result['status'], 'passed' if kind == 'success' else 'failed')
                if kind == 'exit':
                    self.assertEqual(result['exit_code'], 7)
                self.sealed(result)

    def test_launch_and_capture_errors_fail_and_close_owned_streams(self):
        with patch.object(subprocess, 'Popen', side_effect=PermissionError('launch denied')):
            result = self.observe(**self.options())
        self.assertEqual(result['status'], 'failed')
        self.assertIsNone(result['exit_code'])
        self.sealed(result)
        self.output = self.root / 'capture-error'
        real_read = os.read
        def read(fd, size):
            # subprocess itself uses os.read on its exec-error pipe, too.
            if size == 65536:
                raise OSError(errno.EIO, 'capture read failed')
            return real_read(fd, size)
        with patch.object(os, 'read', read):
            result = self.observe(**self.options([self.python, '-c', "print('output')"]))
        self.assertEqual(result['status'], 'failed')
        self.assertFalse(result['captured_eof'])
        self.assertIsNotNone(result['exit_code'])
        self.sealed(result)

    def test_executable_read_races_are_narrow(self):
        for number in (errno.ENOENT, errno.ESRCH, errno.EACCES, errno.EIO):
            with self.subTest(errno=number):
                self.output = self.root / str(number)
                with patch.object(Path, 'readlink', side_effect=OSError(number, 'exe fixture')):
                    result = self.observe(**self.options([self.python, '-c', 'import time; time.sleep(.05)']))
                self.assertEqual(result['status'], 'passed' if number in (errno.ENOENT, errno.ESRCH) else 'failed')
                self.sealed(result)

    def test_sustained_stdout_stderr_flood_is_bounded_and_sealed(self):
        code = ("import os,signal,time; deadline=time.monotonic()+3\n"
                "def stop(sig,frame):\n global deadline; deadline=min(deadline,time.monotonic()+.1)\n"
                "signal.signal(signal.SIGTERM,stop)\n"
                "while time.monotonic()<deadline:\n os.write(1,b'o'*4096); os.write(2,b'e'*4096)\n")
        for stream_cap, total_cap in [(8192, 1048576), (1048576, 25000)]:
            with self.subTest(stream_cap=stream_cap, total_cap=total_cap):
                self.output = self.root / str(total_cap)
                options = self.options([self.python, '-c', code])
                options.update(per_stream_limit_bytes=stream_cap, total_limit_bytes=total_cap)
                result = self.observe(**options)
                self.assertEqual(result['status'], 'failed')
                self.assertTrue(result['output_overflow'])
                self.assertFalse(result['captured_output_complete'])
                self.assertTrue(result['cleanup_complete'])
                self.assertTrue(result['captured_eof'])
                self.assertTrue(any('output byte ceiling' in e for e in result['errors']))
                self.assertLessEqual(sum(result['written_bytes'].values()), total_cap)
                self.assertGreater(sum(result['read_bytes'].values()), sum(result['written_bytes'].values()))
                for name in ('stdout', 'stderr'):
                    self.assertGreater(result['read_bytes'][name], 0)
                    size = (self.output / (name + '.log')).stat().st_size
                    self.assertEqual(size, result['written_bytes'][name])
                    self.assertLessEqual(size, stream_cap)
                self.sealed(result)

    def test_exact_output_ceiling_and_single_byte_overflow(self):
        for size in (8, 9):
            self.output = self.root / ('boundary-' + str(size))
            options = self.options([self.python, '-c', f"import os; os.write(1,b'x'*{size})"])
            options.update(per_stream_limit_bytes=8, total_limit_bytes=8)
            result = self.observe(**options)
            self.assertEqual(result['status'], 'passed' if size == 8 else 'failed')
            self.assertEqual(result['output_overflow'], size == 9)
            self.assertEqual(result['written_bytes']['stdout'], 8)
            self.assertEqual((self.output / 'stdout.log').read_bytes(), b'x' * 8)
            self.sealed(result)

    def test_output_ceilings_require_positive_integers_before_launch(self):
        for field in ('per_stream_limit_bytes', 'total_limit_bytes'):
            for value in (0, -1, True, False, 1.5, 1.0, '10', None, float('inf'), float('nan')):
                with self.subTest(field=field, value=value):
                    options = self.options()
                    options[field] = value
                    with patch.object(subprocess, 'Popen') as launch:
                        with self.assertRaises(ValueError):
                            self.observe(**options)
                        launch.assert_not_called()
        self.assertFalse(self.output.exists())

    def test_invalid_bindings_and_bounds_never_launch(self):
        for field, value in [('timeout', float('nan')), ('cleanup_timeout', 0),
                             ('rss_limit_mib', float('inf')), ('bindings', {})]:
            options = self.options()
            options[field] = value
            with patch.object(subprocess, 'Popen') as launch:
                with self.assertRaises(ValueError):
                    self.observe(**options)
                launch.assert_not_called()
        self.assertFalse(self.output.exists())


if __name__ == '__main__':
    unittest.main()
