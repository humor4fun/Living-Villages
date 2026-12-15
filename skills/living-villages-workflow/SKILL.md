---
name: living-villages-workflow
description: Freeze and verify Living Villages local test evidence, resume identical preflights, and report the existing worker and GitHub queue. Use for worker readiness and manager status, not release generation or automatic integration.
---

Use the tracked Python standard-library helper from the repository root:

```bash
python3 skills/living-villages-workflow/scripts/workflow.py --help
```

Read `AGENTS.md` and the manager's current `.build-cache/management/builds/protocol.md`, `artifact-policy.json`, and `../effort-policy.json`. If these ignored local files are absent after cloning, read versioned `docs/implementation/PR_BATCHES.md` and [the master issue](https://github.com/humor4fun/Living-Villages/issues/1); request current policy/grants from the manager. Do not invent local management state. These files carry current cadence, artifact pauses, effort and slot policy; do not infer permission from old labels or this skill. Keep the configured model. Worker source and applicable checks must finish before ready/review. Owners fix their source and conflicts; managers review and integrate. Never merge, close, admit or cancel other workers through this helper.

Prepare a JSON plan (an array of `{ "name": "npm", "argv": ["npm", "test"], "platform": "linux-mock" }` commands). Include the approved source checker and applicable native checks explicitly. The helper executes argv directly in the frozen worktree, so only use authorized test commands; it is not a command sandbox. Artifact generation remains governed by current policy. Bind external checker files with repeated `--tool /absolute/path`, or `--tool-binding` pointing to the manager's `tools_sha256` JSON or archived `bundle_path`/`tool_sha256` binding (archive and manifest hashes verified), plus `--tool-root /absolute/common/root`. Declare the complete runtime file closure, including relative imports/data; no automatic import scan claims completeness. Freeze copies that closure into the ignored evidence directory, preserving relative layout, rewrites matching absolute argv entries, and verifies the bundle inventory before/after execution. Invoke the copied checker via its original absolute argv entry in the plan, never embed its path inside shell strings. Later changes to the owner's live files do not change the bundle. This binds the checker, not approval of a provisional checker. Declare dependency refs with `--dependency label=ref`. Python and npm/Node runtime bytes are fingerprinted separately; use `--runtime NAME` for additional interpreters.

```bash
python3 skills/living-villages-workflow/scripts/workflow.py freeze --state .build-cache/preflight/issue184 --base origin/main --plan /tmp/issue184-plan.json --tool /absolute/approved/checker.mjs --tool-root /absolute/approved
# After source freeze, obtain an explicit manager slot grant; this records it, never grants one.
python3 skills/living-villages-workflow/scripts/workflow.py run --state .build-cache/preflight/issue184 --slot-grant 'R2 manager grant reference'
python3 skills/living-villages-workflow/scripts/workflow.py verify --state .build-cache/preflight/issue184
python3 skills/living-villages-workflow/scripts/workflow.py report --state .build-cache/preflight/issue184 --format markdown
```

Use `run --resume` only for the same freeze. Source symlinks/submodules fail closed; use a regular-file checkout. Successful commands are reused only with identical source/base/dependency/tool/command/environment identity and verified logs. A changed snapshot needs a new state directory and a new grant as appropriate. Ignored build outputs are outside the source manifest; they are never proof of source or tool identity. No concurrent edits during tests: endpoint checks cannot detect a temporary edit restored before completion. SIGINT/SIGTERM stops only this invocation's new child process group. A hard-killed runner may leave children: report interruption, ask the owner to inspect; never kill from a recorded PID.

The migrated `python3 tools/workflow/publish_queue.py` validates the canonical plan inventory without writes. Only an explicitly authorized `--publish` creates missing marker-linked issues and refreshes the master inventory; existing child bodies change only with named `--refresh PLAN_KEY`. It checkpoints atomically and reconciles remote markers after interruption. Never use publication as queue reporting or mass-refresh existing issues during tests.

`queue --management /absolute/.build-cache/management --repo humor4fun/Living-Villages --format markdown` reads GitHub and the existing local registry/slots. `builds/preflights/admissions.json` owns current slots; `queue.json` aliases may lag. Missing or old observations are warnings, never free-slot grants. `--previous /tmp/prior-report.json` adds changes; save JSON output outside tracked source if wanted. It reports drift and blockers, never changes admissions or GitHub. Treat platform results separately: mock/Linux evidence never establishes graphical Minecraft, Android, Xbox or hosted/macOS acceptance.

Install only after validation and confirmed merge, using the tracked directory (no local state): `cp -R skills/living-villages-workflow "${CODEX_HOME:-$HOME/.codex}/skills/"`. Validate with the skill-creator `scripts/quick_validate.py` and run `python3 -m unittest discover -s skills/living-villages-workflow/tests` before delivery.
