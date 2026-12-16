import importlib.util
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

spec = importlib.util.spec_from_file_location('storekeeper_reports', Path(__file__).parents[1] / 'verify-storekeeper.py')
proof = importlib.util.module_from_spec(spec)
spec.loader.exec_module(proof)


class StorekeeperReportsTest(unittest.TestCase):
    def test_all_actual_gametest_classes_are_registered_once(self):
        self.assertIn('com.humor4fun.livingvillages.StorekeeperGameTests', proof.registration())

    def test_missing_duplicate_and_skipped_cases_cannot_be_passing_native_evidence(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            unit, server = root / 'unit.xml', root / 'server.xml'
            def report(path, names):
                suite = ET.Element('testsuite')
                for name in names:
                    ET.SubElement(suite, 'testcase', name=name)
                ET.ElementTree(suite).write(path)
            report(unit, [name + '()' for name in proof.REQUIRED['unit']])
            names = ['storekeepergametests.' + name.lower() for name in proof.REQUIRED['server']]
            report(server, names)
            self.assertTrue(proof.verify([unit], server))
            for bad in [names[:-1], names + [names[0]]]:
                report(server, bad)
                with self.assertRaises(AssertionError):
                    proof.verify([unit], server)
            report(server, names)
            tree = ET.parse(server)
            ET.SubElement(next(tree.getroot().iter('testcase')), 'skipped')
            tree.write(server)
            with self.assertRaises(AssertionError):
                proof.verify([unit], server)
