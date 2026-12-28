"""Real finite file/link fixtures; host identities and Gradle template are synthetic."""
import contextlib
import copy
import hashlib
import importlib.util
import io
import json
import os
from pathlib import Path
import stat
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('host_metadata', Path(__file__).parents[1] / 'host_metadata.py')
h = importlib.util.module_from_spec(spec)
spec.loader.exec_module(h)


class HostMetadataTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='lv-host-metadata-')
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name).resolve()
        self.targets = []
        for name in h.TARGETS:
            path = self.root / name
            path.write_bytes(b'fixture readable Gradle\n' if name == 'gradle' else name.encode())
            path.chmod(0o664 if name == 'gradle' else 0o750)
            self.targets.append({'name': name, 'path': str(path),
                                 'role': 'bash-readable' if name == 'gradle' else 'exec'})
        # Same mechanism as native_plan fixtures: synthetic template, never a production allowance.
        self.gradle_hash = hashlib.sha256((self.root / 'gradle').read_bytes()).hexdigest()
        template = patch.object(h, 'GRADLE_SHA256', self.gradle_hash)
        template.start()
        self.addCleanup(template.stop)
        self.identity = ({'mnt': 'mnt:[11]', 'pid': 'pid:[12]', 'user': 'user:[13]'}, 1000, 1000)
        identity = patch.object(h, 'host_identity', return_value=self.identity)
        identity.start()
        self.addCleanup(identity.stop)
        # Ordinary fixture aliases use the same byte referent but distinct raw link spellings.
        alias = self.root / 'uname'
        alias.unlink()
        alias.symlink_to('env')
        self.snapshot = {
            'schema_version': 1, 'selected_count': 11,
            'rows': [h.observe(row) for row in self.targets],
            'namespace': self.identity[0], 'effective_uid': 1000, 'effective_gid': 1000,
            'capture_inputs_manifest_sha256': '1' * 64, 'source_freeze_sha256': '2' * 64,
            'source_plan_command': 'runtime-executable-mode-check-after',
            'status': 'proposal_only_pending_root_review',
            'corrected_prior_proposal': '/provenance/only/not-opened.json',
            'corrected_ownership_rows': [{'path': str(self.root / 'env'),
                                        'ownership_diff': {'uid': {'old': 65534, 'corrected': os.getuid()}}}]}
        self.policy = {'version': 1, 'contract': h.CONTRACT, 'manifest_sha256': '',
                       'targets': self.targets}
        self.manifest = self.root / 'manifest.json'
        self.policy_path = self.root / 'policy.json'
        self.seal()

    def seal(self):
        self.manifest.write_text(json.dumps(self.snapshot))
        self.manifest_hash = hashlib.sha256(self.manifest.read_bytes()).hexdigest()
        self.policy['manifest_sha256'] = self.manifest_hash
        self.policy_path.write_text(json.dumps(self.policy))
        self.policy_hash = hashlib.sha256(self.policy_path.read_bytes()).hexdigest()

    def kwargs(self):
        return dict(manifest=str(self.manifest), manifest_sha256=self.manifest_hash,
                    policy=str(self.policy_path), policy_sha256=self.policy_hash)

    def verify(self):
        # Verification must never launch even a fixture binary or repair an input.
        with patch.object(subprocess, 'Popen', side_effect=AssertionError('process launch')), \
             patch.object(os, 'chmod', side_effect=AssertionError('chmod')), \
             patch.object(os, 'chown', side_effect=AssertionError('chown')):
            return h.verify(**self.kwargs())

    def inventory(self):
        # Access times are intentionally excluded: reading may advance atime.
        result = {}
        for path in self.root.iterdir():
            ls = path.lstat()
            result[path.name] = (ls.st_mode, ls.st_uid, ls.st_gid, ls.st_size, ls.st_mtime_ns,
                                 os.readlink(path) if path.is_symlink() else path.read_bytes())
        return result

    def test_complete_comparison_and_input_immutability(self):
        before = self.inventory()
        result = self.verify()
        self.assertEqual(result['targets'], self.snapshot['rows'])
        self.assertEqual(result['approved_policy_sha256'], self.policy_hash)
        self.assertEqual(result['approved_snapshot_sha256'], self.manifest_hash)
        self.assertEqual(result['status'], 'PASS')
        self.assertEqual(self.inventory(), before)
        gradle = result['targets'][-1]
        self.assertTrue(gradle['readable'])
        self.assertFalse(gradle['executable'])
        self.assertEqual(gradle['mode'], 0o664)

    def test_each_observed_metadata_field_is_compared(self):
        changes = {'mode': 0o700, 'uid': 4321, 'gid': 4321, 'kind': 'symlink',
                   'link_target': 'other', 'realpath': '/other', 'target_mode': 0o700,
                   'target_uid': 4321, 'target_gid': 4321, 'readable': False,
                   'executable': False, 'sha256': 'f' * 64,
                   'current_original_assertions_pass': False}
        for field, value in changes.items():
            with self.subTest(field=field):
                original = copy.deepcopy(self.snapshot)
                self.snapshot['rows'][0][field] = value
                if field == 'kind':
                    self.snapshot['rows'][0]['link_target'] = 'env'
                self.seal()
                with self.assertRaises(ValueError):
                    self.verify()
                self.snapshot = original
        self.seal()

    def test_real_byte_and_mode_changes_fail_without_repair(self):
        for name, change in [('env', 'bytes'), ('bash', 'mode'), ('gradle', 'mode')]:
            with self.subTest(name=name):
                path = self.root / name
                raw, mode = path.read_bytes(), stat.S_IMODE(path.stat().st_mode)
                if change == 'bytes':
                    path.write_bytes(b'changed')
                else:
                    path.chmod(0o700)
                before = self.inventory()
                with self.assertRaisesRegex(ValueError, 'metadata/alias/bytes'):
                    self.verify()
                self.assertEqual(self.inventory(), before)
                path.write_bytes(raw)
                path.chmod(mode)

    def test_real_alias_spelling_change_even_same_referent_fails(self):
        path = self.root / 'uname'
        path.unlink()
        path.symlink_to('./env')
        before = self.inventory()
        with self.assertRaisesRegex(ValueError, 'metadata/alias/bytes'):
            self.verify()
        self.assertEqual(self.inventory(), before)

    def test_real_alias_retarget_same_bytes_fails(self):
        other = self.root / 'other'
        other.write_bytes((self.root / 'env').read_bytes())
        other.chmod(0o750)
        path = self.root / 'uname'
        path.unlink()
        path.symlink_to('other')
        with self.assertRaisesRegex(ValueError, 'metadata/alias/bytes'):
            self.verify()

    def test_missing_dangling_and_directory_targets(self):
        path = self.root / 'env'
        path.unlink()
        with self.assertRaises(OSError):
            self.verify()
        path.symlink_to('absent')
        with self.assertRaises(OSError):
            self.verify()
        path.unlink()
        path.mkdir()
        with self.assertRaisesRegex(ValueError, 'target not regular'):
            self.verify()

    def test_every_host_identity_component_and_midcheck_drift(self):
        for name in ('mnt', 'pid', 'user', 'uid', 'gid'):
            ns, uid, gid = copy.deepcopy(self.identity)
            if name in ns:
                ns[name] = name + ':[999]'
            elif name == 'uid':
                uid = 999
            else:
                gid = 999
            with self.subTest(name=name), patch.object(h, 'host_identity', return_value=(ns, uid, gid)):
                with self.assertRaisesRegex(ValueError, 'host namespaces/effective ids'):
                    self.verify()
        with patch.object(h, 'host_identity', side_effect=[self.identity, ({}, 0, 0)]):
            with self.assertRaisesRegex(ValueError, 'identity changed'):
                self.verify()

    def test_actual_readability_and_executability_role_checks(self):
        original = os.access
        for name, flag in [('gradle', os.R_OK), ('env', os.X_OK)]:
            def access(path, requested):
                return False if Path(path).name == name and requested == flag else original(path, requested)
            with self.subTest(name=name), patch.object(os, 'access', side_effect=access):
                with self.assertRaises(ValueError):
                    self.verify()

    def test_readable_gradle_must_match_reviewed_template(self):
        path = self.root / 'gradle'
        path.write_bytes(b'unknown readable script')
        self.snapshot['rows'][-1] = h.observe(self.targets[-1])
        self.snapshot['rows'][-1]['current_original_assertions_pass'] = True
        self.seal()
        with self.assertRaisesRegex(ValueError, 'original role assertion'):
            self.verify()

    def test_all_eleven_rows_including_weaker_helper_rows_required(self):
        for index in range(11):
            with self.subTest(index=index):
                original = copy.deepcopy(self.snapshot)
                self.snapshot['rows'].pop(index)
                self.snapshot['selected_count'] = 10
                self.seal()
                with self.assertRaises(ValueError):
                    self.verify()
                self.snapshot = original

    def test_duplicate_reordered_and_unbound_selection(self):
        for action in ('duplicate', 'reverse', 'path', 'role', 'extra'):
            with self.subTest(action=action):
                original = copy.deepcopy(self.snapshot)
                rows = self.snapshot['rows']
                if action == 'duplicate': rows[1] = copy.deepcopy(rows[0])
                if action == 'reverse': rows.reverse()
                if action == 'path': rows[0]['path'] = '/unbound'
                if action == 'role': rows[0]['role'] = 'bash-readable'
                if action == 'extra': rows.append(copy.deepcopy(rows[0]))
                self.seal()
                with self.assertRaises(ValueError): self.verify()
                self.snapshot = original

    def test_policy_cannot_reduce_duplicate_reorder_or_weaken_roles(self):
        for action in ('missing', 'duplicate', 'reverse', 'role', 'name', 'contract', 'version', 'extra'):
            with self.subTest(action=action):
                original = copy.deepcopy(self.policy)
                targets = self.policy['targets']
                if action == 'missing': targets.pop(1)
                if action == 'duplicate': targets[1]['path'] = targets[0]['path']
                if action == 'reverse': targets.reverse()
                if action == 'role': targets[0]['role'] = 'bash-readable'
                if action == 'name': targets[0]['name'] = 'unknown'
                if action == 'contract': self.policy['contract'] = 'other'
                if action == 'version': self.policy['version'] = True
                if action == 'extra': self.policy['extra'] = 1
                self.seal()
                with self.assertRaises(ValueError): self.verify()
                self.policy = original

    def test_missing_unknown_and_wrong_type_schema_fields(self):
        variants = [('schema_version', True), ('selected_count', 11.0), ('rows', {}),
                    ('effective_uid', True), ('effective_gid', -1), ('namespace', {}),
                    ('source_freeze_sha256', 'bad'), ('corrected_ownership_rows', {}),
                    ('corrected_prior_proposal', 'relative')]
        for field, value in variants:
            with self.subTest(field=field):
                original = copy.deepcopy(self.snapshot)
                self.snapshot[field] = value
                self.seal()
                with self.assertRaises(ValueError): self.verify()
                self.snapshot = original
        for level in ('snapshot', 'row', 'policy', 'target'):
            for action in ('missing', 'unknown'):
                with self.subTest(level=level, action=action):
                    old_snapshot, old_policy = copy.deepcopy(self.snapshot), copy.deepcopy(self.policy)
                    row = {'snapshot': self.snapshot, 'row': self.snapshot['rows'][0],
                           'policy': self.policy, 'target': self.policy['targets'][0]}[level]
                    if action == 'missing': row.pop(next(iter(row)))
                    else: row['unknown'] = 0
                    self.seal()
                    with self.assertRaises(ValueError): self.verify()
                    self.snapshot, self.policy = old_snapshot, old_policy

    def test_strict_row_types(self):
        for field, value in [('mode', True), ('target_mode', 0o10000), ('uid', -1),
                             ('readable', 1), ('executable', 1), ('sha256', 'A' * 64),
                             ('realpath', '/a/../b'), ('path', '/a//b'),
                             ('link_target', 'unexpected'), ('kind', 'directory')]:
            with self.subTest(field=field):
                original = copy.deepcopy(self.snapshot)
                self.snapshot['rows'][0][field] = value
                self.seal()
                with self.assertRaises(ValueError): self.verify()
                self.snapshot = original

    def test_input_hashes_missing_files_and_policy_binding(self):
        for key in ('manifest_sha256', 'policy_sha256'):
            for bad in ('0' * 64, '', 'A' * 64):
                args = self.kwargs(); args[key] = bad
                with self.subTest(key=key, bad=bad), self.assertRaises(ValueError): h.verify(**args)
        self.policy['manifest_sha256'] = '0' * 64
        self.policy_path.write_text(json.dumps(self.policy))
        self.policy_hash = hashlib.sha256(self.policy_path.read_bytes()).hexdigest()
        with self.assertRaisesRegex(ValueError, 'policy/manifest'): self.verify()
        self.seal()
        self.manifest.unlink()
        with self.assertRaises(OSError): self.verify()

    def test_duplicate_json_keys_and_nonfinite_constants(self):
        for path in (self.manifest, self.policy_path):
            for raw in ('{"version":1,"version":1}', '{"field":NaN}'):
                self.seal()
                path.write_text(raw)
                if path == self.manifest:
                    self.manifest_hash = hashlib.sha256(path.read_bytes()).hexdigest()
                    self.policy['manifest_sha256'] = self.manifest_hash
                    self.policy_path.write_text(json.dumps(self.policy))
                self.policy_hash = hashlib.sha256(self.policy_path.read_bytes()).hexdigest()
                with self.subTest(path=path, raw=raw), self.assertRaisesRegex(ValueError, 'duplicate|constant'):
                    self.verify()

    def test_changed_selected_input_during_comparison_rejected(self):
        real = h.observe
        def observe(row):
            actual = real(row)
            if row['role'] == 'bash-readable': self.policy_path.write_bytes(b'{}')
            return actual
        with patch.object(h, 'observe', side_effect=observe):
            with self.assertRaisesRegex(ValueError, 'input hash mismatch'): self.verify()

    def test_symlinked_input_and_malformed_ownership_provenance(self):
        saved = self.root / 'saved-manifest.json'
        self.manifest.rename(saved)
        self.manifest.symlink_to(saved.name)
        with self.assertRaisesRegex(ValueError, 'input must be a regular file'): self.verify()
        self.manifest.unlink()
        saved.rename(self.manifest)
        for correction in ([{'path': '/unselected', 'ownership_diff': {'uid': {'old': 0, 'corrected': 1}}}],
                           self.snapshot['corrected_ownership_rows'] * 2,
                           [{'path': self.targets[0]['path'], 'ownership_diff': {}}],
                           [{'path': self.targets[0]['path'], 'ownership_diff': {'uid': {'old': True, 'corrected': 1}}}]):
            with self.subTest(correction=correction):
                self.snapshot['corrected_ownership_rows'] = correction
                self.seal()
                with self.assertRaises(ValueError): self.verify()

    def test_schema_errors_precede_any_target_observation(self):
        self.snapshot['rows'][0]['unexpected'] = 'field'
        self.seal()
        with patch.object(h, 'observe', side_effect=AssertionError('observed invalid schema')):
            with self.assertRaisesRegex(ValueError, 'schema fields'): self.verify()

    def test_validation_before_target_observation_and_cli_exits(self):
        args = []
        for key, value in self.kwargs().items(): args.extend(['--' + key.replace('_', '-'), value])
        with contextlib.redirect_stdout(io.StringIO()) as output:
            self.assertEqual(h.main(args), 0)
        self.assertEqual(json.loads(output.getvalue())['status'], 'PASS')
        self.manifest.write_bytes(b'{}')
        with patch.object(h, 'observe', side_effect=AssertionError('observed invalid selection')), \
             contextlib.redirect_stderr(io.StringIO()) as output:
            self.assertEqual(h.main(args), 1)
        self.assertEqual(json.loads(output.getvalue())['status'], 'FAIL')

    def test_platform_identity_reads_exact_three_namespaces_and_effective_ids(self):
        with patch.object(os, 'readlink', side_effect=lambda path: 'namespace:' + path) as link, \
             patch.object(os, 'geteuid', return_value=123), patch.object(os, 'getegid', return_value=456):
            # Reach the original implementation under the fixture identity patch.
            ns, uid, gid = self.identity_patch_original()
        self.assertEqual((uid, gid), (123, 456))
        self.assertEqual(set(ns), {'mnt', 'pid', 'user'})
        self.assertEqual([call.args[0] for call in link.call_args_list],
                         ['/proc/self/ns/' + key for key in ('mnt', 'pid', 'user')])

    identity_patch_original = staticmethod(h.host_identity)


if __name__ == '__main__':
    unittest.main()
