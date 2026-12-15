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

Implementation runs in separate Codex worktree chats, one issue and PR per worker. This master thread manages the queue, conflict review, one build slot, integration and releases. Read [the batch protocol](PR_BATCHES.md) before taking work.

- Fetch and rebase current main before each new issue. Workers own passing worktree test suites before PR readiness, authored guide instructions, their PR's conflicts/failures and post-merge branch/worktree cleanup.
- Report code readiness and exact head SHA. Declare dependencies; the managers may select them together in a valid compatible batch or hold the PR until prerequisites merge.
- The conflict manager reviews individual, pairwise and cumulative compatibility. The build manager selects up to ten compatible PRs when the slot is free, queues the rest, and binds evidence to the exact final candidate.
- Regenerate required source catalog facts before validating the combined candidate. Code tests gate merging; failed PR fixes take priority and invalidate previous head approval. Guide/PDF and release artifact generation are deferred under the user's current cadence.
- Merge only a successful approved source candidate and record actual main/PR state. Implemented and tested issues may close after verified merge, with deferred guide/release verification recorded. Publication is a separate batch milestone; do not hold all source work open awaiting an artifact build.
- Keep plans honest as discoveries change them. Do not silently drop scope or describe planned services as implemented. A worker starts its next assigned issue only after cleanup and another main rebase.

Inspect the queue with `gh issue list --repo humor4fun/Living-Villages --label lv:ready` and open PRs with `gh pr list --repo humor4fun/Living-Villages`. Issue state, exact PR heads and current build evidence are authoritative; labels alone are not proof of readiness or success.

## Shared acceptance gate

Every runtime issue requires equivalent player behavior in Bedrock and Java, with native implementations where APIs differ. Preserve stable pack UUIDs, existing profession appearance IDs, legacy layouts, saved settlements, inventories and pending recovery journals. Source blueprints/catalog facts may be shared; native state and inventory APIs still require native tests.

Services consume real supplied inputs and require present staff, appropriate tools and intact equipment. They must pause visibly on missing supplies, missing staff, full storage, unloaded terrain or unsafe work. Preserve player edits and native item metadata. Player access to stores stays unrestricted, without theft penalties. The current basic clinic treatment remains free. Advanced roles need real training/equipment. Landmark demand must produce concrete visitors, contracts or work orders rather than fictional passive production.

Before merging the exact combined source candidate, run `npm test` and explicit source-only repository checks; run `npm run catalog` for structure geometry changes. Java changes require native compile/unit/GameTest checks. Review authored player instructions and link the exact commit and code-test evidence in the issue. Keep stable versions/UUIDs and preserve generated catalog facts required by the code; defer rendered guide/PDF freshness and release archives rather than calling them passed.

The user has paused guide rendering, PDF creation, release packaging and publication. Group these after 25 additional implemented issues close, at most once per hour, or upon a direct build request. The master tracks the baseline and deferred commits. At the artifact milestone, choose the release version, regenerate and inspect the complete guide/PDF, run default full `npm run check`, package the verified source and publish through GitHub Releases. Elapsed time alone does not require a build. Source PRs and issue closure do not wait for this milestone.

Mock tests, native headless server GameTests, browser/PDF checks and physical device acceptance are separate evidence. Minecraft graphical play, Android and Xbox acceptance remain pending until actually observed. GitHub Actions was blocked before job startup by an account billing lock at plan creation; local verification is available, but cannot establish a hosted CI pass.

## Plan conventions

- `key` is stable (`profession:baker`, `building:bakery`, `foundation:supply-tree`, etc.).
- `dependsOn` contains other plan keys. Published issue bodies resolve these to GitHub links.
- `inputs`/`outputs` describe proposed services, not a promise of free trade-generated items. Implementation must resolve any still-unspecified recipe or service limit in the issue before code is reviewed.
- `comments` refers to the user's numbered browser annotations. The publishing check requires complete coverage of 1–64 and complete canonical building/profession coverage.
- A separate profession issue owns reusable worker behavior. A building issue owns that site's interaction, equipment, supply integration and player experience. Closing one does not automatically close the other.

Conservative initial design choices: quarry drill bits stop at six upgrades (0.5 seconds per block); moat payments/refunds need an explicit bucket custody journal before implementation. These choices can be revised in their issues with evidence, without creating an approval stop.
