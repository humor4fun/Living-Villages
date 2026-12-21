# New ordinary worker preparation (issue 298)

`ordinary_plan.py` prepares **new** source/canonical plan data and validates its
actual frozen argv. It calls the tracked `canonical_plan.prepare`, workflow freezer,
`verify_inputs` (through the canonical planner), qualified host schema checker and
`canonical_plan.validate`. It does not execute tests, observe the host targets,
choose a task/slot/runtime, change admissions, launch workers, integrate source or
publish anything. Adopt only after root's own/exact combined gates, independent
review and normal merge. Preserve all old plans, freezes and approvals.

Run from the selected clean, committed tooling checkout with its approved pinned
Python and literal approved PATH (Node first):

```text
/PINNED/python -B tools/workflow/ordinary_plan.py prepare \
  --spec /APPROVED/new-spec.json --spec-sha256 APPROVED_SHA256 \
  --output /IGNORED/fresh-ordinary-bundle
```

This one command prepares, freezes and validates. It performs original immutable
runtime-input verification as required by canonical preparation; that read-only
hashing/traversal is **not test execution** and requires root preparation admission.
It never captures replacement runtime baselines. Do not run it against large
original inventories under a bounded-fixture allowance. The qualified host inputs
are parsed/validated, not compared against the live host during preparation.

The version-1 specification has exactly these fields (no approval defaults):

| Field | Required data |
| --- | --- |
| `version` | Integer `1` |
| `cwd` | Absolute selected committed clean checkout; run this adapter there |
| `source` | Exact `runner.source_identity(cwd)` head/tree/all tracked file hashes |
| `base`, `dependencies` | Literal identical 40-hex `ref`/`commit` pairs, label map for dependencies |
| `python`, `node`, `npm_cli` | Approved absolute regular runtime paths; Python must be the running interpreter |
| `bindings` | Explicit absolute file → previously approved SHA-256 map, including runtimes and every supplied input reference |
| `runtime` | `{ "path": ABS, "sha256": SHA }` for the approved complete version-1 verify_inputs manifest |
| `host` | `manifest` and `policy`, each a path/hash reference, with the qualified original-eleven schema |
| `selection` | Path/hash reference for the root preparation selector; immutable provenance only, never execution authority |
| `groups` | Explicit unique `{ "name", "argv", "platform": "linux-mock" }` source/Python groups |
| `run_id`, `not_before` | Fresh manager identity and positive past Unix timestamp, as in canonical plans |
| `limits` | Explicit finite positive `timeout`, `cleanup_timeout`, integer `per_stream_limit_bytes`, `total_limit_bytes` |

`groups` accepts pinned `[NODE, NPM_CLI, "run", "check:source"]` and
`[PYTHON, "-B", "-m", "unittest", "discover", "-s", SUITE, "-v"]`.
At least one source-only group is required. Explicitly select each applicable Python
suite from `tools/workflow/tests`, `skills/living-villages-workflow/tests`,
`tools/test-runner/tests`, `tools/java/tests`. The last is Python tooling fixtures,
not Java execution. The adapter does not infer which groups a worker owes. Native,
Java/Gradle/BDS, arbitrary shell commands and artifact generation are not templates.

The runtime manifest must include raw bytes for all three pinned runtime files;
the caller still declares/reviews the full interpreter/npm/support closure. Host
Python/Node resolved paths and bytes must match those pinned inputs. No automatic
runtime discovery or completeness claim is supplied. Bind all additional immutable
inputs explicitly. Static preparation streams file hashes, independently of the
8 MiB maximum **per parsed JSON control file**. Large binary bindings have no such
JSON size ceiling. Runtime manifest verification retains the merged verifier's own
raw/ZIP semantics and resource behavior, not a new stream/ZIP completeness claim.

The source and canonical workflow freezes bind exact source/base/dependencies,
the specification, generated canonical configuration, full primary command set,
all observer configurations and original approved immutable inputs. Workflow's
new opt-in `freeze --input ABS` hashes canonical regular files **in place**, without
copying runtime/cache payloads. It adds no admission or runtime probe. Normal
`--tool` copying and all historical freezes retain their behavior. No helpers are
copied: their imports/`__file__` remain in the bound checkout. Data is deliberately
referenced in place, so losing/changing an original input invalidates the bundle.

`handoff.json` contains the owner selected by the live ownership/admission helpers,
exact primary command set and seven distinct freeze path/hash references:

- `source`: runtime169 input verification, then the qualified-host before check,
  then a separate finite observer command for every explicit source/Python group.
- `canonical-before`: exactly runtime169 input verification then the qualified-host
  before check; root must require success before continuing to canonical capture.
- `canonical`: the canonical planner's unmodified zero-argument npm capture and
  strict verification argv, sharing the same configuration/hash/output.
- `source-runtime-final`, `source-host-final`, `canonical-runtime-final`,
  `canonical-host-final`: four **independently frozen** finite read-only observers,
  each with a different fresh output directory and one original verifier command.

The printed static handoff includes **non-runnable** templates for `source`,
`canonical-before` and `canonical`, plus literal argv for each independent final
observer. Primary templates contain explicit `<ROOT_EXECUTION_GRANT>`,
`<ROOT_EXECUTION_SELECTION>` and `<ROOT_EXECUTION_SELECTION_SHA256>` placeholders,
not the preparation grant/selector. There is no execution renderer. The sealed
documents bind exact freeze/config/input hashes, source identity, owner and limits. To recheck before
launch (still not execution):

```text
/PINNED/python -B tools/workflow/ordinary_plan.py validate \
  --handoff /IGNORED/fresh-ordinary-bundle/handoff.json --handoff-sha256 HANDOFF_SHA256
```

The checker rejects missing/duplicate/changed stage data, stale outputs, wrong
source/owner, changed original spec/inputs, omitted closure bindings, copied helpers,
manual canonical substitutions, and actual outer/nested argv/configuration drift.
All four before checks must be present, correctly ordered and bound to their
original approved references. Every freeze binds all before/primary/final configs.
Before/final outputs must be fresh and distinct; only canonical capture/verify
intentionally share their one capture directory.
Every output is exclusive. Interrupted/failed preparation may leave a partial
bundle without a validated handoff; retain it and use a fresh output for a fresh
attempt. Existing output contents are never overwritten or cleaned up.

Root separately admits preparation and full execution; the adapter never provides
a grant. Preparation checks its selector against **current** canonical authority
before creating/freezing data. Static validation thereafter checks that immutable
provenance and source/bindings, without reading current admissions. It remains
valid after the preparation grant ends and makes **no execution-authority claim**.
It rejects replacing templates with runnable commands carrying that old authority.
Root must independently supply and check a fresh ordinary execution selection/grant,
with exact worker/thread/worktree/slot/head/tree, `kind: ordinary`, `phase: ordinary`,
state `reserved`/`admitted`/`running` and `new_execution_authorized: true`, through
the existing trusted workflow. Preparation phases/grants cannot be reused for
execution. Do not loosen the merged workflow's live checks. The before checks gate
continuation, rather than acting as finally work: the source plan stops on a before
failure, and canonical-before success is required before the separate capture plan.
Root owns this ordering and rechecks execution admission at every primary boundary.
No read/check/exec sequence is atomic or a daemon lease. Never retarget source to
an old grant, mutate admissions or infer authority from static validation.

The selected worker owns the existing independent **finally route**: after each
actually-started source/canonical phase, attempt its runtime and host final argv
separately after every outcome, including revocation, primary failure, interruption
or an earlier guard failure. Preserve every exit, raw stdout/stderr hash and receipt;
aggregate failures after both attempts. Closing observers have no primary-admission
condition. Do not call the ordinary primary workflow runner as a fail-fast closing
list, or use the final commands to authorize any new primary work. This adapter
adds no execution orchestration; the separately opted-in [ordinary executor](ORDINARY_EXECUTOR.md)
consumes a fresh root execution contract after preparation. Hard kill may prevent a
guard; record it missing.
The source phase includes its before checks; the canonical phase starts with its
separate canonical-before state. Once a phase actually starts (including its before
checks), both final guards remain due after **any** outcome. Root supplies the
independently approved finally route; before success never discharges that duty.

Offline real-Git fixtures exercise only synthetic immutable inputs and temporary
ownership/admission records. They prohibit non-Git preparation children, mock the
workflow's platform description, and never execute fixture Node/npm, host targets
or native tools. Focused fixtures are not npm/source/full-Python gates, real-host
qualification, or Minecraft/Android/Xbox acceptance. Full own gates must use the
**trusted merged fdbf1db4ed93ff7abb29130748ce0804bbb1eb69 workflow executor**
with `--root /home/chris/.codex/worktrees/8aad/MyWorld` and manually frozen/reviewed
actual argv, plus merged canonical/guard helpers and separately approved original
runtime references. Candidate-adapter self-validation proves neither adoption nor
own/combined full gates. After adoption, using the candidate workflow helper in
the adopted checkout is normal; its hardcoded checkout location is not an additional
source defect or permission to qualify the candidate executor before adoption. Guide/PDF,
packaging and releases remain paused; no Native source changes are needed.
