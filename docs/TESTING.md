# Device acceptance plan

Status: **not run in Minecraft**. Automated checks use Node.js and a mock engine; they do not substitute for the following playtests.

## Pillager appearance (0.16)

- Import old neutral/pillager towns, active journals and prepared plots. Confirm old structure cells, reinforcement, inventories and stock claims stay intact. New hostile commissions in every type/design, including the 35 mega families, should pin `pillager_v1` and use the source biome's structural materials. An older unprepared request may re-quote before any edits, keeping previous credit.
- Inspect gray/black awnings, rugs/cloth, fortified local masonry roofs, vertical window bars, upper corner webs and visible illager standards. Check different native/unknown/border biome palettes and seeded castles. Confirm glass floors/skylights, rooms, beds, stairs, entrances, workplace positions and chest lids remain usable under real native physics/navigation.
- Inspect the standard's original mask, native texture slots, geometry bounds, selection and collision in retail Content Log. Walk through it, craft two from gray wool and a stick on touch/controller, place/break them and verify one self-drop. It must not start raids, change factions or create captain behavior.
- Loot armories, workshops, kitchens, bedrooms, libraries, clinics and treasuries in ordinary and mega pillager buildings. Verify appropriate raider supplies plus biome goods; save/reload and loot again to confirm no refill/duplication or overwriting player-stored items. Verify friendly tables remain unchanged.
- Test normal, autonomous and away-time construction/recovery, including a biome-cost re-quote and a restored older journal. Measure return-time cost and rendering with many standards/barred windows on Android and Xbox split-screen. Compare actual results against the source schematics rather than treating previews as playtest evidence.

Minecraft retail: **pending**. Android: **pending**. Xbox/split-screen: **pending**. Mock checks cover all active layouts, compatibility and orchestration; no device result is asserted.

## Away-time development (0.15)

- Upgrade copied version-0.14 saves with partially funded commissions, paused/defeated towns and pending journals. First observation must establish a checkpoint without granting historical time; existing layouts, IDs, trades, inventory, loot claims, contributions and working-time remainders must survive.
- Visit friendly and pillager towns, leave them unloaded while exploring/in another dimension, and return after 30 minutes, two hours and eight running-world hours. Confirm partial progress and multiple completed additions appear in yielded batches, foremen do not need to walk for matured away work, unused time carries across commissions, ordinary nearby projects still use a walking builder, and population/mega gates still apply. Check exact resource consumption, resident admission limits and one-time room stock.
- Save/reload while elsewhere, close the world for several real hours, and test a running/paused Realm or dedicated server. Only advancing world time should earn credit. Test sleeping/time advancement, backward clock changes, the eight-hour unspent cap, repeated same-tick scans and two-player simultaneous returns. Pausing autonomy or defeating a town must prevent new credit/catch-up without erasing earned balances.
- Place player buildings/storage/valuable blocks on likely plots while a town is away; return and confirm surveys preserve them, try another valid site, or retain credit while blocked. Check source-biome snapshots/cost changes and unavailable custom biome rules. Blocked retry time must not instantly drain the away backlog in repeated failed surveys.
- Unload candidate plots, then load them without restarting. During a developer catch-up build, unload chunks after partial placement and again during rollback/recovery. The durable journal must remain, automatic recovery must precede new work, and no partial build/resident/loot claim may duplicate. Inspect fixture support/bed halves/doors/lanterns/ladders under actual native block updates.
- Measure return-time tick/frame cost on Android and Xbox split-screen with several towns and large monuments, especially near the loaded-resident admission budget. Verify one construction transaction and yielded reads/placement; no ticking areas or forced chunk loading should be added.

Minecraft retail: **pending**. Android: **pending**. Xbox/split-screen: **pending**. Mock-engine tests validate orchestration, not real block physics, loading behavior or device performance.

## Mega-structures, autonomous development and pillagers (0.14)

- Import an old copied world, a new world and a saved active construction job. Confirm historical geometry, UUIDs, donations, inventories, resident identities, journal recovery and loot claims survive. Enable Content Log and check all new entities, native texture/material/animation references and component definitions without experiments.
- Inspect all 35 families and all three compositions using the catalog in a prepared developer town. Confirm dimensions, distinctive silhouettes, actual local-material snapshots in different/native/unknown/border biomes, reachable visitor rooms, supported spiral stairs, safe viewing rooms and chest access. Clock faces are decorative; arena pitches, dry viaducts and sail shells need visual checks. Test world-height limits and unloaded/obstructed plot surveys.
- Exercise every unlock boundary (6/12, 10/24, 14/40), including selected fully funded projects after a resident death. Supplies must remain while locked. Confirm original native villagers do not inflate the managed count; unloaded managed residents keep their records. Test manual population targets and progressive defaults. Journaled builds must still recover after later population losses.
- Build a mega-project in Survival using shared deliveries. Interrupt walking, excavation, placement, stocking and save phases. Verify one completion/loot claim, preserved player edits, retained source biome and no unprotected structure cells in tree/quarry/reinforcement systems. Measure large-building tick time on Android and Xbox split-screen.
- Leave friendly towns nearby for at least 20 real active minutes and a landmark commission for at least two active hours, allowing longer for large material requests. Confirm visible budget progress, autonomous housing/workplace/monument selection and ordinary builder construction. Deliver the last unit to accelerate; no player chest/inventory items should disappear. Toggle autonomous growth, reload, leave range, skip time and return; version-0.15 away time must be banked once and applied safely on load. Check five-active-minute blocked retries.
- Find native outposts with three or more pillagers and ordinary roaming patrols. Verify only recognizable tall outposts register, proximity rules avoid duplicates, old friendly towns never change faction, and initial stages remain saved. Record missed/false-positive outpost heuristics. Test two players discovering the same camp concurrently.
- Watch pillager foremen construct ordinary and unlocked mega-projects. Confirm only hostile settlers move into their houses/workshops, no friendly trade screens appear, job routines persist, idle hostiles attack suitable targets, working foremen prioritize their plot, and normal villagers/golems react appropriately. Native melee, door/path navigation, appearance and spawn eggs require actual engine acceptance.
- Kill founders/settlers/foreman in varying orders; unload survivors and reload between deaths. A missing actor must not count as dead. Killing the foreman while residents remain may replace him; killing every tracked member stops addon recruitment/development and retains structures/loot. Native outpost respawns remain native. Repeat in Peaceful and other difficulties and document engine behavior.
- Grow several towns toward 64 additions and 64 residents, including source-biome snapshots and large journals. Test content-addressed record/terrain shards, interrupted chunk writes, failed reference publication, missing/corrupt data and recovery from a backup. Compare performance near the 128-loaded-managed-resident admission budget during quarry/construction activity.

Minecraft retail, Android and Xbox/split-screen acceptance: **pending separately**. Automated engine mocks and schematic inspection do not establish device compatibility or Marketplace readiness.

## Specialist jobs and population (0.13)

- Import an upgraded copied world and a fresh world. Verify the custom resident loads without Content Log errors, all seven biome clothing layers and profession overlays render, and all 20 specialist roles offer the documented five trades in native trading screens. Confirm old villagers, player names, locked trades, inventories, building geometry, chest contents and pending construction remain intact.
- Build spare housing and standalone/attached workplaces. Confirm named citizens arrive gradually, staffing waits for intact beds and fixtures, citizens take jobs without replacement, and the roster names/addresses match. With cheats, test each specialty's worksite, daily phases, native stock exhaustion and once-per-day restock, skipped nights and reloads. Breaking a fixture must prevent next-day stock replenishment. Player chests and one-time loot must stay untouched.
- Watch navigation through doors, stairs and streets during work, evening and night. Custom residents should approach fixtures/beds, without teleporting or claiming the unsupported vanilla sleep goal. Record blocked routes, nearest-block destination differences and native trade animation behavior. Ordinary villagers should retain normal sleeping/breeding and POI claims.
- Set each population target and reach it with sufficient beds. Lower the target below the current count; existing people must stay. Unload/reload villagers and whole villages repeatedly; identities, reservations and stock must survive without duplicates. Observe an actual death and later replacement into its freed bed. Test two players recruiting simultaneously, Android touch interaction, Xbox controller interaction and split-screen sharing.
- Measure tick time and navigation at 16/32/48/64 added residents, and across towns approaching the 128-loaded-managed-resident budget, alongside large construction and active quarries. Confirm save failures/record-size guards defer arrivals without leaving orphan actors or losing existing records. The budget prevents new admissions; it does not unload/cull already saved actors when several villages become loaded together.

Minecraft retail: **pending**. Android: **pending**. Xbox and Xbox split-screen: **pending**. Node mock tests do not verify these engine/device cases.

## Quarry and pipe acceptance (0.12)

- On Minecraft retail, verify all four custom blocks, material slots, model UVs/collision, creative inventory entries, crafting unlocks and self-drop loot. Compare all six pump arrows with actual transfer direction. Inspect the Content Log without experimental toggles.
- In Survival, craft the blocks and build 4×4, 5×5 and 17×17 frames from all four controller corners. Check closed-frame detection and displayed bounds, chest linking on touch/controllers, depth selection, Start/Pause, and sneak-with-item placement against machines. Try broken, oversize and unloaded frames and overlapping excavations.
- Mine normal terrain and each ore with the installed unenchanted diamond capability. Check native drop amounts, no extra loose items/XP, gravel/sand falls and exposed fluid behavior. Check unsupported blocks, inventories, bedrock, waterlogged blocks, protection tags and added village-building volumes. Confirm the chosen depth and perimeter remain intact.
- Test every fuel category and mixed fuel-chest slot order. Confirm the exact documented credit, plain-fuel protection, no consumption on air/full storage/unloads, and preserved reserve after reload and pause. Check depth limits near minimum world height.
- Fill output completely and leave partial-stack space. Check all-or-nothing drop capacity, automatic resume after removal/pumping, and separate fuel/output double-chest handling. Retain unrelated named/enchanted items in the output inventory.
- Build horizontal/vertical pipe runs, branches, loops, a 128-segment component and an oversize one. Test all six pump directions, source/destination chests/barrels, partial/full destinations, broken pipes, source double-chest aliases and multiple pumps targeting the same inventory. Verify native names/lore/enchantments/other item data survive, with no scripted dropped/buffered items.
- Unload controller/frame/working area/chests/pipe branches, leave simulation range, save/reload and return. Verify no force-loaded chunks or offline catch-up, consistent progress/fuel and automatic restart after ordinary pauses. Test two Xbox split-screen players and Android joining the same world; work must execute once on the authoritative world.
- Interrupt each operation phase in a developer world: before intent save, after air placement, during fuel/output writes and before completion save. Check valid replay once, chunk waits, pending-chest pump locks, controller dismantling prevention and preservation of foreign terrain/items on conflicts. Test hoppers and another addon editing linked containers; record crash ambiguities and native transfer semantics explicitly.
- Break/reposition machines, explode a controller, replace it, and recover pending work. Verify stale menus/links do not change another player's configuration and malformed records preserve data while pausing machinery. Monitor tick time with several maximum-size networks/quarries, other village construction, Android and Xbox split-screen.

## Import and basic discovery

- Import the `.mcaddon` on retail Android or Windows Bedrock 26.40+ (engine 1.26.40). Confirm stable server API 2.9.0 resolves, both packs load without Content Log errors, and experimental toggles remain off.
- Use a copied creative world containing a plains village. Approach at least three nearby vanilla villagers. Confirm one discovery message and no duplicate settlement registration while moving around it.
- Explore several distant villages. Confirm their initial stages differ and initial additions match the reported stage. Surveying should finish while players stay nearby. Building failures must not stall other villages.
- Confirm starting cottage/market designs vary across distant villages and remain stable after reload.
- Test a player-built settlement and an abandoned village to establish the heuristic's limits. Test a village larger than the 96-block matching radius for duplicate detection.

## Construction and residents

- Verify cottages and inns have complete, correctly oriented doors and bed pairs. Check roofs, lantern attachment, usable entrances and resident navigation.
- Confirm every village has one resident builder, including hamlets with no market. His normal interaction should open projects; sneaking while idle should open trades. Other villagers keep normal trading and sneak-to-project behavior. Verify touch prompts and controller behavior.
- Place a chest, farm, tree and solid blocks in candidate plots. Confirm no structure overwrites them. Try water, slopes, deep snow and unloaded plots. Clear a flat plot and retry after a failure.
- Deliver the final materials for each normal project. Confirm the builder automatically walks out without requiring Build, reaches the ground marker, and builds the foundation, walls, roof and furnishings in stages. Verify he stays outside the footprint, returns to idle, and the marker disappears.
- Block his path. Confirm the 90-second timeout keeps contributions and enables retry, without teleporting. Remove the marker or modify the site during construction; verify cancellation preserves player changes and removes owned partial construction.
- Exercise all 264 selectable designs using Choose building / variant. Confirm original buildings, larger houses, stores/stalls, trade workshops, attached homes and civic/defense structures render correctly. Check each footprint, door, roof, chimney, bed, workstation and worker standing area.
- Build an attached trader shop and a standalone store followed by a separate longhouse. Verify the planned home/work addresses differ only in the standalone case, staffing waits for beds, and repeated surveys/reloads do not duplicate workers.
- Check real native profession, trading, bed and job-site claims for armorer, toolsmith, fletcher, tailor/shepherd and librarian workers. Planning assignments are not proof of actual native ownership. Confirm existing trade-locked villagers keep their trades. Record current limitations in native routing and custom merchant commutes.
- Verify normal player-operated anvil/grindstone behavior in repair shops and contained water in both well designs. NPC repair service is not implemented.
- Climb both lookout towers, the stone battlements and the gatehouse. Check every ladder support, exit onto the platform, railing, roof/head clearance and safe descent. Test opening each gate and walking through its passage. Check the courtyard is enclosed when its gate is closed, with no unintended step-over route.
- Verify a barracks supplies housing for an armory recruit, the reinforced armory takes exactly one iron block, new supply chests contain appropriate one-time stock, and neither guard stations nor towers spawn combat guards. Guard combat and patrols remain unimplemented.
- Check both town squares: use the bell, inspect benches/lighting and verify the fountain stays contained. Town gathering behavior remains governed by native villager AI.
- Leave during surveying and return later. Test saving/reloading while the builder walks and while construction is partly complete. Confirm terrain recovery, retained contributions, restart and exactly one completed building with the correct inhabitants. Corrupt/unsupported journals should pause scripts with a useful content log entry.

## Building plaques and identification

- Build small homes, shops, civic structures, basement/hillside homes, estates and seeded castles. Verify each has a supported sign beside its front approach, outside the footprint and clear of paths, doors, other buildings and construction markers. Check both sign faces, orientation, full name readability and native sign state/component acceptance in the Content Log.
- Confirm every saved name contains 3–6 words (currently four), uses only 1–2 digits for a number word, and is unique across several towns. Match the exact name in the builder's reinforcement menu, receipts and residents' home/work addresses. Reload and revisit; names must remain unchanged.
- On Android tap either face and on Xbox use the controller interaction. Verify the read-only details show exact durability, next-level strength, remaining/delivered resources, location, design, palette and room/floor counts. Hold the interaction button and test two split-screen players simultaneously; avoid duplicate/stuck forms and preserve ordinary interactions with other signs.
- Deliver partial supplies, finish multiple reinforcement levels and explode matching original blocks. Check remaining material counts and blast-reserve percentage update, with exact amounts in details. An unreinforced building says No armor; normal player mining must still work. Never imply the reserve measures intact structural blocks.
- Break a plaque and reload/return; verify it restores without loot refill or changed names. Replace its position with a chest, differently labeled sign or solid block; preserve that replacement and all contents. Clear the obstruction and confirm restoration. Block all initial candidate positions or unload their chunks; retry without overwriting player blocks or suspending other village functions.
- Upgrade a copied 0.9 world containing completed buildings, partial reinforcement donations, loot claims and interrupted construction. Verify saved names/plaques are added safely, old footprints and inventories remain intact, pending work recovers, and contributions/levels/wear remain unchanged. Check large town records remain below the dynamic-property guard.

## Expanded buildings, excavation and chest contents

- Check all 86 structure types offer three to five distinct designs through paged type/design menus on touch and controllers. Compare footprints, roof profiles, materials, windows, entrances and room uses. Review the generated catalog and schematics against actual builds.
- Walk every room and floor of the ten house styles, including the six-floor designs, basements, balconies and accessible roof terraces. Verify every pair of bed halves, door, stair flight, ladder backing and light source survives real block updates and villager navigation. Voxel navigation is not proof of native mob pathfinding.
- Count physical mansion rooms: 56/56/60 across 4/7/10 floors, and mini-mansions 12/30/42 across 3/5/7 floors. Check landscaping, connected yards/courtyards, pathways and roof gardens. Confirm large captures/construction/rollback remain responsive on the tablet and split-screen console.
- Build hillside designs with a clear front approach against natural slopes. Include basement soil, mixed stone, ore seams, water, a chest and crafted structures. Reject valuable/unsafe cells. Change a captured natural cell before excavation and verify it is preserved when work cancels. Test at build-height limits and with chunks unloading during work.
- Generate several villages' castles in each of five families. Confirm every layout includes a usable hall and treasury/storehouse, connected corner towers/spires, wall walks and accessible optional kitchen/stable/barracks/library/jail modules. Check real gates and railings, and verify the same seed/layout survives reload and interrupted construction.
- Save/reload large jobs with sharded terrain journals. Interrupt shard writes in a developer world and confirm the old reference remains readable, missing/corrupt chunks fail closed, successful recovery keeps materials, and old shards are collected after commit.
- Open chests in kitchens, bedrooms, libraries/classrooms, workshops, clinics, pet rooms, stables, towers and treasuries. Check plausible room/structure contents and all fourteen biome families. Confirm chest lids open and players can stand beside them; test double-chest pairing and native block-state acceptance.
- Empty chests, reload, reinforce repeatedly, break/replace a chest and leave/return. Confirm no automatic refill. Put player items into an unstocked chest and verify they are preserved. Inject a save or inventory failure to check claim rollback/retry without duplicate items. Test multiple players opening chests during final stocking.
- Upgrade copied version-0.7 worlds with completed structures, stacked reinforcement, partial construction credit and interrupted jobs. Confirm old material layouts and inventories are untouched, funded old projects retain their original design and new commissions get decoration version 1.

## Open shafts and spiral tower stairs

- Climb every step in the tower windmill, star observatory, Spiral watchtower, Sky-stair spire and all four corner towers in each new castle family. Verify native jumping, two-block head clearance, top landing openings, beds, chests, lights and exits with touch/controller controls. Test two players meeting on the stair and record fall risks for railing refinement.
- Verify shafts remain open between lower and upper rooms without intermediate full room slabs. Confirm the upper room height and actual furnished floor/room counts match the catalog. Compare several castle seeds and basement-ground offsets.
- Upgrade old copies containing each of the five original castle families, old spires/lookouts and interrupted jobs. Confirm exact original cells, beds, inventories, seeds, credit and recovery are preserved; only new commissions use new variant IDs.

## Community structures and single-source biomes

- Build all thirty new layouts. Check every room, floor, ladder exit, dome, static mill sail, saw yard, glazed roof, bath/pool containment, civic portico, mailbox shelf and animal bay. Walk animals through the stable’s wide main gate and bay gates. Verify static machinery and physical rooms without claiming automated services.
- Check bakery kitchens, grain stores, mail sorting/records, plant nurseries, baths and stable supply chests. Loot them, reload and reinforce; no refill. Confirm naming/plaques and builder requests for all ten types. Check native farmer/toolsmith/librarian workstations and worker spawning on clear floor positions.
- Build every type on biome borders, including a three-biome junction and basement/hillside layouts. Verify the saved point is inside the footprint and its exact biome determines the whole shell, roof, framing, landscaping, supplied biome loot and plaque material/source label. Nearby foreign trees/flowers/ground must not influence choices.
- Include deserts, treeless snow/ice, taiga, tropical forests, custom tagged terrain and unknown IDs. Verify no imported secondary roof wood or generic grass/oak shrubs appear in incompatible sources; fixtures may use crafted materials. Check native support/placement behavior for each substituted material, including log-to-masonry state conversion and custom vegetation.
- Register ID, tag and namespace material rules for a custom biome. Confirm only source-matching declarations apply, missing custom materials do not silently become plains blocks, and unsupported opaque sources retain donations without editing terrain. Clear/expose supported source resources or register a valid local palette, then retry.
- Change registry/biome settings during walking and partly completed work, save/reload and recover. Confirm the source point and full material decisions stay pinned, all contributions survive, and historic pre-0.11 jobs/buildings remain unchanged. Check 16-building town record sizes on the tablet and console.

## Biome materials

- Build cottages, shops and civic structures in all fourteen palette families. Check wood species, roof/base/cloth materials, door states, fence/gate shapes, ladders and workstation access in the Content Log and in play.
- Survey a plot across a biome boundary. Confirm the local request can increase, old credit remains, only missing supplies are taken, and the completed building uses the plot's palette. Test all masonry substitutes and optional item tags.
- Add an unfamiliar biome with climate tags, then an opaque biome ID with nearby custom ground/vegetation. Verify tag/terrain/neutral fallback and explicit namespaced registrations, including unavailable custom blocks. Check compatibility with each actual target biome add-on; automatic inference is not a guarantee.
- Save/reload during a themed build; change biome rules while work is interrupted. Confirm the same plot/materials recover. Upgrade a schema-3 world with old completed and interrupted buildings and verify canonical materials remain unchanged.

## Cooperative growth

- Join with two distinct Microsoft accounts. Open the same village menu on both devices. Contribute on each in turn and verify one shared total.
- Leave a menu open while another player completes a project. The stale menu must not charge for another project or dispatch twice.
- Confirm only remaining required quantities are taken. Mix wood species and wool colors in multiple stacks; include named materials, unrelated items, empty inventory and surplus supplies. Compare each request with the documented cost table and ensure the optional lodge alone requests rare materials.
- Upgrade a copied version 0.1 world with partly funded projects. Verify old oak/white-wool contributions convert to generic logs/wool and surplus credits carry forward.
- Upgrade a version 0.2 save with completed buildings and an interrupted build. Verify legacy variants keep their original footprints, recovery still works, and the new per-town save registry retains contributions and addresses.
- Change the selected design while another player has a project menu open. Confirm stale menus do not take materials for the wrong design, duplicate designs are unavailable, and prior contributions carry forward.
- Leave and rejoin the world. Confirm starting stages, contributions and completed projects persist.

## Daily activity

- At a completed market, wait through a full day/night cycle. Confirm at most one visitor for that village/day and departure at night.
- Reload during a visit, leave chunks unloaded overnight, sleep through the night and move time backwards in a test world. Confirm visitors do not multiply or become permanent.
- Confirm the prototype builder's finite stock behavior matches the documented limitation.

## Stackable reinforcement

- At the builder, choose Reinforce existing building. Verify every completed design and biome palette has a valid request; no vanilla building is listed. Confirm level-zero buildings use ordinary explosion behavior.
- Deliver part of a request, save/reload, then finish it from another player. Verify remaining quantities only, separate construction credit, protected keepsakes and no extra level from a stale confirmation. Check missing/unloaded builders and failures do not take supplies.
- Reinforce the same building at least three times. Check linearly growing capacity/current durability, unchanged per-level cost, and persistence. The original plains cottage should cost 9 logs and 3 common masonry and add 376 points per level. Repeat at the village's 16-building limit.
- Detonate TNT and creepers near matching original walls, doors, fixtures and player edits. Check exactly which blocks the real impacted list supplies. Confirm one durability point per protected unique block, normal destruction on depletion, no duplicate drops, normal entity damage and exposed surrounding terrain. Check open-door states and same-material replacements explicitly.
- Cause several blasts in one tick and across adjacent buildings. Confirm no reused reserve and independent per-building pools. Add a reinforcement before the deferred damage save and verify both operations survive reload. Force a transient property-save failure; points must stay spent and later persist.
- After blast wear, add a level: only that level's points should be added. Destroy blocks manually and confirm reinforcing does not repair them. Verify normal mining/Creative removal and remaining fire/lava/door-breaking limitations. Check interaction with actual biome, protection and explosion add-ons.
- On Android and Xbox split-screen, check menu readability and behavior during repeated explosions in expanded villages. Explosion filtering, native secondary block updates and real device performance remain unverified until these tests are run.

## Tree harvesting

- In Survival, fell each supported tree type from the bottom, middle and an upper log/branch. Include two-by-two spruce/dark-oak/jungle trees, mangrove roots, planted sapling-grown trees and trees with diagonal branches.
- Measure a normal log break and a whole-tree chop with bare hands and multiple axe tiers. Test Efficiency, Haste and Mining Fatigue, tool changes, hotbar changes, airborne/underwater mining, and high latency. Verify three complete mining cycles and the native crack resets; record how close elapsed time is to three normal cycles.
- On Android, hold the normal break control across the first two server-cancelled breaks. Repeat with Xbox controllers and split-screen. This behavior is unverified: it must not be described as smooth continuous three-times mining until observed on device.
- Release partway through, switch target logs, leave/rejoin and change tools. Confirm no banked progress bypasses the intended work. Creative and Adventure should remain single-block operations.
- Verify the initiating native break is cancelled without a loose first-log drop. Confirm a grounded, three-quarter-block-high custom stump remains even when cutting an upper branch; two-by-two trunks retain four custom stumps and mangroves leave one grounded mangrove stump. Cut each stump in one native mining action for exactly two matching planks and no log. Save/reload before cutting, try two players together, and replace a stump with a placed log to confirm its reward is cleared. Check remaining logs, leaf-block items, native sapling/stick/apple probabilities, cocoa maturity, propagules and vines. Confirm non-apple trees do not invent apples. Bulk Fortune/Silk Touch are not implemented. Count loose item entities during large-tree harvests and check tablet frame rate.
- Verify exactly one durability use per accepted tree and per separate stump cut, including Unbreaking, nearly broken axes and swords, failed drops and tool changes before deferred commit. Repeat with the tile-drop rule disabled; there should be no planks.
- Test touching canopies and neighboring trunks; confirm felling does not clear a forest. Include generated buildings, new player-placed timber, persistent leaf hedges, old timber structures and treehouses. Placement history is incomplete for pre-existing structures; document any false positives or false negatives.
- Save/reload between harvest batches and leave chunks while felling. Confirm checkpoint recovery, intact unprocessed blocks and no duplicate drops. Force a drop failure in a developer world and verify batch restoration/retry.
- Have two players chop different logs of the same tree simultaneously, and four players chop different trees. Confirm single payout, bounded queued work, clear progress messages and acceptable responsiveness. Repeat with the tile-drop rule disabled.

## Custom stump blocks and upgrade checks

- Inspect all nine wood types in-world and in the Nature creative category. Check species bark/end grain, a 12/16-block height, a 12-unit stem and a flare across the bottom 3 units on all sides. Compare selection/collision height and the shared geometry schematic. The collider is an outer box, not a separate collision shape per root step.
- Check native bare-hand/axe speeds against ordinary logs, including every axe tier, Efficiency, Unbreaking, Haste, Mining Fatigue, water/airborne mining and nearly broken tools. Static definitions and mock tests do not establish actual digger-tag/tool behavior.
- Confirm exactly two matching planks on Survival mining, no extra log/stump item, no Fortune/Silk Touch change, native Creative/Adventure restrictions and the tile-drop rule. Check native explosions and dropped-item rendering.
- Upgrade a copied version-0.8 world with marked log-shaped stumps, including unloaded/negative-coordinate positions and a partly harvested mangrove/2×2 tree. Loaded old stumps should convert without drops, untouched old jobs should resume with custom targets, and replaced/player-placed logs or storage must remain unchanged. Test a cut just before conversion and failed writes, then reload again.

## Target platforms

- **Android tablet:** read and operate forms using touch, use sneak interaction reliably, and explore/build near several villages without noticeable stalls. Record tablet model, Bedrock version and frame behavior.
- **Xbox:** load the add-on world using the supported Realm testing route, test controllers, then test two to four local split-screen players. Confirm independent menus, shared progress, correct entity rendering and acceptable frame rate during construction.
- **Cross-play:** Android and Xbox players should see the same buildings, resident counts and contributions. Test host disconnect and reconnection.
- **Mac:** record the actual Bedrock launcher/runtime before treating this as a target; official native macOS Minecraft is Java only. Test that setup separately if available.

Record device/version, steps, observed behavior, screenshots or video, and any Content Log errors. Keep Marketplace readiness pending until these tests and the applicable partner review requirements are complete.
