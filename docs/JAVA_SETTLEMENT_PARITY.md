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

- Bedrock’s ten-member llama convoys, roadside cargo and multi-leg trade network. Native loaded-world exploration, supplied roads/guarded bridges, route repair/upgrades and real-worker founding teams use the Routes controls described in [Java setup](JAVA_EDITION.md). Native bridge materials retain oak/cobblestone; road surface upgrades now use a saved native source palette; same-faction guarded resident cargo runs are separate controls.
- Additional profession-specific production services; public-space orders now have the native paths described below, with exact-source full gates still pending admission.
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
This resident transport remains separate from the issue 8 company-convoy worker draft. The latter adds independent crew/llamas, physical cargo, multi-leg walking and roadside recovery, with native gates still pending. Its real linked-store cargo differs explicitly from Bedrock’s procedural production recipe; see [the source/evidence ledger](implementation/NATIVE_CARAVANS.md).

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

## Issue 10 public-space source coverage

`PublicSpaces` owns external plaques, paid reinforcement, supplied building light
and paver audits, all twelve shared furnishing designs and level-one lightpost
upgrades. `PublicSpaceRules` validates layer budgets/donations and native plaque
line lengths. `PublicBlastLedger` persists spent blast budget independently of
settlement caches. `PublicBlastRecovery` retains pending native decisions with
receipt-token replay and a ledger-bound companion identity. `PublicSpaceCommands`
exposes the player controls. `PublicExplosionMixin` intercepts native explosion
destruction only; `PublicBlastMutationMixin` observes successful cell replacement
without cancelling mining. Their reader
coverage is the illustrated Java public-spaces command page and the existing
reinforcement/village chapters. No new entities, blocks or recipes are registered;
the existing native light-paver block/item/recipe remain unchanged.

The shared generator exports full-bill reinforcement and public furnishing modes;
its furnishing mode freezes source-biome observations and delegates to actual
`streetDecoration`, `postBlocks` and `postSupplies` rather than parallel geometry.
Legacy building templates are read with their saved native palette; seeded ones
use the saved layout/decor version and complete source palette. Paid protection
pins the authored cell/material map in an additive save field so an explosion
immediately after reload does not depend on generator latency. Existing layout,
stock, migration and construction journal keys are preserved.

Bounded development fixture/API checks do not establish engine crash acceptance.
New native tests are authored for physical signs, real pack payments and metadata,
blast versus player mining, lighting/paver costs, old stock preservation, saved
site palettes and native entity-file proof interruption with a fresh participant
and journal. Native runtime execution and full source gates remain unrun pending
an explicit frozen manager grant; physical Minecraft/Android/Xbox, hosted and
macOS evidence are separate and unclaimed. Generated guide/PDF/artifact verification
is deferred under the current user pause.

Public blast proof failures retain a separate native decision intent before attempting
a receipt-token debit. A repaired matching before/after ledger image is forced and
read back before retry can confirm spending. Replayed original block effects do not
repeat entity damage; changed/mined cells cancel their pending effects. Successful
native replacement is observed without cancelling player mining, so a same-material
replacement does not inherit old deferred blast damage. Saved unplaced plaques use
the same complete safety predicate on initial selection and every placement retry.

Deferred exhausted-cell retry keeps its checked record before invoking the native
callback. The record pins source identity, effect owner and cell generation;
owned native mutation records its post-state for reconciliation after a callback
exception. Callback return or a matching owned generation confirms that cell
before retirement. External edits, ABA replacement or lost source ownership
invalidate the old cell effect. The callback's normal drop channel is staged
until cell confirmation. Each queued stack then receives a stable native item UUID
and an exact component/position/decision-bound publication intent. A private candidate
blocks player/hopper collection and merging until its public afterimage is forced,
read from the physical native entity region and checked as a typed item receipt.
Only that positive receipt releases the item and advances the queue cursor; a
collected released item is never recreated from entity absence. Fresh readers
reconcile an interrupted write/publication with the same UUID and payload. Earned
queued loot can finish after a later player cell edit without repeating cell damage.
These are receipts for this explicit normal-drop channel, not transactions for
global explosion side effects, native entity transport or arbitrary backups.
The targeted production-hook regression covers the former retirement/callback gap,
actual pre/post/drop callback exceptions, fresh decision readers, later completion
and source/player-generation changes. The publication regressions inject actual
spawn/native-write/native-read/proof/release failures, reconstruct items from
physical region bytes and exercise native player/hopper collection with opaque
item components and later foreign cell edits. These cases remain authored/typechecked
until the manager admits the full native run.
