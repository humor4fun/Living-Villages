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

## Receipts and uncertain delivery

Mutation receipts live only in the primary checkout's ignored `.build-cache/management/worker-control/`. This canonical shared location makes locks effective across linked worktrees. The leaf directory must be owned by the current UID with mode 0700; files use 0600. Request scoped approval when writing this protected management location; never relocate the ledger per worker to evade coordination. Operation IDs are create-exclusive and never overwritten by a later invocation. A nonsecret authorization reference and SHA-256 of the message bind the receipt without storing the message. Atomic replacement and file/directory fsync make outcomes durable.

| Outcome | Meaning and next step |
| --- | --- |
| `not-sent` | Pre-delivery validation failed. Inspect current bindings/state and request a fresh explicit decision. |
| `ambiguous` | Written and fsynced before any potentially delivered mutation. Timeout, rejection, disconnect, malformed acknowledgement, process kill or nonzero CLI exit can leave this state. Never automatically retry, even under a new ID. |
| `queued` | CLI reported successful queue submission; no completion/start claim. |
| `resumed` | Resume acknowledged; follow-up start withheld or not yet attempted. Inspect stage/evidence; do not infer completed work or automatically resend. |
| `started` | Daemon acknowledged an `inProgress` turn ID; no completion claim. |

A crash before a receipt is complete may leave an empty file; treat it as uncertain and never delete it to enable a resend. A stale lock file is harmless because live `flock` ownership, not a recorded PID, controls exclusion. Do not delete active locks or kill other clients. Reconcile uncertain delivery through this selected worker's status plus exact branch/PR/test evidence, then have the authorized manager explicitly decide the next action. Completed source, a pushed PR and exact frozen passing receipts establish progress; transport acknowledgements do not. Preserve failed/uncertain receipts. No automatic mutation retry exists, including overload retries.

## Managed CLI worktree fallback

Only create a new worker after the human-authorized manager explicitly assigns that issue. First save a repository-scoped owner snapshot using the existing helper:

```bash
python3 tools/workflow/worktree_owners.py --root . > /tmp/lv-workers-before.json
# Run only after explicit task/creation authorization; local execution is required.
codex --cd /absolute/registered/repository --worktree --approve-for-me \
  -c model_reasoning_effort='"medium"' 'EXACT AUTHORIZED TASK'
python3 tools/workflow/worktree_owners.py --root . \
  --before /tmp/lv-workers-before.json
```

The [official worktree guide](https://developers.openai.com/codex/app/worktrees) explains isolation and ownership. `codex fork EXACT_SESSION_UUID --worktree --approve-for-me` is another documented local managed-worktree route when a fork is specifically authorized; it copies conversation context and is not a replacement for a fresh task authorization. Do not use `--last`, fuzzy names, same-directory forks or global thread inventory to recover identity. Confirm exactly one new linked worktree and a verified real owner UUID; inspect its task, CWD and branch before registering it. Multiple or missing candidates require inspection or a fresh snapshot, never guessing from a pending client ID. Update only the authorized repository registry, not global app state; registration alone does not assign the task.

The manager confirmed that the new CLI worker creation using `--approve-for-me` succeeded with the intended `on-request` and `auto_review` route. This project's CLI launch continues to use that flag for its established workspace-write automatic review route. Keep the configured default model; medium effort is the current human policy. Do not combine this flag with conflicting sandbox/approval flags, bypass flags or global config edits. Noninteractive `codex exec` may default to `never`; do not assume it can request already-authorized protected Git/network operations. Check effective runtime policy in the created worker. If it unexpectedly remains `never`, stop and report the launch/policy mismatch to the manager, preserving isolation. Scoped `require_escalated` requests still undergo approval review; authorization does not bypass review or change its result.

## Offline validation and preflight

```bash
python3 -m unittest discover -s tools/workflow/tests -v
python3 -m unittest discover -s skills/living-villages-workflow/tests -v
python3 /path/to/skill-creator/scripts/quick_validate.py skills/living-villages-manager
```

The transport suite uses synthetic UUIDs, temporary Git worktrees and simulated Unix WebSocket servers. Queue subprocess outcomes are simulated without contacting Codex. Socket-restricted sandboxes require a scoped test escalation; an infrastructure denial is not a passing test. Focused tests are cheap; obtain a regular manager slot before full Python/npm/source-only checks. Freeze exact source/base/dependencies, runtime/tool bytes and command/log hashes through the tracked workflow helper. No native inputs changed; native tests and guide/PDF/render/package/release generation are outside this issue. Do not mark the PR ready until the required full source preflight passes for its exact frozen source.
