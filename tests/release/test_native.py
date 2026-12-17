"""Tiny REAL Git/native producer fixtures; no compiler or release packager runs."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'tools/release'))
import native
import prepare


class NativeInputTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name) / 'source'; self.root.mkdir()
        self.state = self.root / native.STATE
        self.write('.gitignore', 'java/build/\njava/src/generated/\n.build-cache/\n')
        self.write('java/src/main/java/Fixture.java', 'class Fixture {}')
        self.write('java/src/main/resources/fabric.mod.json', '{}')
        self.write('java/licenses/fixture.txt', 'fixture license')
        self.write('NOTICE', 'fixture notice')
        self.dep = Path(self.tmp.name) / 'pinned-1.jar'; self.dep.write_bytes(b'fake pinned input')
        self.write('java/licenses/interpreter-dependencies.json', json.dumps({'artifacts': [
            {'artifact': self.dep.name, 'bytes': self.dep.stat().st_size, 'sha256': prepare.sha256(self.dep.read_bytes())}]}))
        self.git('init', '-q'); self.git('add', '.')
        self.git('-c', 'user.name=Offline Fixture', '-c', 'user.email=fixture@example.invalid', 'commit', '-qm', 'native fixture')

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], text=True).strip()

    def write(self, name, data):
        path = self.root / name; path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data.encode() if isinstance(data, str) else data); return path

    def fake_producers(self):
        # These are tiny controlled fake producer trees, not generated game assets.
        generated = {'data/fixture.json': b'{"canonical":true}'}
        for name, data in generated.items(): self.write(native.TREES['generated'] + '/' + name, data)
        self.write('java/build/lv-generated.json', json.dumps({n: prepare.sha256(b) for n, b in generated.items()}))
        native.snapshot(self.root, self.state, 'generated')
        self.write(native.TREES['compiler'] + '/example/Fixture.class', b'fake named class')
        native.compiler_inputs(self.root, self.state, [str(self.root/'java/src/main/java/Fixture.java')])
        native.snapshot(self.root, self.state, 'compiler')
        for name, data in {**generated, 'fabric.mod.json': b'{"version":"fixture"}'}.items():
            self.write(native.TREES['resources'] + '/' + name, data)
        native.snapshot(self.root, self.state, 'resources', {'fabric.mod.json': str(self.root/'java/src/main/resources/fabric.mod.json'), **{n: str(self.root/native.TREES['generated']/n) for n in generated}})

    def fake_archives(self):
        entries = {}
        for kind in ['compiler', 'resources']:
            folder = self.root / native.TREES[kind]
            for path in folder.rglob('*'):
                if path.is_file(): entries[path.relative_to(folder).as_posix()] = str(path)
        entries['META-INF/fixture-license'] = str(self.root / 'java/licenses/fixture.txt')
        entries['NOTICE_LivingVillages'] = str(self.root / 'NOTICE')
        named = self.root / 'java/build/dev.jar'
        named.write_bytes(prepare.zip_bytes({'META-INF/MANIFEST.MF': b'fixture manifest', **{n: Path(p).read_bytes() for n, p in entries.items()}}))
        native.named_jar(self.root, self.state, named, entries)
        nested = self.root / 'java/build/nested'; nested.mkdir()
        # Loom may transform nesting metadata: output need not equal pinned input.
        (nested / self.dep.name).write_bytes(b'fake transformed pinned dependency')
        native.nested(self.root, self.state, nested, [str(self.dep)])
        native.remap_inputs(self.root, self.state, named, [str(nested / self.dep.name)])
        final = self.root / 'java/build/libs/release.jar'; final.parent.mkdir()
        final.write_bytes(prepare.zip_bytes({'example/Remapped.class': b'fake DIFFERENT remapped class', 'fabric.mod.json': b'fixture'}))
        native.remap_output(self.root, self.state, final)
        return final, named, nested

    def test_initial_ignored_extras_in_all_consumed_output_trees_cannot_pass(self):
        for kind, folder in native.TREES.items():
            with self.subTest(kind=kind), tempfile.TemporaryDirectory() as tmp:
                # One fresh state per attempt; reset cleans stale trees before producers.
                self.state = Path(tmp) / 'state'
                self.write(folder + '/extra.txt', 'ignored stale extra')
                self.assertEqual(self.git('status', '--porcelain'), '')
                native.reset(self.root, self.state)
                self.assertFalse((self.root / folder / 'extra.txt').exists())
                self.fake_producers(); self.fake_archives()
                with self.assertRaisesRegex(ValueError, 'Unknown stale native input'):
                    native.verify(self.root, self.state)
                # Remove all fixture outputs before the next initial-state case.
                import shutil
                shutil.rmtree(self.root / 'java/build'); shutil.rmtree(self.root / 'java/src/generated')

    def test_gate_created_generated_resource_rejected_before_resource_snapshot(self):
        native.reset(self.root, self.state); self.fake_producers()
        self.write(native.TREES['generated'] + '/extra.txt', 'injected after canonical writer')
        with self.assertRaisesRegex(ValueError, 'canonical generated resource'):
            native.snapshot(self.root, self.state, 'generated')

    def test_gate_created_resource_and_class_extras_after_producer_are_rejected(self):
        native.reset(self.root, self.state); self.fake_producers()
        for kind in ['resources', 'compiler']:
            with self.subTest(kind=kind):
                path = self.write(native.TREES[kind] + '/extra.class', 'not emitted by owning producer')
                with self.assertRaisesRegex(ValueError, 'producer output changed'):
                    native.check_trees(self.root, self.state)
                path.unlink()

    def test_resource_copy_inventory_rejects_extra_before_snapshot(self):
        native.reset(self.root, self.state); self.fake_producers()
        self.write(native.TREES['resources'] + '/extra.txt', 'not in copy spec')
        with self.assertRaisesRegex(ValueError, 'resource producer output'):
            native.snapshot(self.root, self.state, 'resources', ['fabric.mod.json', 'data/fixture.json'])

    def test_freshness_check_rejects_preexisting_compiler_output(self):
        self.write(native.TREES['compiler'] + '/Stale.class', 'stale')
        self.assertTrue(native.inventory(self.root / native.TREES['compiler']))
        native.reset(self.root, self.state)
        self.assertEqual(native.inventory(self.root / native.TREES['compiler']), {})

    def test_legitimate_generated_outputs_and_fresh_named_to_remapped_chain_pass(self):
        # Old canonical paths may exist; their old bytes are discarded, not trusted.
        self.write(native.TREES['generated'] + '/data/fixture.json', 'old bytes')
        self.write(native.TREES['compiler'] + '/example/Fixture.class', 'old bytes')
        self.write(native.TREES['resources'] + '/fabric.mod.json', 'old bytes')
        native.reset(self.root, self.state); self.fake_producers()
        final, _, _ = self.fake_archives()
        self.assertEqual(native.verify(self.root, self.state)['sha256'], prepare.sha256(final.read_bytes()))

    def test_unknown_named_jar_input_and_post_remap_mutation_fail(self):
        native.reset(self.root, self.state); self.fake_producers()
        final, named, _ = self.fake_archives()
        unknown = self.write('java/build/unknown.txt', 'outside compiler/resource producer')
        with self.assertRaisesRegex(ValueError, 'Unexpected named JAR input'):
            native.named_jar(self.root, self.state, named, {'extra.txt': str(unknown)})
        final.write_bytes(final.read_bytes() + b'changed')
        with self.assertRaisesRegex(ValueError, 'artifact changed'):
            native.verify(self.root, self.state)

    def test_changed_or_extra_included_dependencies_and_nested_outputs_fail(self):
        native.reset(self.root, self.state); self.fake_producers()
        _, named, nested = self.fake_archives()
        (nested / 'extra.jar').write_bytes(b'not from producer')
        with self.assertRaisesRegex(ValueError, 'dependency outputs changed'):
            native.remap_inputs(self.root, self.state, named, [str(nested / self.dep.name)])
        (nested / 'extra.jar').unlink(); self.dep.write_bytes(b'tampered')
        with self.assertRaisesRegex(ValueError, 'pinned bytes'):
            native.remap_inputs(self.root, self.state, named, [str(nested / self.dep.name)])

    def test_shared_exporter_writer_records_exact_emissions_and_cleans_old_tree(self):
        module = (Path(__file__).resolve().parents[2] / 'tools/java/generated-output.mjs').as_uri()
        self.write('java/src/generated/resources/extra.txt', 'stale')
        script = ("import {beginGenerated,writeGenerated,finishGenerated} from '" + module + "';"
                  "beginGenerated();writeGenerated('data/tiny.json','fixture');"
                  "writeGenerated('assets/tiny.png',Buffer.from([1,2,3]));finishGenerated();")
        subprocess.run(['node','--input-type=module','-e',script],cwd=self.root,check=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        self.assertEqual(set(native.generated(self.root)), {'data/tiny.json','assets/tiny.png'})
        self.write('java/src/generated/resources/extra.txt', 'added after writer')
        with self.assertRaisesRegex(ValueError, 'canonical generated resource'):
            native.generated(self.root)

    def test_cleanup_rejects_tracked_outputs_and_symlink_ancestors(self):
        self.write('java/src/generated/resources/tracked.txt', 'authored by mistake')
        self.git('add','-f','java/src/generated/resources/tracked.txt')
        self.git('-c','user.name=Offline Fixture','-c','user.email=fixture@example.invalid','commit','-qm','tracked output fixture')
        with self.assertRaisesRegex(ValueError, 'tracked native inputs'):
            native.reset(self.root,self.state)

    def test_compiler_sources_and_license_inputs_must_be_head_authored(self):
        native.reset(self.root, self.state)
        extra = self.write('java/build/generated/Extra.java', 'class Extra {}')
        with self.assertRaisesRegex(ValueError, 'Unexpected compiler source input'):
            native.compiler_inputs(self.root,self.state,[str(extra)])
        self.fake_producers(); _, named, _ = self.fake_archives()
        license = self.write('java/licenses/__pycache__/extra.txt', 'ignored authored license extra')
        with self.assertRaisesRegex(ValueError, 'Unexpected named JAR input'):
            native.named_jar(self.root,self.state,named,{'META-INF/extra':str(license)})

    def test_native_hooks_require_fixed_fresh_gates_and_real_task_boundaries(self):
        import execution
        self.assertIn('clean', execution.GATES['java'][1]); self.assertIn('--no-build-cache', execution.GATES['java'][1])
        hooks = (Path(__file__).resolve().parents[2] / 'tools/java/release-inputs.gradle').read_text()
        for task in ['compileJava', 'processResources', 'jar', 'processIncludeJars', 'remapJar']:
            self.assertIn("tasks.named('" + task + "')", hooks)
        self.assertIn('eachFile', hooks); self.assertIn("evidence('remap-inputs'", hooks)
