# Native packet persistence

Java V2 packets use a write-ahead native NBT journal, not entity-save ordering. The stable `packet` UUID identifies the item operation. The `carrier` UUID is a replaceable private projection lease. `Inventories.writeNbt/readNbt` retains the complete native `ItemStack`, including unknown components. Entity NBT contains no V2 payload. A stale projection cannot hand off custody: its lease must match the journal, and its position/state is hydrated from that journal before acting.

## Commit protocol

1. Atomically commit an `extract` journal with the exact one-item native snapshot, source physical inventory chunk, pinned destination, identity and route. No source mutation precedes this commit.
2. Remove one native item and attach its debit receipt to that **physical inventory chunk** synchronously on the server thread. A double chest is enumerated into physical halves so the receipt and changed slot share a chunk. Chunk serialization cannot interleave the two synchronous operations. The receipt lives on the chunk, surviving source block removal or player inventory edits; no slot or inventory is locked.
3. Before departure, batch `ServerChunkManager.save(true)` once per world/second and scan the saved source chunk NBT for its receipt. Keep the native snapshot until the source receipt is confirmed. The scan is necessary because returning from save alone is not treated as evidence of successful IO.
4. Commit `transit` to the journal. The source now durably relinquished ownership; the WAL owns the native item independently of carrier/entity saves. Recover missing projections with a new lease, retaining the packet identity. Progress is journaled at the batched cadence; a restart may resume at its last committed cell.
5. At the pinned endpoint, revalidate component-compatible capacity and commit an `arrival` intent before changing the selected native inventory. Credit one item and attach its admission receipt to the same physical inventory chunk synchronously. Returning custody uses this same protocol, with the source store as endpoint.
6. Batch-flush and verify the saved admission receipt. Only then remove the WAL record atomically and retire the projection. Clean receipts after WAL retirement; on later chunk loads remove orphan receipts whose packet UUID no longer exists. A failed journal commit disables further packet actions in that world until storage is repaired and the server restarts. It does not lock player inventories.

The active registry caps work at 64 packets and a pinned route at 128 pipes. Chunk flushing uses the existing once-per-world/second cadence; its IO cost also depends on the world's loaded chunks. The journal reader caps expanded NBT at 16 MiB and rejects oversized snapshots before committing. Atomic rename and file/directory force are required; there is no non-atomic filesystem fallback. `.pending` files are never restart authority. The WAL is under the world's `living_villages/packets/<dimension namespace>/<dimension path>.nbt`; include this directory in world backups. The older settlement persistent-state registry remains a compatibility mirror. Import legacy records once if no WAL exists; unsupported raw legacy metadata still blocks transport without rewriting it.

## Partial-persistence decisions

| Durable journal boundary | Inventory chunk receipt | Recoverable owner/action |
| --- | --- | --- |
| `extract` | absent | Source owns its original item. Cancel the uncommitted packet; never debit again. Ignore any independently saved carrier payload. |
| `extract` | present | Source debit saved. Exact native WAL snapshot owns the item; allow transit after confirmation. Missing/pre-extraction carrier is harmless. |
| `transit` | extraction already confirmed | WAL owns the item. Native entity save cannot duplicate or lose authority. |
| `arrival` (including return) | absent | Admission did not save. WAL retains exact custody and retries a fresh capacity check; no saved credit is replayed. |
| `arrival` (including return) | present | Endpoint owns the item. Retire WAL only after saved receipt confirmation; carrier emptiness is irrelevant. |
| no WAL record | any stale projection | Projection has no authority and is discarded. |

Complete versioned records and native payload decoding are validated before UI UUID access, projection lease replacement or any journal checkpoint. Unsupported records return a repair refusal; UI calls leave both their raw NBT structure and saved WAL bytes intact.

These decisions use the inventory's co-serialized receipt, never counts compared after player edits, guessed drops or a user waiver. An unsupported or conflicting record stays blocked. Legacy V1 prepared/ambiguous records retain their original no-replay recovery; they are not guessed into V2 snapshots.

## API evidence and acceptance limits

The pinned Minecraft 1.21.1/Yarn build.3 bytecode shows `PersistentState.save` catches `IOException`, logs and clears dirty state. It is not a durable commit acknowledgment. `ServerChunkManager.save(true)` delegates chunk saving/flushing; it does not establish atomicity with a separately saved entity. The Fabric data-attachment API 1.4.5+6116a37819 `ChunkSerializerMixin` writes persistent chunk attachments into the same returned NBT compound as the block inventory. This is the atomic *record* used here; no atomicity across region/entity/persistent-state files is assumed. [Yarn save API](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/server/world/ServerChunkManager.html#save(boolean)). Local read-only bytecode/source audit hashes are retained with the worker evidence.

Native tests write/read independent source, carrier and WAL files into fresh objects across both save orders, extraction intent boundaries and all arrival/return receipt combinations. A server case serializes the real source chunk across a chunk border and reconstructs source inventory and journal state with a missing carrier. These tests require native admission; authored tests alone are not passing execution evidence. Simulated persistence boundaries do not claim a physical power-loss/device playtest.

Bedrock continues to use native `Container.moveItem/transferItem`, native carrier inventories and internal escrow; no script JSON item codec or copying into public inventories was introduced. The Java partial-save guarantee above does not establish a Bedrock disk-flush guarantee: Bedrock Script API exposes neither a force-save barrier nor the Java chunk-attachment protocol. Existing mock interruption tests cover operation/write boundaries, not independently persisted Bedrock world files. Native Bedrock restart/device acceptance remains required and unperformed. The escrow, remainder return before departure, pinned travel and prepared no-replay behavior are unchanged.
