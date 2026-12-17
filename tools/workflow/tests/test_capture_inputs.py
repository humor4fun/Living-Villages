"""Hermetic explicit closure fixtures; no host inventories or runtime launches."""
import copy
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).parents[1]))
import capture_inputs as c


class CaptureTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.final = self.root / 'payload'
        self.final.write_bytes(b'fixture bytes\x00\xff')
        self.middle = self.root / 'middle'
        self.middle.symlink_to('payload')
        self.alias = self.root / 'alias'
        self.alias.symlink_to('middle')
        self.selected = [str(self.alias)]

    def test_multihop_metadata_stable_shared_and_repeated_aliases(self):
        other = self.root / 'other'
        other.symlink_to('middle')
        selected = self.selected + [str(other), str(self.alias), str(self.final)]
        manifest, metadata = c.capture(selected)
        self.assertEqual(c.capture(list(reversed(selected))), (manifest, metadata))
        self.assertEqual(manifest['files'], sorted(map(str, [self.alias, self.middle, self.final, other])))
        self.assertEqual(len(metadata), 4)
        self.assertEqual(c.verifier.verify(manifest), 4)
        for row in metadata:
            self.assertEqual(row['real_path'], str(self.final))
            self.assertEqual(row['mode'], Path(row['path']).lstat().st_mode & 0o7777)
        rows = c.verifier.rows_by_path(manifest['inventory'])
        self.assertEqual(rows[str(self.alias)]['target'], 'middle')
        self.assertEqual(rows[str(self.final)]['sha256'], c.verifier.digest(self.final.read_bytes()))

    def test_relative_selected_and_parent_relative_target(self):
        nested = self.root / 'nested'
        nested.mkdir()
        alias = nested / 'relative'
        alias.symlink_to('../alias')
        previous = Path.cwd()
        os.chdir(self.root)
        try:
            manifest, metadata = c.capture(['nested/relative'])
            self.assertEqual(manifest['files'], ['alias', 'middle', 'nested/relative', 'payload'])
            self.assertTrue(all(row['real_path'] == str(self.final) for row in metadata))
            self.assertEqual(c.verifier.verify(manifest), 4)
        finally:
            os.chdir(previous)

    def test_missing_intermediate_even_with_valid_final_hash(self):
        manifest, metadata = c.capture(self.selected)
        broken = copy.deepcopy(manifest)
        broken['inventory'] = [r for r in broken['inventory'] if r['path'] != str(self.middle)]
        # Existing verifier catches omitted rows when the selector remains.
        with self.assertRaises(ValueError):
            c.verifier.verify(broken)
        broken['files'].remove(str(self.middle))
        # Historical verifier intentionally audits only declared paths.
        c.verifier.verify(broken)
        with self.assertRaisesRegex(ValueError, 'incomplete'):
            c.validate(self.selected, broken, [r for r in metadata if r['path'] != str(self.middle)])

    def test_cycle_dangling_unsupported_parent_and_excessive(self):
        self.middle.unlink()
        self.middle.symlink_to('alias')
        with self.assertRaisesRegex(ValueError, 'cycle'):
            c.capture(self.selected)
        self.middle.unlink()
        with self.assertRaises(OSError):
            c.capture(self.selected)
        with self.assertRaisesRegex(ValueError, 'unsupported'):
            c.capture([str(self.root)])
        fifo = self.root / 'fifo'
        os.mkfifo(fifo)
        with self.assertRaisesRegex(ValueError, 'unsupported'):
            c.capture([str(fifo)])
        parent = self.root / 'parent'
        parent.symlink_to(self.root, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, 'ancestor'):
            c.capture([str(parent / 'payload')])
        self.middle.symlink_to('parent/../payload')
        with self.assertRaisesRegex(ValueError, 'ancestor'):
            c.capture(self.selected)
        self.middle.unlink()
        self.middle.symlink_to('payload')
        with patch.object(c, 'MAX_HOPS', 1):
            with self.assertRaisesRegex(ValueError, 'excessive'):
                c.capture(self.selected)

    def test_dangling_relative_dotdot_is_not_normalized_away(self):
        self.alias.unlink()
        self.alias.symlink_to('missing/../payload')
        with self.assertRaises(OSError):
            c.capture(self.selected)
        self.alias.unlink()
        self.alias.symlink_to('payload/../payload')
        with self.assertRaises(OSError):
            c.capture(self.selected)

    def test_malformed_declarations_and_metadata(self):
        for selected in ([], {}, 'payload', [None], ['x/../payload'], ['a\\b'], ['./payload']):
            with self.subTest(selected=selected), self.assertRaises((ValueError, TypeError)):
                c.capture(selected)
        manifest, metadata = c.capture(self.selected)
        for field, value in [('mode', 0), ('real_path', 'wrong'), ('target', 'wrong')]:
            changed = copy.deepcopy(metadata)
            changed[0][field] = value
            with self.assertRaises(ValueError):
                c.validate(self.selected, manifest, changed)
        manifest['inventory'].append(manifest['inventory'][0])
        with self.assertRaises(ValueError):
            c.validate(self.selected, manifest, metadata)

    def test_mutation_during_read_and_between_passes(self):
        original = c.identity
        calls = 0

        def mutate(info):
            nonlocal calls
            calls += 1
            if calls == 2:
                self.final.write_bytes(b'changed during read')
            return original(info)

        with patch.object(c, 'identity', side_effect=mutate):
            with self.assertRaisesRegex(ValueError, 'changed'):
                c.capture([str(self.final)])
        original_snapshot = c.snapshot
        calls = 0

        def swapped(selected):
            nonlocal calls
            result = original_snapshot(selected)
            calls += 1
            if calls == 1:
                self.alias.unlink()
                self.alias.symlink_to('payload')
            return result

        with patch.object(c, 'snapshot', side_effect=swapped):
            with self.assertRaisesRegex(ValueError, 'changed'):
                c.capture(self.selected)

    def test_mode_and_same_byte_replacement_fail_across_passes(self):
        for change in ('mode', 'replacement'):
            with self.subTest(change=change):
                original = c.snapshot
                calls = 0

                def mutate(selected):
                    nonlocal calls
                    result = original(selected)
                    calls += 1
                    if calls == 1:
                        if change == 'mode':
                            self.final.chmod(self.final.stat().st_mode ^ 0o100)
                        else:
                            data = self.final.read_bytes()
                            self.final.unlink()
                            self.final.write_bytes(data)
                    return result

                with patch.object(c, 'snapshot', side_effect=mutate):
                    with self.assertRaisesRegex(ValueError, 'changed'):
                        c.capture(self.selected)

    def test_inconsistent_shared_observation(self):
        original = c.observe
        counts = {}

        def changed(path):
            counts[str(path)] = counts.get(str(path), 0) + 1
            row, stamp = original(path)
            if path == self.final and counts[str(path)] == 2:
                row = dict(row, sha256='0' * 64)
            return row, stamp

        with patch.object(c, 'observe', side_effect=changed):
            with self.assertRaisesRegex(ValueError, 'inconsistent duplicate'):
                c.capture(self.selected + [str(self.final)])

    def test_publication_rejects_direct_output_inputs_before_creation(self):
        for name in ('status.json', 'manifest.json', 'receipt.json', 'nested/input'):
            with self.subTest(name=name):
                output = self.root / 'direct-output'
                with self.assertRaises(OSError):
                    c.publish([str(output / name)], output)
                self.assertFalse(output.exists())

    def test_publication_rejects_outside_alias_to_output_before_creation(self):
        output = self.root / 'alias-output'
        outside = self.root / 'outside'
        outside.symlink_to('alias-output/status.json')
        hop = self.root / 'outside-hop'
        hop.symlink_to('outside')
        for alias in (outside, hop):
            with self.subTest(alias=alias.name):
                with self.assertRaises(OSError):
                    c.publish([str(self.final), str(alias)], output)
                self.assertFalse(output.exists())
                self.assertEqual(os.readlink(outside), 'alias-output/status.json')

    def test_publication_does_not_make_invalid_dotdot_dependency_valid(self):
        output = self.root / 'absent-output'
        outside = self.root / 'outside'
        # Creating output first would make this otherwise dangling link valid.
        outside.symlink_to('absent-output/../payload')
        with self.assertRaises(OSError):
            c.publish([str(outside)], output)
        self.assertFalse(output.exists())
        outside.unlink()
        outside.symlink_to('payload/../payload')
        with self.assertRaises(OSError):
            c.publish([str(outside)], output)
        self.assertFalse(output.exists())

    def test_completed_publications_remain_verifier_valid(self):
        other = self.root / 'other'
        other.symlink_to('middle')
        for index, selected in enumerate(([str(self.final)], self.selected,
                                          [str(other), str(self.alias), str(self.final)])):
            with self.subTest(selected=selected):
                output = self.root / ('valid-' + str(index))
                receipt = c.publish(selected, output)
                self.assertEqual(receipt['status'], 'captured')
                self.assertEqual(json.loads((output / 'status.json').read_bytes())['status'], 'captured')
                manifest = c.verifier.load_bound(output / 'manifest.json', receipt['manifest_sha256'])
                self.assertEqual(c.verifier.verify(manifest), len(manifest['inventory']))
                c.validate(selected, manifest, receipt['metadata'])

    def test_existing_or_racing_output_never_overwritten(self):
        output = self.root / 'existing'
        output.mkdir()
        sentinel = output / 'sentinel'
        sentinel.write_bytes(b'owned elsewhere')
        with patch.object(c, '_capture', side_effect=AssertionError('must refuse first')):
            with self.assertRaises(FileExistsError):
                c.publish(self.selected, output)
        self.assertEqual(list(output.iterdir()), [sentinel])
        self.assertEqual(sentinel.read_bytes(), b'owned elsewhere')
        racing = self.root / 'racing'
        original = c._capture

        def another_publisher(selected):
            result = original(selected)
            racing.mkdir()
            (racing / 'sentinel').write_bytes(b'other publisher')
            return result

        with patch.object(c, '_capture', side_effect=another_publisher):
            with self.assertRaises(FileExistsError):
                c.publish(self.selected, racing)
        self.assertEqual([p.name for p in racing.iterdir()], ['sentinel'])
        self.assertEqual((racing / 'sentinel').read_bytes(), b'other publisher')

    def test_mutation_during_final_publication_cannot_report_success(self):
        output = self.root / 'mutated'
        original = Path.write_bytes

        def mutate(path, data):
            result = original(path, data)
            if path == output / 'status.json' and json.loads(data)['status'] == 'captured':
                self.final.write_bytes(b'changed on publication')
            return result

        with patch.object(Path, 'write_bytes', new=mutate):
            with self.assertRaisesRegex(ValueError, 'changed'):
                c.publish(self.selected, output)
        self.assertEqual(json.loads((output / 'status.json').read_bytes()), {'status': 'failed'})

    def test_publication_ownership_failure_and_cli_verifier(self):
        paths = self.root / 'paths.json'
        paths.write_text(json.dumps(self.selected))
        output = self.root / 'evidence'
        command = [sys.executable, c.__file__, '--paths', str(paths), '--output', str(output)]
        result = subprocess.run(command, capture_output=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        receipt = json.loads((output / 'receipt.json').read_bytes())
        self.assertEqual(json.loads((output / 'status.json').read_bytes())['status'], 'captured')
        manifest = output / 'manifest.json'
        verified = subprocess.run([sys.executable, c.verifier.__file__, '--manifest', str(manifest),
                                   '--manifest-sha256', receipt['manifest_sha256']], capture_output=True)
        self.assertEqual(verified.returncode, 0, verified.stderr)
        before = {p.name: p.read_bytes() for p in output.iterdir()}
        self.assertNotEqual(subprocess.run(command, capture_output=True).returncode, 0)
        self.assertEqual(before, {p.name: p.read_bytes() for p in output.iterdir()})
        failed = self.root / 'failed'
        self.final.unlink()
        with self.assertRaises(OSError):
            c.publish(self.selected, failed)
        self.assertFalse(failed.exists())  # Invalid inputs never acquire output ownership.
        # A failure after writing manifest bytes remains visibly invalid evidence.
        self.final.write_bytes(b'restored')
        partial = self.root / 'partial'
        with patch.object(c.verifier, 'load_bound', side_effect=ValueError('fixture failure')):
            with self.assertRaises(ValueError):
                c.publish(self.selected, partial)
        self.assertTrue((partial / 'manifest.json').exists())
        self.assertEqual(json.loads((partial / 'status.json').read_bytes()), {'status': 'failed'})
        self.assertFalse((partial / 'receipt.json').exists())


if __name__ == '__main__':
    unittest.main()
