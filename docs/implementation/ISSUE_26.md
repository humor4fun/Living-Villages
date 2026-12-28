# Issue 26 — native moat controls candidate

PR236 remains **draft, incomplete and not merge ready**. The second-chat source
integration adopts main `20c561dfdbf0009ce4caae8d74bcc00567d17c32` by normal
merge, retaining the published moat ancestry and all merged services/tooling.
Historical plans, failures and limited native qualifications remain unchanged;
they cannot qualify this new source. The source-only integration and stage2 authoring grants permit
no tests or runtime/cache preparation. All new-head gates are **NOT_RUN** and
require fresh exact-head admission. Guide/PDF/package generation remains paused.

The six conflict resolutions retain both sets of GameTest registrations and
canonical test inventory rows; Clerk construction metadata and moat claim hooks;
Explorer, Clerk and moat imports; and Herbalist plus moat template metadata.
`NativeStoreCustody` keeps the Tailor return-authority constructor and the moat
receipt-domain constructor through a shared initializer. Default and Tailor
custody continue to use the existing service receipt domain; only explicitly
requested moat custody uses its separate domain. No UUID, canonical building
geometry, legacy pending-save policy or native metadata format changes are
introduced by this integration.

Full Bedrock production payment/world authority is still missing. The existing
preview/private-vessel primitives and proposed authority observations are not
paid dry/water/lava acceptance. The Java candidate needs compilation, current
native fixture integration and actual native tests before its contracts can be
accepted. Full-scope gaps and next-stage requests are recorded in the worker's
ignored `root-second-chat/HANDOFF.json`; neither safe-disabled paid controls nor
private diagnostic qualifications complete issue26.

## Stage3 public request boundary (new-head gates NOT_RUN)

See [the stage3 source and next-probe contract](ISSUE_26_STAGE3_REQUEST_BOUNDARY.md).
Plaques and actual-player script-event commands now reach caller-bound inspection,
read-only native per-vessel supply survey and explicit expiring collector consent.
All paid requests refuse before any item/block write while native publication,
complete edit ownership and flow containment remain unproved. Free unpaid dry
preserves legacy/player fluid; unknown paid records require original recovery.
A forged native receipt `raw` member can no longer override canonical bytes during
participant validation. Authored regressions and new-head gates remain NOT_RUN.
This is incremental source, not paid backend completion. The historical829
focused/generic/authority audits retain their exact narrower source-bound scope.

## Stage2 source increment (NOT_RUN)

See [the bounded next-native request](ISSUE_26_STAGE2_NATIVE_REQUEST.md) for the
concrete source call paths, authored tests and remaining barrier/world-authority
gaps. `moat-native-payments.js` implements native per-vessel package staging,
retention, refund movement and pre-fill partial cancellation. Its receipt/status
readbacks are **not checked durability or public fill authority**. No production
paid fluid is admitted by this source increment. The actual plaque now opens the
cost/problem preview; it takes no supplies. No implemented-paid-backend claim is
made. Java recovery tests use current native root/support/readiness helpers and
independent native participant rereads; they still require admitted actual gates.

## Java candidate implementation

`MoatControls`, `NativeMoats`, `MoatBucketCustody` and `MoatWorld` separate player
commands, checked operation authority, native vessel custody and world receipts.
Small generator/building hooks retain final basin metadata without changing
canonical blueprints, UUIDs, appearance IDs, seeds, fixtures or old pending jobs.

New Java jobs freeze `moatControlsVersion:1` at creation and commission a dry
basin. Existing saved jobs without that flag keep their original automatic fill
policy through generation/pricing/recovery. Claims use final canonical fluid
cells, excluding bridge decks/piers/fixtures. Biome water-to-air substitutions do
not erase the topology. Seeded old buildings recover the basin through the bounded
blueprint queue using the saved seed/decor/faction. Pre-seeded buildings read the
original historical exported file. Migration records `legacy-uncredited`, creates
no paid credit and leaves legacy water untouched. Clear that water manually before
a paid fill. Unknown/mismatched geometry refuses migration without modifying it.

Commands: `/livingvillages moat`, `/livingvillages moat N dry`, and
`/livingvillages moat N water X Y Z A B C` (or lava). N is the listed building
number; X Y Z is the supply chest/barrel; A B C is a separate refund store.
Both physical stores must be loaded, intact, within 96 blocks of the basin origin
and have a clear standing space. The assigned living builder must be loaded
nearby and free of active construction. The lining must be intact before new
fluid admission. Shortages/unloaded cells/equipment/capacity produce actionable
status. Dry/refund recovery does not require a living builder or lock stores.
Use `/livingvillages moat N refundstore X Y Z` after choosing dry to redirect
retained original vessels to a loaded replacement chest/barrel. A previous
admission must first reconcile its original chunk receipt; an already committed
credit is never replayed into the new store. Missing original equipment therefore
does not require recreating its UUID just to recover unadmitted vessels.

Prices: dry 0; water exactly two filled buckets; lava ceil(N/20) filled buckets.
Forty cells retain/refund exactly two lava buckets. No empty buckets are issued.
The original whole native filled vessels remain in private escrow and return
with their exact codec/components. JSON/type/count reconstruction is never a
refund source.

`NativeStoreCustody` gains a separate moat receipt domain, preserving the service
delivery default. Source incarnation, private native payload, checked source
debit and private refund admission reuse the checked protocol. Live setItem or
unchecked world saves are not barriers. A separate initialized checked NBT WAL
owns monotonic moat operation IDs and references an independent native bucket
WAL. It commits all bucket references before initial extraction; restart never
starts another debit. Unstarted reservations retire; unknown orphan native
payloads fail closed. Interrupted partial payments cancel back to the original
source with no fill.

Native phases: payment → fill → paid → drain → refund → done; interrupted payment
uses cancel. Every source debit is proved before public fluid. Each world chunk
uses native-codec-decoded, independent block palettes in a detached serialization with ownership,
prior states and receipts. It requires checked region write/sync/directory-force/
readback equality before live publication. Failed proof exposes no new live
fluid. A loaded saved-stage receipt prevents re-admission; an absent receipt can
be restaged because no unproven fluid was exposed. Player pickup/edits after
admission do not erase the receipt or trigger a refill.

Native WorldChunk mutation observation revokes ownership even on same-state
write attempts, covering loaded A→B→A edits. FlowableFluid flow/scheduled-update and LavaFluid override
hooks keep managed flow inside active claimed cells while allowing player edits.
Drain restores captured prior native air only for still-owned matching fluid;
player blocks, foreign fluid and exterior fluid remain. Collector receipts
prevent repeat refunds after pickup. Checked terminal receipt reclamation retires
history; unloaded original participants wait without force-loading or locking
public stores.

These are candidate code contracts. Actual Mixin sites, deserialization, world
publication, flow and recovery require the native gate.

The manager identified a writable `PalettedContainer.copy()` resize-listener alias
in the earlier review head. `MoatPaletteCopy` now uses native codec encode/decode
to build an independent container/palette/storage/listener graph before any write.
There is no dependency on a pending route helper. New unit and actual server
regressions force 16→32 and 32→64 growth, fail native writes before/after IO,
and compare all 4,096 live cells, native palette data and ownership receipts.
These native regressions are authored and **NOT_RUN** pending admission.

Selective external file
rollback/corruption is not ordinary restart: missing/mismatched authority requires
coherent backup restoration, never guessed item creation/deletion.

## Bedrock missing primitive review

Pinned dependency: `@minecraft/server` **2.9.0**. Archive SHA-256:
`38ae341eec6b0547a32e1fd6786da10749dab3a487b254fb1b81fa7328360b45`.
Declaration SHA-256:
`21abb5fe1b5d8a74e83c50267aa5eae4574699458c63114ca8be7a6c396ab9d2`.
The tracked inspector validates the complete archive SHA-512 pin before reading
its declarations, without installing/executing the package:

```
python3 tools/workflow/inspect_moat_bedrock_api.py /path/to/server-2.9.0.tgz
```

Observed public contracts include synchronous `Container.moveItem():void`, dynamic
property setters/readback and `Structure.saveToWorld():void`. These declarations
do not establish checked source mutation+receipt or private collector-credit
write/sync/read semantics. The stable event surface does not document a universal
mutation-generation/flow callback covering command/script/native-flow ABA. A
native storage item containing the original vessels is a custody building block,
not automatically world-authority evidence. Native ordinary save/reload and
interaction observations must establish the supported coupling; return types or
property readback alone do not settle those semantics.

`tests/moat-barriers.test.js` supplies three executable counterexamples to these
API-only shortcuts under explicitly assumed observations/backup selection:

1. Live refund and receipt/property readback succeed. An independent player/hopper
   recipient saves the original two exact vessels. Older collector/journal files
   restore absent receipt/refund-pending state. Replaying credit leaves four exact
   filled vessels, with zero empty vessels involved.
2. Native source→escrow movement/readback succeed; world/paid-state save, but source
   and escrow restore older independent saves. Two original source buckets and an
   uncharged public fill survive together.
3. Untouched owned water and script/command water→air→same-water ABA have identical
   polling/property/player-event observations. Equality-only clearing treats both
   alike although foreign water must be preserved.

These are **conditional backup-selection/observation models**, not supported
Bedrock crash-prefix evidence. Deliberately mixing saved participant versions does
not establish that the engine produces that combination in an ordinary save,
reload or crash. Absence of an explicit API acknowledgement also does not prove
that every native operation is nondurable. No globally atomic all-world-file cut
is required or claimed. Native ordinary save/reload and admitted crash probes
must establish actual ordering. The ABA model assumes the chosen observers see
no external writes; the expanded native probe measures actual declared events,
keeps subscribers for delayed delivery, and samples concrete cells. Neither the
models nor declarations alone certify complete native fluid ownership. Root must
review the narrower ownership/capability boundary; no platform cut is proposed.

`tests/bedrock/moat-native-probe.js` is an opt-in disposable-world
probe for command/setPermutation ABA, player bucket interaction before/after and
inventory changes, placement/break/explosion/piston observations, sampled native
flow/liner/mixing and ordinary checkpoint save/reload. It restores its automatic
ABA cell and never publishes scratch capacity items. Native event/capacity/reload
probes remain **NOT_RUN** until manager admission. No arbitrary backup mixing is
part of the proposed native experiment.

Contracts still needing native capability evidence or verified support:

- checked source inventory mutation+receipt durable acknowledgement;
- private native refund+receipt commitment before players/hoppers see it;
- complete mutation generations/callbacks covering commands, scripts and flow;
- pre-mutation containment hooks for all managed source/flow cells.

| Native observation | Available in pinned 2.9.0 | Limit / admitted probe |
| --- | --- | --- |
| Player bucket interaction before | Clicked block/face, item, player, cancel | Measure actual clicked versus fluid cell; not every block write |
| Player interaction after | Before/after item, clicked block/face | Measure full/empty bucket and same-water replacement paths |
| Player inventory change | Before/after native item, slot/type | Not an inventory/world persistence acknowledgement |
| Player break/place | Broken permutation and break items; placed block | Command/script/native-flow coverage not established |
| Explosion | Impacted blocks, before cancel/update | Explosion-specific, not a general mutation generation |
| Piston | Activation, attached block locations | Observe displaced fluid in selected cells; not universal flow ownership |
| Fluid container component | Container fill/type and color methods | Does not declare vanilla flowing-water/lava lifecycle callbacks |
| Native item/container | Exact clone; native move; weight/rules/item inventory | Measure each filled vessel's actual capacity; then ordinary save/reload |

The exact pinned field/method matrix is tracked in
`ISSUE_26_BEDROCK_API_MATRIX.json`, generated by the pinned-archive inspector.
`ItemStack.clone` documents exact native copying; `Container.moveItem`, native
item inventories, observed item weight/maxAmount, and container rules are usable
custody building blocks. The new capacity fixture tests one shared scratch
storage item against one independent scratch storage item per actual filled
vessel. It reads actual native weight/allowed/banned rules and catches native
rejections; it never assumes that two unstackable filled buckets fit one bundle.
The fixture adds exact native clones to unpublished scratch items only and leaves
original supplies untouched. JSON observations are diagnostics, never a refund
payload. Actual bundle capacity/opaque metadata custody persistence is NOT_RUN;
even a successful per-vessel capacity result would not prove world authority.

Bedrock keeps accurate cost/problem previews and uncredited legacy claims; no
unsafe paid path, dry-only completion or permanent-lock substitute is enabled.
Full parity and issue closure remain open.

## Source-first test plan and evidence

Canonical inventory is the union with current main, retaining main's serial
runner and both moat mock modules. Focused mock checks passed under bounded Node
execution. Pinned API inspection passed. A direct focused javac attempt **FAILED**:
its ad hoc classpath lacked Mixin/Graal and Loom access widening. It peaked at
**309728 KiB RSS (~302 MiB)**, above the authorized 256 MiB bound despite JVM caps.
Native compilation was stopped and will not be retried before manager admission.
This is not a compile pass. Exact logs/hashes/source are in the local handoff.

Authored native coverage adds claim/price/version round trips; checked outer-WAL
issuance and corrupt/missing authority preservation; actual forty-cell lava
admission with two named/custom-component vessels; independently serialized
source/world/collector/third-recipient chunks; native flow at a broken lining;
player ABA/block and exterior-fluid preservation; multiplayer single-payment
admission, dead-builder/broken-store recovery to an explicit replacement native
store; repeat refunds and cleanup;
every world proof IO fault before/after write/sync/directory/read; detached native
chunk reconstruction and saved/absent receipt prefixes; interrupted payments
with old/new independent source prefixes and exact original-vessel cancellation.

Native compile/unit/server cases are **NOT_PASSED / pending slot**. Fresh reports
must contain the new named cases; stale XML does not qualify. The ad hoc compile
is not a replacement for the native Gradle gate. After explicit manager grants,
freeze exact committed source using the tracked helper and approved tool bindings:

0. Manager-admitted `node tools/java/export.mjs` prepares ignored native source
   payloads in the exact frozen source. This is source generation, not a guide or
   release build, and has NOT_RUN during the authoring-only grant.
1. `npm test` (full canonical inventory).
2. `npm run check:source`.
3. `bash tools/java/gradle.sh compileJava compileTestJava compileGametestJava test`.
4. Fresh isolated `bash tools/java/gradle.sh runGameTest`, including existing
   custody/clinic regressions and all moat cases. Native processResources may
   export the current payload; stale generators are not evidence.
5. Bedrock native crash/ABA/flow probes and root primitive review. API-model success
   cannot satisfy native platform acceptance.

No full npm/Gradle/server suite, guide/PDF generation, archive or release ran in
this followup. No large cache copies. Existing classes/declarations were read for
static inspection and the failed targeted compile. Generated guide/PDF/render/
package/release freshness remains deferred. Graphical Minecraft, Android, Xbox
and hosted CI have no passing claim. Free basic clinic, existing inventories and
unrelated recovery remain unchanged. No dependency on pending 214/228/229/230/231.

## Recovered continuation: isolated native observation tooling

The recovered rebase retains the independent native palette codec fix and expanded
Java regressions. Tracked `tools/bedrock` now supplies a private staged BDS runner,
console actor-independent stable probe pack, separately qualified GameTest actor
probe, native vessel capacity/checkpoint cases, and strict evidence protocol.
Eight offline tests cover fake-process cleanup/resource/error markers, private
preparation, paths/runtime inventory and whole-world mutation rejection. They
are harness tests, not Bedrock paid-backend or device evidence. See
[the admission plan](ISSUE_26_NATIVE_PROBE_PLAN.md).

Both-edition issue scope remains open: the Bedrock paid backend is still absent,
and Java native compile/unit/server gates still require separate manager admission.
No physical device is a prerequisite for those nonphysical gates. Exact original
vessel custody, no empty issuance, free dry/water2/lava ceil(cells/20), safe legacy
unpaid migration and protected owned-only draining remain required. The harness
provides real-engine observations needed to finish authority design; it does not
replace that implementation. Guide/PDF/release outputs remain deferred.

## Verified clone contract and next implementation slice

Actual0dc stable2.9 smoke passed on1.26.71.1, narrowly: named/lore/dynamic-property
water_bucket clone retained observed native fields, console event had no actor.
The production moat-vessels component now surveys exact filled vessels and
stages one opaque native clone into each independently empty native storage
item. It never debits source, emits empties, serializes a refund payload or
grants world authority. Preview carries actual filled-vessel counts; paid
Bedrock admission remains unfinished rather than being described as complete.
Native capacity and cross-chunk ordinary original-vessel reload stages exercise
the production helper/real Container.moveItem in manager-admitted disposable
worlds next. Prior-source API proof is explicitly scoped lineage, not a pass for
new code or minimum1.26.40. See ISSUE_26_NEXT_NATIVE_PROBES.json.

Java dryCommission's broad fluid scan could erase decorative water outside the
basin. It now validates the authored basin and transforms only its cells, with
no partial layout edits on invalid input. Unit MoatCommissionTest and server
moatDryCommissionPreservesNativeOrnamentalWaterAndBridge are authored, NOT_RUN
until Java native admission. Existing paid/flow/ABA/recovery native cases remain
required. No rendered guide/PDF/release artifacts generated.


## Current Bedrock construction and native authority work

New Bedrock jobs freeze moatControlsVersion1 and commission only the final
canonical basin cells dry. The shared blueprint generator is unchanged. Both
builder and initial/catch-up paths save that version before editing blocks.
Recovery treats absent old pending versions as0, regenerates the original wet
plan for terrain rollback and carries explicit0 through project projection on
retry. Completed new buildings retain a versioned commissioned-dry claim. The
three fortress designs have focused geometry/fixture preservation regressions.
This is independent source work, NOT a dry-only completion of issue26.

Private original-vessel movement/staging remain implemented but are not payment
or refund authority. Native metadata is never reconstructed from observations.
The original filling/refunding/native source-flow-world barriers still need an
actual supported implementation; do not replace them with simple live equality,
unchecked save calls, global platform cuts, a carrier receipt alone or locks.

The new `tools/bedrock/moat-capacity.json`, `moat-custody-reload.json` and
`moat-authority.json` use the MERGED generic runner and explicit hashed source
closure. Current native preparation now requires an exact-source manager
preparation admission BEFORE reading native inputs. Feature/restart additionally
require a qualified SAME-source smoke. They do not reuse f984/1f920/7484/1df
bindings or historical before-only cache inventories. Original source fixtures
and binary captured lines remain unchanged. `moat_evidence.py` only inspects old
hash-bound qualifications; it grants no new execution/preparation authority.

The custody observer keeps14 exact original vessels in physical per-vessel
shells, refuses wrong-world/extra/foreign/missing originals and performs the full
same-world ordinary restart/extraction assertions using shared closing guards.
The authority observer proposes ACTUAL stable2.9 observations for query-only
`save query` access, subscribed player/block/explosion/piston event coverage under
script/command ABA, and raw native water/lava flow after liner breaks in separate
1/20/21/40 basins. It neither sets save-hold nor represents query successCount as
a checked inventory/chunk/collector write barrier. A real supported player/GT
actor remains necessary for actual player actions; no guessed Beta/module API.

A grant is needed to resolve these native contracts before claiming a production
paid Bedrock backend. This is a specific evidence request, not an API impossibility
claim. Main's existing native item/carrier service patterns preserve items but
alone do not establish the independent source/world/collector barriers required
here. Java source is retained and still needs admitted native compile/unit/server
gates. Both editions' full issue scope remains open.
