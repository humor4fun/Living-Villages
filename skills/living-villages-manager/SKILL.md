---
name: living-villages-manager
description: Inspect explicitly registered Living Villages worker status and deliver explicitly authorized manager messages through the existing local Codex daemon when app connectors fail. Does not grant task authorization or integrate worker changes.
---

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

Keep the configured model, sandbox and approval reviewer. Start sends only thread ID, the authorized text and medium effort. The manager confirmed new CLI creation with `--approve-for-me` yielded `on-request` plus `auto_review`; continue that established route, never bypass flags or global configuration edits. Confirm effective `on-request` automatic review in the worker before protected Git/network work. If it unexpectedly remains `never`, stop and report the mismatch; do not weaken isolation.

Read the private durable receipt after every mutation. `queued` means CLI-reported enqueue; `resumed` means loading was acknowledged and does not imply a new turn; `started` means a start acknowledgement; neither proves completed work. `ambiguous`, empty or interrupted receipts prohibit automatic resend, including with a new operation ID. Reconcile only the selected worker's source, PR and frozen test evidence, then obtain a fresh explicit manager decision before any further delivery. Do not use an app send-message call merely to acknowledge when that connector is stalled.
