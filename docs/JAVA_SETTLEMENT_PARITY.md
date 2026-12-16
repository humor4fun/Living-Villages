# Java settlement controls and saved construction

This matrix tracks issue #6's concrete control port. Profession services remain
owned by their profession issues. The main illustrated guide chapters describe
Bedrock; the Java page and JAVA_EDITION.md describe native Java behavior.

| Control or shared rule | Native Java path / behavior |
| --- | --- |
| Builder project menu | Normal main-hand interaction; `/livingvillages` or `/lv`. Sneaking during idle preparation/survey/funding passes through to native interaction; sneaking during walking/building/finishing/stocking shows saved work status. |
| Mayor / village administration | Sneak-interact with a Mayor or ordinary vanilla villager; `/lv controls`. Normal Mayor interaction opens workforce controls. Other managed workers retain their supply/pack/clinic sneak paths. |
| Choose family and design | `/lv catalog [page]`, clickable layout rows, `/lv choose <type> [layout]`. Current catalog choices remain separate from retired snapshot/save keys. |
| Project status / shortages | `/lv` lists shared credit against the current bill. Before a survey the listing is provisional; delivery is accepted only after local pricing. |
| Player funding | `/lv deliver` takes only still-needed ordinary inventory supplies; named, lore-bearing and enchanted stacks are protected. Contributions remain shared after a choice or unpaid resurvey. |
| Growth and work switches | `/lv pause` controls autonomous funding; `/lv workpause` controls physical worker orders. Neither deletes residents or their inventories. |
| Retry / changed site | `/lv retry` checkpoints the saved request and refreshes walking timeout. `/lv resurvey` restarts an unpaid survey, retaining seed and credit. Paid construction cannot be replaced or resurveyed. |
| Homes / workplaces / roles | `/lv roster` lists saved homes, work reservations, manual roles and unloaded residents. `/lv workers` assigns professions. Clickable role actions use resident UUIDs; numeric command equivalents remain available. Automatic-workplace actions release a manual override without replacing the entity or pack. |
| Population target | `/lv population [target]` uses issue #29's SettlementPopulation helper for 16/32/48/64/128 managed residents per settlement. Fair bounded visits, lower saved targets and unloaded home reservations remain intact; lowering a target never removes residents. |
| Storage / equipment | Existing `/lv storage [worker]`, `/lv pack <worker>`, crop/pattern/clear commands and worker supply paths remain. Native packs and linked storage preserve item components and remain accessible to players. This port does not invent profession processing services. |
| Creation variation | New intent saves a uint32 seed before generation. Shared blueprint/furnishing functions generate exact seed-specific geometry, beds, workplaces, room loot and bills; full native snapshots pin pending geometry. Castle modules and room layouts vary. No finite exported-seed pool is substituted. |
| Survey parity | Shared candidate radii, terrain/carving rules, inclusive final build layer and exits; three-block spacing covers every settlement’s completed buildings; one source biome with source-filtered native observations; shared local-material and contribution formulas. The survey records before-images by coordinates, then remaps their order when local material changes reorder construction. |
| Native admission | After background generation, the server checks request identity, seed, dimensions, block states and snapshot bounds. Before spending credit the builder rechecks loaded cells, protected equipment and exits. Construction waits on interference without overwriting inventories. |
| Old saves / interrupted work | Old full templates take precedence over current generation. Older pending records without a full template keep the historical exported seed-zero fallback. Their saved palettes, before-images, cursor, payment phase, stocked-container claims and native inventory components remain intact. New generating jobs restart with the same saved request and seed. |

## Independently missing systems

These remain absent until their own implementation lands; opening a settlement
menu or assigning an outfit does not implement them:

- Bedrock’s ten-member llama convoys, roadside cargo and multi-leg trade network. Native loaded-world exploration, supplied roads/guarded bridges, route repair/upgrades and real-worker founding teams use the Routes controls described in [Java setup](JAVA_EDITION.md). Native route materials currently use oak/cobblestone rather than biome-remapped families; same-faction guarded resident cargo runs are separate controls.
- Reinforcement/plaque delivery, street decoration, lighting retrofits and infrastructure upgrades.
- Mayor administration services beyond these controls: [#73](https://github.com/humor4fun/Living-Villages/issues/73).
- Quarry Operator field service and additional profession-specific enhancements remain tracked separately. Explorer, Road Builder and Pioneer now use native route orders; this does not claim the separate advanced profession enhancements.
- Builder maintenance beyond this construction/recovery port: [#82](https://github.com/humor4fun/Living-Villages/issues/82).

The historical output-bound audit at uint32 maximum seed covered all 273
layouts before the roof2 revisions.
The largest snapshot was `mega_chichen/mega_chichen_terraces`: 1,097,671 bytes
and 88,837 cells, below the 8 MiB/90,000-cell guards. That historical variant
remains in the exact native fixtures alongside cottage, housing, clinic, castle
and stadium examples.

The embedded GraalJS 24.2.2 context disables its polymorphic property cache:
with the cache enabled, the maximum-seed castle fixture reads incorrect room
coordinates while constructing chest candidates. Generic property reads preserve
the exact shared layout and loot without changing saved plans or shared sources.
The single generator thread starts on first admission and may expire after
30 seconds idle; its eight waiting slots remain available during startup.

## Evidence boundaries

Node parity fixtures execute the shared source and the linked generator for
representative seed/biome inputs. Java unit fixtures execute the actual embedded
interpreter and compare exact output SHA-256 against shared Node output. Native
GameTests cover interaction paths, survey rules and old paid journal/inventory
recovery. Full mock, native and combined integration results must be recorded on
the PR at the exact tested source. Device/graphical Minecraft, Mac, Android and
Xbox acceptance are separate and cannot be inferred from these tests.

Guide rendering, PDF generation and release/archive production are deferred by
the user's active batch policy. Authored guide instructions are updated here;
no deferred artifact stage is reported as passed.

## Issue #9: native hostile baseline

Pillager clusters of at least three within 32 blocks found a hostile camp only
beside the shared tall timber/masonry outpost heuristic. Patrols alone do not.
The managed hostile entities retain the native worker/villager inventory and
brain APIs, with illager geometry/texture and faction-directed supplied combat;
they are not vanilla raid participants. Discovery saves the original founder
UUIDs, faction and a new managed Pillager Foreman; it never converts vanilla villagers or raiders. Original entity IDs,
pack UUIDs and old construction snapshots remain unchanged. Missing faction
fields mean friendly. A missing native UUID lookup means unloaded/unknown;
only actual death events release membership. Final confirmed death of all
founders, foreman and managed residents defeats the camp. This is the baseline,
not the future persistent spawn-site defeat system.

The foreman walks to founding chests/barrels and consumes ordinary real supplies.
Newly completed camp containers join that saved store list. No later player
chest is automatically claimed. The foreman obtains its real supplies and tools from those camp containers;
autonomous hostile field harvesting is not implemented.
There is no ambient hostile construction credit. Missing tools, materials,
loaded terrain or a clear approach stop work with a status/shortage message.
The paid construction journal requires a loaded foreman and an intact axe;
construction wears it. Shared `pillager_v1` generation applies gray/black trim,
stone roofs, bars, cobwebs and decorative standards to actual cells and their
material bill. Completed records pin the source palette. Existing snapshots
are never restyled on load.

Hostile status is read-only: `/lv` reports progress and supplies, while project,
funding, role, pack and service commands reject hostile towns. Native entity
interaction cannot open hostile trades or accept direct gifts. Camp containers
remain ordinary accessible native inventories. Decorative standards cannot
create captains, raids or faction changes. Managed pillagers recognize native
illagers as allies; supplied defenders oppose players, villagers, golems and
opposing managed workers. Creative/spectator players are excluded. The free
friendly basic clinic and linked player stores retain their existing behavior.

Without pending Routes/Explorer work, Road Builders select an active same-faction settlement within 512 blocks and
place a dry one-block cobblestone route, consuming real masonry and shovel
wear. Obstacles, protected cells, water and unloaded terrain wait; this baseline
does not route around obstacles or build bridges. A Trader carries one real
native stack over a completed route, with an existing Caravan Guard carrying an
intact sword within 26 blocks. The guard follows and defends the trader. Both
stores and every visited road tile must be loaded/intact. Cargo stays on the
resident through unload/restart; death drops its native pack. Source and output
containers stay accessible. Opposing or defeated towns cannot exchange supplies.
This is a small native convoy, not Bedrock’s spawned ten-member crew/llama train,
procedural cargo recipe, roadside cargo or multi-leg network. Those differences
remain explicitly unimplemented rather than being called parity.

Native inventory handoffs and road payment use a forced native NBT WAL and
co-serialized chunk, entity and town receipts. Each native receipt is flushed and
read back before the next custody step can start. Restart resumes the original
identity from independent receipts; missing/changed/unsupported images or IO
failures preserve the WAL for inspection. There is no atomic-save assumption
across chunk/entity/town files. Only pending slot deltas are reserved; normal reads and unrelated public slots
remain usable. Hoppers/player transfers skip those slots, removal waits before
drops, and worker duties/death safely retain exact private custody. Unconfirmed
road surfaces and legacy uncertain markers stay blocked. See [the exact protocol](implementation/FACTION_CUSTODY.md).

Authored instructions were manually reviewed against the discovery, controls,
construction, death-event and transport paths. Focused Node checks compare exact
shared styled cells/bills. New native unit and GameTest cases are authored;
execution and exact evidence remain pending manager admission. Rendering, PDF,
packaging and publication remain deferred. No graphical/device/hosted acceptance
is claimed.
