# New-plan canonical and native preflight migration (issue 250)

Git owns reusable helper implementation. Ignored frozen copies, manifests, runtime
binaries, reports and logs are evidence/data. This change does not migrate or edit
any active, frozen or historical job. Adopt only for **new plans after full exact
source tests, independent review and confirmed normal merge**. No slot, readiness,
profiling or resource policy changes are implied.

## Ordinary canonical npm

`canonical.py capture --plan PATH --plan-sha256 SHA --output NEW_DIRECTORY`
executes exactly `[PINNED_NODE, PINNED_NPM_CLI, "test"]`. npm's script uses the
ordinary zero-argument serial default. The helper rejects Node instrumentation
variables and a different Node on PATH. Manager admission remains external. It
neither opens a profiler ledger nor claims a lease release or measured RSS.

Reuse `observe.py`'s bounded private-pipe capture, output ceilings, monotonic
execution/cleanup deadlines, signal handling, live Popen-owned group cleanup and
reaping. Capture-only mode witnesses descendants without reading memory counters.
It never signals recorded/witnessed PIDs. Detached survivors, incomplete EOF,
overflow, interruption or altered bindings fail; the owner must inspect unsupported
survivors. A hard-killed runner has no guaranteed receipt or cleanup. Preserve it
as interrupted/unknown, never infer success. Receipts are exclusive and fsynced.

Prepare a JSON object with **exactly** these fields, as ignored per-job data:

| Field | Value |
| --- | --- |
| `cwd` | Absolute committed clean checkout |
| `source` | `runner.source_identity(Path(cwd))`, including head/tree/all tracked bytes |
| `base` | `{ "ref": "literal commit SHA", "commit": "same SHA" }` |
| `dependencies` | Label → `{ "ref": "declared ref", "commit": "exact commit SHA" }` |
| `inventory` | Complete ordered `tests/inventory.json` rows; exact file set also checked |
| `node`, `npm_cli` | Absolute pinned executable and npm CLI JS paths |
| `bindings` | Absolute path → SHA-256 for node, npm CLI, canonical.py, observe.py, runner.py, tools/workflow/verify_inputs.py and every guard manifest/additional immutable input |
| `guards` | Array of `{ "manifest": "absolute path", "sha256": "approved manifest hash" }` |
| `run_id`, `not_before` | Fresh unique manager plan identity and positive Unix timestamp lower bound |
| `timeout`, `cleanup_timeout` | Finite positive seconds |
| `per_stream_limit_bytes`, `total_limit_bytes` | Positive integer byte ceilings |

Declare the complete runtime support closure (npm modules, interpreter libraries,
JDK/Gradle and native payloads as applicable) in hash-bound `verify_inputs` manifests.
The launcher verifies these before/after; its own plan hash is included in capture
bindings. Bind config and manifests as workflow tools, or equivalently include them
in the explicitly frozen immutable closure. Keep helper paths in the checkout;
workflow already freezes tracked source bytes. If copying helpers into an external
bundle, preserve `tools/test-runner` and `tools/workflow` layout and generate bindings
for that actual copied closure before the outer freeze. No automatic import scan
claims runtime completeness.

Run `canonical.py verify` with the **same** plan/hash/output. It launches no tests.
It requires successful exit, unchanged source/base/dependencies/guards/tools/runtime,
owned cleanup, complete bounded logs, matching log hashes and a fresh receipt.
TAP must have one version header, every subtest/result with contiguous local numbers,
complete nested/root plans, success diagnostics and exactly one complete final
summary consistent with actual test/suite counts. Missing, malformed, contradictory,
skipped/todo/failed or truncated output fails. npm/application preamble before the
header is opaque diagnostic text (TAP fragments there fail); inside TAP only the
supported Node success dialect is accepted. New reporter syntax requires reviewed
support. No hard-coded current case/file counts or summary-only minimum is used.
This proves complete emitted TAP for the bound runner/inventory, not an independent
static enumeration of every dynamically authored assertion. The implementation and
its frozen source inventory remain part of review.

The verifier prints a JSON result to the outer workflow's hash-bound command log.
Use workflow freeze/run/verify/report around capture and verification, with an
explicit manager slot. Preserve exact argv/exit and raw log hashes, source/base,
dependencies, runtime and tool identities there. No mutable report establishes its
own trusted criteria. Do not adopt new helpers into existing admitted attempts.

## Existing guards, without a second framework

- `source-guard.py`: superseded for new plans by workflow's source/head/tree/base/
  dependency/tool/runtime snapshots and unchanged checks before/after execution.
  Use a committed clean checkout. Freeze the literal base, not a moving branch.
- `runtime_guard.py`: use `verify_inputs.py` version-1 manifests. Include directories,
  raw files and symlink target text. Declare referent bytes separately, including
  external referents; old link-plus-referent semantics must not disappear silently.
- `verify-payloads.py`: use raw `file` rows for byte identity, explicit `zip` rows for
  exact entry-name/content inventories; reject extra/missing entries. A ZIP row
  alone does not bind container bytes; declare a separate explicit raw inventory
  when both contracts are required. Source file modes belong to workflow's source
  snapshot. Runtime executable modes need an explicit manager setup check if required.

Read [input verification](../../skills/living-villages-workflow/references/input-verification.md).
Generate fresh manifests from reviewed frozen data; never accept a manifest's new
hash at verification time as authorization. Existing verifier tests cover symlinks,
missing/extra/drift and ZIP inventories; canonical fixtures add before/after guards.

## Native required cases

`python3 tools/java/verify-required-cases.py inventory --root CHECKOUT [--unit RELATIVE_JAVA]`
prints source-derived data: all registered FabricGameTest classes and all supported
`@GameTest` methods, optional explicitly selected `@Test void` unit sources, their
hashes and registration hash. Save and bind it before execution. No handwritten
per-job case list or private paths belong in source. This conservative extractor
supports the repository's authored style, not arbitrary Java syntax or dynamic/
parameterized factories; unsupported annotations fail rather than claim coverage.

After a **fresh** run, create a report inventory array of
`{ "kind": "server or unit", "path": "report path", "sha256": "raw report hash" }`.
Bind that file's hash in the verification command and preserve it with the outer
workflow's run evidence. Verify with:

```text
python3 tools/java/verify-required-cases.py verify --root CHECKOUT --manifest INVENTORY --manifest-sha256 FROZEN_HASH --reports REPORTS --reports-sha256 REPORTS_HASH --not-before RUN_START_UNIX
```

The start lower bound comes from the actual admitted native attempt; bind that
command/data in a fresh postrun verification freeze. Never derive it from a stale
report. Require unchanged source/registration, bounded regular hash-matching fresh
reports, nonempty well-formed XML, truthful suite counts, no failure/error/skip,
and every required class/method identity exactly once across unit/server reports.
Fabric's `classname` describes the structure template, **not** the Java test
class. Inventory version3 binds each server method's `template_name` from its own
explicit authored `@GameTest` annotation. That method's exact template identifier
(including `fabric-gametest-api-v1:empty` or a declared custom identifier) is
accepted only with an exact qualified class-and-method report name. A template
from another method/class cannot be borrowed. No namespace wildcard or XML-derived
criteria are accepted. Java classname matching and absent-classname qualified
name support remain available only for methods declaring the exact pinned
default-empty template. Custom templates require the exact template classname
and qualified Java case name together. Short qualified names such as
`villagegametests.method` require exactly one class/method match across the entire
inventory; bare methods, substrings and ambiguous short-class identities cannot
use the template fallback. Existing default-empty Java-class-plus-method report
forms are unchanged; unit identity has no template fallback. Missing,
extra, colliding or duplicate identities fail. Retain existing custody, quarry,
Storekeeper and route verifiers as additional mechanic-specific gates; this helper
supplies common complete accounting and does not copy their assertion frameworks.
Fixture XML tests establish checker behavior, **not native gameplay execution**.

## Audited provenance and provisional plans

The issue's management audit identifies six executed cache-only helpers:
`actual-canonical-npm.py`, `verify-canonical-tap.py`, `runtime_guard.py`,
`source-guard.py`, `verify-payloads.py`, `check-current-server-cases.py`.
Their new-plan replacements are respectively canonical capture/verify, tracked
verify_inputs, workflow snapshots, tracked verify_inputs, and the required-case
checker above. Retain historical bytes and job manifests unchanged.

`verify_inputs.py` was already tracked. The bundled historical budget runner was
already Git-backed; neither is missing source. `run-route-report-with-quota.py`
was bundled but unexecuted: do not adopt it. Existing opt-in budget/launcher policy
continues to govern any future use.

The unadmitted Farmer archive/setup runner and Baker focused launcher are explicitly
**superseded for future plans**, not copied here. Their owners/manager must reseal
new plans using workflow argv orchestration and owned bounded capture, the tracked
Gradle entrypoint plus reviewed manager-pinned Gradle/JDK setup, verify_inputs raw/
ZIP inventories before/after and the native checker. No provisional archive is
admissible merely because it can be extracted. Native INADMISSIBLE states stay so
until a new independently reviewed slot/source/runtime plan is admitted. If new
extraction code becomes necessary, track and test bounded traversal/duplicate/link/
size/input/receipt handling first; do not resuscitate a private cache runner.
Move lasting Baker mechanic assertions from focused-coverage into the owning
Baker/guide tests in that worker's PR; generic guide/inventory checks use tracked
source checks. This tooling PR changes no other worker's branch or fixtures.

## Observer fixture readiness and failed-test diagnostics

The observer lifecycle fixture installs dispatcher handlers before creating its
coordinator. Early signals are latched until an invocation-owned child handle and
coordinator worker/lease readiness are established. Sampling fault injection waits
for explicit dispatcher relay-ready **and** worker/lease-ready markers. Deterministic
cases signal before spawn and during a forced pause after coordinator readiness but
before child-handle assignment. A negative control restores the old unhandled-signal
schedule and requires a failed dispatcher result; a parent-death EOF channel still
allows the coordinator to reap its own worker and release only its own lease.

Fixture cleanup uses live owned Popen handles, a private cooperative stop marker,
parent-death EOF and finite watchdogs. Observer execution/cleanup deadlines and all
EOF, residual, reap, empty-ledger, unrelated-sentinel and stable-log assertions are
retained. No historical saved PID is used for signalling. On any real test/subtest
assertion or cleanup failure the private `lv-observer-*` temporary directory is
retained, and its path is printed in the outer log. It contains the raw receipt,
stdout/stderr, ledger, dispatcher/coordinator event traces and
`failure-diagnostics.json` with results and current owned-handle return codes.
A synthetic private-TestResult regression checks that retention before deleting
only its own deliberately failed, fully reaped probe.

The earlier combined-candidate failure's precise dynamic cause remains unknown:
its original inner diagnostics were deleted. The old fixture had a concrete relay
readiness gap; lease presence alone did not prove dispatcher readiness. The actual
Node adapter already installs handlers before spawn. This fixture repair does not
claim a proven production observer or Node adapter defect, alter their behavior,
or transfer an earlier own-head pass to a distinct combined candidate. Full gates
and independent review must use a fresh exact-source freeze.

## Four-node validator-chain fixture diagnostics

The topology fixture still executes three validators and a real syntax-check leaf,
requiring four Node descendants (plus its Python coordinator), weight four,
serial/isolated parity, exclusive admission and rejection of under-reservation.
It inherits the runner's regular-file stdout/stderr logs across the nested chain.
Those logs retain the existing runner byte ceilings, execution bounds, owned group
cleanup and hash seals. Inner synchronous pipe capture is not needed for those
assertions. In the execution sandbox it produced `spawnSync EPERM`, including a
record with status zero **and** a nonempty spawn error; neither value is ignored.
The fixture now requires no spawn error, no terminating signal and status zero.
No sandbox policy or production validator behavior is changed.

Small per-command diagnostic rows outside the frozen synthetic source record the
exact argv, inherited-output mode, status, signal and bounded explicit spawn error
code/message. A controlled invalid JavaScript leaf verifies actual syntax failure,
raw `SyntaxError` capture, failed job exit, empty lease ledger and matching sealed
log hashes. Runner-test failures retain the private temporary source, reports,
event stream, raw logs, ledger and a hashed `failure-diagnostics.json` inventory;
the path appears in the unittest log. This avoids losing nonenumerable Error
messages to the native JSON event serializer or deleting evidence during teardown.
Old failed runs remain failed evidence; fresh gates must use the rebased source.

## Exact JUnit injected-parameter identities (inventory version 2)

New inventories retain each unit method's source-derived `parameter_types` and
`display_name`. The supported authored forms are `@Test void method()` and a
single fully qualified
`@org.junit.jupiter.api.io.TempDir java.nio.file.Path parameter` injection. The
latter has type `java.nio.file.Path` and JUnit display `method(Path)`. Short imported
parameter spellings, unknown annotations/types, varargs, annotation arguments,
multiple parameters and overloaded/colliding methods are unsupported and fail
closed; extend this conservative grammar only with reviewed source/runtime evidence.
Qualified unsupported test annotations are counted, so they cannot silently vanish
from an otherwise supported source file.

Unit XML must match the exact source-derived display, including method/type case,
parentheses and parameter count, together with the Java classname guard. The
verifier does not strip arbitrary parameters or infer a source type from XML.
No-arg `method()` cannot stand in for `method(Path)`. Fabric qualified/template
matching remains server-only. Existing duplicate/missing/unsuccessful-case,
raw-report hash, freshness and unchanged-source checks continue to apply.
Regenerate **new** version-3 manifests after review/merge; unit parameter/display
fields retain their version-2 meaning. Never rewrite active/historical version-1
or version-2 manifests or upgrade a failed run to passed.

For archived native compatibility proof, verify the manager's immutable input and
archive inventories before/after, compare the entire relevant Java-source manifest
with the originally qualified freeze, then run the checker against the original
report paths/hashes and original native start bound. Do not touch report mtimes or
replace that lower bound with the proof's current time. Record this as a new
read-only checker proof, not a new native execution or reuse of prior failed gates.

## New-plan preparation and static actual-argv check (issue 269)

`canonical_plan.py` is a standard-library adapter over canonical, workflow and
verify_inputs. It prepares data and checks a **new** frozen workflow without
launching npm, Node, capture or any test command. It grants no slot and does not
establish TAP success, readiness, independent review or combined-source success.
Adopt only after exact-source full gates, independent review and confirmed merge.
Do not edit or rehabilitate historical/active freezes or failed attempts.

Run the adapter from the reviewed tooling checkout. Select an explicitly clean,
committed absolute checkout. Supply an ignored JSON specification with all fields
in the canonical table above **except `source` and `inventory`**. Those two fields
are derived by existing `runner.source_identity` and `runner.inventory`; the full
ordered inventory and exact test-file set are checked. `base` and every dependency
must have identical literal 40-character commit SHA `ref` and `commit` values.
Choose a fresh manager `run_id`, current positive `not_before`, finite positive
execution/cleanup bounds and positive integer byte ceilings.

`bindings` must explicitly provide approved hashes for pinned absolute `node` and
`npm_cli` files, each approved guard manifest and every additional immutable input.
`guards` must be a nonempty list of `{ "manifest": "/absolute/manifest.json",
"sha256": "approved hash" }` rows. No guards/runtime paths/hashes are discovered
or approved by this command. Declare complete runtime/support closures in those
version-1 verify_inputs manifests. Explicit manifest verification may walk the
**declared** roots; preparation is not a runtime discovery scan. The adapter adds
the four tracked checkout helper bindings itself and rejects conflicting supplied
hashes, duplicate guards/JSON keys, missing/unbound/changed inputs, copied helpers,
unsupported canonical Node environment, stale source and nonliteral commits.

For example, using explicitly reviewed paths/hashes (uppercase names below are
placeholders, not automatic approvals):

```bash
python3 tools/test-runner/canonical_plan.py prepare \
  --spec /APPROVED/NEW/spec.json --spec-sha256 APPROVED_SPEC_SHA256 \
  --output /EVIDENCE/NEW/plan > /EVIDENCE/NEW/preparation.json
```

The fresh output directory is reserved exclusively. Existing or partial directories
are rejected; no file is overwritten. It contains `canonical.json` and
`workflow-plan.json` (capture then verify with identical config/hash/output).
Stdout records source/head/tree/tracked hashes, base/dependencies and generated
plan hashes, plus the input specification hash. Evidence inside a checkout must
be ignored. Never place it in tracked source or follow output symlinks.

Freeze the generated argv with the existing workflow, binding the config and
approved immutable manifests/extra files as external tools. **Do not pass
canonical.py, observe.py, runner.py or verify_inputs.py to `--tool` or
`--tool-binding`.** Their paths and imports remain in the exact source checkout.
Workflow already freezes their tracked bytes. Configs and manifests may be copied
because their bytes do not depend on Python `__file__`. Internal absolute guard
paths remain bound and verified before/after capture; keep those approved original
inputs available and unchanged too. No automatic internal config rewrite occurs.

```bash
python3 skills/living-villages-workflow/scripts/workflow.py freeze \
  --root /CHECKOUT --state /EVIDENCE/NEW/workflow --base LITERAL_BASE_SHA \
  --plan /EVIDENCE/NEW/plan/workflow-plan.json \
  --runtime node --runtime npm \
  --tool-root /COMMON/APPROVED/ROOT \
  --tool /EVIDENCE/NEW/plan/canonical.json \
  --tool /APPROVED/GUARD.json
# Add every additional immutable binding as --tool and each exact dependency
# as --dependency LABEL=LITERAL_SHA. tool-root must contain all copied inputs.
python3 tools/test-runner/canonical_plan.py validate \
  --freeze /EVIDENCE/NEW/workflow/freeze.json --freeze-sha256 FROZEN_FILE_SHA256
```

Pin PATH beforehand so workflow's `--runtime node` and `--runtime npm` resolve to
the exact declared files; do not widen PATH to make validation pass. Alternatively
bind runtime files through the explicit tool closure. Validation checks the real
post-rewrite argv, interpreter, config hash, checkout source/base/dependencies,
workflow snapshot and every binding against frozen tools, runtime fingerprints or
tracked helper bytes. It allows a hash-matching copied config and guards; copying
a helper is rejected even when the copied bytes are identical. Capture and verify
must name the same bound config and a fresh absolute capture directory. This check
is deliberately prelaunch: an existing capture directory is rejected. Retain its
JSON result, exact validation argv/exit and raw log hash in the handoff. Static
success does not execute capture or establish runtime execution compatibility.

Only after manager admission use existing workflow `run --slot-grant`, then
`verify`/`report`; capture/TAP verification and owned finite cleanup stay unchanged.
Workers still need their own full npm and approved source-only checks on the exact
committed head, independent source review, then distinct exact combined gates.
Generated guide/PDF/release work remains paused under current manager artifact
policy. Synthetic adapter fixtures are not full gates or Minecraft/Android/Xbox
acceptance. Full tests require a slot; never self-admit from this static result.

## Native preparation and actual-argv validation (issue 273)

The provisional [native plan adapter](../java/NATIVE_PLAN.md) prepares the narrow
offline compile/unit/server template with explicit approved typed manifests and
validates every actual frozen argv/config binding. It also retains fresh report
collection in tracked code using the existing exact required-case verifier.
Preparation/static validation never launches native commands or grants admission.
Adopt only after full own gates, independent review and confirmed merge. Keep
ordinary own npm plans on merged canonical_plan.py and historical freezes intact.

## Method-bound native templates (inventory version3)

The conservative server grammar is a top-level `[public] [final] class Name
implements FabricGameTest` in `Name.java`, with an unqualified `@GameTest(...)`
directly preceding `[public] void method(...)`. Every method must explicitly
provide exactly one `templateName`. Supported values are:

- A plain, unescaped, canonical lowercase namespaced string literal, for example
  `templateName="living_villages:clearing_support"` or `"example:path/name"`.
  Namespace/path characters are `[a-z0-9_.-]` with single separating path slashes;
  empty, `.` and `..` path segments are rejected.
- Exactly `FabricGameTest.EMPTY_STRUCTURE`, with the explicit single-type import
  `net.fabricmc.fabric.api.gametest.v1.FabricGameTest` and no shadowing declaration.
  Its reviewed pinned value is `fabric-gametest-api-v1:empty`.

The other reviewed annotation members are `batchId` (ordinary quoted Java string)
and `tickLimit` (decimal digits); duplicate or other members fail closed. Commas,
parentheses, URLs or comment-like text inside strings cannot supply annotation
members. Comments are removed without changing source offsets; unrelated strings
cannot register tests. Structural Unicode escapes, escaped/text-block template literals,
concatenations, aliases, method calls, omitted/default templates, qualified test
annotations, nested test classes/methods and other unreviewed styles fail rather
than guess their runtime meaning. This is not a Java compiler or constant evaluator.
Extend the grammar only with owning tests and independent review of actual source
and runtime behavior.

Unicode handling follows the eligibility rule in [JLS21 section3.3](https://docs.oracle.com/javase/specs/jls/se21/html/jls-3.html#jls-3.3).
Eligible escapes with one or more `u` markers and exactly four hex digits may occur
in ordinary string, character or text-block **payloads**, including control values
such as `\u0000` and `\u202e`. They remain unchanged in the authored view and are
masked only as part of their complete literal, preserving source offsets. They
must not translate to that literal's quote delimiter, a backslash, CR or LF.
Eligible escapes in declarations, annotation syntax or comments, malformed eligible
escapes, and boundary-changing literal escapes fail closed rather than being
removed or used to infer declarations. Translated backslashes are rejected before
they can affect subsequent eligibility. Raw contiguous-backslash parity therefore
suffices for every accepted prefix: an ineligible escape-looking sequence after a
literal backslash pair stays ordinary text, even if its following digits would
be invalid as a Unicode escape. Custom template IDs still require plain unescaped
literals or the reviewed imported constant; payload support never decodes a
custom template criterion or relaxes report identity. This is a conservative
source grammar, not general Java compilation or native execution evidence.

Verification regenerates the entire inventory from the exact source before
matching reports, including registration/source hashes and every method's template.
Annotation changes (even changing a constant to an equal literal), source comments,
manifest template tampering and registration drift therefore fail unchanged-source
criteria. Template classname comparison is exact and case sensitive. Qualified
server report names retain the existing Fabric case-folding/optional `()` contract,
and must be exactly `Class.method` or `package.Class.method`; short-class ambiguity
fails globally even if their declared templates differ; use the full package-class
identity in that case. No bare method gains authority from a template classname.

Custom qualification applies to every source-derived `template_name` other than
exactly `fabric-gametest-api-v1:empty`, including `living_villages:clearing_support`.
Such a method requires **both** its exact template in the report's `classname`
and its qualified Java case name. An absent/empty classname, Java full/short
classname, default-empty template, unknown template or another method's template
cannot substitute for that proof, even when the method name is correct.
Only methods explicitly declaring the exact pinned default-empty ID (via the
supported literal or imported constant) retain the legacy Java-class+method and
empty/Java-class+qualified-method report forms. That legacy path makes no custom
template claim. Bare names remain forbidden for template-classname reports and
absent-class reports. JUnit matching is separate and unchanged.

Source-derived metadata acceptance is **not** native engine metadata, template
loading, callback composition, gameplay or harvest-conservation proof. Bind actual
structure/resource/SDK bytes through existing source/runtime input guards, then
run independently admitted native gates. A full inventory still requires every
registered case: a partial report cannot silently satisfy it. Do not change a
historical frozen inventory, copied helper or failed result; create a fresh bound
version3 inventory/plan after review. Native/full test slots and guide/PDF/release
artifact pauses are unchanged.
For complete **new ordinary worker** bundles, the provisional
[ordinary adapter](../workflow/ORDINARY_PLAN.md) composes this merged planner with
source/Python observer data, workflow freezes, approved original input references
and four independent final guards. It still validates the actual canonical argv
with `canonical_plan.validate`; no hand-written npm substitute or old-plan rewrite
is accepted. Preparation verifies immutable runtime inputs without executing tests.
Use currently merged helpers, root grants and original approved inputs for that
adapter's own qualification; candidate fixture success cannot self-qualify it.

The ordinary adapter's primary execution entries are non-runnable templates, not
a reuse of its preparation authority. Source begins with runtime/host before
checks; a distinct canonical-before state must succeed before the unchanged
two-command canonical freeze. Own qualification uses the trusted merged fdbf
workflow executor with `--root /home/chris/.codex/worktrees/8aad/MyWorld` and
manually frozen/reviewed actual argv. Candidate self-validation is static evidence
only; it proves neither adoption nor own/combined full gates.

## Independent native profile preparation (issue 257)

For new, separately reviewed/admitted attempts, see
[`tools/java/NATIVE_PROFILES.md`](../java/NATIVE_PROFILES.md). The tracked profile
provisioner reuses these input guards, source identity, bounded owned observer
and exact required-case checker. Preparation runs no build/server and grants no
slot. Its first implementation is fixture-qualified only; actual clean-home,
endpoint and concurrency qualification remain separate master-granted work.
Keep active/historical plans and held inputs unchanged.

## Shared actual-observer preflight

`observe.preflight` validates actual executable/Node binding requirements and
read-only filesystem/environment facts before the observer reserves output.
Native and ordinary static validators call the same implementation on the
actual generated or frozen observer kwargs; Python signature compatibility alone
is insufficient. Typed JVM roles and their requested-versus-effective limits are
documented in [the native adapter](../java/NATIVE_PLAN.md). This is neither
runtime qualification nor permission to rewrite a historical freeze or skip an
independent closing guard.

Native guard selection is schema-aware: host snapshots require the tracked
host_metadata verifier and bound policy, while raw/ZIP inventories retain
verify_inputs. No schema conversion is permission to drop a guard. The tracked
native_report audit streams large immutable bindings separately from bounded
logs/XML; it preserves full source cases and JVM-evidence rules and does not
replace independent closing verification. See NATIVE_PLAN.md.
