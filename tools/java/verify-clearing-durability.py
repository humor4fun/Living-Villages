"""Require execution of issue 24's negative native witness; does not run a server."""
from pathlib import Path
import hashlib
import json
import xml.etree.ElementTree as ET

report = Path("java/build/reports/gametest.xml")
root = ET.parse(report).getroot()
cases = list(root.iter("testcase"))
if not cases or any(list(c.iter("failure")) + list(c.iter("error")) + list(c.iter("skipped")) for c in cases):
    raise SystemExit("Missing, failed or skipped native cases")
for suite in root.iter():
    if suite.tag in ("testsuite", "testsuites") and any(int(suite.get(k, "0")) for k in ("failures", "errors", "skipped")):
        raise SystemExit("Native suite reports failures/errors/skips")
required = "retainedNativeHarvestWithoutOriginalEntityNeedsPhysicalReceipt"
matched = [c.get("name", "") for c in cases if required.lower() in c.get("name", "").lower()]
if len(matched) != 1:
    raise SystemExit("Required native clearing counterexample did not execute exactly once")
print(json.dumps({"report": str(report), "sha256": hashlib.sha256(report.read_bytes()).hexdigest(),
                  "witness": matched, "scope": "Java native negative witness only; clearing remains incomplete"}))
