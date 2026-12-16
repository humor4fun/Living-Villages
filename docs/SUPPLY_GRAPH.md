# Settlement supply graph

The Builder’s **Supply graph (read only)** browser is informational. Every building family remains selectable. The graph does not add recipes, production services, item reservations, food consumption, training requirements or construction unlocks. It does not take ownership of stores or spend materials. Current free basic clinic treatment remains free.

Bedrock opens an ActionForm browser from friendly Builders, the hostile Foreman inspection screen and the construction-in-progress screen. Select an economic group and a node kind, then follow upstream/downstream links and page controls. Java uses native clickable chat links from the Builder or `/livingvillages supply`. Subsequent Java links carry the selected settlement ID; moving closer to a different town does not silently change the inspected town. Moving outside inspection range closes/rejects further navigation.

## Definitions and coverage

`docs/implementation/buildings.json` and `professions.json` remain the tracked proposed-service plans. `node tools/generate_supply_graph.mjs` exports their exact input/output/staff/equipment descriptions and issue identities into `supply-plans.js`, together with actual layout-dependent workplace roles. The generator has a read-only `--check` gate in `npm run check:source`. The runtime graph validates all 89 actual building families, 41 professions, four distinct special roles, every reference, resource item list and explained cycle. Saved building IDs, variants, profession appearance IDs and role lifecycles are unchanged.

The shared graph has separate nodes for:

- Completed building families and the 45 stable role identities.
- Proposed services from each tracked plan, always labeled **planned**. A finished building, a fixture, initial chest loot or ordinary trades do not implement these services.
- Existing native trades, current field duties, commissioned construction and the free basic clinic. These baseline services do not claim that the proposed expanded service is finished.
- Explicit commodity links and equipment descriptions. Proposed commodity links explain relationships; they do not define new recipes, quantities or mandatory alternatives. The full plan requirement descriptions remain available in each node’s detail.

The graph describes renewal loops explicitly: food supports food-producing workers, toolmakers use mining/forestry products, and buildings host the staff who attend them. Players can bootstrap with supplied goods. These loops are never progression gates or a new food tax. A new runtime service must add a real native observer/adapter and tests before replacing its planned-service status; closing an unrelated issue or supplying a node does not change that status automatically.

## Counts and readiness

Only the selected settlement’s completed records, saved roster and explicitly linked stores/managed packs are inspected. Another settlement’s residents and unfinished commissions do not become capacity. Unloaded recorded members remain visible as recorded members, separately from loaded/operational counts. Convoy membership belongs to its origin settlement and remains distinct from resident professions; pack llamas are not Caravan Crew. Java’s unimplemented Foreman and physical Caravan Crew duties remain unavailable.

`[-]` means absent from the observed scope. `[~]` means present/recorded but not verified operational. `[+]` means an existing duty/service has a verified loaded member and the relevant current readiness observation. Member IDs and completed-building identities are deduplicated: one Healer with both clinic and trade observations is one operational Healer; several staff at one clinic do not turn it into several completed clinics. Planned services always have zero operational capacity.

Clinic observations recheck an attended, intact clinic station, including retained full Java building snapshots. Field observations recheck loaded actors, current duty status, usable equipment and relevant loaded work sites. Active depot reservations exclude field readiness immediately, even before the next worker tick replaces cached status; inspection uses the runtime reservation predicate without stepping or rewriting orders. Final native operation, stock/payment, output, safety and patient cooldown checks remain authoritative; a graph observation is not a reservation or guarantee of the next action. Java can read existing native offer availability; Bedrock cannot verify shop stock through the same API and directs players to the native trade screen instead of inventing an operational shop count.

Physical stock counts use linked stores and packs, excluding protected named/enchanted personal items. Abstract building credit is separate. Observations are bounded (96 inventories and 4096 slots). Unloaded owned packs or stores, an exhausted survey or ambiguous double-chest aliases produce explicitly labeled lower bounds. Two towns intentionally linked to one store may both observe that shared stock; neither receives an exclusive allocation. No inventory is modified, reconstructed, confiscated or locked by inspection.

## Shared guide organization

The same graph classifications and ordering drive the actual guide’s economic chapters, building profiles and profession profiles: food, materials/construction, textiles, care, logistics/government, knowledge/community, defence/refuge and landmarks. Nested chain examples link to the real profiles. Profiles distinguish existing duties from their proposed service goal. Building, profession and special-role profile anchors, cover artwork, alphabetical indexes, glossary and setup/command appendices remain; page lookup numbers are recomputed after organization. Introductory controls and the separate workshop-object directory remain ahead of the economic chapters, and workshop recipe markup is preserved.

Authored source and in-memory navigation/classification checks are updated. Guide artwork/HTML/PDF regeneration, visual page-layout inspection and release packaging/publication are deferred under the current user pause. No visual or device acceptance is asserted.

## Validation and device work

Focused tests cover complete catalog/plan coverage, dangling references, resource validation, cycle explanations, planned-service claims, shared native/Bedrock two-town vectors, duplicate readiness observations, foreign/unloaded/dead members, unfinished capacity, real stock observations, broken clinics, special-role membership, double-chest aliases, read-only navigation and preservation of journals, credits and native keepsakes. Native unit tests consume the same observation vectors; native GameTests inspect actual entities, intact/broken blocks, retained full building snapshots, bound town selection and untouched native items.

Physical Minecraft, Android and Xbox acceptance remains pending. Check form scrolling and pagination on touch/controller, native chat links and distance rejection, different rosters in neighboring towns, shared/removed/unloaded stores, damaged tools and interrupted/reloaded construction. Compare graph highlights with actual workers and stations; confirm the free clinic and existing project selection still work normally.
