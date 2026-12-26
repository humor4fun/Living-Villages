# Supplied Bath Attendant recovery — issue 66

Both adapters implement requested player recovery, separate from free basic clinic
treatment. No role/appearance IDs, pack UUIDs, building cells or old layout versions
change. The broader bathhouse building expansion (#135) remains planned and unverified;
only the requested recovery described here is implemented. Both the Bathhouse and
Bath Attendant guide profiles refer to the same canonical role-owned recovery
service. The building hosts it without creating a duplicate service or changing
staff ownership.

## Player contract

* An injured living Survival/Adventure guest enters a **single shallow source-water
  cell** directly beside and **one block below** the assigned Bath Attendant's dry workplace standing cell.
  The raised changing floor forms the retaining rim at water level, so ordinary
  fluid ticks cannot flood the dry standing cell. A same-level air-only changing
  cell is refused. Both cells need air headroom and a full stone/cobblestone/smooth-stone/stone-brick/
  brick/sandstone/deepslate-tile/plank floor. Other floors are conservatively refused.
* The standing cell is the changing space; its existing assigned cauldron, barrel
  or crafting table is the changing fixture. Restore that actual fixture; a nearby
  unrelated workstation does not substitute. The guest enters and exits normally;
  neither adapter teleports guests or attendants, builds plumbing, or edits layouts.
* A friendly, living, housed, assigned Bath Attendant must remain within three blocks
  of the changing cell and four blocks of the guest. The assigned home bed and
  completed bathhouse fixture must remain loaded and intact. Paused workers cannot
  provide sessions. Bedrock checks both saved bed cells. Java checks the matching native bed foot/head pair.
* Carry **one plain water bucket** and **plain white wool** in separate native guest
  inventory slots. White wool is the explicit reusable towel item. Obtain it from
  sheep, the vanilla four-string recipe, or current wool trades. No Tailor processing
  is required or implemented. Personal/named/special supplies are refused and kept.
* In Bedrock, sneak-interact with the attendant, then choose **Request bath**. In
  Java, sneak-interact holding a water bucket. Remain in the same shallow cell for
  **200 consecutive loaded ticks (10 seconds)**, injured and alive. Source water
  must stay shallow and clear. Lava, fire, magma, cactus, berries, wither roses,
  powder snow, portals and cobwebs in the surrounding 3 × 3 × 4 safety volume stop use.
* Completion spends the carried bucket's water and returns **one empty bucket** in
  that exact slot. The allocation covers bathing **and rinsing the same wool towel**;
  wool is not consumed, dyed or replaced. There is no dirty-towel conversion or
  automatic laundry producer. Towel reuse is allowed because rinsing is part of each
  supplied attended session, rather than a separate fictional service.
* Restore **up to four health points (two hearts)**, capped at native maximum health,
  with no delayed regeneration or status-effect removal. Each guest has a separate
  **6,000-tick (five-minute)** cooldown shared across all attendants. Clinic health,
  its four-heart benefit, 30-second cooldown and zero-cost treatment remain separate.
* Missing water shows a **refill request**; fill a real bucket normally. Missing wool
  shows a **laundry request** to supply a plain reusable white-wool towel. Completion
  reports the rinsed retained towel and refill request for the returned empty bucket.
  Trade credits do not satisfy either input. Public stores remain freely accessible.

## Ownership and interruption

Reservations are per guest, attendant, physical water cell and changing cell. One
guest owns its reserved inventory slots, so two sessions cannot use the same towel
allocation. Validate loaded staff/site/health/mode and the original supply slots on
every tick and again at completion. Moving/changing supplies, leaving the cell,
unsafe fluid changes, missing equipment, death, departure, unload, or a tick gap
cancel the session. Pre-completion cancellation changes no items or blocks: unused
supplies remain with the guest without any refund manufacture. Bedrock's death and
leave hooks release reservations; Java's death hook and per-world live checks do so.
Use Bedrock's **Cancel my bath**, or Java empty-hand sneak interaction, to cancel.

Active sessions are intentionally process-local and never resume after script/world
restart. There is no item before-image in JSON and no recovery code that reconstructs
native goods. Existing service/native custody and construction journals stay intact.

At completion, retire the live session and record the cooldown/non-replay fence
before any water debit or health write. Bedrock uses native player dynamic properties
(`bath_until`, `bath_receipt`); Java uses an additive `bathReceipts` settlement field
with a checked compressed-NBT file write, readback and file/directory force. Java
limits active reservations to 128 and retains up to 256 current guest fences and prunes expired ones when committing.
Receipts record location, time, state and actual healed amount, never native items.
Neither runtime automatically retries an uncertain commit. Interruption **during**
completion can therefore forfeit recovery and retain the cooldown. Water already
poured is spent; unused water and the original towel remain where native storage
saved them. Preserve matching world/player backups when repairing a storage fault.
Bedrock does not expose Java's checked filesystem barrier; mock results cannot prove
native autosave/crash ordering. This at-most-once policy avoids claiming atomic
cross-property/inventory/health persistence or guaranteed healing after a crash.

Supply-tree operational status means a currently supplied, live active session;
stock counts or a decorative pool alone do not promise available recovery. Expanded
Tailor and automatic laundry/refill services remain planned.

## Evidence and pending acceptance

`tests/bathhouse.test.js` calls the actual Bedrock adapter, uses existing layout
workplaces/housing and the native-inventory boundary fixture, and tests duration,
clamping, cooldown/reuse, competing requests, water/towel shortages, keepsakes,
hazards, fluid changes, death/unload, restarts and failed completion boundaries.
`BathhouseServiceTest` tests real native item component eligibility without stripping
metadata. Registered `BathhouseGameTests` calls production native request/tick,
checks actual physical stock/health, old station snapshots, interference and saved
state. These native tests are authored, **not executed** until root grants N1/data.
No physical checks are replaced by synthetic success receipts.

Primary API reference for the pinned Java version:
[ServerPlayerEntity](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/server/network/ServerPlayerEntity.html)
and [TestContext](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/test/TestContext.html).
Java server tests do not establish real client interaction, crash, chunk-unload or
device acceptance. Bedrock native server interruption/autosave tests, Java native
compile/unit/GameTests and real restart/unload tests, Minecraft, Android and Xbox
playtests remain separately pending. Full npm/source checks need an ordinary root
slot. No guide rendering/PDF/package/release/version bump is run during the pause.

## Shared guide mapper provenance

Root explicitly approved porting only `guidebook/supply.mjs` from Tailor PR #296,
commit `72a985b7d49fd4d5219ea6c86ed5d63a98add017`. Its SHA-256 remains exactly
`74f97a951218fe75a24971a79fa0b9b753250dd75e400615a5a7e5b1a12aee6c`. No Tailor
feature, runtime or test source is imported. The helper is included in this branch as a small shared-source port, not a runtime
or feature dependency on the unmerged Tailor PR. The current requested order
integrates Bath Attendant first; its own and current-main candidate tests must
validate this helper independently. Later Tailor integration must retain the same
explicit host/owner checks. Fresh preflights bind this branch's complete source,
without borrowing a passing result or executable helper from Tailor. The Bath graph skips its obsolete
generic planned recovery placeholder, retains the tracked #135 expansion plan,
and links the existing role-owned recovery service through an explicit building
host edge and catalog reference. Separate laundry processing and automatic water
refill remain unavailable. Old failed runs and old-head seals are historical
evidence and must not be reused as approval for this repair.
