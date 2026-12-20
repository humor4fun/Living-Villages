# Current admission for new local preflights (issue 288)

A saved grant string and a passing frozen old checkout do not establish current
permission. For new grants, check current admissions **before checkout changes,
preparation, or launch**. Never detach, reset or rebase to make an old queued grant
fit. A mismatch means hold source and ask the master to reconcile the selected
source/slot. Root owns admissions; this helper never edits it, creates a slot,
chooses authority, approves runtimes/baselines or changes configuration.

This opt-in helper is for new plans after exact-source full gates, independent
review and normal merge. Preserve every active/historical freeze and observer.
The existing observer retains bounded cleanup of its live Popen-owned group;
neither this checker nor a recorded PID authorizes process control.

## Explicit selection

Save an ignored, manager-reviewed JSON selector with exactly these fields. Bind
its SHA-256 in the launch request. These example values are placeholders, not a
grant; obtain the actual current record from root.

```json
{
  "version": 1,
  "repository": "humor4fun/Living-Villages",
  "admissions": "/PRIMARY/.build-cache/management/builds/preflights/admissions.json",
  "registry": "/PRIMARY/.build-cache/management/worker-chats.json",
  "worktree": "/OWNED-WORKTREE",
  "owner_thread_id": "01234567-89ab-4def-8123-456789abcdef",
  "worker": "288",
  "execution_owner": "worker288",
  "slot": "R1",
  "grant": "EXACT-CURRENT-TOKEN",
  "head": "EXACT-40-HEX-HEAD",
  "tree": "EXACT-40-HEX-TREE",
  "phase": "source",
  "state": "reserved",
  "kind": "ordinary"
}
```

The repository-scoped merged ownership helper verifies the origin, registry worker,
registered isolated worktree and selected administrative owner marker. Registry
and admissions must be explicitly named canonical paths under that Git primary
checkout. No alternative copies, symlinks or fallback authority are accepted.
The existing version-1 admissions format need not acquire new global fields:
`slots[SLOT]` must match `execution_owner`, `grant`, `source_head`, `tree`, `phase`
and `state` exactly. Worker must equal an explicit slot `worker` string or the
slot's existing issue number converted to text. An optional repository field must
match. `new_execution_authorized` is required and must be the JSON boolean `true`;
omission, `false`, null, numbers, strings and containers all reject new execution.
Missing phase or other required selected fields fails; root must supply a new
explicit grant, not workers
filling defaults. Allowed primary states are `reserved`, `admitted`, `running`.
A differently named state is rejected, even if it sounds active. Unknown state,
revocation, malformed/missing/duplicate-key JSON, wrong worker/head/tree/owner or
changed selector fails closed. Ordinary checks ignore unrelated slot content and
timestamps; they do not hash the whole mutable authority document.

Run from the unchanged reviewed checkout, using merged checkout helpers:

```bash
python3 tools/workflow/live_admission.py --selection /ABS/selection.json --selection-sha256 APPROVED_SHA256
python3 skills/living-villages-workflow/scripts/workflow.py run --state /ABS/NEW_STATE --slot-grant EXACT-CURRENT-TOKEN --admission-selection /ABS/selection.json --admission-selection-sha256 APPROVED_SHA256
```

Standalone checking launches no test/preparation child and performs only read-only
Git queries. It does not authorize a subsequent checkout mutation. Workflow
`freeze` and `run` both accept the paired optional flags. Freeze checks before
preparation and again before runtime probes. Run checks before recording an attempt,
again after locking, before each command/reuse, immediately before Popen, and at
successful completion. Use the same approved selector on both freeze and run. New
freezes bind the checker/ownership helper bytes; attempts record the selector
path/hash. No flags preserves existing behavior, not current admission
proof. A revoked stage is recorded interrupted and subsequent primary stages stop.
An already-running child is allowed to finish its existing bounded observer cleanup;
there is no asynchronous cancellation or polling lease.

Use a separate command for each primary stage. A compound shell child or a child
that launches several internal stages cannot receive boundary checks from the outer
workflow. Do not hide additional primary work there. Recheck before each separate
source group, canonical capture/verification group and Native preparation step.
The generic workflow itself adds no timeout; use the existing finite observer plans.

## Closing guards and finite Native preparation

Required closing guards for actually-started work must be executed independently
by its owner after **every** outcome, including primary failure, revocation,
interruption or failed earlier closing guards. Invoke every frozen guard separately
through the existing manager's finally route; do not send the closing list through
a fail-fast sequential workflow. Preserve each exit/log hash and aggregate failures
after all attempts. No closing guard is conditional on current primary admission.
There is deliberately no `--cleanup` exemption, resume exemption, new-primary bypass
or automatic cleanup-plan launcher here. Final guards remain their independently
approved finite read-only commands; this rule cannot authorize npm, preparation,
source retargeting or other primary work under a cleanup label. Hard kill of the
owner may prevent final guards: report them missing/interrupted, never passed.

For a separately granted finite Native preparation window use
`kind: "native-preparation"`, `phase: "native-preparation"`, and state `reserved`
or `admitted`. Before each mutable S/P baseline traversal/copy, recheck. The canonical
N1 record must be the selected preparation reservation, or explicitly quiet
(`free`, `released`, `terminal_passed`, `terminal_failed`). Missing, running,
reserved-by-another, pending-audit and unknown states reject traversal. The separate
`native_project_context_hold.state` must be `released`. Root still owns exclusive
writer scheduling, finite bounds and the selected S/P paths. This is not a baseline
capture command or evidence of quiescence beyond the declared current records.

Every read/check followed by exec/traversal has a **non-atomic last-check/exec race**.
Admissions, Git and files can change after the last check, including an edit restored
before another check. This is no atomic daemon lease, writer lock, general command
sandbox, host resource measurement or completeness proof. Admission depends on
root accurately recording all writers. Maintain existing immutable runtime/source
checks, independent final guards and manager scheduling. Never adopt this provisional
checker into a currently admitted job or silently reinterpret historical evidence.
