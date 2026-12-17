# Issue 30 physical ownership and message protocol

PR237 remains draft pending the required full/native gates and Bedrock native
interruption/reload evidence. The manager's architecture review of `a52d394`
corrected the notification interpretation: original issue 30 says **show the
in-world victory message once**, not exactly-once delivery of transient chat.
No engine/client extension is a prerequisite inferred by this implementation.

## One automatic keyed inscription

The achievement identity is the settlement ID. The actual monument carries one
`Permanent victory!` inscription and owner; it is automatically visible in-world
when that monument completes. Reconciliation updates that same object/entry and
never appends repeated chat messages. The player's settlement status also exposes
the stable victory record. Manual reads do not constitute another automatic
message. Environmental defeats retain an unclaimed record until an explicit nearby
player claim; the saved first claimant cannot be displaced by another player.

Java stores inscription/owner/full identity in `HostileMarkerBlockEntity`, rendered
on the monument itself by `HostileMarkerRenderer`. The client packet contains only
the visible inscription flag/text, never inventory payloads or private custody
records. The text is shown after checked physical proof and automatically restored
on reconciliation if a prior process stopped before the shown flag persisted.

Bedrock uses one dedicated persistent `living_villages:hostile_marker` actor as the
**whole physical marker/monument**, with native collision/model and nameplate.
Its dynamic identity record includes kind, full settlement/site/award ID, position,
owner and inscription. Native actor properties contain presentation/retirement.
Type plus a seven-bit block slot is no longer used as ownership evidence. Old
block lookalikes, foreign blocks and another settlement's actor are not adopted.
A save failure before publication leaves a reservation; a later foreign block
causes selection of another safe cell, never replacement/adoption of the foreign
object. A returned actor UUID is checkpointed before metadata, tags, roles or presentation
can fail. Initialization retries use that same UUID even after movement or delayed
loading. Reconciliation repairs incomplete presentation from its full native
identity; it never replaces a known actor because a query omits it.

Bedrock sites are dismantled by striking their labeled purple actor. Its native
retirement event hides the body, disables collision and retains the native actor
as a receipt/tombstone. A dismantled trophy likewise retains that identity with
its body/label hidden. Neither edition drops a collectible trophy item. No
inventory collector or JSON-reconstructed item is claimed or needed for this
physical, zero-loot monument design. Java sites remain marked blocks that players
mine. Both editions stop replacements after all sites are destroyed.

## Java checked native sequence

1. Reserve full reward ID/owner/position in a checked settlement save. Protect the
   reserved footprint before its native block/receipt exists. Only the helper's
   narrow internal placement bypasses its own guard; faction custody checks stay
   active.
2. Validate loaded clear feet/head/support, all completed/pending building
   footprints (`SettlementRuntime.protectedAt`), machine reservations, native
   equipment/block entities and faction custody reservations. Never clear foreign
   blocks or inventories to place either a site or reward.
3. Place the native block plus full marker block-entity identity. Co-save a
   structured chunk receipt: version, key, dimension, position, generation,
   owner, inscription, expected physical block and issued/retired phase.
4. Request native chunk save, wait for `StorageIoWorker.completeAll(true)`, then
   read/force independent region bytes with `GraveDisk`. First issuance verifies
   the actual packed block palette at the exact coordinate and the matching native
   block entity's ID, generation, dimension, owner and inscription. A live getter,
   boolean receipt or own journal flag alone never authorizes completion.
5. Enable the same keyed inscription after proof and checkpoint the terminal town
   transition. On retry/read/reload the same inscription is materialized again,
   rather than creating another message or monument.
6. Actual native block replacement records retirement in that same chunk after
   the replacement succeeds. The structured historical receipt is retained and
   never pruned by faction custody collection. Destructive removal after physical
   proof but before town advancement therefore does not mint another monument.
   Provisional removal/explosion/mutation is refused until independent proof;
   storage repair and retries resume it without a sticky failure latch.

Foreman/resident spawning separately reserves UUIDs before native creation,
stages immobile actors, waits for native entity IO and independent region proof
of UUID/settlement/faction/role/anchor, then retires the reservation. Only observed
deaths remove saved founders/residents/workers/foreman. Missing loaded lookups
never count an unloaded survivor as dead. Camp supplies, private packs, existing
custody/duty/provenance protections and free basic clinic care are unchanged.

## What the evidence does and does not establish

The former B1/B2 fixtures independently selected old/new property/chunk images;
B1 moved a mock Block into an invented collector despite empty native loot tables.
They were algorithm models, **not observed Bedrock crash traces**. They have been
replaced with engine-representable retention, dismantling, incomplete publication,
foreign lookalike interference, unloaded terrain and inscription regressions.
The live reservation-write-failure/foreign-lookalike bug is directly covered.

Bedrock publication now records an operation and explicit creation stage. A
positively unissued reservation may attempt creation; the actual returned UUID is
captured and checkpointed before fallible initialization. Known UUID lookup takes
precedence over dimension queries. Twenty or twenty-five loaded samples without
that actor do not authorize replacement, completion, site destruction or defeat.
A returning actor resumes its own publication. Site destruction requires actual
owned native retirement, or cancellation of a positively unissued reservation
before creation. A final resident death cannot turn an unqueryable intact site
into a tombstone.

Tag, property, role and captured-ID checkpoint failures retain the same worker
UUID for automatic initialization retry. An uncertain ID-less index can recover
from the native actor's full town/operation receipt. A positively unattempted
worker reservation can cancel when every site has actually retired. Recovery
status exposes the retained identity and recorded location in settlement status.

Native persistence ordering remains **unverified**. A hard interruption after
creation but before either the returned UUID checkpoint or native operation
receipt persists is a narrow unresolved publication window. A throwing creation
call with no returned identity also retains its attempted intent, rather than
assuming no actor exists. The implementation does not infer safe reissuance from
query absence or advertise waiting in that state as completed recovery. Actual
target interruption/load evidence and any resulting recovery repair remain
required. The positive-receipt tests model representable state-machine prefixes;
they are not observed Bedrock crash traces or a universal backup-atomicity claim.

The focused javac check is `-proc:none` against pinned cached jars/current source
closure. It proves Java type/signature compatibility only, not mixin application,
resource/export validity, native IO behavior or the full required code gate.
Earlier failed attempts and a measured RSS overrun are retained in the handoff;
only bounded passing retries qualify as focused evidence. No full npm, source,
catalog/export, Gradle or native server run occurred under the current source hold.

Required native GameTests are inventoried directly from all actual annotated
methods in `HostileSitesGameTests.java`; the handoff records their exact names and
expected report path. Native destructive-removal cases are not item-custody tests.
Graphical Minecraft, Android and Xbox acceptance remain separately NOT_RUN.

Relevant target API surfaces: [projectile source attribution](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/projectilehitentityafterevent?view=minecraft-bedrock-stable),
[persistent entity dynamic properties](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/entity?view=minecraft-bedrock-stable),
and the pinned Yarn chunk/entity APIs verified by the static inspector. Documented
API availability and mocked readback do not establish native disk ordering.
