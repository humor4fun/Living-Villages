# Implementation queue

This is the implementation plan for the requested settlement economy, all 89 building families, 41 resident professions, four special roles, Java/Bedrock parity, and guidebook comments 1–64. These are plans, not implemented features. The starting release is Bedrock v0.29.0 / Java v0.1.0-preview.2 (commit `65a95f4`).

The [master GitHub issue](https://github.com/humor4fun/Living-Villages/issues/1) links the working queue. The JSON files retain the initial scope and acceptance criteria so the plans can be reviewed with the source. `issues.json` maps stable plan keys to published issue numbers; issue state and labels are authoritative for current work.

## Delivery order

1. Create and review the complete issue inventory, including every building, profession, special role and browser comment.
2. Remove building progression locks in both editions. Establish the informational supply tree and recoverable service transactions before services that depend on them. The tree shows present buildings and profession counts; it does not claim an unimplemented service works or lock construction.
3. Deliver a small food-chain slice: staffed farmer → real wheat store → staffed bakery → real bread store. Reuse the same transaction and shortage reporting design for subsequent services.
4. Extend chains through forestry/materials, tools/textiles, food/medicine, logistics/animals, public services, defense/refuges and landmark visitor demand. Each building and profession has its own issue and completion evidence.
5. Complete the remaining systems and native Java parity. Guide editorial work may proceed independently; instructions for new behavior land with that behavior.

The order is dependency-driven, not an in-game progression gate. Construction may still require a safe plot and supplied materials. Professions may still require training, tools, staff and intact equipment.

## Worker protocol

- The coordinator selects an open `lv:ready` issue whose dependencies are complete and claims it with `lv:in-progress`. Record the owning worker and branch in the issue before implementation. Do not let two workers claim the same issue.
- Each worker uses an isolated branch/worktree and owns one issue at a time. Read `AGENTS.md`, the issue, current code and dependent issue evidence before changing behavior. Do not commit another worker's changes.
- A worker may audit or prepare an independent guide task while a runtime feature is under review. Integration and releases remain serial: one coherent feature/fix per commit and release step.
- Keep the issue plan concrete as implementation discoveries change it. Record actual inputs/outputs, tools, staffing, failure states, persistence and edition support. Mark blockers explicitly; do not silently reduce scope.
- Submit evidence to the coordinator. The coordinator reviews the diff, merges only the complete coherent change, pushes it, deploys its applicable artifacts and closes the issue only after its acceptance criteria pass. Then promote newly unblocked issues to `lv:ready`.
- No unattended worker daemon or recurring automation is installed by this plan. Workers pull from this queue during the authorized development sessions.

The ready queue can be inspected with `gh issue list --repo humor4fun/Living-Villages --label lv:ready`. Read the full issue with `gh issue view <number> --repo humor4fun/Living-Villages`. The coordinator verifies dependencies against current issue state before claiming; labels are a useful queue view, not a substitute for reading the plan. Claiming means updating the issue with the worker/branch, removing `lv:ready`, and adding `lv:in-progress` before editing source.

## Shared acceptance gate

Every runtime issue requires equivalent player behavior in Bedrock and Java, with native implementations where APIs differ. Preserve stable pack UUIDs, existing profession appearance IDs, legacy layouts, saved settlements, inventories and pending recovery journals. Source blueprints/catalog facts may be shared; native state and inventory APIs still require native tests.

Services consume real supplied inputs and require present staff, appropriate tools and intact equipment. They must pause visibly on missing supplies, missing staff, full storage, unloaded terrain or unsafe work. Preserve player edits and native item metadata. Player access to stores stays unrestricted, without theft penalties. The current basic clinic treatment remains free. Advanced roles need real training/equipment. Landmark demand must produce concrete visitors, contracts or work orders rather than fictional passive production.

Before a code commit, run `npm test` and `npm run check`; run `npm run catalog` after structure geometry changes, `npm run guidebook` for player-visible changes, and `npm run package` when pack contents or versions change. Java changes also require native build/unit/GameTest checks and packaging when applicable. Review player instructions and rendered guide/PDF pages. Publish the coherent commit and applicable release/guide artifacts, then link the exact commit, tests and deployment evidence in the issue.

Mock tests, native headless server GameTests, browser/PDF checks and physical device acceptance are separate evidence. Minecraft graphical play, Android and Xbox acceptance remain pending until actually observed. GitHub Actions was blocked before job startup by an account billing lock at plan creation; local verification is available, but cannot establish a hosted CI pass.

## Plan conventions

- `key` is stable (`profession:baker`, `building:bakery`, `foundation:supply-tree`, etc.).
- `dependsOn` contains other plan keys. Published issue bodies resolve these to GitHub links.
- `inputs`/`outputs` describe proposed services, not a promise of free trade-generated items. Implementation must resolve any still-unspecified recipe or service limit in the issue before code is reviewed.
- `comments` refers to the user's numbered browser annotations. The publishing check requires complete coverage of 1–64 and complete canonical building/profession coverage.
- A separate profession issue owns reusable worker behavior. A building issue owns that site's interaction, equipment, supply integration and player experience. Closing one does not automatically close the other.

Conservative initial design choices: quarry drill bits stop at six upgrades (0.5 seconds per block); moat payments/refunds need an explicit bucket custody journal before implementation. These choices can be revised in their issues with evidence, without creating an approval stop.
