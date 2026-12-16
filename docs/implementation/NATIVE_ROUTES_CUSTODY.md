# Native route custody and migrated membership (#7 / PR214)

The route layer explicitly depends on producer #217 at `e3a25dd98deae181aa61947fabdaccddc740d9c4` (native custody version 2), based on merged main `5273afa`. It reuses `NativeCustody`, checked `CustodyJournal`, physical double-chest slot mapping/incarnation attachments, and checked native chunk IO. The only producer API extension is package access to `NativeStoreCustody.persistSnapshot`, so route-specific detached output snapshots use the same checked write/sync/read implementation. It does not certify other entity/player/grave adapters. This document describes source behavior; manager-run native tests remain required evidence.

## Ownership and independent storage

`RouteJournal` is an indexed, checksummed, checked file WAL under the world root's `living-villages-route-wal/<dimension>/`. Atomic file replacement, file force, directory force and byte readback precede any native custody mutation. A forced initialization marker and retained index prevent a missing committed record from becoming an empty history. An uncertain writer is poisoned until restart. Orphan/unindexed/corrupt input is preserved and refused, not silently repaired.

Each route action has a stable UUID and native custody operation under `living_villages/route-custody/<namespace>/<dimension>/<operation>.nbt`, with the producer's separate initialization marker. Original native inventory before/after NBT, including every carried stack/component and deterministic ordinary-shovel wear, is retained privately until checked physical admission. There is one native operation per route action; service-history IDs and route operation IDs do not share a WAL or receipt namespace.

The route WAL separately records full native before/after block states, planned sign text and conditional settlement/route field patches. It is retained after completion. Settlement JSON is a recoverable cache, not proof of paid stock or ownership. A settlement receipt stored in the same `townsData` snapshot as the applied roster/credit/cursor prevents replay over later state. All patch preconditions are checked before any field is published. Changed or incompatible state pauses for inspection rather than overwriting another task or guessing a refund.

## Worker pack extraction and return

`RouteNativeCustody` adapts the producer's extract/owned/admit/done state machine to a complete worker pack transformation:

1. Commit exact original/after pack NBT in the checked native WAL before extraction.
2. Synchronously empty the original carried pack and attach its debit receipt to that same worker entity. The complete original pack is privately owned by WAL; no unproven remainder or tool is left for players to withdraw.
3. `RouteEntityIO` enumerates **all** native entities in the fully loaded entity chunk using the pinned `ServerEntityManager` section cache and vanilla `Entity.saveNbt` filter. It writes native entity-region NBT through the existing `ChunkPosKeyedStorage.set` future, synchronizes region storage, forces relevant directories/external payloads, reads back the complete snapshot and verifies the worker receipt. It also updates vanilla's empty-entity-chunk cache consistently. Pending/unloaded chunks, passengers/riding and unsupported storage refuse the operation. It never replaces an entity region with just one worker.
4. Once extraction is proven, prepare the returned pack after-image (minus actual costs, with original native metadata and tool wear) in a **detached** entity snapshot with a separate stable worker-return receipt. Check/sync/read that snapshot before publishing any returned live stack. Failure leaves the live pack empty and exact originals private; restart reads either the old extraction state or the new return state and follows its actual receipt.
5. A returned pack receipt binds the worker/operation, independently of a depot slot that may be reselected. Once returned, later player consumption must not recreate it.

While an actual carried pack is private, its UI and supply/field actions pause. This is not a public chest/barrel lock. No IO hook, yielding game action or unproven public item exists between detached proof and synchronous native publication. Completed native tombstones defeat stale route caches. Missing physical proof in a committed operation requires a coherent backup; it never authorizes another debit.

## Starter depot delivery

A kit unload removes one original whole native stack from the worker's planned after-pack and privately owns it in the same native operation. `RouteStoreCustody` pins an original loaded chest/barrel physical half and its persistent UUID incarnation. It uses the producer's real double-inventory slot mapping. Recovery selects empty capacity only in that pinned physical half and never overwrites edits or redirects into replacement equipment.

The route depot receipt attachment has its own namespace, `living_villages:route_depot_receipts`. It resolves old receipt IDs against their actual per-operation route journals; service receipts are not misclassified as route orphans. Receipts live in the native chunk, surviving store destruction.

Depot credit is inserted only into a detached complete native chunk snapshot, with exact `ItemStack` encoding and its chunk receipt. Checked native write, sync, directory force and readback finish **before** publishing the live stack. This preserves unrelated player/hopper items and ensures an IO-failed output cannot be taken and replayed. A restart reconstructs either the old empty store or the actual co-saved credit. Durable returned worker items and durable depot credit are independently recognized; neither is admitted twice. Cancellation/refund of a paid route is not invented by this adapter.

## Terrain, camp and restart receipts

Terrain cells and sign/container NBT serialize with `living_villages:route_receipts` in the same native chunk. A receipt-bearing chunk preserves later player changes. Unreceipted terrain must still match its complete original state and have no unexpected block entity; changed player blocks are preserved. Each affected chunk receives checked native IO and receipt readback before publishing the state patch. Transient unproven receipts remain flagged after IO failure and must be proved before proceeding.

Recovery advances at most eight queued intents per world tick. Chunk-load events queue relevant records; an unloaded record does not monopolize other work. The checked index is loaded once and used for bounded queues rather than scanning all world files every tick. New actions consult their own pending order before paying again. Native aborted extraction never produces terrain/camp credit. Native completed payment plus an older matching state cache reapplies its saved field patch once. Independent state interference pauses with WAL retained.

Camp funding, source-roster removal, camp creation, team progress and paid cursors are in one validated state patch with a stable camp/team token. Every migrated record preserves UUID, source settlement, team token and previous bed provenance. A migrant without an active bed must have valid founding provenance matching the camp; ordinary malformed no-bed records and duplicate active bed claims remain invalid. Former beds are historical provenance, not active duplicate reservations. Existing migrants receive spare intact camp beds before new people are recruited. Native home/work/builder projections reconcile from authoritative membership after entity reload.

Limits remain explicit: 100,000 retained route intents; 4,096 worker, route-terrain or route-depot receipts per affected physical participant/chunk; 16 MiB per route WAL record/read; and the existing trail/site/road/bridge/team budgets. There is no automatic unsafe receipt garbage collection. Reaching a limit refuses new payments pending administrator backup/protocol maintenance.

## Tests and evidence boundaries

The GameTest manifest is the union of Village, Settlement, SupplyGraph, SurveyPreview, Custody and Route classes. `tools/java/check-route-report.mjs` derives all annotated route names and requires each exactly once in the server XML, with no failure/error/skip. The native plan also runs the producer's fresh-world/report verifier. A green server exit without these cases is insufficient.

Route scenarios cover actual founding followed by native state save/reconstruction, source entity-region reconstruction, opaque/native tool wear, named/enchanted/damaged output from separate real chunk/entity files, co-saved terrain receipts and post-completion player interference. Source, detached worker-return, terrain and detached depot IO each inject before/after write, sync, directory-force and read boundaries, reconstruct fresh native participants and retry repeatedly. Public output remains absent on failed detached proof. Checked-WAL unit tests inject every record/index write/force/rename/readback boundary, reconstruct independent state, reject missing/corrupt history and assert no debit or partial roster/credit publication.

These authored scenarios are **not passing native evidence** until the manager executes the frozen Java 21 compile/unit/fresh-server plans and verifies report names/counts. Focused compilation/unit checks, local headless server, hosted CI and graphical Minecraft/macOS/Android/Xbox acceptance remain distinct. Guide/PDF/rendering, packaging and publication remain paused.
