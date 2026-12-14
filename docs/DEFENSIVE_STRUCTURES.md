# Buried refuges, moated grounds and door controls

Version 0.22 adds three building families, each with three distinct layouts. Choose them through the usual builder menu; they also participate in autonomous friendly/pillager development. These are new designs, not alterations to existing buildings.

| Family | Layouts | Distinct spaces |
| --- | --- | --- |
| Underground bunker | Buried shelter; Long supply bunker; Deep command bunker | 8–12 buried rooms plus two surface lobbies; 2–3 buried levels |
| Survival vault | Seed preservation vault; Community survival refuge; Deep archive vault | 12–24 buried rooms plus two surface lobbies; 3–4 buried levels |
| Moated fortress | Water-ring hall; Garden citadel; Twin-bridge refuge | Great room, treasury, kitchen and library/storehouse; two controlled gateways |

Refuges have independent front and rear surface entrances, with guarded ladder shafts reaching every buried level. Most rooms sit below the entry ground, beneath a planted earth cap. Food, medical, sleeping, workshop, record and supply spaces receive the existing seeded furnishings and one-time room/biome chest supplies. Beds are usable by players but excluded from automatic villager housing: villagers cannot operate the iron-door buttons or reliably use these ladder shafts. Oxygen, air filtering, food growing and apocalypse events are not simulated.

Plots use the existing basement excavation rules and durable construction journal. Natural soil/stone may be excavated below the entry level; ores, liquids, inventories, unsupported foundation cells, unloaded blocks and world bounds reject the site. Both surface exits need clear, supported outside approaches. No terrain outside the complete footprint is paved or excavated. Ordinary blast reinforcement remains available and stackable; a vault is not indestructible.

Fortress footprints include their entire lined two-block-deep moat, planting, fence barriers, and front/rear guarded bridges. A single saved source biome determines shell and landscaping, including on borders. Water is placed only if the source-filtered material sample observed water; otherwise a dry ditch replaces it. This rule also works for unknown biome IDs without a hard-coded biome allowlist. Existing source snapshots remain valid; missing optional water observations mean a dry moat for these new designs.

Construction finishes the retaining walls, ground, bridge decks and attached fixtures before placing water in one bounded final batch (at most 1,024 liquid cells), so fluid ticks cannot pre-fill still-pending journal cells. The same ordering is used for a walking builder, initial generation and recovery placement. This prevents intentionally filling an unfinished basin; native fluid-update acceptance still needs a Bedrock playtest.

Perimeter iron doors have **stone buttons on both sides**, attached to a full wall block adjacent to the lower door half. Buttons open them briefly. There are no perimeter pressure plates or hold-open levers. Interior bunker/vault wooden doors have pressure plates; their signals do not reach the distant perimeter controls. Mobs can activate pressure plates, and an enemy can follow a player through an already open entrance. These are physical controls, not hostile detection or player permissions. Standard villagers are not assumed to press buttons. The distinction follows the [official redstone guide](https://learn.microsoft.com/en-us/minecraft/creator/documents/redstoneguide); block states use the [official Bedrock block listing](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/vanillalistingsreference/blocks).

The [illustrated guide](../guidebook/index.html) includes refuge cutaways, moat layouts, a door-control chapter and profiles for all three structure families. All 528 published version-2 friendly/pillager layouts are checked against hashes from commit `d9b4be7`; older geometry fixtures, saved layouts, inventories and pending construction recovery remain covered separately.

Native Minecraft rendering, redstone signals, fluid behavior, mob navigation, Android and Xbox split-screen acceptance remain pending. Automated geometry and mock-engine checks do not establish those results.
