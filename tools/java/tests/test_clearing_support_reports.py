"""Report-parser contract fixtures only. Synthetic XML is NEVER native behavior/provenance evidence."""
import ast
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET

SCRIPT = Path(__file__).parents[1] / 'verify-clearing-durability.py'
TREE = ast.parse(SCRIPT.read_text())
REQUIRED = {n.targets[0].id: ast.literal_eval(n.value) for n in TREE.body
            if isinstance(n, ast.Assign) and isinstance(n.targets[0], ast.Name)
            and n.targets[0].id in ('required_server', 'required_units')}

class SupportReportContractTests(unittest.TestCase):
    def reports(self, root, names):
        for path, cases in [
                ('java/build/reports/gametest.xml', names),
                ('java/build/test-results/test/TEST-fixture-ClearingJournalTest.xml', REQUIRED['required_units'])]:
            dest = root / path
            dest.parent.mkdir(parents=True, exist_ok=True)
            suite = ET.Element('testsuite', tests=str(len(cases)), failures='0', errors='0', skipped='0')
            for name in cases:
                ET.SubElement(suite, 'testcase', name=name)
            ET.ElementTree(suite).write(dest)

    def invoke(self, root, *args):
        return subprocess.run([sys.executable, '-B', str(SCRIPT.resolve()), *args], cwd=root,
                              capture_output=True, text=True, timeout=10)

    def test_partial_four_case_contract_cannot_satisfy_the_full_native_gate(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.reports(root, REQUIRED['required_server'][:4])
            partial = self.invoke(root, '--support-only')
            self.assertEqual(partial.returncode, 0, partial.stderr)
            data = json.loads(partial.stdout)
            self.assertTrue(data['support_only'])
            self.assertIn('PARTIAL', data['scope'])
            self.assertIn('NOT full', data['scope'])
            self.assertNotEqual(self.invoke(root).returncode, 0)

    def test_subset_rejects_missing_duplicate_extra_and_unrecognized_scope(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            names = REQUIRED['required_server'][:4]
            for invalid in [names[:3], [names[0], names[0], *names[2:]], [*names, 'unadmittedNativeCase']]:
                self.reports(root, invalid)
                self.assertNotEqual(self.invoke(root, '--support-only').returncode, 0)
            self.reports(root, names)
            self.assertNotEqual(self.invoke(root, '--pretend-full').returncode, 0)

if __name__ == '__main__':
    unittest.main()
