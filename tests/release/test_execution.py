"""Offline execution/provenance regressions; no tag, network or release mutation."""
from copy import deepcopy
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
from test_release import Fixture, FakeGitHub, COMMIT, OTHER, VERSION, JAVA
import execution
import prepare
import publish


class ProvenanceTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.fixture = Fixture(Path(self.tmp.name))

    def change(self, artifact, change):
        path = self.fixture.inputs / artifact / 'artifact-manifest.json'
        data = json.loads(path.read_text()); change(data)
        path.write_bytes(prepare.json_bytes(data))

    def environment(self, value):
        for folder in self.fixture.inputs.iterdir():
            def change(m):
                m['execution'].update(environment=value, runId=None if value == 'local' else '789',
                                      runAttempt=None if value == 'local' else '2')
            self.change(folder.name, change)

    def test_each_environment_has_truthful_platform_notes(self):
        for env, label in [('hosted', 'GitHub Actions hosted'), ('self-hosted', 'GitHub Actions self-hosted'), ('local', 'local')]:
            with self.subTest(env=env):
                self.environment(env)
                self.fixture.output = Path(self.tmp.name) / env
                self.fixture.prepare()
                client = FakeGitHub()
                self.assertEqual(publish.publish(client, self.fixture.output), 'published')
                body = client.record['body']
                self.assertIn('java: Linux, ' + label, body)
                self.assertIn('java: Darwin, ' + label, body)
                if env == 'local': self.assertNotIn('GitHub Actions', body)

    def test_absent_failed_or_contradictory_receipt_blocks_assembly(self):
        mutations = [lambda m: m.pop('execution'),
                     lambda m: m['execution'].update(os='Linux'),
                     lambda m: m['execution'].update(environment='hosted', runId=None),
                     lambda m: m['execution'].update(environment='local'),
                     lambda m: m['execution'].update(environment='imaginary'),
                     lambda m: m['execution'].update(commit=OTHER),
                     lambda m: m['execution']['checks'][0].update(exit=1),
                     lambda m: m['execution']['checks'][0].update(argv=['true']),
                     lambda m: m['execution']['checks'].clear(),
                     lambda m: m['execution']['checks'][0].update(sha256='0' * 64)]
        path = self.fixture.inputs / 'java-macos-latest/artifact-manifest.json'
        original = path.read_bytes()
        for mutation in mutations:
            with self.subTest(mutation=mutation):
                path.write_bytes(original); self.change('java-macos-latest', mutation)
                with self.assertRaises(ValueError): self.fixture.prepare()
                self.assertFalse(self.fixture.output.exists())

    def test_log_corruption_is_not_execution_proof(self):
        (self.fixture.inputs / 'java-macos-latest/verification/0.log').write_bytes(b'changed')
        with self.assertRaisesRegex(ValueError, 'Corrupt artifact'): self.fixture.prepare()

    def rewrite_provenance(self, output, mutate):
        path = output / 'release-provenance.json'
        p = json.loads(path.read_text()); mutate(p); path.write_bytes(prepare.json_bytes(p))
        files = {f.name: f.read_bytes() for f in output.iterdir()}
        (output / 'SHA256SUMS.txt').write_text(''.join(h + '  ' + n + '\n' for n, h in sorted(publish.sums_for(files).items())))

    def test_publisher_rejects_claims_before_any_remote_call(self):
        self.fixture.prepare()
        original = (self.fixture.output / 'release-provenance.json').read_bytes()
        for mutation in [lambda p: p.update(schema=1), lambda p: p.update(tag='v0.0.1'),
                         lambda p: p.update(commit=OTHER), lambda p: p['verifiedBuilds'].pop(),
                         lambda p: p['verifiedBuilds'][2]['execution'].update(os='Linux'),
                         lambda p: p['verifiedBuilds'][2]['execution']['checks'][0].update(exit=1)]:
            with self.subTest(mutation=mutation):
                (self.fixture.output / 'release-provenance.json').write_bytes(original)
                self.rewrite_provenance(self.fixture.output, mutation)
                client = FakeGitHub()
                with patch.object(client, 'tag_commit', side_effect=AssertionError('network contacted')):
                    with self.assertRaises(ValueError): publish.publish(client, self.fixture.output)
                self.assertEqual(client.writes, [])

    def test_interrupted_draft_retry_updates_notes_to_actual_new_receipts(self):
        self.fixture.prepare(); client = FakeGitHub()
        client.fail_upload = 'release-provenance.json'
        with self.assertRaises(RuntimeError): publish.publish(client, self.fixture.output)
        self.assertTrue(client.record['draft'])
        self.environment('local'); self.fixture.output = Path(self.tmp.name) / 'local-retry'
        self.fixture.prepare(); client.fail_upload = None
        self.assertEqual(publish.publish(client, self.fixture.output), 'published')
        self.assertIn('java: Darwin, local', client.record['body'])
        self.assertNotIn('GitHub Actions', client.record['body'])

    def test_mixed_environment_receipts_remain_separate(self):
        self.change('bedrock-import', lambda m: m['execution'].update(environment='local', runId=None, runAttempt=None))
        self.change('java-macos-latest', lambda m: m['execution'].update(environment='self-hosted'))
        self.fixture.prepare(); client = FakeGitHub(); publish.publish(client, self.fixture.output)
        for text in ['bedrock: Linux, local', 'java: Linux, GitHub Actions hosted',
                     'java: Darwin, GitHub Actions self-hosted', 'guide: Linux, GitHub Actions hosted']:
            self.assertIn(text, client.record['body'])

    def test_receipt_schema_inventory_matches_runtime_contract(self):
        schema = json.loads((Path(execution.__file__).with_name('execution.schema.json')).read_text())
        manifest = json.loads((self.fixture.inputs / 'bedrock-import/artifact-manifest.json').read_text())
        receipt = manifest['execution']
        self.assertEqual(set(schema['required']), set(receipt))
        self.assertEqual(set(schema['properties']['kind']['enum']), set(execution.GATES))
        self.assertEqual(set(schema['properties']['checks']['items']['required']), set(receipt['checks'][0]))

    def test_public_retry_keeps_original_environment_and_rejects_corrupt_receipt(self):
        self.fixture.prepare(); client = FakeGitHub(); publish.publish(client, self.fixture.output)
        original_body = client.record['body']; original_data = deepcopy(client.data)
        self.environment('local'); self.fixture.output = Path(self.tmp.name) / 'local'
        self.fixture.prepare(); client.writes.clear()
        self.assertEqual(publish.publish(client, self.fixture.output), 'already-published')
        self.assertEqual(client.data, original_data); self.assertEqual(client.record['body'], original_body)
        self.assertEqual(client.writes, [])
        # Even internally checksummed contradictory public provenance must be preserved and rejected.
        p = json.loads(client.data['release-provenance.json'][1])
        p['verifiedBuilds'][2]['execution']['checks'][0]['exit'] = 1
        ident, _ = client.data['release-provenance.json']
        client.data['release-provenance.json'] = ident, prepare.json_bytes(p)
        hashes = publish.sums_for({n: row[1] for n, row in client.data.items()})
        ident, _ = client.data['SHA256SUMS.txt']
        client.data['SHA256SUMS.txt'] = ident, ''.join(h + '  ' + n + '\n' for n, h in sorted(hashes.items())).encode()
        with self.assertRaisesRegex(ValueError, 'gate failed'): publish.publish(client, self.fixture.output)
        self.assertEqual(client.writes, [])


class RunnerTests(unittest.TestCase):
    def test_observes_os_and_actions_runner_instead_of_caller_label(self):
        for mode, expected in [('github-hosted', 'hosted'), ('self-hosted', 'self-hosted')]:
            env = {'GITHUB_ACTIONS': 'true', 'RUNNER_ENVIRONMENT': mode, 'RUNNER_OS': 'macOS',
                   'GITHUB_RUN_ID': '123', 'GITHUB_RUN_ATTEMPT': '2'}
            with patch.dict(os.environ, env, clear=True), patch.object(execution.platform, 'system', return_value='Darwin'):
                self.assertEqual(execution.observe()['environment'], expected)
                self.assertEqual(execution.observe()['os'], 'Darwin')
            env['RUNNER_OS'] = 'Linux'
            with patch.dict(os.environ, env, clear=True), patch.object(execution.platform, 'system', return_value='Darwin'):
                with self.assertRaisesRegex(ValueError, 'contradicts'): execution.observe()
        with patch.dict(os.environ, {}, clear=True), patch.object(execution.platform, 'system', return_value='Linux'):
            self.assertEqual(execution.observe()['environment'], 'local')
        for env in [{'GITHUB_RUN_ID': '1'}, {'GITHUB_ACTIONS': 'true'}, {'RUNNER_ENVIRONMENT': 'self-hosted'}]:
            with patch.dict(os.environ, env, clear=True):
                with self.assertRaises(ValueError): execution.observe()

    def test_runner_executes_fixed_gates_and_failure_never_captures(self):
        for code in (0, 1):
            with self.subTest(code=code), tempfile.TemporaryDirectory() as tmp:
                output = Path(tmp) / 'java'
                def run(argv, **kwargs):
                    kwargs['stdout'].write(b'fixture actual command output')
                    return subprocess.CompletedProcess(argv, code)
                def capture(root, kind, host, target):
                    target.mkdir(); (target / 'fixture.jar').write_bytes(b'fixture')
                with patch.object(execution, 'seal_inputs', return_value=set()), \
                     patch.object(execution, 'git', side_effect=lambda root, *args: COMMIT if args[0] == 'rev-parse' else ''), \
                     patch.object(execution, 'source_metadata', return_value={'version': VERSION, 'javaVersion': JAVA}), \
                     patch.object(execution, 'observe', return_value={'environment': 'local', 'os': 'Linux', 'runId': None, 'runAttempt': None}), \
                     patch.object(execution.platform, 'system', return_value='Linux'), \
                     patch.object(execution.subprocess, 'run', side_effect=run) as runner, \
                     patch.object(execution, 'capture', side_effect=capture) as captured:
                    if code:
                        with self.assertRaisesRegex(ValueError, 'gate failed'): execution.verify(Path(tmp), 'java', 'ubuntu-latest', output)
                        captured.assert_not_called(); self.assertFalse(output.exists())
                    else:
                        execution.verify(Path(tmp), 'java', 'ubuntu-latest', output)
                        manifest = json.loads((output / 'artifact-manifest.json').read_text())
                        execution.validate_execution(manifest, 'java', 'ubuntu-latest')
                        self.assertEqual([c.args[0] for c in runner.call_args_list], execution.GATES['java'])
                        self.assertEqual((output / 'verification/0.log').read_bytes(), b'fixture actual command output')

    def test_linux_cannot_produce_mac_evidence(self):
        with patch.object(execution.platform, 'system', return_value='Linux'), tempfile.TemporaryDirectory() as tmp:
            with self.assertRaisesRegex(ValueError, 'contradicts'):
                execution.verify(Path(tmp), 'java', 'macos-latest', Path(tmp) / 'mac')
