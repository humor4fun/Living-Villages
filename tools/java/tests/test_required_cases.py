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
        self.src.write_text('package a; import net.fabricmc.fabric.api.gametest.v1.FabricGameTest; public class A implements FabricGameTest { @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE) public void first() {} @GameTest(templateName="fabric-gametest-api-v1:empty") public void second() {} }')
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
        other.write_text('package b; class B implements FabricGameTest { @GameTest(templateName="fabric-gametest-api-v1:empty") public void first() {} }')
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
        annotation = 'GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)' if kind == 'server' else 'Test'
        path.write_text('package ' + package + '; ' + ('import net.fabricmc.fabric.api.gametest.v1.FabricGameTest; ' if kind == 'server' else '') + 'public class ' + short +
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


class DeclaredTemplateTests(unittest.TestCase):
    """Source-bound synthetic XML only; no native metadata/gameplay qualification."""
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.reg = self.root / 'java/src/gametest/resources/fabric.mod.json'
        self.reg.parent.mkdir(parents=True)
        self.reg.write_text(json.dumps({'entrypoints': {'fabric-gametest': ['example.NativeCases']}}))
        self.src = self.root / 'java/src/gametest/java/example/NativeCases.java'
        self.src.parent.mkdir(parents=True)
        self.original = ('package example; import net.fabricmc.fabric.api.gametest.v1.FabricGameTest; '
            'public class NativeCases implements FabricGameTest { '
            '@GameTest(templateName="living_villages:clearing_support", batchId="focus,one", tickLimit=3000) public void first() {} '
            '@GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE) public void second() {} '
            '@GameTest(templateName="example:other/path") public void third() {} }')
        self.src.write_text(self.original)
        self.manifest = v.inventory(self.root)
        self.start = time.time() - 1
        self.report = self.root / 'report.xml'
        self.valid = [('living_villages:clearing_support', 'nativecases.first'),
                      ('fabric-gametest-api-v1:empty', 'nativecases.second'),
                      ('example:other/path', 'nativecases.third')]
        self.write(self.valid)

    def write(self, rows):
        suite = v.ET.Element('testsuite', tests=str(len(rows)), failures='0', errors='0', skipped='0')
        for clazz, name in rows:
            v.ET.SubElement(suite, 'testcase', classname=clazz, name=name)
        v.ET.ElementTree(suite).write(self.report)

    def check(self, manifest=None):
        return v.verify(self.root, self.manifest if manifest is None else manifest,
                        [{'kind': 'server', 'path': str(self.report), 'sha256': v.sha(self.report)}], self.start)

    def other(self, package, short, template):
        path = self.root / ('java/src/gametest/java/' + package.replace('.', '/') + '/' + short + '.java')
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text('package ' + package + '; public class ' + short +
                        ' implements FabricGameTest { @GameTest(templateName="' + template +
                        '") public void first() {} }')
        entries = json.loads(self.reg.read_text())
        entries['entrypoints']['fabric-gametest'].append(package + '.' + short)
        self.reg.write_text(json.dumps(entries))
        self.manifest = v.inventory(self.root)

    def test_each_method_binds_its_literal_or_imported_empty_template(self):
        self.assertEqual(self.manifest['version'], 3)
        self.assertEqual({c['name']: c['template_name'] for c in self.manifest['cases']},
                         dict(first='living_villages:clearing_support', second='fabric-gametest-api-v1:empty', third='example:other/path'))
        self.assertEqual(self.check()['required_cases'], 3)
        self.write([(clazz, 'example.' + name + '()') for clazz, name in self.valid])
        self.assertEqual(self.check()['required_cases'], 3)

    def test_default_empty_alone_retains_java_class_and_absent_class_qualified_paths(self):
        for clazz, name in [('example.NativeCases', 'second'), ('NativeCases', 'second()'),
                            ('example.NativeCases', 'nativecases.second'),
                            ('NativeCases', 'example.NativeCases.second()'),
                            ('', 'nativecases.second'), ('', 'example.NativeCases.second()')]:
            self.write([self.valid[0], (clazz, name), self.valid[2]])
            with self.subTest(clazz=clazz, name=name):
                self.assertEqual(self.check()['required_cases'], 3)
        # The same default ID as an explicit literal has the same legacy scope.
        self.src.write_text(self.original.replace('FabricGameTest.EMPTY_STRUCTURE',
                                                  '"fabric-gametest-api-v1:empty"'))
        self.manifest = v.inventory(self.root)
        self.write([self.valid[0], ('NativeCases', 'second'), self.valid[2]])
        self.assertEqual(self.check()['required_cases'], 3)

    def test_custom_templates_cannot_use_java_class_or_absent_class_fallback(self):
        for index, method in [(0, 'first'), (2, 'third')]:
            for clazz in ('example.NativeCases', 'NativeCases', '',
                          'unknown:template', 'fabric-gametest-api-v1:empty'):
                for name in (method, 'nativecases.' + method, 'example.NativeCases.' + method + '()'):
                    rows = self.valid.copy(); rows[index] = (clazz, name); self.write(rows)
                    with self.subTest(method=method, clazz=clazz, name=name), self.assertRaisesRegex(ValueError, 'unexpected'):
                        self.check()
            self.write(self.valid)
            xml = v.ET.parse(self.report); del xml.getroot()[index].attrib['classname']; xml.write(self.report)
            with self.subTest(method=method, missing_classname=True), self.assertRaisesRegex(ValueError, 'unexpected'):
                self.check()

    def test_custom_and_default_colliding_cases_require_their_own_template_proof(self):
        self.other('another', 'NativeCases', 'fabric-gametest-api-v1:empty')
        valid = [('living_villages:clearing_support', 'example.nativecases.first'),
                 *self.valid[1:], ('NativeCases', 'another.nativecases.first')]
        self.write(valid); self.assertEqual(self.check()['required_cases'], 4)
        for wrong in ('', 'example.NativeCases', 'NativeCases', 'fabric-gametest-api-v1:empty'):
            self.write([(wrong, 'example.nativecases.first'), *valid[1:]])
            with self.subTest(wrong=wrong), self.assertRaisesRegex(ValueError, 'unexpected'): self.check()
        self.write([valid[0], *self.valid[1:], ('living_villages:clearing_support', 'another.nativecases.first')])
        with self.assertRaisesRegex(ValueError, 'unexpected'): self.check()

    def test_wrong_template_method_borrowed_template_and_bare_names_refused(self):
        for bad in [('unknown:clearing_support', 'nativecases.first'),
                    ('fabric-gametest-api-v1:empty', 'nativecases.first'),
                    ('example:other/path', 'nativecases.first'),
                    ('LIVING_VILLAGES:clearing_support', 'nativecases.first'),
                    ('living_villages:clearing_support', 'nativecases.second'),
                    ('living_villages:clearing_support', 'first'), ('', 'first'),
                    ('living_villages:clearing_support', 'wrong.NativeCases.first'),
                    ('living_villages:clearing_support', 'nativecases.firstExtra')]:
            self.write([bad, *self.valid[1:]])
            with self.subTest(bad=bad), self.assertRaisesRegex(ValueError, 'unexpected'): self.check()

    def test_cross_class_template_borrowing_does_not_match_another_registered_method(self):
        self.other('another', 'OtherCases', 'another:own_template')
        rows = [*self.valid, ('another:own_template', 'othercases.first')]
        self.write(rows); self.assertEqual(self.check()['required_cases'], 4)
        self.write([*self.valid, ('living_villages:clearing_support', 'othercases.first')])
        with self.assertRaisesRegex(ValueError, 'unexpected'): self.check()
        self.write([('another:own_template', 'nativecases.first'), *rows[1:]])
        with self.assertRaisesRegex(ValueError, 'unexpected'): self.check()

    def test_shared_template_still_requires_unique_qualified_java_identity(self):
        self.other('another', 'NativeCases', 'living_villages:clearing_support')
        self.write([*self.valid, ('living_villages:clearing_support', 'another.nativecases.first')])
        with self.assertRaisesRegex(ValueError, 'ambiguous'): self.check()
        self.write([('living_villages:clearing_support', 'example.nativecases.first'),
                    *self.valid[1:], ('living_villages:clearing_support', 'another.nativecases.first')])
        self.assertEqual(self.check()['required_cases'], 4)

    def test_different_templates_cannot_disambiguate_colliding_short_class_methods(self):
        self.other('another', 'NativeCases', 'another:own_template')
        self.write([*self.valid, ('another:own_template', 'another.nativecases.first')])
        with self.assertRaisesRegex(ValueError, 'unexpected'): self.check()
        self.write([('living_villages:clearing_support', 'example.nativecases.first'),
                    *self.valid[1:], ('another:own_template', 'nativecases.first')])
        with self.assertRaisesRegex(ValueError, 'unexpected'): self.check()
        self.write([('living_villages:clearing_support', 'example.nativecases.first'),
                    *self.valid[1:], ('another:own_template', 'another.nativecases.first')])
        self.assertEqual(self.check()['required_cases'], 4)

    def test_missing_duplicate_and_failed_cases_keep_strict_multiset_guards(self):
        for rows in [self.valid[:2], [*self.valid, self.valid[0]], [self.valid[0], self.valid[0], self.valid[2]]]:
            self.write(rows)
            with self.subTest(rows=rows), self.assertRaisesRegex(ValueError, 'Missing/duplicate'): self.check()
        self.write(self.valid); xml = v.ET.parse(self.report); v.ET.SubElement(xml.getroot()[0], 'failure'); xml.write(self.report)
        with self.assertRaisesRegex(ValueError, 'Unsuccessful'): self.check()

    def test_template_annotation_source_manifest_and_registration_drift_are_rejected(self):
        for action in ('template-field', 'version', 'annotation', 'same-template-expression', 'source-comment', 'registration-bytes'):
            self.src.write_text(self.original)
            self.reg.write_text(json.dumps({'entrypoints': {'fabric-gametest': ['example.NativeCases']}}))
            self.manifest = v.inventory(self.root); forged = copy.deepcopy(self.manifest)
            if action == 'template-field': forged['cases'][0]['template_name'] = 'forged:value'
            elif action == 'version': forged['version'] = 2
            elif action == 'annotation': self.src.write_text(self.original.replace('living_villages:clearing_support', 'changed:template'))
            elif action == 'same-template-expression': self.src.write_text(self.original.replace('FabricGameTest.EMPTY_STRUCTURE', '"fabric-gametest-api-v1:empty"'))
            elif action == 'source-comment': self.src.write_text(self.original + '// changed source bytes')
            else: self.reg.write_text(self.reg.read_text() + '\n')
            with self.subTest(action=action), self.assertRaisesRegex(ValueError, 'manifest drift'): self.check(forged)

    def test_comments_and_string_contents_do_not_supply_template_criteria(self):
        source = self.original.replace('templateName="living_villages:clearing_support"',
            '/* templateName="borrowed:comment" */ templateName="living_villages:clearing_support"')
        source = source.replace('batchId="focus,one"', 'batchId="https://example.invalid/a,/*literal*/(text)"')
        source = source.replace('public class NativeCases implements FabricGameTest {',
            'public class NativeCases implements FabricGameTest { String fake="@GameTest() public void phantom() {}";')
        self.src.write_text(source); self.manifest = v.inventory(self.root)
        self.assertEqual(self.check()['required_cases'], 3)

    def payload(self, declaration):
        return self.original.replace('public class NativeCases implements FabricGameTest {',
            'public class NativeCases implements FabricGameTest { ' + declaration)

    def test_unicode_literal_payload_and_controls_preserve_views_and_case_inventory(self):
        declaration = (r'String payload="\u202e\u0000\u0009\u000c\u0040Test void phantom() {}\u0027"; '
                       r"char opposite='\u0022'; char letter='\uuuu0041'; " +
                       'String block="""\n' + r'\u202e\u0000\u0027' + '\n"""; ')
        source = self.payload(declaration)
        code, authored = v.java_views(source)
        self.assertEqual(len(code), len(source)); self.assertEqual(len(authored), len(source))
        self.assertEqual(authored, source)
        self.assertNotIn('phantom', code)
        self.src.write_text(source); self.manifest = v.inventory(self.root)
        self.assertEqual(self.check()['required_cases'], 3)
        unit = self.root / 'java/src/test/java/example/PayloadTest.java'; unit.parent.mkdir(parents=True)
        unit.write_text('package example; class PayloadTest { @Test void payload() { String value="' +
                        r'\u202e\u0000\u0040Test void phantom() {}' + '"; } }')
        inventory = v.inventory(self.root, [unit.relative_to(self.root).as_posix()])
        self.assertEqual([(c['name'], c['display_name']) for c in inventory['cases'] if c['kind']=='unit'],
                         [('payload', 'payload()')])

    def test_literal_backslash_eligibility_does_not_translate_ineligible_unicode_text(self):
        for slashes in (2, 4, 6):
            for text in ('u0022', 'u005c', 'u000a', 'uZZZZ', 'uu12'):
                source = self.payload('String literal="' + '\\' * slashes + text + '"; ')
                self.src.write_text(source)
                with self.subTest(slashes=slashes, text=text):
                    self.manifest = v.inventory(self.root)
                    self.assertEqual(self.check()['required_cases'], 3)
        # A raw even-backslash comment does not acquire a translated line end.
        self.src.write_text(self.payload('// ' + '\\' * 2 + 'u000a @GameTest void phantom() {}\n'))
        self.manifest = v.inventory(self.root); self.assertEqual(self.check()['required_cases'], 3)

    def test_eligible_odd_backslashes_and_repeated_u_payloads_are_checked(self):
        for slashes in (1, 3, 5):
            self.src.write_text(self.payload('String value="' + '\\' * slashes + 'uu202e"; '))
            self.manifest = v.inventory(self.root); self.assertEqual(self.check()['required_cases'], 3)
            for codepoint in ('0022', '005c', '000a', '000d'):
                self.src.write_text(self.payload('String value="' + '\\' * slashes + 'uu' + codepoint + '"; '))
                with self.subTest(slashes=slashes, codepoint=codepoint), self.assertRaisesRegex(ValueError, 'boundary-changing'):
                    v.inventory(self.root)
        # Reject translated backslash before it could affect later eligibility.
        for payload in (r'\u005c\u0022', r'\u005cu0022', r'\u005c\u005c\u006e'):
            self.src.write_text(self.payload('String value="' + payload + '"; '))
            with self.subTest(payload=payload), self.assertRaisesRegex(ValueError, 'boundary-changing'):
                v.inventory(self.root)

    def test_unicode_declaration_comment_and_annotation_boundaries_fail_closed(self):
        variants = [self.original.replace('class NativeCases', r'cl\u0061ss NativeCases'),
                    self.original.replace('package example;', r'package example\u003b'),
                    self.original.replace('@GameTest', r'@Game\u0054est', 1),
                    self.original.replace('templateName=', r'\u0074emplateName=', 1),
                    self.payload(r'// \u000a @GameTest(templateName="borrowed:x") void hidden() {}' + '\n'),
                    self.payload(r'/* \u002a/ @GameTest(templateName="borrowed:x") void hidden() {} */'),
                    self.payload(r'// \u0000 harmless but unreviewed comment escape' + '\n'),
                    self.payload(r'String value="\u0022; @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE) void hidden() {} //";'),
                    self.payload(r"char value='\u0027';")]
        for source in variants:
            self.src.write_text(source)
            with self.subTest(source=source), self.assertRaises(ValueError): v.inventory(self.root)

    def test_malformed_eligible_unicode_payloads_are_not_masked_as_ordinary_escapes(self):
        for text in (r'\u12', r'\uXXXX', r'\uu123z', r'\u', r'\uuu'):
            self.src.write_text(self.payload('String value="' + text + '"; '))
            with self.subTest(text=text), self.assertRaisesRegex(ValueError, 'Malformed eligible'):
                v.inventory(self.root)

    def test_unsupported_template_expressions_annotations_and_class_shapes_fail_closed(self):
        original_mark = '@GameTest(templateName="living_villages:clearing_support", batchId="focus,one", tickLimit=3000)'
        marks = ['@GameTest()', '@GameTest', '@GameTest(templateName=TEMPLATE)',
                 '@GameTest(templateName="living_villages:" + "clearing_support")',
                 '@GameTest(templateName=chooseTemplate())',
                 '@GameTest(templateName="""\nexample:other\n""")',
                 '@GameTest(templateName="not_namespaced")', '@GameTest(templateName="example:path/../other")',
                 '@GameTest(templateName="example:path//other")',
                 '@GameTest(templateName="example:a", templateName="example:b")',
                 '@GameTest(templateName="example:a", tickLimit=1_000)',
                 '@GameTest(templateName="example:a", unreviewed={1,2})',
                 '@net.minecraft.test.GameTest(templateName="example:a")']
        for mark in marks:
            self.src.write_text(self.original.replace(original_mark, mark))
            with self.subTest(mark=mark), self.assertRaises(ValueError): v.inventory(self.root)
        variants = [self.original.replace('import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;', ''),
                    self.original.replace('net.fabricmc.fabric.api.gametest.v1.FabricGameTest;', 'wrong.FabricGameTest;'),
                    self.original.replace(' implements FabricGameTest {', ' implements FabricGameTest { Object FabricGameTest;'),
                    self.original.replace('public class NativeCases', 'public class WrongClass'),
                    self.original.replace('public class NativeCases', 'class Outer { public class NativeCases') + '}',
                    self.original.replace(original_mark + ' public void first() {}', 'class Nested { ' + original_mark + ' public void first() {} }'),
                    self.original.replace('living_villages:clearing_support', r'living_villages:\u0063learing_support')]
        for source in variants:
            self.src.write_text(source)
            with self.subTest(source=source), self.assertRaises(ValueError): v.inventory(self.root)


if __name__ == '__main__': unittest.main()
