# One admitted ordinary execution (issue 309)

`ordinary_executor.py` replaces repeated private source/npm dispatch wrappers. It
consumes a completed `ordinary_plan.py` handoff and a separately hash-bound root
execution contract. It never prepares plans, supplies admission, selects work or
runtimes, changes source/settings, retries/resumes, releases slots, or integrates
PRs. Adoption requires independent review and successful own/combined source/npm
gates through already trusted controls; do not qualify this executor with itself.
Guides, PDF, packaging and releases remain paused.

Run from the exact clean worker checkout, with the approved interpreter, existing
explicit PATH/bytecode environment and actual-host `require_escalated` route:

```text
/PINNED/python -B tools/workflow/ordinary_executor.py \
  --contract /ROOT/approved-execution.json --contract-sha256 APPROVED_SHA256 \
  --output /OWNED/ignored/fresh-execution
```

The CLI asserts the supplied uid/gid, four namespaces, unlimited soft/hard
RLIMIT_AS, umask 0022, PYTHONDONTWRITEBYTECODE=1 and pinned Node-first PATH. It does
not repair them. The contract's positive MemAvailable floor applies before each
primary, never to final cleanup. Runtime and original qualified-host observers
remain the prepared commands. The environment is inherited unchanged and only its
SHA-256 is stored by this helper; no full environment or credential dump is added.
Underlying command output is retained under the existing byte bounds.

## Contract version 1

Use exactly these keys; arbitrary prose fields or flags are rejected. This schema
is intentionally distinct from older private manager contracts. Root must issue a
fresh contract and live ordinary grant; an old preparation selector is not enough.
All paths are literal absolute paths and each reference is `{ "path": ABS,
"sha256": SHA256 }`.

| Key | Value |
| --- | --- |
| `version` | Integer `1` |
| `mode` | `source` or `canonical` |
| `cwd` | Exact worker checkout, also the invocation's current directory |
| `source` | `{head, tree, base, dependencies}`: exact head/tree and literal base/dependency commit strings |
| `owner` | Exact handoff owner: worker, owner_thread_id, execution_owner, worktree |
| `handoff` | Existing handoff reference |
| `selection` | Fresh root execution selector reference; kind ordinary, phase ordinary |
| `primary` | Ordered `{name, argv, freeze}` rows, described below |
| `finally` | Exactly two ordered `{name, argv, freeze}` rows, runtime then host |
| `host_assertions` | Exact keys and values described below |

For source, `primary` contains only `source`. For canonical it contains
`canonical-before`, then `canonical`. Each row's freeze reference equals the
handoff's reference for that name. Primary argv equals the handoff's literal
`argv_template`, replacing only these three whole tokens:

- `<ROOT_EXECUTION_GRANT>` with the execution selector's grant;
- `<ROOT_EXECUTION_SELECTION>` with the execution selector path;
- `<ROOT_EXECUTION_SELECTION_SHA256>` with its bound SHA-256.

Allowed Python unittest groups remain literal `python -B -m unittest ...` payloads
inside frozen observer configurations. They are not outer executor commands:
primary outer argv invokes `workflow.py run`, and final outer argv invokes
`observe.py`. Binding validation does not import or resolve candidate modules;
primary capture retains the entire frozen source/tool/config/input closure.

No `--root`, `--command`, `--resume`, shell fragments, extra flags, per-command
subsets or limit overrides are accepted. Canonical's frozen capture/verify state
still performs full zero-argument `npm test` and strict TAP verification. It runs
only after successful canonical-before. `finally` names are `MODE-runtime-final`
and `MODE-host-final`; argv equals the corresponding handoff array literally.

`host_assertions` has exactly:

```json
{
  "uid": 1000,
  "gid": 1000,
  "namespaces": {"mnt": 123, "pid": 124, "user": 125, "net": 126},
  "RLIMIT_AS": "unlimited",
  "umask": "0022",
  "PYTHONDONTWRITEBYTECODE": "1",
  "PATH": "/APPROVED/NODE/bin:/usr/bin:/bin",
  "MemAvailable_before_primary_KiB_minimum": 20971520
}
```

Namespace numbers above are placeholders, never current authorization. uid/gid and
mnt/pid/user must match the original qualified host manifest. PATH must be the
pinned Node directory followed by `/usr/bin:/bin`. Root explicitly supplies the
fourth namespace and memory floor. The executor checks actual launch context on
each primary and each final observer. This is an assertion, not a sandbox override
or proof that a particular tool permission route was used.

## Ordering, bounds and evidence

Full handoff semantic validation runs before execution, including source, owner,
base/dependencies, immutable original inputs, actual frozen argv/configurations,
fresh selected-phase output paths and frozen limits. Canonical may reuse the same
handoff after source completed: source outputs are retained, without asserting
that they passed. Canonical outputs must still be fresh. The public ordinary-plan
static CLI retains its original all-fresh behavior; this executor uses its explicit
phase-scoped Python validation option. All immutable checks still cover every phase. The executor itself must be the bound
checkout file. It rejects prior workflow attempts. Before every primary boundary,
it rechecks source/contract/handoff/frozen inputs and live canonical admission;
workflow.run also rechecks admission at its own command boundaries.

A durable exclusive `executor-MODE-once.json` beside the handoff prevents reuse of
that phase through another output or contract. Neither it nor an interrupted
output is removed automatically. Validation or launch failures must be reviewed by
root; a new path is not permission to retry. There is still a non-atomic
last-check/exec race; the claim is not an admission lease or a host-wide lock.

The helper reuses `observe.py` for each outer child: private bounded pipes, a live
Popen-owned group, terminal wait/reap, descendant observations and sealed log
hashes. Every inner command retains its exact prepared timeout/cleanup/output
bounds. The outer orchestration deadline is derived, not a second test limit:
`number_of_frozen_commands * (timeout + cleanup_timeout)`, with outer cleanup
`2 * cleanup_timeout` and the same stream/total byte ceilings. No RSS is measured.
The observer signals only its live owned group, never saved or witnessed PIDs.
Detached descendants are explicitly unsupported: witnessed residuals or missing
EOF/cleanup make evidence fail and need owner inspection. A hard kill can prevent
finally work; do not infer passing cleanup from a missing receipt.

Once a primary launch is attempted, both corresponding final observer argv are
attempted independently after owned capture/cleanup, regardless of primary failure,
revocation, cancellation, contract/source drift or the first final's failure. They
are not passed through a fail-fast workflow list and do not consult admission or
the primary memory floor. Captured approved final arrays remain unchanged if the
contract file changes. Runtime/host assertion or capture failure is recorded for
that final and cannot skip the other. An unsafe context is never repaired to force
a launch. Before each outer Popen, the observer checks the actual interpreter/script,
all frozen helper/import and explicit immutable input/configuration bindings,
plus the selected freeze file. A changed helper or manifest cannot run merely
because primary admission is no longer checked. Implicit production snapshot
files are excluded from final *outer* capture bindings; helpers and explicit
input bindings are retained even when tracked. This is not a production-readiness
gate. Original inner observer configurations stay unchanged and can themselves
reject a changed declared input. Both final attempts are still recorded.

`terminal.json` records contract/source/owner identities, phase order, each exact
argv/freeze, capture receipt references, exits, child reap/EOF/cleanup observations,
errors, unchanged-source/binding checks and an aggregate terminal status. Referenced
outer receipts contain stdout/stderr hashes and capture/cleanup details; underlying
workflow attempts and observer/canonical receipts remain in their original frozen
states. Preserve that complete closure for independent audit before archive.
Intermediate terminal.json snapshots do not have `terminal: true`. An outer zero
exit alone does not qualify a PR or replace exact combined source/native gates.

Focused tests use synthetic temporary Git repositories and bounded Python
subprocesses only. Mocked host qualification/admission and synthetic successful
commands are not actual npm, Native, hosted, Minecraft, Android or Xbox results.
