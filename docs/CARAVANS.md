# Trade caravans (0.21)

Caravans carry resources along completed settlement roads and bridges. Each convoy starts with **two villager workers, two traders, two guards, a farmer, a blacksmith and two pack llamas**: eight people and two animals. The traders and specialists have native trading screens. These are travelling crews, separate from settlement residents, housing and population targets.

Each convoy has **one to five carried chests**, distributed between the llamas. All 27 slots of each chest are occupied when loading finishes; individual stacks contain one to eight items. Cargo combines the saved source's local timber/masonry with common food, fuel, wool, iron, leather and paper. Supplies are village production, never taken from player inventories, quarry outputs or player chests. Saved cargo recipes and source palettes do not reroll on reload.

## Roads, factions and supplies

Commercial road planning unlocks at **four completed additions** in each participating settlement. Each settlement can seek its nearest qualifying friendly neighbor and nearest qualifying pillager neighbor within the existing 8192-step route limit. These routes use the existing safe road/bridge builder. Merchant departures alternate direction on a route, with at least **ten running-world minutes** between departures. At most **four active convoys** run at once.

The crews are neutral villager merchants. Their native families avoid automatic villager/illager targeting, so they can trade with either faction. Pillager-chartered crews wear charcoal travelling coats and use gray pack llamas. This does **not** ally settlements, pacify pillagers toward players or change existing village factions. Guards target actual convoy attackers for about a minute; other settlers are not automatically enemies of the caravan. Trade screens pause the person being addressed and the group waits for stragglers.

Full settlements still support the next discovered, unfinished settlement through the existing same-faction chain. New support now reserves **5–20 minutes of saved production allowance** for a physical shipment. Convoys can follow several connected legs past full relays to the growing recipient. Previously published abstract support credits remain claimable after upgrading; they are not erased or charged again.

An arriving convoy transfers its actual manifest into the recipient's saved builder material stores. Logs, masonry and wool count toward their normal builder categories; other goods retain their item keys. The destination saves a receipt together with its resource credit, then consumes the sealed cargo. Existing unused materials carry across requests. There is no new warehouse UI or unloading depot in this version. A lost shipment gives its destination **no** materials and does not refund the source's reserved production.

## Walking and loading

People and animals walk using [native filtered follow goals](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitygoals/minecraftbehavior_follow_mob?view=minecraft-bedrock-stable). A small invisible guide advances along saved road waypoints; the living crew is not teleported along the route. Separate guide/follower families keep simultaneous convoys from following one another. The group waits for a clear supported path, an intact road/bridge and its trailing members.

Departure needs loaded origin terrain. Movement pauses when people, cargo or the next road cells unload. Existing unloaded IDs are not replaced as dead. No ticking areas or forced chunk loading are used. Long journeys need players to load their route; ordinary settlement self-development continues independently while caravans wait. Closed/suspended worlds do not earn merchant departures from wall-clock time.

## Ambushes and roadside salvage

A convoy disbands when a pack animal dies, both guards die, or four people are lost. A death during initial assembly also cancels departure. Survivors disperse briefly, then loaded cleanup removes the travelling crew. Native animals have visible cargo models; invulnerable, invisible native inventories protect the actual cargo from being deleted with a dead animal. This reuses the gravestone storage entity and native inventory moves without mixing caravan cargo with player graves.

The wreck searches the road shoulders, including up to 64 nearby waypoints toward either bank. It places the carried cargo into **one to five separate vanilla chests**, outside the walking lane, with a local-wood fence post, lantern and a sign saying **Fallen caravan**. Chests do not merge into double chests. Existing buildings, road rails, player storage and foreign blocks are preserved. A wreck in the middle of a long bridge waits for loaded, dry roadside support; a suitable platform can also make recovery possible. Cargo stays protected while waiting.

Anyone can open the placed chests. A chest still receiving cargo cannot be mined until its transfer finishes. Native moves preserve the actual stacks, including any names or item metadata. Already transferred or looted slots are not regenerated. Once publication completes, the chests behave as ordinary Minecraft chests, including normal mining, hopper extraction and loot pickup. The sign/lantern are scenery, not a personal gravestone, and grave mining behavior stays unchanged.

## Persistence and limits

Production reservations precede cargo creation. Per-caravan and route properties journal actor IDs, loading cursors, chest reservations, delivery receipts and cleanup. Native inventories hold the items; JSON does not reconstruct player items. Destination credit and its receipt share one saved village record. A convoy committed to delivery cannot also become a loot wreck. Source reservation retirement is saved before delivery evidence is deleted. Native retirement flags clean up actors that load after an interrupted removal.

The fleet has four live channels, at most 64 retained records, 1–5 chests per convoy and a 4096-block-read maintenance budget. Road/bridge geometry versions, pack UUIDs, old building layouts, inventories, gravestones and existing save schemas remain intact. Missing/unloaded actors are waited for; corrupt records pause the feature without discarding their inventories. Direct commands that delete entities/storage, other addons editing private cargo, and native world-save corruption require separate recovery/compatibility investigation.

Automated tests simulate walking and inject native/storage/save failures. They do **not** establish retail follow-goal behavior, graphics, combat, fluid/bridge collisions, native world-save atomicity or performance. Minecraft, Android and Xbox split-screen acceptance remain **pending**; see [the device checklist](TESTING.md).


## Native Java worker draft (issue 8)

The Java branch now contains a separate native company lifecycle. See [Java controls and explicit differences](JAVA_EDITION.md#issue-8-worker-draft-company-caravans) and [the unverified native adapter contract](implementation/NATIVE_CARAVANS.md). Its source loads real linked-store stacks rather than creating this chapter’s procedural production recipe, and credits actual recipient storage rather than granting a second abstract resource balance. The manager’s native/combined gates remain pending; the Bedrock mock tests do not certify the new Java adapter. New profession/building economic services remain outside this convoy port.
