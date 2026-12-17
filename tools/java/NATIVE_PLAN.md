# New native preflight plans (issue 273)

This provisional standard-library adapter prepares **new** data and statically
checks actual workflow argv. Adoption requires own full exact-source gates,
independent review and confirmed merge. Never use this branch's helper in a live
plan, replace an admitted/historical bundle, or reinterpret failed evidence.
There is no scheduler, admission, cache repair, source integration or release
operation. Preparation/validation use read-only Git and explicit input inventories;
they never launch tests, Java, Gradle, Node, a native engine or network commands.
They write only fresh ignored/outside-checkout preparation data. The reports
subcommand reads existing evidence and launches no native commands either.

Run from the reviewed checkout, keeping all helpers there. Copying helpers changes
their import/path semantics even when hashes match. Complete support/runtime
closures are an explicit approver responsibility, not discovered from executables.
Version-1 verify_inputs manifests may walk only their declared roots. A manifest
or a file's presence in a bundle is not approval or evidence of its actual use.

## Specification

Supply an ignored JSON object and its approved SHA-256. Unknown/duplicate JSON
fields, noncanonical/symlink paths, unknown templates, unbound/changed inputs,
nonliteral commits and reused output paths fail closed. All fields are required:

| Field | Exact meaning |
| --- | --- |
| cwd | Absolute clean committed regular-file checkout |
| base | Object with identical literal 40-character ref and commit |
| dependencies | Label to the same literal ref/commit schema; no reserved base label |
| bindings | Absolute immutable file path to approved SHA-256; manifests and all executable files included |
| guards | Nonempty list of manifest/sha256 objects for complete approved immutable typed runtime/support inputs |
| cache_baseline | Separate manifest/sha256 object; exact mutable Gradle cache baseline, verified before only |
| executables | Exact python, env, bash, java, gradle, node absolute hash-bound regular paths; direct launchers need execute permission, gradle is a readable Bash script; python must be this interpreter |
| environment | Exactly PATH, JAVA_HOME, GRADLE_USER_HOME, HOME, TMPDIR string values |
| units | Explicit complete unit-source paths relative to cwd, in approved order |
| jobs | Exactly the three job objects described below |
| run_id | Nonempty fresh manager-selected identity |
| not_before | Positive finite approved native freshness lower bound, no later than now |

Every PATH component and JAVA_HOME must be an explicitly declared immutable
manifest root, not an implicit search location. JAVA_HOME/bin/java must be the
pinned java path. Declare the complete JDK, Gradle launcher/support, shell, env,
Node and Python runtime closures in approved typed manifests; the adapter checks
executable coverage but cannot infer whether an approver omitted a dynamic runtime
dependency. Additional bindings must belong to those inventories or name the
manifests. Checkout helper bindings and the exact source-derived native inventory
are added automatically; conflicting supplied helper hashes are rejected.

GRADLE_USER_HOME must be an explicit cache-baseline root. Cache changes during the
run are allowed; that policy is not a dependency download grant. Gradle uses
--offline --no-daemon --max-workers=1. Its launcher runs through pinned bash with
pinned env -i and only the five environment entries above. JAVA_HOME and the
private Java temp directory are also passed as literal Gradle system properties.
The Gradle script needs read permission, not execute permission: an approved 0664
launcher is valid because Bash reads it. Direct env/bash/python/node/java still
need execute permission. Preparation never chmods a launcher or repairs a toolchain.
No wrapper, toolchain or cache location is auto-selected. HOME/TMPDIR must be
existing empty private ignored directories **before prepare**, under explicitly
approved canonical safe parents with no symlinks. The caller reserves and creates
these directories; neither prepare nor validate creates them. Missing paths,
files, linked parents, symlinks, nonempty or unignored checkout directories fail
before the preparation output directory or any partial configs are created.
Outputs, reports, private directories,
cache and immutable roots cannot overlap. The caller reserves private directory
ownership and keeps inputs unchanged during execution; static checking grants no
runtime approval.

Each job contains exactly name, tasks, output, reports, timeout, cleanup_timeout,
per_stream_limit_bytes and total_limit_bytes. Names/tasks are, in order:

1. compile / ["compileJava", "compileTestJava"], with no reports.
2. unit / ["test"], with explicit unit report rows.
3. server / ["runGameTest"], with explicit server report rows.

Bounds are positive finite seconds and positive integer byte ceilings. Each output
is a fresh absolute observer directory. Report rows contain exactly kind and path.
Each path must be fresh, unique, absolute and under cwd/java/build. List exact XML
paths; there is no report glob/discovery, numeric case minimum or feature-specific
assertion template. Source-derived registration and every selected unit method
remain checked by verify-required-cases.py; unsupported authored signatures fail
closed. Unit selection must account for every authored test source in
java/src/test/java. Extend conservative templates in reviewed source, not private
executable wrappers.

## Prepare, freeze, inspect

Using literal reviewed values (uppercase placeholders are not grants):

    python3 -B tools/java/native_plan.py prepare \
      --spec /APPROVED/spec.json --spec-sha256 SPEC_SHA256 \
      --output /EVIDENCE/NEW/prepared > /EVIDENCE/NEW/preparation.json

The exclusive new directory contains native.json, observer-0.json through
observer-2.json, and workflow-plan.json. Preparation records generated hashes,
source head/tree/file hashes, base/dependencies and the input spec hash.

Freeze with the existing workflow helper using the same literal base/dependencies.
Bind native.json, every observer JSON, every guard/baseline manifest and complete
immutable bindings via explicit --tool rows and an approved common --tool-root.
Do not pass checkout helpers as tools. Do not copy the Python interpreter: workflow
already binds its direct executable bytes. Other runtime/support data can be
copied but the nested observer continues to name the approved original paths;
keep those available and unchanged. Binding copies does not retarget nested argv.

    python3 -B skills/living-villages-workflow/scripts/workflow.py freeze \
      --root /CHECKOUT --state /EVIDENCE/NEW/frozen --base BASE_SHA \
      --plan /EVIDENCE/NEW/prepared/workflow-plan.json \
      --tool-root /APPROVED/COMMON \
      --tool /EVIDENCE/NEW/prepared/native.json \
      --tool /EVIDENCE/NEW/prepared/observer-0.json \
      --tool /EVIDENCE/NEW/prepared/observer-1.json \
      --tool /EVIDENCE/NEW/prepared/observer-2.json
    # Add every explicit input/manifest and dependency as described above.
    python3 -B tools/java/native_plan.py validate \
      --freeze /EVIDENCE/NEW/frozen/freeze.json --freeze-sha256 FREEZE_SHA256

The validator follows only workflow's explicit original-to-copy rows, then
compares the complete ordered command array, including literal manifest hash
tokens and actual observer --plan arguments. Each referenced config must exist,
be frozen/hash-bound, and equal the nested cwd/argv/environment/bindings/output/
bounds derived from the specification. An unused correct copied config cannot
redeem an incorrect actual argument. Prefix substitutions are never performed.
Every external binding must be accounted for by the freeze. Retain the static
result, argv/exit and raw log hash.

Generated workflow commands verify immutable inputs and the cache baseline,
observe compile/unit/server once each, collect/verify reports with tracked
native_plan.py reports, and verify immutable inputs again. Report orchestration
hashes exact receipt/log/report paths, checks successful owned cleanup and exact
nested argv/bounds/bindings, enforces serial receipt start/end order and each
report's own job start/end interval, then calls the unchanged strict source-derived
case verifier. It records raw receipt hashes and original starts; it never refreshes
mtimes, substitutes proof time for execution time, or converts stale results into
new execution evidence. The workflow's frozen source/input verification remains
required around actual execution.

The generated java/build/resources/gametest/fabric.mod.json is also a required
fresh output: it must be absent at preparation/validation, then exist as a regular
file within the original native start/end interval. The tracked reports assertion
requires its exact fabric-gametest entrypoint set to match source registration,
rejects duplicates/missing/extra classes, and records both raw hashes. Successful
XML case accounting cannot replace this generated-descriptor assertion. Approved
feature-owned custom SNBT/dimension assertions remain additional gates in their
owning plans/tests; this generic adapter does not implement or waive them.

Only a new exact manager grant permits workflow run. Static success or synthetic
fixtures establish no native compatibility, gameplay, endpoint adoption, host/
device/platform result, full gate or merge readiness. Workers still prepare their
ordinary npm/TAP plan with the **merged canonical_plan.py**, their full source-only
gates, then obtain own and distinct combined slots. Guide/PDF/packages/releases
remain paused. Issue257 profiling remains separate; this template has no profiling
lease, RSS claim or dependency on its branch.

Bounded fixture check:

    python3 -B -m unittest discover -s tools/java/tests -p test_native_plan.py

The fixtures use private synthetic Git checkouts and fake executables; a process
guard permits only read-only Git during preparation/validation/report operations.
Workflow host fingerprinting is fixed only in the fixture. Both motivating
regressions and source-derived report failures are negative cases.
