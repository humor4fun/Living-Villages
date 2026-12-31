---
name: living-villages-workflow
description: Freeze and verify Living Villages local test evidence, resume identical preflights, inspect repository worktree owners, and report the existing worker and GitHub queue. Use for worker readiness, manager status and isolated-fork recovery, not release generation or automatic integration.
---

## Development checks and release checks

On a development PR update, reuse the last passing development scope only when
the exact previous head is in the short first-parent history and the PR,
base, OS, workflow and selector still match. Missing evidence means run the
affected checks for the entire PR. Test the current merge checkout each time.
Keep integration and release verification independent of this shortcut.

During development, start with **one affected test on one OS**. Use Linux by
default. Choose Windows or macOS for a platform-specific problem. Stop at the
first failure and send its exact commit, command and log to the owner. A small
test edit needs a focused rerun. Keep independent work moving while the manager
queues applicable code reviews. Avoid duplicating the same gate on every host.

- Run a changed Node test with `node --test tests/example.test.js` using its
  repository path. Use the affected Java unit task for Java code, and a matching
  native fixture for server behavior. Use release-tool fixtures for CI changes.
- On PRs and pushes to main, `verify.yml` runs a single suite on one Ubuntu
  runner. When both Bedrock (Node/source) and Java (Gradle) are selected,
  separate Ubuntu runners test the same checkout in parallel. A failed job
  cancels its peer. Only a complete pass can narrow the next PR edit.
  Workflow fixtures run once alongside source checks when split. **Run workflow**
  lets you target one OS and scope. Choose `native` for server behavior.
- Record exact source and scope. Report skipped and untested hosts honestly.
  The manager reviews the scoped result once per candidate and requests
  additional checks only for uncovered behavior, conflicts or release gates.
  Production gameplay changes still require applicable edition tests before
  merging. A failed test stays open until it passes on repaired code.
- Full cross-OS checks, generated-guide validation, packaging and release
  evidence belong to the authorized `full_artifacts: true` release path.
  Ordinary runs do not qualify a release or authorize publication.

Use the tracked Python standard-library helper from the repository root:

```bash
python3 skills/living-villages-workflow/scripts/workflow.py --help
```

Read `AGENTS.md` and the manager's current `.build-cache/management/builds/protocol.md`, `artifact-policy.json`, and `../effort-policy.json`. If these ignored local files are absent after cloning, read versioned `docs/implementation/PR_BATCHES.md` and [the master issue](https://github.com/humor4fun/Living-Villages/issues/1); request current policy/grants from the manager. Do not invent local management state. These files carry current cadence, artifact pauses, effort and slot policy; do not infer permission from old labels or this skill. Keep the configured model. Worker source and applicable checks must finish before ready/review. Owners fix their source and conflicts; managers review and integrate. Never merge, close, admit or cancel other workers through this helper.

## Recover an approved isolated fork's owner

Prefer purpose-built project/thread inventory tools when available. Save a repository-scoped snapshot before an explicitly authorized isolated fork. If that fork returns only a pending client ID, compare after its Git worktree appears:

```bash
python3 tools/workflow/worktree_owners.py --root . > /tmp/worktrees-before.json
# Perform only the explicitly authorized fork with environment: {type: "worktree"}.
python3 tools/workflow/worktree_owners.py --root . --before /tmp/worktrees-before.json
# Optional: also compare the existing workers/workerWorktrees registry with --registry /absolute/worker-chats.json.
```

The read-only helper uses Git's registered worktrees and administrative directories to inspect `codex-thread.json` with the observed `{version: 1, ownerThreadId: UUID}` schema. This local format is not a guaranteed public API. It makes no network, task, message or Git mutations. Default inventory success only means observations completed; inspect each row's status. Comparison exposes `comparison.owner_thread_id` only for exactly one new, verified linked worktree; otherwise it exits nonzero with no selected owner. Missing/malformed/unsupported, symlinked, foreign, changed or ambiguous metadata requires inspection or a fresh snapshot. Multiple new worktrees never justify guessing, even if only one has a valid marker. Registry-only comparison finds unregistered worktrees, not proof of a new fork. The primary checkout is reported but is not an isolated-fork candidate.

Review the candidate path/head and intended ownership before using its real UUID in an otherwise-authorized tool call. Never pass `client-new-thread:*` to a real-thread-ID parameter. A failed saved-project lookup does not authorize staging in the master checkout or a same-directory fork: preserve isolation and stop recovery if no unambiguous isolated owner is observable. Do not scan app databases, authentication/settings stores or global thread history. Keep snapshots/registries outside tracked source; ownership is neither readiness nor authorization.

## Verify explicit runtime/native payloads

For explicit-path symlink-closure capture, hash-bound raw inventories, individually named ZIP-entry inventories and read-only retirement audits, read [input-verification.md](references/input-verification.md). The tracked verifier is adopted only after tests and normal merge; retain existing immutable guards for active runs. It never grants slots, launches builds or deletes files.

## Current admission for new grants (issue 288)

Read [live admission](../../tools/workflow/LIVE_ADMISSION.md). Before any checkout
change, preparation or new launch, compare the current explicitly named canonical
admissions file and selected worker/slot/grant/head/tree/phase/state. Never retarget
source to fit a delayed old grant. For new plans after normal adoption, use the
standalone read-only checker and workflow run's paired `--admission-selection` /
`--admission-selection-sha256` flags. They recheck each primary command; a stored
grant string alone is not admission. Existing/historical freezes remain unchanged.
Keep each stage separate and preserve the observer's bounded owned cleanup.
Execute every independently approved closing guard after actually-started work,
regardless of revocation, primary failure or a prior closing failure; no arbitrary
new primary work qualifies as cleanup. Native preparation additionally requires its
finite explicit window and quiet N1/project-context records before mutable S/P
traversal. The last-check/exec race is non-atomic, not a daemon lease or authority
for runtimes, slots, baselines, source mutations or model/settings changes.

## Freeze and verify source evidence

Prepare a JSON plan (an array of `{ "name": "npm", "argv": ["npm", "test"], "platform": "linux-mock" }` commands). Include the approved source checker and applicable native checks explicitly. The helper executes argv directly in the frozen worktree, so only use authorized test commands; it is not a command sandbox. Artifact generation remains governed by current policy. Bind external checker files with repeated `--tool /absolute/path`, or `--tool-binding` pointing to the manager's `tools_sha256` JSON or archived `bundle_path`/`tool_sha256` binding (archive and manifest hashes verified), plus `--tool-root /absolute/common/root`. Declare the complete runtime file closure, including relative imports/data; no automatic import scan claims completeness. Freeze copies that closure into the ignored evidence directory, preserving relative layout, rewrites matching absolute argv entries, and verifies the bundle inventory before/after execution. Invoke the copied checker via its original absolute argv entry in the plan, never embed its path inside shell strings. Closure validation compares every path/hash row in deterministic path-string order; stored inventory order remains unchanged for historical frozen bindings. Later changes to the owner's live files do not change the bundle. This binds the checker, not approval of a provisional checker. Declare dependency refs with `--dependency label=ref`. Python and npm/Node runtime bytes are fingerprinted separately; use `--runtime NAME` for additional interpreters.

```bash
python3 skills/living-villages-workflow/scripts/workflow.py freeze --state .build-cache/preflight/issue184 --base origin/main --plan /tmp/issue184-plan.json --tool /absolute/approved/checker.mjs --tool-root /absolute/approved
# After source freeze, obtain an explicit manager slot grant; this records it, never grants one.
python3 skills/living-villages-workflow/scripts/workflow.py run --state .build-cache/preflight/issue184 --slot-grant 'R2 manager grant reference'
python3 skills/living-villages-workflow/scripts/workflow.py verify --state .build-cache/preflight/issue184
python3 skills/living-villages-workflow/scripts/workflow.py report --state .build-cache/preflight/issue184 --format markdown
```

Use `run --resume` only for the same freeze. Source symlinks/submodules fail closed; use a regular-file checkout. Successful commands are reused only with identical source/base/dependency/tool/command/environment identity and verified logs. A changed snapshot needs a new state directory and a new grant as appropriate. Ignored build outputs are outside the source manifest; they are never proof of source or tool identity. No concurrent edits during tests: endpoint checks cannot detect a temporary edit restored before completion. SIGINT/SIGTERM stops only this invocation's new child process group. A hard-killed runner may leave children: report interruption, ask the owner to inspect; never kill from a recorded PID.

The migrated `python3 tools/workflow/publish_queue.py` validates the canonical plan inventory without writes. Only an explicitly authorized `--publish` creates missing marker-linked issues and refreshes the master inventory; existing child bodies change only with named `--refresh PLAN_KEY`. It checkpoints atomically and reconciles remote markers after interruption. Never use publication as queue reporting or mass-refresh existing issues during tests.

`queue --management /absolute/.build-cache/management --repo humor4fun/Living-Villages --format markdown` reads GitHub and the existing local registry/slots. `builds/preflights/admissions.json` owns current slots; `queue.json` aliases may lag. Missing or old observations are warnings, never free-slot grants. `--previous /tmp/prior-report.json` adds changes; save JSON output outside tracked source if wanted. Historical `worker_preflight` strings are preserved as `legacy_summary` observations, never parsed into passing evidence. Structured mappings remain reported claims; missing/malformed preflights and nested records produce warnings and blockers, with unknown slot states rather than free-slot inference. No report verifies evidence files or grants readiness/authorization. Malformed or unreadable local JSON is reported as unknown without rewriting it. It reports drift and blockers, never changes admissions or GitHub. Treat platform results separately: mock/Linux evidence never establishes graphical Minecraft, Android, Xbox or hosted/macOS acceptance.

Install only after validation and confirmed merge, using the tracked directory (no local state): `cp -R skills/living-villages-workflow "${CODEX_HOME:-$HOME/.codex}/skills/"`. Validate with the skill-creator `scripts/quick_validate.py` and run `python3 -m unittest discover -s skills/living-villages-workflow/tests` before delivery.

## Opt-in npm profiling (issue 234)

For an explicitly admitted same-source serial/isolated comparison, read the
tracked [runner policy](../../tools/test-runner/README.md). Keep `npm test` serial
by default. The isolated runner starts at most two file workers and needs one
manager-owned shared weighted-process ledger across all outer jobs, including
external reservations for legacy npm/source checks and nested validators. An
empty/new local ledger is not a manager grant. Freeze new commands and runtime
bindings in a new evidence directory; never change active freezes. Require exact
full case-path/name/count/status multiset parity and measured timing/RSS, plus the
ordinary full source gates, before readiness or any proposed adoption. Bounded
fixture tests do not establish full-suite parity or speedup.

## New-plan canonical/native helper retention (issue 250)

Read [canonical/native migration](../../tools/test-runner/CANONICAL.md) for the
tracked ordinary zero-argument npm capture/TAP verifier and source-derived native
required-case checker. Use existing workflow source snapshots and verify_inputs
manifests for new guards. Bind every config/manifest/runtime/tool and raw log;
ordinary npm has external manager admission, no profiler lease or RSS claim.
Keep active/historical bundles unchanged. Adopt only for new plans after full
exact-source tests, independent review and confirmed merge. Provisional Farmer/
Baker tooling requires a newly sealed plan using tracked facilities, not a copied
cache wrapper. Per-feature assertions remain owned by their feature tests.

For new ordinary canonical plans, `tools/test-runner/canonical_plan.py prepare`
derives source/inventory and binds checkout helpers from an explicitly hash-bound
specification. After workflow freeze, use its `validate --freeze PATH
--freeze-sha256 HASH` command to check the **actual rewritten argv** and immutable
closure without launching npm. See CANONICAL.md for fields and the complete
sequence. Keep checkout helpers out of `--tool`/`--tool-binding`; config/guard data
can be copied. This is static prelaunch evidence only, never slot admission, full
gate success or approval to alter existing freezes.

## New native plans (issue 273)

Read [native plan preparation](../../tools/java/NATIVE_PLAN.md) for the provisional
tracked native_plan.py adapter and exact specification/freeze sequence. It consumes
approved hash-bound typed manifests and literal pinned runtime/environment inputs,
produces fresh compile/unit/server observer configs, and checks the actual frozen
argv and nested configs without launching native commands. An unused correct
bundle config cannot satisfy a wrong observer --plan; manifest tokens must match
the referenced file. Fresh report orchestration remains tracked and delegates
exact case identity to verify-required-cases.py. No slot, scheduling, cache repair,
source integration, runtime approval or release operation is provided. Adoption
requires full exact-source gates, independent review and confirmed merge; retain
all active/historical plans and use merged canonical_plan.py for ordinary own
preflights. Synthetic fixtures are not full or native gates.

## Completed-worker archive transport (issue 291)

The separate tracked [manager skill](../living-villages-manager/SKILL.md) and
[transport contract](../../docs/implementation/WORKER_CONTROL.md) describe the
explicit `worker_control.py archive` action. It requires selected registry/socket/
CWD/owner binding, human manager authorization, exclusive sender/executor control,
fresh operation UUID and exact newest completed UUID/positive timestamp metadata.
Only stable idle or positively completed not-loaded snapshots qualify. Its shared
lock and durable write-ahead ambiguity receipt precede one selected-thread archive;
only an empty ACK records `archived`. No automatic retry or filesystem cleanup is
provided. Root separately owns post-ACK cleanup. This preflight skill grants no
archive authority; live adoption remains held until own/combined gates, review
and merge.

## New complete ordinary plan preparation (issue 298)

Read [ordinary preparation](../../tools/workflow/ORDINARY_PLAN.md) for the versioned
`tools/workflow/ordinary_plan.py` adapter. After root admits static preparation,
supply an exact committed source/base/dependency specification, approved pinned
runtime/input/host references, explicit source/Python groups, finite limits and the
selected worker's hash-bound live-admission selector. One prepare command delegates
to canonical prepare, workflow freeze and actual-argv validation; it verifies
original immutable runtime inputs but executes no tests or live host comparison.
Large immutable bindings are streamed in place with workflow `--input`; parsed
JSON control data has a separate 8 MiB ceiling. No runtime/cache copy is needed.
The source primary starts with runtime169 then qualified-host before checks. A
separate canonical-before state has exactly those two checks and must succeed
before the unchanged two-command canonical capture/verify state. The handoff
retains these freezes and four distinct independently frozen
runtime/qualified-host final guards, each with bounded observer capture and fresh
output. The selected owner must attempt both guards for each actually-started phase
through the existing independent finally route after every outcome, including
revocation or earlier failure; do not use a fail-fast closing list. Static success
is neither execution nor admission. The preparation selector/grant is immutable
provenance only; primary handoff entries are non-runnable templates with explicit
fresh-root-execution placeholders. Static validation remains valid after that
preparation grant ends, without consulting current admissions. Execution needs a
fresh root ordinary-phase grant through the trusted workflow, including all current
owner/source/slot checks. Own tooling qualification must use the trusted merged
fdbf workflow executor with `--root /home/chris/.codex/worktrees/8aad/MyWorld` and
manually frozen/reviewed actual argv, not candidate-adapter self-validation. After
adoption the candidate helper's checkout location is normal, not another defect. Adoption needs full own/exact combined gates, review and confirmed merge;
retain historical plans. Native scheduling/JVM policy, worker messaging/integration,
artifacts and releases are outside this adapter.

For new typed native plans, use the optional four-role `jvm_caps` contract in
`tools/java/NATIVE_PLAN.md`. Actual observer preflight is shared between runtime
and static validation; bind the actual executable, Node, controller dependencies,
SDK roles and embedded path inputs. Static success proves declared requested
configuration only, never effective driver home, runtime caps, endpoints or
concurrency. Earlier guard outputs need not be absent when checking later phases;
HOME/TMPDIR emptiness is a first-writer precondition. Preserve independent final
checks and require fresh exact-source admission after any helper change.

New native host guards explicitly select host_metadata with a bound snapshot and
policy; a raw verify_inputs selector must reject host schema during preparation.
Use tracked native_report for the full case/JVM evidence contract, not a cache-only
audit script. Large immutable files hash in chunks; control/log/XML readers keep
finite limits. A report PASS does not replace all independent final guards or
prove driver numeric flags, effective driver home, endpoints or concurrency.

## One admitted ordinary execution (issue 309)

Read [ordinary execution](../../tools/workflow/ORDINARY_EXECUTOR.md) for the
versioned `ordinary_executor.py` CLI and strict v1 root contract. It consumes an
existing handoff and a fresh hash-bound live ordinary execution selector; it never
allocates slots or supplies authority. Primary arrays must equal the handoff's
literal templates with only the three execution tokens substituted. Frozen inner
limits remain unchanged. Source runs once, or canonical-before gates full npm
capture/strict verification. A durable exclusive phase claim rejects reuse.
Every actually attempted primary owes both independently attempted final guards
after owned cleanup, including failure/revocation/cancellation; no admission or
primary memory floor skips cleanup. Actual uid/namespaces/environment assertions
are checked, never overridden. Bounded outer capture pins the actual helper/import, explicit immutable input and
frozen configuration closure before Popen; changed helpers cannot run during
cleanup. Finals exclude implicit production snapshot readiness, retain explicit
input bindings, and remain independently attempted. Capture retains raw log hashes
and terminal/reap/EOF/cleanup/source evidence; no saved-PID signalling or RSS claim.
Root must qualify this executor through already trusted own/combined controls and
normal merge before adoption; candidate self-execution is not qualification.
Guide/PDF/release work remains paused. Preserve interrupted claims and evidence;
never silently retry or infer missing final work passed.
