"""Small real Node subprocess fixtures only; never imports the full game suite."""
import importlib.util
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
import tempfile
import time
import unittest

HERE = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('runner', HERE / 'runner.py')
r = importlib.util.module_from_spec(spec)
spec.loader.exec_module(r)


class RunnerTests(unittest.TestCase):
    def setUp(self):
        self.base = Path(tempfile.mkdtemp(prefix='lv-runner-fixture-'))
        self.addCleanup(self.cleanup_fixture)
        self.root = self.base / 'source'
        self.root.mkdir()
        (self.root / 'tests').mkdir()
        (self.root / 'tools/test-runner').mkdir(parents=True)
        shutil.copy(HERE / 'events.mjs', self.root / 'tools/test-runner/events.mjs')
        self.ledger = self.base / 'budget.json'
        self.ledger.write_text(json.dumps({'schema': 1, 'grant': 'fixture', 'total': 4,
                                          'external_weight': 0, 'leases': {}}))
        shutil.copy(HERE.parents[1] / 'tests/run.mjs', self.root / 'tests/run.mjs')
        (self.root / 'package.json').write_text('{"type":"module"}')
        self.git('init', '-q')
        self.git('config', 'user.email', 'fixture@example.invalid')
        self.git('config', 'user.name', 'Fixture')
        self.counter = 0

    def cleanup_fixture(self):
        result = self._outcome.result
        failed = any(test is self or getattr(test, 'test_case', None) is self
                     for test, _ in result.failures + result.errors)
        if failed:
            files = {str(p.relative_to(self.base)): r.digest(p)
                     for p in self.base.rglob('*') if p.is_file() and '.git' not in p.parts}
            (self.base / 'failure-diagnostics.json').write_text(json.dumps(
                {'files_sha256': files, 'last_output': str(getattr(self, 'last_output', ''))}, indent=2) + '\n')
            print('RUNNER FIXTURE DIAGNOSTICS retained at ' + str(self.base))
        else:
            shutil.rmtree(self.base)

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], stderr=subprocess.STDOUT)

    def commit(self):
        self.git('add', '.')
        self.git('commit', '--allow-empty', '-qm', 'fixture')

    def cases(self, *texts, weights=None):
        rows = []
        for n, text in enumerate(texts):
            file = f'tests/fixture-{n}.test.js'
            (self.root / file).write_text("import test from 'node:test';\nimport assert from 'node:assert/strict';\n" + text)
            rows.append({'path': file, 'weight': (weights or [1] * len(texts))[n]})
        (self.root / 'tests/inventory.json').write_text(json.dumps(rows))
        self.commit()

    def run_profile(self, mode='isolated', **options):
        self.counter += 1
        output = self.base / f'evidence-{self.counter}'
        self.last_output = output
        result = r.run(self.root, mode, output, self.ledger, 'fixture', timeout=options.pop('timeout', 3),
                       admission_timeout=.15, **options)
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})
        return output / 'report.json', result

    def test_real_serial_isolated_nested_parity_and_timing(self):
        self.cases("test('parent',async t=>{await t.test('child',()=>assert.equal(2+2,4));});",
                   "test('second',()=>assert.equal('abc'.length,3));")
        serial, a = self.run_profile('serial')
        isolated, b = self.run_profile()
        proof = r.parity(serial, isolated)
        self.assertEqual(proof['case_count'], 3)
        for report in [a, b]:
            self.assertGreater(report['wall_ms'], 0)
            self.assertGreater(report['peak_tree_rss_kib'], 0)
        self.assertLessEqual(b['max_observed_processes'], 3)  # coordinator + 2 workers
        print('FIXTURE MEASUREMENTS ' + json.dumps(proof, sort_keys=True))

    def test_real_suite_and_ancestor_paths(self):
        self.cases("import {describe,it} from 'node:test';describe('suite',()=>it('leaf',()=>assert.ok(true)));")
        serial, a = self.run_profile('serial')
        isolated, _ = self.run_profile()
        self.assertEqual(r.parity(serial, isolated)['case_count'], 2)
        self.assertEqual({tuple(c['path']) for c in a['cases']}, {('suite',), ('suite', 'leaf')})

    def test_canonical_inventory_matches_every_existing_test_file(self):
        root = HERE.parents[1]
        rows = r.inventory(root, root / 'tests/inventory.json')
        self.assertEqual({row['path'] for row in rows},
                         {p.relative_to(root).as_posix() for p in (root / 'tests').glob('*.test.js')})
        # Derive the baseline from the actual upstream serial runner snapshot;
        # no fixed file/case count. New inventory entries must preserve its order.
        upstream = (HERE / 'tests/fixtures/upstream-run.mjs.txt').read_text()
        prior = ['tests/' + name for name in re.findall(
            r"await import\([\"']\./([^\"']+)[\"']\);", upstream)]
        self.assertTrue(prior)
        self.assertEqual(len(prior), len(set(prior)))
        self.assertEqual([row['path'] for row in rows if row['path'] in prior], prior)
        self.assertEqual(next(row['weight'] for row in rows
                              if row['path'] == 'tests/source-check.test.js'), 4)

    def test_real_same_source_missing_case_and_name_mismatch(self):
        self.cases("globalThis.fixtureLoaded=true;test('first',()=>{});",
                   "test('always',()=>{});if(globalThis.fixtureLoaded)test('serial only',()=>{});")
        serial, _ = self.run_profile('serial')
        isolated, _ = self.run_profile()
        with self.assertRaisesRegex(ValueError, 'multiset mismatch'):
            r.parity(serial, isolated)
        self.cases("globalThis.fixtureLoaded=true;test('first',()=>{});",
                   "test(globalThis.fixtureLoaded?'serial name':'isolated name',()=>{});")
        serial, _ = self.run_profile('serial')
        isolated, _ = self.run_profile()
        with self.assertRaisesRegex(ValueError, 'multiset mismatch'):
            r.parity(serial, isolated)

    def test_real_memory_limit(self):
        self.cases("test('ordinary',async()=>await new Promise(r=>setTimeout(r,100)));")
        with self.assertRaisesRegex(ValueError, 'RSS limit exceeded'):
            self.run_profile(rss_limit_mib=1)
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})

    def test_two_real_outer_jobs_share_global_budget(self):
        self.cases("test('first',async()=>await new Promise(r=>setTimeout(r,200)));",
                   "test('second',async()=>await new Promise(r=>setTimeout(r,200)));")
        state = json.loads(self.ledger.read_text())
        state['total'] = 2
        self.ledger.write_text(json.dumps(state))
        children = []
        try:
            for n in range(2):
                output = self.base / f'outer-{n}'
                children.append(subprocess.Popen([os.sys.executable, str(HERE / 'runner.py'), 'run',
                    '--root', str(self.root), '--mode', 'isolated', '--output', str(output),
                    '--budget-file', str(self.ledger), '--slot-grant', 'fixture', '--timeout', '3',
                    '--rss-limit-mib', '512', '--admission-timeout', '3'],
                    stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True))
            observer = r.Budget(self.ledger, 'fixture')
            observed = 0
            deadline = time.monotonic() + 5
            while any(p.poll() is None for p in children):
                self.assertLess(time.monotonic(), deadline)
                with observer.locked() as live:
                    reserved = sum(row['weight'] for row in live['leases'].values())
                    self.assertLessEqual(reserved, 2)
                    observed = max(observed, reserved)
                time.sleep(.005)
            for p in children:
                stdout, stderr = p.communicate()
                self.assertEqual(p.returncode, 0, stdout + stderr)
            self.assertEqual(observed, 2)
        finally:
            for p in children:
                if p.poll() is None:
                    p.terminate()
                p.communicate(timeout=3)

    def test_real_missing_and_duplicate_files(self):
        self.cases("test('one',()=>{});")
        inv = self.root / 'tests/inventory.json'
        rows = json.loads(inv.read_text())
        inv.write_text(json.dumps(rows + rows))
        self.commit()
        with self.assertRaisesRegex(ValueError, 'Duplicate inventory'):
            self.run_profile()
        inv.write_text(json.dumps([{'path': 'tests/missing.mjs', 'weight': 1}]))
        self.commit()
        with self.assertRaisesRegex(ValueError, 'Missing/nonregular'):
            self.run_profile()

    def test_real_child_assertion_failure(self):
        self.cases("test('fails',()=>assert.equal(1,2));")
        with self.assertRaisesRegex(ValueError, 'Child failure'):
            self.run_profile()
        report = json.loads((self.last_output / 'report.json').read_text())
        self.assertEqual(report['status'], 'failed')
        self.assertNotEqual(report['jobs'][0]['exit'], 0)

    def test_real_skip_todo_empty_duplicate_cases(self):
        for text in ["test.skip('skip',()=>{});", "test.todo('todo');", '',
                     "for(let i=0;i<2;i++)test('duplicate',()=>{});"]:
            with self.subTest(text=text):
                self.cases(text)
                with self.assertRaises(ValueError):
                    self.run_profile()

    def test_real_timeout_and_cancellation(self):
        self.cases("test('hang',async()=>{await new Promise(()=>{});});setInterval(()=>{},1000);")
        start = time.monotonic()
        with self.assertRaisesRegex(ValueError, 'timeout'):
            self.run_profile(timeout=.2)
        self.assertLess(time.monotonic() - start, 2)
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})
        self.cases("test('cancel',async()=>{await new Promise(()=>{});});")
        with self.assertRaises(ValueError):
            self.run_profile()

    def test_real_nested_validator_weight_and_exclusive_scheduling(self):
        self.cases("import {spawnSync} from 'node:child_process';\n"
                   "test('nested',()=>{const p=spawnSync(process.execPath,['-e',"
                   "\"setTimeout(()=>{},100)\"]);assert.equal(p.status,0);});",
                   "test('ordinary',async()=>await new Promise(r=>setTimeout(r,100)));", weights=[3, 1])
        _, report = self.run_profile()
        first, second = report['jobs']
        self.assertLessEqual(first['ended_unix'], second['started_unix'])
        self.assertGreaterEqual(report['max_observed_processes'], 3)

    def test_reverse_completion_keeps_exact_aggregate_launch_order(self):
        self.cases("test('slow first',async()=>await new Promise(r=>setTimeout(r,150)));",
                   "test('fast second',()=>assert.equal(1,1));")
        serial, _ = self.run_profile('serial')
        isolated, b = self.run_profile()
        self.assertLess(b['jobs'][1]['ended_unix'], b['jobs'][0]['ended_unix'])
        self.assertEqual(r.parity(serial, isolated)['case_count'], 2)
        self.assertEqual([c['name'] for c in b['cases']], ['slow first', 'fast second'])

    def test_real_four_node_validator_chain_is_exclusive_in_both_modes(self):
        # Match source-check -> tools/check -> guidebook/check -> node --check.
        # Inherit the runner's bounded regular-file logs throughout the chain.
        # Nested synchronous pipe capture is unnecessary for this topology test
        # and can produce EPERM in the execution sandbox, even with status zero.
        # The syntax child's preload waits briefly so the actual four-process
        # overlap can be sampled; the child still performs a real syntax check.
        (self.root / 'tools/guidebook').mkdir()
        (self.root / 'tools/check.mjs').write_text(
            "import {execFileSync} from 'node:child_process';\n"
            "execFileSync(process.execPath,['tools/guidebook/check.mjs'],{stdio:'inherit',timeout:1000});\n")
        (self.root / 'tools/guidebook/check.mjs').write_text(
            "import {execFileSync} from 'node:child_process';\n"
            "execFileSync(process.execPath,['--import','./delay.mjs','--check','template.js'],{stdio:'inherit',timeout:1000});\n")
        (self.root / 'delay.mjs').write_text('await new Promise(r=>setTimeout(r,150));\n')
        (self.root / 'template.js').write_text('const valid = true;\n')
        self.cases("import {spawnSync} from 'node:child_process';\n"
                   "import {appendFileSync} from 'node:fs';\n"
                   "test('chain',()=>{const p=spawnSync(process.execPath,['tools/check.mjs'],"
                   "{stdio:'inherit',timeout:2000});"
                   "appendFileSync(new URL('../../validator-diagnostics.jsonl',import.meta.url),JSON.stringify({"
                   "argv:[process.execPath,'tools/check.mjs'],stdio:'inherit',"
                   "status:p.status,signal:p.signal,error:p.error?{code:p.error.code,message:p.error.message.slice(0,2048)}:null,"
                   "stdout:p.stdout,stderr:p.stderr})+'\\n');"
                   "assert.equal(p.error,undefined);assert.equal(p.signal,null);"
                   "assert.equal(p.status,0,p.stderr?.toString());});",
                   "test('ordinary',()=>assert.equal(1,1));", weights=[4, 1])
        serial, a = self.run_profile('serial')
        isolated, b = self.run_profile()
        self.assertEqual(r.parity(serial, isolated)['case_count'], 2)
        for report in [a, b]:
            first = report['jobs'][0]
            self.assertEqual(first['weight'], 4)
            self.assertEqual(first['max_observed_descendant_processes'], 4)
            self.assertEqual(first['global_admission']['reserved_weight'], 4)
            self.assertEqual(first['global_admission']['total'], 4)
            self.assertEqual(report['max_observed_processes'], 5)  # Python + four Node
        first, second = b['jobs']
        self.assertLessEqual(first['ended_unix'], second['started_unix'])
        print('FOUR NODE FIXTURE MEASUREMENTS ' + json.dumps({
            report['mode']: {'reserved_weight': report['jobs'][0]['weight'],
                'guarded_processes': report['jobs'][0]['max_observed_descendant_processes'],
                'coordinator_and_descendants': report['max_observed_processes'],
                'wall_ms': report['wall_ms'], 'peak_tree_rss_kib': report['peak_tree_rss_kib']}
            for report in [a, b]}, sort_keys=True))
        # With another outer job occupying even one token, the chain cannot start.
        state = json.loads(self.ledger.read_text())
        state['external_weight'] = 1
        self.ledger.write_text(json.dumps(state))
        with self.assertRaisesRegex(ValueError, 'heaviest validator'):
            self.run_profile()
        # Declaring only three is detected by the live descendant count guard.
        state['external_weight'] = 0
        self.ledger.write_text(json.dumps(state))
        inv = self.root / 'tests/inventory.json'
        rows = json.loads(inv.read_text())
        rows[0]['weight'] = 3
        inv.write_text(json.dumps(rows))
        self.commit()
        with self.assertRaisesRegex(ValueError, 'exceeds reserved weight'):
            self.run_profile()
        # Real syntax failure must remain a failed job with bounded raw child
        # diagnostics, not disappear inside JSON.stringify(Error)'s empty fields.
        rows[0]['weight'] = 4
        inv.write_text(json.dumps(rows))
        (self.root / 'template.js').write_text('const invalid = ;\n')
        self.commit()
        with self.assertRaisesRegex(ValueError, 'Child failure: 1'):
            self.run_profile('serial')
        diagnostic = json.loads((self.base / 'validator-diagnostics.jsonl').read_text().splitlines()[-1])
        self.assertEqual(diagnostic['status'], 1)
        self.assertIsNone(diagnostic['error'])
        self.assertIsNone(diagnostic['signal'])
        self.assertEqual(diagnostic['stdio'], 'inherit')
        failed = json.loads((self.last_output / 'report.json').read_text())
        self.assertEqual(failed['status'], 'failed')
        self.assertEqual(failed['jobs'][0]['exit'], 1)
        raw = ''
        for key in ('stdout', 'stderr', 'events'):
            path = self.last_output / failed['jobs'][0][key]
            self.assertEqual(r.digest(path), failed['jobs'][0][key + '_sha256'])
            self.assertLess(path.stat().st_size, 65536)
            raw += path.read_text()
        self.assertIn('SyntaxError', raw)
        self.assertEqual(json.loads(self.ledger.read_text())['leases'], {})

    def test_inventory_and_ledger_never_allow_weight_above_four(self):
        self.cases("test('must not launch',()=>assert.fail('weight five admitted'));", weights=[5])
        with self.assertRaisesRegex(ValueError, 'Invalid weight'):
            r.inventory(self.root, self.root / 'tests/inventory.json')
        p = subprocess.run(['node', 'tests/run.mjs'], cwd=self.root,
                           capture_output=True, text=True, timeout=3)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn('Invalid or duplicate canonical test inventory row', p.stderr)
        state = json.loads(self.ledger.read_text())
        state['total'] = 5
        self.ledger.write_text(json.dumps(state))
        with self.assertRaisesRegex(ValueError, 'TOTAL budget must be 1..4'):
            r.Budget(self.ledger, 'fixture')

    def test_cli_rejects_every_nonfinite_or_nonpositive_float_bound(self):
        self.cases("test('must not launch',()=>assert.fail('invalid bounds admitted'));")
        original_ledger = self.ledger.read_bytes()
        for option in ['--timeout', '--admission-timeout', '--rss-limit-mib']:
            for value in ['inf', '-inf', 'nan', '0', '-1', '1e999']:
                with self.subTest(option=option, value=value):
                    output = self.base / 'invalid-bound-evidence'
                    argv = [os.sys.executable, str(HERE / 'runner.py'), 'run',
                            '--root', str(self.root), '--mode', 'isolated', '--output', str(output),
                            '--budget-file', str(self.ledger), '--slot-grant', 'fixture',
                            '--rss-limit-mib=512', f'{option}={value}']
                    p = subprocess.run(argv, capture_output=True, text=True, timeout=3)
                    self.assertEqual(p.returncode, 2, p.stdout + p.stderr)
                    self.assertIn(f'argument {option}: must be finite and positive', p.stderr)
                    self.assertFalse(output.exists())
                    self.assertEqual(self.ledger.read_bytes(), original_ledger)

    def test_direct_api_rejects_every_nonfinite_or_nonpositive_float_bound(self):
        for option in ['timeout', 'admission_timeout', 'rss_limit_mib']:
            for value in [float('inf'), -float('inf'), float('nan'), 0, -1]:
                with self.subTest(option=option, value=value):
                    output = self.base / 'invalid-api-evidence'
                    with self.assertRaisesRegex(ValueError, 'finite and positive'):
                        r.run(self.root, 'isolated', output, self.ledger, 'fixture', **{option: value})
                    self.assertFalse(output.exists())

    def test_real_undeclared_nested_process_fails_closed(self):
        self.cases("import {spawnSync} from 'node:child_process';\n"
                   "test('unbudgeted',()=>spawnSync(process.execPath,['-e','setTimeout(()=>{},500)']));")
        with self.assertRaisesRegex(ValueError, 'exceeds reserved weight'):
            self.run_profile()

    def test_real_malformed_truncated_missing_reports(self):
        for body in ["export default async function*(){yield 'not json\\n';}",
                     "export default async function*(){yield '{}';}",
                     "export default async function*(){}"]:
            with self.subTest(body=body):
                self.cases("test('one',()=>{});")
                (self.root / 'tools/test-runner/events.mjs').write_text(body)
                self.commit()
                with self.assertRaises((ValueError, FileNotFoundError)):
                    self.run_profile()

    def test_real_exit_before_complete(self):
        self.cases("test('never completed',()=>{process.exit(0);});")
        with self.assertRaises(ValueError):
            self.run_profile()

    def test_report_tamper_and_parity_missing_case(self):
        self.cases("test('one',()=>{});", "test('two',()=>{});")
        serial, _ = self.run_profile('serial')
        isolated, b = self.run_profile()
        b['cases'].pop()
        r.write_json(isolated, b)
        with self.assertRaisesRegex(ValueError, 'Changed aggregate'):
            r.parity(serial, isolated)
        # A raw report modified after execution fails its bound hash.
        (serial.parent / '0.events.jsonl').write_text('{}\n')
        with self.assertRaisesRegex(ValueError, 'Changed events'):
            r.verify_report(serial)

    def test_source_change_and_dirty_source_rejected(self):
        self.cases("import fs from 'node:fs';test('writes source',()=>fs.appendFileSync('tests/fixture-0.test.js','\\n'));")
        with self.assertRaisesRegex(ValueError, 'Source changed'):
            self.run_profile()
        with self.assertRaisesRegex(ValueError, 'committed and clean'):
            self.run_profile()

    def test_shared_budget_across_outer_jobs_and_stale_lease(self):
        a, b = r.Budget(self.ledger, 'fixture'), r.Budget(self.ledger, 'fixture')
        token = a.acquire(3)
        self.assertIsNone(b.acquire(2))
        other = b.acquire(1)
        self.assertIsNotNone(other)
        a.release(token)
        b.release(other)
        self.cases("test('one',()=>{});")
        state = json.loads(self.ledger.read_text())
        state['leases']['stale-owner'] = {'weight': 4, 'owner_pid': 999999999}
        self.ledger.write_text(json.dumps(state))
        with self.assertRaisesRegex(ValueError, 'waiting for global admission'):
            self.run_profile()
        self.assertIn('stale-owner', json.loads(self.ledger.read_text())['leases'])

    def test_impossible_admission_and_unsafe_options(self):
        self.cases("test('one',()=>{});", weights=[3])
        state = json.loads(self.ledger.read_text())
        state['external_weight'] = 2
        self.ledger.write_text(json.dumps(state))
        with self.assertRaisesRegex(ValueError, 'heaviest validator'):
            self.run_profile()
        with self.assertRaisesRegex(ValueError, 'exactly two'):
            self.run_profile(workers=4)


if __name__ == '__main__':
    unittest.main()
