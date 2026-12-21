# Living Villages

A Minecraft settlement project for Bedrock and a native Java/Fabric preview for Mac: discover villages, contribute supplies and help them grow together.

The prototype includes 273 selectable designs across 89 building types, with 3–5 designs per type, 41 professions, working field crews and gradual population growth, plus whole-tree harvesting and craftable quarries/pipes to help gather and move resources. Every village has a resident builder who collects a small share of the materials, walks to the site, and builds in stages. Development and contributions belong to each village and are shared by all players in the world.

Version **0.30.0** makes every building family available from the start, including all landmarks, in Bedrock and the Java preview. Choose a design, supply its materials and find a suitable plot. Existing settlements, selected projects and construction recovery remain compatible.

Version **0.29.1** fixes the reinforcement page footer overlap in the guide. Layout checks now wait for the artwork to decode and verify print plus desktop, tablet and narrow browser widths. Reinforcement still protects original building blocks from explosions and leaves ordinary mining unchanged.

Version **0.29.0** adds real clinic treatment in both editions: a resident Healer restores up to four hearts, free, with a 30-second patient cooldown at an intact attended clinic station. Juice houses, orchard juice gardens and juice cellars replace the previous drink-themed labels; new refreshment supplies contain fruit, honey and bottles. Existing layout identifiers, buildings, recovery journals and inventories remain compatible. See [clinic controls and rules](docs/CLINICS.md).

## Downloads and editions

The [public releases](https://github.com/humor4fun/Living-Villages/releases) contain the Bedrock import, Java mod, Mac test kit, illustrated guide and checksums. The source repository is public. Neither edition is a Marketplace-approved release.

| Device / edition | Download and status |
| --- | --- |
| Android / Windows Bedrock | `.mcaddon`; both packs required. Full prototype described below; retail/device acceptance pending. |
| Mac / Java | Native Fabric JAR or Mac kit. Minecraft 1.21.1, Loader 0.16.14, Fabric API 0.116.1+1.21.1. See [installation and exact preview differences](docs/JAVA_EDITION.md). |
| Xbox Bedrock | Marketplace publishing and Xbox split-screen acceptance remain pending. Public GitHub downloads are not an Xbox Marketplace listing. |

Version **0.28.0** adds the native Java preview and an edition-aware, more visual guide: ingredient artwork, building footprint/floor/room facts, differentiated worker profiles, a shorter alphabetical index and hierarchical PDF bookmarks. It also fixes one-time stocking for current decorated Bedrock rooms without refilling player-owned containers. The Java preview supports the shared 273-layout catalog, builders, native workers, quarries/pipes, stumps and graves; roads, caravans, pillager settlement development and several other Bedrock services still await a Java port.

Automated Bedrock checks use a mock engine. Java checks additionally launch a real headless Minecraft 1.21.1 server; graphical Mac playtesting is separate. The [publisher handoff](docs/PUBLISHING.md) identifies two relevant publishers and includes a draft inquiry. No application or contract has been submitted.

## Buildings with character

Version 0.27.1 increases the light-paver recipe to **16 pavers** from four stone bricks and one glowstone block, making village lighting cheaper. New builder recipe-equivalent bills use the reduced cost; completed buildings and contributed materials remain intact.

Version 0.27 lets Road Builders improve completed roads as better supplies arrive: local earthwork can become cobblestone, smooth stone or bricks, while supplied lantern posts and light pavers enhance basic torch lighting. Workers carry real supplies from linked stores and preserve upgraded paving during repairs. The Mayor can pause automatic upgrades. See [materials, progression and recovery](docs/INFRASTRUCTURE_UPGRADES.md).

Version 0.26 automatically lights **existing buildings**, including saved older add-on layouts and recognized original village buildings. A gradual, loaded-area audit checks rooms, roofs and saved basements, adding ordinary wall or floor torches in empty space. Existing blocks, carpets, containers, inventories, layout revisions and pending construction remain intact. See [retrofit scope and safety](docs/LIGHTING.md).

Version 0.25 adds six varied lightposts and six public decorations: benches, planter carts, noticeboards, troughs, meeting cairns and trellises. They gradually fill clear loaded public pockets, use one local source biome, and adopt villager or pillager styling. Normal mining clears them for future expansion. See [street furnishing rules and previews](docs/STREETSCAPES.md). The cover now highlights **273 building layouts, 520 room arrangements and 41 professions**, with the 89 building families and 35 landmark families labeled separately.

Version 0.24 gives new commissions shaped stair-and-slab roofs, exposed bark/stripped timber framing, horizontal beams, dressed stone and smooth trim, wider glass/pane windows and supported entrance canopies where the yard is clear. Lanterns and full-height light pavers target block light 8 on modeled roofs, rooms, yards and water features. A loaded-area lighting audit adds basic torches to eligible public ground across the settlement boundary. All finishes follow the saved source biome; unknown custom materials keep safe full-block shapes. Existing buildings and pending builds retain their exact revision, furniture and inventories. See [architectural details and compatibility](docs/ARCHITECTURAL_DETAILS.md) and [lighting coverage and limits](docs/LIGHTING.md).

## Working villagers and settlement expeditions

Version 0.23 adds Mayors, Explorers, Road Builders, Pioneers, Ranchers, Lumberjacks, Arborists, Quarry Operators and four military roles. Farmers maintain crop-specific fields; miners excavate lit tunnels with appropriate real tools. Workers use native carried inventories and linked personal/communal chests, collect supplies, share surplus and pause when supplies or storage are missing. Players may freely contribute or take items. Mayors reassign managed workers and dispatch stocked teams along explored trails to found new camps. Every profession has an original colored outfit and insignia, including pillager variants. Physical jobs and travel need loaded terrain; older abstract away-growth credit remains separate. See [worker controls, supplies and limits](docs/WORKFORCE.md).

## Illustrated field guide

Read the [private online field guide](https://living-villages-field-guide.cheeryopossum32.chatgpt.site), browse its [illustrated HTML source](guidebook/index.html), or download the [printable PDF](guidebook/Living-Villages-Field-Guide.pdf). It explains all 89 building families with one representative example each, grouped across shared pages. Profiles cover placement, usefulness, rules and supported professions. Expanded worker profiles describe tasks, trade goods, supporting buildings and equipment. The guide also covers 65 room functions and current gameplay systems, with textured 3D renders from actual geometry, UVs and Minecraft materials. The atlas rotates through twelve source-biome themes, with larger structure showcases, colorful chapter panels and selectable enlarged renders in the web edition. Pages are exactly US Letter, 8.5 × 11 inches; print at 100% with browser headers and footers disabled.

Every future player-facing feature or content change must update these guidebook materials. `npm run check` verifies coverage, source freshness, illustration hashes and the matching PDF. See the [guidebook maintenance workflow](docs/GUIDEBOOK.md).

## Underground refuges and protected grounds

Choose from three bunker layouts, three survival vaults and three moated fortresses. Refuges put most rooms underground beneath planted roofs, with two separate surface entrances. Fortresses include local landscaping, lined wet/dry moats and guarded bridges to both entrances. Perimeter iron doors have stone buttons on both sides; pressure plates serve interior doors only. Buried beds are player accommodations and do not increase automatic villager housing. See [layouts, access rules and limitations](docs/DEFENSIVE_STRUCTURES.md), also covered in the illustrated field guide.

## Functional rooms, interiors and safer buildings

New buildings select from **50 additional room types with eight layouts each**, plus layouts for 15 core room functions. Room counts mean distinct functional spaces: living areas, kitchens, suites, cellars, stores and service rooms. Saved creation-time seeds vary interiors between settlements while keeping shared worlds and reloads consistent. Estates have connected master suites; a suite label does not add an extra room to the count.

Raised terraces, balconies, roof gardens and stair landings receive fence guardrails and access gates. Large buildings get multiple usable exits, and surveys check the outdoor approaches. Existing saved layouts and inventories remain intact. See the [room catalog](docs/ROOMS.md), [room schematics](docs/previews/room-types.png), [eight sample layouts](docs/previews/room-layouts.png) and [building safety rules](docs/BUILDING_SAFETY.md).

## Roads and settlement supplies

At 64 completed additions, a settlement builds a road toward the nearest discovered, unfinished ally. Connected roads carry extra builder allowance. When the recipient reaches capacity, it extends the network onward and upstream support follows the chain. Full-town builder support follows same-faction chains; neutral merchant routes can also connect enemy settlements. Roads use one saved source biome's local materials, wait for loaded, safe terrain, and preserve buildings and storage. Previously published support credit remains available to absent neighbors; new cargo waits for physical delivery.

Trade routes now survey and build guarded bridges over water, frozen oceans, ravines and valleys. Crossings have ramps, a three-block-wide walking lane, masonry curbs and fence rails; piers and suspension-style stays support their appearance. Materials come from one saved biome at an abutment. Surveys and placement resume across loaded areas, and supply transfers wait for a complete route. See [bridge construction and limits](docs/TRADE_BRIDGES.md) and [bridge schematics](docs/previews/trade-bridges.png).

Choose **Roads and supplies** at the builder to inspect progress. New supplies travel with visible caravans. Tunnels are not implemented. See [network rules and recovery](docs/SETTLEMENT_NETWORKS.md). Minecraft, Android and Xbox playtests remain pending.

## Try the prototype

The built import file is `dist/LivingVillages-0.30.0.mcaddon`. Rebuild it with `npm run package`. The newer pack keeps the original UUIDs, preserves existing building footprints and migrates earlier contributions to village credit.

1. On Android or Windows Bedrock, open the `.mcaddon` file with Minecraft.
2. Create a **copy of a test world**, activate **Living Villages — Prototype** in Behavior Packs, and verify **Living Villages — Resources** is active in Resource Packs.
3. Use Bedrock **26.40 or newer** (engine version 1.26.40). Tree mining start/cancel hooks require stable Script API **2.9.0**; no experimental toggles are requested. The earlier 1.21.90 minimum no longer applies to version 0.5.
4. Find a village with at least three villagers within 32 blocks of one another. Stay nearby for the survey; it checks every five seconds.
5. **Interact with the Village Builder** to see the next project. Sneak and interact with other villagers for the same menu. Ordinary villagers keep their normal trade interaction; sneaking with an idle builder opens his trades.
6. Select **Deliver materials to builder**. Only supplies still needed are taken, and everyone's deliveries count. The final delivery automatically sends the builder to work: no separate Build action is required.
7. Stay nearby and watch the builder walk to the plot, then add the foundation, walls, roof and furnishings over roughly 10–15 seconds after arrival. If his path is blocked, contributions are kept; clear a route and choose **Retry with builder**.
8. Use **Reinforce existing building** to fund repeatable blast protection for a completed add-on building. Use **Choose building / variant** to change the next project. Delivered supplies stay as village credit. Open **Homes and workplaces** to see residents' planned addresses and jobs. **Population and jobs** sets a target of 16, 32, 48, 64 or 128 managed residents per settlement.

Newly encountered villages are assigned a deterministic starting target: hamlet, growing village, or established village. The add-on adds a cottage and/or market where there is room, choosing their starting variants deterministically too. Subsequent projects lead to a thriving village. If terrain cannot accommodate the initial buildings, the village starts at the stage it can actually support.

Ordinary designs use clear, supported plots near the village. Basement designs can excavate ordinary soil/stone below the entry level; hillside homes can also carve into natural terrain behind a clear front approach. Recognizable crafted blocks, storage, ore, timber and liquids are rejected by the survey. Terrain history is heuristic: a player-built wall made entirely of ordinary stone may resemble terrain. The builder does not fill water or reshape land outside the saved footprint.

Most plots are 24–48 blocks from the village center; large designs search 36–80 blocks out. Designs currently face a fixed direction, so a hillside needs a clear approach on the template's front side. The builder uses native navigation, with a 90-second walking timeout and no teleport fallback. Building large estates takes longer than a cottage and processes reads, excavation, placement and recovery in yielded batches. No chunks are forced to stay loaded.

Optional commands, with cheats enabled:

```mcfunction
/function living_villages/help
/function living_villages/status
```

The normal discovery and project interaction do not require commands. If using the status command, close chat before trying the interaction menu; Minecraft can cancel forms while another screen is open.

## Mega-structures and autonomous settlements

Version 0.14 adds **35 landmark-inspired mega-structure families, with three layouts each**: Eiffel-style lattice tower, sphinx, Big Ben clock tower, Empire skyline tower, football stadium, pyramids, palaces, temples, bridges, museums and more. All families and layouts are available from the start; building and resident counts do not lock choices. Every project still needs its requested materials, a suitable plot and a clear builder approach. Every layout includes decorated rooms, supply chests, an entrance plaque and an accessible upper viewing area, with shell/landscaping drawn from one saved source biome.

Villages now develop autonomously using slow local construction credit. Ordinary projects require at least **20 simulated minutes** of self-funding, mega-projects at least **two simulated hours**, and large requests can take longer. Player deliveries accelerate them. The planner adds housing, workplaces and eligible monuments; the builder menu can pause autonomous growth. Version 0.15 saves away-time progress while the world runs, so discovered villages can finish several projects when you return. Completed work appears in checked, yielded batches as chunks load, without waiting for a builder walk. Up to eight hours of unspent world time can carry across projects; closed or suspended worlds earn no wall-clock progress. No chunks are forced to stay loaded.

Clusters of pillagers at recognizable outposts can establish **hostile settlements**. Pillager foremen and settlers construct the same catalog and can choose the same unrestricted building catalog. New pillager buildings use gray/black cloth, local masonry roofs, barred windows, upper-corner cobwebs and original illager standards, with raider supplies appropriate to each room. This covers every layout, including all mega-structures. Existing peaceful villages stay friendly. Hostile controls are read-only, and defeating all registered founders, settlers and the foreman stops addon development without removing buildings or loot.

See [pillager styling and previews](docs/PILLAGER_STYLE.md), the [35-family catalog and placement rules](docs/MEGA_STRUCTURES.md), [actual geometry schematics](docs/previews/mega-structures.png), and [autonomous growth, loading and factions](docs/AUTONOMOUS_VILLAGES.md). These remain prototypes pending actual engine and device acceptance.

## Quarry machines and item pipes

Craft a **Framed Quarry**, **Quarry Frames**, **Item Pipes** and **Directional Item Pumps**. Build a level 4–17 block outer frame with the quarry at one corner, link separate nearby fuel/output chests, select 8–64 layers and start it from its interaction menu. Native terrain and ore drops go into output storage. Full storage, unloaded areas, broken frames and protected/nonterrain blocks pause work without throwing away items. Progress and paid fuel reserve survive reloads.

Coal, charcoal, coal blocks, blaze rods, dried kelp blocks, supported logs/planks and sticks provide different burn times. Pumps extract from the chest opposite their selected arrow, then route native item stacks through connected pipes to chests/barrels, using at most 128 straight pipes aligned on X, Y or Z. Each pipe has two opposite gold end ports; side faces and junctions do not connect. Placement follows the clicked face. Empty-hand sneak-use cycles Y/X/Z to repair old pipes, which default to Y. Transfers preserve native item metadata and pause on broken, mismatched, unloaded or full routes. This version has no moving item packets/gantry, furnace adapters or forced chunk loading.

See [crafting, setup, fuels and recovery](docs/QUARRIES.md), [generated block schematics](docs/previews/machinery.png), and [device acceptance](docs/TESTING.md). Machinery works independently of village discovery. Existing village buildings and saves stay intact.

## Trade caravans

Roads carry neutral convoys with **two workers, two traders, two guards, a farmer, a blacksmith and two pack llamas**. Each convoy carries **one to five chests**, with every slot occupied by a small stack of goods. Merchant routes unlock after four completed additions and can connect friendly and pillager settlements without changing their factions. Full-town support also uses physical shipments; successful deliveries fund the destination's builder stores.

Ambushed convoys leave their cargo in accessible roadside chests beside a lit **Fallen caravan** sign. Native inventory transfers and saved receipts prevent loot refills or a shipment being both salvaged and delivered. Walking pauses at blocked, damaged or unloaded routes. See [caravan rules, cargo and recovery](docs/CARAVANS.md). Native Minecraft, Android and Xbox acceptance remains pending.

## Gravestones

Player deaths now leave a custom gravestone holding the hotbar, inventory, armor and offhand. Mine it to release the items; the stone itself never drops. Interact to see the owner and original death location. Graves retain native item data, persist while unloaded, resist explosions/pistons, and wait for safe footing before dropping items near lava or the void.

This feature enables native **Keep Inventory** as a transfer safety guard; **experience stays with the player**. Solid/occupied death cells and void deaths use nearby placement or a saved safe location. Read [placement, recovery and compatibility](docs/GRAVESTONES.md). Minecraft, Android and Xbox acceptance remain pending.

## Whole-tree harvesting

In **Survival**, chop any log of a recognizable rooted Overworld tree, including an upper log or branch. Keep chopping the same log for **three complete native mining cycles**. Each cycle uses the current tool's normal mining speed; bare hands work too. The first two completed breaks show action-bar progress; the third completed mining cycle fells the recognized tree while retaining its base. Native breaks are cancelled so the retained stump never also drops as a log. Stopping partway through, changing target logs, changing tools/hotbar slots, or changing tracked mining conditions resets progress.

This implements approximately **three times the normal log-mining work**, rather than one normal break followed by a delayed free harvest. It is not a single stretched vanilla crack animation: cracks can restart between cycles. Touch/controller behavior after a cancelled native break and real timing under effects/latency still need device testing. Tree recognition can add some overhead, especially for large trees.

- A **custom stump block, three-quarters of a block tall**, remains on the ground, with matching bark and end grain. Its lower quarter flares out on all four sides in three small steps. In model units it is 12/16 tall, with a 3-unit flared base and a 12-unit-wide stem inside a 16-unit-wide footprint. Collision and selection boxes end at 12 units high. [See the geometry schematic](docs/previews/stump.png). Two-by-two trunks leave four individual stumps; mangroves leave one grounded mangrove stump.
- Break a stump in one ordinary mining action for **two matching planks**, with no extra log or stump-item drop. The custom blocks use native mining/loot handling, wood tags, and log-like base hardness; exact tool/enchantment timing needs device testing. Fortune and Silk Touch do not change the fixed reward. Stumps remain identifiable after reload without depending on a scripted reward marker. Existing marked log-shaped stumps convert when their chunks are loaded; player-placed/replaced blocks are preserved.
- All other logs, natural leaves, and attached cocoa, hanging propagules, vines or pale hanging moss are removed in bounded batches. Each removed log/root returns one matching block item. Loot falls near the stump in stacks, even when chopping begins on an upper branch.
- **Every harvested natural leaf block drops as an item**, plus ordinary native leaf loot. Saplings, sticks and fruit retain Minecraft's species-specific probabilities, so every tree is not guaranteed an apple or sapling. Bulk loot is rolled without a tool: Fortune/Silk Touch do not change the bulk drops. The script applies one tool-use durability check when felling is accepted, and one when a stump is cut; Unbreaking is considered. Tool wear and mining controls still need real-engine verification. Fortune/Silk Touch do not alter the fixed stump reward.
- Oak, birch, spruce, jungle, acacia, dark oak, mangrove, cherry and pale oak are recognized. Two-by-two trunks and diagonal branches are supported. Mushrooms, Nether fungi, custom add-on trees, leafless logs and ambiguous connected-tree clusters use ordinary single-block mining.
- New player-placed logs/roots are recorded persistently and excluded. Naturally grown logs from planted saplings remain eligible. Builder-created structures are excluded by their saved footprints. Canopy ownership preserves leaves nearer to other trees and persistent player-placed leaves. Neighboring manufactured blocks, bee nests and creaking hearts adjoining logs cause conservative rejection.
- This is a heuristic, not a perfect history of trees versus buildings: old player constructions from before pack activation have no placement record. Use the copied test world for evaluation.
- Surveys are bounded to 512 wood/root blocks, 2,048 harvested leaves, 256 attachments and 65,536 reads, with up to four harvest jobs. Oversized or unloaded surveys fall back to normal mining. Valid queued harvests checkpoint between batches and resume after their chunks load, without forcing chunks to stay loaded. The world's tile-drop rule is respected.

Creative and Adventure mining are unchanged. No new axe, recipe, command or experimental toggle is required for felling.

## Biome-adaptive buildings

Every newly surveyed structure uses **one saved source biome** for its shell, roof and landscaping. The center sample lies inside its footprint, including when a building crosses a biome border. Material observations outside that exact biome are discarded. The source ID, sample coordinates and complete material decisions travel with the prepared project, construction journal and completed building, so retries, reloads or later biome-rule changes cannot mix sources or recolor it. The plaque details show the source biome.

Timber uses the source’s tree species; secondary roof woods are replaced with local timber or masonry. Treeless sources use masonry for structural log columns. Gardens use source ground and available source foliage/flowers; absent vegetation is omitted. Native biome ecology covers resources missed by the bounded sample grid. **Crafted fixtures are allowed**, including glass, beds, chests, doors, fences, workstations, lighting, cloth and special-purpose fittings.

Unknown addon biomes can supply recognizable local wood/rock, climate tags, tagged local plants, or explicit rules/palettes matching IDs, namespaces or tags. Registered palettes declare their shell materials local to matching source biomes. If an opaque biome has no supported local shell material or a required custom block is missing, the builder keeps contributions and waits for a material mapping/retry instead of silently importing plains materials. Existing finished buildings and already-pinned older projects retain their historical materials.

Fourteen style families are built in. See [the extension contract](docs/BIOME_COMPATIBILITY.md) for matching, custom terrain/materials, supported costs and limits. Actual compatibility still needs testing with each target biome addon.

## What is implemented

| Development stage | Completed additions beyond the original village |
| --- | --- |
| Hamlet | None |
| Growing village | One |
| Established village | Two |
| Thriving village | Three or more |

The suggested order begins with a cottage, market and inn, but players can choose any available design. An enchanter's lodge is optional and is never required to reach the thriving stage. Each exact design can be built once per village; the prototype supports up to 64 additions per village, where plots allow.

## Building catalog

The builder menu groups structures by type, with paged type selection and a separate design picker. See [all 273 designs](docs/CATALOG.md) and [schematic layout previews](docs/previews/catalog.png). The previews are generated from actual construction cells, not Minecraft screenshots.

- **Homes:** three new multiroom cottage designs, huts, apartment buildings, and ten house styles: timber-frame, stone, townhouse, courtyard, chalet, farmhouse, garden, tower, hillside and modern. New houses have at least two connected rooms and range from one to six floors across their designs. A basement counts as one floor. Rooms, stairs, balconies, roof terraces and supported ladders are built geometry.
- **Estates:** mini-mansions have 12, 30 or 42 rooms across 3, 5 or 7 floors. Mansions have 56, 56 or 60 rooms across 4, 7 or 10 floors. Each has a landscaped courtyard/front yard and pathways; the flat-roof variants also have accessible roof gardens. Corridors and stair bays do not count toward the room totals.
- **Religious and defensive:** churches, cathedrals, spires, modular castles, guard stations, lookout towers, armories, wall sections and town squares. Every castle has a throne room or Viking great room and a treasury/storehouse. Its saved seed selects towers/spires and optional kitchens, stables, barracks, libraries or basement jail cells. Five castle families and village-specific module selection provide variation.
- **Village life and businesses:** schools, juice houses, inns, restaurants, libraries, pet stores, kennels, clinics, sheds, trader stores/stalls, blacksmiths, repair shops, fletchers, tailors, enchanters, wells and markets. Layouts vary in footprint, number of floors, roof shape, room arrangement and outdoor space; palettes adapt to the biome.

The historical one-room cottage and longhouse remain readable for old saves, but are retired from new commissions. Previously completed structures and unfinished jobs retain their exact geometry and decoration version. New copies of other historical designs receive the new decoration/supplies pass.

These are physical structures and planning/workplace assignments. Staffed clinics provide requested healing (see [clinic care](docs/CLINICS.md)); pet stores do not sell or manage animals, schools do not schedule children, and restaurants do not offer an ordering system. Shops retain the prototype's existing trading behavior. Guard combat/patrols and automatic town-wall connections are still pending. The castle stables and kennel pens are furnished but do not generate managed animal populations.

## Ten community structure additions

The catalog now includes these thirty layouts. Each has decorated, accessible rooms, one-time supply chests, a unique name/plaque and stackable reinforcement.

| Type | Three layouts |
| --- | --- |
| Bakery | Hearth bakery; Baker’s townhouse; Bread courtyard |
| Granary | Raised granary; Grain exchange; Silo house |
| Windmill | Post windmill; Tower windmill; Sail windmill |
| Sawmill | Timber yard; Sawyer’s loft; Lumber courtyard |
| Greenhouse | Village glasshouse; Winter garden; Courtyard conservatory |
| Bathhouse | Village baths; Bath lodge; Spa courtyard |
| Town hall | Council hall; Guild hall; Assembly courtyard |
| Post office | Postal cottage; Sorting house; Courier courtyard |
| Animal stable | Pony barn; Coach stables; Riding courtyard |
| Observatory | Sky dome; Star tower; Sky terrace |

See [all thirty geometry previews](docs/previews/community.png). These are generated schematics, not Minecraft screenshots. Mills have static sails and furnished equipment; postal deliveries, automated milling/log processing, staffed civic services and automatic animal populations are future gameplay systems.

## Tall shafts and spiral stairs

The tower windmill, star observatory, Spiral watchtower, Sky-stair spire and newly commissioned castles include **open vertical shafts**. A spiral staircase climbs to the upper room without filling every height level with rooms or floor slabs. Standalone upper rooms sit 20–24 blocks above their lower hall; castle corner rooms sit 12–16 blocks above their entrances. The catalog lists shaft height separately from actual furnished floor count. See [full layouts and staircase sections](docs/previews/spirals.png).

Five spiral castle designs replace the five original families for new commissions. Original castle/tower layouts remain intact in completed buildings and interrupted jobs, with no automatic rebuilding.

## Decoration and room supplies

New commissions receive appropriate furniture, lighting, floor rugs where space allows, usable chests and structure-specific details. Kitchens contain food and cooking supplies; bedrooms contain household supplies; libraries/classrooms contain books and writing materials; workshops contain tools and materials; clinics contain bottles, honey and herb ingredients; kennels/pet stores contain food, bones and leads; castle treasuries can contain modest valuables. A biome-specific item selection supplements each room's main table, using the building's saved palette.

Chest contents are rolled reproducibly for that building and room, then stocked **once** after construction commits. Open lids and walking access are checked in the voxel tests. Reloading, reinforcement and periodic village updates never refill looted chests. Broken chests are not recreated, player-stored contents are preserved, and older completed buildings are not retroactively stocked. These are original add-on supply tables, rather than an override of vanilla village loot tables. Ordinary inventory/write failures restore empty contents and retry; the claim is saved before filling to prevent crash-related duplication, so a process crash in that narrow interval can leave a chest unfilled.

## Homes and workplaces

A resident's planned home and workplace are separate addresses. A shop with housing reserves a local bed for a new worker; a standalone workshop can plan employment for a resident already housed elsewhere. New recruits require a free bed, so an unstaffed shop can wait until another cottage or inn is completed. Building a workplace does not create endless homeless NPCs, and an unloaded worker is not treated as a vacancy.

Version 0.13 adds **20 specialist jobs**, including bakers, millers, carpenters, healers, teachers, couriers, stablehands, astronomers, miners and engineers. Each has five trading offers and a workplace in the existing building catalog. Spare intact beds attract one named citizen about every 20 seconds while players are nearby. Vacant jobs recruit housed residents first and can hire up to two workers per survey. The current default and maximum target is **128 managed residents per settlement**, independently of other towns. Saved explicit lower targets remain unchanged; options are 16, 32, 48, 64 and 128. Resident and worker updates rotate in bounded batches. Lowering the target keeps existing villagers. Unloaded residents retain their reservations; observed deaths allow later replacement.

Custom citizens can take jobs without being replaced. Specialists seek work fixtures by day, gather in the evening and approach nearby beds at night, and can replenish trade stock once a day with an intact loaded workplace. These are **village planning records**: native path selection does not guarantee exact addresses or bed ownership, and custom specialists do not use the vanilla-only sleep goal. Existing native villagers keep their trade/profession state and normal AI; legacy merchants keep their existing behavior. Native rendering, navigation and restocking still need device acceptance. See the [jobs, offers and population guide](docs/JOBS.md).

## Building names and entrance plaques

Every completed add-on building gets a permanent, world-unique four-word name, such as **Amber Pine Forge 12**. The same name appears on its entrance sign, in the builder's reinforcement list, and in residents' home/work addresses. Existing completed add-on buildings gain names and plaques when upgraded; saved layouts, loot claims, contributions and reinforcement remain intact.

The waxed, two-sided sign matches the building’s saved wood palette and stands beside the entrance approach. Its front shows the name, reinforcement level (`R`), remaining blast reserve as a percentage (`B`), and logs/masonry still needed (`L`/`M`). An unreinforced building says **No armor**. The back spells out the next material request. Interact with either side to see exact remaining/capacity durability, delivered and outstanding supplies, next-level strength, design, biome palette, room/floor counts and coordinates. Read the name, then select that same building when talking to the builder.

Sign text updates after deliveries and saved explosion wear, with a five-second survey retry for loaded signs. Large numbers on signs are abbreviated and rounded down; the details show exact values. This health display measures the **extra blast reserve**, rather than how many physical building blocks remain. Reinforcement still leaves player mining normal.

Plaques occupy clear air above supported natural ground outside the saved building footprint. Clear an obstructed entrance approach if a plaque cannot be placed. The addon preserves blocks and differently labeled signs placed at a saved plaque location; removing the obstruction permits restoration there. Broken plaques are restored while the area is loaded, without charging materials or refilling any chests. Vanilla buildings are not registered automatically.

## Stackable building reinforcement

Open the builder menu, choose **Reinforce existing building**, select one of the add-on's completed buildings, and deliver its reinforcement materials. Players share progress toward each building's next level, with partial deliveries saved separately from new construction. When the last supplies arrive, the level applies immediately; this prototype does not animate a separate reinforcement visit.

Every reinforcement adds an **extra blast-durability reserve**, stacking with earlier levels. One point prevents one matching original building block from being destroyed by an explosion. Each level adds as many points as the design has non-air, non-water building blocks; points are pooled for the whole building. When the reserve runs out, the remaining affected blocks use normal explosion behavior. Repeated reinforcement has no small gameplay tier cap; safe-integer limits prevent numerical overflow.

Each level requests **10% of the building's timber and common-masonry recipe totals, rounded down**. The village supplies all other materials. For example, an original plains cottage takes **9 logs and 3 common masonry** per level, adding **376 durability** each time: level 1 has 376 extra points, level 2 has 752 before damage, and so on. A new level adds its points to whatever remains; it does not freely refill spent earlier durability. Costs use the saved biome palette, so a desert cottage's request differs.

Reinforcement covers blocks still matching the saved building design at their authored locations. It does not shield nearby terrain, loose items, residents, or arbitrary player additions inside the footprint. Players can still mine normally; fire, lava, piston movement and other add-ons' direct block edits are not intercepted. This does not change native block hardness or blast resistance. Reinforcing a damaged building does not rebuild its missing blocks. Vanilla village buildings are not registered for reinforcement yet. Original and player-edited building blocks with the same material at the same authored coordinate cannot be distinguished by this material check.

The menu shows the level, remaining/capacity durability and next delivery goal. Repeat payments can strengthen cottages, stores, walls, towers and every other completed add-on design, even after the village reaches its building limit. Protected blocks remain in place and do not generate destruction drops. Levels, wear and partial deliveries persist in schema-6 world data. Existing reinforcement is retained; worlds from before reinforcement support migrate with unreinforced buildings and retain construction credit.

## Builder material requests

Requests are **25% of each requested material's recipe-equivalent blueprint cost, rounded down**. Woodwork is converted to logs, glass to sand, and bed/door halves count as half an item. Furnace fuel is excluded. Other ingredients and the uncharged share are supplied by the village. This is a quantity-based building budget, not a market-value estimate.

| Original design | Your contribution |
| --- | --- |
| Family cottage | 23 logs, 7 common masonry, 1 wool, 1 sand |
| Market stalls | 3 logs, 19 common masonry, 10 wool |
| Village inn | 37 logs, 11 common masonry, 3 wool, 1 sand |
| Enchanter's lodge, optional | 24 logs, 6 common masonry, 1 wool, 1 sand, 4 books, 1 amethyst block, 2 obsidian |

The table shows the original designs in the plains palette. Other biomes change the request: for example, the desert cottage asks for 3 logs, 87 common masonry, 1 wool and 1 sand. Each variant has its own request calculated from its themed blueprint. The builder menu shows the selected design's actual cost. Overworld log species and wool colors can be mixed in a delivery. These are interchangeable supplies; buildings keep their selected local palette. Named, enchanted and lore-bearing stacks are protected. Earlier surplus and supplies carried across a project change remain village credit.

A market or trader store/stall attracts at most one traveling builder each Minecraft day while players are nearby. Visitors depart at night or on their next loaded update after their visit day. The resident builder and visitor currently share five trades and Minecraft's built-in wandering-trader appearance. The builder is a separate custom entity, not a registered vanilla profession. These legacy entities keep their original trades and appearance; their stock behavior is separate from the new specialists. Trading is separate from construction payments.

Vanilla residents retain their normal AI for beds, workstations, wandering and social behavior. New specialists have daily movement goals and biome clothing from vanilla assets. Quests, reputation, festivals, combat guards, exact custom POI ownership and original biome textures remain future work.

## Read a settlement’s supply graph

Open **Supply graph (read only)** at the Village Builder, or use `/livingvillages supply` in Java. Follow upstream/downstream links to compare completed buildings, recorded roles, verified current services and observed linked supplies in that settlement. Planned services stay marked planned; unfinished projects and another town’s residents do not count as completed capacity. The graph never locks a building or spends items. The authored guide uses the same economic classifications. See [the graph and its observation limits](docs/SUPPLY_GRAPH.md).

## Development and validation

No dependency installation is needed for tests, checking or packaging. Optional schematic rendering uses Pillow. Use Node.js 22+ and Python 3.10+:

```sh
npm test
npm run check:source
```

While guide/PDF and release artifacts are deferred, this source gate preserves runtime, generator/catalog, manifest and reference validation plus authored guide syntax/coverage without rendering or writing artifacts. Default `npm run check` retains full guide/PDF freshness enforcement for the future artifact batch. See [the source PR workflow](docs/GUIDEBOOK.md#source-prs-while-artifacts-are-deferred). Do not run guide rendering or packaging during the pause.

After changing build geometry, run `npm run catalog` to regenerate compact catalog facts and the catalog document. `npm run check` verifies they match the source. After changing the stump model or block settings, run `npm run stumps`; checks verify generated definitions and loot tables. After changing machinery definitions/models, run `npm run machinery`; checks verify the four blocks, six pump orientations, loot and recipes. Optional machinery preview: `python3 tools/preview_machinery.py`. Optional stump preview: `python3 tools/preview_stump.py`. Optional structure previews: `node tools/preview_catalog.mjs` then `python3 tools/render_catalog.py`.

Tests exercise the generated catalog, three-dimensional room/floor/chest access, estate sizes, modular seeds, excavation safety, sharded terrain recovery, one-time room loot, progression, contribution budgets, shared donations, save migration, plot safety, visitor scheduling, and the actual script entry point against a mock Minecraft API. They also cover tree recognition, three-cycle timing, cancellation, placed-timber protection, multiplayer locking, loot grouping, failed drops, two-plank custom stump rewards and legacy conversion, interrupted harvest recovery, biome fallback/registration, themed budgets, material snapshots, shared reinforcement deliveries, stacking and blast-durability spending, source-biome filtering and immutable material snapshots, all thirty community layouts, persistent unique building names, safe plaque placement, sign details and live statistics, framed quarry bounds, fuels, storage backpressure, pipe routing/metadata, chunk pauses, machine controls and interrupted-operation recovery. The adapter simulates movement, block events and loot; it does not execute Minecraft's pathfinder, client mining controls or real loot tables. The validator checks JSON parsing, JavaScript syntax, pack references, minimum API version and UUIDs. The packager verifies ZIP integrity and manifest placement.

**Validation status:** Bedrock automated tests use a mock engine. The Java preview also has native headless server tests. Graphical Minecraft, Android, Xbox, Realm and split-screen playtests remain pending; automated checks do not establish those device results. See [the device test plan](docs/TESTING.md).

## Prototype boundaries

- Village discovery is a heuristic using nearby vanilla villagers. It can recognize player-built settlements too, misses abandoned villages, and treats nearby clusters within 96 blocks of an existing center as the same settlement.
- This expands villages after they load near a player; it does not replace Minecraft's world-generation village pools. It can affect already-explored villages. Use a copied world for evaluation.
- Up to 24 settlements and 64 additions per settlement are tracked. Towns are saved in separate dynamic-property records, with content-addressed chunks for large towns and terrain journals. Script work runs near Overworld players and does not force chunks to stay loaded. Unsupported slopes, forests, liquids, valuable blocks and unusual terrain may prevent expansion. Hillside support is specific to the hillside templates.
- Initial buildings are assembled without the builder walking out, to establish the discovered village's starting stage. Player-funded buildings appear in timed construction stages after the builder arrives. A dedicated hammer animation is not implemented yet. An observed resident death releases its housing for later recruitment; unloading alone never does. A builder can be replaced after a recorded death. Buildings are not repaired or removed when the pack is disabled.
- Save data uses world dynamic properties under the behavior pack's header UUID. Keep that UUID stable. Valid interrupted jobs restore their recorded terrain when the plot is loaded, keep contributions, and restart the project. Invalid saves and unsupported old interrupted journals pause scripts instead of resetting progress; restore a backup or inspect them before continuing.
- A process crash can occur between world edits, inventory changes and a dynamic-property save. The journal and synchronous rollback reduce normal failure risk but do not provide a database transaction across Minecraft saves.

## Platforms and publication

Target Android and Xbox Bedrock with touch/controller-friendly forms and bounded village populations. Xbox distribution and split-screen still need testing on the actual console. Microsoft's documented development route for console custom packs is to upload an add-on world from Windows Bedrock to a Realm and join it on the console. Marketplace publication is a separate partner application and review process.

macOS does not have an official native Bedrock release. Any existing Mac Bedrock setup needs its own compatibility test; the Mac Java Edition cannot run this add-on.

See [design decisions and primary sources](docs/DESIGN.md) for the direction and current constraints.

Planned economy, profession, building, parity and guide work is tracked in the [master issue](https://github.com/humor4fun/Living-Villages/issues/1) and [implementation queue](docs/implementation/README.md).

Supplied Tailor commissions: [recipes, controls, custody and native validation limits](docs/TAILOR.md). Native acceptance remains pending separately from source/mock checks.
