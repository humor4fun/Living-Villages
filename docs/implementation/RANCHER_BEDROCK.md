# Bedrock Rancher source — qualification and full-scope hold

This is an enabled production **source draft**, not a server/device acceptance
claim or completion of issue #50. Java's approved custody and both-parent changes
remain intact. Bedrock native autonomous milk and species feeding/breeding are
still missing; the order handler refuses them before consuming supplies. No
synthetic harvested stack, love timer, breeding cooldown or offspring substitutes
for those missing native actions.

## Contracts and evidence

Production stays on engine minimum **1.26.40**, `@minecraft/server` **2.9.0** and
server-ui **2.0.0** with the existing pack UUIDs. The exact official 2.9.0 npm
archive's SHA-512 integrity, archive/declaration SHA-256 and relevant API fields
are recorded in [native-contract.json](../../tools/rancher/native-contract.json).
No dependency installation/folder copy was used for this inspection.

The declarations expose `entityItemDrop` with **source Entity plus exact dropped
Entity[]**, cancellable `beforeEvents.entityItemPickup` with the exact item
entity, successful pickup observation, and `Container.moveItem`. These declared
contracts provide a route to test; they do not prove native shearing/laying emits
the required events, the private pickup goal runs, or world-save ordering is safe.
Root's BDS1.26.71.1 clone-only smoke and Java5502 API-only compile prove none of
those Bedrock behaviors. BDS1.26.71.1 is also not minimum-engine acceptance.

## Source controls and real physical owners

The Mayor's existing worker form now opens Rancher herd/produce/custody controls.
Registration requires original living managed staff, a loaded intact assigned
home, an actual hay/cauldron/barrel station and a bounded level safe enclosure.
The player explicitly enters the interior, species, local cap and stock/feed
reserves. Existing native identities are registered; named/tamed/owned/leashed or
unresolved animals and duplicate identities/overlapping herds are refused.
Native `isLeashed` and tame ownership fields come from the pinned declarations.

Exactly one existing unassigned chest minecart inside the paddock and within
four blocks of the player becomes the recipient, bound by opaque native entity
ID. A new private native inventory entity is the cargo owner. Registration
reserves identities before creating that owner; a missing/unloaded original
owner is never replaced with empty cargo. Old generations and native death
receipts are retained. Actual native components/items are not round-tripped
through JSON.

For wool, explicitly authorize an existing horizontal boundary dispenser, its
outside empty power cell and a completely closed one-cell sheep stall. The
dispenser forms the back wall; three actual closed barriers form its sides/end.
The shared inspection still requires real safe flooring, closed barriers and
two clear dry blocks elsewhere. The rest of the paddock does not silently become
passable. Provide a clear supported staff approach behind/beside the unit.
Exactly one eligible original adult sheep may occupy the stall, and exactly one
real usable shears stack may occupy the dispenser. Named/owned/leashed sheep are
rechecked. The real native dispenser handles fleece, native wool and tool wear;
script never invokes a sheared event, generates wool loot or changes durability.
The unit and its barriers are protected against ordinary player edits and nearby
explosions during a pending pulse. Actual interference still needs native tests.

The pulse intent binds animal ID, sequence, actual dispenser/tool slot witness,
power cell, barriers and recipient before placing a real redstone block. It is
never pulsed again by recovery. Actual wool-drop candidates require an exact
native animal/item event during that intent; pickup waits for the real sheep's
sheared state. This permits either order of native drop/state notifications.
The script removes only its expected redstone block, preserves unexpected player
changes and retains uncertain native actions instead of replaying them.

Eggs come from the exact registered adult chicken's native item-drop event,
including climate egg types. Loose/player eggs and spatial proximity do not
establish provenance. No worker laying timer or `spawnItem` produce grant exists.
The event binds actual animal/item identities and native type/count. Real item
entities are moved apart within the authorized paddock to reduce native merging;
changed/merged identities/counts are refused, not reconstructed.

## Pickup, delivery and recovery

The v2 journal is a dynamic property on the **same native carrier** as the
actual private inventory, with a monotonic revision. The world index is a
recoverable pointer/status copy, not authority to replay a delivery. Loaded
original carriers can repair stale/missing index metadata without creating or
copying cargo; native animal/staff/cart markers prevent new registration from
interpreting an unloaded or missing authority as unowned. Genuine native death
facts can be retained conservatively in the index while the owner is unloaded
and merged into its original journal on return. Unsupported provisional v1
Rancher-authority bytes are held, not converted into items; ordinary older worker
birth/save records are separately preserved as described below.

The journal declares the **one exact item entity** before the private carrier
moves within native pickup range. Native before-pickup admits only that item to
an empty native owner and blocks player/unproven pickup of held produce. Living
housed staff, intact station, enclosure and physical reach are checked again.
The native pickup goal performs the ownership transfer; script does not clone a
drop into an inventory and delete the original. A successful native callback
records the claim. Interrupted callback recovery requires the sole saved intent,
actual matching private cargo and absent original source; contradictory evidence
holds both owners. No public after-image authorizes an item refund. A missing temporary item proof
can be restored only from the exact saved native drop identity/event record;
contradictory proof or altered/merged item identity is preserved and refused.

Delivery records actual private slots, original claims and target native cart ID
before moving each entire stack natively into an empty recipient slot. Before/
after transfer failures recover from the private source, never from comparing
public inventory to an old balance. A full/dead/unloaded cart leaves real native
cargo in its original private owner. Previously delivered output is never
recreated after player pickup or recipient replacement. Actual stacks retain
opaque components because the script has no item codec.

The Mayor’s independent “Rancher herds / recovery after staff loss” menu keeps
original authority reachable after death removes staff from the living roster.
The original authorizer alone can cancel new work, bind an existing replacement
cart, assign another living housed Rancher in the same settlement, retire settled
custody or release external/missing drop delivery claims. Release does not
destroy/recreate/refund items; a late-loaded original drop becomes available
without service credit. Private cargo and pending native actions cannot be
discarded through that operation. Staff death stops new orders but already-owned
cargo can recover without the staff. Missing original animal IDs are not native
death proof; actual `entityDie` removes known dead stock from authorization.

The old prototype's `birth`, `pending.next.birth`, token, parents, real supply
receipt and `nextBreed` data stay unchanged and quarantined, before generic
inventory recovery. It no longer consumes two food items and directly spawns an
entity-borne child. Already existing old children are not removed/adopted as new
native births, and missing children are never recreated. Manual inspection of
those historical ambiguous records remains necessary; it is not a native birth
migration pass.

## Remaining route and native test work

Bedrock native milk transformation, real species feed consumption, native love/
cooldown visibility, both-parent authority, birth proof and population/reserve
enforcement **are not implemented**. They must precede full scope/readiness.
Neither event signatures nor failed dispenser hypotheses prove impossibility.
No player-assisted or GameTest-only action is substituted into production.

The tracked probe/preparer now has six modes, all awaiting fresh admission:

- `shear`: actual dispenser/sheep action, native tool wear/state, and exact
  source/item drop attribution; no manually invoked sheared event/loot.
- `eggs`: untouched 300–600 second native laying and exact source/item callback.
  It retains the separate 660-second request; no shortened native egg timer.
- `native-custody`: actual private pickup of a supplied metadata-bearing tool,
  full recipient retention and native whole-stack move into a real cart. This
  probe creates supplies, not harvested produce or animal-action evidence.
- `dispenser-milk` / `dispenser-feed`: real supplies/animals and native redstone
  action. Ejected supplies remain unspent; milk or a native Born child is required.
- `component-feed`: preserves the pinned vanilla cow's breedable/offspring/
  cooldown components, adding native inventory/pickup/eat-carried-item goals only
  in a private fixture. It requires actual consumed wheat **and** a native Born
  child. No love event, cooldown write or offspring spawn is invoked. A negative
  result excludes only that concrete hypothesis.

The private component patch declares exact pinned Mojang cow bytes; it is never
installed as a production vanilla override. All plans must bind exact source,
runtime/helper/input closure, qualified namespace/owned launcher, terminal exit,
cleanup, logs and explicit manager slot. No engine has been launched here.

Twenty-one port fixtures cover authority, authoritative owner/index failure and
stale-index retirement/delivery, protected animals, exact event provenance, native
transfer failure boundaries, interrupted pickup, opaque cargo, full/dead carts,
staff death, changed/merged identities, drop-claim release, old birth quarantine
and the real-dispenser-call path. They model engine ports and cannot qualify
these APIs. Required real tests still include event timing/coverage, isolated-cell
interference, native pickup/metadata, save/reload ordering of index/items/owners,
death/unload/merge/capacity, commands/UI and full exact-head npm/source gates.
Java's 23 GameTests also remain authored/unrun. Guide rendering/PDF/releases stay
paused; source previews do not claim generated visual or device acceptance.

## Current merged harness proposals

New native admission proposals use the merged issue267 owned namespace, finite
engine capture and same-world restart facilities. The tracked
[manifest and assertion sources](../../tools/rancher/harness/README.md) cover
real dispenser shearing, milk/feed hypotheses and a native move/journal restart
primitive. They are unexecuted; no animal capability, private-carrier pickup or
production recovery qualification follows. Older private-wrapper plans remain
historical evidence and are not the new launch route. Natural egg windows and
the custom native entity data profiles still require reviewed harness extensions
and separate admission. Production milk/native breeding remain incomplete;
full issue50 acceptance and both-parent/reserve/population guards are unchanged.

## be99 actual source-event failure and priority repair

Root's same-source BDS1.26.71.1 metadata restart passed both clean phases; this
proves its two declared native inventory items survived a clean same-world
restart, not Rancher crash atomicity or a new source head. Native shear FAILED
at tick44: fleece changed, one wool existed, shears damage17→18 and name/lore
matched, but `entityItemDrop` supplied no source proofs. Native exit0/group
empty and eight postguards do not convert failed workflow/EOF/clean-stop into
a pass. Exact receipts are pinned in `tools/rancher/native-contract.json`; the
failed attempt/world must never be retried or overwritten.

Production now keeps an observed-but-unproven pulse on the original native
owner across reload and fleece regrowth. It issues no second pulse, credit,
pickup or refund. Loose items in the action cell refuse a new pulse. Even real
fleece/tool changes or nearby wool cannot substitute for exact source proof.
The original `native_shear` assertion remains unchanged.

A separate `shear-diagnostic.json` proposes an empty-cell negative native pulse,
one eligible fixture sheep, a sealed glass cell and real native hopper→barrel
custody. It traces native item entity initialization causes, drop events and
container transitions without constructing wool, copying native outputs or
rebuilding stacks. Foreign cargo, loose/unsettled output, changed shell or
extra occupants reject the fixture. A diagnostic observation always returns
`HELD_UNPROVEN_DIAGNOSTIC_ONLY`, zero credit and `productionMayAdopt:false`,
even when native action and cargo facts match. A causal test chamber or Spawned
notification alone cannot establish a production animal producer identity.
This is a bounded investigation of a possible acquisition route, not a weakened
positive shear qualification or enabled autonomous delivery feature.

Exact2.9 declarations inspected from the pinned official npm archive specify
`entity`/`items` for the drop event and `entity`/`cause` for entity initialization;
they do not promise that dispenser sheep loot emits the former. Pinned primary
API references are in `tools/rancher/probe/research.json` and the archive/hash in
`tools/rancher/native-contract.json`. Actual event coverage must be established
on the actual engine. Native eggs, milk and species feeding/mating, original
both-parent guards, reserves/caps and full custody/recovery remain open scope.
No historical native pass transfers after this repair changes source identity.

## Continued route research while native admission waits

Pinned vanilla cow source `bedrock-samples` v1.26.40.05, SHA256
`df6fbc9859fb810a7a534251bf05b09f6624629b2a8da56eaaca4bef859290cd`,
defines native adult milk as a `minecraft:interact` operation with an actor in
the player family holding bucket:0, native item use and bucket:1 transformation.
Adult breeding uses native wheat/breedable and breed AI. The AI component
documentation places goals in entity behavior JSON; this does not prove a
stable script method can initiate that interaction. `drink_milk` documents
consuming milk, not harvesting a cow, and is not adopted as a production route.
No global vanilla override, forced love/birth event, fake milk stack or
player-only assistance is introduced. This specific action-context/AI question
needs admitted real native probes; neither signatures nor the existing shear
event failure establish universal impossibility.

The pure shared feed planner now handles mixed accepted species food and
rechecks unpaid demand above one combined reserve. Bedrock still does not call
a native feed action from this plan: the production order refuses before debit.
Native producer identity, private pickup and before-birth original both-parent
authority remain open. Java advances independently through its actual native
interaction context and saved native cargo. Old60e0 probes are historical on
the rebased/changed head. No runtime/cache copying or unmerged PR278 helper is
adopted; all native/Java/full-suite jobs still require new master admission.


## Current continuation: action-boundary and capability hold

The Java source checks staff/home/station, enclosure, original animal protection
and reach again after actual input custody has moved, immediately before calling
native `interactMob`. Breeding also rechecks native unpaid-parent eligibility,
paid-parent love, local headroom, adult stock and actual combined feed reserves.
The original remainder in the private native transit slot counts as physical
reserve; the hand input does not count twice. Refusal leaves that actual item
with its original private owner for checked recovery. Three additional authored
GameTests cover newly protected stock with a metadata-bearing bucket and station
loss with an already-debited feed item, including repeated recovery, and both caller orders after paid parents lose their
original staff/site/recipient. Native AI birth now rechecks the original living
housed staff, station, closed paddock, recipient and adult stock reserve. **29 Rancher
server cases are authored, uncompiled and unrun on this source.** No Java native
or both-edition completion follows from these source changes.

The exact2.9 declaration file still hashes to
`21abb5fe1b5d8a74e83c50267aa5eae4574699458c63114ca8be7a6c396ab9d2`.
The official [Entity API](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/entity?view=minecraft-bedrock-stable)
and [cow definition](https://learn.microsoft.com/en-us/minecraft/creator/reference/source/vanillabehaviorpack_snippets/entities/cow?view=minecraft-bedrock-stable)
were re-read. The cow's native player/bucket interaction and native wheat/breed
components are concrete requirements; no invocation with a nonplayer worker has
been evidenced. The declaration inspection does not prove universal inability.
There is no proposed fake player, forced love event, production vanilla override,
synthetic milk or forced offspring fallback.

The next bounded capability decision requested from root is the existing
`tools/rancher/harness/milk.json` **native_dispenser_milk** candidate, through the
merged harness on a fresh exact-source attempt after fresh same-source smoke.
It supplies one real bucket, pulses the actual dispenser beside an adult cow,
and requires one real native milk container with zero original buckets. Ejection,
missing milk or duplicate milk fails; a negative result excludes only this
candidate. This is a primitive route probe, not production source attribution,
metadata/recovery, native species-feed or before-birth safety acceptance. Root
must supply preparation and execution admission separately, current approved
runtime/support bindings and a qualified same-source smoke receipt. No stale
60e0 plan is reusable and no engine preparation or launch occurred here.

The merged Java plan helper now supports complementary raw/ZIP guards and an
explicit project cache. The prior c0da static failure remains historical. Future
full plans must select root's qualified P root explicitly and await a fresh
mutable SharedS/P baseline after Clearing24 releases its writer. Before-only115
is stale; no cache verification, copy, repair or execution is requested under an
inferred read lease. All immutable references remain preserved. Full Bedrock
milk/feed/birth and source custody gaps above remain open for root's capability
decision; this continuation does not relabel them as complete.


### Closed diagnostic observation failure (096e7f88)

The separate Linux BDS shearing/hopper diagnostic stopped at tick 44 with
`Failed to get property 'damage'` during its empty-action control. All seven
outer closing guards passed; the failed native protocol and world are retained.
This does not establish whether the subsequent sheep action succeeds. The
observation now keeps an explicit original ItemStack reference while accessing
its durability component, returns scalar facts, and labels the observation phase
on failure. Synthetic tests cover retained reads and missing/throwing components;
new native execution is still required to establish whether this repairs the
engine failure. No animal, custody, source attribution or no-credit assertion was
removed. Successful diagnostic facts still cannot authorize production adoption.


The subsequent exact `d2479a44` native diagnostic reached the later custody
guard at tick 168, which rejected ambiguous/contaminated/incomplete custody.
All seven closing guards passed; the failed native protocol/world are retained.
The original exception omitted the individual predicate values, so that result
cannot identify the cause or establish native acceptance. Custody exceptions now
include the scalar conditions, original sheep identity, total event counts and
at most eight spawn/drop summaries. All rejection predicates remain unchanged;
no diagnostic observation authorizes production output credit.


Exact `e9a349f6` raw failure evidence identifies the original fixture sheep's own
`Spawned` event as interference: its ID equals the deliberately created sheep.
The bounded observations recorded two black wool in the receiver and zero
foreign, loose or in-transit items; no source drop event was recorded. The
fixture now recognizes at most one `Spawned` event for that exact original sheep.
A duplicate, foreign identity, wrong species, missing identity or different
initialization cause still flags interference. This recognizes fixture setup;
it does not prove an animal-to-item source relationship or authorize production
credit. The corrected native diagnostic has not yet run on this source.


### Natural egg source probe candidate

The public [Mojang chicken sample](https://raw.githubusercontent.com/Mojang/bedrock-samples/main/behavior_pack/entities/chicken.json)
(format 1.26.50) declares a 300–600-second adult spawn-item timer and native normal,
brown and blue egg variants. This is source research, not evidence for the pinned
installed engine or a minimum-version/device pass. The dedicated candidate
natural-egg profile waits within that unchanged timer instead of altering animal
components or creating harvested items. It requires a native source/drop event
linking the original adult chicken to the exact original egg entity, plus retained
eligibility and enclosure observations. Missing source evidence fails even if an
egg exists. The native test has not run on this candidate, and no production
capability is enabled by these source-only changes.
