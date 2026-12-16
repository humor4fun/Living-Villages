# Checked native grave custody (#11 review correction)

The original PR210 implementation incorrectly treated `PersistentState.checkpoint`
and `ServerWorld.save` returns as durable commits. They are not. It also had an
uncompiled overlapping-local declaration in WorkerForestry; that declaration is
renamed, with compilation still a manager-owned gate. This correction is independent
of PR208: its source was inspected for ownership ideas, but none of its classes or
unmerged commits are dependencies of this implementation.

## Authority and bounds

`living_villages/graves.nbt` is a grave-specific native-NBT WAL for all dimensions.
Its checked identity companion, `graves.nbt.identity`, distinguishes a new world
from a missing journal. Back up both with the world. A missing/corrupt/mismatched
journal pauses custody; `.pending` files are never automatically authoritative.

A commit writes a complete next native snapshot, bounds/read-checks it, forces the
file, atomically renames it and forces the containing directory. Directory creation
also forces parent links. No non-atomic fallback is permitted. An uncertain failure
poisons that process's journal until repair/restart; a fresh read resolves the old
or new atomic snapshot. Live authority is published only after checked completion.
The identity is committed before the first authority snapshot and before any debit.
An interrupted initial setup may require repair even though its player source was
never debited; it does not silently bootstrap a replacement journal.

There are at most 512 active records and a 32 MiB expanded journal/native-record
reader bound. New captures at capacity keep inventory through respawn and advise
recovering older graves. Existing records remain usable. Legacy pending imports
queue without overwriting raw PersistentState metadata or advanced records. Retired
legacy tokens remain in the bounded WAL so an old, independently saved pre-upgrade
marker cannot be adopted again. Oversized/unsupported data pauses instead of being
truncated. Unknown item components must round-trip through the native codec exactly;
an unavailable codec preserves the raw snapshot and refuses the handoff.

Marker inventories and staged entities are private projections. Their journal
generation, token, location/slot and UUID leases bind them to authority. Managed
marker NBT never becomes a new item source merely because its WAL record is gone.
New native payloads use registry-aware `Inventories` NBT and complete `ItemStack`
equality, including count, damage, names, container contents and arbitrary registered
components. ItemStack components are never used as custom receipt storage.

## Source capture and legacy adoption

1. Commit a `capture` intent with the exact native inventory, owner, death location
   and token before clearing any slot.
2. Clear the live inventory and write the token in the same native player NBT.
   Request the actual PlayerManager save for that player, including mock players;
   its return is not proof. Force and decode `<uuid>.dat`, including directory links,
   and require the token. No live count comparison or `.dat_old` guess is used.
3. Commit `grave` only after that receipt. Keep the full payload in the WAL while
   creating/recreating marker projections. Marker/chunk saves cannot retire it.
4. Before attempting a debit, recheck the source for interference. A changed
   source can abort only by checked retirement of the still-unowned reservation;
   the actual current inventory is retained, never overwritten with its old
   snapshot. This check does not establish disk ownership.
5. Once a debit starts, NEVER restore captured stacks or reset the live token
   merely because native save/force/read verification failed. The empty live
   inventory stays private through respawn while the exact WAL reservation remains.
   Other newly acquired items and public stores remain usable. Pause grave actions
   until repair/restart. The independently saved player receipt then chooses either
   the original saved player source or WAL custody. Missing/corrupt player data
   remains ambiguous and retains the reservation; it is not a public rollback.

The previous public-inventory fallback after an unconfirmed debit was unsafe: a
separately saved recipient could retain those copies while the already-saved player
debit later promoted the WAL. That fallback has been removed. Pre-debit failures and
capacity refusals retain only the existing public source; no captured copy is restored.

Both old `reserved` and old `captured` outbox phases require the checked player
receipt: the old captured phase itself was not a durable player acknowledgement.
Known legacy tokens remain recorded after cancellation/retirement, preventing
otherwise unmarked old chunk copies from becoming additional native sources.
Ownerless/unsupported legacy outboxes are retained for repair, not guessed into a
new phase. Present legacy stones without a pending source transaction are adopted
as existing native container sources; this cannot retrospectively establish missing
receipts for transactions already retired by older code.

Before removing a legacy source block, commit its exact adoption snapshot, attach
an adoption receipt and generation to that block entity, request a chunk save, then
force/read the actual region record and require the co-serialized receipt. Only then
commit WAL ownership. The WorldChunk mixin vetoes removal at method HEAD when this
fails. `onStateReplaced` is too late and no longer tries to establish custody. Once
managed, removal needs no new successful write: the WAL already owns every item.
A missing or occupied marker is reconstructed/relocated without touching occupants.

## Release: two persisted projections, one handoff commit

1. Require dry supported footing and headroom. Commit `staging` with exact native
   payload and fixed per-slot UUIDs before spawning guarded ItemEntity projections.
   They cannot merge, despawn, take damage, move or be collected. Pickup and entity
   load/tick hooks enforce leases; hoppers have an explicit guard because they ignore
   player pickup delay. Before any ownership lookup, locking adds the authoritative
   GUARD tag as well as native private fields. Failed reads, corrupt/missing WALs
   and generation mismatch therefore restore privacy even when the saved candidate
   had no GUARD. Hopper admission independently rejects any unresolved lease too;
   pickup delay alone is never its permission decision. Ordinary unleased native
   items and public inventories remain accessible during a grave storage failure.
2. Request world/entity flushing, then force and independently decode the entity
   region file. Require every UUID, lease, generation, position, component, guard,
   immortal age and pickup delay. A missing UUID is never a successful receipt.
   Commit the intermediate `native` intent and its proof digest; it STILL owns the
   payload and still keeps all live projections private.
3. During a scoped synchronous native serialization, write release-candidate NBT
   with ordinary native fields and a candidate stamp, without unlocking the live
   objects. Force/read the entity region again and require EVERY candidate UUID,
   complete stack, generation, lease and expected native fields. A missing candidate
   in either active phase is recreated from WAL custody; no empty-entity shortcut
   retires a payload.
4. Preserve the candidate stamp on live projections before attempting retirement,
   so a subsequent autosave remains recoverable even if rename succeeded but the
   retirement directory force failed. Checked WAL removal is the sole handoff
   commit. Only after it succeeds are live entities unlocked and marker projections
   removed. While the record exists, even a persisted public-looking candidate is
   locked on load/before collection. After retirement, its generation/candidate
   stamp lets the native item resume normal behavior without re-emitting a payload.
   A stale private projection without that stamp has no authority.

All native fields are serialized by the native codec. The audited serializer writes
base tags/flags before ItemEntity custom data, allowing the scoped candidate output
without changing the live object. EntityChunkDataAccess builds the native entity NBT
synchronously before enqueueing IO, so the serialization scope cannot expire before
its intended snapshot. No atomicity across player, chunk, entity and WAL files is
assumed. No missing live projection, save return, or carrier emptiness proves IO.

After the handoff, ordinary Minecraft pickup, hopper transfer, merging, despawn,
hazards and subsequent ordinary inventory persistence apply. This protocol does not
replace the engine's general post-release save semantics or resurrect consumed items.
World flush cost depends on loaded chunks/entities; headless performance and physical
power-loss acceptance have not been established by the authored tests.

## Evidence and tests awaiting manager execution

Read-only `javap -c -p` audits of the pinned 1.21.1/Yarn build.3 native JAR are recorded
with commands, exits, JAR SHA-256 and individual log hashes in the ignored worker
`review-fix/api-audit.json`. They confirm PersistentState/PlayerSaveHandler swallowed
IO failures, independent chunk/entity flushing, WorldChunk's pre-mutation boundary
and null-veto handling, native entity serialization order, and synchronous NBT
construction before async entity IO. This is API evidence, not compilation.

New unit cases use real files, fsync/rename boundary failures, corrupt/missing WALs,
identity/pending-file refusal, both player-save outcomes, capacity and independent
native region framing/external files. Native GameTests use fresh journal readers
and independent player, marker, entity-region and WAL files; they exercise partial
UUID sets in BOTH active release phases, failed retirement with old/new atomic
outcomes, repeated replay, exact components, hopper ownership, failed legacy removal,
real death/respawn after player force failure, and missing projections after final
entity force failure. Added regressions serialize actual native public-candidate NBT
without GUARD, inject missing/corrupt/generation-mismatched WAL reads, invoke native
hopper extraction and player collision, save an independent recipient, then restore
an active WAL and replay. A player regression first proves the real debit player.dat
was already saved, fails its verification, tries native/UI-source transfer into a
separately saved chest, then reopens the WAL/player/recipient files repeatedly. A
checked pre-debit abort test persists real source interference and its recipient,
then verifies no obsolete snapshot is restored or resurrected. Existing forestry/XP/keepInventory/armor/offhand/noncollectible
stone assertions remain. These tests are authored, not reported as passing.

Heavy npm/source/native execution remains manager-owned and source-review blocked.
Hosted billing is locked. Physical Minecraft/Android/Xbox and hardware power-loss
acceptance remain unclaimed. Guide rendering/PDF/package/publication remain paused.
