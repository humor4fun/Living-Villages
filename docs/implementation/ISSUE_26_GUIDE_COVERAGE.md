# Issue26 authored guide coverage repair

This audit uses main `20c561dfdbf0009ce4caae8d74bcc00567d17c32` as the baseline.
It addresses the source gate's missing-module assertion without changing the
checker, production behavior, existing tests or rendered artifacts. New-head
source/npm/offline/native gates remain **NOT_RUN**. PR236 remains incomplete.

All nine added Bedrock script basenames map to the existing `defences` topic,
`#moats-and-gardens` and its `#moat-control-status` recovery/status paragraph:

| Source | Authored reader coverage and actual status |
| --- | --- |
| `moat-claims.js` | Versioned final basin cells, fixture exclusion, exact dry/water/lava prices; a claim/state snapshot is not paid ownership. |
| `moat-commission.js` | New jobs commission the claimed cells dry; older saved jobs keep their original fill policy/layout. |
| `moat-controls.js` | Plaque preview and real request controls; blocked/unloaded coordinates and current no-payment result. |
| `moat-requests.js` | Actual requester, building, staff and live endpoint consent checks; paid requests refuse before debit. |
| `moat-runtime.js` | Player-source script event, nonempty `list` message, all request/approval/forget actions and empty-message compatibility. |
| `moat-vessels.js` | Read-only vessel survey/private staging support; no item observations or JSON are refund authority. |
| `moat-native-custody.js` | Private original-native-item movement support; live movement is not a checked save barrier. |
| `moat-native-payments.js` | Private per-vessel package/receipt support; preserve originals and unknown/reserved records, no public paid backend enabled. |
| `moat-journal.js` | Protocol foundations requiring checked independent participants; controls do not resume paid Bedrock operations or invent legacy credit. |

The modified `main.js` and `domain.js` remain in their original `villages` support
mapping. The diff adds no Bedrock entity, block, item, recipe or resource-pack
entity/art definition. Existing entity/art, block and recipe mappings therefore
remain intact; no dummy content or null artwork entry is introduced. The retained
fortress views and request-boundary illustration are unchanged.

## Public command audit

The existing player implementation is inspected directly, rather than assuming
that the literal-only command enumerator sees every indirect handler.

* Bedrock's `living_villages:moat` handler requires an actual source player. The
  appendix now explicitly covers `list`, `preview N`, `dry N`, `water N`, `lava N`,
  `collector N X Y Z` and `clear N`, command permission, required nonempty message,
  completed-building indices, live consent and refusal before payment. Existing
  internal empty-message callers are retained. No console player is fabricated.
* Java registers `MoatControls.commands()` through `VillageCommands`. The appendix
  supplements the existing catalog with its actual candidate grammar: root list,
  building `dry`, `water`/`lava` with separate source/collector positions, and
  `refundstore` with a replacement position. Player/friendly-settlement context
  and unverified native status are explicit. No compilation or payment/refund
  acceptance is claimed by these source instructions.

The unchanged checker discovers direct Java literals in its two existing source
files and double-quoted Bedrock event guards. It does not enumerate this delegated
Java builder or the existing single-quoted Moat event guard. Their new supplemental
appendix instructions are therefore manually source-audited here; this commit
neither changes quote styles to manipulate discovery nor alters the baseline
command catalogs/checker/test assertions. This limitation is not a claim of full
command-discovery proof. Any checker extension needs its own reviewed source and
tests; nothing is bypassed or weakened in this guide repair.

The universal module coverage loop, entity/art/recipe checks, required-message
check and source-only mode are unchanged. The full source gate must validate
actual generated-in-memory guide coverage later; this source audit is not a run.

## Limits remain visible

Paid Bedrock filling is **unimplemented and refuses before debit**. Dry is a free
unpaid no-op, not an owned-fluid drain. Marker/readback/clone/private-custody helpers
are not checked source/world/collector/recipient publication, ABA protection or
flow containment. Preserve native original items, containers and unknown pending
records. Old automatic water has no invented paid refund credit. The Java paid
candidate still needs compilation, unit/server and recovery gates. Neither a
coverage mapping nor a private diagnostic completes both-edition issue26.


## Authored illustration binding follow-up

The complete main-to-issue guide delta adds exactly one asset:
`guidebook/assets/moat-request-boundary.svg`. Its existing bytes, caption and
no-payment meaning are preserved. It is now an explicit sixth `schematic` entry
in the closed `authoredIllustrations` registry; the five earlier entries and all
verifier logic remain unchanged. The sole real figure carries its matching
`data-diagram-key` and no biome badge. The existing `renderSourcePaths` consumes
that registry, so the same asset also joins source fingerprints without a new
renderer or generated output.

The authored fortress regression exercises the actual mechanics page and rejects
missing/foreign binding, a biome badge, an unknown SVG and a wrong file suffix.
It also preserves the current no-payment caption and source fingerprint path.
Existing test bodies/assertions remain intact. The full-delta audit caught the
older fortress instruction's `dry ditch` phrase; the truthful new-commission
sentence retains that description instead of weakening the old assertion.

The remaining unchanged source-only contract was read through its end: command
messages/catalogs, module/entity/recipe topics, anchors/lookups/contents, illustration
source/badge rules, comparison models, building/job/room/special-role directories
and cover/supply metadata. This repair changes no IDs, page order, lookups, source
model recipes, biome badges or catalog counts. The static review found no further
issue-added asset or affected lookup to register. This is a source audit, not
execution of those checks or a guarantee that all runtime gates pass. All new-head
tests/source/native gates remain **NOT_RUN**; rendered freshness remains paused.
