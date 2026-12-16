"""Focused verifier contract; synthetic XML is never native execution evidence."""
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location("quarry_report", "tools/java/verify-quarry-report.py")
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class QuarryReportTests(unittest.TestCase):
    def test_missing_duplicate_skipped_failed_and_unregistered_cases_cannot_pass(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            source = root / "QuarryGameTests.java"
            source.write_text('@GameTest(templateName="empty") public void mining() {}\n@GameTest(templateName="empty") public void replay() {}')
            registration = root / "fabric.mod.json"
            good = {"entrypoints": {"fabric-gametest": ["com.humor4fun.livingvillages.QuarryGameTests"]}}
            registration.write_text(json.dumps(good))
            report = root / "report.xml"
            cases = '<testcase name="quarrygametests.mining"/><testcase name="quarrygametests.replay"/>'
            report.write_text('<testsuite>' + cases + '</testsuite>')
            self.assertEqual(module.verify(source, registration, report), ["mining", "replay"])
            for bad in [cases.split('/>')[0] + '/>', cases + '<testcase name="quarrygametests.mining"/>', cases.replace('replay"/>', 'replay"><skipped/></testcase>'), cases.replace('replay"/>', 'replay"><failure/></testcase>'), cases.replace('replay"/>', 'replay"><error/></testcase>')]:
                report.write_text('<testsuite>' + bad + '</testsuite>')
                with self.assertRaises(AssertionError):
                    module.verify(source, registration, report)
            report.write_text('<testsuite>' + cases + '</testsuite>')
            good['entrypoints']['fabric-gametest'] = []
            registration.write_text(json.dumps(good))
            with self.assertRaises(AssertionError):
                module.verify(source, registration, report)


if __name__ == "__main__":
    unittest.main()
