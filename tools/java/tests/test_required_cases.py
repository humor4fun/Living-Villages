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


class FabricReportTests(unittest.TestCase):
    """Real archived report shape; only temporary synthetic Java inventory, no native launch."""
    FIXTURES = Path(__file__).resolve().parent / 'fixtures/native-required'
    METHODS = (
        'storekeeperMergeRejectsMetadataChangesCrossChunkInputsAndFullOutputRetainsCustody',
        'storekeeperSameChunkMergeEveryExtractionAndAdmissionFaultRestartAndThirdRecipient',
    )

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.reg = self.root / 'java/src/gametest/resources/fabric.mod.json'
        self.reg.parent.mkdir(parents=True)
        self.classes = []
        self.add_source('com.humor4fun.livingvillages.CustodyGameTests', self.METHODS)
        self.report = self.root / 'report.xml'
        self.start = time.time() - 1

    def add_source(self, clazz, methods, kind='server'):
        package, short = clazz.rsplit('.', 1)
        path = self.root / ('java/src/gametest/java/' + clazz.replace('.', '/') + '.java')
        path.parent.mkdir(parents=True, exist_ok=True)
        annotation = 'GameTest()' if kind == 'server' else 'Test'
        path.write_text('package ' + package + '; public class ' + short +
                        (' implements FabricGameTest' if kind == 'server' else '') + ' {' +
                        ''.join('@' + annotation + ' public void ' + name + '() {}' for name in methods) + '}')
        if kind == 'server':
            self.classes.append(clazz)
            self.reg.write_text(json.dumps({'entrypoints': {'fabric-gametest': self.classes}}))
        return path.relative_to(self.root).as_posix()

    def load_fixture(self, name):
        self.report.write_bytes((self.FIXTURES / ('fabric-empty-' + name + '.xml')).read_bytes())

    def verify(self, units=()):
        return v.verify(self.root, v.inventory(self.root, units),
                        [{'kind': 'server', 'path': str(self.report), 'sha256': v.sha(self.report)}], self.start)

    def test_observed_template_qualified_success(self):
        self.load_fixture('success')
        self.assertEqual(self.verify()['required_cases'], 2)

    def test_actual_farmer_failure_is_still_failure(self):
        self.add_source('com.humor4fun.livingvillages.VillageGameTests', ['farmerUsesRealSeedsWaterAndHoe'])
        self.load_fixture('failed')
        self.assertIn('Farm needs clear loaded ground', self.report.read_text())
        with self.assertRaisesRegex(ValueError, 'Unsuccessful case'): self.verify()

    def test_duplicate_and_mismatched_qualified_identity(self):
        for fixture in ('duplicate', 'mismatch'):
            self.load_fixture(fixture)
            with self.subTest(fixture=fixture), self.assertRaises(ValueError): self.verify()

    def test_ambiguous_short_class_identity(self):
        self.add_source('another.package.CustodyGameTests', [self.METHODS[0]])
        self.load_fixture('ambiguous')
        with self.assertRaisesRegex(ValueError, 'ambiguous'): self.verify()

    def test_template_requires_exact_qualified_identity_and_supported_value(self):
        for name in (self.METHODS[0].lower(), 'prefix.custodygametests.' + self.METHODS[0].lower(),
                     'custodygametests.' + self.METHODS[0].lower() + 'suffix'):
            self.load_fixture('success')
            xml = v.ET.parse(self.report); xml.getroot()[0].set('name', name); xml.write(self.report)
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, 'unexpected'): self.verify()
        for clazz in ('unknown:empty', 'fabric-gametest-api-v1:other', 'UnknownJavaClass'):
            self.load_fixture('success')
            xml = v.ET.parse(self.report); xml.getroot()[0].set('classname', clazz); xml.write(self.report)
            with self.subTest(clazz=clazz), self.assertRaisesRegex(ValueError, 'unexpected'): self.verify()

    def test_template_does_not_relax_unit_identity(self):
        unit = self.add_source('example.Unit', ['one'], kind='unit')
        self.load_fixture('success')
        path = self.root / 'unit.xml'
        path.write_text('<testsuite><testcase classname="fabric-gametest-api-v1:empty" name="unit.one"/></testsuite>')
        rows = [{'kind': kind, 'path': str(p), 'sha256': v.sha(p)} for kind, p in
                [('server', self.report), ('unit', path)]]
        with self.assertRaisesRegex(ValueError, 'unexpected'):
            v.verify(self.root, v.inventory(self.root, [unit]), rows, self.start)

    def test_real_shape_missing_stale_changed_report_and_failed_status(self):
        self.load_fixture('success')
        rows = [{'kind': 'server', 'path': str(self.report), 'sha256': v.sha(self.report)}]
        self.report.write_text(self.report.read_text() + '\n')
        with self.assertRaisesRegex(ValueError, 'changed'):
            v.verify(self.root, v.inventory(self.root), rows, self.start)
        self.load_fixture('success'); os.utime(self.report, (1, 1))
        with self.assertRaisesRegex(ValueError, 'Stale'): self.verify()
        self.load_fixture('success')
        xml = v.ET.parse(self.report); xml.getroot().remove(xml.getroot()[1]); xml.write(self.report)
        with self.assertRaisesRegex(ValueError, 'Missing/duplicate'): self.verify()
        self.load_fixture('success')
        xml = v.ET.parse(self.report); xml.getroot()[0].set('status', 'failed'); xml.write(self.report)
        with self.assertRaisesRegex(ValueError, 'Unsuccessful'): self.verify()


class JunitSignatureTests(unittest.TestCase):
    FIXTURES = Path(__file__).resolve().parent / 'fixtures/native-required'

    def setUp(self):
        RequiredTests.setUp(self)
        self.units = []
        self.unit_reports = []
        for short in ('FarmerPlanTest', 'ServiceOrdersTest'):
            source = self.root / (short + '.java')
            source.write_bytes((self.FIXTURES / ('junit-' + short + '.java.txt')).read_bytes())
            self.units.append(source.name)
            report = self.root / (short + '.xml')
            report.write_bytes((self.FIXTURES / ('junit-' + short + '.xml')).read_bytes())
            self.unit_reports.append(report)
        self.manifest = v.inventory(self.root, self.units)

    def reports(self):
        return [{'kind': kind, 'path': str(path), 'sha256': v.sha(path)} for kind, path in
                [('server', self.server), *[('unit', path) for path in self.unit_reports]]]

    def check(self): return v.verify(self.root, self.manifest, self.reports(), self.start)

    def alter_path_case(self, change):
        xml = v.ET.parse(self.unit_reports[0])
        case = next(c for c in xml.getroot().iter('testcase') if c.get('name').endswith('(Path)'))
        change(xml.getroot(), case)
        xml.write(self.unit_reports[0])

    def test_both_real_injected_displays_and_noarg_cases(self):
        self.assertEqual(self.check()['required_cases'], 13)  # 11 units and 2 server fixtures.
        units = [c for c in self.manifest['cases'] if c['kind'] == 'unit']
        injected = [c for c in units if c['parameter_types']]
        self.assertEqual(len(injected), 2)
        self.assertTrue(all(c['parameter_types'] == ['java.nio.file.Path'] and
                            c['display_name'] == c['name'] + '(Path)' for c in injected))
        self.assertTrue(all(c['display_name'] == c['name'] + '()' for c in units if not c['parameter_types']))

    def test_wrong_omitted_extra_or_qualified_display_types_rejected(self):
        path = self.unit_reports[0]; original = path.read_bytes()
        for suffix in ('()', '', '(File)', '(String)', '(Path, Path)', '(java.nio.file.Path)', '(path)', '(Path[])'):
            path.write_bytes(original)
            self.alter_path_case(lambda root, case: case.set('name', case.get('name').split('(')[0] + suffix))
            with self.subTest(suffix=suffix), self.assertRaisesRegex(ValueError, 'unexpected'): self.check()

    def test_wrong_class_duplicate_missing_and_failed_unit_rejected(self):
        path = self.unit_reports[0]; original = path.read_bytes()
        for action in ('wrong-class', 'duplicate', 'missing', 'failure', 'error', 'skipped'):
            path.write_bytes(original)
            def change(root, case):
                if action == 'wrong-class': case.set('classname', 'another.FarmerPlanTest')
                elif action == 'duplicate': root.append(copy.deepcopy(case)); root.set('tests', '3')
                elif action == 'missing': root.remove(case); root.set('tests', '1')
                else: v.ET.SubElement(case, action)
            self.alter_path_case(change)
            with self.subTest(action=action), self.assertRaises(ValueError): self.check()

    def test_unsupported_source_parameters_and_overloads_fail_closed(self):
        path = self.root / self.units[0]; original = path.read_text()
        for parameter in ('java.nio.file.Path dir', '@TempDir Path dir',
                          '@org.junit.jupiter.api.io.TempDir java.io.File dir',
                          '@org.junit.jupiter.api.io.TempDir java.nio.file.Path... dir',
                          '@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir, String more',
                          '@org.junit.jupiter.api.io.TempDir(cleanup=NEVER) java.nio.file.Path dir'):
            path.write_text(original.replace('@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir', parameter))
            with self.subTest(parameter=parameter), self.assertRaises(ValueError): v.inventory(self.root, self.units)
        path.write_text(original.replace('class FarmerPlanTest {',
            'class FarmerPlanTest { @Test void orderBoundsAndCropIdentitiesPreserveInvalidRecords(@org.junit.jupiter.api.io.TempDir java.nio.file.Path other) {}'))
        with self.assertRaises(ValueError): v.inventory(self.root, self.units)
        path.write_text(original.replace('@Test', '@unsupported.Test', 1))
        with self.assertRaises(ValueError): v.inventory(self.root, self.units)

    def test_display_source_drift_and_stale_or_changed_raw_unit_refused(self):
        forged = copy.deepcopy(self.manifest)
        next(c for c in forged['cases'] if c['kind'] == 'unit' and c['parameter_types'])['display_name'] = 'forged(Path)'
        with self.assertRaisesRegex(ValueError, 'manifest drift'):
            v.verify(self.root, forged, self.reports(), self.start)
        rows = self.reports(); path = self.unit_reports[0]
        path.write_bytes(path.read_bytes() + b'\n')
        with self.assertRaisesRegex(ValueError, 'changed'): v.verify(self.root, self.manifest, rows, self.start)
        os.utime(path, (1, 1))
        with self.assertRaisesRegex(ValueError, 'Stale'): self.check()


if __name__ == '__main__': unittest.main()
