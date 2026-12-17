# Working professions (0.23)

A town hall enables the physical workforce. A housed managed citizen becomes Mayor; while automatic assignment is enabled, another citizen takes a missing working role at most once per minute. Existing settlements without a town hall keep their established routines. Pioneer-founded camps enable the workforce immediately. Original vanilla villagers retain their native profession and trades.

Speak to a friendly Mayor without sneaking to change managed workers’ professions, link stores, select crop/livestock/mine patterns, unlock Quarry Operators, dispatch settlement teams or order Raiders against an enemy settlement. The Mayor’s Read role catalog entry lists all 41 professions plus Village Builder, Pillager Foreman, Ordinary Resident and Caravan Crew. It is informational: only Ordinary Resident and the 41 professions can be selected as resident assignments. Builders, foremen and convoy members retain their own lifecycle. Non-trading workers also open their individual status form. Sneak interaction retains the builder controls. Manual assignments persist and are not replaced by ordinary workplace recruitment. Generated names include the role; player-given names stay unchanged. All 41 jobs have original, distinct colored coats and insignia, with gray, muted pillager counterparts.

## Real supplies and sharing

Workers have native **16-slot carried packs**. They walk to a personal workshop/home chest or a communal chest/barrel to collect supplies, then spend carried items at the work site. The town hall, granary and market provide automatic communal store candidates; the Mayor can link up to eight stores. An unclaimed container in the worker’s workplace/home can become their personal store. Explicit links use sneak interaction with a native chest/barrel within 192 blocks of town.

Players may add or remove items freely; no theft/reputation penalty is applied. Missing supplies or output room pause work. Workers return large surplus batches and carry excess from personal stores to the communal depot. Farmers retain planting supplies; other farmers can collect shared seeds. Native packs drop their contents on observed entity death under normal inventory rules. Named, enchanted, lore-bearing and custom-property items are reserved for players; ordinary supported tools preserve their actual damage.

Each terrain/inventory action records its before/after state before writes. A partial action recovers idempotently. Conflicting player edits, missing containers or changed slots pause it without replacing player changes. Quarry/pump recovery and worker journals reserve linked inventories against each other, including adjacent chest aliases. Restore a conflicting pending slot/site from a world backup before retrying; never delete a journal to force progress. Ambiguous interrupted animal/settler spawning pauses for review instead of duplicating entities.

Shop trade stock and the older autonomous builder allowance remain separate abstract systems. Most existing trading jobs still do not craft recipes from chests.

## Jobs, inputs and results

| Profession | Work and equipment |
| --- | --- |
| Mayor | Manages assignments, stores, settlement expeditions and military orders. |
| Explorer | Walks outward or toward a known unconnected settlement, discovers loaded vanilla villager clusters, and clears a one-block walking trail through short vegetation. Turns suitable dirt into path; preserves timber/structures. Never widens trails, fills water or builds bridges. Carry local logs for site markers. |
| Road Builder | Promotes a surveyed connection into a road, widens supported stretches, repairs damage and uses existing guarded bridge construction to smooth/straighten routes. Pays 3 cobblestone per ground work stamp; bridge batches use 8 cobblestone and 2 local logs. Walks to the work face before progress. Intersections receive waxed native signs with destination names, compass directions and remaining block distance; long names are abbreviated on the sign. |
| Pioneer | Takes a real supply kit and four new settlers along an explored walking trail to a marked site. Starts two small houses and a market, preserving starter tools and seeds in a depot. |
| Farmer | Keeps a dedicated 5×5 wheat, carrot, potato or beetroot plot. Uses one water bucket (returns bucket), a real hoe and crop-specific seeds/items. Harvests mature native crop loot, reserves replanting material and shares surplus. Separate workers choose different crops by default. |
| Rancher | Prototype breeding duty for nearby cows, sheep, pigs or chickens. Authorized herds, safe paddock orders, wool/egg/milk collection and recoverable native breeding custody remain planned in #50. The prototype does not establish protection for named or owned livestock; do not rely on it for player herds. |
| Lumberjack | Finds a natural tree outside protected plots and player placement records, incrementally harvests native drops/leaf blocks into the carried pack, and leaves matching custom stumps. Uses a real axe, with wear per trunk/root operation. Waterlogged trees and ambiguous structures are skipped. The player’s three-cycle tree-chop controls remain unchanged. |
| Arborist | Plants the source palette’s matching saplings/propagules at spaced soil sites. Dark/pale oak uses four saplings in a 2×2 cluster. Actual growth remains native and needs adequate soil/space/light. Does not instantly generate trees. |
| Miner | Digs a descending entrance followed by branch, gallery or straight tunnels. Places real torches every four route steps. Requires the correct real pickaxe/shovel and harvest tier, verifies native loot before breaking, wears tools, and preserves unsupported/unknown blocks. Stops beside fluid, falling material, protected sites or unloaded cells. |
| Quarry Operator | An advanced worker constructs a 7×7 outside frame (controller + 23 frame blocks), two chests and an eight-block-deep quarry. Uses actual crafted parts, refuels with coal and carries output away. The underlying quarry accepts all its supported fuels if supplied manually. |
| Town Guard | Patrols the town and uses native melee combat against nearby monsters/illagers. |
| Caravan Guard | Follows loaded nearby caravan crew and fights threats. Does not replace the convoy’s existing guards or magically transport cargo. |
| Ranger | Patrols with native ranged combat. Every accepted arrow projectile spends one real carried arrow; missing arrows cancel the projectile. |
| Raider | Follows a surveyed walking route to an enemy settlement and attacks with native melee AI. Friendly Raiders require a Mayor order; pillager Raiders can select a known friendly target. |

Quarry Operators require **10 completed additions, 24 housed managed residents, 32 emeralds and 32 iron ingots**, paid once per settlement through the Mayor. The license is distinct from the crafted machine parts and fuel. Engineers still trade machinery parts; miners do not automatically become quarry operators.

## Exploration and new settlements

Surveys follow safe, loaded ground, climb or descend one block and skip water/cliffs. They currently clear small ground vegetation, not full forests. Explorers use cardinal expeditions or a known town destination; an impassable end waits for a player to clear a route or clear/restart the work order. Clearing a work order preserves the trail and all world edits. Finished walking trails are not caravan routes until a road crew completes and audits a wider road. Existing saved roads retain their established automatic maintenance until a road crew explicitly takes responsibility; crew-assigned roads require a supplied worker nearby.

Every 48 explored steps, a broad, supported site may be registered if it is at least 160 blocks from known towns and 96 from another candidate. A local-log sign marks it. These are sampled candidates, not guarantees that every future building fits. The full builder survey still runs before construction, selects one source biome per building and preserves protected stores/plots. Road builders can mark the same recorded sites. Unknown biomes use the existing observed-material/registration rules.

The Mayor sends an idle Pioneer to an unclaimed marker. The kit is **64 source-wood logs, 128 cobblestone, 32 bread, 24 white wool, 1 chest, 1 iron pickaxe/axe/shovel/hoe each, 16 torches, 16 wheat seeds, 8 oak saplings and 2 water buckets**. It must fit the Pioneer’s real pack. Four settlers assemble: Farmer, Lumberjack, Miner and Arborist. They walk the saved trail together and pause for unloaded/missing companions or blocked paths. The kit funds initial construction; remaining food, tools and seeds stay in the starter depot. The camp’s first Farmer starts with wheat to match the seed kit; after unloading and receiving a home, the founding Pioneer can become Mayor. The world limit remains 24 managed settlements. A founding token prevents duplicate camps on retry. Camp beds/markets use existing saved designs and standard biome/safety surveys. A sampled site can still need clearing. Before founding funds are spent, the worker form can cancel an expedition: supplies remain in the pack and surviving settlers can join their origin town.

## Loaded-area and combat limits

This system never force-loads chunks or teleports workers. Only invisible native navigation targets move. Terrain jobs, physical travel, recruitment, breeding and combat require loaded actors and terrain; accompany expeditions beyond the simulation distance. A shared pass handles at most 16 workers, 2,048 block reads and four world/inventory operations per second. The existing saved-time autonomous **building allowance** continues separately; this is not offline terrain excavation or animal simulation.

Native AI determines actual pathfinding, target selection and combat. No tactical army control, siege weapons, armor supply chain or guaranteed combat outcome is claimed. Most peaceful workers stop at night; military roles continue patrolling. Do not treat the new native coats, navigation, crop growth, baby events or combat as device-accepted until the Minecraft/Android/Xbox checks are recorded.

## API evidence

The implementation uses Microsoft’s stable [native inventory rules](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/entityinventorycomponent?view=minecraft-bedrock-stable), [tool-aware loot generation](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/loottablemanager?view=minecraft-bedrock-stable) and [follow-mob navigation](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitygoals/minecraftbehavior_follow_mob?view=minecraft-bedrock-stable). Baby creation uses the native `minecraft:entity_born` event in the [Mojang sample cow definition](https://github.com/Mojang/bedrock-samples/blob/main/behavior_pack/entities/cow.json). Mock tests verify orchestration and conservation; native acceptance remains separate.

## Infrastructure upgrades (0.27)

Road Builders use linked real stock to improve finished local paving and construct/enhance public lantern posts and light pavers. New earthwork needs labor, finished roads consume actual paving blocks, and repairs preserve their saved grade. The Mayor can pause automatic upgrades; a worker profile lists its current upgrade supplies. See [progression, crafting and recovery](INFRASTRUCTURE_UPGRADES.md).
