"""Focused Java dispatch/source guards, NOT SDK compilation or native execution."""
import importlib.util
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[3]
SOURCE = ROOT / 'java/src/main/java/com/humor4fun/livingvillages/RouteEntityIO.java'
spec = importlib.util.spec_from_file_location('entity_dispatch_views', ROOT / 'tools/java/verify-required-cases.py')
views = importlib.util.module_from_spec(spec)
spec.loader.exec_module(views)


def block(code, start):
    depth = 1
    for end in range(start + 1, len(code)):
        depth += (code[end] == '{') - (code[end] == '}')
        if not depth:
            return code[start + 1:end], end
    raise AssertionError('Unclosed Java body')


def methods(source):
    code, _ = views.java_views(source)
    result = {}
    for match in re.finditer(r'static\s+NbtCompound\s+(persistEntity|persistPhysical|persist|admitItem)\s*'
                             r'\(([^)]*)\)\s*throws\s+IOException\s*\{', code):
        params = match[2].split(',')
        body, _ = block(code, match.end() - 1)
        result[match[1], len(params)] = (params, body)
    return code, result


def arguments(code, name):
    match = re.search(r'\breturn\s+' + name + r'\s*\(', code)
    if not match:
        raise AssertionError('Missing dispatch ' + name)
    start = match.end(); depth = 0; args = []
    for end in range(start, len(code)):
        char = code[end]
        if char == ')' and not depth:
            args.append(code[start:end].strip()); return args
        if char == ',' and not depth:
            args.append(code[start:end].strip()); start = end + 1
        else:
            depth += (char in '({[') - (char in ')}]')
    raise AssertionError('Unclosed dispatch arguments')


class EntityDispatchTests(unittest.TestCase):
    def setUp(self):
        self.source = SOURCE.read_text()
        self.code, self.methods = methods(self.source)

    def test_every_native_entity_dispatch_supplies_its_declared_proof_policy(self):
        params, core = self.methods['persistEntity', 5]
        self.assertRegex(params[-1], r'\bboolean\s+physical\b')
        self.assertEqual(arguments(self.methods['persist', 5][1], 'persistEntity'),
                         ['world', 'worker', 'hook', 'detached', 'physical'])
        item = arguments(self.methods['admitItem', 4][1], 'persistEntity')
        self.assertEqual(len(item), 5)
        self.assertEqual(item[:3], ['world', 'item', 'hook'])
        self.assertEqual(item[-1], 'false')
        self.assertIn('nbt.copyFrom(after)', re.sub(r'\s+', '', item[3]))

    def test_default_and_clearing_worker_overloads_keep_distinct_explicit_policies(self):
        self.assertEqual(arguments(self.methods['persist', 3][1], 'persist'),
                         ['world', 'worker', 'hook', 'null'])
        self.assertEqual(arguments(self.methods['persist', 4][1], 'persist'),
                         ['world', 'worker', 'hook', 'detached', 'false'])
        self.assertEqual(arguments(self.methods['persistPhysical', 4][1], 'persist'),
                         ['world', 'worker', 'hook', 'detached', 'true'])
        worker = self.methods['persist', 5][1]
        self.assertLess(worker.index('validate(world, worker)'), worker.index('persistEntity'))

    def test_force_read_cannot_disappear_or_escape_its_parameter_scope(self):
        core = self.methods['persistEntity', 5][1]
        guard = re.search(r'if\s*\(physical\)\s*\{', core)
        self.assertIsNotNone(guard)
        proof, end = block(core, guard.end() - 1)
        compact = re.sub(r'\s+', '', proof)
        self.assertIn('!GraveDisk.chunk(world,pos,true).equals(snapshot)', compact)
        self.assertIn('thrownewIOException(', compact)
        self.assertNotIn('GraveDisk.chunk', core[:guard.start()] + core[end + 1:])
        self.assertLess(end, core.index('return saved.getList'))
        self.assertIn('entity-region-force-read", false', self.source)
        self.assertIn('entity-region-force-read", true', self.source)
        self.assertIn('if (!saved.equals(snapshot))', self.source)


if __name__ == '__main__':
    unittest.main()
