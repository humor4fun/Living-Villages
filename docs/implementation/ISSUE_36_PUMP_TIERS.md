# Eight pump tiers

Both editions retain `living_villages:item_pump` as tier 1. Tiers 2–8 use
`living_villages:item_pump_tier2` through `living_villages:item_pump_tier8`.
Existing pump arrows, inventories, packet IDs and native payloads are preserved.
Pack UUIDs and versions are unchanged.

| Tier | Blocks per second | Body material | Exact input for one pump |
| --- | --- | --- | --- |
| 1 | 1 | Iron | One piston, two redstone, six iron ingots |
| 2 | 2 | Redstone | One tier 1 pump, four iron ingots, four redstone |
| 3 | 3 | Lapis | One tier 2 pump, eight iron blocks |
| 4 | 5 | Gold | One tier 3 pump, four gold ingots, four redstone |
| 5 | 6 | Emerald | One tier 4 pump, eight gold blocks |
| 6 | 8 | Diamond | One tier 5 pump, four diamonds, four redstone |
| 7 | 10 | Obsidian | One tier 6 pump, eight diamond blocks |
| 8 | 15 | Netherite | Four tier 7 pumps, arranged 2 × 2 |

Crafting consumes every listed prior pump. Body materials identify tiers; controls
also name the tier and speed. The gold arrow retains the same meaning on all tiers.
The authored illustrated guide includes recipes, arrangements and upgrade/recovery
instructions. Rendered guide/PDF verification remains deferred under the artifact
pause.

## Movement and custody

One native item remains the only transported payload. Injection cadence is still
one second and each controller holds at most one packet. Speed measures travel,
not total throughput including receipt waits, source returns and outlet admission.
There is no increased injection stack size.

Movement uses integer twentieths of a block. Each loaded game tick increments by
1/2/3/5/6/8/10/15 units, clamping at the pinned endpoint. This gives the requested
blocks per second at 20 game ticks per second, including fractional positions.
The gold tracer beside the pipe follows the actual carrier. It introduces no
second item, pickup or public inventory. Native tracking updates every tick.
Committed extraction/admission strokes last ceil(10/speed) ticks, minimum one;
route waits do not run a success animation. Reload does not replay a stroke.

The packet captures tier at extraction. Replacing the controller, pausing,
reloading, waiting on a broken/unloaded route or returning does not change that
item's speed. Old records without tier/distance fields use tier 1 and their saved
integer progress. The replacement controller must be at the original coordinates
with the saved facing. Its tier applies to the next injection. Prefer finishing
or returning custody before crafting/replacing the controller.

Bedrock steps every eligible pump each tick (bounded by the existing 64-pump
limit); quarry work remains on its five-tick schedule. Movement writes an intent
before teleport and resolves the same fractional target after interruption. Source
escrow/split/remainder return, compatible stack merging and uncertain admission
review retain the existing native inventory protocol. No elapsed/offline catch-up
is accumulated. Quarry recovery reservations still stop conflicting transport.

Java retains its native exact-payload WAL, projection leases, chunk receipts,
checked private admission and once-per-second flush. Tier and fractional progress
live in the WAL; old entity NBT also defaults to tier 1. A missing projection is
rehydrated from retained authority. Unsupported tier/distance types fail closed.
No new native debit/admission path is introduced. A crash may restore the last
committed travel position, without changing item custody.

## Validation and manager admission

Focused Node tests cover exact recipes and generated Java equivalents; measured
movement on all six axes for every tier; all 64 pumps receiving a tick; full and
unloaded routes; source escrow and ambiguous handoffs; fractional movement write
failures; reload and tier replacement; destination merging and return with opaque
metadata; tier-scaled mechanism poses; and authored guide instructions.

`PumpTiersTest` adds native unit timing/boundary cases. `PumpTierGameTests` registers
real-server recipe matching, ingredient omission/remainder checks, production
entity tick algorithm measurements, WAL/projection recovery, route waits, facing/tier
replacement, native component-compatible merging and return conservation. An additive
elapsed-world-tick fixture uses eight 64-block routes and only automatic production
block/entity scheduling. All 560 callbacks are registered at entry, before execution.
It waits for entity-ticking chunks and proved live transit, logs each tier's actual
world-time/position delta over 40 ticks, verifies a 20-tick standing route wait and
20 ticks of resumed travel without catch-up, then requests normal return and checks
exact named/component-bearing native items, live entity identity and source custody.
It never manually ticks machinery/carriers, advances positions or flushes receipts.
The existing synchronous custody fixture and its assertions remain unchanged. Existing
native safety assertions remain, with helpers advancing actual tick increments to
the cell/intent boundaries they inspect.

Native compile/unit/headless server execution and the full serial npm/source-only
checks require a fresh manager slot. `.build-cache/issue36` holds exact local
source/evidence bindings and new unrun frozen full plans. Source catalog generation
is included for the tracer geometry. Generated guide/PDF freshness, packaging,
release publication and physical Minecraft/Android/Xbox acceptance are deferred;
Node mock tests do not establish these results. No hosted result is claimed.


## Fresh native projection initialization repair

The admitted native run on `6f0778c` passed the automatic elapsed-world-tick case
but failed the original rich custody case on its first next-tier assertion: the
WAL correctly captured tier 8, while the freshly spawned projection still had its
tier 1 default until its first step. This was an initialization defect, without
observed wrong-speed travel. The later loops/returns in that failed case did not
execute; unit tests had not run. The separate old-head canonical npm run passed
2898 cases. None of these results transfers to a repair head.

Fresh injection now uses the existing exact-WAL hydration after its unchanged
write-ahead commit, native source debit and receipt, before spawning the new
private projection. Captured tier, progress, pinned route, phase and exact payload
are coherent at first exposure. Existing live-carrier lookup is unchanged; no
current-controller overwrite or generic lookup hydration masks interference.

An additive native fixture checks immediate fresh entity/WAL coherence before any
tick or flush for all eight tiers, exact named/opaque/lore components, entity NBT
without a second V2 payload owner, controller tier/facing replacement, retained
capture through projection reload, next-tier injection and native return/item
conservation. The original failing assertion, its step counts and all earlier
elapsed/custody/metadata/recovery assertions remain unchanged. Fresh native
execution requires manager admission; source guards alone are not native proof.
