# Owned Bedrock probes (issue 267)

This standard-library Linux launcher prepares a new private world, freezes a
reviewable plan, and runs only a separately admitted BDS probe. It downloads
nothing, accepts no arbitrary console commands or executable path, never resumes
an old attempt, and never operates on a user world or a saved PID. Production
pack UUIDs are untouched. This source is provisional until its pending gates pass.

## Admission and freeze

Code authoring and syntax checks do not grant preparation or execution. Request
manager resource grants before local offline subprocess suites, local full
npm/source gates, runtime inventory reads/preparation, or **any local**
BDS/Java/Gradle execution. N1,
P/S/e05c/JDK and private Q providers remain protected; no discovery or copying.
Retain configured model/medium effort and workspaceWrite/auto_review boundaries.

1. Fetch/rebase main, commit clean source, and freeze applicable offline/npm/source
   commands using `skills/living-villages-workflow/scripts/workflow.py freeze`.
   Bind exact source/base/dependencies, tool closure and runtime fingerprints.
   The helper's `run --slot-grant REF` records an externally authorized grant;
   it never grants one. Do not run proposed test commands before admission.
2. Request a preparation grant naming exact source head/tree, probe manifest hash,
   absolute official engine root and official archive hash. No runtime is bundled.
3. Prepare a unique attempt. This reads the full admitted runtime inventory and
   archive; allow that I/O in the grant. Inspect the resulting ignored `plan.json`
   and `plan.sha256` before requesting an execution slot for that exact plan.
4. Execute once with the manager's plan-bound admission. A fresh source, base,
   closure, engine, host tools, API, cases or probe requires a new freeze/grant.
   Do not edit source while a plan is active. No retry overwrites evidence.

Source preflight commands (freeze does not execute the plan; `run` needs the
separately issued exact-freeze resource grant):

```sh
python3 skills/living-villages-workflow/scripts/workflow.py freeze \
  --state .build-cache/preflight/issue267-UNIQUE --base origin/main \
  --plan tools/bedrock/preflight-plan.json
# Only after the manager grants these exact commands and resource costs:
python3 skills/living-villages-workflow/scripts/workflow.py run \
  --state .build-cache/preflight/issue267-UNIQUE --slot-grant MANAGER_REFERENCE
python3 skills/living-villages-workflow/scripts/workflow.py verify \
  --state .build-cache/preflight/issue267-UNIQUE
python3 skills/living-villages-workflow/scripts/workflow.py report \
  --state .build-cache/preflight/issue267-UNIQUE --format markdown
```

The source plan intentionally has no engine command. Native preparation/smoke/
restart require their own input, slot and exact-plan admissions. Retain this
source snapshot unchanged while evidence is collected. Standing human
authorization covers master/worker PR creation and updates, GitHub Actions and
their ordinary CI triggers; no separate hosted grant is a prerequisite to
creating a PR. Draft PRs also trigger npm and Java/Gradle checks. Coordinate
actual local and hosted job resources with the manager; local tests and native
preparation/execution still require their exact grants. Keep required checks and
workflow protections intact, with no bypass. Report account or runner failures
separately from code failures; neither is passing evidence or a hosted pass.

Preparation admission JSON (a local binding, not authentication of authority):

```json
{"authority":"manager","grant":"EXACT_MANAGER_REFERENCE",
 "source_head":"COMMITTED_HEAD","source_tree":"COMMITTED_TREE",
 "probe_manifest_sha256":"SHA256_OF_TRACKED_PROBE_JSON",
 "engine":"/absolute/admitted/engine","archive_sha256":"OFFICIAL_ARCHIVE_SHA256"}
```

```sh
python3 tools/bedrock/runner.py prepare --attempt smoke-UNIQUE \
  --probe tools/bedrock/smoke.json --preparation-admission /absolute/grant.json \
  --engine /absolute/admitted/engine --version 1.26.71.1 \
  --binary-sha BINARY_SHA256 --readme-sha README_SHA256 \
  --inventory /absolute/admitted/inventory.json \
  --archive /absolute/admitted/official.zip --archive-sha ARCHIVE_SHA256
# Only after a separate exact-plan execution grant:
python3 tools/bedrock/runner.py execute --attempt smoke-UNIQUE \
  --plan-sha PLAN_SHA256 --admission /absolute/execution-grant.json
```

Execution admission is `{"authority":"manager","grant":"REFERENCE",
"plan_sha256":"EXACT_SHA256"}`. The inventory supplies `archive_sha256` and
`files` with relative path/bytes/sha256 rows; archive directory rows additionally
use trailing `/`, zero bytes and octal `original_mode`. Full extracted file and
directory inventories, binary, README and archive are checked before/after run.
Use manager-provisioned approved inputs, never infer pins or scan for engines.

## Native feature interface

A tracked version-1 probe JSON has exactly these fields:
`schema`, `stage` (`smoke`, `feature`, `restart`), `api` (explicit stable module
version), `min_engine` (three integers; declaration only), `entry`, `files`,
`cases`, `restart_cases`, `max_ticks` (1–1200). `files` is an explicit closed list
of tracked `{path,target,sha256}` script/data inputs. Targets are relative to the
private script directory, cannot traverse or replace reserved driver/config files,
and are capped at 128 files/1MiB each. List all relative imports/data; closure
completeness and script behavior require source review, not an inferred import
scan. No external imports except the declared `@minecraft/server` API. Other
modules/GameTest need a future separately reviewed adapter; declarations do not
qualify methods. `run-config.js`, manifest and driver are generated and sealed.

The entry exports `async function run(probe)`. `probe` exposes `phase`, immutable
identity data, and `await probe.case('expected_id', async () => observation)`.
Each case must assert its own feature outcomes and throw on failure. Observations
alone do not prove a capability. The driver checks finite exact case lists and
emits identity-bound READY/CASE_START/CASE_END/END or FATAL. The launcher sends
only `scriptevent lv_probe:driver initial|restart` and `stop`, through owned pipes.
It never interprets observations as commands. Script code is trusted reviewed
probe code, not a sandbox for untrusted JavaScript.

First qualify `smoke.json` on this exact source/runtime. Its three mandatory
cases are `stable_import` (paper type/amount/name/lore clone),
`stackable_property_rejection` (the exact observed paper setter rejection), and
`nonstackable_property_clone` (iron-pickaxe type/amount/name/lore/property clone).
The negative control fails if the setter succeeds or throws any other error;
it never treats an arbitrary exception as API acceptance. The positive tool
case requires a non-stackable native item and an actually retained property,
then checks every listed field on its clone. These are narrow per-item probes,
not evidence for every item or inventory capability.

Then prepare `restart.json` in a **new** attempt with
`--smoke-receipt /absolute/smoke/evidence/result.json`, and separately admit its
two phases. `metadata_checkpoint` stores both the actual named/lore paper item
and actual named/lore/property iron pickaxe in two native entity-inventory slots
and verifies readback. `metadata_reload` retrieves that same entity's actual
items after clean same-world restart and asserts both complete snapshots against
the source expectations and saved checkpoint. It never constructs replacement
items from JSON. Paper's property getter is outside this probe contract. Both
slots must exist and match; one surviving item cannot qualify the restart.
The fixture floor lies wholly inside chunk (0,0), with its center at (8,80,8).
Before any floor mutation or entity creation, the probe queries every required
floor coordinate on each pass. It yields ten ticks between passes, at most 80
times (800 ticks within the existing 1200-tick phase bound), and retains block
handles only from a single complete pass. Missing blocks cause a bounded failure
listing their coordinates; a loaded center or a union of earlier partial passes
is never sufficient. Other block API errors still fail the probe.
The entity/chunk setup requires new native validation; failure must be repaired
and resealed, never reported as engine acceptance.

On source `82168b3054b06f6cf4aa3b2278005c841106a31c`, the actual three-case
BDS1.26.71.1/API2.9 smoke passed, but fresh restart failed at initial tick20:
`TypeError: cannot read property 'setType' of undefined`. The earlier center-only
check did not prove that neighboring floor coordinates across a chunk boundary
were loaded. `metadata_reload` was never reached. The runner failed with EOF
and clean-stop false, despite native exit0, owned-group-empty and all eight
postguards true. The preserved restart failure packet SHA256 is
`34c91b6543a953b3badacc7bf1d49b96de55f0c4392b2124e8176f16b650cc10`.
This fixture repair changes source identity: the historical passing smoke does
not qualify the new source. Fresh full own-source gates and separately admitted
smoke plus same-world two-item metadata restart are still required. Keep all old
smoke/restart evidence unchanged; never retry into the old attempt.

On source `11bbcdc8f9c8f6e986bef1a9d4ca8bd1e3808a1d`, actual BDS1.26.71.1
(binary SHA256 `e8acca93e468e523677c2958c9c93c1aab8e26e85c38a7cced9aa1c85514c765`)
with declared stable `@minecraft/server` 2.9.0 rejected the paper setter with:
`UnsupportedFunctionalityError: Unsupported functionality: Cannot set dynamic properties on stackable items.`
That failed smoke is preserved, not qualified: clean-stop and EOF were false,
even though owned-group cleanup and all eight input postguards passed. The
review packet SHA256 is
`f434e55a732bfd118ca91e1ce4fcc785b262b3c3318fd29e682c046a1517e7ab`.
This observation motivates an explicit negative control; it does not establish
all stackable-item behavior, non-stackable support, or minimum 1.26.40 acceptance.
The old source's ordinary checks passed, but those results are historical after
this repair. New full source/offline/npm gates and separately admitted fresh
smoke/restart attempts are required. Never reuse or overwrite the failed attempt.

Feature owners provide their own reviewed manifest, case assertions and full
closure, then obtain separate admission. Bakery/Rancher/food/payment/flow cases
remain separate. No ItemInventoryComponent capability follows from a type
signature, stable import, block/entity inventory, or these generic probes.

## Isolation, cleanup and evidence

The only launch path requires bwrap with private user/network/PID namespaces,
read-only host and engine, private `/run`, `/tmp`, `/proc`, `/dev`. A fixed helper
requires distinct network/PID namespace identities, exactly `lo`, already-UP
private loopback (query only), and the pinned binary immediately before exec.
There is no host-network fallback, interface mutation or arbitrary command mode.
The inherited conservative BDS1.26.71.1 directory/output and loopback-port policy
must itself be qualified; different engines may fail closed. The declared minimum
1.26.40 is **not** runtime acceptance for that engine.

Only fresh mode-0700 `.build-cache/bedrock/ATTEMPT` worlds are allowed. The world
root's inode/device/owner and complete file inventory are bound; no world input,
backup copying, crash mode or mixed snapshots exist. Optional restart is exactly
one second phase in the same invocation, after positive clean-stop, zero-exit,
EOF and no-live-owned-group receipts. It preserves world/probe/source/engine/API
identity and rechecks immutable inputs and whole-world checkpoint before restart.

Per phase: 90s wall, two CPUs, sampled owned-group RSS <=4GiB, 2MiB raw output,
128MiB sampled private disk, <=1200 script ticks. Stop/TERM/KILL each wait <=10s;
two phases plus cleanup have a 240s outer alarm. These sampled ceilings are not
hard cgroup containment; admission may require a stricter external envelope.
Output overflow retains the offending read (up to 16KiB), plus a bounded 16KiB
cleanup tail; limits never turn truncation into success. Unknown wrappers, malformed
JSON/duplicate fields, wrong phase/token/version, missing/duplicate/unexpected
cases, native/script errors, invalid UTF-8, incomplete lines, stop failures and
missing EOF fail closed. The one documented leading-NUL native WARN frame from
Moat is preserved exactly; no general prefix/control stripping is accepted.

Cleanup signals only the invocation's own process group. Linux WNOWAIT keeps the
child unreaped until group cleanup, reserving its ID; reaped/saved PIDs never
supply control authority. Positive receipts require no live group member, not
merely zero RSS. Hard-killing the Python supervisor can interrupt receipts; keep
STARTED evidence and request owner inspection rather than killing a saved PID.

Raw phase logs, native typed outputs, failed world, immutable STARTED receipt and
final result are retained; no cleanup deletes them. `evidence/result.json` records
phase cases, identity, exact argv/console commands, exits, EOF/cleanup, measured
limits, raw hashes, whole-world checkpoints, input postguards and grant reference.
Review `plan.sha256`, hash each phase log, reparse exact expected cases and compare
all postguards before accepting a result. CLI prints only a bounded summary.
Workflow `verify`/`report` verifies the separate offline source preflight. A plan
or STARTED receipt alone is never a pass.

## Pending gates and Moat migration

Offline test command, only after manager admission:
`python3 -m unittest discover -s tests/bedrock_harness -p 'test_*.py'`.
The preflight plan also includes targeted synthetic probe assertions:
`node --experimental-vm-modules tests/bedrock_harness/item-metadata.test.mjs`.
These use API doubles to detect weakened assertions, wrong exception handling,
clone/reload metadata loss and JSON reconstruction; they cannot prove BDS support.
Full `npm test`, approved source-only checks and any applicable native checks
also require exact-source grants. No guide/PDF/package/publication runs are needed
under the artifact pause. Record commands, start/end, exits, log SHA256 and exact
head/base/tree; preserve failures and keep mock, real headless BDS, hosted and
device results separate. Both a newly admitted real smoke **and** same-world
metadata restart must pass before this PR is ready. Fake tests alone cannot do so.

Extraction provenance: PR236 commit
`7d0251bd7751b13cd2f6aeee0a78068cb9b1cac1`, strict protocol, supervisor,
namespace helper, directory/output guards and structure helper. No Moat gameplay
module or real-run log is imported. The historical LV26 wire prefix and
`Protocol(identity, version, cases, phase)` default tick bound remain, but the
CLI/probe packaging and fixed driver are a deliberate migration. PR236's owner
must rebase after integration, move Moat stages to explicit manifests/closures,
use `probe.case`, remove its conflicting generic core and obtain fresh grants.
Do not cherry-pick this tree into b273 or treat old plans as compatible. Existing
Moat OBS records must name an active expected case. GameTest/lineage-specific
CLI flags are not provided here; preserve those qualification requirements in
an explicitly reviewed owner adapter rather than weaken generic admission.
Run90919 on source4895/BDS1.26.71.1/API2.9 proves only its recorded capacity/private
staging scope. It qualifies neither this extraction, restart nor minimum1.26.40.
