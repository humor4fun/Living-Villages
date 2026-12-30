# Rancher #50: policy prerequisite and native integration hold

**Incomplete; PR254 remains under source hold.** The continuation adds Java
production service/commands, native interaction and laying/breeding mixins,
entity-region custody and native test source. Prior-head API-only compilation failed on three Box constructors; repairs and
new custody/lifecycle source remain uncompiled and engine execution unperformed. Bedrock now has a native wool/egg authority, drop/pickup and custody draft; native server qualification and autonomous milk/feed/breeding remain unfinished. The legacy synthetic birth executor is quarantined with its original receipts unchanged. See
[Java native source and probe status](RANCHER_JAVA.md); keep the PR draft and
the full issue open.

## Implemented source prerequisite

`rancher-policy.js` and `RancherPolicy.java` validate explicit existing animal
identities, save/dimension/staff/player bindings, bounded level paddocks, duplicate
herd ownership, named/tamed/owned/leashed or unresolved animal exclusions, loaded
enclosures, two eligible adults, breeding-stock and feed reserves, and population
headroom including unregistered animals and pending births. Facts about native
eligibility and barrier collision must come from an eventual edition adapter;
passing invented facts to these pure functions establishes no native authority.

Proposals do not authenticate the player or persist an assignment. The one-chunk
paddock constraint is a conservative proposed integration boundary, not proof of
atomic inventory/entity persistence. Feed selection plans two real ordinary
items above the configured reserve; it does not debit or serialize item stacks.
Policy output never authorizes replay or synthesizes a baby, wool, eggs or milk.

## Pinned primary research

The initial research base is `cbd2219e9e8d3c585fb885114689c7ebd757084e`.
The corrected production contracts are engine `[1,26,40]`, `@minecraft/server`
`2.9.0` and `@minecraft/server-ui` `2.0.0`. Root explicitly withdrew the mistaken
server API 2.0 requirement. No target or pack UUID was changed. Root’s real BDS
1.26.71.1 clone smoke proves native ItemStack clone metadata preservation only,
not animal actions or oldest-engine/device acceptance.

Official vanilla sample tag **v1.26.40.05**, commit
`7844835b6baad4c0010f46901a4accf87413a022`, matches the manifest's engine line.
Downloaded bytes and hashes are retained in the ignored issue research directory.
These sources are evidence about definitions, not about successful worker actions:

| Source | Observation | SHA-256 of downloaded JSON |
| --- | --- | --- |
| [Sheep](https://github.com/Mojang/bedrock-samples/blob/7844835b6baad4c0010f46901a4accf87413a022/behavior_pack/entities/sheep.json) | Player interaction has separate shears wear, loot, sound and `minecraft:on_sheared` event fields. Calling the event alone is not the interaction. | `cf889c9ed1f421360504ab14cfdd98b6c4b3b894b3998273f7f8a42e77764cac` |
| [Cow](https://github.com/Mojang/bedrock-samples/blob/7844835b6baad4c0010f46901a4accf87413a022/behavior_pack/entities/cow.json) | Adult interaction consumes a real bucket and transforms it to milk; no milk cooldown is declared. | `df6fbc9859fb810a7a534251bf05b09f6624629b2a8da56eaaca4bef859290cd` |
| [Chicken](https://github.com/Mojang/bedrock-samples/blob/7844835b6baad4c0010f46901a4accf87413a022/behavior_pack/entities/chicken.json) | Adult native `spawn_entity` lays eggs after 300–600 seconds. Climate variants produce egg, brown egg or blue egg. Collection must move an existing egg, never run another worker egg timer. | `a4ce17330f154563650334862a883d5f5cff2e5d923283afd72197928de9c84c` |
| [Pig](https://github.com/Mojang/bedrock-samples/blob/7844835b6baad4c0010f46901a4accf87413a022/behavior_pack/entities/pig.json) | Native feed alternatives are carrot, potato and beetroot. | `3b72d1019deb2f8ffd300cc6a7afdf6a3db1cda81f1dfd8eec1515b981c89edb` |

Official API documentation pinned to MicrosoftDocs revision
`28b0fa23bb40de28c6ee0711d5689be9bd531149`:

- [Entity](https://github.com/MicrosoftDocs/minecraft-creator/blob/28b0fa23bb40de28c6ee0711d5689be9bd531149/creator/ScriptAPI/minecraft/server/Entity.md)
  (`e8ba17fc6e22502270a3c0717b4845045b8ac31eaba71c365d4a85347a8df039`)
  documents `triggerEvent`, but no generic native interaction method. An event
  trigger has no documented interaction result, tool debit or feed receipt.
- [Accessible components](https://github.com/MicrosoftDocs/minecraft-creator/blob/28b0fa23bb40de28c6ee0711d5689be9bd531149/creator/ScriptAPI/minecraft/server/EntityComponentTypes.md)
  (`114a8ce5f4379a7a3ab8e109cfd8e0ee9c8828b43128ae0e1fde2e6a291ebeff`)
  does not expose a breedable/love-state setter. This is documentation inspection,
  not proof that every engine route has been exhausted.
- [Tameable](https://github.com/MicrosoftDocs/minecraft-creator/blob/28b0fa23bb40de28c6ee0711d5689be9bd531149/creator/ScriptAPI/minecraft/server/EntityTameableComponent.md)
  (`77ef416d9193386f5bb4b4ee1d1e6f79e8653f5f6fc69e23996a7e601f6a2c9a`)
  documents `isTamed`, `tamedToPlayerId` and `tamedToPlayer`. Ownership resolution
  must fail closed when unavailable; a named animal is independently protected.

Those pinned documents describe the revision downloaded; they are **not** a
animal-action compatibility guarantee. The later sample main revision
`8f675ac1018d3c170a8cc1027421275c7867ad2b` was also inspected for discovery only
and is not the target vanilla binding.

Java is pinned by `java/gradle.properties` to Minecraft **1.21.1**, Yarn
**1.21.1+build.3**, loader **0.16.14**, Fabric **0.116.1+1.21.1** and Java 21.
[AnimalEntity](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/entity/passive/AnimalEntity.html)
documents `isBreedingItem`, `canEat`, `lovePlayer`, `isInLove` and breeding methods;
[SheepEntity](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/entity/passive/SheepEntity.html)
documents `isShearable` and `sheared(SoundCategory)`;
[CowEntity](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/entity/passive/CowEntity.html)
has a player interaction path;
[ChickenEntity](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/entity/passive/ChickenEntity.html)
has native egg state. These are signature checks only. Actual vanilla method
bodies, feed predicates, baby/cooldown checks, drop recipients and durability
were subsequently inspected read-only from the manager-qualified named jar.
See RANCHER_JAVA.md for disassembly bindings. No raw worker221 copy or dependency
directory copy was adopted; no compilation or game engine was launched.

## Requested bounded native probe (not granted or run)

The worker requested bounded compile/probe admission through a user-facing
question; no other chat was contacted. The API target question is resolved.
No BDS, Gradle or native server was launched by this worker. A grant
must name the executor, slot, exact source/tree, engine/API target, immutable input
inventories, complete tool/runtime closure, wall/memory limits and log/report
locations. Do not treat free-looking slot observations as admission.

First stage: one private world, no external recipients or release assets, at most
60 seconds of focused checks if the manager approves that bound. If engine
startup cannot fit, obtain a separately bounded startup/run grant. The first
probe must establish an actual invocable native action route, not only log that
`triggerEvent` exists. Proposed probes, in order:

1. Resolve real loaded cow/sheep/chicken/pig identity, name, ownership, age,
   native breeding readiness/cooldown and native item custody capabilities.
2. For a proposed Bedrock native component/event hook, prove the full paid
   action: eligible sheep changes fleece state, its native loot appears exactly
   once and the actual shears wear once. Verify baby/sheared sheep reject it.
   A direct `on_sheared` event without loot/tool proof is a failed capability.
3. Prove native bucket-to-milk transformation with an adult cow; repeat with a
   second supplied bucket without an invented cooldown. Reject a baby cow.
4. Feed each native species with real accepted food; prove native love/readiness
   and an eventual native birth/cooldown without calling `entity_born` or spawning
   offspring in script. Birth waiting may need a subsequent separate grant.
5. Observe a real naturally laid egg and move its native item ownership. Do not
   accelerate a worker timer or spawn an egg to claim natural laying evidence.

When any required route is unavailable, preserve the result and return it to
the master for a native-hook decision. Do not enable a mock-only adapter or
rewrite all vanilla entity definitions as an untested workaround.

## Required native custody design and unimplemented acceptance

The existing Bedrock worker spends two food items and spawns a tagged baby on a
worker timer. The existing Java worker feeds unregistered nearby animals.
These paths **do not satisfy #50**. The continuation replaces Java’s ambient
breeding path with a drafted registered native service. Bedrock’s old path still
needs replacement and journal migration; this PR does not qualify it.
Old `birth`, parent and pending records must remain readable and be quarantined
from automatic replay when the replacement engine is integrated. No JSON refund
or re-spawn is a recovery strategy.

Before replacing either path, implement and test all of these:

- Authenticated player herd/paddock registration and release, current resident
  membership, living housed Rancher, intact loaded home, accessible safe working
  approach and linked physical supplies/produce recipients. Recheck on action,
  not only registration. Never adopt nearby pets or new births implicitly.
- Real native shears, all species feed alternatives, actual durability and
  container returns; bounded requested produce quantities. Vanilla supplies the
  animal eligibility, growth, fleece regeneration, eggs and breeding cooldowns.
- Durable ownership of exact native input stacks, animal UUID/identity,
  recipient incarnation and action receipt in a checked transaction. Preserve
  unknown native item/entity components. A copied ItemStack or JSON count is
  neither physical debit proof nor recipient proof.
- Before action, own real supplies and reserve output capacity. Bind the action
  to its original animal; never substitute another after death/unload. A milk
  action needs a receipt even though a cow has no durable milk cooldown/state
  change. A sheep's later grass regrowth is not proof that shearing never ran.
- Persist native action/output proof before exposing produce. Recover by moving
  already-owned native stacks, not re-running the action. A private empty output
  slot/checked recipient receipt must prevent re-credit after a player or hopper
  takes the delivery. Public inventory equality cannot prove ownership.
- Serialize births/eggs/harvested items and the relevant entity action state with
  their receipts, or use a proven native save hook; independent stale entity,
  inventory and journal saves must not create free feed or duplicate offspring.
  Same-chunk block custody alone does not prove entity save atomicity.
- Full/dead/unloaded/replaced recipient, staff death, animal death, escape,
  enclosure damage, player interference, storage failure and interrupted custody
  must leave actual supplies/produce owned exactly once or visibly quarantined.
  Do not overwrite player edits, lock ordinary stores or alter clinic care.

Native unit/GameTest coverage still needed: every action and actual food/tool
mutation, native eligibility/cooldowns, population and pending birth headroom,
named/tamed/owned animals, after-call exceptions, each persistence boundary,
independently stale saves, missing/replaced stores, animal/staff unload/death,
full capacity, recipient pickup and repeated recovery. Fresh reconstructing
native tests are required; the new pure policy tests do not cover these cases.

## Evidence and admission plans

Focused authoring command: `timeout 60s node --max-old-space-size=256
tests/rancher-policy.test.js`. This tests pure decisions only. Java JUnit policy/index and action/recovery GameTest
tests are authored but unexecuted; no native compile or GameTest pass is claimed.
The two policy implementations still need a shared cross-edition fixture gate.

After production source and native adapters are complete, freeze exact clean
source/base/dependencies with the tracked workflow helper. Request separate
master-owned full plans for `npm test`, `npm run check:source`, and Java 21
compile/client compile/unit/fresh headless GameTests using qualified pinned inputs.
The final native plan must include discovery/count/report checks and all new
Rancher tests; a successful process with missing cases is not a pass.

No geometry changes; catalog generation is not needed for this prerequisite.
Illustrated guide wording records the prototype limitation only. Guide rendering,
PDF, release packaging/publication, hosted CI and physical Minecraft/Android/Xbox
acceptance remain unperformed. Do not mark ready, merge, close #50 or publish.
