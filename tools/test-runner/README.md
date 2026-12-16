# Opt-in npm isolation and measurement

`npm test` remains `node tests/run.mjs`, loading all 57 files in the original
order in one Node process. `tests/inventory.json` is the explicit shared inventory;
there is no glob discovery, shard filter, assertion change or automatic adoption.
The bounded fixture check also verifies that inventory matches every existing
`tests/*.test.js`. New tests must be registered explicitly and the inventory check
updated if the count grows. The profiling runner uses Python standard libraries,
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

`total` is at most four heavy descendant processes across all outer jobs, not four
per runner. Reserve nonparticipating npm/source/native/other heavy jobs in
`external_weight` under that same lock **before** starting them. The direct
`node tests/run.mjs` profile needs weight **four**. Canonical
`npm test` adds its npm Node parent and therefore needs **five Node processes**
at the deepest point; it **cannot be admitted under the current cap of four**.
Do not hide that parent, raise the ledger cap, or run that gate until the manager
explicitly resolves the command/admission plan. `npm run check:source` needs four
Node processes (npm/checker/guide checker/syntax child). Legacy shell wrappers are
lightweight overhead outside this heavy-Node token count; reserve their memory.
These legacy commands are not launched or sampled by the profiling runner; their
admission and process accounting belong to the manager. Do not change
`total`, `grant` or `external_weight`, replace/unlink the ledger inode, or increase
host load during an admitted comparison. Drain/regrant first. Separate hosts
need separate grants, with their concurrency recorded separately.

Each runner reserves a lease before launching a file and releases it after child
cleanup. It starts at most **two file workers**. Ordinary files weigh one, known
single-child validator files weigh two, and `source-check.test.js` weighs four:
**test file → tools/check.mjs → tools/guidebook/check.mjs → node --check**.
Source-check consumes the entire global cap, so no other admitted heavy job can
run alongside it. Files weighing three or four are also exclusive within their
runner. Serial profiling reserves four throughout. No nested pool is created.
Every sampled descendant process,
including a shell or non-Node validator, counts against its file's reservation.
New nested subprocess paths require a conservative inventory weight review.
Stale leases consume budget and time out closed; only the manager may inspect
and remove them. Never kill a process from a recorded PID.

The profiling guard counts each job's root Node **and every descendant**, including
any npm process, shell, or non-Node validator inside that job. Profiling launches
Node directly, so no npm parent is present. The Python coordinator is outside
that descendant-count guard and the token count, but inside sampled tree RSS and
`max_observed_processes`. Thus four reserved Nodes plus one Python coordinator
can produce an overall observed count of five without raising the Node cap;
`max_observed_descendant_processes` records each guarded job's count separately. The manager must also reserve host
memory for coordinators and other workloads. Set an explicit per-invocation RSS
limit within the manager's host allocation; two workers duplicate geometry caches.
The local guard checks sampled descendants and memory every 20 ms and aborts on
an observed excess. It is **not a kernel process or memory sandbox**: short-lived
children/peaks can be missed. The source audit and conservative weights are
required, and full-run measurements must be reviewed before any adoption.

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

The worker's frozen full plan must include canonical `npm test`, instrumented
same-source serial and isolated full runs, parity, these focused fixtures, and
`npm run check:source` (the tracked, reviewed source-only gate). Freeze **two stages** on the identical source: canonical npm/source/fixture gates,
then the serial/isolated/parity comparison. The canonical `npm test` gate needs
five Nodes and remains **NOT RUN / admission unresolved** under the current cap
of four. The source checker via npm needs four. The manager must resolve the
canonical npm gate before executing the gate-stage plan; a plan containing it is
not admission and cannot override the cap. A changed command or cap requires an
explicit manager decision and a new freeze; this tooling does not adopt one.
After the gate stage finishes, the manager drains/regrants the ledger for the
comparison with external weight zero; profile commands reserve their own weights.
Do not run both stages as one unattended plan requiring a
mid-run admission edit. Both freezes and both stage results are required. Native tests are unaffected by this
tooling-only change; any later source scope change requires a fresh applicability
review and freeze. Existing frozen preflights/workers remain unchanged.

Full gates must pass on the exact frozen head before the draft becomes ready;
the master alone admits and merges the combined candidate. The older qualified
2,789-test/638700 ms log on source `42365c9` is feasibility context, not parity for
this changed source. Until actual full parity plus timing/memory review succeeds,
keep the serial default and make no full-suite speed claim. Guide/PDF rendering,
packaging/publication and device acceptance are outside this work.
