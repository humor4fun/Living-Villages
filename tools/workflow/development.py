"""Pick one fail-fast development run. Release qualification stays in verify.yml."""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW_TESTS = [sys.executable, "-m", "unittest", "discover", "-s", "tests/release", "-p", "test_*.py"]
SOURCE = ["npm", "run", "check:source"]
GRADLE = ["bash", "tools/java/gradle.sh"]


def changed_files(base):
    # A PR tests the synthetic merge against its first parent. Shallow pushes
    # can lack the old tip. Never guess an empty diff in that situation.
    if not re.fullmatch(r"[a-f0-9]{40}", base) or not base.strip("0"):
        return []
    change = subprocess.run(
        ["git", "diff", "--name-only", "--no-renames", "-z", base, "HEAD", "--"],
        cwd=ROOT, capture_output=True, check=False,
    )
    if change.returncode:
        return []
    return [os.fsdecode(name) for name in change.stdout.split(b"\0") if name]


def select(paths, scope="auto"):
    """Return a bounded list of argv, with repository paths kept as data."""
    if scope == "native":
        return [GRADLE + ["check"]]
    if scope == "java":
        return [GRADLE + ["test"]]
    if scope == "workflows":
        return [WORKFLOW_TESTS]
    if scope == "source":
        return [SOURCE]
    if scope != "auto":
        raise ValueError(f"Unknown verification target {scope!r}")
    if not paths:
        return [SOURCE, GRADLE + ["test"]]

    direct = []
    unit_classes = []
    compile_games = False
    workflow = java = source = False
    for name in sorted(set(paths)):
        if name.startswith("java/src/test/java/") and name.endswith("Test.java") and (ROOT / name).is_file():
            qualified = name.removeprefix("java/src/test/java/").removesuffix(".java").replace("/", ".")
            if re.fullmatch(r"[a-zA-Z_$][a-zA-Z0-9_$]*(?:[.][a-zA-Z_$][a-zA-Z0-9_$]*)*", qualified):
                unit_classes.extend(["--tests", qualified])
            else:
                java = True
        elif name.startswith("java/src/gametest/"):
            compile_games = True
        elif name.startswith(("java/", "tools/java/")):
            java = True
        elif name.startswith((".github/", "tools/release/", "tests/release/")) or name == "tools/workflow/development.py":
            workflow = True
        elif name.startswith("tests/") and name.endswith((".test.js", ".test.mjs")) and (ROOT / name).is_file():
            direct.append(name)
        elif not name.endswith((".md", ".rst")):
            source = True

    checks = []
    if workflow:
        checks.append(WORKFLOW_TESTS)
    if direct:
        checks.append(["node", "--test", "--test-concurrency=1", *direct])
    if source or not (checks or java or unit_classes or compile_games):
        checks.append(SOURCE)
    tasks = ["gametestClasses"] if compile_games else []
    if java or unit_classes:
        tasks.append("test")
        if not java:
            tasks.extend(unit_classes)
    if tasks:
        checks.append(GRADLE + tasks)
    return checks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("phase", choices=["plan", "run"])
    args = parser.parse_args()
    scope = os.environ.get("SCOPE", "auto")
    files = changed_files(os.environ.get("BASE", "")) if scope == "auto" else []
    commands = select(files, scope)
    if args.phase == "plan":
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as outputs:
            for flag, enabled in [
                ("java", any(job[:2] == GRADLE for job in commands)),
                ("node", any(job[0] in {"node", "npm"} for job in commands)),
                ("workflows", WORKFLOW_TESTS in commands),
            ]:
                print(f"{flag}={str(enabled).lower()}", file=outputs)
        print(f"Selected {len(commands)} check(s) for {len(files)} changed paths ({scope}).")
        return
    for argv in commands:
        print("Running", repr(argv), flush=True)
        if os.name == "nt":
            if argv[:2] == GRADLE:
                argv = [r".\java\gradlew.bat", "-p", "java", *argv[2:]]
            elif argv[0] == "npm":
                argv = ["npm.cmd", *argv[1:]]
        subprocess.run(argv, cwd=ROOT, check=True)


if __name__ == "__main__":
    main()
