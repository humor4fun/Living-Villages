"""Offline native XML fixtures; these are not native execution evidence."""
import copy
import importlib.util
import json
import os
from pathlib import Path
import tempfile
import time
import unittest

spec = importlib.util.spec_from_file_location('required', Path(__file__).resolve().parents[1] / 'verify-required-cases.py')
v = importlib.util.module_from_spec(spec); spec.loader.exec_module(v)


class RequiredTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.reg = self.root / 'java/src/gametest/resources/fabric.mod.json'; self.reg.parent.mkdir(parents=True)
        self.reg.write_text(json.dumps({'entrypoints': {'fabric-gametest': ['a.A']}}))
        self.src = self.root / 'java/src/gametest/java/a/A.java'; self.src.parent.mkdir(parents=True)
        self.src.write_text('package a; public class A implements FabricGameTest { @GameTest(templateName="empty") public void first() {} @GameTest() public void second() {} }')
        self.unit = self.root / 'Unit.java'; self.unit.write_text('package a; class Unit { @Test void one() {} }')
        self.manifest = v.inventory(self.root, ['Unit.java'])
        self.start = time.time() - 1
        self.server = self.root / 'server.xml'; self.units = self.root / 'unit.xml'
        self.server.write_text('<testsuite tests="2"><testcase name="a.first"/><testcase name="a.second"/></testsuite>')
        self.units.write_text('<testsuite tests="1"><testcase classname="a.Unit" name="one()"/></testsuite>')

    def reports(self):
        return [{'kind': k, 'path': str(p), 'sha256': v.sha(p)} for k, p in [('server', self.server), ('unit', self.units)]]

    def check(self): return v.verify(self.root, self.manifest, self.reports(), self.start)

    def test_valid_combined(self): self.assertEqual(self.check()['required_cases'], 3)

    def test_comments_strings_and_class_collisions(self):
        text = self.src.read_text()
        self.src.write_text(text.replace('public class A', '// @GameTest() public void phantom() {}\npublic class A')
            .replace('implements FabricGameTest {', 'implements FabricGameTest { String url="https://example.invalid"; String fake="@GameTest() public void fake() {}";'))
        self.manifest = v.inventory(self.root, ['Unit.java'])
        self.assertEqual(self.check()['required_cases'], 3)
        other = self.src.parent / 'B.java'
        other.write_text('package b; class B implements FabricGameTest { @GameTest() public void first() {} }')
        self.reg.write_text('{"entrypoints":{"fabric-gametest":["a.A","b.B"]}}')
        self.manifest = v.inventory(self.root, ['Unit.java'])
        # Unqualified results cannot borrow a matching method from another class.
        self.server.write_text('<testsuite><testcase name="first"/><testcase name="a.second"/><testcase name="b.first"/></testsuite>')
        with self.assertRaises(ValueError): self.check()

    def test_missing_duplicate_failed_skipped_contradictory_truncated_collision(self):
        variants = ['<testsuite/>', '<testsuite><testcase name="a.first"/></testsuite>',
            '<testsuite><testcase name="a.first"/><testcase name="a.first"/><testcase name="a.second"/></testsuite>',
            '<testsuite><testcase name="a.first"><failure/></testcase><testcase name="a.second"/></testsuite>',
            '<testsuite><testcase name="a.first" status="skipped"/><testcase name="a.second"/></testsuite>',
            '<testsuite failures="1"><testcase name="a.first"/><testcase name="a.second"/></testsuite>',
            '<testsuite tests="3"><testcase name="a.first"/><testcase name="a.second"/></testsuite>',
            '<testsuite><testcase name="b.first"/><testcase name="a.second"/></testsuite>', '<testsuite>']
        for tag in ('failure', 'error', 'skipped'):
            variants.append('<testsuite><testcase name="a.first"><' + tag + '/></testcase><testcase name="a.second"/></testsuite>')
        for raw in variants:
            self.server.write_text(raw)
            with self.subTest(raw=raw), self.assertRaises((ValueError, v.ET.ParseError)): self.check()

    def test_drift_stale_hash_duplicate_inventory(self):
        rows = self.reports()
        rows[0]['sha256'] = '0' * 64
        with self.assertRaises(ValueError): v.verify(self.root, self.manifest, rows, self.start)
        with self.assertRaises(ValueError): v.verify(self.root, self.manifest, self.reports() * 2, self.start)
        os.utime(self.server, (1, 1))
        with self.assertRaises(ValueError): self.check()
        self.reg.write_text('{"entrypoints":{"fabric-gametest":["a.A","a.A"]}}')
        with self.assertRaises(ValueError): self.check()
        self.reg.write_text('{"entrypoints":{"fabric-gametest":["a.A"]}}')
        self.src.write_text(self.src.read_text().replace('second', 'FIRST'))
        with self.assertRaises(ValueError): self.check()
        bad = copy.deepcopy(self.manifest); bad['cases'].pop()
        with self.assertRaises(ValueError): v.verify(self.root, bad, self.reports(), self.start)


if __name__ == '__main__': unittest.main()
