# Worker PRs and build batches

The master keeps independent issue workers supplied and manages review, builds, merging and releases. Coding happens in separate Codex worktree chats. Conflict review and build management remain roles under the master thread.

| Role | Responsibility |
| --- | --- |
| Issue worker | One issue/PR, current-main rebase, focused validation, honest documentation, fixes, branch/worktree cleanup |
| Conflict manager | Exact-head/base checks, pairwise and cumulative merge checks, semantic dependencies, worker-directed conflict reports |
| Build manager | One build slot, queue, compatible batches of at most ten PRs, immutable evidence, failure attribution and merge eligibility |
| Master | Capacity and priorities, worker communication, final integration coordination and GitHub Releases |

## Worker lifecycle

1. Claim an issue, create its isolated worktree and fetch/rebase current `origin/main` before starting. Preserve the issue's acceptance criteria and dependencies.
2. Implement only that issue. Run the applicable worktree suite and review player instructions before declaring the PR ready: npm tests/checks, affected guide/catalog generation and native checks. Record the exact source head, prerequisite heads, commands/results and generated-output hashes. Heavy rendering/native tests require a scheduled slot. Commit/push coherent source work and identify its issue, owner, dependencies and evidence. Existing drafts remain unready until this preflight passes; combined checks are an additional batch gate.
3. Declare when code is ready for batching. A draft can enter testing when its owner declares source complete with passing worktree preflight and both managers accept its dependencies/conflict state; it must be ready for review before merge.
4. Fix the owned PR when either manager reports a conflict or failed test. Failed-build fixes go ahead of new issues. Do not alter another worker's branch. Push the correction and supply its new head SHA; previous build evidence is now stale.
5. Wait for merge confirmation, then clean the owned branch and archive the managed worktree. Rebase on the newly advanced main before the next assigned issue.

Workers update authored guide content and may regenerate their local book for worktree preflight, but they do not compete to commit whole-book outputs or change shared release versions. Local generated artifacts can remain preflight evidence outside the source PR; the build manager must reproduce and commit the combined outputs before sealing. The integration preparation owns the final combined generated outputs and version. Geometry-specific source facts must be declared for catalog regeneration before validation. Do not omit player documentation or pass off a proposed service as implemented.

## One build slot

When idle, the managers choose up to ten compatible PRs. A smaller batch is valid; never include a conflicting or unsatisfied dependent PR merely to fill capacity. Include dependencies in a valid order within the same batch or wait for them to merge. When busy, queue additional PRs. A corrected failed candidate takes priority when the slot becomes available.

The candidate record binds the current main/base commit, ordered PR numbers and exact heads, cumulative merge results, final integration commit/tree, tool versions, required commands and platform scope. Perform the individual, pairwise and complete cumulative conflict checks in isolated scratch Git state. Do not modify workers' checkouts or the master's main checkout to manufacture a candidate.

Prepare shared versions and generated catalog/guide outputs once, then commit that preparation into the candidate before sealing it. Run all required tests/builds against that exact sealed source. If generation changes tracked files after sealing, repair and reseal the candidate before validation; do not approve a tree that was never tested. Hash logs, exit results, reports and packaged assets, recording timestamps and the candidate identity.

The baseline includes `npm test` and `npm run check`; affected changes also need catalog generation, the full guide/PDF audits, add-on packaging and native Java build/unit/server GameTests. Choose platform scope explicitly. Local Linux success cannot establish hosted, macOS, graphical Minecraft, Android or Xbox acceptance. Billing locks, unavailable runners, skipped/cancelled jobs and missing results are failures or blockers, never passes. Required GitHub contexts must still pass; no manager may disable protection to bypass them.

On failure, identify the failed command/test and responsible PR from evidence. Send its owner the exact head, relevant log, reproduction and attribution confidence. If responsibility is uncertain, ask the relevant workers to investigate rather than guessing. Mark the fix as top priority and stop dependent merges. Any new head requires fresh selection and evidence.

## Merge and release

The build manager approves only successful exact candidates after conflict review. Re-query main and every PR head immediately before integration. A changed base/head or different resulting tree requires a new candidate and validation. Main must ultimately contain the tested generated tree; merging only the source PRs and forgetting the generated preparation is not sufficient.

Record the real resulting main commit/tree and each PR's confirmed state. An integration PR or another controlled merge method may be used, provided it preserves the approved tree and does not imply untested intermediate states were independently verified. Keep failed and superseded evidence for diagnosis.

Publish only the verified version through GitHub Releases, with provenance, hashes and truthful platform evidence. A guide mirror uses those same verified guide bytes. Closing an issue and worker cleanup require actual merge/release evidence, not merely an open PR or an attempted build.
