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
