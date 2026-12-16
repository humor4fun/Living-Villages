---
name: living-villages-manager
description: Inspect explicitly registered Living Villages worker status and deliver explicitly authorized manager messages through the existing local Codex daemon when app connectors fail. Does not grant task authorization or integrate worker changes.
---

Use the tracked `tools/workflow/worker_control.py` from the repository root. Read [the transport contract](../../docs/implementation/WORKER_CONTROL.md) before any mutation or CLI worktree creation. Keep `living-villages-workflow` focused on frozen preflights and read-only queue/owner reports.

Default to `status`, one exact existing repository registry key and one explicitly selected existing socket. Never discover threads through global lists, history, databases, auth or settings. Unknown, unreachable, not-loaded and approval-waiting workers are not idle. Verify the registry, Git linked worktree marker and daemon CWD agree; ownership alone grants no authority to assign work.

`queue` and `start` require the human-authorized manager's explicit invocation for the exact existing worker, task and message, plus a fresh operation UUID and nonsecret authorization reference. Do not infer authorization from an idle worker, issue label, registry, saved prompt or this skill. `start` additionally requires exclusive control: the daemon has no atomic idle precondition and a competing client could steer an active turn. If another sender cannot be excluded, use an explicitly authorized queue action or stop. No interrupt, steer, clear queue, approval response, protection bypass or automatic mutation retry is supported.

Keep the configured model, sandbox and approval reviewer. Start sends only thread ID, the authorized text and medium effort. CLI creation for this project's established automatic review route uses `--approve-for-me`, never bypass flags or global configuration edits. Confirm effective `on-request` automatic review in the worker before protected Git/network work. If it unexpectedly remains `never`, stop and report the mismatch; do not weaken isolation.

Read the private durable receipt after every mutation. `queued` means CLI-reported enqueue; `started` means a start acknowledgement; neither proves completed work. `ambiguous`, empty or interrupted receipts prohibit automatic resend, including with a new operation ID. Reconcile only the selected worker's source, PR and frozen test evidence, then obtain a fresh explicit manager decision before any further delivery. Do not use an app send-message call merely to acknowledge when that connector is stalled.
