# Issue 24 construction clearing — source implementation in progress

Issue 24 and draft PR 240 remain **open/incomplete**. The original acceptance and
both editions remain in scope. No platform removal or global atomic-world-save
requirement is proposed. The first PR revision overreached: arbitrary Cartesian
old/new fixture snapshots are not evidence of reachable Bedrock crash prefixes.

## Player controls implemented in source

The Builder exposes **Clearing order / status** in both editions. A completed
frozen survey can create a frozen review with 4,096-cell execution batches and an order UUID,
unchanged commissioned design binding, exact source signatures and crew identity.
Recognized trees include their complete canopy/attachments in the review. Existing
tree recognition rejects protected timber, bee nests and ambiguous construction.
Known player placements, containers, wet/unloaded/unsupported cells and the world
floor prevent review. The support floor is preserved. Java scans 32 plan cells per
selected work turn; Bedrock yields bounded batches. Other active reviews reserve
their exact cells against overlapping reviews.

Players can approve loaded Miner/Lumberjack identities, inspect progress/shortages
or cancel an idle review. Active reviews pause construction. Cancellation retains
the original design/supplies; it never rewrites an existing pending-construction
journal. Optional order fields round-trip without retroactively creating orders
for old saves. Unsupported records refuse use and remain preserved.

**Destructive execution is gated.** Java `ClearingHarvest.VERIFIED` is false and
new production orders cannot start the producer. The Java scheduler can reconcile
retained authority; new destructive issuance remains disabled. Bedrock also reports pending
native capability verification. Approval removes no blocks and issues no tool
debit. This is an incomplete intermediate implementation, not the finished feature;
permanent pending status does not satisfy acceptance. The illustrated survey guide
documents exactly that current behavior.

## Java native producer implemented in source, unverified

The adapters use available mainline source and exact native NBT, not an unmerged
worker branch or class-name claim of certification:

- `ClearingJournal`: checked bounded WAL, initialization marker, compare-before-write,
  monotonic operation issuance, explicit frozen-cell authority, retired-cell replay
  refusal and checked terminal retirement. The native authority owns the sequential
  cursor, batch index and immutable whole-survey geometry; older settlement JSON
  reconstructs the current batch without reissuing completed cells. Settlement/order
  JSON is a projection. The existing checked WAL's 16 MiB reader budget remains a
  storage bound requiring sharding before exceptionally large surveys can be enabled.
- `ClearingToolIssue`: actual worker pack/tool preimage, native entity-file private
  afterimage removing the exact tool and retaining opaque escrow in the same entity
  record, checked write/sync/force/readback before live publication. It reuses the
  actual `RouteEntityIO` complete native serializer now merged on main, with a
  clearing-specific detached transformation. Other native entities are preserved and their live set is checked at proof hooks. Pending tool
  issuance reserves its original slot at gameplay/death boundaries; accepted custody
  pauses ordinary duties. `GraveDisk` forces and reads actual native region bytes;
  typed observations distinguish not-started, original-public, private, returned,
  unavailable and retired outcomes. A native `Entity.setRemoved` injection and the
  pre-death-drop handoff retain the actual tool before the worker disappears.
  An interrupted native return preserves its receipt after collection/use; ordinary
  serialization must not reinsert an already published result. Original-slot return
  uses checked native admission, enabling exact worn-tool reuse across cells.
  Dead/removed/unloaded workers can settle retained tools to the checked output
  recipient. No tool is fabricated.
- `ClearingAfterimage`: native loot/enchantments and the actual item's `postMine`
  behavior evaluate once on a private tool copy. Rewards/wear enter the WAL before
  a source attempt. A detached section palette edits one approved cell to air and
  co-saves its receipt and exact loot/tool escrow in the same chunk. The actual
  `RouteTerrainAdmission` codec/private palette pattern now on main handles resize
  ownership; a detached native chunk recomputes heightmaps and invalidates light. Checked native IO
  precedes live publication. Every proof hook compares the complete live chunk,
  including a newer durable foreign edit before write.
- `ClearingStoreAdmission`: uses the extracted actual
  `NativeStoreCustody.creditImage` builder and checked native IO, with a separate
  receipt namespace. Exact private credit and receipt are saved together before
  public admission. Physical store incarnation and fresh real capacity are checked.
  Chunk receipts survive collection or store destruction; counts and original item
  entity absence are not used as positive provenance.
- `ClearingHarvest`: bounded phases issue the tool, evaluate once, prove source,
  settle native loot/remainder and reclaim terminal receipts. Restart does not
  blindly repeat source removal. Cancellation before proven source debit returns
  the original unworn tool; after proven debit it settles legitimate results.
  Capacity/unload waits differ from uncertain IO requiring repair/restart.

The Java order scheduler now calls the native lifecycle with durable operation IDs,
recovers operations before new issuance, chooses Miner/Lumberjack from the reviewed
crew, and advances only after terminal harvest/tool/recipient settlement. Native
progress commits precede receipt retirement and settlement JSON. Immutable native
batch geometry recovers continuation after older order JSON. New obstructed Java
surveys can remain frozen awaiting clearing; existing pending building journals do
not enter this path. Only proven harvested funding-survey preimages become air;
the template, seed, palette and commissioned design remain unchanged. Construction
is released only after the plot is clear. Attachments precede canopy and supporting
logs. Native geometry/protection checks remain active throughout.

These sources **do not yet certify** the new participant protocols. The new typed
issuance/death/removal/return paths and high-level integration are uncompiled and
unrun. Unavailable/malformed participant evidence or a failed native force still
requires repair/reload; this is not completed cancellation. Source/escrow
load/publication (especially same-process failure after a private write),
heightmap/light behavior, actual process-restart prefixes, third recipients,
multi-chunk whole-tree sequencing, bounded whole-plot verification, capacity
reservation under interference and exceptionally large survey storage still need
validation and further completion before enabling the backend. Historical
unrecorded player placement needs evidence/recognition; new tracking alone cannot
prove every old stone block natural.

## Test sources and evidence boundaries

`tests/construction-clearing.test.js` exercises the actual shared scheduler:
frozen design, native-operation lookup after older JSON, proof-gated cursor
advance, both crews, interference, shortages, cancellation, protected faces and
placement provenance. A mock backend proves scheduler contracts only.

`ClearingJournalTest` covers actual WAL fault boundaries/fresh readers, retired
cell replay refusal, and native-NBT palette expansion across all 4,096 neighbors.
Registered `ClearingSourceGameTests` cases cover native Silk Touch/wear, exact
saved escrow/foreign inventory, source IO failures, a durably saved foreign edit
before source write, and equipped worker issuance → ore → collected store → fresh
WAL objects → terminal retirement. Additional actual native fixture sources cover
interruption after forced tool proof, removal before proof, native death/unloaded
removal reason, original-entity absence, checked tool recipients, two-cell native
reuse/break and both-crew order/tree-attachment/design-resume integration. Worker
fixtures use distinct native batch IDs to avoid concurrent private WAL authorities.
The unloaded-removal fixture is not a full server-process/chunk reload. The
high-level order fixture uses a fixture-local town and the actual native authority,
not a claim of a persisted town restart. They await manager-admitted compile/unit/server
execution and do not yet cover the full lifecycle/prefix/process-restart matrix.

The original `construction-clearing-durability.test.js` is a **conditional
countermodel**. Its 32 selected combinations include states that may be unreachable
in native Bedrock. It establishes neither an induced crash nor universal
impossibility. The original Java negative witness reconstructs selected collector
snapshots, not a complete server-process restart. Neither replaces positive
physical provenance and actual reload evidence.

## Bedrock capability work

Pinned dependency: `@minecraft/server` 2.9.0. Declaration SHA-256:
`21abb5fe1b5d8a74e83c50267aa5eae4574699458c63114ca8be7a6c396ab9d2`.
Repeat the declaration audit using `tools/workflow/audit-clearing-api.py`; it is
an interface inspection, not a persistence experiment.

Primary documentation inspected:

- [LootTableManager](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/loottablemanager?view=minecraft-bedrock-stable) calculates tool-context loot and can reject insufficient tools; this alone does not establish removal or wear.
- [loot command](https://learn.microsoft.com/en-us/minecraft/creator/commands/commands/loot?view=minecraft-bedrock-stable) supports tool-context mine loot generation. Its name is not a durable break transaction contract.
- [setblock command](https://learn.microsoft.com/en-us/minecraft/creator/commands/commands/setblock?view=minecraft-bedrock-stable) has replacement/destruction modes without a documented real-tool parameter. Synthetic wear is not evidence of native breaking.
- [SimulatedPlayer](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server-gametest/simulatedplayer?view=minecraft-bedrock-experimental) provides native breaking for GameTests; production availability is not assumed.

`tools/bedrock/clearing-capability-probe.js` is a development-only native observer
and command driver, never imported by the pack. It uses an actual player's tool
context, records source/tool/item/collector observations, and never manufactures
collection or wear. See [the probe plan](../../tools/bedrock/CLEARING_PROBE.md).
Native execution, reload and interruption experiments remain pending admission.
The remaining evidence is a supported production sequence for native tool-aware
breaking, real custody and retry/cancel under actual engine prefixes. Native AI
break semantics and engine custody participants remain feasible investigations;
a complete Bedrock sequence has neither been established nor ruled out universally.

## Remaining work and gates

Complete native lifecycle/prefix tests and fix failures; wire the verified producer
into orders and update only proven cleared construction preimages before resuming
the unchanged design. Do not reinterpret old pending journals. Complete equivalent
Bedrock behavior and the full original acceptance before readiness/closure.

Full npm/source checks, compile/unit/native server jobs and Bedrock capability
experiments require manager admission. Freeze source-first plans through the
tracked helper after coherent commits; freezing grants no slot. The current native
candidate includes actual source/tool/admission adapters, not just negative tests.
No edits may run concurrently with admitted jobs.

Authored guide changes reuse existing illustrations. Rendering/PDF/archive/release
publication remain paused. No geometry/catalog generation was needed. Mock/Linux
results remain separate from native Java, native Bedrock, graphical Minecraft,
Android, Xbox, macOS and hosted acceptance.
