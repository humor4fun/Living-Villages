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
and are capped at 128 files of 1 MiB each for v1. The full v2 pack fixture admits
up to 130 files of 8 MiB each, with a 16 MiB total script cap. List all relative imports/data; closure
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

The complete offline invocation list, only after fresh exact-source manager
admission, is three separate unfiltered suites:

```sh
python3.14 -B -m unittest discover -s tests/bedrock_harness -p 'test_*.py'
node --experimental-vm-modules tests/bedrock_harness/item-metadata.test.mjs
node --test tests/bedrock_harness/fixture-area.test.mjs
```

Current source declares 72 Python methods, 35 metadata cases and six fixture-area
cases. Observe actual counts and complete results at execution; declarations and
historical passes are not new-head approval. The two `.mjs` suites are outside the
90-file canonical npm inventory, so neither full npm nor the metadata suite
substitutes for the fixture-area suite. Freeze the actual approved pinned Python
and Node executable paths, not an ambient executable selection. Run the original
runtime and qualified-host before checks, then independently attempt both final
guards after owned cleanup even after failure, revocation or a prior closer's
failure. A new head needs new bindings and grants.
The older `preflight-plan.json` example does not include the fixture-area command;
it is not the complete offline contract. New admitted plans must explicitly
include all three suites above; retain historical freezes unchanged.

These suites use fake processes/API doubles to detect weakened assertions, wrong
exception handling, clone/reload metadata loss, JSON reconstruction and incorrect
same-world fixture-area allocation/query behavior; they cannot prove BDS support.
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

## Tailor schema-2 acceptance source (#48)

The tracked `tailor-delivery.json`, `tailor-restart.json` and
`tailor-components.json` are portable **source configurations**, not preparation
or engine receipts. `tailor_manifests.py verify` checks their exact source bytes;
`write` is an explicit authoring action when those sources change. Each declares
all 123 production scripts plus five native entries/helpers (128 script rows) and
344 production behavior/resource files. The complete closure includes all nine
Moat modules, even though the Tailor entry does not run the public Moat service.
The finite 128-file bound is unchanged. Relative production imports retain their
original paths.
Native carrier definitions, actor/guide AI, native loot and resources are copied
from those exact authored sources into a fresh private probe pack only during a
separately granted preparation. No production pack UUID or source manifest is
changed. The helper registers the real Light Paver component needed by the full
production data closure, without importing the public add-on main/UI entry.

Schema 1 and its old limits/fields remain unchanged. Schema 2 adds only explicit
`pack_files` and `native_inspection`. Script closure limits are 128 files, 8 MiB
per script and 16 MiB total (the real production design index is 4.17 MB); pack
data are limited to 512 files, 4 MiB each and 32 MiB total. Targets must correspond
to their tracked behavior/resource source paths; no scripts or manifests can be
injected as pack data. Script/data hashes, safe paths, duplicates and the native
inspector policy fail closed. Long existing Tailor case identities are retained
within a 96-character schema-2 bound; schema 1 keeps its 64-character bound.
The existing 1,200-tick limit and owned engine/runtime/resource guards remain.

The route manifest retains all four original arrival, endpoint reinitialization/
replacement, full-target and cancellation-return cases. The restart manifest uses
the harness's actual initial-process stop and new-process restart: the initial
case checkpoints a real paid native carrier inside the original moving worker;
the restarted case loads that same UUID/inventory, requires endpoint reapproval,
delivers once and verifies collection cannot replay. JSON holds addresses and
expectations only, never item payloads. A separate real death case kills a worker
in transit and requires recovery of the unchanged native batch in actual native
hopper inventory, no surviving original actor, no extra drop and no source refund
or phantom destination output. It does not spawn replacement staff/items. Missing
native inventory/drop behavior fails, rather than assuming items were preserved.

The component manifest produces all sixteen bed colors and forty-eight banner
designs through the actual attended production service, then uses whole native
moves to retain those exact output carriers in three fixture barrels. It calls
[`StructureManager.createFromWorld`](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/structuremanager?view=minecraft-bedrock-stable)
with `includeBlocks: true`, `includeEntities: false` and
[`StructureSaveMode.World`](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/structuresavemode?view=minecraft-bedrock-stable)
as documented by the stable [creation options](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/structurecreateoptions?view=minecraft-bedrock-stable).
This persists an actual native world structure, not a script-described pattern.
The BDS result explicitly leaves `native_components_qualified` false and records
the mandatory independent inspection policy. A native observation is not pattern
proof.

`tailor_nbt.py` is the separately admitted, independent stopped-world reader. It
replays the original hashed native protocol log, requires positive owned stop,
EOF/empty-group and all postguards, pins the original world directory/inventory,
and verifies a **root-approved** reader runtime closure using the existing input
verifier. It never installs or discovers a provider. The optional established
Amulet `leveldb.LevelDB(path)` backend is imported only after its module origin
and complete declared support closure verify; it opens only a fresh bounded
private database copy under the run's evidence directory. The original is never
opened by that backend. Reader close, exact source/head/tree, approved-runtime and original-world closing
guards run independently even after failure. Copies, raw structure bytes, hashes,
parser failures and closing outcomes remain retained.

The restart manifest also requires independent inspection of four actual native
world structures: `tailor_transit_before`, `tailor_transit_after`,
`tailor_death_before` and `tailor_death_after` in the `living_villages` namespace.
The initial snapshot contains the real carried entity inventory; later snapshots
contain the real target/hopper block inventories. The typed reader compares the
complete carrier NBT before/after each lifecycle, normalizing only the outer
physical `Slot` address. All nested/unknown native fields and native list order
must remain equal, and the actual blue/black-border banner must still have the
correct native damage and layer. Missing/changed metadata fails; it is never
reconstructed from checkpoint JSON. Both lifecycle and component policies leave
BDS-only observations unqualified until their separate reader result succeeds.

The raw `structuretemplate_living_villages:tailor_native_components` value is
parsed as bounded typed little-endian NBT. The inspector requires exactly 64
nonce-named actual native carriers, exactly one matching native output in each,
correct native `Count` and `Damage`, and exact native banner `Patterns`/`Color`
values, including distinct `cr` white diagonal cross and `bo` black border. It
never derives proof from labels, lore, loot JSON or mock API facets; unknown
formats, missing/duplicate outputs and unexpected layers fail. No nested native
item is reconstructed or rewritten. Serialization references are the primary
[Geyser item mapping](https://github.com/GeyserMC/mappings/blob/master/items.json),
[banner native conversion](https://github.com/GeyserMC/Geyser/blob/master/core/src/main/java/org/geysermc/geyser/item/type/BannerItem.java),
[pattern identifiers](https://github.com/GeyserMC/Geyser/blob/master/core/src/main/java/org/geysermc/geyser/inventory/item/BannerPattern.java)
and the independent [native structure extraction implementation](https://github.com/destruc7i0n/extract-mcstructure/blob/master/run.py).
Synthetic NBT unit fixtures validate this parser only; they are never BDS evidence.

A future exact-source N1/data grant must bind the engine, API, three probe plans,
reader/provider runtime, closed world and all actual argv before either preparation
or execution. The following is an **unrun interface**, not permission:

```sh
PYTHONDONTWRITEBYTECODE=1 python3 tools/bedrock/tailor_nbt.py \
  --plan ABS_NATIVE_PLAN --plan-sha256 ROOT_BOUND_PLAN_SHA \
  --result ABS_ACTUAL_BDS_RESULT --result-sha256 ACTUAL_RESULT_SHA \
  --reader-manifest ABS_ROOT_APPROVED_RUNTIME --reader-manifest-sha256 ROOT_RUNTIME_SHA \
  --output ABS_RUN/evidence/FRESH_INSPECTION
```

No provider import, DB copy, engine/native job or runtime/cache traversal is part
of the focused source/schema/parser tests. Full own/combined, Java, BDS, native
component and graphical/device acceptance remain separate. Guides/releases stay
paused; no artifact/version generation is required for these source manifests.


### Natural egg profile (candidate; native qualification pending)

`natural-egg` is a separate closed schema 1 profile for the single
`native_natural_egg_source` case and its exact two-file closure. It allows
12,400 ticks, a 660-second native phase and 900-second overall alarm so an adult
chicken can use its unchanged 300–600-second laying timer. All existing smoke,
feature and restart profiles keep their 90/240-second limits. Both profiles keep
2 CPUs, 4 GiB native RSS, 2 MiB logs, 128 MiB private disk and 10-second owned stop bounds.
No arbitrary duration argument, additional long case, restart or schema 2 pack is
accepted through this profile. Preparation/execution still requires fresh
exact-source manager admission, same-source smoke, immutable guards, namespace
isolation and independent closing checks. Never retarget an old plan.

The candidate must pass complete own and exact combined gates and independent
review before normal adoption. Offline profile tests do not qualify a native
run. A natural source observation also does not qualify Rancher pickup/recovery,
production credit or platform acceptance.
