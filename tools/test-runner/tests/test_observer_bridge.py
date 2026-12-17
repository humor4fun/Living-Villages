"""One tiny actual Node bridge composition; never the repository game suite.

Run separately from Python-only fixtures: Node needs V8 virtual reservations.
768 MiB is the authorized host allocation, observed by scoped RSS sampling,
not a kernel-enforced aggregate memory sandbox.
"""
import errno
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import time
import unittest
from unittest.mock import patch

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE))
import observe as observer
import runner
import test_npm_bridge as bridge


class ActualBridgeObserverTests(unittest.TestCase):
    def test_actual_node_relay_observer_error_and_term(self):
        # Reuse the existing tiny-repository/inventory/ledger/runtime helpers;
        # importing the module (not its TestCase) avoids collecting its full suite.
        fixture = bridge.NpmBridgeTests(methodName='runTest')
        fixture.setUp()
        self.addCleanup(fixture.doCleanups)
        node = str(Path(bridge.NODE).resolve())
        python = str(Path(sys.executable).resolve())
        sentinel = subprocess.Popen(['/bin/sleep', '15'])
        def close_sentinel():
            if sentinel.poll() is None:
                sentinel.terminate()
            sentinel.wait(timeout=2)
        self.addCleanup(close_sentinel)
        for action in ('observer-error', 'TERM'):
            with self.subTest(action=action):
                fixture.output = fixture.base / ('npm-' + action)
                marker = fixture.base / ('worker-' + action + '.json')
                # Bounded self-expiring worker AND grandchild, even if relay fails.
                (fixture.root / fixture.rows[0]['path']).write_text(
                    "import {spawn} from 'node:child_process';\n"
                    "import {writeFileSync} from 'node:fs';\n"
                    "const child=spawn('/bin/sleep',['4']);\n"
                    f"writeFileSync({json.dumps(str(marker))},JSON.stringify({{worker:process.pid,child:child.pid}}));\n"
                    "setTimeout(()=>process.exit(9),4000);\n")
                fixture.rows[0]['weight'] = 2
                fixture.inventory.write_text(json.dumps(fixture.rows))
                fixture.commit()
                output = fixture.base / ('observer-' + action)
                triggered = False
                peak_command_rss = 0
                witnessed = {}
                launched = []
                real_popen = subprocess.Popen
                def launch(*args, **kwargs):
                    proc = real_popen(*args, **kwargs)
                    launched.append(proc)
                    return proc
                def sample(pid):
                    nonlocal triggered, peak_command_rss
                    # Read only this fixture invocation's subtree, including the
                    # Python driver and sentinel; never global process discovery.
                    command_scope = runner.process_tree(os.getpid())
                    peak_command_rss = max(peak_command_rss, sum(command_scope.values()))
                    if sum(command_scope.values()) > 768 * 1024:
                        raise RuntimeError('fixture command sampled RSS exceeded host allocation')
                    scoped = runner.process_tree(pid)
                    for current in scoped:
                        value = observer.identity(current)
                        if value:
                            witnessed[current] = value[0]
                    if marker.exists() and not triggered:
                        self.assertTrue(json.loads(fixture.ledger.read_text())['leases'])
                        triggered = True
                        if action == 'observer-error':
                            raise PermissionError(errno.EACCES, 'actual bridge observer injection')
                        os.kill(os.getpid(), signal.SIGTERM)  # this test's observer handler
                    return scoped
                bindings = {str(path): runner.digest(path) for path in [Path(node), Path(python),
                    fixture.runtime_binding, fixture.reservation,
                    fixture.root / 'tools/test-runner/npm-isolated.mjs',
                    fixture.root / 'tools/test-runner/runner.py',
                    fixture.root / 'tools/test-runner/events.mjs',
                    fixture.root / 'tools/test-runner/verify-current.py']}
                with patch.object(subprocess, 'Popen', launch):
                    result = observer.observe(
                        [node, str(fixture.root / 'tests/run.mjs'), *fixture.args()],
                        str(fixture.root), str(output), bindings=bindings, node=node,
                        timeout=6, cleanup_timeout=3, rss_limit_mib=512,
                        per_stream_limit_bytes=1048576, total_limit_bytes=2097152,
                        sample=sample)
                self.assertTrue(triggered, (output / 'stderr.log').read_text())
                self.assertEqual(result['status'], 'failed')
                self.assertNotEqual(result['exit_code'], 0)
                self.assertTrue(result['cleanup_complete'])
                self.assertTrue(result['captured_eof'])
                self.assertEqual(result['residual_witnessed_descendants'], [])
                self.assertEqual(len(launched), 1)
                self.assertIsNotNone(launched[0].returncode)
                self.assertTrue(launched[0].stdout.closed)
                self.assertTrue(launched[0].stderr.closed)
                if action == 'observer-error':
                    self.assertFalse(result['sampling_complete'])
                    self.assertTrue(any('actual bridge observer injection' in e for e in result['errors']))
                else:
                    self.assertIn('SIGTERM', result['errors'])
                self.assertEqual(json.loads(fixture.ledger.read_text())['leases'], {})
                admission = json.loads((fixture.output / 'npm-admission.json').read_text())
                self.assertEqual(admission['interrupted'], 'SIGTERM')
                self.assertFalse(admission['coordinator_exit_zero'])
                self.assertEqual(json.loads((fixture.output / 'report.json').read_text())['status'], 'failed')
                self.assertFalse((fixture.output / 'npm-verification.json').exists())
                marked = json.loads(marker.read_text())
                for name, current in marked.items():
                    value = observer.identity(current)
                    self.assertTrue(value is None or value[1] == 'Z', name + ' still live')
                # All witnessed same-identity descendants are gone or dead;
                # these identities authorize observations only, never signalling.
                for current, stamp in witnessed.items():
                    value = observer.identity(current)
                    self.assertFalse(value and value[0] == stamp and value[1] != 'Z')
                self.assertIsNone(sentinel.poll())
                receipt_hash = runner.digest(output / 'receipt.json')
                hashes = {name: runner.digest(output / (name + '.log')) for name in ('stdout', 'stderr')}
                time.sleep(.15)
                for name, digest in hashes.items():
                    self.assertEqual(digest, result['logs'][name]['sha256'])
                    self.assertEqual(digest, runner.digest(output / (name + '.log')))
                self.assertEqual(json.loads((output / 'receipt.json').read_text()), result)
                self.assertEqual(receipt_hash, runner.digest(output / 'receipt.json'))
                self.assertGreater(peak_command_rss, result['peak_tree_rss_kib'])
                self.assertLess(peak_command_rss, 768 * 1024)
                print('ACTUAL BRIDGE MEASUREMENTS ' + json.dumps(dict(
                    action=action, fixture_command_peak_rss_kib=peak_command_rss,
                    fixture_command_scope='Python unittest driver plus descendant subtree and sentinel, sampled in observer callback',
                    fixture_command_coverage='Callback samples stop on observer exception; cleanup after injection is outside this peak',
                    observer_peak_tree_rss_kib=result['peak_tree_rss_kib'],
                    observer_scope='Launched Node dispatcher and descendants; excludes Python driver and sentinel',
                    host_allocation_mib=768, memory_enforcement='sampled only; no aggregate OS enforcement',
                    samples=result['samples']), sort_keys=True), flush=True)


if __name__ == '__main__':
    unittest.main()
