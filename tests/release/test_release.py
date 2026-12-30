"""Small fixture artifacts exercise release gates without building Minecraft or publishing."""
from copy import deepcopy
from io import BytesIO
import importlib.util
import json
from pathlib import Path
import shutil
import sys
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/release'))
import prepare as release
import publish
import execution

COMMIT = 'a' * 40
OTHER = 'b' * 40
VERSION = '0.29.1'
JAVA = '0.1.0-preview.3'
TAG = 'v' + VERSION

class Fixture:
    def __init__(self, path):
        self.root = path / 'source'
        self.inputs = path / 'artifacts'
        self.output = path / 'release'
        self.root.mkdir(); self.inputs.mkdir()
        self.write('package.json', json.dumps({'version': VERSION}))
        self.write('java/gradle.properties', 'mod_version=' + JAVA + '\nminecraft_version=1.21.1\n')
        for i, name in enumerate(('living_villages_bp', 'living_villages_rp')):
            manifest = json.loads((ROOT / 'packs' / name / 'manifest.json').read_text())
            manifest['header']['version'] = [0, 29, 1]
            for part in manifest['modules']: part['version'] = [0, 29, 1]
            self.write('packs/' + name + '/manifest.json', json.dumps(manifest))
            self.write('packs/' + name + '/content.txt', 'saved pack content ' + name)
        self.write('NOTICE', 'Local fixture license')
        for name in ['tools/java/mac/Install Living Villages.command', 'tools/java/mac/README.txt', 'docs/JAVA_EDITION.md']:
            self.write(name, 'Local fixture instructions\n')
        target = self.root / 'tools/java/package.py'
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / 'tools/java/package.py', target)
        self.jar_name = 'living-villages-java-' + JAVA + '.jar'
        self.addon_name = 'LivingVillages-' + VERSION + '.mcaddon'
        packs = {}
        for folder in (self.root / 'packs').iterdir():
            packs[folder.name + '.mcpack'] = release.zip_bytes({p.name: p.read_bytes() for p in folder.iterdir()})
        self.stage('bedrock-import', {'kind': 'bedrock', 'platform': 'ubuntu-latest'}, {self.addon_name: release.zip_bytes(packs)})
        jar = release.zip_bytes({'fabric.mod.json': json.dumps({'id': 'living_villages', 'version': JAVA, 'depends': {'minecraft': '1.21.1'}}).encode(), 'data/living_villages/catalog/index.json': json.dumps({'sourceVersion': VERSION}).encode(), 'com/example/Production.class': b'fixture bytecode'})
        for platform in ('ubuntu-latest', 'macos-latest'):
            self.stage('java-' + platform, {'kind': 'java', 'platform': platform}, {self.jar_name: jar})
        self.pdf = b'%PDF-1.7\nfixture PDF validated upstream by the guide job\n'
        guide = {'version': VERSION, 'sourceDigest': 'd' * 64, 'pageCount': 12}
        proof = {'sourceDigest': guide['sourceDigest'], 'pdfSha256': release.sha256(self.pdf), 'pageCount': 12, 'paperPoints': [612, 792], 'layoutChecked': True, 'searchChecked': True, 'renderInspectionChecked': True}
        files = {'guidebook/manifest.json': release.json_bytes(guide), 'guidebook/print-proof.json': release.json_bytes(proof), 'guidebook/Living-Villages-Field-Guide.pdf': self.pdf, 'guidebook/index.html': b'<html><link href="guide.css"><script src="guide.js"></script><img src="assets/test.png"><a href="Living-Villages-Field-Guide.pdf">PDF</a></html>', 'guidebook/guide.css': b'body{}', 'guidebook/showcase.css': b'body{}', 'guidebook/guide.js': b'// offline', 'guidebook/assets/test.png': b'fixture image', 'qa/layout.json': b'[]'}
        self.stage('living-villages-guide', {'sourceDigest': guide['sourceDigest']}, files)

    def write(self, name, text):
        p = self.root / name; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)

    def stage(self, name, extra, files):
        folder = self.inputs / name; folder.mkdir()
        for path, data in files.items():
            p = folder / path; p.parent.mkdir(parents=True, exist_ok=True); p.write_bytes(data)
        kind = extra.get('kind', 'guide')
        checks = []
        for i, argv in enumerate(execution.GATES[kind]):
            log = 'verification/' + str(i) + '.log'
            data = b'offline fixture gate log\n'
            target = folder / log; target.parent.mkdir(exist_ok=True); target.write_bytes(data)
            checks.append({'argv': argv, 'exit': 0, 'log': log, 'sha256': release.sha256(data)})
        evidence = {'schema': 1, 'kind': kind, 'commit': COMMIT, 'version': VERSION,
                    'os': 'Darwin' if extra.get('platform') == 'macos-latest' else 'Linux',
                    'environment': 'hosted', 'runId': '123', 'runAttempt': '1', 'checks': checks}
        release.write_inventory(folder, {'commit': COMMIT, 'version': VERSION, 'javaVersion': JAVA, **extra, 'execution': evidence})

    def mutate(self, artifact, name, change, update_hash=True):
        folder = self.inputs / artifact; path = folder / name
        data = change(path.read_bytes()); path.write_bytes(data)
        if update_hash:
            m = json.loads((folder / 'artifact-manifest.json').read_text())
            m.pop('files')
            release.write_inventory(folder, m)

    def prepare(self):
        return release.prepare(self.root, TAG, COMMIT, self.inputs, self.output)

class FakeGitHub:
    def __init__(self):
        self.commit = COMMIT; self.record = None; self.data = {}; self.next_id = 1; self.writes = []; self.fail_upload = None; self.move_after_upload = False
    def tag_commit(self, tag): return self.commit
    def release(self, tag):
        if self.record is None: return None
        return {**deepcopy(self.record), 'assets': [{'id': i, 'name': name} for name, (i, data) in self.data.items()]}
    def create(self, tag, commit, body):
        self.writes.append('create'); self.record = {'id': 1, 'body': body, 'draft': True, 'prerelease': True, 'upload_url': 'fixture'}
        return self.release(tag)
    def download(self, asset): return self.data[asset['name']][1]
    def delete(self, asset): self.writes.append('delete'); del self.data[asset['name']]
    def upload(self, record, name, data):
        if name == self.fail_upload: raise RuntimeError('Injected interrupted upload')
        self.data[name] = (self.next_id, data); self.next_id += 1; self.writes.append('upload:' + name)
        if self.move_after_upload: self.commit = OTHER
    def finish(self, release, body): self.writes.append('publish'); self.record['draft'] = False; self.record['body'] = body

class ReleaseTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.fixture = Fixture(Path(self.tmp.name))

    def test_reproducible_complete_set_and_mac_kit(self):
        f = self.fixture; p = f.prepare(); files = {path.name: path.read_bytes() for path in f.output.iterdir()}
        self.assertEqual(len(files), 7)
        self.assertEqual(p['commit'], COMMIT)
        publish.validate_files(f.output)
        with ZipFile(BytesIO(files['LivingVillages-Java-Mac-' + JAVA + '.zip'])) as z:
            self.assertEqual(z.read('LivingVillages-Java-Mac/Living-Villages-Field-Guide.pdf'), f.pdf)
            self.assertEqual(z.read('LivingVillages-Java-Mac/' + f.jar_name), files[f.jar_name])
            mode = z.getinfo('LivingVillages-Java-Mac/Install Living Villages.command').external_attr >> 16
            self.assertTrue(mode & 0o111)
        with ZipFile(BytesIO(files['LivingVillages-Field-Guide-' + VERSION + '.zip'])) as z:
            self.assertIn('LivingVillages-Field-Guide/assets/test.png', z.namelist())
            self.assertFalse(any('qa/' in name or '.openai' in name for name in z.namelist()))
        second = f.output.parent / 'second'
        release.prepare(f.root, TAG, COMMIT, f.inputs, second)
        self.assertEqual(files, {p.name: p.read_bytes() for p in second.iterdir()})

    def test_mac_kit_canonicalizes_an_explicit_external_jar_filename(self):
        f = self.fixture
        spec = importlib.util.spec_from_file_location('fixture_mac_package', f.root / 'tools/java/package.py')
        module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
        external = f.root / 'verified.jar'; external.write_bytes((f.inputs / 'java-ubuntu-latest' / f.jar_name).read_bytes())
        pdf = f.root / 'verified.pdf'; pdf.write_bytes(f.pdf)
        target = module.package_mac(f.root, external, pdf, f.output)
        with ZipFile(target) as z:
            self.assertIn('LivingVillages-Java-Mac/' + f.jar_name, z.namelist())
            self.assertNotIn('LivingVillages-Java-Mac/verified.jar', z.namelist())

    def test_tag_version_and_shell_metacharacters_rejected(self):
        for tag in ['main', 'v0.29.2', 'v0.29.1;echo nope', 'v0.29.1\ncommit=bad']:
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                release.source_metadata(self.fixture.root, tag)

    def test_git_resolver_peels_tag_and_checks_tagged_package(self):
        with patch.object(release, 'git', side_effect=[COMMIT, json.dumps({'version': VERSION})]):
            self.assertEqual(release.resolve(self.fixture.root, TAG)['commit'], COMMIT)
        with patch.object(release, 'git', side_effect=[COMMIT, json.dumps({'version': '0.29.2'})]):
            with self.assertRaisesRegex(ValueError, 'version differ'): release.resolve(self.fixture.root, TAG)

    def test_other_commit_or_corrupt_artifact_rejected(self):
        folder = self.fixture.inputs / 'java-macos-latest'
        meta = json.loads((folder / 'artifact-manifest.json').read_text()); meta['commit'] = OTHER
        (folder / 'artifact-manifest.json').write_bytes(release.json_bytes(meta))
        with self.assertRaisesRegex(ValueError, 'another source'): self.fixture.prepare()
        meta['commit'] = COMMIT; (folder / 'artifact-manifest.json').write_bytes(release.json_bytes(meta))
        (folder / self.fixture.jar_name).write_bytes(b'corrupt')
        with self.assertRaisesRegex(ValueError, 'Corrupt artifact'): self.fixture.prepare()

    def test_missing_host_rejected(self):
        folder = self.fixture.inputs / 'java-macos-latest'; shutil.rmtree(folder)
        with self.assertRaisesRegex(ValueError, 'Missing build'): self.fixture.prepare()

    def test_wrong_native_host_metadata_rejected(self):
        f = self.fixture; path = f.inputs / 'java-macos-latest/artifact-manifest.json'
        meta = json.loads(path.read_text()); meta['platform'] = 'ubuntu-latest'
        path.write_bytes(release.json_bytes(meta))
        with self.assertRaisesRegex(ValueError, 'Both native Java hosts'): f.prepare()

    def test_wrong_java_source_version_and_test_classes_rejected(self):
        f = self.fixture
        for extra in [{'data/living_villages/catalog/index.json': json.dumps({'sourceVersion': '0.0.1'}).encode()}, {'com/example/GameTest.class': b'test'}]:
            original = (f.inputs / 'java-ubuntu-latest' / f.jar_name).read_bytes()
            files = release.archive_files(original); files.update(extra)
            with self.assertRaises(ValueError): release.validate_jar(release.zip_bytes(files), release.source_metadata(f.root))

    def test_linux_mac_logical_jar_contents_must_match(self):
        f = self.fixture
        f.mutate('java-macos-latest', f.jar_name, lambda data: release.zip_bytes({**release.archive_files(data), 'com/example/Production.class': b'different binary'}))
        with self.assertRaisesRegex(ValueError, 'Linux/macOS'): f.prepare()

    def test_zip_timestamp_variance_does_not_change_java_fingerprint(self):
        f = self.fixture; data = (f.inputs / 'java-macos-latest' / f.jar_name).read_bytes()
        with ZipFile(BytesIO(data)) as z:
            output = BytesIO()
            with ZipFile(output, 'w') as out:
                for info in z.infolist():
                    info.date_time = (2025, 1, 1, 0, 0, 0); out.writestr(info, z.read(info.filename))
        metadata = release.source_metadata(f.root)
        self.assertNotEqual(data, output.getvalue())
        self.assertEqual(release.validate_jar(data, metadata), release.validate_jar(output.getvalue(), metadata))

    def test_pack_uuid_or_source_content_change_rejected(self):
        f = self.fixture; f.write('packs/living_villages_bp/content.txt', 'changed')
        with self.assertRaisesRegex(ValueError, 'UUIDs differ'): f.prepare()

    def test_stable_pack_and_module_uuids_cannot_drift(self):
        f = self.fixture
        path = f.root / 'packs/living_villages_bp/manifest.json'
        original = json.loads(path.read_text())
        changed = deepcopy(original); changed['header']['uuid'] = 'changed'
        path.write_text(json.dumps(changed))
        with self.assertRaisesRegex(ValueError, 'stable pack UUID'): release.source_metadata(f.root)
        changed = deepcopy(original); changed['modules'][0]['uuid'] = 'changed'
        path.write_text(json.dumps(changed))
        with self.assertRaisesRegex(ValueError, 'module UUID'): release.source_metadata(f.root)

    def test_pdf_hash_or_layout_failure_rejected(self):
        f = self.fixture
        def change(data):
            proof = json.loads(data); proof['layoutChecked'] = False; return release.json_bytes(proof)
        f.mutate('living-villages-guide', 'guidebook/print-proof.json', change)
        with self.assertRaisesRegex(ValueError, 'layoutChecked'): f.prepare()

    def test_offline_missing_asset_and_settings_rejected(self):
        f = self.fixture
        f.mutate('living-villages-guide', 'guidebook/index.html', lambda data: data.replace(b'test.png', b'missing.png'))
        with self.assertRaisesRegex(ValueError, 'link is missing'): f.prepare()

    def test_additional_referenced_stylesheet_is_packaged(self):
        f = self.fixture; folder = f.inputs / 'living-villages-guide'
        (folder / 'guidebook/appendices.css').write_bytes(b'body{color:black}')
        f.mutate('living-villages-guide', 'guidebook/index.html', lambda data: data.replace(b'<html>', b'<html><link href="appendices.css">'))
        f.prepare()
        with ZipFile(f.output / ('LivingVillages-Field-Guide-' + VERSION + '.zip')) as z:
            self.assertIn('LivingVillages-Field-Guide/appendices.css', z.namelist())

    def test_offline_insignia_requires_the_exact_worker_png(self):
        import base64
        source = next((ROOT / "packs/living_villages_rp/textures/entity/workers").glob("*.png"))
        png = source.read_bytes()
        pack = {"pack": [{"path": source.relative_to(ROOT).as_posix(), "hash": release.sha256(png)}]}
        def link(url):
            release.validate_offline_links({"index.html": b'<image href="' + url + b'"/>'}, pack)
        prefix = b"data:image/png;base64,"
        link(prefix + base64.b64encode(png))
        for bad in [prefix + base64.b64encode(png + b"extra"), prefix + b"bad!",
                    b"data:text/html;base64,SGk=", b"assets/missing.png"]:
            with self.subTest(url=bad[:25]), self.assertRaises(ValueError):
                link(bad)

    def test_hidden_guide_settings_are_not_published(self):
        f = self.fixture; folder = f.inputs / 'living-villages-guide'
        hidden = folder / 'guidebook/.openai/hosting.json'; hidden.parent.mkdir(); hidden.write_text('{}')
        meta = json.loads((folder / 'artifact-manifest.json').read_text()); meta.pop('files')
        release.write_inventory(folder, meta)
        with self.assertRaisesRegex(ValueError, 'settings or credentials'): f.prepare()

    def test_unlisted_files_and_artifact_paths_rejected(self):
        f = self.fixture; (f.inputs / 'bedrock-import' / 'secret.env').write_text('fixture')
        with self.assertRaisesRegex(ValueError, 'Unlisted'): f.prepare()
        (f.inputs / 'bedrock-import' / 'secret.env').unlink()
        meta = json.loads((f.inputs / 'bedrock-import/artifact-manifest.json').read_text()); meta['files'][0]['path'] = '../outside'
        (f.inputs / 'bedrock-import/artifact-manifest.json').write_bytes(release.json_bytes(meta))
        with self.assertRaisesRegex(ValueError, 'Unsafe artifact'): f.prepare()

    def test_existing_output_directory_is_not_erased(self):
        f = self.fixture; f.output.mkdir(); (f.output / 'user.txt').write_text('keep')
        with self.assertRaisesRegex(ValueError, 'must be empty'): f.prepare()
        self.assertEqual((f.output / 'user.txt').read_text(), 'keep')

    def test_publish_then_idempotent_retry_has_no_writes(self):
        f = self.fixture; f.prepare(); client = FakeGitHub()
        self.assertEqual(publish.publish(client, f.output), 'published')
        writes = list(client.writes)
        self.assertEqual(publish.publish(client, f.output), 'already-published')
        self.assertEqual(client.writes, writes)

    def test_later_rebuild_never_replaces_valid_public_assets(self):
        f = self.fixture; f.prepare(); client = FakeGitHub(); publish.publish(client, f.output)
        writes = list(client.writes)
        name = 'LivingVillages-Field-Guide-' + VERSION + '.zip'
        path = f.output / name; path.write_bytes(path.read_bytes() + b'rebuilt ZIP comment')
        meta_path = f.output / 'release-provenance.json'; meta = json.loads(meta_path.read_text())
        for entry in meta['assets']:
            if entry['name'] == name:
                entry['sha256'] = release.sha256(path.read_bytes()); entry['size'] = path.stat().st_size
        meta_path.write_bytes(release.json_bytes(meta))
        sums = ''.join(release.sha256(p.read_bytes()) + '  ' + p.name + '\n' for p in sorted(f.output.iterdir()) if p.name != 'SHA256SUMS.txt')
        (f.output / 'SHA256SUMS.txt').write_text(sums)
        self.assertEqual(publish.publish(client, f.output), 'already-published')
        self.assertEqual(client.writes, writes)
        self.assertNotEqual(client.data[name][1], path.read_bytes())

    def test_interrupted_draft_upload_is_recoverable(self):
        f = self.fixture; f.prepare(); client = FakeGitHub(); client.fail_upload = 'release-provenance.json'
        with self.assertRaises(RuntimeError): publish.publish(client, f.output)
        self.assertTrue(client.record['draft']); self.assertNotIn('publish', client.writes)
        client.fail_upload = None
        self.assertEqual(publish.publish(client, f.output), 'published')
        self.assertEqual(client.writes.count('create'), 1)

    def test_changed_tag_or_unowned_release_never_mutated(self):
        f = self.fixture; f.prepare(); client = FakeGitHub(); client.commit = OTHER
        with self.assertRaisesRegex(ValueError, 'Remote tag'): publish.publish(client, f.output)
        self.assertEqual(client.writes, [])
        client.commit = COMMIT; client.record = {'id': 1, 'body': 'A manually created release', 'draft': False}
        with self.assertRaisesRegex(ValueError, 'not owned'): publish.publish(client, f.output)
        self.assertEqual(client.writes, [])

    def test_tag_moving_during_upload_leaves_draft(self):
        f = self.fixture; f.prepare(); client = FakeGitHub(); client.move_after_upload = True
        with self.assertRaisesRegex(ValueError, 'moved during upload'): publish.publish(client, f.output)
        self.assertTrue(client.record['draft']); self.assertNotIn('publish', client.writes)

    def test_public_corruption_and_unknown_user_asset_never_clobbered(self):
        f = self.fixture; f.prepare(); client = FakeGitHub(); publish.publish(client, f.output)
        client.data[f.addon_name] = (1, b'corrupt'); writes = list(client.writes)
        with self.assertRaisesRegex(ValueError, 'Published asset is corrupt'): publish.publish(client, f.output)
        self.assertEqual(client.writes, writes)
        client.data['user-notes.txt'] = (50, b'keep')
        with self.assertRaisesRegex(ValueError, 'user assets'): publish.publish(client, f.output)
        self.assertEqual(client.data['user-notes.txt'][1], b'keep')

    def test_corrupt_prepared_assets_cannot_create_release(self):
        f = self.fixture; f.prepare(); (f.output / f.addon_name).write_bytes(b'bad'); client = FakeGitHub()
        with self.assertRaisesRegex(ValueError, 'differ from checksums'): publish.publish(client, f.output)
        self.assertEqual(client.writes, [])

    def test_draft_changed_by_another_actor_is_not_published(self):
        f = self.fixture; f.prepare(); client = FakeGitHub()
        original = client.release
        calls = 0
        def changed(tag):
            nonlocal calls
            calls += 1
            record = original(tag)
            # Initial lookup, creation response, then post-upload verification.
            if calls == 3:
                record['body'] = 'Manually replaced draft ownership'
            return record
        with patch.object(client, 'release', side_effect=changed):
            with self.assertRaisesRegex(ValueError, 'ownership changed'):
                publish.publish(client, f.output)
        self.assertNotIn('publish', client.writes)

class GitHubLookupTests(unittest.TestCase):
    def client(self):
        return publish.GitHub('example/fixture', 'fixture-token')

    def test_fresh_client_recovers_draft_and_paginates_assets(self):
        client = self.client()
        unrelated = [{'id': i, 'tag_name': 'v0.0.' + str(i)} for i in range(100)]
        draft = {'id': 101, 'tag_name': TAG, 'draft': True}
        first_assets = [{'id': i, 'name': 'asset-' + str(i)} for i in range(100)]
        manual = {'id': 999, 'name': 'manual-notes.txt'}
        responses = [unrelated, [draft], draft.copy(), first_assets, [manual]]
        with patch.object(client, 'request', side_effect=responses) as request:
            record = client.release(TAG)
        self.assertTrue(record['draft'])
        self.assertEqual(record['assets'], first_assets + [manual])
        self.assertEqual([call.args[0] for call in request.call_args_list], [
            '/releases?per_page=100&page=1', '/releases?per_page=100&page=2',
            '/releases/101', '/releases/101/assets?per_page=100&page=1',
            '/releases/101/assets?per_page=100&page=2'])

    def test_duplicate_tag_releases_are_never_adopted(self):
        client = self.client()
        with patch.object(client, 'request', return_value=[{'id': 1, 'tag_name': TAG}, {'id': 2, 'tag_name': TAG}]):
            with self.assertRaisesRegex(ValueError, 'Multiple releases'):
                client.release(TAG)

    def test_missing_tag_returns_none_without_creating(self):
        client = self.client()
        with patch.object(client, 'request', return_value=[]) as request:
            self.assertIsNone(client.release(TAG))
        self.assertEqual(request.call_count, 1)

class RestoreGuideTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.fixture = Fixture(Path(self.tmp.name))
        self.artifact = self.fixture.inputs / 'living-villages-guide'
        for name in ('guide.css', 'showcase.css', 'guide.js'):
            self.fixture.write('guidebook/' + name, (self.artifact / 'guidebook' / name).read_text())
        self.fixture.write('guidebook/content.mjs', '// checkout source')
        self.fixture.write('guidebook/index.html', 'stale tracked generated HTML')
        self.fixture.write('guidebook/assets/obsolete.png', 'stale tracked illustration')

    def snapshot(self):
        guide = self.fixture.root / 'guidebook'
        return {p.relative_to(guide).as_posix(): p.read_bytes() for p in guide.rglob('*') if p.is_file()}

    def test_fresh_checkout_restored_from_verified_artifact_without_rendering(self):
        f = self.fixture
        release.restore_guide(f.root, self.artifact, COMMIT)
        restored = self.snapshot()
        self.assertNotIn('assets/obsolete.png', restored)
        self.assertEqual(restored['Living-Villages-Field-Guide.pdf'], f.pdf)
        self.assertEqual(restored['index.html'], (self.artifact / 'guidebook/index.html').read_bytes())
        self.assertEqual(restored['content.mjs'], b'// checkout source')
        self.assertNotIn('qa/layout.json', restored)
        self.assertEqual(restored['assets/test.png'], b'fixture image')

    def test_wrong_commit_or_version_rejected_before_changing_checkout(self):
        before = self.snapshot()
        for field, value in [('commit', OTHER), ('version', '0.0.0')]:
            with self.subTest(field=field):
                path = self.artifact / 'artifact-manifest.json'
                original = path.read_bytes(); manifest = json.loads(original); manifest[field] = value
                path.write_bytes(release.json_bytes(manifest))
                with self.assertRaises(ValueError): release.restore_guide(self.fixture.root, self.artifact, COMMIT)
                self.assertEqual(before, self.snapshot())
                path.write_bytes(original)

    def test_corrupt_or_unverified_pdf_rejected_before_changing_checkout(self):
        before = self.snapshot()
        f = self.fixture
        f.mutate('living-villages-guide', 'guidebook/Living-Villages-Field-Guide.pdf', lambda data: data + b'changed')
        with self.assertRaisesRegex(ValueError, 'verified proof'):
            release.restore_guide(f.root, self.artifact, COMMIT)
        self.assertEqual(before, self.snapshot())

    def test_artifact_cannot_overwrite_checkout_scripts_or_styles(self):
        before = self.snapshot()
        self.fixture.mutate('living-villages-guide', 'guidebook/guide.js', lambda data: b'// unexpected source code')
        with self.assertRaisesRegex(ValueError, 'source differs'):
            release.restore_guide(self.fixture.root, self.artifact, COMMIT)
        self.assertEqual(before, self.snapshot())

class WorkflowTests(unittest.TestCase):
    def test_only_gated_publish_job_has_write_permission(self):
        source = (ROOT / '.github/workflows/release.yml').read_text()
        self.assertEqual(source.count('contents: write'), 1)
        self.assertIn('needs: [resolve, verify, prepare]', source)
        self.assertIn('needs: [resolve, verify]', source)
        self.assertNotIn('if: always()', source)
        self.assertNotIn('self-hosted', source)
        self.assertIn('cancel-in-progress: false', source)
        self.assertNotIn('secrets: inherit', source)

    def test_reusable_verification_binds_checkout_and_success_artifacts(self):
        source = (ROOT / '.github/workflows/verify.yml').read_text()
        self.assertIn('workflow_call:', source)
        self.assertIn('ref: ${{ inputs.ref || github.sha }}', source)
        self.assertIn('os: [ubuntu-latest, macos-latest]', source)
        self.assertIn('python tools/workflow/development.py run', source)
        execution = (ROOT / 'tools/release/execution.py').read_text()
        self.assertIn("['npm', 'test']", execution)
        self.assertIn("['npm', 'run', 'check']", execution)
        self.assertIn('--kind java', source)
        self.assertIn('execution.py --kind bedrock', source)
        self.assertIn('execution.py --kind java', source)
        self.assertIn('name: java-test-reports-', source)

if __name__ == '__main__': unittest.main()
