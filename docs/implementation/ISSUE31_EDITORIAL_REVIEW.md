# Issue 31 workshop-directory editorial review

This change updates authored guide source only. Guide rendering, browser layout measurements, actual image legibility, responsive interaction, printed pagination and PDF inspection remain **deferred** under the current artifact pause. No rendered output or device acceptance is claimed.

## Reading order and navigation

The existing interaction controls remain first. A dedicated two-page object directory follows them, before the first settlement tutorial and all linked object instructions. `toolkit` introduces the four quarry machinery parts; `useful-objects` separately introduces quality-of-life objects. These pages do not change profession/economic classifications or move the detailed machinery chapters into another system.

Each object has an anchored name and a link to its operating instructions. The block index now points to these introductions (all wood stumps share the Tree Stump overview); contents and jump destinations derive their page numbers from the new sequence. Explicit directory bookmark titles and the PDF topic-label definitions are updated for the future authorized export. The existing appendix, command, glossary, profession and building targets remain intact.

## Instructions checked against implemented source

| Guide item | Manual source review |
| --- | --- |
| Quarry machinery | `machinery.js` / `machinery-runtime.js` retain a framed controller, linked fuel/output stores, directional pumps and straight pipes. Summaries promise no turning, branching, free fuel or new machine service. The detailed setup pages are preserved. |
| Trader caption | `caravans-runtime.js` sets name tags to the company name plus the capitalized roster role: `Trader`. `data.mjs` already binds `charter_trader` to a neutral caravan Trader with pillager-company styling. The caption is **Trader (neutral caravan)**, not a new “Charter Trader” profession. No actor or model recipe changes. |
| Tree Stump caption | The forestry render is visibly labeled **Tree Stump**. Existing three-completed-break harvesting instructions and separate two-plank stump cut remain unchanged. Stumps are obtained by harvesting, not crafting a collectible stump. |
| Quality-of-life group | Light Pavers provide lighting; Gravestones support existing death recovery; standards are decorative; construction markers are temporary builder destinations. Directory links lead to existing instructions rather than inventing services or recipes for non-craftable objects. |
| Machinery recipes | Ingredient cells and output item/count are read from the four native recipe JSON definitions: controller **1**, frames **8**, straight pipes **16**, pump **1**. Blank cells and native ingredient artwork stay in the 3×3 grids. The two-frame-recipes/16-frame starter advice remains unchanged. |
| Other recipe results | The four-Stone-Brick plus one-Glowstone cross still makes **16 Light Pavers**. The existing gray-wool/stick recipe still makes two standards. Their output art grows without changing recipe data. |
| Existing interactions and recovery | Six-face paver placement and Java empty-offhand instructions, grave-owner/nameplate recovery, two-port pipe axes, player controls/glossary and biome-bound illustration badges are preserved. No runtime files, UUIDs, appearance IDs, save layouts or inventories change. |

## Authored layout contract and deferred inspection

Machinery result models move from the previous 64px rule to a dedicated 136px output column beside the unchanged 42px ingredient cells; paver and standard result art use 112px. The fixed-paper source budget leaves room for the native 134px-wide grid, arrow, model and gaps within a recipe card. Directory cards use two columns, with a maximum of three rows on the quality-of-life page. These are source/CSS constraints, not measured browser or PDF layout results.

Focused in-memory tests check reading order, group separation, labels, every link and block-index anchor, chapter/jump/bookmark metadata, actual native ingredient cells/counts and preservation of existing guide markers. They also verify canonical HTML, manifest, PDF and print-proof bytes are unchanged. Final full npm and source gates require a frozen source/tool/runtime manifest and a manager regular-slot grant; evidence is recorded through the tracked workflow helper.
