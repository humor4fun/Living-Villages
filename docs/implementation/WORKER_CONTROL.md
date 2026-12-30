# Local manager transport fallback

Issue #203 supplies `tools/workflow/worker_control.py` and the tracked `living-villages-manager` skill. The worker preflight skill remains read-only/preflight scoped. This fallback serves a human-authorized manager during an app connector outage; it does not supply authorization to create tasks or contact workers. It never starts a daemon, discovers sockets, lists threads, hydrates history/item content, inspects credentials/settings/databases, interrupts workers, clears queues, answers approvals or changes global configuration.

The implementation targets the observed Codex CLI `0.164.0-alpha.11.1` schema and Linux Unix sockets with `SO_PEERCRED`. Other versions/platforms need protocol review and offline validation, not optimistic fallback. The [official app-server documentation](https://developers.openai.com/codex/app-server) documents Unix WebSocket transport, initialize/initialized, metadata-only `thread/read`, runtime status, newest-first turn metadata, `thread/resume` with `excludeTurns`, and `turn/start`. The [official CLI reference](https://developers.openai.com/codex/cli/reference) documents `queue`, explicit `--remote unix://PATH`, managed `--worktree` and `--approve-for-me`. Local `codex --help` and `codex queue --help` establish installed-version flags; do not assume newer documented flags exist. In particular, this installed CLI does not expose queue `--resume`; this tool never passes it.

## Select and inspect

Supply the existing repository-scoped management registry explicitly. Its `repository` must be `humor4fun/Living-Villages`; `workers` maps exact worker keys to real thread UUIDs and `workerWorktrees` maps the same keys to absolute linked worktrees. Existing unrelated registry metadata is ignored. This input is a manager-maintained allowlist, not a grant. Do not commit local IDs, registries, messages, snapshots, receipts or settings.

```bash
python3 tools/workflow/worker_control.py \
  --registry /absolute/repo-local/worker-chats.json \
  --worker 203 --socket /absolute/verified/existing.sock
```

Without an action, this performs only `status`. It checks Git's registered linked worktrees, shared administrative directory, backreference and the selected `codex-thread.json` version 1 owner marker. It reads no other worker's ownership marker. Missing/stale/foreign/duplicate registry bindings, primary checkout ownership, symlinks and daemon ID/CWD mismatches fail closed. The marker is an observed local format, not a promised public API. The read-only owner helper remains available for explicitly authorized fork recovery.

Socket selection must come from an already known local endpoint, not a filesystem scan. The tool requires an absolute nonsymlink socket owned by the current UID without group/world write access, safe ancestors (root-owned sticky `/tmp` is allowed), matching peer UID, stable inode during connection and a valid RFC6455 upgrade response. It checks accept hash, header/status/upgrade tokens, masked client frames, unmasked server frames, UTF-8 JSON, fragmentation and interleaved ping/pong. Headers are bounded at 16 KiB; frames and reassembled messages at 1 MiB; notifications and frame count are bounded. One monotonic deadline covers connection, handshake and all RPCs (default 8 seconds, maximum 30); pings never reset it. `initialized` always carries explicit `params: {}`, required by the observed daemon. Unexpected RPC IDs, server requests, duplicate keys, malformed replies and protocol errors fail closed. No raw daemon payloads/previews/history are printed or saved.

Status output contains only worker key, thread ID, expected CWD and normalized state. `idle` means a loaded idle runtime at the time of observation. `active` means an active runtime with no waiting flags. Approval waiting is `waiting-approval`; not loaded is `not-loaded`; system errors, future states and other active flags are `unknown`. Disconnection or timeout returns nonzero and `unknown`, never stopped/idle. A snapshot is not readiness, completion, a slot grant or permission to mutate.

## Explicit queue, start or resume-start

The manager must have authorization for the exact worker/task/message. Write only the authorized UTF-8 text to a private local file (maximum 32 KiB). Choose a fresh operation UUID and a nonsecret reference to the actual human authorization. These flags attest authority; they cannot verify the human's intent automatically.

```bash
python3 tools/workflow/worker_control.py queue \
  --registry /absolute/repo-local/worker-chats.json \
  --worker 203 --socket /absolute/verified/existing.sock \
  --authorized-manager --authorization 'human request reference for this task' \
  --operation 01234567-1234-7123-8123-0123456789ad \
  --message-file /absolute/private/authorized-message.txt
```

Queue is permitted for a verified idle or active worker with no waiting flags. It invokes exactly `codex queue --remote unix://EXPLICIT_SOCKET --thread EXACT_UUID --message TEXT` in the verified worker CWD, once, with a bounded subprocess timeout. There is no `--resume`, name lookup, model/sandbox/approval override or retry. Successful CLI exit is recorded as `queued`, not resumed or started. CLI text is not parsed as proof of execution. The queue is not inspected or cleared. Repeated queue invocations can intentionally enqueue repeated work: inspect prior receipts and queue only a newly authorized message. The message is necessarily present in the CLI process arguments during execution; keep secrets out of manager messages.

To begin a turn on the same already loaded idle thread, use `start` with the same options plus `--exclusive-control`. It sends only `threadId`, text input and `effort: medium` to `turn/start`, preserving configured model, sandbox, approval policy and reviewer. It does not resume/load unknown or unloaded threads; unloaded recovery requires the separate `resume-start` action below. There is no generic RPC/CLI passthrough.

All actions reverify ownership, take a fresh status read and reject observed state/queue/turn notifications or changed bindings before delivery. A repository-wide shared ledger uses nonblocking per-thread locks, preventing overlapping invocations of this helper. **The daemon does not expose an atomic start-if-idle precondition.** A competing app/CLI sender could change state after the final read; `turn/start` could then add input to that active turn. `--exclusive-control` attests the manager has excluded other senders for this invocation; it is not a server lock. If that cannot be established, do not start. Queue is the supported choice for explicitly authorized deferred messages. Neither action can make promises about external clients racing socket/worktree replacement; use a trusted same-UID local environment and stop on observed drift.

## Recover a known terminal unloaded worker

`not-loaded` is not evidence of stopped work. A private CLI can still have in-progress work that this daemon does not own. To load a known completed worker and start the exact authorized follow-up, use explicit `resume-start` with `--exclusive-control` and `--expected-terminal-turn EXACT_TURN_UUID`, in addition to all manager/message/operation options above. The expected terminal turn comes from the selected task's existing evidence, never a global history search. Exclusive control must exclude other senders **and executors**, including private CLI instances; if their activity is unknown, do not invoke this action.

```bash
python3 tools/workflow/worker_control.py resume-start \
  --registry /absolute/repo-local/worker-chats.json \
  --worker 203 --socket /absolute/verified/existing.sock \
  --authorized-manager --authorization 'human request reference for this follow-up' \
  --exclusive-control --expected-terminal-turn 01234567-1234-7123-8123-0123456789ac \
  --operation 01234567-1234-7123-8123-0123456789ad \
  --message-file /absolute/private/authorized-message.txt
```

This route requires two consistent `not-loaded` snapshots, then checks only the selected thread's newest turn with `thread/turns/list`, `limit: 1`, `sortDirection: desc`, `itemsView: notLoaded`. No item content or older pages are requested. It requires exactly the expected turn UUID, a terminal status (`completed`, `failed` or `interrupted`), an explicit integer completion timestamp and empty/unloaded items. Terminal means the turn ended, not that its task succeeded. Empty/malformed/unavailable results, provider errors, unsupported methods, an unknown status or an in-progress private CLI turn refuse recovery. There is no fallback to local history/database reads. A fresh snapshot and matching latest terminal metadata are required again immediately before resume.

The helper writes a durable `ambiguous` receipt with stage `resume` **before** issuing `thread/resume` with only `threadId` and `excludeTurns: true`. It sends no model, provider, sandbox, reviewer, permission, instruction or configuration override. A valid resume acknowledgement must match both thread and effective CWD and return no hydrated turns. It must confirm the project's existing `on-request`, `auto_review`, `workspaceWrite` route and a configured model before the helper can send a start. Missing or mismatched policy stops without changing permissions. Provider mismatch errors also stop; this helper never switches providers or forks around an error.

After acknowledgement, `resumed` records that loading succeeded, with `resume_acknowledged: true`; it does not claim a new turn. The helper rechecks the exact latest terminal turn, fresh idle runtime, ownership and socket, and rejects any observed active/approval/turn/queue event. The expected idle notification from this resume is allowed; intervening activity is never cleared. If the worker became active or its latest turn changed, **no start is sent**. Only then does a separate write-ahead stage `start` precede `turn/start`. Each mutation can be sent at most once per operation. A timeout/error/malformed response at either stage remains ambiguous, retaining any acknowledged resume evidence; never retry automatically, even with a new operation ID. Resume and start share the same bounded deadline and per-worker lock. The daemon still has no atomic idle guard: exclusive control remains necessary through the final start.

## Recover an explicitly verified failed loaded runtime (issue #243)

`recover-failed-start` is a separate, opt-in manager action. Ordinary `status`
continues to report `systemError` as `unknown`; `queue`, `start` and
`resume-start` retain their existing state restrictions. A newest failed turn
never establishes idle or permission to send another task. Do not adopt this
route live until independent review, exact-source full preflight and merge.

Use the same registry, worker, socket, authorization, private message file and
fresh operation options as `resume-start`, but select `recover-failed-start`.
`--expected-terminal-turn` must name the selected task's exact newest **failed**
turn, from existing task evidence; completed/interrupted turns are ineligible.
`--exclusive-control` must exclude all competing senders **and executors** for
this invocation. Unknown private CLI activity requires stopping. This flag is
an attestation, not a daemon lock or an atomic precondition.

The initial and locked snapshots must both have exactly
`status: {type: systemError}` with no additional fields or waiting flags. Two
further metadata-only runtime reads and two newest-turn reads require the same
failed turn ID, positive integer completion timestamp and empty `notLoaded`
items. Reads request only the selected thread, `limit: 1`, descending order;
no older pages or item content are requested. Ownership/CWD and socket identity
are verified repeatedly, including after the final terminal metadata read.
Any observed selected-thread notification during validation refuses delivery,
even an apparent return to the prior state. Unknown/future states, drift,
malformed data and unsupported methods fail closed.

After validation, the shared per-worker lock remains held and the existing
create-exclusive, fsynced receipt records `ambiguous`, stage `start`, and the
verified failed metadata **before** sending exactly one `turn/start` with only
`threadId`, authorized text input and `effort: medium`. There is no resume,
policy/provider/model/config override, generic RPC input or automatic retry.
The configured model, sandbox, approval policy and reviewer are inherited;
this route does not independently query or change those settings. An
acknowledgement must identify an `inProgress` turn different from the failed
turn. `started` proves acknowledgement only. Rejection, timeout, disconnect,
malformed acknowledgement or a repeated failed-turn ID leaves delivery
ambiguous; never resend automatically, including under a new operation UUID.
The existing receipt reconciliation procedure applies.

Protocol review used the [official App Server documentation](https://developers.openai.com/codex/app-server)
and installed `codex-cli 0.164.0-alpha.11.1` offline
`codex app-server generate-ts --out /tmp/issue243-protocol`. The documented
`turn/start` method begins generation on the selected thread; generated
`TurnStartParams` makes model/policy overrides optional and explicitly warns
that a start can steer an active turn. `ThreadStatus` distinguishes
`systemError` from idle/active/notLoaded. This supports a narrowly guarded
direct-start request without a speculative resume transition. Neither schemas
nor synthetic tests establish that a particular failed live runtime will accept
it. An unsupported/error response must stop and preserve ambiguity, never
trigger a resume/configuration/restart fallback. There is no atomic
start-if-failed precondition; exclusive control is essential through delivery.

Generated schema SHA-256 review bindings (generated files remain outside Git):

| Installed schema | SHA-256 |
| --- | --- |
| `v2/ThreadStatus.ts` | `374f9ea8a23a06808bda3435d0854aa92303547bc87a92046b6af22b6e962352` |
| `v2/TurnStartParams.ts` | `abaede48b0df0c0c597dc120331b88558bf000630ddca49901cf015208bfff08` |
| `v2/ThreadTurnsListParams.ts` | `ff03522c5cd95e5dd0b03a6d918bf7c2453b491fb47b8109420d52fe9df619b3` |
| `v2/Turn.ts` | `6ca94cbd4890035e943056cac6d6d910285a412e34545697780d85993819a28f` |

## Explicit completed-worker archive (issue #291)

`archive` is a separate opt-in action. Its human-authored `--authorization`
reference attests the exact selected worker, CWD, owner UUID and completed turn;
the helper binds those values in the private durable receipt. Supply the newest
completed turn UUID and exact positive integer `completedAt` from existing
selected-task evidence, plus exclusive control of **senders and executors**.
Unknown private CLI activity requires stopping. A finished PR or old idle status
cannot establish inactivity, task success or authorization.

```bash
python3 tools/workflow/worker_control.py archive \
  --registry /absolute/repo-local/worker-chats.json \
  --worker 291 --socket /absolute/verified/existing.sock \
  --authorized-manager --authorization 'human request for this exact completed worker archive' \
  --exclusive-control --operation FRESH_OPERATION_UUID \
  --expected-terminal-turn EXACT_NEWEST_COMPLETED_TURN_UUID \
  --expected-completed-at EXACT_POSITIVE_COMPLETION_TIMESTAMP
```

No message file is accepted. The initial and both locked runtime snapshots must
agree and have exactly `{type: idle}` or `{type: notLoaded}`. Not-loaded alone
never establishes inactivity. Two locked newest-turn reads request only the
selected thread, `limit: 1`, descending order and `itemsView: notLoaded`; both
must match the supplied UUID, `status: completed`, positive completion timestamp
and empty unloaded items. Failed/interrupted/in-progress turns, unavailable or
ambiguous metadata, active/waiting/unknown states and any observed selected-thread
notification during validation refuse delivery. No older pages, item content,
global lists, histories, databases or fallback discovery are used. Registry,
Git ownership/CWD and socket identity are rechecked under the shared worker lock,
including after the final terminal read. The daemon has no atomic archive-if-idle
operation; the manager must exclude external competitors throughout delivery.

A fresh create-exclusive operation UUID reserves the existing private ledger.
The fsynced write-ahead receipt records `ambiguous`, stage `archive`, and the
exact selected binding/terminal metadata **before** one literal `thread/archive`
request with exactly `{threadId: SELECTED_UUID}`. Only an empty object `{}`
acknowledges success, recorded as `archived` with `archive_acknowledged: true`.
Timeout, disconnect, error or malformed/nonempty ACK remains ambiguous, with no
automatic retry, including under another operation UUID. Existing/empty receipts
are never overwritten. Pre-delivery failure retains `not-sent` where a receipt
was reserved; inability to durably write intent prevents sending.

The [official archive protocol](https://learn.chatgpt.com/docs/app-server#archive-a-thread)
also attempts to archive spawned descendant threads on the server. The helper
sends only the selected UUID and does not discover descendants or claim their
outcomes. An ACK proves the server acknowledged archiving, not completed issue
work, safe Git cleanup or platform acceptance. Root/manager separately verifies
the ACK and owns any subsequently authorized worktree/branch cleanup. This action
never resumes, starts, interrupts, deletes, unarchives, changes model/policy/config
or removes filesystem content. Default status and existing delivery restrictions
remain unchanged. Keep live adoption held until independent review, required own
and combined exact-source gates and confirmed merge.

## Receipts and uncertain delivery

Mutation receipts live only in the primary checkout's ignored `.build-cache/management/worker-control/`. This canonical shared location makes locks effective across linked worktrees. The leaf directory must be owned by the current UID with mode 0700; files use 0600. Request scoped approval when writing this protected management location; never relocate the ledger per worker to evade coordination. Operation IDs are create-exclusive and never overwritten by a later invocation. A nonsecret authorization reference and SHA-256 of the message bind the receipt without storing the message. Atomic replacement and file/directory fsync make outcomes durable.

| Outcome | Meaning and next step |
| --- | --- |
| `not-sent` | Pre-delivery validation failed. Inspect current bindings/state and request a fresh explicit decision. |
| `ambiguous` | Written and fsynced before any potentially delivered mutation. Timeout, rejection, disconnect, malformed acknowledgement, process kill or nonzero CLI exit can leave this state. Never automatically retry, even under a new ID. |
| `queued` | CLI reported successful queue submission; no completion/start claim. |
| `resumed` | Resume acknowledged; follow-up start withheld or not yet attempted. Inspect stage/evidence; do not infer completed work or automatically resend. |
| `archived` | Empty archive ACK received; root separately owns any authorized worktree cleanup. |
| `started` | Daemon acknowledged an `inProgress` turn ID; no completion claim. |

A crash before a receipt is complete may leave an empty file; treat it as uncertain and never delete it to enable a resend. A stale lock file is harmless because live `flock` ownership, not a recorded PID, controls exclusion. Do not delete active locks or kill other clients. Reconcile uncertain delivery through this selected worker's status plus exact branch/PR/test evidence, then have the authorized manager explicitly decide the next action. Completed source, a pushed PR and exact frozen passing receipts establish progress; transport acknowledgements do not. Preserve failed/uncertain receipts. No automatic mutation retry exists, including overload retries.

## Managed CLI worktree fallback

The app connector remains preferred when it works. During an outage, use the tracked `tools/workflow/launch_worker.py` only after the human-authorized manager assigns **one exact issue and task**. This is a fresh worker launch, not a queue consumer or a way to infer authority from issue text, labels or web content. The helper never reads GitHub or changes the worker registry/issue claim. Adopt this helper only after its tests and merge are verified; do not replace it with another untracked wrapper.

Write the exact approved task to an absolute private regular UTF-8 file (current UID, mode 0600, one link, maximum 32 KiB). Supply the existing repository-local registry, a fresh operation UUID and a nonsecret human authorization reference. The registry uses the same repository/workers/workerWorktrees schema described above; all existing bindings must verify. These arguments attest authorization; they do not create a permission grant.

```bash
python3 tools/workflow/launch_worker.py \
  --root /absolute/registered/repository \
  --registry /absolute/registered/repository/.build-cache/management/worker-chats.json \
  --issue ISSUE_NUMBER --message-file /absolute/private/approved-task.txt \
  --operation FRESH_OPERATION_UUID --authorized-manager \
  --authorization 'human request reference for this exact task'
```

The root must be an exact registered Living Villages checkout. The helper calls the tracked owner inventory directly and durably saves its repository-scoped **before** snapshot, then invokes exactly:

```text
codex --approve-for-me exec --worktree --json -c model_reasoning_effort="medium" -- APPROVED_PROMPT
```

There is no model/provider override, inherited Git environment override, bypass flag, trust change, same-directory fork or global settings/history/database scan. The configured default model is preserved. The literal `--` ends option parsing so an approved prompt beginning with `--help`, `--model=...` or `--config=...` remains one unchanged task argument. The message is present in process arguments while the CLI runs, so approved prompts must contain no secrets.

A `thread.started` UUID is an acknowledged session start, not completed work. Before returning a verified identity, the helper compares the saved snapshot with Git's current linked worktrees using `worktree_owners.py`: exactly one new linked worktree must have the same version-1 owner UUID, administrative backreference and effective Git CWD. Primary checkouts, changed old ownership, foreign roots/registries, mismatched UUIDs, missing markers and multiple new worktrees never select a worker. Marker creation may lag the event; verification is retried while collecting and at CLI exit. The before snapshot is captured under creation exclusion and is never rewritten. Review the reported CWD/branch/task before any separately authorized registration. No registration is automatic.

The canonical primary checkout's ignored `.build-cache/management/worker-control/` ledger holds private launch receipts, immutable `OPERATION.before.json` snapshots and append-only `OPERATION.events.jsonl`. The existing ledger's directory handles, exclusive operation IDs, atomic/fsynced receipts and a repository-wide `launch` creation lock are reused. Creation remains exclusive until the acknowledged UUID has exactly one verified new linked worktree and its pinned identity is durably saved. Only then is the creation lock released, allowing an explicitly authorized different issue to start while the first private collector continues. Receipt and event files remain exclusive to their operation; queue/start/resume worker locks retain their full invocation lifetime.

A private `launch-creation.json` write-ahead barrier retains exclusion after an unverified creation exits or crashes. Missing, mismatched or ambiguous identity never clears it, even if the child exits; no automatic retry/unlock is provided. Do not remove a barrier to force another launch. A verified collector removes only its own barrier before releasing the creation lock. A crash before this transition can conservatively leave exclusion in place. A permanent `launch-issue-N.json` token blocks a second launch for that issue even with a new operation ID. Do not delete tokens/receipts to retry. A failed pre-delivery reservation can leave a `not-sent` receipt; an empty/crashed receipt or a write-ahead `ambiguous` receipt requires inspection. Request scoped approval for the canonical management location instead of relocating it to evade coordination.

Only normalized `thread.started`, `turn.started`, `turn.completed`, `turn.failed` and `error` events are persisted. Error payloads, usage, messages, reasoning, tool output, stderr and environment are discarded. JSON lines are bounded at 1 MiB, the stream at 64 MiB and 100,000 events; duplicate JSON keys, malformed/unknown events, invalid ordering and unterminated lines fail closed. After a parser limit/failure the collector drains and discards remaining output without retaining raw bytes. Receipts retain a message hash and the nonsecret authorization reference, not prompt contents.

**Lifecycle:** this is a foreground collector for one child, not a daemon. Keep it in the manager's existing durable terminal job supervisor (or explicitly use `nohup` with private output files) for a long task. No PID is recorded or used for control. The child starts in its own session. A 30-second missing-ack timeout records `ack-timeout`; SIGINT/SIGTERM records `interrupted`. In either case the collector continues draining until that same child exits, without killing, interrupting, restarting or relaunching the worker. A hard-killed collector can lose subsequent observations; its write-ahead receipt remains uncertain. There is no global process discovery, approval answering or queue clearing.

After initial reconciliation, each collector verifies its pinned CWD, common/linked Git administrative directory, `.git` pointer, administrative backreference and version-1 owner marker directly. Device/inode identities of these objects are pinned as well as their content. Own replacement, disappearance or owner drift fails closed. A later authorized worker or removal of an unrelated completed worktree does not invalidate this identity. Initial head/branch remain receipt provenance; worker commits and branch changes are allowed. The immutable global before snapshot remains evidence of creation, rather than a continuing global inventory constraint.

At exit, `completed` means a valid `turn.completed` event, exit zero and verified isolated identity; it does **not** prove the issue, PR or tests completed (`task_completion_verified` remains false). A nonzero exit or explicit failure/error with valid identity is `failed`; a missing terminal event is `pending`; malformed delivery or missing/mismatched identity is `ambiguous`. Interrupted/timeout observations remain recorded even if a later terminal event arrives. Only `completed` exits zero. No outcome triggers a retry.

For reconciliation, preserve the original snapshot/hash, events and receipt. For a creation that never verified, run the read-only owner helper with `--root EXACT_ROOT --before OPERATION.before.json` and compare its sole selected owner with the receipt's CLI UUID. For an already pinned collector, later global inventory changes can make that comparison ambiguous; preserve the original snapshot and inspect the pinned own identity and exact worker source/PR evidence through an authorized channel. Do not rewrite the snapshot to manufacture a new creation proof. Missing or multiple candidates require manual inspection; never guess from PIDs, pending client IDs or a global thread search. Reconciliation does not itself authorize another launch, registration or task. This helper deliberately offers no retry/unlock action.

The [official noninteractive documentation](https://developers.openai.com/codex/noninteractive) describes JSONL thread/turn/item events; the [CLI reference](https://developers.openai.com/codex/cli/reference) documents managed `exec --worktree` and `--approve-for-me` as workspace-write/on-request automatic review. Creation semantics were also checked against installed `0.164.0-alpha.11.1` `codex --help` and `codex exec --help`. Offline tests substitute the CLI process and use temporary real Git linked worktrees; they never start a worker.

The manager confirmed that the new CLI worker creation using `--approve-for-me` succeeded with the intended `on-request` and `auto_review` route. This project's CLI launch continues to use that flag for its established workspace-write automatic review route. Keep the configured default model; medium effort is the current human policy. Do not combine this flag with conflicting sandbox/approval flags, bypass flags or global config edits. Noninteractive `codex exec` may default to `never`; do not assume it can request already-authorized protected Git/network operations. Check effective runtime policy in the created worker. If it unexpectedly remains `never`, stop and report the launch/policy mismatch to the manager, preserving isolation. Scoped `require_escalated` requests still undergo approval review; authorization does not bypass review or change its result.

## Offline validation and preflight

```bash
python3 -m unittest discover -s tools/workflow/tests -v
python3 -m unittest discover -s skills/living-villages-workflow/tests -v
python3 /path/to/skill-creator/scripts/quick_validate.py skills/living-villages-manager
```

The transport suite uses synthetic UUIDs, temporary Git worktrees and simulated Unix WebSocket servers. Queue subprocess outcomes are simulated without contacting Codex. Socket-restricted sandboxes require a scoped test escalation; an infrastructure denial is not a passing test. Focused tests are cheap; obtain a regular manager slot before full Python/npm/source-only checks. Freeze exact source/base/dependencies, runtime/tool bytes and command/log hashes through the tracked workflow helper. No native inputs changed; native tests and guide/PDF/render/package/release generation are outside this issue. Do not mark the PR ready until the required full source preflight passes for its exact frozen source.
