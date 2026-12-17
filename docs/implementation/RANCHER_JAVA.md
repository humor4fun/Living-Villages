# Rancher native continuation — PR254 source hold

The goal remains the entire both-edition issue #50. This is a Java production
draft plus Bedrock probe preparation, **not readiness or a completed issue**.
No new native compile, GameTest, BDS, full npm/source suite, release artifact or
device test has run in this worker. Keep PR254 draft until applicable real gates
pass. Original launch/supervisor reconciliation receipts were not modified.

## Actual production contracts and research binding

The continuation adopted `a2293a39cd6da307998bb29031a04809ca986dee` before editing.
Production Bedrock remains `@minecraft/server` **2.9.0**, server-ui **2.0.0**, and
minimum engine **1.26.40**. The earlier server-2.0 requirement was withdrawn by
root; it is not a blocker. Pack UUIDs, targets and registrations are preserved.

Java method bodies were disassembled read-only with qualified Java 21 `javap`,
128 MiB heap and a 30-second per-command bound. This was source inspection,
not compilation or a game engine. The named Minecraft jar is the exact file in
the manager's `miller252-a130-native-evidence/config/tool-bundle/private-payloads.json`:

- Minecraft 1.21.1/Yarn 1.21.1+build.3 named jar SHA-256:
  `815d2e833d83a6e18c9026b01dff9fdfceb7d1ee778d80c825b5fd7ad1d05136`.
- Toolchain: master `.build-cache/toolchains/jdk-21.0.13.1+2`.
- Exact input path, authority manifest hash, command argv, exits and disassembly
  hashes: local `.build-cache/issue50/continuation/qualified-research-inputs.json`
  and `method-inspection.json`. Complete disassemblies remain in ignored evidence.
  No dependency directory, native payload or retired worktree was copied.

Observed bodies, rather than signature inference:

| Native method | Observed operation used by the draft |
| --- | --- |
| Cow `interactMob` | Requires a real bucket and non-baby cow; invokes native `ItemUsage.exchangeStack` with milk and puts the native result in the interaction hand. No milk timer. |
| Sheep `interactMob` | Checks `isShearable`, calls native `sheared`, emits the native game event and damages the actual shears once. |
| Sheep `sheared` | Changes fleece state and drops 1–3 native wool items selected by actual sheep color. |
| Animal `interactMob` | Checks native breeding item, exact breeding age zero and `canEat`, consumes the real feed and invokes native love state. `canEat` alone only checks love ticks and does not prove age/cooldown. |
| Animal `breed` | Native AI creates the child, sets both parents' 6000-tick ages, resets love, spawns native XP and admits the offspring. The worker does not call this method or create a baby. |
| Chicken `tickMovement` | An adult non-jockey's own native timer produces an egg, then resets the native timer. The worker does not edit that timer or manufacture eggs. |
| `ItemUsage.exchangeStack` | Survival input decrement and actual native hand/inventory return. |

`RancherActor` is an unspawned survival `PlayerEntity` context for the actual
native interaction methods. Its real supplied input is removed from the
registered cart, and all native returned stacks are moved back before the
context ends. It is never an online player, recipient, animal or saved authority.
This route still needs actual compile/engine qualification; no mock proves it.

## Java controls and physical domain

The draft replaces the old ambient Java feeding path. A Rancher needs current
settlement membership, a living resident, an intact loaded assigned home bed and
an intact assigned hay block, cauldron or barrel station. Missing prerequisites
pause before supplies/animals change. Existing free clinic care and unrelated
player stores keep their existing behavior.

`/livingvillages ranchherd <worker> <min x y z> <max x y z> <species> <limit>
<stock> <feed>` explicitly registers existing cows, sheep, pigs or chickens in
that interior and the unique unassigned chest minecart within four blocks of
the authorizing player. The Rancher must be in the same chunk at registration.
Named, owned or leashed animals are excluded, and protection is rechecked at
work time. Existing native identities are retained. Duplicate assignments and
overlapping paddocks are refused.

The cart is the real supply/produce recipient. Park it on dry clear floor in
the enclosure; remove a placement rail under it before inspection. The interior
is level and 3–12 blocks per side, with the full perimeter inside one chunk.
Every floor/head cell and native closed fence/wall/gate or two-block perimeter
is checked loaded and intact. These storage/site constraints are explicit;
ordinary block-chest or cross-chunk action custody is not implemented here.

`ranchorder <worker> <wool|milk|eggs|breed> <quantity>` requests 1–4096 native
produce units/births. `ranchstatus` reports progress/current worker shortage;
`ranchcancel` cancels work only after paid native breeding resolves/expires.
The original herd/cart registration stays pinned rather than erasing receipts
through clear or profession reassignment. Supplies and completed output in a
healthy cart remain freely accessible. Wheat feeds cows/sheep; native pig and
chicken alternatives are selected above the configured feed reserve and checked
again with native `isBreedingItem`. Actual native shears damage/breakage and
native bucket/milk results are retained, including opaque native components.

Breeding reserves and local caps include unregistered animals and babies.
Feeding reserves one native attempt, not an already-created child. Native AI
does the mating; a mixin checks the original pair and headroom at the actual
native birth, then records the actual admitted child and native parent state.
Love expiry consumes the already-used feed without inventing a refund. A native
child receipt can repair a pointer update interrupted after successful birth.

Egg provenance comes only from the actual native chicken laying call. Its real
item UUID and original chicken/cart identities are attached to the native item
entity; marked eggs cannot merge with arbitrary loose/player eggs. The post-tick
snapshot includes the native timer reset. The worker moves an existing proven
egg into the actual cart; an unproven nearby loose egg is not harvest credit.

## Custody, recovery and source risks

The cart inventory, herd record/action receipt, animal native state, native
offspring and any retained drops share the same entity-region chunk. The checked
writer previously used by routes now has a generic entity-anchor overload while
preserving existing route overloads. It serializes all native entities, writes,
syncs, forces directories and reads back the complete region image before the
action returns. No item component codec or reconstructive JSON refund was added.

Native successful-action progress and physical recipient contents are in that
same saved image; stale worker `work` cannot re-credit a completed order. Output
pickup is not inferred by comparing public inventory to an old stack. A failed
checked write holds the cart, native animals/items/XP in that chunk; existing
slot/hopper guards also cover the held cart/item recipients. Players and clinic
workers are not frozen. Already-complete physical action proof can be rewritten
and exposed without repeating the animal action, even after staff death. An
exception inside an animal call without complete action proof quarantines the
actual native owners; it does not copy-refund supplies or replay a guess.

This design and its hooks remain unqualified. Before source approval, review
and test at least these material gaps/risks:

- Native actor constructor/interaction behavior, exact mixin call-site matching,
  real item transfer and action durability on the actual pinned engine.
- Every native entity write/sync/force/read boundary before and after, fresh
  whole-region reconstruction and storage-read failure. Current authored native
  recovery case injects one boundary; the complete boundary matrix is still needed.
- Partial native-call exceptions, unexpected returned-stack overflow/drop failure,
  cross-chunk escape or unload during asynchronous mating, named/owned changes,
  cart/staff death, and held-domain save/reload ordering.
- Long-lived herd retirement/reauthorization, dead-stock bookkeeping and recovery
  of completely missing original recipients. No missing cart may be replaced by
  an empty store or replayed produce; lifecycle controls still need completion.
- Actual authentication/command-path tests and both-edition shared fixtures.

Seven native GameTests and pure policy/index JUnit sources are authored. They
exercise production calls, real containers, colored wool, durability break,
native feed/love/AI birth/cooldown, baby population headroom, reserves, protected
stock, prerequisites/capacity, real recipient pickup and one IO recovery path.
They are **not executed evidence**. The untouched natural-egg test has a 12400-tick
limit and needs a separately admitted long native window. No timer is shortened
in that case to manufacture a pass.

## Bedrock probe source and remaining implementation

`tools/rancher/probe/main.js` contains two isolated native probes:

- `shear`: an actual dispenser with supplied damaged native shears and an adult
  sheep. A real redstone pulse must yield changed fleece, native wool drops and
  one actual durability loss while preserving tool metadata. No shearing event
  or wool ItemStack is used to impersonate the action.
- `eggs`: one native adult chicken, its untouched native timer, and real egg item
  observation. This is spatial attribution in an isolated fixture, not a general
  production provenance API. It requires the longer grant.

`tools/rancher/prepare-probe.py` only writes a fresh private fixture and literal
runtime/helper/input plan. It pins root's official BDS **1.26.71.1** binary SHA
`e8acca93e468e523677c2958c9c93c1aab8e26e85c38a7cced9aa1c85514c765`,
hashes the full runtime without copying it, and records the exact source, helper,
probe source and launch argv. The plan has no grant and launches no process.
Manager review must bind a qualified bounded stdin/stdout launcher, namespaces,
complete input guards and an actual slot before running it. In particular, the
successful clone smoke's namespace/socket helper is not automatically qualified
for these new plans. Preparation is test-source staging, not release packaging.

Root's existing smoke proves stable-2.9 native clone metadata only. Bedrock
milking/feeding invocable routes and recoverable production custody remain under
research; no impossibility claim follows from signatures. Bedrock's old synthetic
birth journal must still be safely migrated/quarantined before replacing that
runtime. No mock-only production adapter was enabled.

Freeze full canonical npm capture/verification, explicit source-only checks,
qualified Java compile/unit/server and native report discovery only after source
completion and manager admission. Catalog is unnecessary without geometry changes.
Guide rendering/PDF, artifacts, publication, hosted CI and physical Minecraft,
Android and Xbox acceptance remain unperformed and unclaimed.
