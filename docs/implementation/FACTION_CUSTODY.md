# Native faction custody and funding

Issue #9's first draft incorrectly used `ServerChunkManager.save(true)` as an
entity-save barrier. Review of pinned 1.21.1 bytecode established that this saves
chunks, not the separately saved entity manager. The revised protocol does not
infer a commit from a chunk/world save or `PersistentState.checkpoint` return.
It has no dependency on the unmerged packet transport implementation.

## Authority and native data

The dimension-local WAL lives at
`living_villages/faction-custody/<namespace>/<dimension>.nbt` below the world
root. Include it with world backups. It stores complete registry-aware native
`Inventories.writeNbt` before/after images, stable worker/town identities, physical
container positions/slots, travel metadata and a confirmed step prefix. There is
no item type/count JSON codec, replacement carrier, or instant destination cargo.
The actual worker pack owns cargo during travel between two separate handoffs.
Unknown native components must round-trip exactly or custody pauses, preserving
the original WAL bytes and inventories.

Each WAL replacement requires a complete native NBT image, file force, byte
readback, atomic rename, directory force and committed-byte readback. Unsupported
atomic IO, failed writes/readback and unsupported records fail closed. `.pending`
files never supersede the last committed WAL. Operations never proceed from an
unchecked native save return. Native operation failure prevents further feature
custody writes in that world until storage repair/restart.

## Commit sequence

1. Commit an intent containing the exact native source preimage, before any
   destructive mutation. Force/verify that original native source image, then
   commit its baseline acknowledgment. If that initial source save cannot be
   proved, retain the WAL preimage for inspection; do not assume an unsaved gift
   or resource exists in the old native file.
2. Mutate the source and its operation receipt synchronously on the server thread.
   Container receipts are persistent Fabric chunk attachments, in the same chunk
   NBT image as the affected inventory. A double chest binds its actual physical
   half/slot using vanilla's first/second inventory order. Worker receipts are a
   separate native entity NBT compound, co-serialized with the actual work pack.
3. For containers, save chunks, await `StorageIoWorker.completeAll(true)` and read
   back that physical chunk's receipt. For workers, flush the real entity manager,
   await its actual `ChunkPosKeyedStorage.completeAll(true)`, then read back the
   matching UUID's receipt in the entity chunk. Checked accessor mixins expose
   only these pinned APIs. A successful flush without a saved receipt is failure.
4. Only after positive native receipt evidence, force the next WAL prefix. Only
   then may the destination change. Loading publishes `cargoLoaded` and the
   initial route cursor in the same entity image as the real cargo. Unloading is
   a later operation after physical travel and normal guard/road/store checks.
5. Funding consumes real ordinary pack supplies and then credits the town. The
   town receipt and credit share one native settlement `.dat` image. Settlement
   saves now atomically replace/force/read back the full compressed native NBT
   envelope (including `DataVersion` and unrelated state); failed IO preserves
   dirty state and a complete old or new image (never a torn replacement). Funding independently reads the
   saved town receipt before advancing its WAL prefix. It never trusts vanilla's
   IOException-swallowing `PersistentState.save` behavior.
6. Retire the WAL intent only after every step has positive saved receipt proof.
   Stale worker/chunk receipts may be pruned only after that durable retirement;
   active/unknown records are retained. Failed retirement is safe to repeat.

## Independent restart outcomes

| Durable state | Recovery |
| --- | --- |
| Baseline unconfirmed | Verify the original source preimage; otherwise retain WAL for inspection. No debit was permitted. |
| Baseline confirmed; source debit receipt absent | Verify the unchanged original source; cancel the intent without replaying its debit or manufacturing cargo. |
| Debit receipt present; destination absent | The durable WAL retains custody; finish the same native destination once it is loaded/unchanged. |
| Destination receipt present | Do not add or credit again. Confirm it and retire the WAL. |
| Saved receipts are not a prefix, or a confirmed prefix is missing | Refuse recovery, preserving native files and WAL. Never guess from item counts. |
| Source/worker/store unloaded or absent | Wait for the original identity. Do not spawn a duplicate worker or select a different endpoint. |
| Native data or IO cannot be verified | Retain native before/after images and receipts; require repair/restart rather than optimistic replay. |

Pending protection is at native interaction/duty boundaries, not inventory
reads. `getStack`, `isEmpty`, `removeStack` and inventory serialization retain
ordinary native semantics and never return fake empty stacks or throw because
of a pending faction operation. Only the exact before/after slot deltas are
reserved. Player clicks, pickup-all and quick-move merges skip those slots;
hopper insertion/extraction skips them while serving other slots in the same
public store. Native break, replacement and explosion boundaries defer removing
a container with a pending private slot before drops can occur. Other containers
and unrelated slots remain usable. Native worker duties/navigation pause safely;
normal death drops unrelated gear and retains reserved payloads in the exact WAL.
Missing/dead original identities are not respawned or guessed into new custody.
Storage repair/restart resumes only from verified native receipt evidence.

Pack admission/baseline checks compare and mutate only changed slots. They never
restore an old full inventory over public edits to unrelated gear. Ordinary
native settlement save/death callbacks log failed IO and retain dirty state;
only `saveChecked` is an explicit custody barrier, followed by independent saved
receipt readback. Legacy uncertain records remain preserved, not silently
converted or refunded.

## Separate feature namespace

`FactionCustody` and `FactionCustodyGameTests` are issue #9's feature-specific
classes. Main’s merged shared foundation #217/#219 reserves `NativeCustody` and
`CustodyGameTests`; this feature does not define those FQCNs or depend on an unfinished branch. Generic entity custody remains unsupported by that
foundation; this worker adapter is explicitly faction-specific.

| Storage | Faction feature | Shared #219 inspected contract |
| --- | --- | --- |
| WAL | `living_villages/faction-custody/<namespace>/<dimension>.nbt` | `living_villages/custody/<namespace>/<dimension>.nbt` |
| Root schema owner | `living_villages:faction_custody_v1`, version 1, actor/actions/prefix records | Separate shared journal, version-2 whole-stack source/destination operation contract |
| Chunk receipts | `living_villages:faction_custody` | `living_villages:custody_receipts`, store identity `living_villages:custody_store` |
| Worker receipts | `living_villages:faction_custody` | Generic shared entity adapters are not implemented |
| Town receipts | `factionCustodyReceipts` | Not this feature's town-credit adapter |

Older unmarked faction draft WALs at the already distinct faction path remain
readable. Foreign schema owners are refused without rewriting their data.
Existing `living_villages:custody` worker metadata is preserved opaquely; old
boolean receipts and old town `custodyReceipts` are consulted only for the exact
UUID/step of an already validated faction WAL operation. New receipts use the
feature-specific keys. No published world schema, pack UUID, appearance ID,
legacy building journal or shared-foundation file is renamed or adopted.

`tools/java/verify-faction-integration.mjs` verifies the feature FQCNs,
registrations, distinct write namespaces and absence of the removed throwing
inventory hooks. It permits canonical shared classes/registrations to coexist;
this source check is not combined-source runtime acceptance.

Road payment uses three independently checked effects: the actual pack's
masonry/tool wear, the physical surface chunk receipt, and the town route/cursor
receipt. A confirmed surface can complete its route record on restart. An
unconfirmed surface after restart is retained for inspection instead of replaying
terrain placement: external drops/interference cannot be inferred from a missing
surface receipt. Source materials remain represented in the exact WAL preimage.
The former unjournaled direct world-harvest-to-pack shortcut is removed. Hostile
foremen obtain real supplies/tools from camp containers; autonomous hostile
field harvesting is not claimed.

## Evidence boundaries

The focused executable `CustodyProtocolChecks` compiles only the two independent
protocol/checked-file classes. It tests old/new independent source, carrier,
destination and three-step receipt prefixes; interrupted/silent writes and
read failures; WAL force/rename/retirement failures; actual travel ownership
separation; and repeated funding without double credit. Those are local pure
protocol/IO checks, not native Minecraft acceptance.

Authored native unit tests exercise the protocol, changed-slot policy and safe
native-save callback/checked-save split. `FactionCustodyGameTests` retains the
independent native NBT image matrix and adds actual chest/entity/town adapter
fault injection at native flush/readback boundaries. These fixtures perform real
source baseline/debit IO, then inject the destination IO failure and invoke
ordinary native hopper ticks, player quick moves, world/player block breaks,
worker ticking and death. Death also encounters an actual obstructed native
settlement save path. Assertions cover safe pending results, unrelated public
slots/drops, unchanged proof prefix and full named/damaged/enchanted/custom
payload retention. These real-adapter cases are authored, NOT RUN; they are
separate from the focused pure protocol/IO checks. Native compilation/unit/server
execution remains NOT RUN until manager admission.
No physical power-loss, graphical/device, hosted or Mac pass is inferred. Source
review must clear the revised protocol before N1 admission. Guide/PDF/release
artifacts remain paused; route/convoy issue #7/#8 gaps remain explicit.

## Current-main integration

The feature is integrated with main's checked generic `ServiceCustody` /
`NativeCustody` foundation. Production service plans retain their durable flag
and call `ServiceCustody.begin`; `ServiceEngine.tick` retains reconciliation,
failed-journal refusal and exclusion of existing WAL IDs from new debits. The
in-memory handoff helper remains package-private and test-only. Generic native
mutation/capacity selection additionally defers faction-reserved slots before
any debit or detached admission. Its existing private-stage/force/readback proof
sequence and namespace remain unchanged. An authored actual-adapter assertion
covers free-capacity selection and refusal of a faction-reserved empty target.
Generic `CustodyGameTests`, faction tests and both double-inventory accessor
registrations coexist; no merged foundation classes are replaced.
