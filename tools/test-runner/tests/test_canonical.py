"""Small real npm/Node fixtures; no repository suite or profiler admission."""
import copy
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import unittest

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE))
import canonical as c


class CanonicalTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.node = str(Path(shutil.which('node')).resolve())
        self.npm = str(Path(shutil.which('npm')).resolve())
        self.cwd = self.root / 'source'; self.cwd.mkdir()
        (self.cwd / '.gitignore').write_text('evidence/\n')
        (self.cwd / 'tests').mkdir()
        (self.cwd / 'package.json').write_text(json.dumps({'name': 'fixture', 'type': 'module', 'scripts': {'test': 'node tests/run.mjs'}}))
        (self.cwd / 'tests/inventory.json').write_text('[{"path":"tests/a.test.js","weight":1}]')
        (self.cwd / 'tests/run.mjs').write_text("import './a.test.js';")
        self.testfile = self.cwd / 'tests/a.test.js'
        self.testfile.write_text("import test from 'node:test'; test('outer', async t=>{await t.test('inner',()=>{});});")
        self.git('init', '-q'); self.git('add', '.')
        self.git('-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.invalid', 'commit', '-qm', 'fixture')
        self.plan = {'cwd': str(self.cwd), 'source': c.r.source_identity(self.cwd), 'dependencies': {},
            'base': {'ref': 'HEAD', 'commit': c.r.source_identity(self.cwd)['head']},
            'guards': [], 'inventory': c.r.inventory(self.cwd, self.cwd / 'tests/inventory.json'),
            'node': self.node, 'npm_cli': self.npm, 'run_id': 'offline-fixture', 'not_before': time.time() - 1,
            'timeout': 4, 'cleanup_timeout': 1, 'per_stream_limit_bytes': 100000, 'total_limit_bytes': 200000,
            'bindings': {str(p.resolve()): c.r.digest(p) for p in (Path(self.node), Path(self.npm),
                Path(c.__file__), Path(c.observe.__file__), Path(c.r.__file__), Path(c.inputs.__file__))}}
        self.path = self.root / 'plan.json'
        self.output = self.cwd / 'evidence'

    def git(self, *args):
        subprocess.run(['git', '-C', str(self.cwd), *args], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, timeout=5)

    def save(self):
        self.path.write_text(json.dumps(self.plan))
        return c.r.digest(self.path)

    def change(self, text):
        self.testfile.write_text(text)
        self.git('add', '.')
        self.git('-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.invalid', 'commit', '-qm', 'change')
        self.plan['source'] = c.r.source_identity(self.cwd)
        self.plan['base']['commit'] = self.plan['source']['head']

    def test_actual_success_strict_tap_and_changed_log_source_plan_inventory(self):
        sha = self.save()
        self.assertTrue(c.capture(self.plan, self.path, sha, self.output))
        report = c.verify(self.plan, self.path, sha, self.output)
        self.assertEqual(report['tap']['summary']['tests'], 2)
        receipt = json.loads((self.output / 'receipt.json').read_text())
        self.assertEqual(receipt['argv'], [self.node, self.npm, 'test'])
        self.assertNotIn('peak_tree_rss_kib', receipt)
        self.assertNotIn('sampling_complete', receipt)
        log = self.output / 'stdout.log'; raw = log.read_text()
        bad = [raw.rstrip(), raw.replace('1..1\n', '', 1), raw.replace('# tests 2', '# tests 3'),
               raw.replace('# fail 0', '# fail 1'), raw.replace('ok 1 - inner', 'ok 2 - inner'),
               raw + '# pass 2\n', 'TAP version 13\n1..0\n' + raw[raw.index('# tests'):],
               raw.replace('ok 1 - inner', 'ok 1 - other'), raw.replace('      ...\n', '', 1),
               raw.replace('ok 1 - inner', 'not ok 1 - inner')]
        for text in bad:
            with self.subTest(text=text[-100:]), self.assertRaises(ValueError): c.tap(text)
        receipt_path = self.output / 'receipt.json'
        receipt['started_unix'] = self.plan['not_before'] - 1
        receipt_path.write_text(json.dumps(receipt))
        meta_path = self.output / 'canonical.json'
        meta = json.loads(meta_path.read_text()); meta['capture_sha256'] = c.r.digest(receipt_path)
        meta_path.write_text(json.dumps(meta))
        with self.assertRaises(ValueError): c.verify(self.plan, self.path, sha, self.output)
        receipt['started_unix'] = time.time() - 1
        receipt['ended_unix'] = time.time()
        receipt_path.write_text(json.dumps(receipt)); meta['capture_sha256'] = c.r.digest(receipt_path)
        meta_path.write_text(json.dumps(meta))
        log.write_text(raw + '\n')
        with self.assertRaises(ValueError): c.verify(self.plan, self.path, sha, self.output)
        log.write_text(raw)
        self.testfile.write_text('changed')
        with self.assertRaises(ValueError): c.verify(self.plan, self.path, sha, self.output)
        with self.assertRaises(ValueError): c.load(self.path, '0' * 64)
        self.testfile.write_text("import test from 'node:test'; test('outer', async t=>{await t.test('inner',()=>{});});")
        self.plan['inventory'] = []
        with self.assertRaises(ValueError): c.guard(self.plan)

    def test_actual_nonzero_receipt_and_timeout(self):
        self.change("import test from 'node:test'; test('bad',()=>{throw Error('fixture');});")
        sha = self.save()
        self.assertFalse(c.capture(self.plan, self.path, sha, self.output))
        self.assertNotEqual(json.loads((self.output / 'receipt.json').read_text())['exit_code'], 0)
        with self.assertRaises(ValueError): c.verify(self.plan, self.path, sha, self.output)
        self.change('setInterval(()=>{},1000);')
        self.plan['timeout'] = .3
        sha = self.save(); out = self.cwd / 'evidence/timeout'
        self.assertFalse(c.capture(self.plan, self.path, sha, out))
        receipt = json.loads((out / 'receipt.json').read_text())
        self.assertIn('timeout', receipt['errors'])
        self.assertTrue(receipt['cleanup_complete'])
        self.assertFalse(receipt['residual_witnessed_descendants'])

    def test_actual_signal_and_bounded_overflow(self):
        self.change('console.log("x".repeat(10000)); setInterval(()=>{},1000);')
        self.plan['per_stream_limit_bytes'] = 200
        sha = self.save()
        self.assertFalse(c.capture(self.plan, self.path, sha, self.output))
        self.assertLessEqual((self.output / 'stdout.log').stat().st_size, 200)
        self.assertTrue(json.loads((self.output / 'receipt.json').read_text())['output_overflow'])
        self.plan['per_stream_limit_bytes'] = 20000
        sha = self.save(); out = self.output / 'signal'
        proc = subprocess.Popen([sys.executable, str(HERE / 'canonical.py'), 'capture', '--plan', str(self.path),
            '--plan-sha256', sha, '--output', str(out)], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        try:
            deadline = time.monotonic() + 3
            while not (out / 'stdout.log').exists() and proc.poll() is None and time.monotonic() < deadline:
                time.sleep(.01)
            time.sleep(.2)
            proc.send_signal(signal.SIGTERM)
            proc.communicate(timeout=5)
            self.assertNotEqual(proc.returncode, 0)
            receipt = json.loads((out / 'receipt.json').read_text())
            self.assertIn('SIGTERM', receipt['errors'])
            self.assertTrue(receipt['cleanup_complete'])
        finally:
            if proc.poll() is None: proc.kill(); proc.wait()

    def test_binding_drift_refused_and_guard_before_after(self):
        payload = self.root / 'payload'; payload.write_text('original')
        manifest = self.root / 'payload.json'
        manifest.write_text(json.dumps({'version': 1, 'roots': [], 'files': [str(payload)],
            'inventory': [{'path': str(payload), 'kind': 'file', 'sha256': c.r.digest(payload)}]}))
        self.plan['guards'] = [{'manifest': str(manifest), 'sha256': c.r.digest(manifest)}]
        self.plan['bindings'][str(manifest)] = c.r.digest(manifest)
        self.change("import fs from 'node:fs'; fs.writeFileSync(" + json.dumps(str(payload)) + ", 'changed');")
        sha = self.save()
        self.assertFalse(c.capture(self.plan, self.path, sha, self.output))
        self.assertTrue(json.loads((self.output / 'canonical.json').read_text())['source_errors'])
        with self.assertRaises(ValueError): c.guard(self.plan)
        self.plan['bindings'][self.npm] = '0' * 64
        with self.assertRaises(ValueError): c.bindings(self.plan, self.path, sha)


if __name__ == '__main__': unittest.main()
