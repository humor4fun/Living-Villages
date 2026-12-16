# Native forestry and death recovery contracts (#11)

Java 1.21.1 uses the Bedrock forestry bounds (512 logs/roots, 2,048 leaves,
256 attachments, 24-block horizontal and 48-block vertical survey extents,
65,536 survey cells). Diagonal branches and mangrove roots connect. A matching
nonpersistent canopy, recognized soil and a compact grounded trunk are required.
Recorded player logs, protected settlement cells, adjacent construction, unloaded
chunks, custom/stripped/Nether wood and over-limit trees fail closed to ordinary
native mining. Foliage belongs only to the strictly nearer surveyed trunk;
equidistant leaves and persistent player leaves remain. Cocoa, hanging propagules
and connected vines use native loot. Waterlogged player-harvested foliage restores
its fluid; workers continue to reject wet work faces.

Java Survival takes one continuous native break at one third normal progress,
including bare hands. Bedrock uses three completed native intervals. Java caches
the timing probe for at most twenty world ticks but re-surveys before mutation.
The held stack receives one native `postMine` use (including native durability,
Unbreaking and sword wear), independent of tree size. Leaf blocks are guaranteed
in addition to ordinary unenchanted leaf loot when tile drops are enabled.
Every soil root becomes a matching existing stump, whose existing native loot
remains two planks. Java 1.21.1 supports eight Overworld woods; pale oak does not
exist in that version. Birch is the authored catalog fallback, not a claim of
natural pale-oak recognition. No item/block IDs or pack UUIDs change.

Lumberjacks use the same survey, a real axe, sufficient native pack space and
loaded, unprotected, unchanged block targets. Saved signatures use names and
properties rather than transient registry numbers. Old saved tree jobs remain
readable and conservatively check their remaining log targets. Workers do not
receive free tools, supplies or storage access changes.

Java honors explicit `keepInventory=true`: it does not make an additional grave.
Bedrock's grave runtime uses that rule internally to retain the death inventory
before native container transfers. Both editions retain XP levels and fractional
progress; Java copies the recorded fields through the native respawn event and
suppresses death XP orbs, including with an empty inventory. Grave payloads use
native registry-aware inventory NBT, preserving all components, armor and offhand.
Legacy grave fields and capture records remain readable.

Capture reserves native payloads durably, clears/saves the player with a receipt,
then materializes and flushes a matching-token stone before retiring its outbox.
Unavailable dimensions/chunks wait. Occupied targets are retired and surveyed
again without overwriting their occupants. Forced marker removal returns custody
to the outbox; a matching old marker on replay is authoritative, avoiding a second
payload. Original owner/death labels survive relocation.

Release requires a dry supported cell with headroom and no damaging floor. A saved
release plan assigns each native item entity a UUID before spawning. Staged items
cannot merge, despawn, take damage, fall or be collected; a native hopper mixin
also prevents hopper collection (pickup delay alone does not protect against it).
The world flushes staged native entities before clearing/flushing the grave's
inventory. Only then are entities unlocked, flushed and the receipt/marker retired.
Replay reuses UUIDs and preserves ambiguous/interfered-with custody for inspection.
A displaced staging marker carries its release plan into recovery. Released items
resume normal pickup, despawn and hazard behavior. There is no collectible stone.

The native GameTests exercise woods, tools/hands, leaf blocks, stumps, construction,
soil, persistent/foreign canopy, placed/protected timber, save reloads, native
components, keep-inventory, occupied materialization, displacement, safe release,
staged UUID replay, hopper guards and XP respawn semantics. These tests require
fresh manager-run compile/unit/server evidence; source presence is not a pass.
Local Bedrock mock regressions and native headless results remain distinct from
physical Minecraft, Android, Xbox and hosted CI acceptance.

Authored illustrated guide instructions were manually reviewed against these
contracts. Rendering, PDF, packaging and publication remain deferred under the
current user policy. No geometry changed, so catalog generation is not required.
