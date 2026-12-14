# Living Villages design

## Accepted direction

Discover villages at different stages of development, then help them grow. The main reward is seeing a familiar settlement change: buildings, residents, businesses, visitors and eventually distinctive local stories.

Family multiplayer is central. Construction goals are village-wide. Players contribute together; a child joining later should see the same progress and buildings. Touch controls, controllers and Xbox split-screen are target acceptance cases, not assumed verified compatibility.

## First prototype

The add-on observes vanilla villages when players approach. A deterministic coordinate hash gives each newly encountered village a starting target of zero, one or two completed projects. It builds those initial additions only on suitable plots. A failed site search leaves the village at its actual completed stage. Starting variation is not tied to player reputation.

The suggested sequence begins cottage → market → inn, but the builder catalog lets players choose among 127 selectable designs across 41 building types. Every village gets a resident builder from the start. Shared deliveries automatically dispatch him when the goal is funded. The visible loop is collect → deliver → watch him walk out → watch the building take shape. Donations are capped at remaining needs. Named, enchanted and lore-bearing inventory items are excluded.

Construction is bounded: a hard 90,000-cell design ceiling (current designs are smaller), one construction job at a time, a yielding 24- or 32-candidate site search, and no forced chunk loading. A temporary ground marker outside the footprint gives native `move_to_block` navigation a destination. Walking has a 90-second timeout and no teleport fallback. Construction clears plants, adds solid layers at one-second intervals, then places beds, doors, ladders, gates, bells and lighting after supports exist. Ordinary failures roll back owned edits and arrivals, preserve player changes, and keep contributions.

## Building variants and town planning

The original four blueprints remain stable so prior footprints and terrain journals can be interpreted correctly. Completed structures and active jobs persist both building type and variant. The chosen project is also persistent; changing it retains village resource credit. Duplicate exact designs are rejected, and the prototype caps added structures at 16 per town. New discoveries choose their first cottage and market variants deterministically.

Workshops include a purpose-specific workstation and tools: blast furnace/anvil forge, smithing table/grindstone repair shop, fletcher bench and tailor loom. Trader designs include an open stall, an enclosed store, and a store with a rear living area. Forge and workshop types also offer rear-home variants. Wells provide a civic structure rather than another house.

Housing and employment are independent planning addresses. Standalone workshops can plan employment for an existing housed resident; new workers require an available bed. Attached homes prefer a bed in the same building. Assignments survive unload/reload and do not duplicate staff. Actual native POI claims are not forced by these records. Existing native trade/profession state is preserved; new workers use verified vanilla profession events. Custom merchants still need a commute/sleep routine. An NPC repair service is separate future work; normal anvils/grindstones are supplied now.

Town records are stored separately under a small village registry so a world with many expanded towns stays within each dynamic property's string limit. Schema-1/2/3/4/5 saves migrate on load to schema 6, with legacy blueprint IDs and surplus supplies retained.

## Expanded architecture, terrain and contents

All active structure types have three to five designs. Shared components generate enclosed rooms, corridors, stairs, supported ladder shafts, roofs, courtyards and purpose-specific furnishings. A generated compact index holds counts, dimensions, bed/work positions and material summaries; catalog menus, housing and reinforcement pricing use these facts instead of generating every mansion's cells. Actual voxel plans use bounded caches. The generator/check command proves that facts match the construction source.

Ten new house styles and new cottage designs have at least two connected rooms and one to six floors. Large estates meet the room/floor ranges in [CATALOG.md](CATALOG.md); room counts exclude corridors and stairs. Castle families compose a mandatory great/throne hall and treasury/storehouse with variable corner towers/spires and optional wings. Layout seeds persist in projects, pending work and completed buildings. Three-dimensional navigation tests cover every new design, with repeated castle seeds and every chest's access/lid clearance.

The entry level can sit four blocks above the minimum construction Y for a basement. Surveying resolves origin from the front approach's surface. Basement excavation accepts ordinary natural soil/stone under that level; hillside templates additionally accept it behind the clear entrance. Ores, logs, liquids, containers and recognizable crafted blocks are excluded. A stone-only player construction can still resemble natural terrain; history is not fully knowable. Footprints and approach checks remain fixed-orientation and do not reshape terrain outside the recorded volume.

Capture, terrain encoding, clearing, mutation, verification, rollback and restart restoration use yielded jobs. Clearing checks that captured terrain still matches before excavating, preserving intervening player edits. Large terrain journals are content-addressed, checksummed and divided into 8,000-character dynamic properties before publishing the town reference. Failed partial writes leave the prior committed journal readable; known obsolete shards are removed only after the new town commits. Each town still has a 30,000-byte record guard. No forced chunk loading is used.

Decoration version 1 is applied only to newly commissioned plans. Historical completed buildings and interrupted jobs retain version 0 and unchanged geometry. New plans gain safe chest positions and room rugs without blocking furniture or floor access. A deterministic original loot table combines room purpose and the saved biome palette. Supplies are stocked after the building commits, one container per yielded step; a claimed-container list is persisted before each synchronous native inventory fill. Empty-chest write failures roll back and retry; occupied/broken chests are claimed without replacing player content or blocks. Claims prevent reinforcement/reload refill exploits. A crash between claim and fill can leave supplies absent, rather than duplicated.

The new buildings provide physical spaces and existing native/custom workplace behavior; medical treatment, pet commerce/population management, classroom schedules and restaurant service are separate future systems. Schematics in [previews/catalog.png](previews/catalog.png) show actual cells with approximate rendering, not engine validation.

## Biome materials and compatibility

Canonical geometry stays unchanged. A palette transforms material roles for all designs, including matching doors/fences/gates, while preserving functional fixtures and block states. Biome IDs/tags select a profile; unfamiliar names can fall back to nearby logs/leaves or tagged terrain. Fourteen built-in profiles use vanilla materials. Optional script events register namespaced palettes, cost recipes and prioritized rules; no biome definitions or vanilla entity files are overridden. The exact contract and bounds are in [BIOME_COMPATIBILITY.md](BIOME_COMPATIBILITY.md).

Center sampling provides a preliminary estimate. Surveying pins the actual plot's palette and recalculates its request before spending credit. A larger request waits for another delivery. Completed buildings, pending jobs and prepared projects persist complete palette snapshots. Schema-3 migration assigns null palettes to old jobs/buildings so recovery uses their original materials, even if the new biome rules differ. Town records have a 30,000-byte UTF-8 guard.

## Civic and defensive structures

Guard stations add two- or four-bunk housing with storage, not guard entities. Timber/stone lookout towers have backed ladders and viewing platforms. Palisade and stone wall sections provide barriers; stone battlements and gatehouses have ladder access. A separate 15×15 walled courtyard provides a complete small enclosure with an operable gate. Town squares add a bell or contained fountain, paved paths, benches and lighting. New armories offer one-time equipment/supply caches and a vanilla armorer workplace, with a one-iron-block contribution for the reinforced design.

These additions do not implement combat guards, patrol routes, alarms, raid control, whole-town perimeter generation, wall-piece snapping or automatic gate operation. Existing plot spacing keeps independent wall sections separate; the courtyard is the only complete enclosure in this slice. New guard logic and connecting perimeter layouts should be designed and tested independently rather than implied by a decorative structure name.

Run-length encoded original terrain is saved before any construction edits. After a save/reload, an interrupted job restores that terrain when the site is loaded, retains the contributions, and restarts. An invalid journal fails closed. This is recovery support, not a transaction guarantee against every possible process crash or external world edit.

## Stackable reinforcement

The builder offers a second resource loop for completed add-on buildings: select a building, contribute common supplies, and apply another reinforcement level. Donations are shared per building and independent of new-project credit. Each paid level uses 10% of that saved design's timber and common-masonry recipe equivalents, rounded down; no special ingredients are charged. The final contribution applies a level immediately. A separate builder walk/hammer sequence is not yet implemented for reinforcement.

A building's extra durability is a pool of block-destruction points. Each level adds the count of its authored non-air/non-water cells to both capacity and current durability. Repeated upgrades add linearly without a low tier cap, bounded by safe-integer arithmetic. Existing wear stays spent. The original plains cottage has 376 points per level and costs 9 logs plus 3 common masonry. This is an added reserve rather than an invented native building-health value.

The stable explosion-before event filters matching authored building blocks out of the impacted list while reserve remains, at one point per unique protected coordinate. Other blocks and entity damage retain native explosion behavior. Exhaustion partway through an event lets subsequent blocks through in the engine's supplied order. Only the material at its saved design coordinate is checked; ordinary player additions and mismatched edits are excluded. Same-material replacements at an original coordinate inherit that coordinate's coverage. Block states are not compared, so opening a door does not remove its coverage.

Before-event spending is reserved in memory immediately, preventing overlapping same-tick explosions from reusing durability. The next tick commits accumulated spending and saves it; transient save failures retain already-spent in-memory points and retry. A setter failure does not consume reserve. A concurrent paid level preserves both the new points and deferred blast wear. The callback builds a chunk index using cached canonical bounds and only resolves material plans for buildings touched by the blast. There is no global tick scan over every building block.

The existing resource safety rules apply to reinforcement: only outstanding quantities are taken, named/lore/enchanted stacks are excluded, failed ordinary inventory/save operations restore resources and the prior record, and stale confirmations cannot silently pay for a subsequent tier. Reinforcement is available at the 16-building limit. Schema 5 introduced per-building level, durability and partial donations; schema 6 preserves those fields and adds versioned decoration and layout seeds. Existing construction journals and tree journals are unchanged.

Fire, lava, manual mining, piston changes, mob door breaking and direct scripted edits remain outside this prototype's blast-durability hook. Reinforcement does not repair missing blocks, protect residents or convert vanilla buildings into tracked structures. Other packs that cancel or rewrite explosions after this handler require integration testing. Save/crash atomicity is subject to the same world-edit/property limits as the rest of the prototype.

## Low-cost growth economy

The user's preferred loop is resource gathering for an NPC builder, who supplies most of the actual materials. Requests target **25%**, rounded down, of each requested recipe-equivalent material. All ordinary projects ask only for logs, common masonry, wool and/or sand. Supported full masonry blocks count as interchangeable units, stored under the existing cobblestone credit key; this preserves old deliveries while keeping local stone useful. Compatible wood species and wool colors are pooled so nearby resources count. Full blueprint recipes, including bed/door halves, determine costs; they are not arbitrary fixed prices or percentages of placed air cells.

The village pays for all remaining materials, decorative ingredients, and fuel. The optional enchanter's lodge adds books, one amethyst block and two obsidian. The reinforced armory adds one iron block, corresponding to a quarter of its four iron-block accents. These costs stay at or below 25% of corresponding blueprint materials. No diamonds are requested. Version 0.1 contributions migrate into the new categories and surplus is carried into later village projects.

## Tree-capitation

Whole-tree harvesting makes gathering builder supplies practical. A player can begin at any recognized log or branch. Three completed native mining intervals are required, measured from the first native start/break pair; repeated server callbacks cannot turn into three instant hits. Partial cancellation, target or tool changes reset progress. The third completed mining interval accepts the harvest. All native breaks are cancelled, preventing a native drop from the retained base. The script checks the same held tool again on the next tick and applies one durability use, with an Unbreaking chance; a separate stump cut applies another use. A tool switch before the deferred commit aborts the harvest. This is three mining cycles, not a native mining-speed override or a post-break delay; actual held-button and crack-animation behavior remains a device acceptance item.

Stable start/cancel events require `@minecraft/server` 2.9.0, shipped with Bedrock 1.26.40. That raises version 0.5's minimum engine to [1,26,40]; server-ui remains on stable 2.0.0. Existing entity/block format versions remain unchanged.

Recognition flood-fills matching wood and mangrove roots, verifies soil roots and a natural canopy, rejects protected or placed timber, and assigns leaves by distance to competing trunks. This avoids following a connected leaf canopy across a whole forest. Multiple separate ground-root clusters are conservatively rejected; a two-by-two trunk is accepted. Surveys and per-tree block counts are bounded and yielded across a scheduled job.

The deliberate reward rule is one item per harvested natural leaf block **plus** native ordinary leaf loot. Bulk drops use LootTableManager without a tool, so species probabilities apply but bulk Fortune/Silk Touch effects are not implemented. Native cocoa age and hanging propagule state are retained for loot generation. Drops are grouped by item type and spawned near the stump. Player-placed leaves are preserved, and placed logs are tracked in small persistent 16×16×16-section bitsets. These records start when the pack is active; old structures still rely on heuristics and saved builder footprints.

On acceptance, a compact per-job journal records harvested tree parts and retained stump coordinates/source states. One soil-supported base layer remains as matching vertical logs; a mangrove uses its nearest grounded root as one mangrove-log stump. Persistent species bitsets mark stumps. Their next ordinary-speed Survival cut is intercepted to drop five matching planks and no log; Creative/Adventure behavior stays native. Placement/break events clear old stump rewards. Stump cuts restore the block and remove partial items on ordinary failures.

After the journal is committed, each batch removes matching, still-unprotected blocks, spawns grouped drops, then checkpoints. On ordinary failure the batch is restored and its partial drops removed; on reload, already-removed blocks do not pay again. Unloaded batches wait without force-loading chunks. Tree jobs reserve their coordinates against duplicate player harvests. Limits and snapshot checks remain prototype safeguards, not a guarantee against every external world mutation or save failure.

## How the Copilot notes influenced the direction

Keep the useful division into roles, events, progression and variety, but prioritize visible village variety over an eight-profession implementation. A house with residents and a market with a visitor make a stronger first family playtest than a large profession catalog.

Custom entity trade tables are supported, but a custom builder with trades is different from extending every built-in profession, bed, job-site and reputation behavior. The prototype uses a separate builder entity with five trades and explicitly retains vanilla villager AI for ordinary residents.

Structure placement is also distinct from modifying the existing vanilla village generator. Microsoft's Jigsaw overview says villages use a legacy system that cannot be modified through those JSON definitions. Custom placement after discovering a village is the current prototype route. Plot terrain matching and biome palettes are now implemented, with conservative fallback and an explicit extension contract; rotations and broad terrain reshaping remain future work.

## Next design candidates

1. Test building placement and the contribution loop on real Android hardware and Xbox split-screen. Tune costs with the kids.
2. Add path connections, plot previews, rotations and broader terrain adaptation. Avoid initial additions appearing visibly in front of players.
3. Add food and protection projects, with small unusual-material costs on special buildings. Extend the current building-choice menu with village-specific requests and unlocks.
4. Add distinctive builder/chef/visitor art and restocking before adding more roles. A vanilla fisherman already exists; use new roles where they change play.
5. Add a noticeboard and short cooperative requests. Track reputation per player **and per village**, with fair attribution for group defense and curing events; a single global `village_rep` score would conflate settlements and players.
6. Add festivals and more visitor types after baseline performance and multiplayer behavior are proven. Keep populations and effects capped.

## Primary sources checked

- [Jigsaw structures overview](https://learn.microsoft.com/en-us/minecraft/creator/documents/structures/introductiontojigsawstructures?view=minecraft-bedrock-stable): describes custom structures and notes the legacy vanilla village limitation.
- [Trade table component](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitycomponents/minecraftcomponent_trade_table?view=minecraft-bedrock-stable) and [economy trade table component](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitycomponents/minecraftcomponent_economy_trade_table?view=minecraft-bedrock-stable): custom entity trading capabilities.
- [Script API versioning](https://learn.microsoft.com/en-us/minecraft/creator/documents/scripting/versioning): use stable APIs where possible.
- [Mojang's wandering trader behavior sample](https://github.com/Mojang/bedrock-samples/blob/main/behavior_pack/entities/wandering_trader.json): reference for home restriction, movement and trading component combinations. The prototype does not copy its full entity definition or package its textures.
- [ActionFormData](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server-ui/actionformdata?view=minecraft-bedrock-stable): built-in button forms and screen cancellation behavior.
- [Move to block behavior](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitygoals/minecraftbehavior_move_to_block?view=minecraft-bedrock-stable): native navigation to a target block with search range and arrival radius.
- [Mojang's villager behavior sample](https://github.com/Mojang/bedrock-samples/blob/main/behavior_pack/entities/villager_v2.json): native armorer, toolsmith, fletcher, shepherd and librarian profession events. The engine's shepherd event is spelled `minecraft:become_sheperd`.
- [Bedrock 1.26.40 creator notes](https://learn.microsoft.com/en-us/minecraft/creator/documents/update1.26.40?view=minecraft-bedrock-stable), [server changelog](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/changelog), [mining start](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/playerstartbreakingblockafterevent?view=minecraft-bedrock-stable) and [mining cancel](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/playercancelbreakingblockafterevent?view=minecraft-bedrock-stable): stable 2.9.0 timing hooks and supported event data.
- [Dimension biome lookup](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/dimension?view=minecraft-bedrock-stable) and [BiomeType](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/biometype?view=minecraft-bedrock-stable): stable biome identifiers and tags.
- [Item durability](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/itemdurabilitycomponent?view=minecraft-bedrock-stable): scripted damage and Unbreaking-aware damage chance.
- [ExplosionBeforeEvent](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/explosionbeforeevent?view=minecraft-bedrock-stable): modifying the impacted block list for reinforcement without cancelling the whole explosion.
- [Block inventory](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/blockinventorycomponent?view=minecraft-bedrock-stable), [vanilla block listings](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/vanillalistingsreference/blocks), [native item identifiers](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/vanillalistingsreference/items?view=minecraft-bedrock-stable), and [yielded job guidance](https://learn.microsoft.com/en-us/minecraft/creator/documents/scripting/system-run-guide?view=minecraft-bedrock-stable): chest access, current block states and bounded engine work.
- [LootTableManager](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/loottablemanager?view=minecraft-bedrock-stable): generation of native block drops from captured permutations.
- [Console development via Realms](https://learn.microsoft.com/en-us/minecraft/creator/documents/gettingstarted), [Marketplace Partner Program](https://www.minecraft.net/en-us/partner), and [official PC platform listing](https://www.minecraft.net/en-us/store/minecraft-java-bedrock-edition-pc): distribution and Mac limitations.

Public documentation is sufficient for a prototype, not an assertion of Marketplace acceptance. Submission-specific requirements need confirmation through the partner/publisher workflow when that stage is reached.
