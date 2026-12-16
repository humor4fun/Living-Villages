# Issue 26 — native moat controls candidate

PR236 remains **draft, incomplete and not merge ready**. This followup rebases on
`bb1388cadd10af32934203cb68bf1bff5c0a1bff`. The authoring hold is released; full
npm, Gradle and server checks still need an explicit manager slot. Full Bedrock
behavior lacks required exposed engine contracts, with reproducible witnesses
below. Java code is authored; native compilation/server acceptance is **not passed**.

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
uses copied native block palettes in a detached serialization with ownership,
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
publication, flow and recovery require the native gate. Selective external file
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
property setters/readback and `Structure.saveToWorld():void`. None supplies a
checked source mutation+receipt commit or private collector credit+receipt
write/sync/read before public item access. No universal mutation generation/flow
callback covers script/command/native-flow ABA. Saving a structure alone cannot
atomically debit a separately saved source inventory. Same-tick movement and
property readback do not prove independent inventory/world persistence order.

`tests/moat-barriers.test.js` supplies three executable counterexamples to these
API-only shortcuts:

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

These are **API-contract/independent-save model counterexamples**, not observed
Bedrock disk/device traces. The exposed contract cannot exclude those save orders
or provide the missing observations; this does not prove hidden engine internals.
Root must review this primitive boundary instead of treating mocks as native
certification. `tests/bedrock/moat-native-probe.js` is an opt-in disposable-world
command-ABA probe, restoring the original empty cell. It is not shipped/imported
and is **NOT_RUN in a native engine**. Actual disk-crash probes need Bedrock access.

Missing contracts requiring engine support or a separately verified extension:

- checked source inventory mutation+receipt durable acknowledgement;
- private native refund+receipt commitment before players/hoppers see it;
- complete mutation generations/callbacks covering commands, scripts and flow;
- pre-mutation containment hooks for all managed source/flow cells.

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
