# New native preflight plans (issue 273)

The provisional [original eleven-target host metadata verifier](../workflow/HOST_METADATA.md)
documents issue 286's explicit hash-bound policy/snapshot contract. It preserves
the separate seventh host check, including readable non-executable Gradle; it
does not replace raw/ZIP guards or alter active plans. Adoption requires its own
qualification, review and merge.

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
nonliteral commits and reused output paths fail closed. All fields are required except `project_cache_dir`:

| Field | Exact meaning |
| --- | --- |
| cwd | Absolute clean committed regular-file checkout |
| base | Object with identical literal 40-character ref and commit |
| dependencies | Label to the same literal ref/commit schema; no reserved base label |
| bindings | Absolute immutable file path to approved SHA-256; manifests and all executable files included |
| guards | Nonempty list of manifest/sha256 objects for complete approved immutable typed runtime/support inputs |
| cache_baseline | Separate manifest/sha256 object; complete exact mutable Gradle cache baseline, verified before only; explicit roots for GRADLE_USER_HOME and, when selected, project_cache_dir |
| project_cache_dir | Optional absolute existing canonical directory; exact separately selected project cache root in cache_baseline |
| executables | Exact python, env, bash, java, gradle, node absolute hash-bound regular paths; direct launchers need execute permission, gradle is a readable Bash script; python must be this interpreter |
| environment | Exactly PATH, JAVA_HOME, GRADLE_USER_HOME, HOME, TMPDIR string values |
| path_directories | Ordered PATH directory rows: path, real_path and target (null for a real directory, exact readlink text for a one-hop directory alias) |
| path_commands | Explicit command spelling to pinned regular-file referent; every direct launcher basename is required, extra command names must be explicit |
| units | Explicit complete unit-source paths relative to cwd, in approved order |
| jobs | Exactly the three job objects described below |
| run_id | Nonempty fresh manager-selected identity |
| not_before | Positive finite approved native freshness lower bound, no later than now |

PATH components may be inventoried directories inside approved tree roots, or
curated directories with explicit guarded file/symlink rows for declared commands.
For example, Node/JDK bin directories are descendants of their distribution roots;
/usr/bin may contain selected approved files and links, and /bin may be an explicitly
bound directory alias to /usr/bin. This never claims that all /usr/bin contents
are approved. No directory scan or new whole-directory inventory occurs.

Declare each literal PATH component in order with its canonical real_path and
target null. For a one-hop directory symlink, provide its exact raw target instead;
the target must resolve directly to the declared canonical directory. Linked
ancestors, undeclared aliases, wrong targets and unbound directories fail closed.
These alias rows are specification data, not permission to loosen any original
manifest's regular-file or symlink-referent constraints. JAVA_HOME must remain a
canonical inventoried directory and JAVA_HOME/bin/java must be the pinned java path.

path_commands must include the actual basename of each direct pinned launcher
(python3.14, env, bash, node, java for the approved runtime). The Gradle script is
an absolute Bash input, so it does not need a PATH entry. Additional spellings such
as python3 or sh require explicit entries and complete guarded link/referent rows.
Only these finite names are probed, in PATH order. Every first existing candidate
must be a guarded executable file or a fully guarded link chain ending at the
exact bound regular referent, even if a different file has identical bytes. Missing,
unbound, nonexecutable, shadowed or incorrectly redirected commands fail closed.
Unused later PATH candidates are not adopted, and unlisted names receive no
qualification. The approver still owns the complete runtime/support specification.

Launcher completeness is separate from checking a finite PATH map. The supported
Linux Bash template is the exact regular Gradle 8.12.1 script with SHA-256
294480fb29076e476edd9b940ad60ec79930863572cf3a9a99b5721e349a4f7f.
Its required external helper names are **uname, xargs, sed, tr and echo**; xargs
without an explicit command uses external echo. All five must be present in
path_commands with bound guarded referents. Missing names or an unknown launcher
hash fail closed, even when every remaining declared command resolves correctly.
New launcher templates require reviewed tracked source changes; the helper does
not parse arbitrary shell code or infer a complete closure from a directory.

This route invokes the regular script through pinned Bash, so the script's
symlink-resolution ls branch is unreachable. Linux excludes cygpath and the
Darwin/NonStop routes. JAVA_HOME/bin/java is pinned and the alternate
JAVA_HOME/jre/sh/java path must be absent. cd, printf, echo inside the launcher,
test/[, command, set, ulimit, eval and exec are Bash builtins; xargs's child echo
is an external command and is bound separately. No launcher/helper/Java execution
is needed to review this static route.

Before treating a proposal as complete, supply explicit helper/link/referent rows
and the required loader/shared-library bytes, including transitive dependencies
and relevant loader aliases/configuration. Static ELF metadata may inform an
explicit proposed selection outside prepare/validate; it does not approve that
selection, discover an accepted runtime automatically, or establish execution
compatibility. Preserve existing approved guards and put additions in a separately
named guard for root review. A successful static validation must be reported with
that guard's proposed status; it grants no runtime admission or dependency approval.

Declare the complete JDK, Gradle launcher/support, shell, env,
Node and Python runtime closures in approved typed manifests; the adapter checks
executable coverage but cannot infer whether an approver omitted a dynamic runtime
dependency. Additional bindings must belong to those inventories or name the
manifests. Checkout helper bindings and the exact source-derived native inventory
are added automatically; conflicting supplied helper hashes are rejected.

Separate immutable guards may assert both a raw `file` SHA-256 and a `zip`
entry map for the same regular path, in either order. Both manifests are retained
and independently verified, including exact ZIP entry coverage. Repeated claims
of the same kind must be identical; other distinct kinds are incompatible.
PATH command validation still requires the raw file or explicit symlink claim.

New feature plans selecting an existing qualified serial project cache must supply
`project_cache_dir` explicitly with the root-approved exact path. Every observer
then receives exactly `--project-cache-dir <project_cache_dir>`, independently of
`--project-dir <cwd>/java` and GRADLE_USER_HOME. Actual frozen nested configs and
report receipts must match this selection. Omitting the field preserves existing
version-1 plan/config behavior and Gradle's default project cache selection; it
cannot express reuse of a distinct approved cache. There is no host-specific default.

The selected directory must exist, be absolute and canonical with no symlink or
linked ancestor, and be an explicit root of the hash-bound `cache_baseline`.
A covered descendant alone is insufficient. The complete baseline is verified
before execution only; project-cache mutation during execution is permitted.
The project cache must be disjoint from source, every immutable input, observer
outputs/reports, preparation data, HOME, TMPDIR and GRADLE_USER_HOME, in both
ancestor and descendant directions. Preparation never creates, stages, copies,
links or repairs caches. A static result grants neither serial scheduling nor
runtime approval; unchanged immutable file/ZIP guards and source-derived required
cases remain mandatory. Historical freezes must stay unchanged.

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

## Typed JVM roles and actual observer preflight

New specifications may add `jvm_caps`, an object with exactly `launcher`,
`driver`, `unit`, and `server` integer MiB values (32 through 65536). Omitting it
retains the existing spec/argv form. The adapter derives fixed `JAVA_OPTS`,
`org.gradle.jvmargs`, `lvUnitMaxHeapMiB`, and `lvServerMaxHeapMiB` options; it
accepts no extra environment, JVM argument string, init-script hook or agent.
Unit/server home and temporary properties use the declared HOME/TMPDIR. The
profile provisioner accepts the same optional typed object for new plans.

These are **requested** caps and paths. Static validation imports no SDK and
runs no Java or Gradle. The reported contract binds the approved Java executable
and JDK directory, but its effective-runtime field stays UNOBSERVED. In
particular Gradle may strip driver `user.home`; no effective driver-home proof
is inferred. Qualify actual launcher/driver/test/server processes and artifacts
under a separate native grant. Existing case/report, endpoint and concurrency
gates remain mandatory.

`observe.preflight` is the shared read-only actual-call validator used by the
observer and static native/ordinary planners. It checks actual argv[0] and Node
bindings, explicit files/executable modes, env-i nested launchers, HOME/TMPDIR,
embedded Java temporary/home/JDK options and bound init paths. Typed native
observers also carry the derived fixed argv/environment/directory/file contract.
Controller dependencies must be declared as immutable bindings: stale bytes
fail without importing or executing them. Unknown path/file entries in a strict
contract fail. This validates the declared closure, not automatic SDK or import
discovery.

Output freshness applies to the command being admitted, not every directory
beneath an evidence parent: earlier before-guard outputs may already exist.
HOME/TMPDIR emptiness applies to the compile first writer, not later unit/server
writers or read-only report verification. Existing output reuse is still rejected
at each actual launch. Historical specs/freezes are not edited or upgraded;
changed helper/source heads need fresh review and gates. All independent final
guards and source/context isolation obligations remain unchanged.

## Guard dispatch and full case/JVM evidence audit

Existing `{manifest, sha256}` guard rows still dispatch to `verify_inputs.py`.
A new explicit host row has exactly `kind: "host_metadata"`, `manifest`, `sha256`,
`policy`, and `policy_sha256`. The planner statically validates the host snapshot
and policy using tracked `host_metadata` schema validators, and binds both files.
It emits `host_metadata.py --manifest ... --manifest-sha256 ... --policy ...
--policy-sha256 ...` for both host phases. It never converts a host snapshot into
a raw inventory or drops a host guard. Host runtime paths and bytes must match
the approved executable/PATH roles. Other raw and ZIP guards keep their original
verifier. Explicit cache baselines must remain raw typed inventories.

`native_report.py --contract PATH --contract-sha256 SHA` is the read-only full
case/cap audit ported from the manager's V9 evidence rules. It imports only the
tracked checker and local support code, never a contract-selected helper or SDK.
The strict version-1 JSON fields are enumerated in `native_report.FIELDS`:
source/freeze identity, all immutable bindings, required-case inventory and unit
sources; Java/JDK/home/temp/daemon paths; requested four-role numeric five-field
cap tuples (`heap`, `metaspace`, `code`, `direct`, `processors`); three ordered
compile/unit/server job rows; prefix observers and absence receipt; explicit
build/report/unit-XML roots, init-script binding, run ID/start and RSS contract.
Job rows contain `name/config/config_sha256/output/reports`; prefix rows omit
`reports`. The version-1 output contract is fixed to the selected frozen root's
`java/build`: unit XML is exactly `test-results/test/TEST-*.xml`, GameTest XML is
exactly `reports/gametest.xml`, and the descriptor is exactly
`resources/gametest/fabric.mod.json`. Relocated build/report roots need a separate
reviewed contract extension. Actual Gradle argv must select that root's `java`
project, fixed offline tasks and pinned init script; unsupported output overrides
fail closed.

The audit retains exact source-derived identities, the complete explicit XML
file set (no hard-coded 35/37 shortcut), secure fresh XML checks, generated
registration, actual receipt argv/bindings/bounds, raw hashes, all EOF/cleanup
conditions, exact actual driver argv plus fresh same-PID daemon context, and
numeric launcher/unit/server flag tuples. Unit/server markers and actual pinned
fork commands are required. Duplicate/overridden flags fail. Driver context is
configuration evidence only: numeric driver flags and effective driver user.home
remain unproven. This audit does not generate numeric evidence or grant adoption.

Explicit immutable files hash in 1 MiB chunks without the report file limit;
a 125 MiB Node input is valid. Parsed control JSON is bounded to 8 MiB, individual
raw logs/daemon context to 64 MiB (and actual observer stream/total bounds), XML
to 16 MiB. No unbounded general input reader is introduced. Fresh full source and
native qualification on the changed helper head still requires manager admission;
existing successful or failed frozen runs are never rewritten.


### Primary provenance and first-writer prefix

The report contract root must equal the workflow freeze root. The complete
ordered prefix and compile/unit/server rows must equal the primary frozen plan's
names and actual observer `--plan` argv, with each config hash bound by that freeze.
All frozen source bytes and executable modes are checked. Extra, omitted, swapped
or cross-run config rows fail, even if their individual receipts passed.

The prefix consists of one or more `before-*` typed raw/host guard observers,
then `fresh-absence`, then `source-assets`. Guard argv must select the tracked
verifier with hash-bound manifest/policy data. The actual source-assets argv is
the pinned Node plus the selected source's tracked `tools/java/export.mjs`.
An opaque shell/Python code string or a receipt with a convenient name cannot
stand in for either role. Their captured windows must follow that order before
compile. Every independently approved final guard remains separately mandatory.

Use the tracked `native_absence.py --contract PATH --contract-sha256 SHA` for
`fresh-absence`. Its strict version-1 fields are `root`, `run_id`, `absent`,
`empty_unit_directory`, and `private_empty`, plus `version: 1`. The report auditor
derives the exact expected values: all selected XMLs, generated descriptor,
`java/build/lv-generated.json`, and `java/src/generated/resources` must be absent;
the unit directory must contain no old TEST XML; the two distinct HOME/TMPDIR
leaves must already exist as owned, private 0700 empty directories. The helper
rejects links and linked parents, performs only finite read-only checks, and emits
a bound JSON assertion. The auditor requires that exact assertion and contract,
not just receipt membership. It never reruns first-writer absence after builds.

Actual unit and server JVM launch argv must each contain exactly one
`-Duser.home=HOME` and one `-Djava.io.tmpdir=TMPDIR` for this run. Missing, old,
conflicting, and even identical duplicate properties fail; last-value-wins is not
isolation evidence. This includes stale V9 properties appended after current
ones. Frozen native-plan typed `lvHomeDir`/`lvTempDir` properties derive once from
the selected environment; do not append historical private paths in run-specific
init data. This repository's adapter does not generate arbitrary init scripts.
The audit proves the recorded explicit child launch arguments only; effective
driver `user.home` remains UNPROVEN. Runtime write/endpoint/concurrency evidence
still needs separate qualification and admission.


### Typed private JVM startup properties

For new typed-cap plans, the observer derives `JAVA_TOOL_OPTIONS` with exactly
private `user.home` and `java.io.tmpdir` properties. It is generated from the
existing validated HOME/TMPDIR values, bound in the actual argv/environment and
requested report, and cannot be supplied or extended by a specification field.
All role heap settings remain separate. Capless legacy plans are unchanged.
This supports Gradle's nested driver startup, which omits mutable `user.home`
from its own startup arguments. See [the profile startup contract](NATIVE_PROFILES.md).
Early and later actual JVM observations remain required; configuration and fixture
passes do not establish an effective driver-home result. Keep historical plans
unchanged and prepare new freezes after adopting the supported derivation.
