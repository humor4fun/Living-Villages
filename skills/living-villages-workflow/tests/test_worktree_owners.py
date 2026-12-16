import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import uuid

CLI = Path(__file__).resolve().parents[3] / 'tools/workflow/worktree_owners.py'
spec = importlib.util.spec_from_file_location('worktree_owners', CLI)
owners = importlib.util.module_from_spec(spec)
spec.loader.exec_module(owners)


class InventoryTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix='owner inventory ')
        self.addCleanup(self.temp.cleanup)
        self.area = Path(self.temp.name)
        self.env = {k: v for k, v in os.environ.items() if not k.startswith('GIT_')}
        self.root = self.area / 'main checkout'
        self.root.mkdir()
        self.git('init', '-q')
        self.git('config', 'user.email', 'fixture@example.invalid')
        self.git('config', 'user.name', 'Fixture')
        (self.root / 'source').write_text('fixture')
        self.git('add', 'source')
        self.git('commit', '-qm', 'fixture')

    def git(self, *args, root=None):
        return subprocess.check_output(['git', '-C', str(root or self.root), *args], env=self.env, stderr=subprocess.PIPE).decode().removesuffix('\n')

    def linked(self, name='linked checkout ', owner=None):
        path = self.area / name
        self.git('worktree', 'add', '-q', '--detach', str(path))
        admin = Path(self.git('rev-parse', '--absolute-git-dir', root=path))
        if owner:
            self.marker(admin, {'version': 1, 'ownerThreadId': owner})
        return path, admin

    def marker(self, admin, value):
        (admin / 'codex-thread.json').write_text(json.dumps(value))

    def row(self, path, result=None):
        return next(r for r in (result or owners.inventory(self.root))['worktrees'] if r['path'] == str(path))

    def cli(self, *args, expected=0):
        result = subprocess.run([sys.executable, str(CLI), '--root', str(self.root), *map(str, args)], capture_output=True, text=True)
        self.assertEqual(result.returncode, expected, result.stdout + result.stderr)
        return json.loads(result.stdout or result.stderr)

    def test_real_git_inventory_is_read_only_and_preserves_spaces(self):
        owner = str(uuid.uuid4())
        path, admin = self.linked(owner=owner)
        before = {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in self.area.rglob('*') if p.is_file()}
        result = self.cli()
        row = self.row(path, result)
        self.assertEqual(row['git_dir'], str(admin))
        self.assertEqual(row['owner_thread_id'], owner)
        self.assertEqual(row['status'], 'observed_owner')
        self.assertIsNone(row['branch'])
        self.assertEqual(row['head'], self.git('rev-parse', 'HEAD'))
        self.assertEqual(self.row(self.root, result)['branch'], self.git('symbolic-ref', 'HEAD'))
        self.assertEqual(before, {str(p): hashlib.sha256(p.read_bytes()).hexdigest() for p in self.area.rglob('*') if p.is_file()})

    def test_before_snapshot_resolves_one_new_owner_but_never_guesses(self):
        before = owners.inventory(self.root)
        path, admin = self.linked(owner=str(uuid.uuid4()))
        current = owners.inventory(self.root)
        self.assertEqual(owners.compare(current, before)['owner_thread_id'], self.row(path)['owner_thread_id'])
        self.linked('second unresolved checkout')
        result = owners.compare(owners.inventory(self.root), before)
        self.assertEqual(result['status'], 'ambiguous')
        self.assertIsNone(result['owner_thread_id'])
        (admin / 'codex-thread.json').unlink()
        self.assertIsNone(owners.compare(owners.inventory(self.root), before)['owner_thread_id'])

    def test_two_new_worktrees_stay_ambiguous_even_with_registry_or_bad_git_pointer(self):
        before = owners.inventory(self.root)
        first_id = str(uuid.uuid4())
        first, _ = self.linked(owner=first_id)
        second, _ = self.linked('second checkout', owner=str(uuid.uuid4()))
        registry = {'workers': {'known': first_id}, 'workerWorktrees': {'known': str(first)}}
        self.assertEqual(owners.compare(owners.inventory(self.root), before, registry)['status'], 'ambiguous')
        (second / '.git').write_text('gitdir: '+str(self.root / '.git')+'\n')
        result = owners.compare(owners.inventory(self.root), before)
        self.assertEqual(result['status'], 'ambiguous')
        self.assertIsNone(result['owner_thread_id'])

    def test_missing_invalid_and_unsupported_markers_never_provide_an_owner(self):
        before = owners.inventory(self.root)
        path, admin = self.linked()
        self.assertEqual(owners.compare(owners.inventory(self.root), before)['status'], 'unknown_owner')
        valid = str(uuid.uuid4())
        values = [None, [], {}, {'version': 2, 'ownerThreadId': valid}, {'version': True, 'ownerThreadId': valid},
                  {'version': 1, 'ownerThreadId': 'client-new-thread:pending'}, {'version': 1, 'ownerThreadId': '00000000-0000-0000-0000-000000000000'},
                  {'version': 1, 'ownerThreadId': 42}, {'version': 1, 'ownerThreadId': valid, 'unknownSchema': True}]
        for value in values:
            with self.subTest(value=value):
                self.marker(admin, value)
                self.assertEqual(self.row(path)['status'], 'unknown')
                self.assertIsNone(self.row(path)['owner_thread_id'])
        for text in ['{bad JSON', '{"version":1,"version":1,"ownerThreadId":"'+valid+'"}']:
            (admin / 'codex-thread.json').write_text(text)
            self.assertIsNone(self.row(path)['owner_thread_id'])

    def test_symlink_marker_parent_and_nonregular_metadata_are_rejected(self):
        path, admin = self.linked()
        foreign = self.area / 'foreign.json'
        foreign.write_text(json.dumps({'version': 1, 'ownerThreadId': str(uuid.uuid4())}))
        marker = admin / 'codex-thread.json'
        marker.symlink_to(foreign)
        self.assertEqual(self.row(path)['status'], 'unknown')
        marker.unlink()
        os.mkfifo(marker)
        self.assertEqual(self.row(path)['status'], 'unknown')
        marker.unlink()
        self.marker(admin, {'version': 1, 'ownerThreadId': str(uuid.uuid4())})
        moved = admin.with_name(admin.name + '-actual')
        admin.rename(moved)
        admin.symlink_to(moved, target_is_directory=True)
        with self.assertRaises(ValueError):
            owners.inventory(self.root)
        with self.assertRaises(ValueError):
            owners.read_json(admin / 'codex-thread.json')

    def test_foreign_repository_and_wrong_worktree_admin_never_leak_an_owner(self):
        path, admin = self.linked()
        other = self.area / 'foreign repo'
        other.mkdir()
        self.git('init', '-q', root=other)
        (other / '.git/codex-thread.json').write_text(json.dumps({'version': 1, 'ownerThreadId': str(uuid.uuid4())}))
        pointer = path / '.git'
        original = pointer.read_text()
        pointer.write_text('gitdir: ' + str(other / '.git') + '\n')
        self.assertIsNone(self.row(path)['owner_thread_id'])
        pointer.write_text(original)
        second, second_admin = self.linked('second checkout', owner=str(uuid.uuid4()))
        pointer.write_text('gitdir: ' + str(second_admin) + '\n')
        self.assertIsNone(self.row(path)['owner_thread_id'])
        self.assertEqual(self.row(second)['status'], 'observed_owner')

    def test_duplicate_owner_uuid_is_ambiguous_on_both_worktrees(self):
        owner = str(uuid.uuid4())
        first, _ = self.linked(owner=owner)
        second, _ = self.linked('second checkout', owner=owner.upper())
        for path in [first, second]:
            self.assertEqual(self.row(path)['status'], 'ambiguous_owner')
            self.assertIsNone(self.row(path)['owner_thread_id'])

    def test_registry_is_checked_against_git_and_marker_ownership(self):
        first_id, second_id = str(uuid.uuid4()), str(uuid.uuid4())
        first, _ = self.linked(owner=first_id)
        before = owners.inventory(self.root)
        second, _ = self.linked('new checkout', owner=second_id)
        current = owners.inventory(self.root)
        registry = {'workers': {'example': first_id}, 'workerWorktrees': {'example': str(first)}}
        self.assertEqual(owners.compare(current, before, registry)['owner_thread_id'], second_id)
        self.assertEqual(owners.compare(current, registry=registry)['owner_thread_id'], second_id)
        invalid = [
            {'workers': {'a': first_id}, 'workerWorktrees': {}},
            {'workers': {'a': second_id}, 'workerWorktrees': {'a': str(first)}},
            {'workers': {'a': first_id}, 'workerWorktrees': {'a': str(self.area / 'foreign')}},
            {'workers': {'a': 'client-new-thread:pending'}, 'workerWorktrees': {'a': str(first)}},
            {'workers': {'a': first_id, 'b': first_id}, 'workerWorktrees': {'a': str(first), 'b': str(first)}}]
        for value in invalid:
            with self.subTest(value=value), self.assertRaises(ValueError):
                owners.compare(current, registry=value)

    def test_changed_foreign_and_malformed_snapshots_fail_closed(self):
        owner = str(uuid.uuid4())
        path, admin = self.linked(owner=owner)
        before = owners.inventory(self.root)
        for value in [[], {}, {**before, 'version': 2}, {**before, 'common_git_dir': str(self.area / 'foreign')},
                      {**before, 'worktrees': before['worktrees'] * 2},
                      {**before, 'worktrees': [{'path': str(self.area / 'foreign'), 'status': 'unknown'}]}]:
            with self.subTest(value=value), self.assertRaises(ValueError):
                owners.compare(before, value)
        self.marker(admin, {'version': 1, 'ownerThreadId': str(uuid.uuid4())})
        with self.assertRaisesRegex(ValueError, 'ownership changed'):
            owners.compare(owners.inventory(self.root), before)

    def test_cli_snapshot_comparison_errors_and_unknown_options(self):
        snapshot = self.area / 'before.json'
        snapshot.write_text(json.dumps(self.cli()))
        self.cli('--before', snapshot, expected=1)
        self.linked(owner=str(uuid.uuid4()))
        self.assertEqual(self.cli('--before', snapshot)['comparison']['status'], 'unique_observed_owner')
        linked_snapshot = self.area / 'linked snapshot.json'
        linked_snapshot.symlink_to(snapshot)
        self.assertIsNone(self.cli('--before', linked_snapshot, expected=1)['owner_thread_id'])
        result = subprocess.run([sys.executable, str(CLI), '--roo', str(self.root)], capture_output=True)
        self.assertEqual(result.returncode, 2)

    def test_porcelain_parser_uses_nul_not_lines_and_rejects_ambiguous_records(self):
        path = str(self.area / 'path with\nnewline')
        raw = ('worktree '+path+'\0HEAD '+'a'*40+'\0detached\0\0').encode()
        self.assertEqual(owners.records(raw)[0]['worktree'], path)
        for malformed in [raw + raw, raw.replace(b'detached', b'unknown-field'), raw.replace(b'a'*40, b'bad-head')]:
            with self.assertRaises(ValueError):
                owners.records(malformed)


if __name__ == '__main__':
    unittest.main()
