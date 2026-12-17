"""Static/synthetic issue269 checks: never execute npm, Node, or capture."""
import copy
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
import types
import unittest
from unittest.mock import patch

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE))
import canonical_plan as p


class PlanTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='lv-plan-')
        self.addCleanup(self.tmp.cleanup)
        self.home = Path(self.tmp.name)
        self.root = self.home / 'checkout'; self.root.mkdir()
        for rel in p.HELPERS:
            path = self.root / rel; path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text('# synthetic tracked helper ' + rel)
        (self.root / 'tests').mkdir()
        (self.root / 'tests/a.test.js').write_text('// synthetic, never executed')
        (self.root / 'tests/inventory.json').write_text('[{"path":"tests/a.test.js","weight":1}]')
        self.git('init', '-q'); self.git('add', '.')
        self.git('-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.invalid', 'commit', '-qm', 'fixture')
        head = p.c.r.source_identity(self.root)['head']
        self.node = self.home / 'node'; self.node.write_text('synthetic node bytes')
        self.npm = self.home / 'npm.js'; self.npm.write_text('synthetic npm bytes')
        self.guard = self.home / 'guard.json'
        self.guard.write_text(json.dumps({'version': 1, 'roots': [], 'files': [str(self.node), str(self.npm)],
            'inventory': [{'path': str(x), 'kind': 'file', 'sha256': p.c.r.digest(x)} for x in (self.node, self.npm)]}))
        self.spec = {'cwd': str(self.root), 'base': {'ref': head, 'commit': head}, 'dependencies': {},
            'guards': [{'manifest': str(self.guard), 'sha256': p.c.r.digest(self.guard)}],
            'node': str(self.node), 'npm_cli': str(self.npm), 'run_id': 'synthetic-plan',
            'not_before': time.time() - 1, 'timeout': 2, 'cleanup_timeout': 1,
            'per_stream_limit_bytes': 1000, 'total_limit_bytes': 2000,
            'bindings': {str(x): p.c.r.digest(x) for x in (self.node, self.npm, self.guard)}}
        self.which = patch.object(p.c.shutil, 'which', side_effect=lambda name:
            str(self.node) if name == 'node' else shutil_which(name))
        self.which.start(); self.addCleanup(self.which.stop)
        self.capture = patch.object(p.c.observe, 'observe', side_effect=AssertionError('No capture permitted'))
        self.capture.start(); self.addCleanup(self.capture.stop)
        self.output = self.home / 'prepared'
        self.w = p.workflow_module()

    def git(self, *args):
        subprocess.run(['git', '-C', str(self.root), *args], check=True, stdout=subprocess.DEVNULL,
                       stderr=subprocess.PIPE, timeout=5)

    def prepare(self):
        return p.prepare(self.spec, self.output)

    def freeze(self, extra=()):
        tools = [str(self.output / 'canonical.json'), *self.spec['bindings'], *extra]
        args = types.SimpleNamespace(root=str(self.root), state=str(self.home / 'freeze'),
            plan=str(self.output / 'workflow-plan.json'), tool=tools, tool_root=str(self.home),
            tool_binding=None, runtime=[], dependency=[], base=self.spec['base']['ref'])
        self.w.freeze(args)
        path = self.home / 'freeze/freeze.json'
        return path, p.c.r.digest(path)

    def test_checkout_helpers_copied_immutable_config_and_guards(self):
        result = self.prepare()
        freeze, sha = self.freeze()
        frozen = json.loads(freeze.read_text())
        self.assertNotEqual(frozen['plan'][0]['argv'][4], result['plan'])
        self.assertEqual(frozen['plan'][0]['argv'][1], str(self.root / p.HELPERS[0]))
        popen = subprocess.Popen
        def git_only(argv, *args, **kwargs):
            self.assertEqual(argv[0], 'git', 'Static validation attempted a non-Git process')
            return popen(argv, *args, **kwargs)
        with patch.object(subprocess, 'Popen', side_effect=git_only):
            self.assertEqual(p.validate(freeze, sha)['status'], 'static_validated')
        self.assertFalse((self.output / 'capture').exists())
        self.assertEqual(result['source'], p.c.r.source_identity(self.root))

    def test_old_tool_copy_mismatch_rejected_without_launch(self):
        self.prepare()
        freeze, sha = self.freeze([str(self.root / p.HELPERS[0])])
        with self.assertRaisesRegex(ValueError, 'Copied checkout helper'):
            p.validate(freeze, sha)

    def test_exclusive_output_and_input_hash(self):
        self.prepare()
        original = (self.output / 'canonical.json').read_bytes()
        with self.assertRaises(FileExistsError): self.prepare()
        self.assertEqual((self.output / 'canonical.json').read_bytes(), original)
        with self.assertRaisesRegex(ValueError, 'Plan hash'):
            p.c.load(self.output / 'canonical.json', '0' * 64)
        with self.assertRaisesRegex(ValueError, 'duplicate JSON'):
            raw = self.home / 'duplicate.json'; raw.write_text('{"cwd":1,"cwd":2}')
            p.c.load(raw, p.c.r.digest(raw))

    def test_stale_source_runtime_guard_and_helper(self):
        self.prepare()
        plan = json.loads((self.output / 'canonical.json').read_text())
        for file in (self.root / 'tests/a.test.js', self.node, self.guard, self.root / p.HELPERS[1]):
            with self.subTest(file=file):
                original = file.read_bytes(); file.write_bytes(original + b'changed')
                with self.assertRaises(ValueError): p.check(plan)
                file.write_bytes(original)
        for mutate in (lambda x: x['base'].update(ref='HEAD'),
                       lambda x: x['base'].update(ref='0' * 40, commit='0' * 40),
                       lambda x: x['guards'].append(x['guards'][0]),
                       lambda x: x['bindings'].pop(str(self.root / p.HELPERS[0])),
                       lambda x: x.update(inventory=[]),
                       lambda x: x.update(timeout=float('inf'))):
            bad = copy.deepcopy(plan); mutate(bad)
            with self.assertRaises((ValueError, subprocess.CalledProcessError)): p.check(bad)
        with patch.dict('os.environ', {'NODE_OPTIONS': '--inspect'}):
            with self.assertRaisesRegex(ValueError, 'Node environment'): p.check(plan)
        duplicate = self.home / 'canonical.py'; duplicate.write_text('duplicate')
        plan['bindings'][str(duplicate)] = p.c.r.digest(duplicate)
        with self.assertRaisesRegex(ValueError, 'Conflicting copied helper'): p.check(plan)

    def test_changed_frozen_argv_config_and_binding_closure(self):
        self.prepare()
        freeze, sha = self.freeze()
        good = json.loads(freeze.read_text())
        for mutate in (lambda x: x['plan'][0]['argv'].__setitem__(1, '/wrong/canonical.py'),
                       lambda x: x['plan'][1]['argv'].__setitem__(8, '/wrong/output'),
                       lambda x: x['plan'][0]['argv'].__setitem__(4, '/wrong/config')):
            bad = copy.deepcopy(good); mutate(bad)
            # A re-sealed workflow still must pass the actual argv checker.
            bad['manifest_sha256'] = self.w.digest({'binding': bad['binding'], 'plan': bad['plan'],
                                                   'environment': bad['environment']})
            freeze.write_text(json.dumps(bad))
            with self.assertRaises(ValueError): p.validate(freeze, p.c.r.digest(freeze))
        freeze.write_text(json.dumps(good))
        config = Path(good['plan'][0]['argv'][4]); original = config.read_bytes()
        config.chmod(0o600); config.write_bytes(original + b' ')
        with self.assertRaises(ValueError): p.validate(freeze, p.c.r.digest(freeze))

    def test_missing_guard_binding_and_unbound_actual_config(self):
        del self.spec['bindings'][str(self.guard)]
        with self.assertRaisesRegex(ValueError, 'Unbound guard'): self.prepare()
        self.spec['bindings'][str(self.guard)] = p.c.r.digest(self.guard)
        self.prepare()
        # Freeze a plan that leaves the original config outside its tools.
        self.w.freeze(types.SimpleNamespace(root=str(self.root), state=str(self.home / 'freeze'),
            plan=str(self.output / 'workflow-plan.json'), tool=[], tool_root=None,
            tool_binding=None, runtime=[], dependency=[], base=self.spec['base']['ref']))
        freeze = self.home / 'freeze/freeze.json'
        with self.assertRaisesRegex(ValueError, 'Unbound actual config'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_invalid_guard_missing_runtime_and_dependency(self):
        self.prepare()
        plan = json.loads((self.output / 'canonical.json').read_text())
        bad = copy.deepcopy(plan); del bad['bindings'][str(self.node)]
        with self.assertRaisesRegex(ValueError, 'Unbound runtime'): p.check(bad)
        bad = copy.deepcopy(plan)
        bad['dependencies'] = {'dep': {'ref': 'HEAD', 'commit': plan['source']['head']}}
        with self.assertRaisesRegex(ValueError, 'literal'): p.check(bad)
        bad = copy.deepcopy(plan); bad['guards'][0]['sha256'] = '0' * 64
        with self.assertRaises(ValueError): p.check(bad)
        # Unsupported guard schema fails even when its new bytes are explicitly bound.
        self.guard.write_text('{"version":99,"roots":[],"files":[],"inventory":[]}')
        bad = copy.deepcopy(plan); sha = p.c.r.digest(self.guard)
        bad['guards'][0]['sha256'] = sha; bad['bindings'][str(self.guard)] = sha
        with self.assertRaisesRegex(ValueError, 'unsupported version'): p.check(bad)

    def test_output_cannot_dirty_checkout_or_follow_symlink(self):
        with self.assertRaisesRegex(ValueError, 'ignored or outside'):
            p.prepare(self.spec, self.root / 'untracked-evidence')
        self.assertFalse((self.root / 'untracked-evidence').exists())
        link = self.home / 'link'; link.symlink_to(self.root, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, 'symlink ancestor'):
            p.prepare(self.spec, link / 'evidence')

    def test_outer_closure_requires_every_runtime_binding(self):
        self.prepare()
        # A perfectly valid workflow freeze can still omit canonical runtime bindings.
        self.w.freeze(types.SimpleNamespace(root=str(self.root), state=str(self.home / 'freeze'),
            plan=str(self.output / 'workflow-plan.json'), tool=[str(self.output / 'canonical.json')],
            tool_root=str(self.home), tool_binding=None, runtime=[], dependency=[], base=self.spec['base']['ref']))
        freeze = self.home / 'freeze/freeze.json'
        with self.assertRaisesRegex(ValueError, 'Incomplete workflow binding closure'):
            p.validate(freeze, p.c.r.digest(freeze))

    def test_same_source_dependencies_and_fresh_output_required(self):
        head = self.spec['base']['ref']
        self.spec['dependencies'] = {'exact': {'ref': head, 'commit': head}}
        self.prepare()
        # Outer freeze that drops a canonical dependency is rejected.
        freeze, sha = self.freeze()
        with self.assertRaisesRegex(ValueError, 'dependency mismatch'): p.validate(freeze, sha)
        frozen = json.loads(freeze.read_text())
        frozen['dependency_refs'] = {'exact': head}
        frozen['binding'] = self.w.snapshot(frozen)
        frozen['manifest_sha256'] = self.w.digest({'binding': frozen['binding'], 'plan': frozen['plan'],
                                                 'environment': frozen['environment']})
        freeze.write_text(json.dumps(frozen))
        self.assertEqual(p.validate(freeze, p.c.r.digest(freeze))['status'], 'static_validated')
        (self.output / 'capture').mkdir()
        with self.assertRaisesRegex(ValueError, 'fresh'): p.validate(freeze, p.c.r.digest(freeze))


shutil_which = shutil.which
if __name__ == '__main__': unittest.main()
