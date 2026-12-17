"""Tiny private repositories/ledgers only; never executes the game inventory."""
import hashlib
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

HERE = Path(__file__).resolve().parents[1]
NODE = shutil.which('node')


class NpmBridgeTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='lv-npm-fixture-')
        self.addCleanup(self.tmp.cleanup)
        self.base = Path(self.tmp.name)
        self.root = self.base / 'source'
        (self.root / 'tests').mkdir(parents=True)
        (self.root / 'tools/test-runner').mkdir(parents=True)
        for name in ['runner.py', 'events.mjs', 'npm-isolated.mjs', 'verify-current.py']:
            shutil.copy(HERE / name, self.root / 'tools/test-runner' / name)
        shutil.copy(HERE.parents[1] / 'tests/run.mjs', self.root / 'tests/run.mjs')
        (self.root / 'package.json').write_text('{"type":"module","scripts":{"test":"node tests/run.mjs"}}')
        (self.root / 'tests/first.test.js').write_text("import test from 'node:test';globalThis.order=1;test('first',()=>{});")
        (self.root / 'tests/second.test.js').write_text("import test from 'node:test';test('second',()=>{});")
        self.rows = [{'path': 'tests/first.test.js', 'weight': 1}, {'path': 'tests/second.test.js', 'weight': 1}]
        self.inventory = self.root / 'tests/inventory.json'
        self.inventory.write_text(json.dumps(self.rows))
        self.ledger = self.base / 'private-budget.json'
        self.ledger.write_text(json.dumps({'schema': 1, 'grant': 'fixture-only', 'total': 4,
                                          'external_weight': 0, 'leases': {}}))
        self.reservation = self.base / 'private-wrappers.json'
        self.reservation.write_text(json.dumps({'schema': 1, 'grant': 'fixture-only',
                                                'npm_node_wrappers': 2, 'reserved_memory_mib': 128}))
        self.output = self.base / 'fresh-output'
        self.runtime_binding = self.base / 'private-freeze.json'
        self.bind_python(Path(sys.executable).resolve())
        self.git('init', '-q')
        self.git('config', 'user.email', 'fixture@example.invalid')
        self.git('config', 'user.name', 'Fixture')
        self.commit()

    def git(self, *args):
        subprocess.run(['git', '-C', str(self.root), *args], check=True, capture_output=True)

    def commit(self):
        self.git('add', '.')
        self.git('commit', '--allow-empty', '-qm', 'fixture')

    def args(self):
        return ['--isolated', '--output', str(self.output), '--budget-file', str(self.ledger),
                '--slot-grant', 'fixture-only', '--timeout', '3', '--admission-timeout', '1',
                '--rss-limit-mib', '128', '--workers', '2', '--wrapper-reservation', str(self.reservation),
                '--runtime-binding', str(self.runtime_binding)]

    def bind_python(self, python):
        # Minimal fixture of the tracked workflow freeze's runtime declaration.
        self.runtime_binding.write_text(json.dumps({'schema_version': 1, 'binding': {'runtime': {
            'python_path': str(python), 'python_sha256': hashlib.sha256(python.read_bytes()).hexdigest()}}}))

    def private_python(self):
        # Small real runtime fixture, not a cache/dependency-tree copy. Replacing
        # this private binary never mutates the system executable or its inode.
        python = self.base / 'pinned-python'
        shutil.copyfile(Path(sys.executable).resolve(), python)
        python.chmod(0o755)
        self.bind_python(python)
        return python

    def call(self, args=None, env=None, prefix=None):
        argv = [NODE, str(self.root / 'tests/run.mjs')] if prefix is None else [NODE, '-e', prefix]
        result = subprocess.run(argv + (self.args() if args is None else args), cwd=self.base,
                                env=env, capture_output=True, text=True, timeout=10)
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})
        return result

    def assert_closed(self, result, message=None):
        self.assertNotEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn('FAIL CLOSED', result.stderr)
        if message:
            self.assertIn(message, result.stderr)

    def test_zero_argument_serial_order_without_python_or_linux(self):
        (self.root / 'tests/second.test.js').write_text("if(globalThis.order!==1)throw Error('serial order lost');")
        env = dict(os.environ, PATH=str(self.base / 'absent'))
        # Simulated non-Linux still loads the canonical serial inventory in order.
        script = f"Object.defineProperty(process,'platform',{{value:'win32'}});await import({json.dumps((self.root / 'tests/run.mjs').as_uri())});"
        result = self.call([], env=env, prefix=script)
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_rejects_flags_before_python_launch(self):
        fakebin = self.base / 'bin'
        fakebin.mkdir()
        marker = self.base / 'launched'
        fake = fakebin / 'python3'
        fake.write_text('#!/bin/sh\n: > ' + str(marker) + '\nexit 0\n')
        fake.chmod(0o755)
        self.bind_python(fake)
        env = dict(os.environ, PATH=str(fakebin))
        for suffix in [['--root', '/'], ['--mode', 'serial'], ['--reporter', 'tap'],
                       ['--files', 'first.test.js'], ['--inventory', str(self.inventory)],
                       ['--runtime-binding', str(self.runtime_binding)],
                       ['--workers', '2'], ['--isolated'], ['positional'], ['--output=x']]:
            with self.subTest(suffix=suffix):
                self.assert_closed(self.call(self.args() + suffix, env=env))
                self.assertFalse(marker.exists())
        for key, value in [('workers', '1'), ('workers', '3'), ('timeout', 'Infinity'),
                           ('timeout', 'NaN'), ('admission-timeout', '0'), ('rss-limit-mib', '-1')]:
            args = self.args()
            args[args.index('--' + key) + 1] = value
            self.assert_closed(self.call(args, env=env))
        self.assert_closed(self.call(['--unknown'], env=env))
        self.assert_closed(self.call(self.args()[:-2], env=env))
        self.assertFalse(marker.exists())

    def test_inventory_subset_duplicate_missing_and_nonregular(self):
        for rows in [self.rows[:1], self.rows + self.rows[:1],
                     [{'path': 'tests/missing.test.js', 'weight': 1}], []]:
            self.inventory.write_text(json.dumps(rows))
            self.assert_closed(self.call())
            self.assertFalse(self.output.exists())
        self.inventory.write_text(json.dumps(self.rows))
        p = self.root / self.rows[0]['path']
        p.unlink()
        p.symlink_to(self.root / self.rows[1]['path'])
        self.assert_closed(self.call())

    def test_missing_python_and_unsupported_platform(self):
        binding = json.loads(self.runtime_binding.read_text())
        binding['binding']['runtime']['python_path'] = str(self.base / 'missing-python')
        self.runtime_binding.write_text(json.dumps(binding))
        self.assert_closed(self.call(), 'Pinned Python unavailable')
        script = f"Object.defineProperty(process,'platform',{{value:'win32'}});const {{dispatch}}=await import({json.dumps((self.root / 'tools/test-runner/npm-isolated.mjs').as_uri())});process.exitCode=await dispatch({json.dumps(self.args())});"
        self.assert_closed(self.call([], prefix=script), 'requires Linux')

    def test_wrapper_reservation_fresh_output_and_ambient_context(self):
        for row in [{'schema': 1, 'grant': 'wrong', 'npm_node_wrappers': 2, 'reserved_memory_mib': 128},
                    {'schema': 1, 'grant': 'fixture-only', 'npm_node_wrappers': 1, 'reserved_memory_mib': 128},
                    {'schema': 1, 'grant': 'fixture-only', 'npm_node_wrappers': 2, 'reserved_memory_mib': 0}]:
            self.reservation.write_text(json.dumps(row))
            self.assert_closed(self.call(), 'reservation')
        self.output.mkdir()
        self.assert_closed(self.call(), 'Fresh output')
        self.output.rmdir()
        self.output.symlink_to(self.base / 'missing-target')
        self.assert_closed(self.call(), 'Fresh output')
        self.output.unlink()
        self.assert_closed(self.call(env=dict(os.environ, NODE_OPTIONS='--no-warnings')), 'Ambient')

    def test_actual_tiny_npm_opt_in_and_root_pinning(self):
        # Conservative fixture weights keep npm + harness below 256 MiB even
        # during startup; the production worker policy remains exactly two.
        self.rows[1]['weight'] = 3
        self.inventory.write_text(json.dumps(self.rows))
        self.commit()
        result = subprocess.run(['npm', '--prefix', str(self.root), 'test', '--', *self.args()],
                                cwd=self.base, capture_output=True, text=True, timeout=10)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        report = json.loads((self.output / 'report.json').read_text())
        proof = json.loads((self.output / 'npm-verification.json').read_text())
        self.assertEqual(report['root'], str(self.root))
        self.assertEqual(report['budget']['total'], 4)
        self.assertEqual(report['budget']['workers'], 2)
        self.assertEqual(report['case_count'], 2)
        self.assertEqual(proof['passive_outer_node_wrappers'], 2)
        expected = json.loads(self.runtime_binding.read_text())['binding']['runtime']
        self.assertEqual(report['runtime']['python'], expected['python_path'])
        self.assertEqual(report['runtime']['python_sha256'], expected['python_sha256'])
        self.assertEqual(proof['pinned_python']['path'], expected['python_path'])
        self.assertEqual(proof['pinned_python']['sha256'], expected['python_sha256'])
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})

    def test_path_shadow_is_never_selected_and_wrong_declared_bytes_fail(self):
        fakebin = self.base / 'shadow-bin'
        fakebin.mkdir()
        marker = self.base / 'shadow-launched'
        fake = fakebin / 'python3'
        # This forwarding shim would let both old PATH launches produce valid
        # reports with the real Python identity, despite running undeclared code.
        fake.write_text(f'#!/bin/sh\n: > {marker}\nexec {Path(sys.executable).resolve()} "$@"\n')
        fake.chmod(0o755)
        env = dict(os.environ, PATH=str(fakebin) + os.pathsep + os.environ['PATH'])
        result = self.call(env=env)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertFalse(marker.exists(), 'Undeclared PATH shim executed')
        binding = json.loads(self.runtime_binding.read_text())
        binding['binding']['runtime']['python_path'] = str(fake)
        # Keep the frozen real interpreter hash: the shim cannot inherit it.
        self.runtime_binding.write_text(json.dumps(binding))
        self.output = self.base / 'shadow-negative'
        self.assert_closed(self.call(env=env), 'Pinned Python SHA-256 mismatch')
        self.assertFalse(marker.exists())
        self.assertFalse(self.output.exists())

    def test_rejects_relative_or_missing_runtime_declaration(self):
        for runtime in [{'python_path': 'python3', 'python_sha256': 'a'*64},
                        {'python_path': str(Path(sys.executable).resolve()), 'python_sha256': 'bad'}, {}]:
            self.runtime_binding.write_text(json.dumps({'schema_version': 1, 'binding': {'runtime': runtime}}))
            self.assert_closed(self.call(), 'Frozen absolute Python path and SHA-256 required')
            self.assertFalse(self.output.exists())

    def test_mutated_runtime_after_coordinator_or_verifier_is_failure(self):
        runner = self.root / 'tools/test-runner/runner.py'
        verifier = self.root / 'tools/test-runner/verify-current.py'
        original_runner, original_verifier = runner.read_text(), verifier.read_text()
        for stage in ['coordinator', 'verifier']:
            with self.subTest(stage=stage):
                python = self.private_python()
                self.output = self.base / ('mutated-' + stage)
                mutate = ("exe=Path(sys.executable); changed=exe.with_name('replacement-python'); "
                          "changed.write_bytes(exe.read_bytes()+b'\\nfixture mutation\\n'); "
                          "changed.chmod(0o755); os.replace(changed,exe)")
                runner.write_text(original_runner)
                verifier.write_text(original_verifier)
                if stage == 'coordinator':
                    self.fake_main('code=main(); ' + mutate + '; sys.exit(code)')
                else:
                    # Mutate after successful verifier work, before its exit 0;
                    # only the dispatcher's final rehash catches this boundary.
                    verifier.write_text(original_verifier + '\n' + mutate + '\n')
                    self.commit()
                self.assert_closed(self.call(), 'Pinned Python SHA-256 mismatch')
                self.assertEqual(json.loads((self.output / 'report.json').read_text())['status'], 'passed')
                self.assertNotEqual(hashlib.sha256(python.read_bytes()).hexdigest(),
                                    json.loads(self.runtime_binding.read_text())['binding']['runtime']['python_sha256'])
                if stage == 'coordinator':
                    self.assertFalse((self.output / 'npm-verification.json').exists())

    def test_mutated_runtime_binding_is_failure(self):
        self.fake_main("code=main(); Path(" + repr(str(self.runtime_binding)) + ").write_text('{}'); sys.exit(code)")
        self.assert_closed(self.call(), 'Frozen runtime binding changed')
        self.assertFalse((self.output / 'npm-verification.json').exists())

    def fake_main(self, code):
        runner = self.root / 'tools/test-runner/runner.py'
        original = runner.read_text()
        runner.write_text(original.replace("sys.exit(main())", code))
        self.commit()

    def test_exit_zero_without_report_is_failure(self):
        self.fake_main('sys.exit(0)')
        self.assert_closed(self.call(), 'Missing/nonregular')
        self.assertFalse((self.output / 'npm-verification.json').exists())

    def test_strict_verification_rejects_forged_and_truncated_reports(self):
        # Real runner first produces fully valid events/log hashes. Mutate only
        # the claimed evidence, then exit zero to exercise the outer verifier.
        runner = self.root / 'tools/test-runner/runner.py'
        original = runner.read_text()
        mutations = [("report['source']['head']='wrong'", 'source mismatch'),
                     ("report['root']='/'", 'Wrong source root'),
                     ("report['runtime']['node_sha256']='wrong'", 'Wrong current runtime'),
                     ("report['inventory']=report['inventory'][:1]", 'Missing/duplicate job file'),
                     ("report['cases']=report['cases'][:1]", 'Changed aggregate cases'),
                     ("report['jobs'][0]['exit']=9", 'Failed/incomplete job'),
                     ("report['started_unix']=0", 'Stale/future'),
                     ("report['tools']['events.mjs']='wrong'", 'Wrong current tools'),
                     ("(out/'0.events.jsonl').write_text('truncated')", 'Changed events'),
                     ("(out/'0.events.jsonl').write_text('truncated');report['jobs'][0]['events_sha256']=digest(out/'0.events.jsonl')", 'Truncated report'),
                     ("(out/'report.json').write_text('{')", 'Truncated report JSON')]
        for n, (mutation, error) in enumerate(mutations):
            with self.subTest(mutation=mutation):
                self.output = self.base / f'corrupt-{n}'
                tail = "\n    code=main()\n    if code: sys.exit(code)\n    out=Path(sys.argv[sys.argv.index('--output')+1])\n    report=json.loads((out/'report.json').read_text())\n    "
                tail += mutation + '\n'
                if not mutation.startswith("(out/'report.json')"):
                    tail += "    write_json(out/'report.json',report)\n"
                runner.write_text(original.replace('sys.exit(main())', tail))
                self.commit()
                self.assert_closed(self.call(), error)
                self.assertFalse((self.output / 'npm-verification.json').exists())

    def test_real_child_failure(self):
        (self.root / self.rows[0]['path']).write_text("throw Error('fixture failure');")
        self.commit()
        self.assert_closed(self.call(), 'Coordinator failed')
        self.assertEqual(json.loads((self.output / 'report.json').read_text())['status'], 'failed')

    def test_owned_sleeping_grandchild_cleanup_timeout_and_signals(self):
        for action in ['timeout', signal.SIGINT, signal.SIGTERM]:
            with self.subTest(action=action):
                self.output = self.base / ('cleanup-' + str(action))
                marker = self.base / ('child-' + str(action))
                testfile = self.root / self.rows[0]['path']
                testfile.write_text("import {spawn} from 'node:child_process';\nimport {writeFileSync} from 'node:fs';\n"
                    f"const child=spawn('/bin/sleep',['30']);writeFileSync({json.dumps(str(marker))},String(child.pid));\n"
                    "setInterval(()=>{},1000);\n")
                self.rows[0]['weight'] = 2
                self.inventory.write_text(json.dumps(self.rows))
                self.commit()
                sentinel = subprocess.Popen(['/bin/sleep', '30'])
                proc = subprocess.Popen([NODE, str(self.root / 'tests/run.mjs'), *self.args()],
                                        cwd=self.base, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                        text=True, start_new_session=True)
                try:
                    deadline = time.monotonic() + 5
                    while not marker.exists() and proc.poll() is None:
                        self.assertLess(time.monotonic(), deadline)
                        time.sleep(.01)
                    self.assertTrue(marker.exists())
                    # PID is used solely to observe this fixture's child; never signal it.
                    pid = int(marker.read_text())
                    if action != 'timeout':
                        # Terminal-style group signal, then a repeated interrupt:
                        # coordinator must receive only one forwarded signal.
                        self.assertIsNone(proc.poll())
                        os.killpg(proc.pid, action)  # this live Popen-owned session only
                        proc.send_signal(action)
                    stdout, stderr = proc.communicate(timeout=6)
                    self.assertNotEqual(proc.returncode, 0, stdout + stderr)
                    self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})
                    self.assertIsNone(sentinel.poll(), 'Unrelated sentinel was disturbed')
                    deadline = time.monotonic() + 1
                    while Path(f'/proc/{pid}/status').exists():
                        status = Path(f'/proc/{pid}/status').read_text()
                        if '\nState:\tZ' in status:  # dead, awaiting host init reaping
                            break
                        self.assertLess(time.monotonic(), deadline, 'Owned grandchild still alive')
                        time.sleep(.01)
                    self.assertFalse((self.output / 'npm-verification.json').exists())
                    self.assertEqual(json.loads((self.output / 'report.json').read_text())['status'], 'failed')
                finally:
                    if proc.poll() is None:
                        proc.terminate()
                    proc.communicate(timeout=5)
                    sentinel.terminate()
                    sentinel.wait(timeout=2)


if __name__ == '__main__':
    unittest.main()
