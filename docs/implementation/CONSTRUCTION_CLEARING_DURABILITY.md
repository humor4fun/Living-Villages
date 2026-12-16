# Issue 24: construction clearing requires a native durability primitive

Status: **incomplete; capability blocker submitted for master review**. This
change supplies negative evidence, not clearing orders. No new player command,
harvest producer, save schema, permanent lock or construction migration is added.
The existing frozen design and pending construction journals are untouched.

## Inspected dependency and boundary

Assignment base: `bb1388cadd10af32934203cb68bf1bff5c0a1bff`. The behavior pack
pins `@minecraft/server` **2.9.0**. The exact published declaration bytes at
`https://unpkg.com/@minecraft/server@2.9.0/index.d.ts` have SHA-256
`21abb5fe1b5d8a74e83c50267aa5eae4574699458c63114ca8be7a6c396ab9d2`.
Run `python3 tools/workflow/audit-clearing-api.py PATH_TO_DECLARATIONS` to repeat
the bounded read-only audit. The downloaded third-party file stays in ignored
evidence, not tracked source.

`LootTableManager.generateLootFromBlock(block, tool)` computes native rewards and
can reject insufficient tools. `Block.setType` and `Container.setItem` mutate
separate participants. `Container.moveItem` preserves native stack metadata for
live whole-stack transfers; `service-native.js` correctly uses that capability.
None of these signatures promises a durable cross-participant commit or a checked
write/sync/read receipt. `World.setDynamicProperty` returning and reading it back
prove only a live value. `Structure.saveToWorld` saves a structure, with no
documented atomic coupling to source terrain, live inventories, collector saves
or the tool. Structure serialization does not supply that missing coupling.

Official references: [World](https://learn.microsoft.com/minecraft/creator/scriptapi/minecraft/server/world),
[Container](https://learn.microsoft.com/minecraft/creator/scriptapi/minecraft/server/container),
[loot generation](https://learn.microsoft.com/minecraft/creator/scriptapi/minecraft/server/loottablemanager),
[Structure](https://learn.microsoft.com/minecraft/creator/scriptapi/minecraft/server/structure).
The declaration audit establishes the public interface, not undocumented engine
save behavior. The independent-save counterexample below applies to the requested
failure model; it is not a claim that a Bedrock crash was induced on a device.

Java's `NativeStoreCustody` does have checked chunk writes. Its implemented
participants are vanilla chest/barrel slots. A natural block debit, worker tool,
worker death/entity persistence and harvest producer are different participants;
using its class name does not certify those adapters. See
[the implemented custody contract](NATIVE_CUSTODY.md).

## Exact counterexample

One diamond ore cell is frozen in a survey. The worker has a sufficient native
pickaxe and space. Journal intent is saved. The live operation removes the ore,
wears the tool and credits one legitimate diamond. A player/hopper can remove that
diamond into an independently saved collector and leave the original output empty.

| Restart observation | History A | History B |
| --- | --- | --- |
| Journal | prepared, cursor 0 | prepared, cursor 0 |
| Source world | air | air |
| Tool | damage 8 | damage 8 |
| Original output | empty | empty |
| Original item entity | absent | absent |
| Unobserved collector | saved legitimate diamond | old empty save; credit never persisted |

Both are allowed by independently durable old/new participant saves with no
admission barrier. A recovery function using the same local observations must
make the same choice. Crediting once duplicates A. Abandoning/cancelling loses B.
Restoring the source can duplicate A and overwrite a foreign edit. Waiting forever
cannot meet retry/cancellation acceptance. Matching item counts, stack JSON,
names, hashes or the absence of the original item entity do not resolve provenance.
Tags on a stack that may already be elsewhere are not a discoverable durable
source receipt. Saving cursor completion earlier instead permits a completed
journal with removed source and no saved harvest.

`tests/construction-clearing-durability.test.js` writes and fsyncs separate
old/new journal/world/tool/output/collector fixture files, reconstructs all 32
selections twice and asserts the ambiguous pair and both unsafe choices. These
are a countermodel, **not physical Minecraft persistence evidence**. It separately
exercises the actual Bedrock service adapter's live native identity handoff.

`ClearingDurabilityGameTests.retainedNativeHarvestWithoutOriginalEntityNeedsPhysicalReceipt`
is a registered actual Java server fixture: native diamond-ore loot, actual hopper
pickup, original entity removal, transfer into a barrel, checked native region IO,
and new native block entities reconstructed from separately retained empty/full
collector snapshots. It demonstrates physical retained harvest outside the local
recovery view. It is not a Bedrock save-order test, a full server-process restart,
or a successful clearing adapter. Until admitted compile/server execution reports
this case passing, it is **authored and unverified**.

## Complete required resolution, for master review

The unresolved dependency is an engine-supported durable harvest transaction (or
a native extension available on **every supported target**, including Bedrock
Android/Xbox). A Java-only plugin or Bedrock Dedicated Server-only bridge cannot
satisfy equivalent behavior. Required contract:

1. Issue a monotonic non-reusable operation ID in checked durable authority. Pin
   exact frozen design/survey hash, cells, block incarnations and placement
   provenance, worker identity, native tool payload and physical output capacity.
   Reject overlaps, inventories, foreign builds/attachments, unsupported liquids,
   floor violations and unsafe/unloaded access before debit.
2. Calculate exact native loot/enchantments and native tool use once; reserve the
   complete opaque native payload and capacity privately. No public item exists
   before checked authority. Unknown metadata must round-trip through a native
   codec, never a type/count reconstruction.
3. Atomically couple each source-cell debit and its native receipt in the same
   independently saved unit. Couple tool debit/wear to a receipt in its own unit.
   Check write, sync, readback and identity before releasing custody. If either
   participant has not committed, recovery must settle from checked private
   authority without guessing a second loot roll or overwriting a changed cell.
   Death/unload must retain authority independently of the original worker.
4. Stage output and its admission receipt privately in the same durable unit.
   Checked admission must precede public pickup/hopper access. Receipt remains
   after collection, container destruction and original entity disappearance.
   Recovery observes that receipt rather than seeking/matching collected items.
5. Advance the clearing cursor only after source/tool/output obligations settle.
   Cancellation stops new debits, settles legitimate retained payload into fresh
   real capacity and retires receipts with checked tombstones. Full storage and
   unloading have actionable resumable status; they never silently delete output.
6. Revalidate all approved cells and safe access before resuming the unchanged
   commissioned design. Migrate only validated old records; preserve unsupported
   and ambiguous legacy journals verbatim. Maintain bounded receipt reclamation.
7. Verify every old/new save prefix of journal, terrain, tool/worker, pack/store
   and collectors, every IO failure and repeated process restart. Include real
   ore/tool/enchantment/wear cases, natural trees and valuable attachments,
   protected/player cells, full output, worker death/unload, overlapping crews,
   foreign replacement, collected output without its original entity, retries and
   cancellation. Then run exact-source full mock/source and native server gates;
   physical Bedrock/Android/Xbox acceptance remains separately required.

This is a required implementation contract, not an assertion such an engine API
exists. Master review must identify/provide a supported cross-edition primitive
or explicitly change the requirement/platform policy. No such change is assumed.
The worker does not ship a weaker producer or call the issue complete while that
decision is pending. Remaining feature implementation and acceptance are all open.

## Handoff and gates

Focused fixture/syntax results, argv, exits and log hashes live in the private
`.build-cache/issue24/handoff.json`. The tracked workflow helper freezes the
committed source/base, runtimes and full proposed gate argv. Full npm/source and
native jobs require manager admission; a freeze is not a grant. Native tests must
be run in a fresh manager-provisioned dependency environment, without overwriting
other workers' caches. No dependency cache copy, compile or server is authorized
by this document. No geometry changed. Guide render/PDF/archive/publication remain
paused; the authored illustrated survey page clarifies existing manual clearing.
