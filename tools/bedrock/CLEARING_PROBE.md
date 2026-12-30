# Issue 24 native clearing probes

## Separate real-player command probe — unrun

`clearing-capability-probe.js` is a development-only observer and command driver.
Do not add it to the production pack or call it on a player world. Native/server
execution still requires explicit manager admission and a disposable world.

Use the pinned `@minecraft/server` 2.9.0 runtime and an **actual player**, holding a
named/damaged native pickaxe or axe. In a controlled empty fixture, arrange one
natural source and a real native hopper/collector. Call `probe` once for each fresh
source/tool case with `mode: 'loot-mine'` or `'setblock-destroy'`, emitting JSONL to
the admitted harness. The supplied coordinates must be fixture-owned. Record exact
engine/pack/dependency source, tool components, gamerules, argv, exit and hashes.

Cases: stone, diamond ore, Silk Touch, Fortune, Unbreaking, insufficient wooden
tool, last-use tool, recognized wood/leaves/cocoa/propagules, full collector,
player/hopper collection, foreign replacement and unloaded source. Compare the
actual source, original tool wear/components, item entities and collector before,
at command return and after native ticks. Never manually set damage to make a
command appear tool-aware. Matching inventory counts are observations, not proof
that retained items came from that source. Unknown native metadata must still be
tested through real native transfers rather than this observer's partial JSON view.

For interruption evidence, the manager must add actual orderly reload and admitted
process-interruption checkpoints around the observed native transitions in the
**same evolving world**. Record third-recipient custody with the original entity
absent, without selecting arbitrary old/new backup combinations. Inspect native
store/entity/world data independently, retain original files and compare repeated
recovery. JSON logs and this observer do not establish durable ownership. This separate
real-player command experiment and interrupted production custody qualification
remain unrun; the root-supervised headless evaluator results below have a narrower scope.

Primary references inspected:

- [setblock](https://learn.microsoft.com/en-us/minecraft/creator/commands/commands/setblock?view=minecraft-bedrock-stable): block replacement modes; no tool parameter in the documented syntax.
- [loot](https://learn.microsoft.com/en-us/minecraft/creator/commands/commands/loot?view=minecraft-bedrock-stable): tool-aware loot generation with `mine`; this is not evidence of source removal or tool wear.
- [LootTableManager](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/loottablemanager?view=minecraft-bedrock-stable): returns generated stacks and can reject insufficient tools; separate block mutation is still required.
- [SimulatedPlayer](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server-gametest/simulatedplayer?view=minecraft-bedrock-experimental): native breaking is exposed in GameTests. It is not assumed to be a production API.

Feasible next investigations are actual supported native AI block-breaking/tool
semantics, a supported engine-side custody/provenance participant, or a proven
production native transaction sequence using the observed engine save behavior.
None is asserted available or ruled out universally. No platform is removed and
the original cross-edition feature acceptance remains unchanged.


## Native mover candidate for the provisioned 1.26.71.1 harness

The manager-provisioned Linux BDS1.26.71.1 harness has run the stable API2.9.0
smoke and six headless loot-evaluator cases below. This native AI mover candidate
is a separate unrun experiment; those evaluator results do not qualify it.

A concrete additional experiment is the documented native
[`minecraft:break_blocks` component](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitycomponents/minecraftcomponent_break_blocks?view=minecraft-bedrock-stable),
which lists block types an entity may break while moving, paired with the native
[`move_to_block` goal](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/entityreference/examples/entitygoals/minecraftbehavior_move_to_block?view=minecraft-bedrock-stable).
This is a supported native-movement candidate, **not** documentation that it uses
an equipped tool, native enchantment loot, wear, capacity, or location-scoped
approval. No production behavior group has been enabled on that assumption.

Under a separate frozen BDS admission, give the actual worker one exact native
pickaxe/axe with opaque metadata, appropriate enchantments and controlled wear;
observe native movement/breaking of stone, ore and a recognized attachment-bearing
tree. Do not supplement the goal with `setblock`, generated `loot mine` results or
synthetic durability. Capture source, real equipment, actual item entities and
recipient inventory before/after and after the same world is restarted. Include
wrong/broken tools, full output, death/unload, same-type protected neighboring
blocks, valuable attachments and two successive cells. If the component destroys
an unapproved face, grants no legitimate native loot, ignores tool context or does
not wear the real tool, that exact measured behavior rejects this candidate; it
does not prove every Bedrock implementation impossible.

Whole-world restart/module-event qualification and a supported complete producer
sequence remain pending. The both-edition issue remains open; neither a Java-only
cut nor a permanent pending lock is proposed as completion.


## Stable native loot headless probe — six Linux cases passed

Root-supervised native Linux BDS **1.26.71.1**, stable `@minecraft/server` **2.9.0**,
passed all six cases on source `a99e967cf63468fcfd9f27f19325a1a298f40292`,
tree `34c74d8cc01947bbd674be79f89b1407db68f995`. The retained checked-result
SHA-256 is `9039c3a95ebf0ca3183d35072dfc0c357ba59346242febba0712187d3873d6b6`;
its identity-bound engine result SHA-256 is
`484c2f7900f3069bc4b77bfc3eacff5f5337699311601b9c24020061f12991a4`.
The separate smoke profile passed three cases. These are native evaluator/API
results on that engine and source, not Android/Xbox/client acceptance, source
harvest, native mining wear or an interrupted transaction proof.

`clearing-loot.json` is a closed two-script feature manifest for the existing
`runner.py` interface, stable `@minecraft/server`2.9.0 and the separately provisioned
1.26.71.1 engine. It needs no player, GameTest module, npm packages or downloads.
After smoke qualification and separate manager preparation/execution admissions,
use the README prepare/execute commands with `--probe tools/bedrock/clearing-loot.json`,
a fresh attempt, exact committed head/tree, approved engine/archive/inventory and
separately approved plan hash. No engine path or grant is invented here.

The six exact cases cross block/permutation APIs with stone, Silk Touch diamond
ore and insufficient wooden-tool diamond ore. Native tools carry name/lore and
an opaque property in a real barrel; the fixture sets initial wear7 only. Each
case passes only if native evaluation accepts a sufficient tool or returns
undefined for the insufficient tool, preserves source permutation and both
original/stored tool observations, and leaves collector slots empty. Silk Touch
must return native ore. Missing APIs, unexpected mutation, wrong Silk Touch or
insufficient-tool behavior fail the case; any exception is fatal, not a skip.
Capture the runner's identity-bound CASE/END/FATAL signals and raw stream hashes.
Returned stacks are inspected while live but never published, regenerated or
converted from this partial JSON observation into custody.

The stable API documentation describes both functions as loot evaluation with an
optional native ItemStack. It supplies no source-removal, postMine/tool-use,
recipient-transfer or disk-commit contract. The positive native probe therefore
qualifies neither harvesting nor automatic durability. A production candidate
must additionally reserve capacity, durably issue the exact tool, retain the
once-evaluated opaque outputs and wear decision, protect/revalidate source,
settle cancellation/death and prove actual world/tool/third-recipient restart
prefixes before cursor advance. Do not manually change damage here to fake native
wear. ItemDurabilityComponent.getDamageChance(Unbreaking) offers a documented
probability query, not a native break or persistent once-only draw/ownership proof.
Full output and cancellation must stop before evaluation in a later production
adapter; this evaluator fixture is not that adapter. No universal impossibility
or platform exclusion follows from these limits.

Primary stable references: [LootTableManager](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/loottablemanager?view=minecraft-bedrock-stable)
and [ItemDurabilityComponent](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/itemdurabilitycomponent?view=minecraft-bedrock-stable).
The probe manifest pins source bytes; live documentation does not pin engine behavior.


## Detached native loot custody through ordinary restart — Linux cases passed

Root-supervised Linux BDS **1.26.71.1**, stable `@minecraft/server` **2.9.0**,
passed smoke and both native custody cases at source
`4dd369a8d3fba07f0aa834570e2cb1b41dc1dec9`, tree
`1782bdb36d7375a3545f9bf656b700376bc11250`. The checked-result SHA-256 is
`6973a4f99d16cf3b8e8075993e0b64cc7e26149eca25ab1a910e44abc9dfb317`;
the identity-bound native engine result SHA-256 is
`08b75e1eb5ec0081282d6a12783cbea8d972112ddd55096651634b904760b0ec`.

The original real barrel retained its marked Silk Touch I diamond pickaxe with
damage7 and one native diamond ore. All27 slots, including25 empty slots, matched
after ordinary exit and a second server boot. Initial checkpoint observation was
one native evaluation and one deposit; read-only resume observed zero evaluations
and zero deposits. The source was not removed and no mining wear was applied.
This is narrow native inventory retention evidence, not live production authority.

`clearing-loot-restart.json` is one closed schema-1 restart probe, stable API2.9.0,
using only the existing supervised two-process harness and vanilla diamond ore,
barrel and diamond pickaxe. It adds no production imports, custom blocks, entities,
commands, network mode or runner changes. A fresh private attempt, separately
admitted initial/restart phases and the existing qualified smoke receipt are
required; no engine execution is authorized by this document.

`clearing_loot_custody_checkpoint` requires empty fixture coordinates and no prior
checkpoint at the two finite overhead coordinates (8,300,8) and (9,300,8).
It creates the fixture's one named/lore/property-bearing native tool
with Silk Touch and initial damage7, stores it in private barrel slot0, evaluates
native block loot exactly once, and deposits that returned native ItemStack in
slot1 exactly once. It asserts unchanged source and tool, no automatic credit,
exact exposed native metadata on the deposited stack, and no other occupied
slots. The source remains diamond ore; no fake mining wear is applied. The JSON
checkpoint records expectations and identity, and never substitutes for the real
native inventory. All physical participants remain in place for evidence.

After the harness's actual clean stop/zero exit/EOF/owned cleanup and second boot
of that same world, `clearing_loot_custody_reload` only reads the original source,
barrel, tool and loot. It requires exact checkpoint identity, participant
coordinates, source/collector permutations, full27-slot observations, unique
expected tool property/name/lore/enchantment and unchanged damage7, exactly one
native ore result and no extra stacks. Missing/foreign blocks, altered amounts,
new properties, extra loot, changed tools or checkpoint identity fail; nothing is
regenerated, reconstructed, repaired or returned. The resume branch constructs
no items and invokes no loot generation, block/inventory/property writes or
commands. The existing supervisor binds both phases to the same world and source;
no backup selection or independent old/new snapshot combination is used.

Offline contracts exercise these refusals and the read-only resume path under a
synthetic API. They are not BDS engine evidence. The separate positive native
result above establishes only retention/conservation of these particular original
native stacks and the exposed authored tool fields through an ordinary save and
restart. It does not prove arbitrary hidden item metadata, source-removal
provenance, checked cross-participant commit, process-crash durability, real tool
wear, cancellation or a production worker. The original both-edition feature
scope and disabled destructive production gate remain unchanged.
