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
  JSON is a projection. `ClearingPages` stores immutable survey segments behind a
  six-level checked hash index. Opaque operation NBT is streamed through compressed
  64 KiB byte pages, preserving unknown components without putting the entire survey
  or participant record inside the old 16 MiB root. Each index/payload pointer is
  published only after checked file force/readback. The 64-entry table limits active
  custody, not lifetime completed orders. Terminal UUID receipts reject stale-order
  replay while freeing active capacity; bounded GC retains all in-flight page
  references, including byte pages shared by successive operation revisions.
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
  Dead/removed workers and explicitly cancelled unloaded workers can settle retained
  tools to the checked output recipient. Normal unloaded workers wait to reuse their
  own exact tool. Entity queue completion precedes independent forced receipt reads.
  Assigned crews remain reserved between cells until native order retirement.
  No tool is fabricated.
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
  Capacity/unload waits differ from uncertain IO requiring repair/restart. Real empty output slots (including original-tool cancellation capacity) are journaled before debit. Existing native inventory/removal guards reserve those slots; received physical credits release their individual holds. A foreign fill remains withdrawable and is rechecked immediately before the native source write.

`ClearingRecovery` reconstructs pending publication from native authority on load.
A failed private source/collector write cannot be erased by an ordinary chunk save:
the serializer drains native IO and merges only the physically proven owned change
into the current image. A pending private face/container cannot be destroyed before
reconciliation. Safe source retry requires both the original forced native palette
preimage and unchanged live face, and uses the already evaluated loot/wear. Collector
recovery can use a fresh empty slot while preserving a newer foreign inventory.
Retained public receipts prevent re-credit after actual collection. None of this is
certified behavior until the newly authored fault/process fixtures pass.

The Java order scheduler now calls the native lifecycle with durable operation IDs,
recovers operations before new issuance, chooses Miner/Lumberjack from the reviewed
crew, and advances only after terminal harvest/tool/recipient settlement. Native
progress commits precede receipt retirement and settlement JSON. Immutable native
batch geometry recovers continuation after older order JSON. Preimage updates and
final world checks each visit 32 template cells per work turn. Exact-cell mutation
watches invalidate previously inspected cells; a new JVM restarts final inspection.
Deferred canopy has no 4,096 total-review cap and checks 32 entries per work turn.
The actual registered settlement's native checked file is forced/read back before
advancing a completed batch or publishing terminal order authority. New obstructed Java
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
multi-chunk whole-tree sequencing, capacity under interference, legacy historical
placement and all new paging/retirement/publication paths still need native behavior
validation before enabling the backend. Initial immutable blueprint serialization
and native participant saves are engine/file operations; the explicit world/preimage
scans are bounded, not a performance certification of all source paths. Historical
unrecorded player placement needs evidence/recognition; new tracking alone cannot
prove every old stone block natural. The new approach/frontier continuation below authors actual navigation and distant-store return; its new native fixtures still need compilation/execution. The verification gate is not a completed large-plot clearing feature.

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
The unloaded-removal fixture is not a full server-process/chunk reload. The high-level fixture now uses an actual registered paused town and checks its
forced native settlement file; its test adapter drives the gated producer explicitly.
Additional native cases exercise same-live source/collector failures followed by
ordinary saves and newer foreign edits, and a 130-cell final scan invalidated by a
native block mutation. They await manager-admitted compile/unit/server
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


## Current continuation and real process fixture

Manager bounded compile **77074** passed five stages for exactly
`61bdf1983613b04c9a3a62edfe77002f8a4b948f` /
`37a2636d16b7b029f6c10419291ad9b59931f522`: actual JDK 21 API/typecheck
exit 0, 1.94 s, 231,684 KiB; log SHA-256
`090ecafa533b6c87285e396d9fcde22f1d73cbd7a4501235c5a8bf8ce0ca4354`.
It is not compilation evidence for this changed continuation, native behavior,
process restart, device acceptance, or issue completion.

The test-only `ClearingRestartServer` plus
[`tools/java/clearing_restart.py`](../../tools/java/clearing_restart.py) launches
separate seed/resume JVMs only under a separately admitted native job. The seed
halts its own JVM at a selected real native IO/WAL boundary. Resume loads that
same world without choosing participant backups. Ore/source, worker entity,
output and third recipient occupy independently saved native files. The fixture
checks actual cold palette, opaque tool, native source/return/credit receipts and
physical recipient inventories before bounded receipt retirement. It tests retained
collection before cursor commit and actual worker death/removal without the
original entity. Plan/runner guard tests are offline only. The fixture is
**authored, uncompiled and unrun** on this continuation.

See [the runner instructions](../../tools/java/CLEARING_RESTART.md). Default
coverage declares six main scenarios; the extended matrix declares both edges of
native tool/source/collector/return and WAL boundaries. A process halt with the OS
still running is not a machine-power-loss test. Full npm/source-only/N1 and all
new native fixture results must be recorded for one exact frozen head before
readiness is considered. `VERIFIED` remains false.

Shared/Bedrock review records now have separately chunked control storage, avoiding
the old 450,000-character review rejection/whole-village record limit. Existing
pending terrain/recovery formats remain unchanged. This is control serialization,
not native item custody or durable physical provenance. Final inspection advances
the existing generator rather than draining it synchronously; known player/explosion
mutations invalidate checked cells. Automatic/non-player mutation coverage still
requires actual Bedrock qualification. No tool break, loot/wear or world-restart
behavior is claimed from these mock checks.

The native placement attachment now uses exact section bitsets instead of turning
a heavily edited chunk into a new permanent `all` lock after 8,192 writes. Old
exact-coordinate and legacy conservative `all` entries remain preserved. This
fixes forward tracking capacity; it cannot infer placement history that an older
world never recorded. Historical same-state player replacement is still an explicit
unresolved provenance case, not an excuse to call all old stone natural or to mark
permanent locks complete.


## Internal source coverage for this continuation

These internal modules introduce no player command, block, recipe or entity:
`ClearingPages` owns checked immutable page storage; `ClearingRecovery` preserves
pending private native publication during ordinary saves; `ClearingScan` bounds
final inspection and records exact inspected cells; `ClearingIdentityCache` keeps
review/binding caches tied to object identity even when mutable JSON changes its
hash. `ClearingChunkMutationMixin` protects private pending faces and invalidates
inspected cells on actual native changes. `ClearingChunkSerializerMixin` projects
retained proven private afterimages into current ordinary native saves. Their
player-facing effect is described in the existing illustrated clearing-order
status/survey guide; destructive execution remains pending verification.
`ClearingRestartServer` and `clearing_restart.py` are test-only native restart
fixtures, documented in the linked runner instructions, and are absent from the
production player controls.


## Underground frontier and provenance continuation (native validation pending)

`ClearingFrontier` performs a bounded flood search over existing loaded standing
space. It indexes 32 approved cells per worker turn and checks at most 32 candidate
faces/standing nodes per turn. Predecessor reconstruction also advances 32 links
per turn. There is no plot radius or total-cell cutoff. `ClearingApproach` checks
full dry support, two-block headroom, hazards and at most one step of elevation;
it installs a real native `EntityNavigation` path to one adjacent checked cell.
Per-native-tick guards stop changed or stalled paths and replan after interference.
It never digs an uncommissioned passage, removes an occupied living support, fills
water, bridges a gap or manufactures a stair. A fully enclosed site reports the
need for a supported dry entrance; an unloaded edge reports a load/access wait.

Workers first visit the registered real output store, then search/walk connected
standing space to an exposed commissioned face. Native outline raycasts require
the target to be the first actual block hit. Stand/LOS/source/protection are checked
before issuance and at native tool/source proof hooks. Actual occupied supports,
including a worker's own floor and another living entity's support, remain intact.
After accepted harvest, a living carrier returns by existing supported space before
public store admission. This removes the prior eight-block plot/store constraint.
Death, unload, cancellation and changed return access retain native escrow and the
existing checked settlement protocol; no public result is guessed from absence.

The native order records noncontiguous **settled** cells while its original survey
sequence and contiguous proof cursor remain unchanged. The cursor crosses a hole
only after its own terminal physical receipts. Partial batch work is archived in
checked immutable pages before another frozen segment is selected, so a buried
first segment cannot prevent examination of a later entrance. Completed preimages
are forced into the actual registered settlement file before each switch. Old
monotonic native batch prefixes migrate as proven completed segments and cannot
reissue their old cells. Per-tree dependency ranks retain valuable attachments and
canopy before supports across batch switches; unrelated terrain can use its own
exposed frontier. Work-page retirement preserves current shared byte references.

Java's conservative natural-source rule now uses actual pinned Fabric
`ServerChunkEvents.CHUNK_GENERATE`, not `CHUNK_LOAD`, inhabited time, matching a
seed/material, or absence of the placement bitset. `clearing_generated` is native
chunk attachment metadata. Subsequent native `WorldChunk.setBlockState` mutations
exclude that exact coordinate; actual native structure-start/reference bounds
protect generated foreign buildings as well. Missing/unloaded referenced starts
report the exact required start chunk; no fresh chunk-wide material heuristic
replaces those bounds. Recorded player placements remain separately
protected. The inspected Fabric 2.6.0 bytecode calls CHUNK_LOAD first and emits
CHUNK_GENERATE only for a non-WrapperProtoChunk conversion. The implementation
retains changes already made by earlier load callbacks instead of blessing them
when generation is reported. Future/malformed metadata remains conservative.

**Old history remains unknown.** An unmarked old natural stone and a player's
old stone may have identical native state and no history tags. The engine API
cannot distinguish those histories from current material alone. Unknown old or
subsequently changed coordinates are refused during review, with explicit
coordinates and manual inspection/clearance instructions. They are never silently
adopted as natural or automatically broken. The existing clearing cancel and
unpaid-project `/livingvillages resurvey` controls permit an explicit manual retry
with the same saved layout seed and supplies; that player action can choose a new
survey origin/preimage. Active/native-settling orders must finish cancellation
first; the explicit unpaid resurvey removes the stale clearing-required flag,
while a paid or old pending building journal remains refused and unchanged. Automatic clearing never changes the commissioned design,
paid construction, old journals or inventories to resolve that uncertainty. This
is a conservative implemented classification policy, not proof of old history or
a claim that every legacy plot now clears automatically. Full issue24 acceptance
and equivalent Bedrock behavior remain incomplete.

New `ClearingApproachGameTests` sources cover actual native LOS/support refusals,
support interference at a private tool write, invalidated one-step navigation,
real newly generated chunk/load callback ordering, an explicitly labeled legacy
missing-history model, and a multi-cell two-high underground job with a buried
first cursor and distant output. The underground case inspects each actual cold
source escrow and recipient receipt in addition to physical loot/tool wear before
construction resumes. Controlled source adapter fixtures explicitly install their
initial provenance precondition; those test seeds are not claimed as proof of
actual natural generation. The separate real generation callback fixture supplies
that native check. All new Java fixtures are **authored, uncompiled and unrun**.

The initial requested native restart job is six baseline scenarios/12 actual
starts after a fresh compile. The 96-case/192-JVM matrix follows only under another
manager admission. No in-memory loop is described as equivalent to a terminated
native world, and no speculative grouped-world harness was added. Bedrock's real
physical tool/loot/wear/reload qualification remains assigned and pending; neither
platform is removed. Authored guide sources were updated; rendering/PDF/release
artifacts remain paused.


## Remaining-support review continuation (not yet observed in the engine)

The independent ffffa2 review describes a **static possible self-blocking** case:
a near commissioned bridge support could be removed before far-side commissioned
work. No old-head native run has demonstrated that failure. The new fixtures trace
actual `ClearingOrders` store previsit, frontier proposal, navigation and producer;
they do not substitute a direct `begin` call for dispatch. Their results are still
unrun, so this document does not call the old defect observed.

`ClearingAccess` now qualifies a proposal before tool issuance. Its exact
one-cell-to-air, native `BlockView` afterimage checks a real supported return to
the registered output store. It shares the native collision, step, dry-space and
outline-ray predicates with actual walking. Deleting a block that is not a
standing support cannot remove a current walking node; a walking-support cut
also checks pending work from every immutable segment, including inactive partial
and old monotonic-complete batches via `ClearingJournal.batchWork`.

The remaining-work **envelope is a necessary test, not a physical world or a
complete demolition-sequence proof**. Approved remaining cells may be air for
body/headroom/ray checks or retain their native floor support. It deliberately
includes possible later clearance states: failure means that proposed cut has no
possible supported approach to some remaining work in the loaded removal-only
plot. Success alone does not establish a consistent legal sequence of future
excavations, tree dependencies or neighbor-update physics. It never directs a
worker through virtual air and never proves tool/item custody. Those obligations
still use actual native navigation, source/protection checks and physical receipts.
The full feature remains unverified; more complex access/dependency cases may
require stronger qualification before the destructive backend can be enabled.

Enumeration, return search and envelope search use bounded 32-cell/node/face
windows with no total plot cutoff. A rejected support is deferred while the
actual frontier tries another approved face or frozen segment. A final floor
support can still be harvested from a safe stance. Read-footprint block and
placement changes, chunk load/unload, actor-stance changes or native progress
invalidate cached qualification/defer state. Native tool/source IO hooks require
that qualification to remain current. A restart rebuilds it before a new debit;
already accepted private source/tool receipts retain the existing settlement path.
The native journal cursor/geometry and old construction formats are unchanged.

Four actual `ClearingSupportGameTests` are authored: sole bridge with far work in
a later frozen batch, viable alternate route, complete commissioned corridor-floor
removal, and blocked access with no tool/terrain debit. They create a physical
home/intact bed, registered housed resident, exact real tool and native store;
use actual Orders dispatch/navigation; and save native raw source/credit/tool
images plus position/proposal/cursor traces under the owned test world's
`living_villages/access-fixtures`. Controlled `fixtureNatural` setup is explicitly
not a generation-provenance claim. All four cases remain **uncompiled/unrun** on
this new source. Their raw first proposal and first issued operation will decide
whether the proposed old ordering concern is actually exercised.

For a separately admitted partial mechanics run, the tracked Gradle option
`-PclearingSupportOnly=true` changes only the generated gametest descriptor to
this four-case class and excludes the separate cold-restart entrypoint. The
canonical tracked manifest retains every upstream/native registration, including
Baker's. The resource task declares the option as an input; the default invocation
copies the full canonical manifest again. This new configuration is unrun and
needs manager validation before admission. `verify-clearing-durability.py
--support-only` requires exactly these four server cases and all ClearingJournalTest
cases, rejects extra/missing/duplicate cases, and labels the result PARTIAL.
It cannot satisfy the default full gate. Offline synthetic XML guard tests prove
only that report contract, not Minecraft mechanics or physical provenance.

Requested sequence remains fresh exact-source compile/configuration, admitted
four-case actual mechanics plus affected units, six cold baseline scenarios with
12 distinct seed/resume starts, and only then the separately admitted 96-case/
192-start matrix and remaining full gates. The normal Gradle DAG includes
`exportCatalog`; no Gradle/export/native task was executed here. Native resource
budget includes each server's 512 MiB heap + 256 MiB metaspace + 64 MiB code cache,
the possible 2 GiB Gradle driver, Python/launchers and native/library/OS overhead;
512 MiB is not the total job budget. Guide/PDF/package/release artifacts stay paused.

The manager's fresh 35-source Java21 qualification for **ffffa2 only** passed API/
typecheck in 3.32 s, 238,560 KiB process RSS. Qualification packet SHA-256:
`b900a136a4d5749099d4624eda7de940c5af48031bf171ccb69e0e18031cb64d`.
This is historical compilation, not a pass on the changed head or a behavior,
unit, server, reload, device or full-feature result. Both-edition/provenance/
transport/restart scope remains assigned; `VERIFIED` stays false.

## Manager-observed frontier GC failure and repair checkpoint

The manager's actual focused run **87463** at head **55e3d72**, base **cbd2219**,
compiled the source and executed all 23 `ClearingJournalTest` cases: **22 passed,
1 failed**. The failure was
`partialFrontierBatchesSwitchColdAndRepeatedNoChangeArchivesRemainReadableThroughGc`,
with `NoSuchFileException` for frontier page `a6c9f08c…`, through
`ClearingPages.read/operationRefs` and `ClearingJournal.maintain`. The four server
cases were **NOT RUN**. Failure-packet SHA-256:
`04dfef6f3ea74d36593186cbd67a9a137dea96b234260661e61b1f0562ddafa7`.
All four manager postfailure guards passed and tracked source was unchanged.
The JUnit temporary root was already absent when preservation ran: this worker
has **not** recovered its queue/page bytes or established the exact missing-page
state. Earlier manager attempts 6792/16438 were separate infrastructure failures.

Source diagnosis identified repeatable content identities entering the old GC
queue more than once during no-change A/B/A frontier switching. Its consumers
reread each queued manifest to recover dependencies; an earlier job could unlink
a manifest or shared byte page required by a later job. This matches the actual
stack but does not reconstruct the missing temporary world.

The repair records each manifest's checked reference list in the authority before
unlinking, coalesces repeated identities, and discards obsolete retirement jobs
when an identity is live again (its eventual pointer exit will enqueue a fresh
closure). It protects remaining dependencies of every later queued job, current
native descriptors and the matching live/terminal work-index revision. Work byte
pages carry order and batch identities, so different work leaves cannot alias
those pages. A queued current work leaf is left to its live pointer or terminal
tree collector, preserving capacity without an indefinite duplicate lock.

Legacy queues are upgraded in a checked commit before the first unlink. There is
one precise manifest-free migration: a persisted `pending == manifest` at the old
final cursor needs only its idempotent final unlink; all earlier entries were
already retired. A missing manifest at any other unresolved legacy position is
an error that retains raw authority for repair. No generic missing-file catch,
reconstruction from item counts, or skipped queue entry was added. Publication
and unlink failures poison the writer until a fresh reader retries. The durable
pending intent still precedes unlink; the checked cursor commit follows it.

The original ABA/cold-reader and full 120-GC loop remain intact. The same named
unit regression additionally authors actual NBT/page fixtures for duplicate old
queues, two different manifests with demonstrably shared compressed byte pages,
current-live shared pages, before/after queue migration rename, post-unlink cursor rename and final manifest unlink,
legacy already-unlinked final intent, and explicit rejection of an otherwise
missing manifest. Each retry opens the actual same on-disk journal afresh; it does
not restore participant backups. These are typed journal tests, **not** new JVM
process restarts or physical native harvest proof. The case count remains 23;
none of the original assertions was skipped. The repair and expanded fixtures
remain **uncompiled/unrun at the new head** pending a fresh manager admission.

The owned branch is rebased onto main **2f7c3e1**, retaining current release-writer,
hostile-monument recovery/GameTests, WorkerEngine and clearing work. Destructive
verification remains false. The next requested gate is fresh compile plus the
23-unit reproduction before four native support GameTests. Full source/npm,
six true cold baselines/12 JVM starts and later 96/192 remain separately pending;
a focused pass will not establish full issue24 readiness or either-edition/device
acceptance. Rendering, PDF, packaging and publication remain paused.
## Native support fixture initialization repair

The manager's root-owned4 run at **02b5baf** compiled the source and passed all
**23 ClearingJournalTest cases, zero failures**, including the GC regression and
its cold/fault helpers. This is focused unit evidence for that exact old head,
not native harvest/backend qualification. Attempt SHA-256:
`c1b7f8ac8c20db5414fb6733febc15e37ff77433721356f564f6e4b5f2f6570e`.

All **four support GameTests failed**. Server stdout SHA-256:
`6af4cebc36e43e847272a9b06cd911985ce00627e0cbdad2079fe69aba3db028`.
The observed XML failures were a missing saved collected-admission receipt (sole
support), the no-issued-operation assertion (blocked access), and the bounded
fixture assertion (floor and alternate route). The log also repeats a null
`JsonElement.getAsLong()` warning for every fixture town. These distinct failures
remain recorded; fixing the warning is not proof that their behavior will pass.

The support fixture created an incomplete settlement: it omitted `last`, read
unconditionally by the real 100-tick settlement callback even while paused.
Normal `SettlementRuntime.discover` initializes that clock, `bank`, `age` and
`layoutSeed` before registering a town. The fixture now initializes those same
fields, using world time, zero bank/age and its existing fixed design seed240.
A native setup assertion reads all four defaults before registration. Runtime
error handling, production defaults, the four case assertions, native custody,
GC and the23-unit tests are unchanged; warnings are not suppressed. No new
platform/tool prerequisites or scope cuts were introduced.

This fixture repair is **uncompiled/unrun** pending a fresh manager freeze/grant.
The next native run must still execute all four required cases and their existing
physical receipt/tool/navigation/cursor assertions. Full source/npm, actual
process restart baselines12starts and the96-case/192-start objective, Bedrock
qualification and the whole issue24 feature remain pending. `VERIFIED=false`
and the artifact pause remain unchanged.

## Persisted attachment and shared-world support repair checkpoint

The sealed manager attempt `1797528556936313697-21ad23dc` at **753349e** again
compiled and passed exactly **23 units**, but **all four support GameTests failed**.
Failure-packet SHA-256:
`11ab6b80045f4af827802ef8bb6a3c9ee3be3f29dc7f026566e49c91abf78b6f`;
server stdout SHA-256:
`3e7d3664a8aee010827adbe7977622372b8027331d2d6ba5fe4d71a6892d5e0b`.
The unit/server counts and failures are actual engine/test results. The separate
warm-cache postrun inventory failed with missing/extra paths; that infrastructure
guard is retained as a failure, never a test pass or an explanation that erases
these four behavioral failures. Source/runtime/private/pinned afterguards passed,
and the build owner released source mutation.

Read-only inspection of the retained failed world found the sole operation still
settling, its real output barrel holding the diamond, and the saved output chunk
lacking the chunk attachment map. The world/WAL/region reads are end-of-run
forensics, not a newly induced crash prefix or positive harvest-provenance test.
The unmodified `Saved collected admission receipt missing` check correctly stopped
cursor advance. Once that IO failure poisons the per-world producer, later cases
can encounter the same failed-closed state; the alternate case's recorded reason
is that the clearing IO failed. Neither that protection nor its persistence check
was removed. The clock warnings fixed in the prior checkpoint are absent here.

The serializer hook used `cancellable=true` and always called `setReturnValue`,
even when projection returned the original NBT. A return cancellation can bypass
other serializer callbacks, including Fabric's actual persistent-attachment write.
Pinned Fabric 1.4.5 bytecode writes attachments in its priority-1000 RETURN hook.
The clearing hook now runs at priority500, mutates the completed return image in
place only when projection is necessary, and never cancels callbacks. This keeps
Fabric, route and packet serialization in the call chain while preserving private
source/output projections. The private-afterimage, forced-region readback and
exact persistent receipt checks remain in force. Actual callback composition and
recovery still require the next native execution; a class/annotation alone is
not passing protocol evidence.

Two demonstrated fixture precondition errors are repaired, and native receipt
regressions are strengthened without narrowing the intended outcomes:

- A no-access assertion required the *entire shared dimension journal* to be
  empty, even though the failed sole case retained another order's custody. It
  now requires no operation for the tested order, plus its original no-issued-ID,
  unchanged real tool/source and deferred-support assertions. Other retained
  orders are allowed, not discarded or treated as proof for this one.
- The four fixtures declared Fabric's 8x8x8 empty template but edited a23-wide
  region and protected a14x21 project. Actual case origins were13 blocks apart.
  Those edit regions overlapped. The new authored `clearing_support.snbt` declares
  a32x16x32 region, and the internal origin moves from X8 to X12 so the moat,
  home, full project and store lie inside it. Relative bridge, wall, alternate
  walkway, commissioned floor geometry and all physical outcomes are retained.
  The resource path/compact SNBT format follow the pinned real Fabric GameTest
  template. Its engine loading/spacing are still unrun at this new head.
- The support setup now requires an actual ordinary-save plus independent forced
  region round trip of native Fabric provenance metadata before dispatch. The
  existing collected-store native fixture additionally requires the exact receipt
  after loot is physically moved to its separate real collector and the original
  output is saved, before cursor commit. These are native regressions to execute,
  not matching JSON/counts presented as positive physical proof.

The four original required case names/count remain unchanged. The new template
resource and expected XML template/classname are exactly
`living_villages:clearing_support`; a fresh manager scope binding must name that
value explicitly rather than accept arbitrary report classes. On failure the
support fixture logs worker position, order/proposal and retained proof IDs, then
rethrows the original failure. It does not swallow IO errors or change time bounds.
The existing offline wrapper includes two new static fixture-region tests
(`test_clearing_support_layout.py`): containment in the declared template and a
model of the observed old13-block overlap. These are explicitly static geometry,
not engine navigation/crash tests; the wrapper now runs13 Python guard cases.
No catalog/building layout, pack UUID, inventory or player command changed.
Authored player controls still accurately describe the unqualified destructive
gate. No stronger walking/dependency guarantees are inferred from this source fix.

This repair is **uncompiled/unrun in Minecraft**. Fresh manager compile/unit/server
freezes must rerun all four original outcomes, with persistence checks intact, and
investigate any remaining receipt/walking/mining failure. Full source/npm, original
both-edition feature scope, true cold baselines12starts and later96/192 remain
pending. `VERIFIED=false`, draft/open issue status and the artifact pause remain.


## Physical entity dispatch compile repair (native qualification pending)

The real-host prepared5 attempt at8529722 reached SDK compilation and failed in
`RouteEntityIO.persistEntity`: `physical` was out of scope. No unit or server case
ran. The terminal evidence and all seven successful closing guards remain retained;
the earlier sandbox namespace failure is separate infrastructure evidence.

The worker dispatcher now passes its explicit boolean into the shared entity
writer. `persistPhysical` requires the additional whole-entity-region forced disk
comparison and propagates its failure; ordinary worker persistence and typed item
admission retain checked write/sync/directory-force/readback without silently
changing policy. Item publication still independently requires its typed physical
receipt in `PublicDropPublication`; this repair does not remove that proof.

Three focused source guards cover parameter scope, every forwarding edge, explicit
ordinary/physical/item policy and the retained physical comparison before receipt
return. The authored native case
`ClearingSourceGameTests.entityPersistenceDispatchRetainsOrdinaryWritesAndRequiresPhysicalWorkerProof`
exercises ordinary worker IO, an injected physical-proof failure, successful forced
worker readback, and exact native item persistence/physical bytes with tool metadata
preserved. It is not SDK-compiled or engine-qualified by the offline guards.
`tools/java/tests/test_clearing_entity_dispatch.py` is included through the existing
canonical clearing native-plan wrapper; no test inventory row/ordering/weight changes.
Full compile/unit/server/restart and equivalent Bedrock proof remain pending;
`VERIFIED=false` and the full original issue scope remain unchanged.


### Actual ef5fbf2e server failure and return access repair

The admitted Linux native run compiled and passed 150 unit cases, then failed the
178-case server stage (exit 1; no complete server report). Six failure marks were
visible, but only the named traces and terminal crash can be classified. This is
not a 328-case pass. The floor fixture timed out with five retained physical
source/output/tool proofs and remaining floor cells; its diagnostic selected a
support whose removal had no checked walking return. The old return search could
accept another isolated support within container ray distance as its destination.
A container ray does not prove a walking return to the place the worker previsited.

Orders now retain the actual first previsited store stance in their checked native
order authority, across operations, batch changes and reload. The afterimage
search must reach that exact stance and revalidate its native output face before
any tool/source debit. A different mining-range island cannot replace it. The
existing four native dispatch fixtures retain their full floor, alternate-route,
no-debit and physical receipt assertions; they also check the retained stance.
A new unit fixture authors cold retries at every checked stance-publication
boundary. Offline graph fixtures demonstrate the stated route model only; they
are not engine walking, SDK compilation, or process-restart evidence.

The failed Clearing fixture also lacked the width/height/depth required by the
shared construction-protection reader, and left its own live town after its
asynchronous assertion failed. Its custom template now includes the actual
commissioned dimensions. On failure it logs first, removes only its own live
worker/town/forced-chunk ownership, and retains checked journals and physical
files. That omitted shape is the concrete source of the subsequent Gardener
`JsonNull` traces in `PublicSpaces.within`. The Route isolation failure was near
the retained Clearing floor fixture; causation still needs fresh native evidence.
No unrelated production guard or test assertion was removed.

This repair is unqualified until fresh admitted compilation/unit/server gates.
The full both-edition clearing feature remains pending, including original cold
restart/conservation coverage and validation of return-anchor changes when the
original dock itself is commissioned or externally changed. It does not declare
such configurations unsupported or complete. Destructive controls remain gated
by `VERIFIED=false`. Guide/PDF/release generation remains paused.


### Complete owned live-job fixture admission after the 0a83 Native failure

The admitted 0a83 run passed compilation and all 151 unit cases, then the server
crashed without a complete 178-case report. The retained root review
`d089dfdfcd436f8a4bb84a4b0e59b067e652d1cef419c1b48ea457fe7ac0e0a2`
identifies the still-active **Native underground frontier** town, whose synthetic
template omitted dimensions. Gardener's global public-space reservation scan
encountered that exact fixture. The log also reports its missing settlement clock.
The prior 2,997 npm / 94 Python / source passes and seven Native closing guards
are retained as historical evidence for 0a83, not success on this repair.

All five owned live-job publication sites now use the test-only
`ClearingFixtureJobs` admission helper. It rejects absent, nonnumeric, fractional,
nonpositive dimensions and any cell outside the declared box before publishing;
it supplies required paused settlement clocks/containers and exposes the same
custom extent through the job project metadata. Existing native cases now assert
that every commissioned cell is inside its reservation and that the unchanged
global production reservation scan accepts the live fixture. Production
`PublicSpaces`, construction protection, native custody and harvest code are
unchanged. This helper is neither a production save migration nor a permissive
fallback for malformed saved jobs.

| Synthetic live job | Declared width × height × depth | Ownership / cleanup |
| --- | --- | --- |
| Underground frontier | 21 × 3 × 1, covering x15–20 and y1–2 from its original origin | Native callback logs/rethrows failures, stops its own worker and removes only its exact town |
| Ore plus recognized tree/cocoa, both crews | 3 × 4 × 6 | Initial design origin moves by (-1,-1,-5); relative cells move oppositely, preserving every original world source, order/rank and preimage. Both owned workers/town close on success or failure |
| Bounded final scan | 130 × 2 × 1 | Synchronous owned scope closes even if an assertion fails |
| Explicit manual resurvey / old pending recovery | 1 × 2 × 1 | Synchronous owned scope preserves failure/suppression semantics and all original recovery assertions |
| Four support-dispatch cases | Original commissioned cottage-parlor dimensions | Existing exact forced-chunk ownership and receipt assertions retained; setup failures also close owned participants. Blocked-case internal deadline precedes its engine tick limit |

Cleanup compares object identity and preserves every foreign registration in its
original order. It retains physical files and checked journals; it never clears
all towns or discards unrelated workers. The owning Python fixture audit accounts
for every publication site, rejects missing/wrong bounds or an unchecked new
publisher, checks the original world-coordinate projection, and retains failure
cleanup/default guards. These bounded source/model checks do not compile Java,
prove Minecraft scheduling/isolation or replace fresh native execution. Geometry,
whole-plot access/dock relocation, all original restart objectives and both-edition
acceptance remain pending. `VERIFIED=false`; no player behavior or release
qualification is claimed by this fixture repair.


### Current-main source integration after PR312

The history-preserving integration retains Moat's separate custody receipt
namespace, Rancher's generic entity anchor and private cart lock, and Pantry's
checked complete-image removal path. Clearing's physical entity writer carries
its explicit force-read policy into the shared image writer before extracting
the matching entity receipt. Ordinary entity writes retain their original policy;
no clearing approval or destructive verification flag is enabled by integration.
The source regression guards cover these dispatch/namespace boundaries. They
require fresh admitted execution, SDK compilation and native behavior validation
on the integrated head; prior source/npm/native evidence does not transfer.
Release input hooks and the current main release version remain unchanged.


Bedrock review binds a detached commissioned plan and origin before its first
yield. Before publishing the review it rechecks the live binding, pending
construction and clearing-order identity; a concurrent design edit or approval
requires another review and does not replace that order. This protects planning
identity only. Native destructive producer/restart qualification remains pending.


Deferred access is keyed by native source and standing cell, not by source
alone. A bridge rejected from its far side remains a frozen commissioned cell
and can be proposed from a reachable near-side stance. Every alternative still
passes the same return and remaining-access check before native tool debit.
This source repair retains the existing real sole-bridge/floor/alternate-route
assertions and needs a fresh admitted native rerun; it enables no player backend.


The ordinary chunk serializer barrier wraps the completed native serializer
method. It calls the original method first, allowing Fabric attachments, route
receipts and all original callbacks to finish, then projects retained clearing
source/collector afterimages onto that actual returned NBT. This replaces reliance
on mutation of a RETURN callback's borrowed object and does not cancel Fabric
serialization. Exact source and collector ordinary-save/foreign-edit native
assertions are retained; the wrapper requires fresh SDK/native qualification.


Live clearing receipts must now match the complete typed retained source or
collector proof before ordinary-save projection may be skipped. A same-ID
wrong payload/type fails before save, retaining accepted disk bytes and foreign
live metadata. Serializer and native mutation callbacks use their supplied chunk
for this check rather than reacquiring a publishing chunk. Authored unit/native
negative and recovery tests require fresh admission; no activation follows.
