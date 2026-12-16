"""Offline payload verification fixtures; no worker/runtime launches."""
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import warnings
import zipfile

SPEC = importlib.util.spec_from_file_location('verify_inputs', Path(__file__).parents[1] / 'verify_inputs.py')
v = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(v)


class PayloadTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / 'payload'
        self.root.mkdir()
        self.file = self.root / 'runtime'
        self.file.write_bytes(b'original')
        self.manifest = {'version': 1, 'roots': [str(self.root)], 'files': [], 'inventory': [
            {'path': str(self.root), 'kind': 'directory'},
            {'path': str(self.file), 'kind': 'file', 'sha256': v.digest(b'original')}]}

    def fails(self):
        with self.assertRaises((ValueError, OSError)):
            v.verify(self.manifest)

    def test_raw_tamper_missing_extra_empty_directory(self):
        self.assertEqual(v.verify(self.manifest), 2)
        self.file.write_bytes(b'tampered')
        self.fails()
        self.file.unlink()
        self.fails()
        self.file.write_bytes(b'original')
        (self.root / 'unknown.jar').write_bytes(b'unknown')
        self.fails()
        (self.root / 'unknown.jar').unlink()
        (self.root / 'empty').mkdir()
        self.fails()

    def test_symlink_metadata_no_traversal_and_replacement(self):
        link = self.root / 'link'
        link.symlink_to('runtime')
        self.manifest['inventory'].append({'path': str(link), 'kind': 'symlink', 'target': 'runtime'})
        v.verify(self.manifest)
        link.unlink()
        link.symlink_to('missing')
        self.fails()
        self.manifest['inventory'][-1]['target'] = 'missing'
        v.verify(self.manifest)  # Declared dangling link is metadata, not content.
        link.unlink()
        link.write_bytes(b'original')
        self.fails()

    def test_symlink_ancestor_rejected(self):
        alias = Path(self.temp.name) / 'alias'
        alias.symlink_to(self.root, target_is_directory=True)
        self.manifest['roots'] = []
        self.manifest['files'] = [str(alias / 'runtime')]
        self.manifest['inventory'] = [dict(self.manifest['inventory'][1], path=str(alias / 'runtime'))]
        self.fails()

    def test_duplicate_rows_selectors_and_overlap(self):
        self.manifest['inventory'].append(self.manifest['inventory'][0])
        self.fails()
        self.manifest['inventory'].pop()
        self.manifest['files'] = [str(self.file)]
        self.fails()

    def write_zip(self, entries, year=2020):
        with zipfile.ZipFile(self.file, 'w') as archive:
            for name, content in entries:
                archive.writestr(zipfile.ZipInfo(name, (year, 1, 1, 0, 0, 0)), content)

    def test_zip_timestamp_content_names_missing_extra_duplicate(self):
        self.manifest['inventory'][1] = {'path': str(self.file), 'kind': 'zip',
                                        'entries': {'Worker.class': v.digest(b'class')}}
        self.write_zip([('Worker.class', b'class')])
        v.verify(self.manifest)
        self.write_zip([('Worker.class', b'class')], 2026)
        v.verify(self.manifest)
        for entries in [[], [('Worker.class', b'changed')], [('Other.class', b'class')],
                        [('Worker.class', b'class'), ('extra', b'')],
                        [('Worker.class', b'class'), ('Worker.class', b'class')]]:
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                self.write_zip(entries)
            self.fails()

    def test_raw_archive_timestamp_is_still_bound(self):
        self.write_zip([('Worker.class', b'class')])
        self.manifest['inventory'][1]['sha256'] = v.digest(self.file.read_bytes())
        v.verify(self.manifest)
        self.write_zip([('Worker.class', b'class')], 2026)
        self.fails()

    def test_retirement_attribution_absence_and_protection(self):
        prior = json.loads(json.dumps(self.manifest))
        removed = [prior['inventory'][1]]
        self.manifest['inventory'].pop()
        with self.assertRaises(ValueError):
            v.retire(prior, self.manifest, removed)
        self.file.unlink()
        self.assertEqual(v.retire(prior, self.manifest, removed), 1)
        forged = [dict(removed[0], sha256='0' * 64)]
        with self.assertRaises(ValueError):
            v.retire(prior, self.manifest, forged)
        with self.assertRaises(ValueError):
            v.retire(prior, self.manifest, [])
        (self.root / 'extra').write_bytes(b'extra')
        with self.assertRaises(ValueError):
            v.retire(prior, self.manifest, removed)

    def test_retirement_changed_protected_hash(self):
        prior = json.loads(json.dumps(self.manifest))
        self.file.write_bytes(b'changed')
        self.manifest['inventory'][1]['sha256'] = v.digest(b'changed')
        with self.assertRaises(ValueError):
            v.retire(prior, self.manifest, [])

    def test_retirement_cli_hash_bindings(self):
        prior = Path(self.temp.name) / 'prior.json'
        prior.write_text(json.dumps(self.manifest))
        removed = [self.manifest['inventory'].pop()]
        self.file.unlink()
        current = Path(self.temp.name) / 'current.json'
        current.write_text(json.dumps(self.manifest))
        audit = Path(self.temp.name) / 'retirement.json'
        audit.write_text(json.dumps({'prior': str(prior), 'prior_sha256': v.digest(prior.read_bytes()),
                                    'current_sha256': v.digest(current.read_bytes()), 'removed': removed}))
        command = [sys.executable, str(SPEC.origin), '--manifest', str(current),
                   '--manifest-sha256', v.digest(current.read_bytes()), '--retirement', str(audit),
                   '--retirement-sha256', v.digest(audit.read_bytes())]
        self.assertEqual(subprocess.run(command, capture_output=True).returncode, 0)
        prior.write_bytes(prior.read_bytes() + b' ')
        self.assertNotEqual(subprocess.run(command, capture_output=True).returncode, 0)

    def test_bound_manifest_cli_and_duplicate_json(self):
        path = Path(self.temp.name) / 'manifest.json'
        data = json.dumps(self.manifest).encode()
        path.write_bytes(data)
        command = [sys.executable, str(SPEC.origin), '--manifest', str(path), '--manifest-sha256', v.digest(data)]
        self.assertEqual(subprocess.run(command, capture_output=True).returncode, 0)
        path.write_bytes(data + b' ')
        self.assertNotEqual(subprocess.run(command, capture_output=True).returncode, 0)
        data = b'{"version":1,"version":1,"roots":[],"files":[],"inventory":[]}'
        path.write_bytes(data)
        with self.assertRaises(ValueError):
            v.load_bound(path, v.digest(data))


if __name__ == '__main__':
    unittest.main()
