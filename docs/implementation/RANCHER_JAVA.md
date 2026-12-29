# Rancher native continuation — PR254 source hold

The goal remains the entire both-edition issue #50. This is a Java production
draft plus Bedrock probe preparation, **not readiness or a completed issue**.
Master ran API-only type-check on the prior `aee1d720` head: exit 1 in
2.425 seconds, three unsupported two-BlockPos Box constructors. This source
replaces those with identical six-coordinate bounds. Master subsequently passed an API-only type-check of `5502d70` (139 sources,
206 class outputs); this proves no mixin application or runtime behavior. No
current rebased-head native compile, GameTest, BDS, full npm/source suite or
device pass exists. Keep PR254 draft until applicable real gates
pass. Original launch/supervisor reconciliation receipts were not modified.

## Actual production contracts and research binding

This continuation rebased onto `6d829a70d0ae1a20767f7e9cb30cb33522c2c49e`,
preserving main registrations, inventory weights and services.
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

`RancherActor` is an unspawned survival `PlayerEntity` interaction context.
Its actual native inventory belongs to a registered, region-saved
`RancherCustodyEntity`, not an ephemeral local variable. Native hand replacement,
feed consumption and durability change that saved inventory directly. A full or
missing recipient retains the actual stack in that inventory or saved transit /
bridge slots. There is no drop fallback and no reconstruction from the witness.
Native inventory/component round-trip differences preserve the original raw NBT
and refuse exposure. The carrier has a stable UUID, fixed physical location and
retained retirement journal. This route still needs compile, client registration,
mixin application and engine qualification; mock tests establish none of these.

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
`ranchcancel` cancels new work while already spent native feed remains spent.
`ranchrepair <custody UUID>` settles per-participant progress without replay.
The recorded authorizer alone may use `ranchrecipient <custody UUID>` to bind
another actual existing cart, `ranchstaff <worker> <custody UUID>` to assign a
living housed replacement, or `ranchretire <custody UUID>` after cargo and paid
native state settle. `ranchsettle` explicitly releases missing/external drop
delivery claims without recreating items; it cannot invent a laying completion
or discard unresolved paid breeding. Retirement retains a tombstone; explicit
reauthorization starts another generation, and the old holder cannot replay it.
Actual AFTER_DEATH evidence removes dead stock identities and prevents reusing
those identities. An unloaded/missing animal is never treated as a known death. Supplies and completed output in a
healthy cart remain freely accessible. Wheat feeds cows/sheep; native pig and
chicken alternatives are selected above the configured feed reserve and checked
again with native `isBreedingItem`. Actual native shears damage/breakage and
native bucket/milk results are retained, including opaque native components.

Breeding reserves and local caps include unregistered animals and babies.
Feeding reserves one native attempt, not an already-created child. Native AI
does the mating. The mixin resolves BOTH parents through the checked index. If
either is managed, both must share the original loaded custody and complete paid
pair, independent of which parent calls native mating. Unmanaged/foreign mates,
wrong or partial pairs, missing holders, protected parents and insufficient
headroom refuse before the native body. Birth receipts revalidate both parents
against that same paid pair and the saved native reservation before crediting
the actual admitted child. Entirely unmanaged pairs retain vanilla behavior.
Love expiry consumes the already-used feed without inventing a refund. A native
child receipt can repair a pointer update interrupted after successful birth.

Egg provenance comes only from the actual native chicken laying call. Its real
item UUID and original chicken/cart identities are attached to the native item
entity; marked eggs cannot merge with arbitrary loose/player eggs. The post-tick
snapshot includes the native timer reset. The worker moves an existing proven
egg into the actual cart; an unproven nearby loose egg is not harvest credit.

## Custody, recovery and source risks

The physical carrier inventory/transit, cart, native animals, actual drops and
journal share one full native entity-region image. The checked region writer
retains its existing route overloads. A separate checked index persists a hold
BEFORE native actions; loaded animals, carts and marked items consult it even
when the carrier has not loaded. Every newly loaded carrier begins unvalidated.
Recovery does not depend on transient HELD memory, living staff or an original
recipient. No equality comparison against an old public inventory authorizes
produce recreation after player pickup.

The operation journals each actual parent separately: reserved/prepared input,
entered call, native applied/not-applied/spent/ambiguous outcome, original UUID,
native input witness and physical return owners. Recovery never invokes the
animal action again. A first-parent-only action cancels the remaining order,
keeps consumed feed spent, returns actual unused feed and waits for untouched
native love state to expire. A complete paid pair awaits native AI. A witness is
proof only, never a refund source. Known native deaths, staff death, explicit
recipient/staff transfers and retirement are durable index/journal transitions.
Missing original holders are never replaced with empty invented cargo.

Twenty-three native GameTests are authored, **not executed**. They cover native
milk and bucket conservation, colored fleece and real tool break, species feed,
AI child/cooldowns, reserves/local babies, protected animals, prerequisites,
capacity, recipient pickup, first-parent interruption, full-cart retained native
tool with a null-drop actor, recipient/staff loss, known native death and retired
generation reuse. Reversed-parent cases cover unmanaged player-fed and foreign
parents, missing holders, wrong/partial pairs, protection and headroom. A native
AI case disables only the first paid parent's goal execution so the second paid
parent must invoke real mating; it requires the actual child, receipt, spent
feed and native cooldowns. No test calls breed or force-spawns offspring. Eight cases inject persistent before/after failures at entity
write, sync, directory force and read, then reconstruct all participants from the
actual stored region with animals/cart loaded before the holder. Index unit
sources add restart holds, death, transfer, retirement and v1 migration cases.
The untouched natural egg case retains its 12400-tick separate long grant.

Material remaining source/qualification gaps:

- Compile all new carrier/client/mixin/test APIs with qualified pinned inputs;
  apply actual mixins and execute native tests. The prior API-only failure is
  neither current-source evidence nor a runtime pass.
- Expand the boundary matrix across every input extraction, native action and
  delivery checkpoint, including index-write/read failures, inventory setters
  that fail after mutation, and actual server unload/restart instead of only
  authored region reconstruction. Metadata, escape/interference and death paths
  need actual engine evidence.
- Real player command authentication and staff-replacement acceptance, full
  canonical npm/source/native gates and both-edition shared recovery fixtures.
- Bedrock native milk/feed route and recoverable production integration remain
  unfinished; see below. Device/oldest-engine acceptance is also pending.

## Bedrock probe source and remaining implementation

`tools/rancher/probe/main.js` contains four isolated native probe modes:

- `shear`: an actual dispenser with supplied damaged native shears and an adult
  sheep. A real redstone pulse must yield changed fleece, native wool drops and
  one actual durability loss while preserving tool metadata. No shearing event
  or wool ItemStack is used to impersonate the action.
- `eggs`: one native adult chicken, its untouched native timer, and real egg item
  observation. This is spatial attribution in an isolated fixture, not a general
  production provenance API. It requires the longer grant.

- `dispenser-milk` and `dispenser-feed`: explicit real-dispenser hypotheses with
  supplied buckets/wheat and native cows. Milk requires an actual native milk
  container and no unspent bucket. Feed requires an actual `Born` child plus
  consumed feed. Ejected supplies remain unspent; no result stack, love event,
  timer or child is synthesized. A failed fixture excludes only that tested
  action/setup, not every possible native route. The feed trial requests 120
  seconds and still needs separate manager admission.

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

Additional pinned route research is recorded in
[`tools/rancher/probe/research.json`](../../tools/rancher/probe/research.json),
using the same official MicrosoftDocs commit above. `EntitySpawnAfterEvent.cause`
and `EntityInitializationCause.Born` provide a read-only native child observation
for the feed hypothesis. `eat_carried_item` documents eating inventory food and
food effects, not livestock love-state entry; `make_love` is villager-only. Neither
is adopted as a livestock feeding route. `breedable` documents species feed,
love filters and native cooldown/offspring definitions, but signature/definition
inspection alone establishes no autonomous invocable action. A player interaction
observer is documented but has not been substituted for autonomous Rancher work.

## Continued native feeding and action eligibility (source, unrun)

After adopting main `fa5d10cb9713140ae21f1c7d9be908480c86a692`, the Java
production path plans two actual species foods across accepted types rather
than demanding two identical items. For example, one carrot and three potatoes
can feed the two original pigs while leaving a combined reserve of two
potatoes. Foreign food does not count. Each participant still receives exactly
one actual native input, bound to its original source slot, opaque stack and
existing interrupted-input journal. The native `interactMob` call consumes it;
no hand/output or native love state is synthesized.

Immediately before each debit the worker rechecks living housed Rancher and
station, original safe paddock, both original adults/protection/reach, local
population headroom and living adult stock. It recalculates physical reserve
for unpaid parents. A reserve change after the first native feed therefore
settles a partial attempt without feeding the second, refunding the first or
inventing offspring. Cow protection is rechecked before bucket debit, retaining
real milk transformation/whole-stack custody. There is still no milk timer.

Before native birth, both parents must satisfy the pinned vanilla bidirectional
`AnimalEntity.canBreedWith` and breeding-age-zero checks in addition to the
existing caller-order-independent original paid-pair/custody/cap guards. The
read-only method body retained at `.build-cache/issue50/continuation/AnimalEntity.javap.txt`
checks distinct parents, matching native classes and both love states; this is
research evidence, not current compiler/native execution. The original
method-inspection binding remains historical and unchanged.

New JUnit feed-plan and native GameTest sources cover mixed supplies with real
AI offspring/cooldowns, reserve interference before second input, and newly
named cows before bucket debit. They are authored but unrun. Bounded JavaScript
policy/regression checks do not establish Java compilation or a server pass.
Bedrock uses the same pure mixed-feed demand plan for future native binding;
its milk/feed/breeding orders remain unavailable and no parity claim is made.
# Current native fixture repair

The exact `94211c76` offline Java run completed production and GameTest
compilation, then crashed in the first native recovery batch. Its Rancher
fixture had published a settlement without the current `completed`, time and
construction fields; the next real world tick reached `PublicSpaces.names`
and failed. Gradle had not started the unit task, and no complete server case
report exists. The failed world, crash report and all thirty closed captures
remain in the manager's evidence directory; all nine independent final guards
passed. This is a failed native gate, not an animal-action pass.

The repaired fixture uses the merged native chunk support bootstrap and waits
for actual ticking readiness and original UUID visibility before publishing a
complete, construction-paused settlement. Native actions, original assertions
and the untouched natural egg window remain. Its cleanup removes its known
live actors, settlement and newly acquired tickets while retaining journals
and disk evidence. A new actual-ticking regression crosses a settlement callback
boundary and checks that repeated cleanup preserves an unrelated settlement
and nearby native entity. The repaired source needs fresh compile, unit and
full server gates; no passing result transfers to it.

## Shared index rejection and native guard repair

The subsequent exact `ea38dcf9` run completed all 273 registered server cases:
248 passed and 25 failed. The new fixture lifecycle regression passed and the
earlier settlement-record crash did not recur. Twenty-three failures reported
the unavailable Rancher index, one partial-parent case timed out, and one case
hit the intended public profession-change guard. The unit task had not started
because Gradle stopped after the failed server task. All thirty captures and
nine independent final guards completed; the failed XML and world are retained.

Index proposal validation previously shared the durable-I/O exception handler.
Rejecting a known-dead livestock identity therefore marked an otherwise healthy,
unchanged world index failed, preventing later recovery and profession checks.
The repair rejects invalid proposed transitions before any durable write while
keeping the original sticky failure for real write/readback errors. New unit
regressions cover dead-identity rejection, duplicate-animal rejection, continued
use of the same healthy index, unchanged native file bytes, and a genuine I/O
failure that still requires an explicit reopen after repair.

The native staff-loss case now asserts that ordinary reassignment is refused,
then exercises the separate native saved-role loading path and checks both
parent caller orders. It restores the original native staff image afterwards.
The native death case additionally checks that rejected reauthorization leaves
the original file and shared index healthy. No public guard, native action,
input-conservation or recovery assertion is removed. These repairs and new
regressions require fresh exact-source gates; they are not a passing native or
device result. Bedrock milk and breeding remain unfinished, and artifacts stay
paused.

## Native recipient motion during the natural egg window

Exact source `24831a27` passed the source-only repository check, all 3,434 npm
cases and the complete offline Bedrock harness (34 Python and 35 synthetic Node
cases). Its Java production and GameTest compilation completed. The server
reported all 273 required identities exactly once: 272 passed and the natural
egg case failed on the existing stopped-recipient guard. The earlier shared-index,
partial-parent and public reassignment failures did not recur. The unit task did
not start. All thirty captures closed with complete output and cleanup, unchanged
source/input bindings and all nine independent final guards passing. These are
historical results for that exact source, not a pass for its repair.

A physical recipient can be nudged by livestock during the long vanilla laying
window. The egg test now retries only a stopped-recipient refusal accompanied by
actual excessive native velocity while the same live, unmounted original remains
inside its registered chunk and bounds. Every other invalid recipient condition
still fails. The production guard is unchanged. The test never resets velocity,
teleports an actor, changes the native laying timer, manufactures an egg or extends
the original 12,400-tick deadline. Completion still requires the real native egg
and chicken identities in the delivered receipt.

A separate actual-ticking case deliberately starts a moving original recipient,
requires both order-replacement and action refusal without changing its admitted
order or spending its real bucket, and waits for native friction without resetting
motion. It then requires exactly one native
milk action and delivery. This regression and the repaired egg case are authored,
not yet executed. If a different recipient condition caused the original failure,
the strict retry predicate will continue to reject it.

The Gradle `check` graph now explicitly orders `runGameTest` after `test`, matching
the existing documented intent. Both tasks remain required; neither case inventory
nor the server gate is reduced. This gives unit failures a chance to stop the run
before a long native server session, and preserves unit results when a later server
case fails. Fresh exact-source compile/unit/server, npm and source gates are still
required. Full Bedrock vanilla milk/breeding and other native qualification gaps
remain, and guide/release artifacts remain paused.

## Actual native walking and isolated quarry fixture

Exact source `2e5d4787` passed all 206 Java unit cases and completed all 274
server identities: 272 passed, the natural-egg case timed out at its unchanged
12,400-tick limit, and the existing quarry fuel/storage case failed its first
mining assertion. Production and GameTest compilation completed. All 30 captures
closed with complete output/cleanup and unchanged input/source bindings; all nine
independent final guards passed. Its full source-only check, 3,434 npm cases and
34 Python/35 synthetic Node offline cases had also passed. This remains a failed
full native gate, with the raw XML, complete world and earlier failures retained.

Read-only inspection of the positively stopped world found the original worker
at its starting position with native `NoAI: 1` and a walking status, alongside an
actual tagged naturally laid egg away from that worker. The recipient still had
one egg outstanding. The common custody fixture intentionally disables AI; the
long egg acceptance case now enables native worker AI after real chunk/entity
readiness. A separate server regression requires the original worker to walk to
a distant in-paddock target on actual ticks. No teleport, manual movement tick,
manufactured egg, laying-timer change or deadline extension is used. The paused
town still prevents ambient task dispatch; the production navigation and Rancher
action paths perform the work.

The stopped quarry retained its original charcoal, zero energy, zero cursor and
status `Preserving an inventory or settlement structure`. This is an end-state
observation, not a failure-time snapshot. The fixture now uses a separate owned,
fully ticking site outside neighboring test structures, verifies the work face
has no settlement protection, and retains the same eight cycles, native diamond,
1,400 energy, full-output and broken-frame assertions. Failure messages include
actual machine status. Only captured controller identity may be retired on
success, and only tickets acquired by this fixture are released. Production
protection is unchanged. These repairs and the additional native walking case
need fresh exact-source gates; no passing result transfers to this source.

Bedrock vanilla milk/breeding and other previously disclosed native acceptance
gaps remain unresolved. Guides, PDF generation and release artifacts stay paused.
