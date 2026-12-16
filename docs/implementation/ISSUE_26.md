# Issue 26 draft: moat claims, prices and transaction protocol

This draft is **incomplete and not merge ready**. It does not implement full
Bedrock/Java paid moat filling. In particular, previews and protocol mocks are
not evidence that native transactions are safe. Do not close issue 26 from this
draft. The PR uses a closing reference for eventual completion only.

## Implemented source in this initial benchmark-restricted turn

- Dedicated `moat-claims.js` derives version 1 fillable cells from the final
  canonical, saved seed/decor/faction plan, intersected with authored basin
  metadata. It excludes bridge piers, decks, lights and other final non-fluid
  fixtures. Local water-to-air palette substitutions do not erase the basin.
  Geometry generators, appearance IDs and pack UUIDs are unchanged.
- Cost calculation: dry 0, water exactly 2, lava ceil(N/20). Forty lava cells cost
  two filled lava buckets. The eventual refund must return the same paid vessels.
- Legacy migration is explicitly `legacy-uncredited`: no ownership, paid credit
  or refund is inferred from fluid equality. Existing water is reported as
  uncredited/foreign, never deleted or silently adopted. Bedrock saves a claim
  when its cost preview is opened. Java new generated snapshots retain exact
  `moatBasin` on completion; historic Java snapshots without these cells are
  preserved and reported unavailable, not regenerated with guessed seeds.
- Dedicated protocol state machine: debit -> fill -> paid -> drain -> refund ->
  done, with source-absent -> aborted. Per-claim reentrancy guard; overlapping
  requests refuse while an operation exists; uncertain writer errors require
  reload/reconciliation. Records contain opaque native participant references,
  never reconstructed item JSON. This module has **no production native adapter**
  and is intentionally not called by live paid controls.
- Real read-only player cost previews: Bedrock building plaque; Java settlement
  controls / `/livingvillages moat`. They report exact known counts, first six
  problem coordinates, unloaded/foreign/blocked status, uncredited legacy fills
  and the absence of paid actions. Unknown old Java claims report that limitation.
- Authored illustrated guide source describes only these previews; existing
  fortress images remain in place. No guide/PDF/catalog/package generated.

## Custody decision

The intended checked adapter retains **the original whole filled native vessels**
in private custody. It issues no empty buckets. Thus a refund returns the exact
original vessels/components and cannot coexist with empty vessels issued by the
control. Sources must provide the full required number of filled buckets before
world mutation; there is no virtual type/count inventory or guessed native stack.
Native item codec preservation is necessary but is not proof of checked custody.

## Unresolved full acceptance scope

1. **Bedrock checked native custody is not implemented.** The merged service
   foundation explicitly documents that `Container.moveItem` plus dynamic
   properties has no checked disk-save barrier. Dynamic-property readback,
   synchronous transfer, structure snapshots, `setItem` copies and a permanent
   paused intent do not prove independent native source/collector saves. A real
   recoverable native participant design is required before enabling fill/refund.
2. **Java moat adapter is not implemented.** Existing `NativeStoreCustody` covers
   whole chest/barrel delivery only. Moat escrow must keep exact filled buckets,
   bind source incarnation, debit receipts and checked private refund admission,
   and recover independently of settlement JSON and independently saved world
   chunks. No delivery adapter admission is being treated as world-fill proof.
3. **Source/flow ownership and world durability are not implemented.** Need
   versioned prior states, per-cell revision/incarnation receipts, native flow
   containment/ownership hooks and edit/ABA detection, checked chunk persistence,
   safe staged publication and recovery for all source/flow chunks. A polling
   equality check cannot detect ABA; a single callback or solid initial lining
   cannot prove continued containment after edits. Foreign/player fluids and
   exterior fluid must never be cleared. Unloaded cells must resume safely.
4. **Legacy Java claim migration is incomplete.** Existing completed snapshots
   may not retain an exact seeded basin. Recover canonical facts from authoritative
   saved provenance without modifying geometry or inventing paid credit.
5. Add live dry/water/lava actions only after the above adapters exist. Switching
   modes must drain/refund the previous paid operation once, then independently
   preflight and charge the next one. Handle multiplayer, edits, missing vessels,
   blocked/unloaded cells, staff/equipment policy and full collector capacity with
   actionable status. Do not use disabled/dry-only or permanent locks as completion.
6. Extend native tests to actual fill/drain/refund, flow escapes, block and bucket
   edits/ABA, cancellation, save interruptions, pickup/hopper collection and
   independent source/world/collector saves at every proof boundary. Current
   native test covers **preview-only** component/foreign-block preservation with
   actual independently serialized chest/barrel/world chunks. Protocol mock tests
   cover orchestration, not native correctness.

## Evidence status and pending slot

All Node/npm/Java/Gradle commands and all tests are **NOT_RUN**, per the explicit
exclusive PR235 benchmark restriction. No freeze, dependency/cache copy, catalog
export, guide/PDF rendering, packaging or release command was run. Authored tests
are not passing evidence. Source/text inspection is not a native compile pass.

After root releases the benchmark and explicitly grants a slot, use the tracked
workflow helper with a fresh exact-head freeze and manager-approved command plan:

- `npm test`
- `npm run check:source`
- `bash tools/java/gradle.sh compileJava compileTestJava compileGametestJava test`
- `bash tools/java/gradle.sh runGameTest`

Java processResources invokes catalog export; do not run it during the benchmark.
Geometry is unchanged, so no geometry catalog regeneration is claimed necessary.
Generated Java payload freshness still needs the authorized native preparation.
Guide/PDF/render/package/release remain deferred under the user's artifact pause.
Hosted CI, graphical Minecraft, Android and Xbox playtests are unperformed.

Base: `5e34872b7e5bcdc736be4bae678b6d24a9656ee1`. Dependency #2 is already merged
at this base. No pending 214/228/229/230/231 code is imported. Small hook conflicts
are possible in main.js, Java settlement controls/runtime/commands, generator
template, test registries and authored guide content; root owns cumulative review.
