"""Select focused development checks by edition. Release qualification stays in verify.yml."""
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


def changed_files(base, tip="HEAD"):
    # A PR tests the synthetic merge against its first parent. Shallow pushes
    # can lack the old tip. Never guess an empty diff in that situation.
    if not re.fullmatch(r"[a-f0-9]{40}", base) or not base.strip("0"):
        return []
    change = subprocess.run(
        ["git", "diff", "--name-only", "--no-renames", "-z", base, tip, "--"],
        cwd=ROOT, capture_output=True, check=False,
    )
    if change.returncode:
        return []
    return [os.fsdecode(name) for name in change.stdout.split(b"\0") if name]


def edit_paths(base, head, previous, verified):
    """Reuse only an exact prior PR receipt on the same base and runner.

    Checkout includes the merge parents and a short first-parent history.
    Missing history, rebases, or stale event data fall back to the whole PR.
    """
    if verified == "true" and all(
        re.fullmatch(r"[a-f0-9]{40}", sha) and sha.strip("0")
        for sha in (base, head, previous)
    ):
        parents = subprocess.run(
            ["git", "rev-parse", "HEAD^1", "HEAD^2"], cwd=ROOT,
            capture_output=True, text=True, check=False,
        )
        if not parents.returncode and parents.stdout.splitlines() == [base, head]:
            history = subprocess.run(
                ["git", "rev-list", "--first-parent", "--max-count=4", head],
                cwd=ROOT, capture_output=True, text=True, check=False,
            )
            if not history.returncode and previous in history.stdout.splitlines()[1:]:
                edited = changed_files(previous, head)
                if edited:
                    return edited
    return changed_files(base)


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


def edition_commands(commands, edition):
    """Keep fixture checks with source checks, and preserve the exact Gradle filters."""
    if edition == "java":
        selected = [cmd for cmd in commands if cmd[:2] == GRADLE]
    else:
        selected = [cmd for cmd in commands if cmd[:2] != GRADLE]
    if not selected:
        raise ValueError(f"No checks selected for {edition}")
    return selected


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("phase", choices=["plan", "run"])
    parser.add_argument("--edition", choices=["bedrock", "java"])
    args = parser.parse_args()
    scope = os.environ.get("SCOPE", "auto")
    files = []
    if scope == "auto":
        files = edit_paths(os.getenv("BASE", ""), os.getenv("PR_HEAD", ""),
                           os.getenv("PR_BEFORE", ""), os.getenv("PR_VERIFIED", ""))
    commands = select(files, scope)
    if args.phase == "plan":
        java = any(job[:2] == GRADLE for job in commands)
        node = any(job[0] in {"node", "npm"} for job in commands)
        # An explicitly selected Windows or macOS runner keeps the entire plan.
        split = java and node and os.getenv("RUNNER_OS") == "Linux"
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as outputs:
            for flag, enabled in [
                ("java", java),
                ("node", node),
                ("workflows", WORKFLOW_TESTS in commands),
                ("split", split),
            ]:
                print(f"{flag}={str(enabled).lower()}", file=outputs)
        print(f"Selected {len(commands)} check(s) for {len(files)} changed paths ({scope}).")
        return
    if args.edition:
        commands = edition_commands(commands, args.edition)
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
