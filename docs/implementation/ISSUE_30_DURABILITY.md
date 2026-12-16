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
object. Failure while configuring a newly created actor removes only that local
unpublished reference. Reconciliation repairs incomplete presentation from its
full native identity.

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

Bedrock native persistence ordering is still **unverified**, not declared
universally impossible. Native markers are persistent, stationary and never enter
an inventory. Reconciliation first searches the full native identity, including
retired tombstones. A missing indexed projection waits for loaded terrain and
three reconciliation samples to allow actor loading to catch up before retrying
an incomplete placement. This bounded sampling is **not a checked disk barrier**.
Native entity-load timing, hard interruption between spawn and identity publication,
and a delayed native actor appearing after those samples require actual target
runtime evidence before readiness. If those real tests expose duplicate/lost
physical markers, repair that narrow path; do not waive uniqueness, declare an
indefinite wait complete, or invent a global arbitrary-backup-restore requirement.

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
