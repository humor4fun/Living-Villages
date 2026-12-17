# Java Edition preview and Mac setup

Living Villages now has a native Fabric mod, not a renamed Bedrock archive. The two editions share the authored building catalog, room definitions, original worker outfits and recipes; each has its own engine integration and saved worlds. Java is an early preview with the differences below.

## Install on a Mac

Use **Minecraft Java 1.21.1**, **Fabric Loader 0.16.14** and **Fabric API 0.116.1+1.21.1**. Select these exact versions, rather than the latest game release. Java 21 is required; a current official Launcher installation supplies the game runtime. Intel and Apple Silicon are build targets; graphical Mac playtesting remains pending.

1. Download the Java JAR or the Mac test kit from the [public releases](https://github.com/humor4fun/Living-Villages/releases).
2. Install Fabric for 1.21.1 using the [official Fabric installer](https://fabricmc.net/use/installer/). Choose a separate test profile/game directory in the Launcher.
3. Download the matching [Fabric API](https://modrinth.com/mod/fabric-api/versions?g=1.21.1). Put that dependency and the matching Living Villages Java JAR in the test profile's `mods` directory. The Mac kit's `Install Living Villages.command` can copy our JAR and back up earlier copies; it does not install Fabric or download dependencies.
4. Launch the Fabric profile and create a disposable world. Find three ordinary villagers close together, then use `/livingvillages discover` or wait nearby. Interact normally with the **Village Builder** for clickable project controls. Sneak-interact with a **Mayor** or an ordinary vanilla villager to open settlement controls; normal Mayor interaction opens workforce controls. Idle Builder sneak interaction remains available to native interaction. These normal mod commands do not require cheats.
5. Wait for the plot survey, collect the displayed supplies, and choose **Deliver supplies**. The builder walks to the plot, constructs the building, joins fences and stocks room containers once. `/livingvillages retry` resumes a blocked project after you clear its approach. `/livingvillages resurvey` finds a new plot before construction payment, preserving the chosen seed and shared supplies. Paid construction keeps its journal and must resume at that plot.
6. Use `/livingvillages workers` to assign roles. Sneak with a held stack to give a worker supplies; sneak with an empty hand to open their carried pack. Look at a chest/barrel and use `/livingvillages storage` for shared storage or `/livingvillages storage <resident number>` for personal storage. Items in linked storage remain available to players.

For multiplayer, every Java client and the Java server need this mod, matching Minecraft/Fabric versions and Fabric API. Java does not directly join Bedrock worlds, Android clients or Xbox split-screen. This project does not provide an edition bridge or a world converter.

## What the preview implements

| System | Native Java behavior |
| --- | --- |
| Buildings | All 89 families / 273 layouts exported into the JAR, including 35 landmark families. Every family is selectable from the start without building or resident milestones; actual materials, a suitable plot and project recovery rules still apply. Original geometry is retained; material/state names are translated to Java. New projects save their uint32 creation-time seed and generate shared interiors/castle modules in a bounded background interpreter. Reloads keep that seed; older full geometry snapshots take precedence. |
| Biomes and costs | One saved source biome per plot. Observed local resources select shell/landscaping; crafted fixtures are allowed. Actual remapped geometry is priced before payment at 25% recipe-equivalent material cost. Unknown biomes without supported local timber or stone wait instead of inventing materials. |
| Builder and growth | Real walking, incremental placement and a persistent recovery journal. Minimum self-funding times: 20 world minutes for ordinary projects, two hours for landmarks; player deliveries accelerate work. Up to eight world-running hours bank while away; physical construction waits for a nearby player and loaded terrain. Closed worlds earn nothing. |
| Residents and jobs | Up to 128 housed managed residents per settlement; use `/livingvillages population [16|32|48|64|128]` to inspect/change the target. Saved lower targets and unloaded residents’ homes remain reserved. Worker visits rotate in bounded batches; 41 resident professions have distinct original outfits; trade-enabled roles use native offers and field roles use their controls and orders. Completed workplaces assign jobs. Manual assignments override automatic assignment. Clickable assignments carry saved UUIDs so a disappearing roster row cannot redirect the action. `/livingvillages roster` lists saved homes, workplaces and unloaded residents; its automatic action releases a manual override without replacing inventory. Native trade restocking requires an intact assigned station. |
| Clinic care | Sneak and interact with a resident Healer using an empty hand. Both must be within eight blocks of an intact clinic treatment station. Free requested treatment restores up to four hearts, with a shared 30-second patient cooldown. Status effects stay unchanged. |
| Physical workers | Crop-specific 5×5 fields; real seeds, hoe wear and water buckets. Animal feeding/breeding; connected lit mining patterns with appropriate real tools; lumberjacks; arborists; local armed guards/rangers. Real carried and linked inventories, supplies and surplus sharing. |
| Quarry and transport | Craftable controller, frame, pipes and directional pump. A closed 5–32-block outer frame digs below its controller, with adjacent chest/barrel output. Supply furnace fuel in the controller’s first row. The second-row first slot holds reusable/removable Upgrade Drill Bits (metadata retained). A cycle is 2 seconds minus 0.25 seconds per bit, with six effective bits and a 0.5-second minimum; excess bits remain stored. The gantry/drill uses native client block models at the current work face. A successful harvest stays in checked native WAL custody during its lift and waits for pinned output if it is full, missing or unloaded; source/controller debit receipts and private output proof prevent reload from rerolling or readmitting loot. The nine historical fuel slots keep their indices. One excavated block costs 200 burn ticks; coal/charcoal supplies eight blocks. Pump output faces the clicked side; sneak-click a side to change it. Straight networks are bounded to 128 aligned pipes. One native item waits for a durable source-chunk receipt, then travels under an atomic native NBT packet journal with real carrier position/progress; compatible stacks fill before empty slots. Arriving cargo remains private until its serialized inventory credit has checked durable proof; storage/proof failure cannot expose it to players or hoppers. Full output waits, while broken/unloaded routes and destroyed controllers retain custody. Replace the original pump and repair its pinned line; ordinary use shows recovery status. Saved inventory receipts recover partial saves without repeating a debit/admission; repair reported journal/storage failures before restarting transport. Sneak-facing changes wait until custody finishes. |
| Tree harvesting | Survival harvesting takes three times the held tool’s native log break time, including bare hands, on recognized rooted Overworld trees. One continuous Java break completes the harvest (Bedrock uses three completed breaks). A bounded survey follows diagonal branches and mangrove roots, rejects recorded player timber, nearby construction and protected settlement blocks, and leaves custom ¾-height stumps. Each stump gives two matching planks. Leaves grant their blocks plus ordinary unenchanted sapling/stick/fruit loot; neighboring trees retain equally near foliage. Eight 1.21.1 Overworld woods are supported. Pale oak is absent in 1.21.1; authored catalog layouts use birch as the explicit material fallback. Stripped, Nether and custom woods use ordinary mining. |
| Gravestones | With `keepInventory` off, native inventory, armor and offhand move into a persistent custom stone. The recorded owner is visible on both broad stone faces before interaction, including loaded older saves. Display text strips formatting and uses up to two eight-character lines, with an ellipsis past sixteen characters; interacting still shows the full recorded name. Breaking it releases contents only beside dry, safe footing; build a platform if asked. The stone never drops and hoppers cannot drain it. Native inventory codecs preserve every item component. A checked native-NBT journal retains custody across unloaded/occupied targets and failed IO. Guarded UUID projections and verified native file receipts recover interrupted releases before contents become collectible. Storage errors retain source/reserved data and ask for repair/restart. Include `living_villages/graves.nbt` and its `.identity` companion in world backups. All XP levels and fractional progress stay with the player through respawn, including deaths with an empty inventory. With `keepInventory` on, vanilla keeps the items and no grave is created. |
| Lighting and safety | New templates include their designed lights, windows, guardrails, gates and exits. Native block-state finalization joins adjacent fences. The paver emits light level 15 and crafts in batches of 16. |

Native route controls: `/livingvillages routes` lists stable settlement, site and road IDs. Give an Explorer a shovel for one-block natural trails and periodic settlement surveys. Give a Road Builder a shovel, pickaxe, cobblestone and oak logs. Completed Explorer connections queue supplied three-block roads; `/livingvillages road <worker> <settlement-id>` can order a connection to an already known settlement. Changed strips spend three cobblestone. Road Builders mark founding sites using one oak log and create directional signs at three-way route intersections. Finished roads are audited; `/livingvillages routeupgrade <road-id> <1|2>` orders cobblestone or stone-brick surfacing (three supplied blocks per changed strip).

Loaded gap surveys create five-block bridge decks with three walking lanes, stepped approaches, guard edges, stays and foundation piers. A section spends eight cobblestone and two oak logs. Native bridges use oak/cobblestone rather than a source-biome palette; roads offer dirt path, cobblestone and stone brick surfaces. These native material differences are explicit; Bedrock retains its biome palettes and additional paving families. No route forces chunks or clears structures/containers. A route pauses at missing supplies/tools, changed terrain, protected sites or unloaded areas. The cursor remains saved.

For `/livingvillages found <worker> <site-id>`, supply a Pioneer with the kit shown in Routes: 64 oak logs, 128 cobblestone, 32 bread, 24 white wool, a chest, iron pickaxe/axe/shovel/hoe, 16 torches, 16 wheat seeds, eight oak saplings and two water buckets. Assemble existing Farmer, Lumberjack, Miner and Arborist residents within 16 blocks. At most two teams travel. All five residents walk the saved trail together, waiting for missing or unloaded teammates. The camp uses the saved team token, transfers the existing UUIDs, credits real founding supplies and deposits remaining native items intact into an accessible starter chest. The Pioneer becomes its Builder. No residents or tools are spawned for this operation. Death leaves original native packs/drops under the normal worker death rules; a surviving team waits rather than recruiting replacements or duplicating the kit.

Native chunk/entity files and settlement state save independently. Checked native route custody privately holds the original carried stacks while payment and tool wear are proved in the actual entity-region file. Returned pack items, starter-depot output and new road/bridge terrain become public only after checked native admission; existing terrain and public chests/barrels remain accessible during a failed admission. A worker pack in private custody temporarily cannot accept supplies or open. Recovery resumes from native receipts and a checked route WAL, never by replaying a debit. Load the original worker/store chunks and leave an empty slot in the original starter-store half. IO/corrupt/missing journals, changed state preconditions or unsupported participants pause with the original evidence preserved; repair storage and restore a coherent backup rather than deleting journals. Legacy uncertain `prepared` records stay paused. See [route custody and migration](implementation/NATIVE_ROUTES_CUSTODY.md).

Founded workers keep explicit source/team/previous-home provenance. They have no invented bed reservations at the camp: existing migrants receive intact spare beds before new recruitment, retaining their real UUIDs. Lower population targets never cull them. Native route history is deliberately bounded: 100,000 retained route intents and 4,096 receipts per worker or affected chunk; hitting a bound refuses more payments and requires administrator protocol maintenance.

The [settlement control and recovery matrix](JAVA_SETTLEMENT_PARITY.md) lists concrete supported controls and independent gaps.

The following Bedrock systems are **not yet ported to Java**: Bedrock’s ten-member llama caravans and roadside cargo, stackable explosion reinforcement/plaque controls, public street decoration, retrofitting existing buildings, and autonomous infrastructure upgrades. Quarry Operator field service remains unimplemented. Explorer trails, supplied roads/guarded bridges and real-worker Pioneer founding use Routes. Guarded Traders carry real stacks between same-faction stores; Raiders defend locally against opposing factions. No feature in the main Bedrock chapters should be assumed to work in Java unless included above.

## Build and verify

Install Node 22 and a Java 21 JDK. Run `bash tools/java/gradle.sh build`. The pinned Gradle wrapper downloads Gradle 8.12.1; dependencies come from Mojang, Fabric and Maven Central. `node tools/java/export.mjs` regenerates ignored catalog/resources from shared source. Never hand-edit generated files.

The build compiles the mod, validates every exported native block state and bed pair, and launches a real headless Minecraft 1.21.1 server for GameTests. Test-only chunk tickets keep the construction fixture ticking; production code does not force chunks. Results are in `java/build/reports/`. These checks establish engine behavior on their host OS, not controller/touch acceptance or a graphical client playtest. The separate Bedrock suite uses a mock engine.

Run `npm run java:package` after a successful build to create the Mac kit under ignored `dist/`. The kit contains only project files, checksums and instructions; it does not redistribute Minecraft or Fabric API.

Refreshment command examples: `/livingvillages choose juice_house juice_garden` and `/livingvillages choose juice_house refreshment_hall`. Menus and suggestions use these names; earlier save/command identifiers remain accepted internally.

## Read the complete role catalog

Use `/livingvillages rolecatalog` (or `/lv rolecatalog`) to read the 41 resident professions and four special identities. Append a page number from 1 to 5 to browse. The directory is read-only. Ordinary Resident is the no-profession assignment; Village Builder is managed by its settlement. Pillager Foremen now belong to discovered hostile outposts. Native guarded Trader cargo runs use existing residents; Bedrock’s separate physical Caravan Crew identities are not implemented. Public worker assignment cannot convert a resident into a builder, foreman or convoy member.

## Shared procedural generator

The mod bundles the pinned GraalJS 24.2.2 Java-only interpreter and its original
transitive JARs, with notices in `META-INF/living-villages-licenses/`. It does not
need Node, a GraalVM JDK or a player-side download. Linux stock Java 21 execution
is verified by the native test suite when recorded; Mac Intel/Apple Silicon
runtime acceptance remains separate and pending.

Generation runs on one bounded background worker, with at most nine queued,
active or unread results, a 30-second execution deadline and an 8 MiB output
limit. Only trusted bundled source executes. Guest host/IO/network/native and
package imports are unavailable. A failed request waits for Retry and keeps its
saved seed and supplies. New plots use the same shared source-biome material,
bill, interior, bed, workplace and room-loot rules. Native survey observations
translate engine types/states and inspect loaded chunks without forcing them.

Prototype evidence on stock Java 21/Linux: approximately 60 MiB of nested
interpreter dependencies; 0.9–1.6 seconds to prepare a cold context; 0.7–1.6
seconds for a cottage and 4.7–6.1 seconds for the large stadium on the test host.
A diagnostic run capped at 256 MiB heap peaked near 253 MiB and returned to about
11 MiB live heap after context scope ended and an explicit diagnostic GC.
Production does not force GC. These measurements are host-specific, not native
client or device acceptance.

Java generic depot delivery uses checked exact-native custody and physical chest/barrel chunk receipts. Admission is staged privately in native chunk NBT and verified durable before the stack is exposed in the live output; proof failure exposes no new item. Load original stores and leave empty capacity for recovery; cancellation of pending custody returns to the original physical source half. Replaced stores and journal IO/corruption require administrator repair with a coherent world/journal backup. Legacy uncertain records remain preserved and do not replay. Custody bounds active/reserved work plus retained history to 256 records per dimension while permitting continued lifetime use. Checked monotonic ID issuance prevents stale JSON replay after automatic terminal receipt cleanup. Load original source/admission chunks for cleanup; archive finished UI history separately. Capacity refusal leaves a healthy writer usable after maintenance, while checked IO faults require repair/restart. Legacy queued orders without checked custody must be cancelled and recreated after supply inspection. See [native custody protocol](implementation/NATIVE_CUSTODY.md). Free basic clinic care and accessible player stores remain unchanged.

## Hostile outposts and native cargo runs

Stay near three pillagers beside a tall outpost-like timber/masonry structure to
discover a hostile settlement. A patrol alone does not qualify. `/lv` near the
camp reports its project and shortages; hostile controls are read-only. Its
foreman uses real supplies and intact tools from the founding stores, then the
shared pillager-styled layout is constructed. Containers remain accessible.
Unloaded members keep their identity; only confirmed deaths remove them from the
saved roster. Permanent defeat needs both zero living members and zero surviving
marked spawn sites. Mine the purple site block to stop replacements; decorative
standards do not count. A surviving intact site can replenish the foreman and
missing professions without refilling stores or copying carried items.

The credited player receives one physical achievement monument with an automatic
visible victory inscription when safe loaded ground is available three to eight
blocks in front of them. Existing buildings, foreign blocks and inventories remain.
An environmental defeat can leave the victory unclaimed. As a player within 128
blocks of that camp in the same dimension, use
`/livingvillages claimvictory <settlement-id>` (or `/lv claimvictory <settlement-id>`).
Copy the actual settlement ID from its read-only `/lv` victory record. No operator
permission or cheats are required. A successful checked save claims the unowned
record and prints it; the credited player may read it again with the same command.
Another player cannot take it. Unknown IDs, active camps, absent victory records
and distant claims are rejected. Retry the same claim after a checked-save failure.
Claiming does not bypass blocked monument placement or issue another monument.
Previously defeated legacy camps receive no retroactive victory record or award.

Explicit Routes orders, completed Explorer connections and surveyed sites take priority for their Road Builder; unrelated faction cargo routes remain saved. For the separate automatic friendly dry road, assign a Road Builder and give that resident an intact
shovel and cobblestone. Discover another active friendly settlement within 512
blocks. The worker selects the nearest one and lays a one-block route across
clear, loaded, dry terrain. Clear obstacles; that baseline does not add bridges or
detours. Use Routes for supplied guarded bridges. Link a communal chest/barrel at each end with `/lv storage`. Assign
a Trader with an empty carried pack and a nearby Caravan Guard with a sword.
The Trader loads one ordinary native stack, follows the completed road, and
unloads into the destination store; the guard follows and defends. Stay nearby
so the route and crew remain loaded. Damaged roads, absent guards and full or
unloaded stores wait without creating goods. Hostile crews use the same faction
rules and camp stores; they do not deliver to friendly settlements.

Native handoffs use checked write-ahead records and receipts saved with the
actual pack/store. Verified restart recovery finishes each effect once; missing
identities, changed data or IO failures wait for repair and inspection. Keep the
world’s living_villages/faction-custody directory with backups. Destination
stores need an empty slot for each whole native stack. A paused transfer reserves
only its affected slots; other slots stay accessible. Container removal waits
before drops, and worker death drops unrelated gear while retaining pending
cargo in the recovery record. See [the detailed native differences](JAVA_SETTLEMENT_PARITY.md).
