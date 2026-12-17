# Native company caravans — issue 8 worker draft

Status: source implementation and authored tests, **not feature acceptance or PR readiness**.
Dependency: Routes PR 214, exact head `40811ed9a7db7eff86d6c2a4f494324f36dd79a9`, explicitly adopted on initial main `391fc4b7bdf865ef190f43beb921ab6159cb0526`. During source work GitHub confirmed PR 214 merged as `b40d8b119b2ff460efde6f76edabf029548f6978` at 2026-12-16T23:01:02Z and issue 7 closed normally at 23:01:03Z. The merged tree exactly equals the adopted dependency merge tree. Foundation 2 is already merged. No other pending feature head is adopted.

## Player behavior and source coverage

The authored illustrated Java appendix uses the existing caravan scene and documents every new public command. No new blocks, recipes, pack UUIDs or building layouts are introduced.

| Source | Behavior / authored player coverage |
| --- | --- |
| `Caravans` | Dispatch, eight crew/two animals, automatic direction/interval, per-person loaded waypoint progress, regrouping, actual guard response, disband, arrival totals, roadside collectors and archival; Java Edition caravan section and illustrated appendix |
| `CaravanRules` | Four live channels, 64 unarchived manifests, roster, five appearance IDs, commercial eligibility and one terminal owner |
| `CaravanItinerary` | One to 24 connected verified legs, orientation, adjacent steps, bounded relay joins; charter command |
| `CaravanProduction` | Half-rate running-world allowance for full settlements, durable 5–20-minute reservation and pending UUID before dispatch, cycle-safe same-faction discovery through full relays, preserving valid saved onward chains with a 24-leg bound; Java Edition support paragraph |
| `CaravanJournal` | Checked private authority, external-edit guard, immutable terminal owner, original payload/proofs and legal custody phases; recovery instructions |
| `CaravanCustody` | Actual chest/barrel and animal stacks, native chunk/entity writes, source proof before ownership and detached output proof before publication; recovery instructions |
| `CaravanCrewEntity` | `living_villages:caravan_crew`, neutral WanderingTrader-derived company identities, saved roles and native trades, outside resident recruitment/jobs; illustrated scene |
| `CaravanPackEntity` | `living_villages:caravan_llama`, real 81-slot animal cargo, native NBT, fatal-damage extraction and saved retirement; illustrated scene |
| `VillageClient` additions | Five crew textures plus charcoal variants and 1–3 visible chest bags per animal; native graphics acceptance pending |
| `VillageCommands` additions | `caravans`, `charter`, `caravancancel`, `caravancollector`, `caravanarchive`; dedicated authored command page |
| `WorkerRoutes` integration | Named commercial-road admission can connect a qualifying hostile recipient using an idle friendly Road Builder. The ordinary order entry still requires friendly endpoints. Existing custody, hostile-worker guards and route duty priority remain. |
| `caravan-parity.mjs` | Exports limits/roster and actual Bedrock Trader/Farmer/Blacksmith trade tables into the normal native catalog exporter |

The port uses real supplies in explicitly linked source stores instead of instantiating the Bedrock deterministic cargo recipe. It deposits actual physical native output, with item totals/receipts in the convoy authority, instead of duplicating those same goods as abstract builder credit. Existing town credit/unknown save fields are not rewritten or charged again. Named/enchanted/custom-component stacks remain exact stacks. These are explicit edition differences requiring review against full issue acceptance, not claims that new profession economic services are implemented.

Commercial road planning seeks the nearest qualifying friendly and pillager settlement within the existing route limit. It requires an existing idle friendly Road Builder, and ordinary route work still needs that worker’s real tools/materials. It does not assign hostile residents friendly duties or change resident/faction membership. Existing verified roads can carry pillager-chartered neutral companies in either direction.

## Checked custody and physical provenance

Each dimension has `living_villages/caravans/<namespace>/<dimension>/<UUID>.nbt` and an initialization marker. Production allowance is separately checked under `production/allowance.nbt`, with its initialization marker. Missing initialized authority fails closed; it is never recreated from a manifest recipe. Keep these files, chunk regions, entity regions and normal settlement state together in backups.

A stack operation records its original source address, exact encoded native item, immutable destination purpose and phase. Initial extraction is issued once. Source inventory removal and the matching native receipt are synchronous, then the complete native chunk/entity image is written, synced, directory-forced and read back. Only then does the private authority record the original address plus saved-image SHA-256 as `sourceProof` and enter `owned`. Once owned, recovery does not need the old source entity or container to remain alive. Terminal records retain the original payload and physical debit/credit provenance; arbitrary independently restored backups are not treated as Minecraft crash semantics.

Before credit, `admit` binds an actual empty native slot. Detached native NBT includes both the original stack and its receipt. Checked persistence/readback completes before the live item becomes available to players or hoppers. No native game action or tick can run between that proof and publication. If admission fails before publication, the original payload stays private. If public cargo is collected before the private completion checkpoint, the chunk receipt proves prior publication, even after the chest or original carrier is removed. It does not regenerate the collected item.

Store receipts use a dedicated persistent chunk attachment. Animal receipts are co-serialized with its real inventory; checked source proofs are then retained independently in the private authority. The shared `RouteEntityIO` snapshot implementation is generalized to accept registered native entities; the existing Worker adapter remains intact. This code reuses the reviewed IO mechanics, but the new adapter is **not certified merely by doing so**.

Fatal damage checks cargo into the selected terminal owner before native animal death can remove its inventory. Storage failure pauses fatal extraction with a logged reason and retained private/physical evidence. Delivery ownership is irreversible: a later casualty cannot create a second wreck. Cleanup records a retirement intent and native retired flag; a survivor that loads after cleanup removes itself only under its saved identity. Direct entity deletion commands, unsupported foreign mutation of private animal inventory and inconsistent manual backups require investigation; they are not recovery tests or passing evidence.

Roadside publication reserves clear dry shoulder positions and identities before placement. Owned chests are named Fallen caravan and have signs. A placement retry recognizes only its original physical identity, preserving foreign replacements. Removed published collectors are never reconstructed. Additional nearby chests/barrels can receive remaining recovery-owned cargo through `caravancollector`. Public stores remain open and normal mining/hopper access remains available. Archival frees roster capacity only after cargo operations are terminal and crew cleanup completes; the original physical evidence remains retained.

## Pinned API review

Minecraft 1.21.1 / Yarn `1.21.1+build.3`, Fabric API `0.116.1+1.21.1` are unchanged. Constructor, inventory, data-tracker, native navigation, merchant, llama, renderer and component signatures were inspected in the existing pinned named/access-widened local Minecraft jars with bounded `javap`/`javac`.

Primary API references: [LlamaEntity](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/entity/passive/LlamaEntity.html), [WanderingTraderEntity](https://maven.fabricmc.net/docs/yarn-1.21.1+build.3/net/minecraft/entity/passive/WanderingTraderEntity.html). The company entity inherits MerchantEntity through WanderingTraderEntity, rather than VillagerEntity or WorkerEntity. A class name alone is not proof of participant custody, neutral combat behavior or native save durability.

## Validation and remaining acceptance

No full npm/source/catalog/Gradle/unit/server gate is authorized without the manager’s explicit frozen grant. Focused source compilation uses read-only existing dependency classes and pinned API jars; it is not a clean Gradle build or a native test run. The selected actual Bedrock caravan mock cases and executable fixture export are focused compatibility checks, not native server acceptance.

Authored Java unit tests cover eligibility, roles/appearance IDs, casualty thresholds, terminal ownership, relay direction/gaps, actual private file reload, foreign edits, missing authority and absent physical proof. Authored native GameTests exercise the production adapter and real native writes: opaque original source-to-animal transfer, removed carrier/source, removed collector plus a third recipient, a real ticking hopper, source/output IO prefixes, foreign source edits, full output, real fatal animal casualty and labeled recovery, repeated arrival after loot, actual guard damage, neutral identity and a separate actual navigation scenario that must observe intermediate movement. Endpoint-only custody fixtures are explicitly separate from movement acceptance.

Pending acceptance is substantial: manager-admitted clean compile/unit/headless server runs; fixes to any failures; complete source-first npm/source/catalog gates; execution of the new production dispatch/full-roster relay and casualty scenarios plus broader independently supported participant-prefix coverage; actual native server save/restart/crash cycles with matching file provenance; native movement/combat/visual review; exact combined candidate validation. New adapter safety remains unproved until those tests pass. A source-only compile cannot substitute for these tests. There is no claimed primary-source API impossibility or permission to cut original scope.

Guide/PDF rendering, archive/installer packaging and publication remain paused. Authored controls were manually reviewed against their current registration/runtime paths; layout and generated-artifact freshness are deferred. Local mock, local Linux native, hosted/macOS and physical Minecraft/Android/Xbox evidence stay separate. This worker does not merge or close issue 8. Dependency status above is a fresh GitHub observation, not inferred from test claims.


## Source-review follow-up to head 6a0558e

The fresh A(full) → B(full) → C(growing) topology previously excluded B from target discovery. Discovery now searches only active compatible verified edges, visits each saved town once, traverses only full intermediates, and accepts at most 24 legs. It prefers the nearest reachable growing recipient. Existing valid saved onward chains retain their recipient; a missing, stale or cyclic chain falls back to an independent bounded source itinerary. The entire selected itinerary is reserved in the original production outbox before dispatch; existing pending cargo is never rerouted or reconstructed by discovery.

Five additional authored unit cases cover fresh discovery without saved links, cyclic preferences/full-only cycles, invalid relays and broken roads, the exact 24/25-leg boundary, and preservation of a valid existing chain. All original 12 GameTests remain intact. Two added lifecycle GameTests call the real production allowance/discovery/dispatch entrypoint with fresh A and B records and only a fixture-earned allowance. No `next` links, travelling manifests, roster members, death flags or journey cursors are seeded. Production spawns all eight crew and both animals, loads 27 actual native source stacks, and the ordinary runtime moves them. Tests observe all ten at intermediate positions; the arrival case also observes passage through full B before C.

The native cases compare complete physical stack NBT (including each original count and opaque components) in source, animal and recipient/recovery files. A full physical destination must pause with exact original animal/private custody before capacity is opened by moving filler to another real barrel. A second real journey loses its actual pack animal while walking and must retain all 27 source-proven stacks privately before publication in labeled roadside stores. Both cases check retained physical receipts after animal retirement and normal allowance retirement. These are authored acceptance tests, **not passing native evidence**. They use a dedicated 40×6×20 empty native test template (`caravan_journey.nbt`, with reviewable SNBT under `java/src/gametest/fixtures`) so the complete route and containers have a reserved test footprint. This is an internal test asset, with no new player entity, block, recipe or command.

The original source hold, collector receipt and focused logs are retained. This is a distinct authorized source-fix follow-up; all full gates still require a new exact-head manager grant. No original collector retry or prior full-suite result is claimed.
