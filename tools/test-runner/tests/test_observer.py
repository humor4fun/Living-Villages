"""Bounded, offline proc races and owned observer lifecycle fixtures."""
import errno
import json
import os
from pathlib import Path
import signal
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
import os, signal, subprocess, sys, time
from pathlib import Path
lease = Path(sys.argv[1])
sys.path.insert(0, sys.argv[2])
from runner import Budget
ledger = lease.with_suffix('.json')
if len(sys.argv) > 3:
    budget = Budget(ledger, 'fixture')
    token = budget.acquire(1)
    assert token
    worker = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(20)'])
    def finish(sig, frame):
        worker.terminate(); worker.wait(); budget.release(token); lease.unlink()
        print('coordinator cleaned', flush=True); sys.exit(0)
    signal.signal(signal.SIGTERM, finish)
    lease.write_text('owned fixture lease')
    while True: time.sleep(.01)
child = subprocess.Popen([sys.executable, __file__, str(lease), sys.argv[2], 'coordinator'], start_new_session=True)
def relay(sig, frame):
    if child.poll() is None: child.send_signal(signal.SIGTERM)
signal.signal(signal.SIGTERM, relay)
while not lease.exists(): time.sleep(.005)
print('ready', flush=True)
child.wait()
print('dispatcher reaped', flush=True)
'''


class ObserverTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.python = str(Path(sys.executable).resolve())
        self.script = self.root / 'fixture.py'
        self.script.write_text(FIXTURE)
        self.lease = self.root / 'lease'
        self.output = self.root / 'evidence'
        self.ledger = self.lease.with_suffix('.json')
        self.ledger.write_text(json.dumps(dict(schema=1, grant='fixture', total=4, external_weight=0, leases={})))
        self.sentinel = subprocess.Popen([self.python, '-c', 'import time; time.sleep(30)'])
        self.addCleanup(self.stop_sentinel)

    def stop_sentinel(self):
        if self.sentinel.poll() is None:
            self.sentinel.terminate()
        self.sentinel.wait()

    def options(self, argv=None):
        return dict(argv=argv or [self.python, str(self.script), str(self.lease), str(HERE)],
                    cwd=str(self.root), output=str(self.output),
                    node=self.python, bindings={self.python: runner.digest(Path(self.python)),
                    str(self.script): runner.digest(self.script)},
                    timeout=2, cleanup_timeout=.5, rss_limit_mib=128)

    def sealed(self, result):
        self.assertIsNone(self.sentinel.poll())
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})
        before = {name: runner.digest(self.output / (name + '.log')) for name in ('stdout', 'stderr')}
        time.sleep(.1)
        for name, value in before.items():
            self.assertEqual(value, result['logs'][name]['sha256'])
            self.assertEqual(value, runner.digest(self.output / (name + '.log')))
        self.assertEqual(json.loads((self.output / 'receipt.json').read_text()), result)

    def test_observer_exception_relays_reaps_closes_and_releases_lease(self):
        def sample(pid):
            if self.lease.exists():
                raise PermissionError(errno.EACCES, 'injected observer failure')
            return runner.process_tree(pid)
        result = observer.observe(**self.options(), sample=sample)
        self.assertEqual(result['status'], 'failed')
        self.assertFalse(result['sampling_complete'])
        self.assertTrue(result['cleanup_complete'])
        self.assertTrue(result['captured_eof'])
        self.assertFalse(self.lease.exists())
        self.assertIn('dispatcher reaped', (self.output / 'stdout.log').read_text())
        self.sealed(result)

    def test_timeout_cleanup(self):
        options = self.options()
        options['timeout'] = .2
        result = observer.observe(**options)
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
                try:
                    deadline = time.monotonic() + 2
                    while not self.lease.exists() and time.monotonic() < deadline:
                        time.sleep(.01)
                    self.assertTrue(self.lease.exists())
                    proc.send_signal(sig)
                    stdout, stderr = proc.communicate(timeout=3)
                    self.assertEqual(proc.returncode, 1, stderr)
                    result = json.loads(stdout)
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
        result = observer.observe(**options)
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
                        observer.observe(**self.options([self.python, '-c', code]))
                    continue
                result = observer.observe(**self.options([self.python, '-c', code]))
                self.assertEqual(result['status'], 'passed' if kind == 'success' else 'failed')
                if kind == 'exit':
                    self.assertEqual(result['exit_code'], 7)
                self.sealed(result)

    def test_launch_and_capture_errors_fail_and_close_owned_streams(self):
        with patch.object(subprocess, 'Popen', side_effect=PermissionError('launch denied')):
            result = observer.observe(**self.options())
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
            result = observer.observe(**self.options([self.python, '-c', "print('output')"]))
        self.assertEqual(result['status'], 'failed')
        self.assertFalse(result['captured_eof'])
        self.assertIsNotNone(result['exit_code'])
        self.sealed(result)

    def test_executable_read_races_are_narrow(self):
        for number in (errno.ENOENT, errno.ESRCH, errno.EACCES, errno.EIO):
            with self.subTest(errno=number):
                self.output = self.root / str(number)
                with patch.object(Path, 'readlink', side_effect=OSError(number, 'exe fixture')):
                    result = observer.observe(**self.options([self.python, '-c', 'import time; time.sleep(.05)']))
                self.assertEqual(result['status'], 'passed' if number in (errno.ENOENT, errno.ESRCH) else 'failed')
                self.sealed(result)

    def test_invalid_bindings_and_bounds_never_launch(self):
        for field, value in [('timeout', float('nan')), ('cleanup_timeout', 0),
                             ('rss_limit_mib', float('inf')), ('bindings', {})]:
            options = self.options()
            options[field] = value
            with patch.object(subprocess, 'Popen') as launch:
                with self.assertRaises(ValueError):
                    observer.observe(**options)
                launch.assert_not_called()
        self.assertFalse(self.output.exists())


if __name__ == '__main__':
    unittest.main()
