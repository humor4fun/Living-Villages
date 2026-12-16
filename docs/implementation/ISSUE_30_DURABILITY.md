# Issue 30: persistence primitive review

**Open correctness blocker, not completed acceptance.** This is the root-review
artifact requested for PR237. The ordinary lifecycle implementation and Java
checked native adapters do not establish portable Bedrock exactly-once rewards
or exactly-once chat. The PR stays draft. No timeout, journal flag, apparent
loaded absence, or indefinitely paused operation is classified as completion.

## Observed public API boundary

The pack declares `@minecraft/server` **2.9.0**, with the existing stable pack
UUIDs. The reviewed current Microsoft reference lists:

- [`World.setDynamicProperty`](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/world?view=minecraft-bedrock-stable):
  a synchronous `void` setter; no documented disk-generation receipt or checked
  force/readback operation tying properties to a chunk/player image.
- [`Block`](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/block?view=minecraft-bedrock-stable):
  location/permutation/component access; no documented durable chunk transaction
  or collector compare-and-set operation.
- [`BlockDynamicPropertiesComponent`](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/blockdynamicpropertiescomponent?view=minecraft-bedrock-stable):
  storage for block entities, limited to 1KB per pack per block entity. Even if
  available on the selected runtime, this is not a chunk force/readback receipt
  and is destroyed with the block entity; it does not atomically move a receipt
  into an independently saved collector. We have not changed the declared API
  version or silently assumed an experimental block-entity feature.
- [`Structure.saveToWorld`](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/structure?view=minecraft-bedrock-stable):
  saves a template; no documented transaction binding a particular live physical
  projection and collector. Replacing native carried items from a template or
  JSON is excluded from this solution.
- [`Player.sendMessage`](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/player?view=minecraft-bedrock-stable):
  returns `void`; no application ID, durable receiver deduplication, delivery
  acknowledgement, or atomic coupling to a property write is documented.
- [`/save`](https://learn.microsoft.com/en-us/minecraft/creator/commands/commands/save?view=minecraft-bedrock-stable):
  dedicated-server-only, owner/cheat permission. It is not a portable checked
  transaction available to Minecraft/Android/Xbox add-ons. The command page also
  mixes legacy modes in its prose; it is not evidence for an atomic add-on API.

This is an inference about **documented guarantees**, not proof of an undocumented
Bedrock engine implementation or an observed device filesystem failure. No
Bedrock native server, Minecraft GUI, Android or Xbox was run. A successful live
getter immediately after a setter proves in-memory readback, not durable bytes.

For pinned Java 1.21.1/Yarn `1.21.1+build.3`, the static inspector
`tools/java/inspect-hostile-api.py` reads cached named class bytes without class
initialization/JVM execution. It checks the public/non-final tick/move/push
extension points, chunk IO/flush signatures, entity UUID/position methods and
GameTest player helper. Fabric source JAR inspection confirms AFTER block-break
accepts `World, PlayerEntity, BlockPos, BlockState, BlockEntity`, and entity-load
accepts `Entity, ServerWorld`. This is **STATIC_API_ONLY**, not a compiler pass.
The [Yarn chunk API](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/server/world/ServerChunkManager.html)
and [player API](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/server/network/ServerPlayerEntity.html)
match the inspected signatures. Compilation, mixin application and native IO
execution still require the manager's native slot.

## Executable witnesses against the actual Bedrock helper

Run only within the granted focused limits:

```
timeout 60s node --max-old-space-size=128 --max-semi-space-size=8 tests/hostile-durability-counterexamples.test.js
```

These tests PASS when they demonstrate the defect. They are deliberately named
`COUNTEREXAMPLE`, never acceptance tests. They call the production
`createHostileSites` helper with separate property and physical images. An offline
collector owns the original mocked native block object by reference, including
opaque extension data; no ID/JSON item reconstruction supplies the collector.
They are modeled independent save images, **not native Bedrock disk evidence**.

| Witness | Durable/restarted inputs | Actual result |
|---|---|---|
| B1 | Old `placing` properties; chunk now air after collection; offline collector still owns original physical projection | Helper places another monument: collector + world = 2 |
| B2 | New `placed` properties; old chunk image before physical placement | Helper trusts completion: world + collector = 0 |
| B3 | Old `placing` properties; a foreign lookalike carries the same type/slot | Helper mistakes appearance for provenance and acknowledges the foreign block |
| N1 | Automatic attempt flag persisted; process stops before client delivery | Restart never automatically sends the message |
| N2 | Client received message; independently old attempt journal survives | Restart sends another message |

For B1 and the unissued history U, the restored script-visible input is identical:
`J = placing(token, owner, at)`, `block(at) = air`, credited player online, clear
loaded terrain. In U, no physical output was ever saved. In B1, an offline or
unloaded collector already owns it. `getAllPlayers` cannot inspect offline player
files; loaded entity queries cannot establish that an unloaded collector lacks
an award. Placing satisfies U but duplicates B1. Refusing to place satisfies B1
but loses U. More flags in the same rolled-back property record do not
separate the histories. A delay or permanently pending lock does not solve them.

The same indistinguishability applies to chat: sender state cannot distinguish a
message not yet displayed from a message displayed just before its sender record
rolled back. Reversing send/claim order changes the losing window and does not
remove it. A client acknowledgement alone is insufficient if its deduplication
state and visible history are not durably keyed together.

## Proposed complete solution for root review — not shipped

The missing capability is an **engine/platform transaction plus keyed receiver**,
not another JavaScript WAL claiming its own writes succeeded. Its contract must
include all of the following:

1. Engine-owned stable `awardId = settlementId` and generation, owner CAS, native
   marker instance provenance, and a durable append-only retirement/collection
   tombstone. Server-trusted provenance is co-saved with the physical block entity;
   a copied block/type/slot is not an authority to mint another instance.
2. Before exposing a new monument, an engine transaction validates the reserved
   loaded air/support cells without clearing any foreign block or inventory. It
   atomically persists the exact native projection and the authoritative registry
   generation, or records recoverable native intent with a checked force/readback
   barrier before exposure. Successful return includes independent persisted
   generation/receipt readback, not a journal boolean or a pending IO cache.
3. Every collection path (mining, explosions, pistons, commands, hoppers/containers
   if loot is enabled, and unload) participates in checked custody. Provisional
   output cannot leave its source. The collector receives the **actual native
   object/stack and all unknown metadata**, with its immutable award instance;
   source debit, collector credit and collector receipt must be atomically saved
   or reconciled from an independently forced WAL and co-serialized native
   receipts. The award stays inaccessible only while an actual save/recovery is
   pending; storage repair/retry resumes it, and no sticky failure flag retires it.
4. The registry's committed physical generation and retained collector evidence
   are read on restart, including offline/unloaded collectors through the engine.
   Old sender state cannot mint beside a collected instance. A newer registry
   without a persisted projection cannot arise after an acknowledged commit;
   incomplete intent can safely complete against native preimages. Entirely
   manual restoration of arbitrary old subsets after a successful disk force is
   outside crash recovery and needs a world-wide consistent restore, not minting
   based on absence. Corrupt/unreachable prefixes are reported, not marked passed.
5. Persist a notification in a **receiver-owned keyed inbox** indexed by award ID.
   Display/history is a projection of that durable record, so retry/upsert creates
   one entry; restart renders that same entry rather than appending another chat
   message. The sender retries until the receiver acknowledges the persisted
   key/generation. A crash before display leaves the entry available for rendering;
   a crash after display cannot append a second entry. Vanilla `sendMessage(void)`
   has no such ID/upsert protocol. If the requirement insists on vanilla chat
   rather than an engine/client-backed keyed message, the engine chat history API
   itself must gain this primitive.
6. Validate the contract on Bedrock's actual target runtime/platforms with
   interrupted commits at every native-file boundary, independent old/new
   world/chunk/player/collector prefixes, collection before sender advancement,
   offline collectors, save failure/retry, foreign-block interference and receiver
   disconnect/restart. Verify exactly one native instance with its full provenance
   and exactly one keyed visible notification entry. Do not infer this from mocks.

Java can implement the disk portion with native checked files and guarded world
mutation, and can implement a keyed inbox with a custom client protocol/UI.
That client protocol is **not** present in this PR. Portable Bedrock add-ons do
not expose the reviewed engine/receiver primitives. A dedicated-server service
alone does not make them available to local Minecraft/Android/Xbox clients.
Root must choose an upstream/platform primitive or explicitly revise the product
contract. No such revision is assumed or requested as an automatic waiver here.
Until then, strict portable exactly-once acceptance cannot be marked complete.

## Implemented source repairs while that decision remains open

- Environmental defeats now retain an unclaimed reward with an explicit nearby
  claim action, preserving the first saved claimant against another player. Java
  exposes `/livingvillages claimvictory <settlement-id>`; Bedrock exposes the
  hostile status menu's Victory record / claim action. It never credits a random
  nearby bystander automatically.
- A stable, readable victory record remains available independently of the
  automatic-attempt flag. This repairs access after a missed automatic notice;
  it is **not** labeled exactly-once chat or used to retire the transport blocker.
- Java provisional reward removal/explosion/chunk mutation is guarded until
  independently forced native region proof exists. Existing faction custody
  checks remain in place, with separate provenance/receipt namespaces. A failed
  write remains retryable; proof, not elapsed time, opens collection.
- Java new-actor receipts verify saved UUID, settlement, faction, role and staging
  anchor. Newly staged actors cannot tick, be pushed or piston-move into another
  entity file before their reserved UUID is durably reconciled. The narrow guard
  applies only to newly created staging actors, never older workers or their
  native packs/duties. Existing pack, duty, receipt, provenance, custody and free
  basic clinic behavior is preserved.
- Added native server source exercises each declared reward save/flush prefix,
  actual provisional collector rejection, collection before sender advancement,
  independent native town reload, staging pinning and explicit multiplayer claim.
  It is NOT_RUN until the native grant. It does not magically supply the missing
  Bedrock primitive or qualify every native path as compiled/passed.

The current monument has no loot table output. Java `breakBlock` tests therefore
exercise a **destructive physical removal boundary**, not durable item delivery
into a collector inventory. They must not be reported as native collector-item
custody evidence. If a collectible trophy item is required, the native collector
transaction in contract item 3 needs implementation and independent physical
player/container file tests; no empty-loot trick establishes that requirement.
The Bedrock witness's offline collector is an explicit model of the stronger
required condition, not a claim that a native device collection has been observed.
