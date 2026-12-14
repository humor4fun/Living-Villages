# Autonomous and rival settlements

Version 0.14 lets friendly villages and hostile pillager settlements develop without player deliveries. It is deliberately slower than helping the builder directly.

## Local development

Autonomous growth is on by default. Every minute of nearby active simulation earns up to four logs, eight common masonry, two wool and four sand as construction credit, bounded by the current request. This is an abstract village production allowance; the script does not steal supplies from chests or harvest player terrain. Special fittings accrue more slowly. Existing credit and player donations remain village-wide and survive project changes.

An ordinary project needs at least **20 minutes of active development**, and a mega-project at least **two active hours**, before automatic contributions can finish its request. Timings assume the normal 20 ticks per second; a slow server takes longer. Large requests can take longer at the fixed production rates. Until that minimum, one last requested unit stays outstanding. Players can supply it, or fund the whole request, to start sooner. Once funded, the same visible builder walks out and constructs the building in layers. The minimum affects local funding, not player construction time.

If no commission is selected, the planner prioritizes housing when beds are scarce, then workplaces and variety. Eligible mega-projects can be selected after every fourth addition. A player-selected commission stays selected. The planner never replaces it, withdraws surplus donations, starts two world construction jobs, bypasses a landmark gate or spends player inventories. New sites must pass the ordinary footprint, source-biome and terrain checks. A blocked project retries after five nearby active minutes; it does not forcibly clear the obstruction.

The **Autonomous growth** button in a friendly builder's menu pauses/resumes local production and automatic project selection. Existing credit remains. Manual deliveries, recruitment and player-funded construction still work while autonomous production is paused. Population starts at 32 managed residents, rises to 48 at ten additions and 64 at twenty if no explicit target was chosen. A player's explicit 16/32/48/64 target always takes precedence. Pillager towns default to 64, subject to the shared admission budget.

## Loading and saves

Growth only advances while a player is within the settlement's 96-block activity radius and Minecraft loads the required plots, residents and builder. There is **no offline growth or forced chunk loading**. Leaving, reloading the world, a large timer gap and pausing construction do not award catch-up production. A server must run and the settlement must remain active. This is autonomous local gameplay, not a simulation of every unvisited village in the world.

Progress, pulse remainder, commission, supplies and retry state are saved with the town. Clocks restart on first observation after reload, preserving earned progress without counting absent time. Production/save failures restore the prior in-memory state. Existing journaled construction retains its full rollback/restart behavior.

Villages now support up to **64 additions**, subject to clear plots and record budgets, while retaining 64 managed residents per village and the 128-loaded-resident admission budget. Large town records use content-addressed chunks written before their reference is published; old small records and separate terrain journals remain readable. Missing/corrupt referenced chunks stop loading rather than reconstructing or discarding progress. Newly loaded towns can temporarily exceed the admission budget collectively; it stops additional spawning rather than culling existing people.

## Pillager settlements

Approach a cluster of at least three vanilla pillagers within 32 blocks near a tall manufactured timber/masonry outpost. The bounded survey must recognize an outpost anchor. A roaming patrol alone does not found a town, and an outpost within 160 blocks of an already tracked settlement is not registered again. Existing friendly villages never randomly change allegiance.

This is a heuristic based on loaded actors and blocks, not a universal vanilla structure-location API. A suitable player-made tower with pillagers can qualify; sparsely populated, unusually shaped or unloaded outposts can be missed. Registration preserves the existing native pillagers and buildings. Initial hamlet/growing/established additions vary deterministically as they do for friendly settlements.

New hostile construction uses a **Pillager Foreman** and persistent **Pillager Settlers**. They use native pillager visuals with original behavior definitions. Settlers have daytime work/evening/night movement and the same bed reservations and population limits. Their specialist labels do not expose a friendly trade screen. Idle foremen and settlers use melee attacks against players, villagers and iron golems; foremen prioritize construction while on duty. They do not become custom raid captains or summon new raids.

Pillager towns select, fund and construct from the same catalog, including all 35 mega families and their three layouts when eligible. No friendly villager or merchant is spawned by their housing or workshops. Players can inspect the settlement and plaques, but hostile project, donation and population controls are read-only.

Observed deaths remove managed residents and registered original founders. Once all registered founders, managed residents and the foreman have died, the settlement is marked **defeated**. Added buildings, supplies and loot remain, while autonomous growth and addon recruitment stop. Unloading an actor is never evidence of death. A foreman killed while other tracked residents remain can be replaced; normal vanilla outpost respawns remain controlled by Minecraft. Defeat does not convert a town to a friendly village.

Native combat, textures, navigation, trading coexistence and real device performance still require [Minecraft, Android and Xbox acceptance](TESTING.md). Primary component references are [Mojang's pillager behavior sample](https://github.com/Mojang/bedrock-samples/blob/main/behavior_pack/entities/pillager.json) and [client entity sample](https://github.com/Mojang/bedrock-samples/blob/main/resource_pack/entity/pillager.entity.json). Existing vanilla definitions are not overridden.
