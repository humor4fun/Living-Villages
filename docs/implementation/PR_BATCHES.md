# Worker PRs and source batches

The master keeps independent issue workers supplied and manages review, code validation, merging and releases. Coding happens in separate Codex worktree chats. Conflict review and test management remain roles under the master thread.

| Role | Responsibility |
| --- | --- |
| Issue worker | One issue/PR, current-main rebase, own code tests, honest authored documentation, fixes and branch/worktree cleanup |
| Conflict manager | Exact source/base checks, pairwise and cumulative merge checks, semantic dependencies and worker-directed conflict reports |
| Build manager | One integration slot, compatible batches of at most ten PRs, immutable code-test evidence and merge eligibility |
| Master | Capacity and priorities, worker communication, integration, deferred artifact ledger and GitHub Releases |

## Current artifact pause

The user has paused guide rendering, PDF creation, release packaging and publication. These are not per-feature worktree or merge gates. Continue implementing features, updating authored illustrated guide sources, testing code, reviewing PRs and closing implemented issues after verified merge. Record artifact validation as deferred; a canceled or skipped command is not a pass.

Group future guide/release artifacts after 25 additional implemented issues close, at most once per hour, or when the user requests a build. The master records the closure baseline, merged source commits and pending visual/release checks. Elapsed time alone does not trigger an hourly build. Until the milestone, do not run guide/PDF or add-on/installer packaging merely to make a feature PR ready.

## Worker lifecycle

1. Claim an issue, create its isolated worktree and fetch/rebase current origin/main before starting. Preserve its acceptance criteria and dependencies.
2. Implement only that issue and update authored player instructions. Pass the applicable code suite before declaring the PR ready: npm test, explicit source-only repository checks, affected source catalog generation, and native compile/unit/server tests. Fresh rendered guide/PDF/archive output is deferred during the pause. Record exact source/base/dependency heads, commands, exits and log hashes. Native test admission follows the manager's host resource budget.
3. Commit and push coherent source work; identify the issue, owner, dependencies and passing evidence in the PR. A source-complete draft may enter the batch queue once its own applicable code gates pass and the managers accept compatibility. It must be ready for review before merge.
4. Fix the owned PR when either manager reports a conflict or failed code test. Failed fixes take priority over new issues. Do not alter another worker's branch. New source invalidates evidence for the changed candidate.
5. After actual merge confirmation, record implementation/test evidence and deferred artifact work in the issue. An implemented issue may close without waiting for publication. Clean the owned branch and archive the managed worktree, then rebase the newly advanced main before accepting another issue.

Workers do not compete to commit whole-book generated outputs or change shared release versions. Required source catalog facts still accompany geometry changes. Preserve native items, stable UUIDs, old layouts and recovery journals. Never describe proposed services as implemented. Documentation-only changes use appropriate manual/source checks; do not label old code-suite results as runs on a new commit.

## One integration slot

When idle, select up to ten compatible PRs. Smaller batches are valid. Include dependencies in a valid order within the batch or wait for them to merge. When occupied, queue further PRs. Corrected failed candidates take priority.

Bind current main/base, ordered PR numbers and exact heads, cumulative compatibility, final integration commit/tree, commands and platform scope. Check individual, pairwise and cumulative merges in isolated Git state. Do not modify worker checkouts or the master's main checkout to construct a candidate.

Prepare required source catalog facts and commit them before sealing. During the artifact pause, do not regenerate the whole guide, bump release versions for each source batch, or package distributable archives. Run required code tests on the exact sealed source. If generation or a correction changes tracked files, reseal and retest rather than approving a different tree.

For active development, run the affected tests on one OS. A test-only change runs the changed file. Apply source-only checks to affected authored content and targeted compile, unit or native server checks to relevant Java changes. Record exact scope, include cross-edition cases where needed, and stop on the first failure. Source-only mode must preserve runtime syntax/imports, catalog/generator, manifest/version/UUID and reference checks; only deferred guide/PDF artifact freshness is omitted. Default full checks retain release freshness enforcement for the eventual artifact batch. Native check/test tasks should avoid assemble/JAR/installer tasks during the pause.

Choose and report platform scope explicitly. Local Linux success does not establish hosted, macOS, graphical Minecraft, Android or Xbox acceptance. Billing locks, unavailable runners, canceled jobs and missing results are not passes. Required GitHub contexts still apply; never disable protection to bypass them.

On failure, identify the command/test and responsible PR from evidence. Send its owner the exact source, log, reproduction and attribution confidence. If uncertain, ask the relevant workers to investigate. Mark fixes as top priority and stop dependent merges. Preserve failed and superseded evidence.

## Merge and issue closure

Approve only successful exact source candidates after conflict review. Re-query main and every PR head immediately before integration. Changed source/base or a different resulting tree requires renewed validation. Main must ultimately contain the tested source tree and required catalog facts.

Use an integration PR or another controlled merge method preserving the approved tree. Record actual resulting main commit/tree and each PR's confirmed state. Do not imply intermediate commits received independent combined validation. Close implemented issues with merge/test links and an explicit deferred-artifact note; unmet runtime acceptance still keeps an issue open.

## Deferred artifact milestone

At the cadence milestone or a direct build request, choose one release version for accumulated source, regenerate the complete guide/artwork/HTML/Letter PDF and required catalogs, manually inspect changed instructions and rendered layouts, and commit final tracked outputs/version preparation before sealing the release candidate. Run default full freshness checks and required code/platform gates, package that exact source, and record hashes/provenance.

Publish verified guide and add-on updates through GitHub Releases. A guide mirror must use those same verified bytes. Record which previously closed implementation issues the release covers and reset the cadence baseline only after successful publication. Deferred visual, packaging and platform checks remain visibly pending until actually performed.

### Native test world isolation

Run each own-source and exact combined code gate in an independent fresh private
GameTest world. Preserve an existing test world and raw evidence before preparing
the next one; never delete a player world or reuse its contents as a clean fixture.
The full suite deliberately creates settlements, forced chunks, terrain and native
custody history. Reusing the entire suite world is a separate exploratory stress
run, not the standard code-gate setup. Preserve and report those failures separately.
All authored native restart, prefix, item-custody and saved-world recovery cases
remain mandatory in each full gate; fresh suite isolation never permits filtering
or replacing them, and does not establish graphical/client/device acceptance.
