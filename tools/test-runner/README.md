# Opt-in npm isolation and measurement

`npm test` remains `node tests/run.mjs`, loading every explicitly inventoried
file in canonical upstream order in one Node process. `tests/inventory.json` is
the explicit shared inventory;
there is no glob discovery, shard filter, assertion change or automatic adoption.
The bounded fixture check also verifies that inventory matches every existing
`tests/*.test.js` and retains the order derived from a read-only snapshot of the
upstream serial runner. The snapshot includes the profession-insignia import;
there is no fixed file-count assertion. New tests must be registered explicitly,
preserving existing order. Keep upstream package-script rows when rebasing too.
The profiling runner uses Python standard libraries,
the resolved **Node 22** executable, and Node's native test-event reporter.
The workflow freeze must bind the exact runtime bytes; a Node major check alone
is not evidence that two runs used identical runtimes.

## Admission before execution

Only the master/build manager grants full-suite slots. Never change an active
frozen plan, borrow an old grant, copy a large build cache, or infer admission
from an empty ledger. Freeze source/runtime/tools/commands first using the tracked
workflow helper. A draft PR and fixture success are not readiness.

All concurrently admitted outer jobs must share **one manager-owned ledger
inode**, on the same Linux host/filesystem, with working `flock`. The manager
creates it only after accounting for all existing jobs. This example is a format,
not a grant or an instruction to create local management state:

```json
{"schema":1,"grant":"MANAGER-GRANT","total":4,"external_weight":0,"leases":{}}
```

`total` is at most four guarded descendant processes across all **profiling**
outer jobs, not four per runner. It remains four; the ledger refuses five.
Reserve any concurrently admitted heavy jobs in `external_weight` under that
same lock **before** starting them. The planned full comparison instead requires
an explicit **exclusive benchmark window**, with no other heavy Node or N1 job,
so external weight is zero. A reserved future window is not a current grant.
Do not change `total`, `grant` or `external_weight`, replace/unlink the ledger
inode, or increase host load during an admitted comparison. Drain/regrant first.
Separate hosts need separate grants and declared concurrency.

The normal correctness gate is the **actual `npm test`**, under its own manager
admission, separately from profiling. It includes a passive npm Node parent and
normally a shell wrapper: its deepest chain therefore has **five Node processes**
plus the shell, not four total processes. `npm run check:source` has four Nodes
including npm. These wrappers still consume memory and must be declared in normal
gate/host accounting; they are not silently absent or evidence of a smaller
physical process tree. The normal gate is not launched, leased or measured by
this profiler and must not be presented as fitting its four-descendant guard.
No normal-gate admission is supplied by this document or by the benchmark ledger.

The benchmark serial arm invokes the Python runner, which directly launches
`node tests/run.mjs`, **without npm**; compare it only with the same runner's
two-worker isolated arm. Do not npm-wrap either benchmark arm to turn the serial
chain into five Nodes under a four-process reservation. The full canonical npm
gate remains separately required; a direct-Node comparison cannot replace it.

Each runner reserves a lease before launching a file and releases it after child
cleanup. It starts at most **two file workers**. Ordinary files weigh one, known
single-child validator files weigh two, and `source-check.test.js` weighs four:
**test file → tools/check.mjs → tools/guidebook/check.mjs → node --check**.
Source-check consumes the entire global cap, so no other admitted heavy job can
run alongside it. Files weighing three or four are also exclusive within their
runner. Serial profiling reserves four throughout. No nested pool is created.
Every sampled descendant process, including a shell or non-Node validator, counts against its file's reservation.
New nested subprocess paths require a conservative inventory weight review.
Stale leases consume budget and time out closed; only the manager may inspect
and remove them. Never kill a process from a recorded PID.

The profiling guard counts each job's root Node **and every descendant**, including
any npm process, shell, or non-Node validator inside that job. Profiling launches
Node directly, so no npm parent is present. The Python coordinator is outside
that descendant-count guard and the token count, but inside sampled tree RSS and
`max_observed_processes`. Thus four reserved Nodes plus one Python coordinator
can produce an overall observed count of five without raising the Node cap;
`max_observed_descendant_processes` records each guarded job's count separately.
Ancestors such as the workflow helper, calling shell/agent and any passive wrapper
outside the profiler's own tree are excluded from both measured RSS and the
per-job guard. They still consume host memory and are not reported as measured
or nonexistent. The manager must account for them separately.
Set an explicit per-invocation RSS
limit within the manager's host allocation; two workers duplicate geometry caches.
The local guard checks sampled descendants and memory every 20 ms and aborts on
an observed excess. It is **not a kernel process or memory sandbox**: short-lived
children/peaks can be missed. The source audit and conservative weights are
required, and full-run measurements must be reviewed before any adoption.

The reported benchmark wall interval starts after clean-source snapshot,
inventory/runtime discovery and ledger validation, and covers scheduling,
execution, final source/runtime verification and cleanup. Report-file writing is
outside that interval. RSS/process counts are sampled in the scheduling loop;
preparation probes, final hashing and report serialization are outside those
samples. These are sampled execution-tree peaks, not complete-lifetime or
host-wide peaks. Freeze/normal-gate timing is a separate measurement.

## Commands after an explicit manager grant

Use fresh ignored evidence directories. Do not execute these full commands until
admitted; the supplied grant string must match the existing shared ledger.

```bash
python3 tools/test-runner/runner.py run --mode serial \
  --output .build-cache/issue234/serial \
  --budget-file /absolute/shared/npm-process-budget.json \
  --slot-grant MANAGER-GRANT --rss-limit-mib 4096
python3 tools/test-runner/runner.py run --mode isolated \
  --output .build-cache/issue234/isolated \
  --budget-file /absolute/shared/npm-process-budget.json \
  --slot-grant MANAGER-GRANT --rss-limit-mib 4096
python3 tools/test-runner/runner.py parity \
  .build-cache/issue234/serial/report.json \
  .build-cache/issue234/isolated/report.json
```

The default child timeout is 900 seconds **per job**, including all imports in
serial mode; `--timeout`, `--admission-timeout` and `--rss-limit-mib` must all
be finite and strictly positive and frozen with the plan. Infinity (including
numeric overflow), negative infinity, NaN, zero and negative values are rejected
before source reads, ledger admission or child launch, both by the CLI and the
callable runner.
The initial policy rejects worker counts other than two. Ambient `NODE_OPTIONS`,
`NODE_TEST_CONTEXT` and `NODE_V8_COVERAGE` are refused. Use the same source,
Node/Python bytes, environment, host admission and cache conditions for both full
runs. Record cache state, host memory allocation, other admitted jobs and run
order in the manager's evidence. A repeated comparison may be needed to separate
cold-cache/order effects. No theoretical parallel bound establishes a speedup.

Focused real subprocess fixtures (a few seconds, not the game suite):

```bash
python3 -m unittest discover -s tools/test-runner/tests -v
```

## Evidence and fail-closed behavior

`report.json` binds the exact clean source HEAD/tree and every tracked source
hash, shared file inventory/weights, runner/reporter hashes, Node/Python paths and
executable hashes, admission identity, timestamps, commands and individual exits.
Each job retains stdout/stderr logs and the complete native event stream, with
SHA-256 hashes, per-case and per-file timings and sampled peak tree RSS. The top
report records simultaneous peak RSS for the coordinator and its descendant tree
and measured wall time. This reads only `/proc` status/children for this process
and descendants, never global process arguments, settings or chat history.
Parent/child RSS may double-count shared pages; it is RSS, not PSS. Sampling misses
short-lived peaks and does not establish host-wide memory safety.

The event parser requires exactly one successful summary and terminal marker,
matching enqueue/dequeue/complete/start/pass accounting, consistent plan/counts,
nonempty cases from every expected file and unique full identities. Each identity
contains source file, line/column, full ancestor-name path, name, test/suite kind
and status. It rejects failure, skip, todo, cancellation, empty/missing/duplicate
files or cases, incomplete execution, malformed/truncated/missing reports, child
failure, timeout, oversized output, observed excess processes/RSS and source/runtime
changes. Each output stream has a 128 MiB ceiling. Logs and partial failed evidence
are preserved; only live process groups owned by this invocation are killed.
Hard termination may leave leases/children; request owner inspection, never recover
by killing saved PIDs. Descendants that detach or escape the owned group are not
supported; do not introduce them in tests. As with the workflow helper, endpoint
source hashing cannot detect temporary edits restored during execution: forbid
concurrent source edits.

`parity` rehashes every raw log/report and reparses cases, validates file coverage,
then compares the **entire case identity/status multiset**, excluding only timing.
It requires identical source/runtime/inventory/tool bindings, not merely matching
counts or file exits. It emits measured serial/isolated timings and RSS with both
report hashes. Freeze/archive/hash this output externally too: local evidence is
not a signed attestation against an adversary rewriting all source and evidence.

## Readiness plan and deferred work

Prepare separate source-first, canonical npm, and benchmark plans on identical
source/runtime bindings. The source-first plan runs the normal approved
`npm run check:source` gate and focused runner/workflow fixtures **before** the
long full npm gate and comparison. Source-only means the full authored-source
checker with only generated-artifact freshness deferred; it is not permission
to run it without a manager slot. Cheap focused fixtures may be run while waiting.

The next normal gate is separately the actual `npm test`, including upstream
profession-insignia assertions. Keep its passive wrapper accounting distinct
from the direct-Node profiling process/RSS scope described above. Then the
benchmark plan runs same-source direct serial and two-worker isolated full runs
and exact full-case parity. Its exclusive window requires all other heavy
Node/N1 work to drain and an explicit manager grant; a future reservation alone
is not a grant. Do not conflate source-first/normal gates with a benchmark lease
or run these stages as one unattended plan that changes admissions mid-run.
Changed commands, identities or runtime bytes require new freezes and grants as
appropriate. Existing v1/v2 freezes remain unrun and superseded, never rewritten.

Native/game code is unchanged by this tooling PR. Upstream native insignia tests
and their existing gates remain intact; any newly applicable native gate belongs
to the manager's separate native admission and is not replaced by mock npm or
benchmark results. No full or native gate is authorized by this plan.

Full gates must pass on the exact frozen head before the draft becomes ready;
the master alone admits and merges the combined candidate. The older qualified
2,789-test/638700 ms log on source `42365c9` is feasibility context, not parity for
this changed source. In particular, the added profession-insignia file/assertions
mean neither the old file count nor its 2,789-case count is a current expectation;
full current case identities/counts must come from actual same-source runs.
Until actual full parity plus timing/memory review succeeds,
keep the serial default and make no full-suite speed claim. Guide/PDF rendering,
packaging/publication and device acceptance are outside this work.

## Explicit npm entrypoint (issue #238, depends on #234 / PR235)

Zero-argument `npm test` retains the canonical serial import order and shared
process behavior. Any arguments select the strict opt-in dispatcher before test
imports; there is no automatic fallback. This bridge requires Linux `/proc`,
Python 3 and Node 22. Unknown, positional, duplicate, subset, root, mode,
inventory and reporter overrides are errors. Only the paired options below are
accepted, all required, with exactly two workers and finite positive bounds.

After source review, a fresh workflow freeze and **explicit manager admission**:

```bash
npm test -- --isolated \
  --output .build-cache/issue238/npm-isolated-FRESH \
  --budget-file /absolute/shared/npm-process-budget.json \
  --slot-grant MANAGER-GRANT --workers 2 \
  --timeout 900 --admission-timeout 30 --rss-limit-mib 4096 \
  --wrapper-reservation /absolute/manager/npm-wrapper-reservation.json \
  --runtime-binding /absolute/issue238/npm-freeze/freeze.json
```

This is a command template, not a grant. The manager must separately reserve
**two passive outer Node wrappers** (npm and this dispatcher), plus their memory,
in addition to the Python coordinator and the unchanged four-token worker-chain
budget. Do not subtract two from total four, increase the worker cap, or share a
wrapper reservation across concurrent invocations. Drain/regrant before reuse.
The reservation is a separate regular manager-created JSON file, immutable
through the invocation, for example:

```json
{"schema":1,"grant":"MANAGER-GRANT","npm_node_wrappers":2,"reserved_memory_mib":256}
```

The amount is an explicit host allocation chosen by the manager, not a measured
peak or a memory enforcement mechanism. Manager evidence must bind that separate
reservation to the exact frozen invocation, source and command; the file is not
a self-service admission ledger. Normal calling shell/workflow ancestry also
needs the manager's usual host accounting. These two Node wrappers are outside
the runner's worker ledger, sampled RSS and process count. The extra verifier
Python process runs only after the coordinator closes; it does not overlap that
coordinator or its workers. Neither direct-runner RSS nor this declared wrapper
allocation is whole-npm RSS. `npm-admission.json` preserves wrapper scope and
coordinator outcome even after failed/interrupted execution that created output.
`npm-verification.json` records successful current-source verification, report
hash, bridge hashes, bounds and the separate wrapper reservation/hash.

The dispatcher pins the repository to its own location, resolves caller evidence
paths, and spawns the existing Python runner with argv and no shell. The required
`--runtime-binding` names the tracked workflow helper's schema-1 freeze JSON.
Its `binding.runtime.python_path` must be a canonical absolute executable path,
and `binding.runtime.python_sha256` must match that executable's bytes before
launch. The dispatcher resolves this declaration once and uses that exact path
for both the coordinator and verifier, never bare `python3` or PATH selection.
It rehashes the executable and binding before each launch and after each child
closes; mutation fails closed, including mutation after verifier success. The
verifier independently requires its own executable and the report's Python to
match the declared path/hash. Freeze and manager-review this binding and the
exact command first; supplying a file is not admission. `npm-admission.json` and
`npm-verification.json` include the selected executable and runtime-binding hash.
A verification receipt is usable only with dispatcher exit zero, including its
final runtime rehash; retain nonzero exits/logs even if a verifier receipt exists.
Exit zero
alone is insufficient: a second, sequential Python invocation uses the existing
strict verifier to rehash logs and reparse all cases, then checks fresh timestamps,
current clean HEAD/tree/source hashes, runtime bytes, root, canonical full-file
inventory, runner/reporter bytes, admission and per-file source/argv/weight/order.
Missing, malformed, truncated, stale or mismatched evidence fails closed with
retained files. No retry, fallback, cached report or fake green is permitted.
Do not edit source while running; endpoint hashes cannot detect edits restored
before verification. This is local integrity evidence, not signed attestation
against an adversary replacing all source, executables and evidence.

SIGINT/SIGTERM go only to the currently live owned coordinator handle. The
dispatcher waits for close so the existing coordinator can kill its owned worker
groups, reap workers and release leases. There is no stale-PID recovery or outer
forced-kill timer. The coordinator starts in its own session so terminal group
signals cannot double-deliver alongside forwarding; repeated outer interrupts
are suppressed while cleanup finishes. Hard-killed coordinators or descendants that escape their
owned group require owner inspection, never automatic process control from old
reports. As with the parent runner, the finite timeout is per worker job and the
admission timeout bounds waits for worker-chain tokens, not a global npm deadline.

Small bridge fixtures, including actual npm on a two-case temporary repository:

```bash
python3 -m unittest discover -s tools/test-runner/tests -p test_npm_bridge.py -v
```

These fixtures create private temporary ledgers/reservations only. They check
serial order/portability, strict flags/inventory, missing Python/platform, fake
exit-zero and corrupted evidence, PATH shadow rejection, pinned-runtime and
binding mutation, real child failure, and real timeout/SIGINT/
SIGTERM cleanup with a sleeping grandchild and unrelated sentinel. Fixture
success does not verify the actual repository's full npm opt-in.

The parent's single direct-runner trial measured serial 465 s versus isolated
296 s for all 2,795 cases on its own exact source. That is neither a generic speed
claim nor a wrapped-npm timing/RSS guarantee. This follow-up still requires
manager-granted exact-source source checks, ordinary `npm test`, actual full
`npm test -- --isolated`, strict same-source direct serial/isolated parity, and
separate exact combined-candidate gates. Preserve all parent frozen evidence.
Do not merge before #234 / PR235. Keep this PR draft until its full required
gates pass; guide/PDF/release artifacts remain paused. Native gameplay is
unchanged, and no device or hosted result is implied.

## Whole-npm observer (issue #245; no live adoption before normal merge)

`observe.py` factors the manager's verified PR239 whole-npm sampling template into
tracked tooling. It does not change npm dispatch, inventory, default serial order,
worker weights, admission or strict report verification. The ESRCH/ENOENT fix in
`runner.process_tree` applies only to disappearing proc entries; permission,
malformed and unrelated I/O failures remain fatal. A vanished thread's children
entry does not hide other surviving threads.

After tests, normal merge, a new manager grant and workflow freeze, the manager
may invoke `python3 tools/test-runner/observe.py --plan /absolute/frozen-plan.json`.
The plan is a JSON object with these explicit fields (no defaults):

| Field | Meaning |
| --- | --- |
| `argv` | Complete actual npm argv, beginning with the canonical absolute Node executable and npm CLI path; no shell command string |
| `cwd` | Absolute frozen worktree |
| `output` | Fresh observer evidence directory, separate from npm's evidence output |
| `node` | Canonical absolute Node executable used for process counts |
| `bindings` | Absolute file path to SHA-256 mapping, including executable, Node, npm CLI, workflow runtime freeze, wrapper reservation and complete immutable input/tool closure |
| `timeout` | Finite positive whole-job seconds |
| `cleanup_timeout` | Finite positive graceful cleanup seconds; manager must allow coordinator/worker cleanup time |
| `rss_limit_mib` | Finite positive whole-npm sampled RSS bound |
| `per_stream_limit_bytes` | Strictly positive integer byte ceiling for each captured stream; booleans/floats/strings rejected |
| `total_limit_bytes` | Strictly positive integer byte ceiling for stdout and stderr combined |

Bind the plan itself and `observe.py` **plus `runner.py`** in the workflow freeze;
the helper imports its sibling sampler. Bind Node and Python runtime bytes with
the existing workflow helper. Runtime, source, reservation, admission and strict
full-report guards remain mandatory external stages. The observer checks declared
immutable file hashes before launch and after cleanup. Mutable shared ledgers
remain under their existing guards; do not hash-bind a live ledger as immutable.
A plan or receipt grants no admission. Root owns final runtime bindings and the
combined candidate. This helper never adopts historical results or retries.

The sampling scope is the launched npm subtree, including shell, dispatcher,
coordinator/workers and verifier; observer/workflow/agent ancestry is excluded.
Previously witnessed descendants are resampled only with matching Linux starttime
and non-zombie state. Neither witness identities nor receipt PIDs authorize kills.
RSS sums may double-count shared pages, miss short-lived peaks and cannot establish
host-wide or kernel-enforced limits. The manager separately accounts for ancestry.

Captured stdout/stderr use private pipes rather than inheriting the workflow log.
The observer keeps the live Popen handle, forwards TERM to its owned group on
exception, timeout, RSS/output excess or INT/TERM, and drains output while the npm
dispatcher relays cleanup to its detached coordinator. Repeated signals do not
interrupt cleanup. The coordinator owns its workers and lease release; this
observer never edits a ledger. If graceful cleanup expires, only the still-live
Popen-owned group can receive KILL. Detached/escaped descendants require owner
inspection; no saved PID kills, global scan or recovery from old receipts occurs.
The direct child is always reaped. Capture streams close before log hashes and
receipt finalization, so late detached writes cannot append to sealed logs or the
outer workflow log. Hard-killing the observer itself remains unsupported.

The explicit byte ceilings are frozen plan inputs. Each write retains at most
both the remaining stream allowance and remaining combined allowance. The first
byte beyond either ceiling permanently fails the invocation and triggers owned
cleanup; bytes read thereafter are drained and discarded. Logs retain only the
bounded prefix, even if a child floods both pipes during cleanup. An exact-length
output at the ceiling is allowed. The receipt records ceilings, per-stream bytes
read/written, overflow and captured-output completeness; truncated output never
qualifies as complete or passing evidence.

`receipt.json` records the actual child exit, errors, observation/cleanup coverage,
EOF, residual witnesses, bounds, unchanged bindings and final raw-log hashes.
An observer exception permanently marks sampling incomplete. Child success with
an observer failure is still failed; timeout, interruption, incomplete cleanup,
missing EOF, residual processes or changed inputs also fail. Cleanup timeout
preserves partial output and reports incomplete coverage, even if descendants
later exit. Receipt creation failure propagates nonzero. Consumers require both
CLI exit zero and a passing receipt; normal strict npm verification remains
separately required. Endpoint hashing cannot detect edits restored mid-run.

Bounded offline fixtures (not full npm/Python/source qualification):

```bash
python3 -m unittest discover -s tools/test-runner/tests -p test_observer.py -v
```

They exercise proc read races, unexpected errors, observer/capture/launch failures,
real detached coordinator/worker cleanup using a private `Budget` ledger, INT/TERM,
cleanup timeout, unchanged failed-log hashes after late writes, input changes,
receipt write failure, sustained stdout/stderr floods, stream/total byte ceilings
and unrelated sentinel survival. The separate actual-bridge fixture reuses
`test_npm_bridge.py`'s private tiny-repository helpers:

```bash
python3 -m unittest discover -s tools/test-runner/tests -p test_observer_bridge.py -v
```

It launches the actual Node dispatcher, detached Python coordinator and Node
worker, injecting observer failure and TERM after a worker marker. It asserts
failed receipts, owned handle closure, worker termination, private lease release,
sentinel survival and stable terminal log/receipt hashes. Children self-expire.
This fixture needs the separately authorized 768 MiB host allocation and must
**not** inherit the Python-only 256 MiB address-space limit: V8 reserves much more
virtual address space than its RSS. It reports measured Node-subtree peaks and
callback-sampled Python-driver-subtree RSS separately. Callback measurements stop
on an injected observer exception, so they exclude subsequent cleanup; they are
sampled observations, not aggregate OS enforcement or full-lifetime peaks. No
`NODE_OPTIONS` override is used. Full exact-source gates
still require manager admission. Original failed packets, including recovery244,
remain failed and untouched; inner case success cannot replace whole-job evidence.
