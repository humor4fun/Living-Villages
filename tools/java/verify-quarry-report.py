"""Require discovery and exactly-once successful execution of every authored quarry GameTest."""
import argparse
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path


def verify(source, registration, report):
    text = source.read_text()
    required = re.findall(r"@GameTest\s*\([^)]*\)\s*public void (\w+)\s*\(", text)
    assert required and len(required) == len(set(required)), "Missing/duplicate source cases"
    entries = json.loads(registration.read_text())["entrypoints"]["fabric-gametest"]
    assert entries.count("com.humor4fun.livingvillages.QuarryGameTests") == 1, "Quarry class must register exactly once"
    cases = list(ET.parse(report).getroot().iter("testcase"))
    actual = [c for c in cases if "quarrygametests." in c.get("name", "").lower() or c.get("classname", "").endswith("QuarryGameTests")]
    assert len(actual) == len(required), "Missing, duplicate or unexpected quarry XML cases"
    for name in required:
        matches = [c for c in actual if c.get("name", "").lower().split(".")[-1] == name.lower()]
        assert len(matches) == 1, f"Required case must occur exactly once: {name}"
        assert not any(list(matches[0].iter(tag)) for tag in ("failure", "error", "skipped")), name
    return required


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--report", type=Path, default=Path("java/build/reports/gametest.xml"))
    args = parser.parse_args()
    required = verify(Path("java/src/gametest/java/com/humor4fun/livingvillages/QuarryGameTests.java"), Path("java/src/gametest/resources/fabric.mod.json"), args.report)
    print(json.dumps({"required_quarry_cases": required, "exactly_once": True, "failed_or_skipped": 0}, indent=2))


if __name__ == "__main__":
    main()
