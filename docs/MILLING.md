# Miller grain processing and flour

The `miller_flour` service consumes exactly **3 plain wheat → 3
living_villages:flour**. The separate `baker_flour` service consumes **3 plain
flour → 1 bread**. Original `baker_bread` remains **3 wheat → 1 bread**, with no
fuel. Flour is a registered native item with a dedicated icon/model and name in
both editions. These are attended service recipes, not trade restocks or a new
crafting-table shortcut. Basic clinic treatment stays free.

![Real grain chain](../guidebook/assets/miller-flow.svg)

## Player controls

House a living Miller and assign its actual completed windmill workplace. Link
a personal grain chest/barrel and a separate communal output store. Both need
loaded, accessible standing space within eight blocks of the station; shared
double-chest halves cannot serve as separate participants. Keep an empty output
slot. Retained private, faction and route custody never supplies a recipe.

Bedrock: Mayor → Service orders → Mill: 3 wheat → 3 flour. Select a reusable
native ingredient bundle containing at least three plain wheat in one stack.
Configure the seed minimum, emergency grain minimum and flour target when
queueing. Defaults are 16 wheat seeds, 16 wheat and 64 flour. Java: set
`/livingvillages millreserves 16 16 64`, then
`/livingvillages millorder <Miller number> <slot 1–54>`. New orders snapshot
settings; cancel and replace an unspent order to change its policy.

One order processes one whole three-wheat batch. New milling debits are serialized
while an earlier batch has unresolved custody for that output domain, including
an aliased chest half. Java uses checked nonterminal recipe WAL authority;
Bedrock uses the persisted, non-replayable prepared service intent. Both retain
this hold across reload. Adjacent horizontal output positions are conservatively
serialized too, so splitting/destroying and later restoring a double chest cannot
erase the hold. This does not lock public slots or discard paid output. Restore
and finish the retained batch, then the next order rechecks physical flour stock
and its target before paying. With 61 flour and target64, a retained three-flour
batch blocks a second debit; completing it leaves64, never an automatic67.

One order processes one whole three-wheat batch. The two service preparation
steps share the existing bounded worker scheduler; processing starts only after
actual attendance within three blocks of the reserved standing cell. Java Miller
navigation approaches inside that range rather than using the wider general
field-work stopping distance. More orders
or unloaded areas slow progress. A target gap below three pauses, never producing
fractional flour or an unrequested excess. Reserves count plain physical seeds
and wheat across the two linked stores; other stores, private packs, trade stock
and Builder credits do not count. Wheat after the batch must meet the emergency
minimum, independently of the seed minimum and Baker demand.

Bedrock replaces one detached native bundle clone atomically with its paid
package and transfers the entire native item. Unused wheat and unrelated native
metadata stay in that bundle; unpack it normally. Java uses the established
checked native whole-stack escrow, separately proved remainder admission and
output admission. No custom-item metadata is reconstructed from order JSON.

Move the actual flour or Bedrock bundle into a Baker's linked ingredient store.
Bedrock: queue Bake: 3 flour → 1 bread. Java:
`/livingvillages flourbreadorder <Baker number> <slot>`. Keep a separate bread
output link. Baker attendance, housing, capacities and custody remain the existing
bread contracts. A naked wheat/flour stack on Bedrock is refused before mutation
if the native storage-item capability is unavailable.

## Windmill signature and recovery

Only registered completed windmill layouts qualify. The exact saved layout seed,
decoration version and source palette determine the signature. All real
grindstones plus eight extremal structural anchors per occupied level identify
the base, walls, upper deck/roof and sails. Mutable containers and crops are not
structural anchors. Restore the signature, assigned station, loaded home bed and
clear standing cell before work. Arbitrary lone grindstones, wrong-role slots
and unrelated completed sites fail closed. Legacy Java layouts use their
published template and saved native palette; seeded layouts regenerate the saved
source-palette template through the existing bounded generator, retaining no new
save-format requirement. This signature is a workplace integrity check, not a
complete per-block damage audit or a wind simulation.

Before payment, player/hopper edits, shortages, full output, absent staff and site
loss wait without debit. After payment, preserve original stores and checked
custody. Full output or station loss retains the paid package/escrow until safe
recovery. On Bedrock, cancellation leaves the paid native bundle available in
its current store; taking it cannot trigger replacement. On Java, checked
receipts determine whether the original stack, a remainder or the paid output
is still owed. Never refund from a count or replay a collected output.

A displaced Java Miller also walks back during paid recovery. Retained flour
stays private until the same home, station, access and attendance checks pass;
walking back does not start another wheat debit.

Supply tree resources count real grain, flour and seeds, including ingredients
inside Bedrock processing bundles. Service observations show current attended
availability and actionable shortages; they do not perform work. Communal
Storekeeper category/target reports include unpacked native flour as food.
Baker-facing flour orders require actual flour in their selected native input.
Trades remain separate. No new locks or penalties restrict player store access.

## Validation scope and dependencies

Issue #43 preserves the reviewed Miller source and corrected Baker PR #229 at
`e2511dc99ad20960d602441d9b7e6f2ed4b7aada`, including merged Farmer PR #231
(`38353757ac7bb9d3e8d1da33013faf682c8de519`). These producer source commits are
included in current main; their earlier pending status is historical. This does
not change the acceptance status of issue #42.

The adopted Pump integration dependency is #247, exact source head
`388784c36d47cf860a2ed6881bb59bde475dc1d0`, adopted as an explicit source
integration dependency, now included in main. Producer results
are not Miller/union qualification. Common assets, native registration and guide
sources preserve both features. The earlier Miller 149-case focused result and
510 typed-WAL checks remain historical exact-head evidence; they do not transfer
to this union. No retired runtime path or new raw runtime copy is adopted. Later
base/dependency changes require a new source freeze and admitted complete checks.

The exact typed Baker custody validator now permits only `baker_bread`,
`miller_flour` and `baker_flour`, with plain native input/output IDs, NBT types and
quantities pinned for each. Its source/destination, opaque immutable fields,
remainder/proof/cancel/retry, terminal cleanup and generic same-phase negative
rules remain intact. Positive and malformed/reopened/transition unit paths run
for all three recipes. Source cases separately cover two residents, distinct grain
stores, one real aliased double chest, a retained paid batch and independently
reconstructed native stores, service intents and checked WAL authority.

Node mocks are separate from native unit/headless server evidence. Full/native-server checks
remain held until manager admission; bounded typed NBT/WAL unit checks are separate. The new native suite
uses real registered mill cells, live server navigation/ticks, pre-registered
callbacks and owned/restored chunk tickets; independent custody tests reconstruct
real native chunk inventories and WAL files. Guide rendering/PDF, generated guide
freshness, packaging/releases, hosted CI, and physical Minecraft/Android/Xbox
acceptance are deferred or untested, never inferred from mock results.
