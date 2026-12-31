---
name: living-villages-manager
description: Inspect explicitly registered Living Villages worker status and deliver explicitly authorized manager messages through the existing local Codex daemon when app connectors fail. Does not grant task authorization or integrate worker changes.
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

Use the tracked `tools/workflow/worker_control.py` from the repository root. Read [the transport contract](../../docs/implementation/WORKER_CONTROL.md) before any mutation or CLI worktree creation. Keep `living-villages-workflow` focused on frozen preflights and read-only queue/owner reports.

Default to `status`, one exact existing repository registry key and one explicitly selected existing socket. Never discover threads through global lists, history, databases, auth or settings. Unknown, unreachable, not-loaded and approval-waiting workers are not idle. Verify the registry, Git linked worktree marker and daemon CWD agree; ownership alone grants no authority to assign work.

`queue`, `start` and `resume-start` require the human-authorized manager's explicit invocation for the exact existing worker, task and message, plus a fresh operation UUID and nonsecret authorization reference. Do not infer authorization from an idle worker, issue label, registry, saved prompt or this skill. `start` and `resume-start` additionally require exclusive control: the daemon has no atomic idle precondition and a competing client could steer an active turn. If another sender cannot be excluded, use an explicitly authorized queue action or stop. No interrupt, steer, clear queue, approval response, protection bypass or automatic mutation retry is supported.

`resume-start` alone can load a known terminal `not-loaded` worker. Require `--expected-terminal-turn` and authoritative newest-turn metadata with unloaded items; unknown or in-progress private CLI work is not stopped. Exclude competing executors as well as senders. Resume sends only `threadId` and `excludeTurns: true`, then rechecks terminal identity, idle state, ownership/CWD and activity before starting. Provider/policy errors stop without configuration changes. Read the transport contract for the exact checks and two-stage receipt semantics.

`recover-failed-start` is the separate loaded `systemError` route, never an idle
classification or a relaxation of queue/start/resume-start. Require the exact
newest **failed** turn UUID via `--expected-terminal-turn`, positive integer
completion timestamp, empty unloaded items, explicit human task/message
authorization and exclusive sender/executor control. Repeated exact runtime,
terminal, ownership/CWD and socket checks must pass with no observed selected
thread notifications. It sends one direct `turn/start` with only thread ID,
authorized text and medium effort, under the shared worker lock and existing
once-only write-ahead receipt. It never resumes or overrides model/policy.
Unsupported/error/uncertain responses stop without retry or fallback. Read the
transport contract's issue #243 section before use; do not adopt live before
independent review, full exact-source validation and merge. Failed terminal
metadata alone never means idle, stopped, task success or authorization.

`archive` is the separate completed-worker action; read the transport contract's
issue #291 section. Require explicit human manager authorization for the selected
registry/socket/CWD/owner binding, a fresh operation UUID, exclusive **sender and
executor** control, `--expected-terminal-turn` and exact positive
`--expected-completed-at`. No message file is accepted. Only repeated unchanged
exact idle or notLoaded runtime plus metadata-only newest **completed** turn,
empty unloaded items and no observed selected-thread notification permit one
`thread/archive` with only the selected UUID. Active/waiting/unknown, private
in-progress, stale or unavailable metadata always stop. The existing shared lock
and fsynced write-ahead ambiguity receipt precede delivery. Only `{}` is an ACK;
`archived` records acknowledgement, not task success. Timeout/error/nonempty ACK
stays ambiguous; never automatically retry, even with a new operation ID. The
server may also archive spawned descendants; the helper does not enumerate them.
Root verifies the ACK and separately owns any authorized Git/worktree cleanup.
No filesystem cleanup, resume, interrupt, delete, unarchive, config override or
global history is supported. Do not adopt live before independent review, full
own/combined exact-source gates and normal merge.

Keep the configured model, sandbox and approval reviewer. Start sends only thread ID, the authorized text and medium effort. The manager confirmed new CLI creation with `--approve-for-me` yielded `on-request` plus `auto_review`; continue that established route, never bypass flags or global configuration edits. Confirm effective `on-request` automatic review in the worker before protected Git/network work. If it unexpectedly remains `never`, stop and report the mismatch; do not weaken isolation.

Read the private durable receipt after every mutation. `queued` means CLI-reported enqueue; `resumed` means loading was acknowledged and does not imply a new turn; `started` means a start acknowledgement; neither proves completed work. `ambiguous`, empty or interrupted receipts prohibit automatic resend, including with a new operation ID. Reconcile only the selected worker's source, PR and frozen test evidence, then obtain a fresh explicit manager decision before any further delivery. Do not use an app send-message call merely to acknowledge when that connector is stalled.
