"""Real, tiny Git checkouts expose source inputs that tracked diffs miss."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'tools/release'))
import execution
import source_seal


class SourceSealTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name) / 'source'; self.root.mkdir()
        self.output = self.root / '.build-cache/verified/java'
        self.git('init', '-q')
        self.write('.gitignore', '__pycache__/\n.build-cache/\ndist/\nnode_modules/\njava/build/\n')
        self.write('.gitattributes', 'java/gradlew.bat text eol=crlf\n')
        self.write('java/gradlew.bat', 'fixture wrapper\nsecond line\n')
        self.write('package.json', '{"type":"module","version":"1.2.3"}')
        self.write('tools/guidebook/data.mjs', "export function* illustrationModels(){yield {key:'fixture--new'};yield {key:'fixture--added'};}\n")
        for path in ['packs/living_villages_bp/content.txt', 'guidebook/content.mjs',
                     'guidebook/assets/body.ttf', 'guidebook/assets/display.ttf',
                     'guidebook/assets/FONT-LICENSE.txt', 'guidebook/assets/authored.svg', 'java/licenses/license.txt']:
            self.write(path, 'tracked source\n')
        self.write('guidebook/assets/fixture--new.png', 'old generated fixture\n')
        self.git('add', '.')
        self.git('-c', 'user.name=Offline Fixture', '-c', 'user.email=fixture@example.invalid', 'commit', '-qm', 'fixture')
        self.commit = self.git('rev-parse', 'HEAD')

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], text=True).strip()

    def write(self, path, data):
        target = self.root / path; target.parent.mkdir(parents=True, exist_ok=True); target.write_text(data)

    def verify(self, mutation=None, expected_gates=None):
        if expected_gates is None: expected_gates = len(execution.GATES['java'])
        self.output = self.output.parent / (self.output.name + '-attempt')
        def gate(argv, root, stream):
            stream.write(b'offline fixture gate output\n')
            if mutation: mutation()
            return subprocess.CompletedProcess(argv, 0)
        def capture(root, kind, host, output):
            output.mkdir(parents=True); (output / 'fixture.jar').write_bytes(b'fixture, not a real package')
        # Source observations, Git and canonical model inventory are all REAL.
        # Only execution/artifact work and unrelated version metadata are mocked.
        with patch.object(execution, 'source_metadata', return_value={'version': '1.2.3', 'javaVersion': 'preview'}), \
             patch.object(execution, 'observe', return_value={'environment': 'local', 'os': 'Linux', 'runId': None, 'runAttempt': None}), \
             patch.object(execution.platform, 'system', return_value='Linux'), \
             patch.object(execution, 'run_gate', side_effect=gate) as gates, \
             patch.object(execution, 'capture', side_effect=capture) as captured:
            try:
                execution.verify(self.root, 'java', 'ubuntu-latest', self.output)
            except ValueError:
                self.assertEqual(gates.call_count, expected_gates)
                captured.assert_not_called()
                self.assertFalse(self.output.exists())
                raise
            self.assertEqual(gates.call_count, len(execution.GATES['java']))
            self.assertEqual(captured.call_count, 1)
        return json.loads((self.output / 'artifact-manifest.json').read_text())

    def test_initial_untracked_pack_and_authored_inputs_fail_before_any_gate(self):
        for path in ['packs/living_villages_bp/extra.txt', 'guidebook/extra.mjs', 'java/licenses/__pycache__/extra.txt']:
            with self.subTest(path=path):
                self.write(path, 'untracked fixture')
                self.assertEqual(self.git('diff', 'HEAD'), '')  # Original seal missed it.
                with self.assertRaisesRegex(ValueError, 'Untracked or ignored source input'):
                    self.verify(expected_gates=0)
                (self.root / path).unlink()

    def test_gate_created_untracked_pack_input_fails_before_capture(self):
        with self.assertRaisesRegex(ValueError, 'Untracked or ignored source input'):
            self.verify(lambda: self.write('packs/living_villages_bp/extra.txt', 'new during gate'))

    def test_ignored_but_packaged_input_is_not_a_cache_allowance(self):
        path = 'packs/living_villages_bp/__pycache__/marker.txt'
        self.write(path, 'ignored, but filesystem packager includes it')
        self.assertEqual(self.git('ls-files', '--others', '--exclude-standard'), '')
        self.assertEqual(self.git('diff', 'HEAD'), '')
        with self.assertRaisesRegex(ValueError, 'Untracked or ignored source input'):
            self.verify(expected_gates=0)

    def test_output_scope_names_inside_packs_are_still_packaged_inputs(self):
        for directory in ['dist', 'node_modules', '.build-cache']:
            path = 'packs/living_villages_bp/' + directory + '/marker.txt'
            with self.subTest(directory=directory):
                self.write(path, 'ignored basename inside actual pack input')
                with self.assertRaisesRegex(ValueError, 'Untracked or ignored source input'):
                    source_seal.seal_inputs(self.root, self.commit)
                (self.root / path).unlink()

    def test_gate_created_ignored_pack_input_fails_before_capture(self):
        with self.assertRaisesRegex(ValueError, 'Untracked or ignored source input'):
            self.verify(lambda: self.write('packs/living_villages_bp/__pycache__/marker.txt', 'created by gate'))

    def test_dirty_fonts_license_and_authored_assets_fail_at_both_endpoints(self):
        for name in ['body.ttf', 'display.ttf', 'FONT-LICENSE.txt', 'authored.svg']:
            path = 'guidebook/assets/' + name
            for when in ['initial', 'gate']:
                with self.subTest(name=name, when=when):
                    (self.root / path).write_text('tracked source\n')
                    change = lambda: self.write(path, 'changed fixture')
                    if when == 'initial': change()
                    with self.assertRaisesRegex(ValueError, 'Source input differs from HEAD'):
                        self.verify(change if when == 'gate' else None, expected_gates=len(execution.GATES['java']) if when == 'gate' else 0)
            (self.root / path).write_text('tracked source\n')

    def test_unchanged_clean_checkout_passes(self):
        receipt = self.verify()
        self.assertEqual(receipt['execution']['commit'], self.commit)

    def test_clean_and_permitted_generated_outputs_caches_remain_allowed(self):
        def generated():
            for path in [*source_seal.GENERATED_GUIDE, 'guidebook/assets/fixture--new.png', 'guidebook/assets/fixture--added.png',
                         'dist/fixture.mcaddon', '.build-cache/qa/evidence.log',
                         'node_modules/fixture/index.js', 'tools/guidebook/node_modules/fixture/index.js',
                         'java/build/generated/fixture.txt', 'java/src/generated/fixture.json',
                         'tools/release/__pycache__/fixture.pyc']:
                self.write(path, 'fixture generated output; no generation was executed')
        generated()
        # Both initial regenerated output and gate-time output changes are permitted.
        receipt = self.verify(generated)
        self.assertEqual(receipt['execution']['commit'], self.commit)
        self.assertEqual(receipt['execution']['checks'][0]['exit'], 0)

    def test_noncanonical_extra_art_and_ignored_guide_inputs_are_rejected(self):
        for path in ['guidebook/assets/extra.png', 'guidebook/assets/__pycache__/marker.txt']:
            with self.subTest(path=path):
                self.write(path, 'not generated by canonical inventory')
                with self.assertRaisesRegex(ValueError, 'Untracked or ignored source input'):
                    source_seal.seal_inputs(self.root, self.commit)
                (self.root / path).unlink()

    def test_dirty_source_detected_despite_assume_unchanged_and_executable_mode(self):
        path = 'packs/living_villages_bp/content.txt'
        self.git('update-index', '--assume-unchanged', path)
        self.write(path, 'dirty despite hidden index flag')
        self.assertEqual(self.git('diff', 'HEAD'), '')
        with self.assertRaisesRegex(ValueError, 'Source input differs from HEAD'):
            source_seal.seal_inputs(self.root, self.commit)
        self.write(path, 'tracked source\n')
        (self.root / path).chmod(0o755)
        with self.assertRaisesRegex(ValueError, 'mode differs'):
            source_seal.seal_inputs(self.root, self.commit)

    def test_only_declared_uniform_checkout_crlf_is_allowed(self):
        path = self.root / 'java/gradlew.bat'
        path.write_bytes(b'fixture wrapper\r\nsecond line\r\n')
        source_seal.seal_inputs(self.root, self.commit)
        for data in [b'fixture wrapper\r\nchanged line\r\n', b'fixture wrapper\r\nsecond line\n']:
            with self.subTest(data=data):
                path.write_bytes(data)
                with self.assertRaisesRegex(ValueError, 'Source input differs from HEAD'):
                    source_seal.seal_inputs(self.root, self.commit)

    def test_source_symlink_is_not_allowed_even_when_bytes_match(self):
        path = self.root / 'guidebook/assets/body.ttf'
        path.unlink(); path.symlink_to('display.ttf')
        with self.assertRaisesRegex(ValueError, 'Source symlink'):
            source_seal.seal_inputs(self.root, self.commit)
