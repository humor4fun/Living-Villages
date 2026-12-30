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

For assigned Lumberjacks, use `/livingvillages timber <worker>` while looking at the lowest log. This orders one tree on a dry, isolated renewable work site within 96 blocks of the settlement. Player forestry keeps its larger survey above. Both worker editions require a single vertical trunk, a connected nonpersistent matching crown, an empty outer ring, at most 80 occupied cells and a clear supported western approach. A loaded survey spans seven by seven blocks, from the root through nine blocks above it. Placed log and sapling records protect known player timber, including new plantings recorded since this change. Earlier unmarked planting origins cannot be inferred from natural growth.

The order records source positions and block states. A living housed worker must reach the stand with a real ordinary axe and capacity for all output in the pack and linked storage. Leaves are paid before descending logs, the root becomes a stump, and one axe use pays for the whole fell. The resident walks the drops to the linked chest or barrel. The stump stays until a player removes it. A housed Arborist spends a matching carried sapling at the cleared root or accepts the player's matching replant. Clear an old order to discard a legacy search or withdraw a planting request after delivery. Legacy work data remains readable and cannot confer a new harvest authorization.

Java uses a bounded synchronous server action and actual entity pack, then saves delivery intent and the Arborist request in worker NBT. Native cross-chunk crash ordering still needs verification. Bedrock reuses the native inventory carrier for a single bounded crown, including before/after permutations, payment and recovery. It requires whole-stack return space and commonly pauses earlier than Java. A native receipt interrupted after an edit keeps its returns staged. Resolve changed work faces in place. The independent construction survey owns every commissioned tree and remains subject to its own verification gate.

Java honors explicit `keepInventory=true`: it does not make an additional grave.
Bedrock's grave runtime uses that rule internally to retain the death inventory
before native container transfers. Both editions retain XP levels and fractional
progress; Java copies the recorded fields through the native respawn event and
suppresses death XP orbs, including with an empty inventory. Grave payloads use
native registry-aware inventory NBT, preserving all components, armor and offhand.
Legacy grave fields and capture records remain readable.

Checked grave persistence is specified in [JAVA_GRAVE_DURABILITY.md](JAVA_GRAVE_DURABILITY.md).
The full native payload remains in a dedicated fsynced WAL while blocks and guarded
entities are projections. Player debit and legacy adoption require receipts read
from forced native files. Release candidates are saved and verified while live
items remain locked; only checked WAL retirement enables native pickup. Both active
release phases recreate missing UUIDs instead of retiring unverified custody. A
storage error pauses the protocol and preserves source/reserved data for restart.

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
