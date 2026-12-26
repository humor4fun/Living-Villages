# Household pantry requests (#86)

Source implementation extends existing housing, public stock rules and native
Storekeeper equipment. It adds no building geometry, release version, UUID,
appearance migration, starting loot or ambient food consumption. Existing homes,
workplaces, field/Baker/service recovery and free clinic care keep their contracts.
This branch is a draft: native compile/unit/server/BDS execution, complete source
checks and device acceptance require separate master admission and remain unrun.

## Player controls

Bedrock: Mayor → Household pantries / food orders → Assign → housed resident →
sneak/interact with the approved single chest/barrel within 32 blocks of that
household's building. Existing communal, work and pantry stores cannot be claimed.
Choose Set food target for a listed food. At most sixteen food types share the
single pantry’s 27 native stack slots. New/increased targets must fit that combined
slot budget, using native food stack limits (at most 64 per haul). A single ordinary
bread target can reach 1728. Existing saved numeric targets 0–3456 remain readable
and may be lowered or removed without clamping food or pending custody; zero
removes one target. Explicitly link communal food sources
in the Mayor's existing controls. No arbitrary nearby chest is a source.

Java: `/livingvillages pantries` lists IDs, live counts, targets, shortages,
reservations/cargo and reasons. Look at an approved single chest/barrel within six
blocks and run `/livingvillages pantryassign <resident-number>`. Use
`/livingvillages pantrytarget <pantry-id> "minecraft:bread" 16`. The pantry must
be within 32 blocks of the household bed. `pantryretire` clears targets and requests
real surplus returns; `pantryrelease` releases only retired drained/destroyed
assignments after pending custody finishes and the original chunk is loaded.
Bedrock offers the corresponding retirement/release controls.

Household identity combines the existing saved building/layout key and its origin;
original occupant UUIDs/entity IDs bind the household to that building. No saved
home or entity is rewritten to introduce a pantry. Residents sharing that home
share its pantry. When no original occupant remains in that home, old targets
clear and the old assignment retires. A replacement household needs explicit
assignment. Larger housing layouts use their existing home/building identity;
this feature does not invent apartment subfamily ownership.

Food includes bread, apples, carrots, potatoes, beetroot, melon slices, berries,
cooked meat/fish, dried kelp, cookies and pumpkin pie. Seeds, equipment and the
Storekeeper's wider raw-material category are excluded. Nothing eats this food
on a timer. No restaurant/meal service is represented as implemented by #86.

A living housed Storekeeper needs its intact assigned granary/storehouse station,
native carried inventory, loaded endpoints, a clear adjacent standing position and
a walkable route. Hauling does not consume a tool. Public stock targets keep their
existing maximum reserve. Actual native whole stacks must fit the approved pantry
target and an empty output slot; oversized input stays put with a request to split
it. Surplus returns only whole original stacks that fit the actual excess. The
planner scans past a protected 64-stack to return an available 6-stack when the
pantry has 70 and target 64. It revalidates before pickup. If no whole stack fits,
excess remains in the pantry with a retained-surplus reason; it never exports
approved target stock to manufacture a refill shortage. Partial native transfers
are not implemented. There is no
abstract purchasing, no output minting and no refund after player collection.

## Lifecycle and custody

Bedrock `household-pantry.js` owns independent versioned dynamic-property records,
source-slot reservations and pickup/carried/delivery intents. Its narrow workforce
hook precedes ordinary Storekeeper sorting and retains paid cargo duty across rest
periods. Native `Container.moveItem` transfers source → actual staff pack → actual
pantry. No native item is encoded to JSON or reconstructed from type/count. Item ID
and count in the request are observations, never item authority. Other household
planners and ordinary Storekeeper sorting respect outstanding source slots.
Player source edits invalidate unpaid reservations. Carried edits are preserved and
pause for explicit inspection. An emptied carried slot is never refunded/replayed.
Throwing native calls leave inspection/recovery anchored to the actual native pack.

Bedrock does not expose a persisted block-entity UUID or a checked disk-save barrier
through these APIs. Runtime container invalidation and break/explosion observations
retire destroyed assignments, but a saved coordinate alone cannot prove that a
compatible chest was not replaced while scripts were offline. Therefore after
script/world reload the saved pantry must be explicitly reapproved in its controls,
then sneak/interacted with at the exact saved location. IDs and targets are retained;
paid cargo waits. No new pantry extraction or delivery silently claims a replacement
container. Retired/destroyed endpoints still clear obsolete requests and real paid
cargo can return to approved communal storage. Reapproval is an edition-specific
control, not proof of crash-atomic multi-participant persistence. That property
requires actual admitted BDS save/interruption evidence; mocks do not establish it.

Java `HouseholdPantries` owns controls and live planning. `PantryCustody` implements
two checked `NativeCustody` legs using the existing issued service WAL. Source and
admission physical slots retain native store incarnation UUIDs. Source extraction
and its native chunk receipt precede ownership; full native NBT, including opaque
components, is round-trip validated. A pickup admits into an empty slot of the
actual Storekeeper pack using a detached complete native entity-region image;
`RouteEntityIO` writes/syncs/directory-forces/reads that image before any food becomes
public. Pack receipts use a separate persisted namespace; route/faction receipts are
not reinterpreted. The drop leg extracts the actual carried stack, proves its native
entity receipt, then uses the existing private-before-proof store writer. Existing
items elsewhere in the pack/entity/chunk image remain intact.

The pickup WAL carries pantry/home/staff/source/destination bindings and the original
player-approved pantry configuration independently of town JSON. A missing/stale
town projection recovers that stable assignment as retired, clears obsolete targets
and returns the actual paid cargo; no item payload is reconstructed from JSON. Terminal pickup custody stays retained until a checked drop completes,
or actual player collection is proved in the native entity image. Changed targets,
homes and destroyed pantry incarnations redirect paid carried food to an approved
communal return. A changed target during an unadmitted drop returns that paid stack
to its original pack for replanning; a previously admitted output becomes a new real
surplus request, never a refund. Admissions revalidate housed/equipped staff and
actual endpoint attendance. Full/unloaded/blocked destinations retain the original
pack or private WAL payload. Unknown/unloaded staff and temporary health-zero still pause normal admissions.
Confirmed `KILLED`/`DISCARDED` removal follows the separate checked recovery below;
no replacement staff or food is fabricated.

Pantry fields are immutable across custody transitions. Only an exact one-way
terminal pickup settlement may change the `settled` bit. Receipt cleanup proves
all affected chunk/entity removals before retiring issued authority and never moves
food. Retained custody/history capacity remains bounded; archive completed service
history and load original receipt participants to renew capacity. Unknown/unloaded staff or a storage-proof failure is an actionable recovery hold, not a native pass.

## Permanent staff removal and navigation repair (PR256 P1/P2)

`PantryRecovery` observes actual native entity unload/load events. Only a removed
entity whose native reason is `KILLED` or `DISCARDED` grants permanent-removal
authority. Missing UUID lookup, `UNLOADED_TO_CHUNK`, dimension change and health
zero do not grant it. The original issued WAL records immutable removal evidence,
actual pack receipt/cargo observations, and an append-only list of every pantry
entity-IO chunk before writes. A parent pickup delegates a still-active drop's
pack slot, so two journals cannot salvage the same physical stack.

Recovery proves complete native entity-region images without that actor in all
known receipt/IO chunks, using the existing write/sync/directory-force/full-readback
boundaries. A registered/reloaded original actor blocks alternate output. Actual
saved pack images loaded before removal proof become physical owners; bounded
append-only load/removal observations preserve their later receipts instead of
reusing the pre-restart observation. A recipient's existing credit is completed,
not refunded. An unpublished physical admission afterimage is checked absent
before rerouting. An unspent input remains its original owner's responsibility.

Only the original owed native payload (or actual captured removed-pack cargo)
can enter recovery. Its original source incarnation is preferred; an explicitly
linked communal store is an allowed alternative when accessible and empty. That
new physical address is pinned in the same WAL before private-before-proof native
admission, with a distinct `/pantry-return` receipt. Full/unloaded/blocked return
storage waits without consuming food. After durable return or already-published
ownership, terminal receipt cleanup no longer needs a nonexistent actor. Ordinary
hauling retains living/housed/station/site and pause checks; this is a paid-payload
recovery path, not a global staff-readiness bypass.

Bedrock has no private item payload in request JSON: actual native containers,
carried inventory or recipient/drop entities are the only owners. `entityDie`
clears the obsolete haul intent without recreating anything. A generic removal or
invalid lookup is not treated as death. A player may retire the assignment,
inspect its native stores/pack/drops and explicitly release only an unavailable
staff intent, with no item moves or refund. Later reloading that actual pack does
not replay a cleared request. Actual Bedrock death/drop semantics remain subject
to separately admitted BDS qualification; the mock fixture does not prove them.

The prior Java pantry approach radius was 1.8 blocks but the general worker helper
stopped within 3.5. Pantry walking now starts/stops native navigation with the same
1.8-block arrival boundary; other professions keep their existing navigation.
Explicit pantry work can dispatch in an already entity-ticking loaded chunk without
requiring a nearby player; it never loads a chunk, and all ordinary staging,
faction-custody, housing, station, pause and endpoint checks remain in force.

New native regression sources retain the old temporary health-zero pause and
isolated adapter tests. They add real death/removal before pack/store admission,
every before/after entity/store admission IO prefix, full-source alternate returns,
actual saved entity/chunk reads, external pickup, fresh WAL and multiple recovery,
actual unload/reload, and a saved-prefix-reloaded recipient with no refund. A
separate bounded acceptance configures catalog housing/station data and observes
normal registered world ticks/navigation: it never teleports to journey endpoints
or manually steps/pumps the journey. A blocked pantry remains empty while the real
pack retains food, then clearing the obstruction lets the same actor deliver.
All of these native tests are authored and discovered, **not run**, under the
current focused-only grant.

The master's source-only preflight76348/source-qualified packet passed only old
head `1f859662bf16ff7790bb6a8531049fe5952e3662` on base `a2293a3`. That historical
source-only result is not semantic, npm or Native approval and does not transfer
to the repaired head or newly adopted main `6d829a7`.

## Source verification and remaining admission

Focused Node coverage exercises production pantry/workforce/Mayor hooks, two
households sharing one real source, source reservations/reload, actual carried mock
inventory, target limits, full/unloaded/blocked/destroyed endpoints, rehousing,
lowered targets, public reserves, player edits, repeated recoveries, staff loss and
Bedrock explicit reapproval. Related Storekeeper, service-order, supply and authored
guide tests are separate focused commands recorded in the primary ignored handoff.
These use mock engines; they do not establish native metadata/save semantics.

`HouseholdPantriesTest` authors native item/count, legacy building identity, strict
food bounds, immutable custody and fresh-WAL transition unit tests.
`HouseholdPantryGameTests` is added to the existing complete Fabric registration
list and authors production planner/adapter cases for shared-source contention,
walking/real carried delivery, exact native NBT metadata, full/unloaded/blocked and
replaced endpoints, target lowering, rehousing, player edits, staff loss and every
entity-admission IO boundary before/after. Native chunk images and independent WAL
instances are read back; those tests are authored, not executed evidence.

`tests/bedrock/pantry-probe.js` is an opt-in disposable-world actual BDS probe of
physical staff inventory, walking, two households, named/lore/adventure metadata,
food targets and real surplus. It is never imported by production. A manager must
qualify a test pack that preserves its repository-relative production import closure,
bind server/API/manifest hashes and admit the server first. Trigger only in a fresh
scratch world with loaded fixture chunks and daylight:

```
scriptevent lvtest:issue86_pantry {"scratchWorld":"issue86-disposable","runId":"MASTER-FRESH-ID","x":32,"y":80,"z":32}
```

Record raw `ISSUE86_PANTRY_NATIVE` lines and their hashes. The probe stops at 1100
ticks (under 60 seconds at 20 TPS); the external admitted plan must also bound wall
time and preserve failed evidence. This probe alone does not cover process-crash,
independent saves, full/unloaded recovery, UUIDs on stackable Bedrock food, or device
acceptance. Separate admitted interruption/native qualification remains required.
A fresh world avoids overwriting player terrain; no production manifest is relaxed.

Proposed own gates after qualified manifests and slot admission: ordinary `npm test`,
`npm run check:source`, affected Java 21 `compileJava`, `compileTestJava`,
`compileGametestJava`, `test`, `runGameTest` and source-derived required-case report
verification. Freeze exact source/base/dependencies/tools/runtime closure before
those commands. No geometry changed; do not run catalog generation for geometry.
Java's normal resource-export dependency may regenerate its ignored native catalog
as part of the admitted native plan. Do not use release/assemble/package tasks.
A separate exact combined candidate gate is still required before merge.

Authored illustrated instructions reuse the existing Storekeeper/granary artwork in
`guidebook/content.mjs`, cottage notes and Java command reference. Mechanic/control
strings are manually reviewed and checked by focused guide tests. Guide/PDF
rendering, generated freshness, packaging and publication remain deferred by policy.
No local/native/device/hosted result is interchangeable with another platform.

Primary APIs reviewed for boundary design:

- [Bedrock Container.moveItem](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/container?view=minecraft-bedrock-stable#moveitem)
- [Bedrock ItemStack.setDynamicProperty](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/itemstack?view=minecraft-bedrock-stable#setdynamicproperty)
- [Yarn 1.21.1 build 3 ItemStack native components/NBT](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/item/ItemStack.html)

Online stable documentation is API evidence, not a hash-qualified installed 2.9.0
runtime or a passing engine probe. Exact native toolchain/manifests and uncertain
vanilla persistence/body behavior must be verified in the newly admitted plan.

## Target-floor and capacity source repair

The later root source-repair grant corrects the earlier whole-stack undershoot
policy. Both planners retain the approved target, and unpaid surplus pickup checks
the live target/total again before debit. Bedrock clears a stale reservation; Java
checks after native WAL issuance immediately before the real store debit. Already
paid native custody retains its original receipt authority; no item payload,
identity or legacy record is reconstructed or reset.

New target increases use the combined 27-slot budget and established native stack
limit APIs. This is a necessary nominal capacity check, not a claim that player
contents or differently componented stacks can always fit. Runtime full/unloaded
pauses remain. Old oversized targets are not clamped or rejected on save load;
reductions/removals remain possible even while their aggregate is still too large.

Focused Node evidence and newly authored Java cases must be reported separately.
No old ordinary pass transfers to this changed source. Native compilation/server,
Bedrock engine/device and the exact combined gates remain pending admission.

Native removed-staff recovery gives the existing one-record reconciliation budget to
an eligible child drop before its waiting parent pickup. A parent with a pending
recorded delegate remains untouched and retains its original custody guard. This
prevents terminal journal history from repeatedly spending the budget on a parent
that cannot progress; it does not authorize another food owner or a duplicate
refund. Native prefix/death tests keep their existing completion bounds.

Paid native recovery rotates independently of retained terminal history. Seven
recovery turns alternate with one maintenance turn while both have work; when
only maintenance remains it uses every turn. A waiting parent never outranks its
pending child. Unknown/unloaded evidence still pauses, and no ownership guard or
new-food admission bound is relaxed.
