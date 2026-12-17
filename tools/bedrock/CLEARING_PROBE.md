# Issue 24 native capability experiment (not yet executed)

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
recovery. JSON logs and this harness do not establish durable ownership. No native
test/server or reload/crash experiment has been run by this worker.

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

The harness is now being recovered/provisioned by worker26; this worker has not
started that engine, copied its cache, or qualified its script module/events.
Source-only work must not describe the engine/account as unavailable.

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
