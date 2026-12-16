# Checked native store custody (#217)

This is the reusable Java whole-stack protocol behind generic `native_delivery`, not a profession recipe engine. Java 1.21.1/Yarn build.3 and Fabric attachment API 1.4.5 are the inspected participants. No entity/player/grave adapter is implemented or certified by this protocol. Bedrock service delivery keeps its existing synchronous native `Container.moveItem` whole-stack handoff and no-replay JSON intent; Script API does not expose these checked region-write barriers. No independent Bedrock disk durability is claimed.

## Authority and bounded storage

`CustodyJournal` owns active exact `ItemStack.encode(registries)` NBT after a proven source debit. Decoding must reproduce the entire original NBT, including components/count, before any recovery write. Unsupported payloads, versions and malformed records stop recovery and remain preserved. Settlement order JSON is a display/scheduling projection, never a durable item owner. Stable order IDs bind operations and physical receipts. Completed/aborted tombstones remain in the journal even after JSON history is archived; they prevent replay by a stale independently saved order.

One journal per dimension is stored under `living_villages/custody/<namespace>/<dimension>.nbt`. Its separately forced `.initialized` marker makes a subsequently missing journal a refusal, not an empty world. A `.pending` file is never selected on restart. Atomic rename, file force and directory force must succeed; no unsafe fallback is used. Commits compare the existing file to the last accepted snapshot before replacement. A failed/uncertain commit poisons that writer until restart. Restore a coherent journal/region backup after fixing storage; never delete a journal to unpause it. Unknown raw records are not migrated or discarded.

Maximum 256 retained operation IDs per dimension; maximum 512 receipts per physical chunk; bounded 16 MiB uncompressed WAL reader. Reaching the retained-history cap refuses new transfers before debit and requires administrator backup/protocol maintenance. Archiving UI history does not reclaim custody IDs. This deliberate finite cap prevents unbounded metadata or unsafe receipt GC. One recovery phase advances per service tick with a rotating cursor so one unloaded/full store cannot monopolize recovery. There are no persistent public inventory locks.

## Physical participant and checked IO contract

The adapter supports vanilla loaded chest, trapped-chest and barrel block entities only. A double inventory accessor maps native wrapper slot order to the actual owning physical half/local slot; aliases of either half are rejected. Each physical block entity receives a persistent Fabric UUID incarnation attachment, proved saved before intent. Replacing an otherwise identical store does not inherit its identity. Native inventory contents remain freely accessible to players and hoppers.

Debits/credits and their receipts run synchronously on the server thread without yielding. Receipts are in the *chunk* attachment, not the block entity, so breaking a chest after admission does not erase proof and replay drops. Each receipt binds operation, side and exact physical address/incarnation. The original pinned output physical half must have empty capacity; recovery does not overwrite edits or redirect into a newly attached/replaced half. Cancellation before admission returns to empty capacity in the original physical source half. If admission was already applied, cancellation cannot recall items a player may have taken.

`NativeStoreCustody.persist` serializes the actual native `WorldChunk` (inventory block entities and Fabric chunk receipts together), submits that NBT through the existing `StorageIoWorker.setResult(...).join()`, calls `completeAll(true).join()` and reads the saved receipt back. Pinned bytecode shows `completeAll(true)` chains region synchronization through `askFallible`: write/sync/read exceptional futures are failures. The worker is type-checked; unsupported storage fails closed. Unchecked `PersistentState.save`, `ServerChunkManager.save` and world saves are never used as proof. Ordinary autosaves may save either participant earlier; the protocol does not depend on their order. This costs a bounded synchronous native chunk IO boundary per phase; it is not an asynchronous throughput API.

## Commit and recovery phases

| Checked WAL phase | Physical evidence | Action/authority |
| --- | --- | --- |
| `extract` committed before debit | No source receipt after restart | Original source save owns the stack; commit `aborted`, never guess another debit from current contents |
| `extract` | Source debit + receipt present | Checked-save/sync/verify source chunk, then commit `owned` |
| `owned` | Source receipt required | WAL owns exact payload; choose fresh empty capacity in pinned output (or original source on cancellation), commit `admit` intent before mutation |
| `admit` | Admission receipt absent | No durable output credit; retain payload and return to `owned` for fresh capacity |
| `admit` | Admission receipt present | Checked-save/sync/verify admission chunk, then commit `done` and remove WAL payload |
| `done` / `aborted` | Tombstone | Never debit or admit again, regardless of later edits, hopper consumption or stale JSON |

A loaded receipt with a failed checked proof does not authorize retirement. Keep the native payload and stop/restart after repair. A missing source receipt in `owned`/`admit`, receipt/address mismatch, orphan receipts with missing journal operations, or corrupt/unsupported metadata refuses recovery without destructive compensation. An unloaded/full/replaced output pauses with actionable status; it does not lock the store. Legacy `prepared` orders without this WAL have no exact payload/receipts and remain preserved, paused and explicitly uncertain. Existing completed legacy records never replay. Queued/working legacy orders may begin a new checked transaction normally after real staff/access/equipment checks.

The guarantees concern independently completed native chunk writes and checked atomic journal replacement on the supported local filesystem. They do not repair selective rollback, arbitrary external NBT editing, deletion of *both* journal and marker, a filesystem lying about force, or torn/corrupt native region records. Such damage is a restore-from-coherent-backup condition; no guessed item recreation/deletion is performed.

## Adapter reuse and producer coordination

`NativeCustody` contains no recipes, worker policy or game UI. Future adapters must supply a stable native participant identity, exact codec, atomic mutation-plus-receipt serialization unit, checked write+sync+read proof, non-destructive fresh capacity selection and repeatable receipt inspection. They must test independent persistence/restarts and every IO boundary. An entity file, player file or grave state is a different serialization unit and cannot be certified by reusing chest methods.

Design provenance: reviewed PR208 head `bc70529d5b17a1b6d66bf0f8f20ab24d3c8f9545` (packet WAL/chunk receipts); no code or runtime dependency on that unmerged branch. This smaller protocol uses direct checked chunk IO instead of unchecked manager-save return. Root should coordinate a future producer adoption review with PR208/210/212/214 owners; those branches are untouched and not claimed safe by this PR. Future professions41/42/52 should consume the shared adapter contract rather than introduce another unsafe JSON journal.

## Evidence gates

`NativeCustodyTest` reconstructs fresh objects from three separate disk files, injects failure before/after WAL extract/owned/admit/done and source/admission write/sync/read, applies neither/either/both saved physical participants in both orders, checks conservation/exact opaque payload and repeated recovery, and checks consumed output never replays. Server `CustodyGameTests` is explicitly registered and exercises native enchanted/named/damaged/custom payload codecs, actual physical chunk writes across a chunk border and NEW inventory reconstruction from saved chunk NBT, real double-chest halves/alias rejection, component edits, full/replaced output, cancellation and missing-operation receipts. Original service and clinic cases remain required. Disk fixtures are protocol tests; the native server case supplies the real inventory serialization evidence once run.

Authored tests are not passing evidence. Manager alone executes frozen full npm/source, actual Java21 compile/unit and fresh-server reports. XML verification requires named new cases and refuses skips. Guide rendering/PDF/package/release, hosted and physical/device acceptance remain deferred/unperformed.
