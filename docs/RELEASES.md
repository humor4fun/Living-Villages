# Verified GitHub Releases

Normal GitHub verification runs source and native code checks without rendering the guide or producing release assets. Guide/PDF rendering, release packaging and publication are deferred to coordinator-authorized batches after 25 additional closed issues, at most once per hour. Artifact availability is not required for a source PR. Authored guide instructions remain part of source review.

The opt-in artifact path builds the Bedrock add-on, native Java mod/Mac kit and illustrated guide for GitHub Releases. The offline guide ZIP opens locally without a Sites account or hosting credentials. Do not dispatch this path while artifact work is paused.

The workflow is `.github/workflows/release.yml`. It accepts a pushed numeric version tag (`v0.30.0`, for example) or a manual dispatch naming an existing tag. All releases from this workflow are **prototype prereleases**. Creating a tag does not bypass the tests.

## Coordinator steps

1. Complete and review source PRs with full npm tests, `npm run check:source` and applicable native compile/unit/GameTests. Preserve authored guide source updates; defer rendered guide/PDF freshness and release outputs. The source-only check is supplied by #183 and does not waive code, catalog, manifest/version/UUID or save-contract checks.
2. Only at an authorized artifact milestone, after the batch/cadence gate, prepare the combined source and refreshed tracked guide once. Update `package.json`, both pack manifests/modules and dependency versions together; keep UUIDs stable. Update the native Java version when needed. Commit the combined versions/generated documentation, then choose the matching numeric `vX.Y.Z` tag on that commit. Use an annotated tag and do not move a published tag. Generated `dist/` archives are not committed.
3. Inspect the **Publish verified release** run. Publication waits for Bedrock tests/checks/package, native Java Linux **and macOS** builds/unit/server tests, and a freshly rendered and verified guide/PDF.
4. Inspect the seven release assets, source provenance and checksums after the publication job succeeds. Link that run and release as evidence in the completed feature issue.

For an existing tag, manual dispatch can be started from the Actions page or with:

```sh
gh workflow run release.yml --repo humor4fun/Living-Villages --ref main -f tag=v0.30.0
```

Replace the example with the actual committed package version. The workflow resolves the existing tag to a commit and validates the **tagged** `package.json`. It passes that exact commit to reusable edition verification, which calls the reusable guide workflow at the same commit, even when dispatch was started from `main`. A mismatch or missing tag fails before publication. Tags predating these build helpers cannot be rebuilt by this workflow; leave their existing manual releases alone.

## Build and artifact contract

`verify.yml` has a boolean `full_artifacts` input for reusable and manual calls, **defaulting to false**. Pushes, pull requests and default manual runs execute `npm test`, `npm run check:source`, release-tool fixtures and native `gradle check` (compilation, unit tests and GameTests). They do not build the guide, restore rendered output, run add-on packaging, capture release binaries or run Gradle `build`/assemble tasks. Diagnostic test reports may still be uploaded. A deliberately skipped optional guide does not skip source validation.

An explicit `full_artifacts: true` opt-in is reserved for a future authorized artifact batch. `release.yml` supplies this opt-in at the resolved tag commit. That mode requires the guide, full freshness checks, add-on packaging/capture and Linux/macOS Gradle builds/capture. A failed, skipped or canceled required guide cannot be treated as a successful full-artifact run; release preparation and publication still require successful complete verification. Source-only success cannot publish a release.

| Artifact | Producer | Required evidence |
| --- | --- | --- |
| `bedrock-import` | Reusable `verify.yml`, Ubuntu | `npm test`, `npm run check`, import packaging and release-tool fixtures pass |
| `java-ubuntu-latest` | Reusable `verify.yml`, Linux | Native Java build, unit tests and Minecraft server GameTests pass |
| `java-macos-latest` | Reusable `verify.yml`, macOS | Same native checks pass on macOS |
| `living-villages-guide` | Reusable `guidebook.yml`, Ubuntu | Canonical guide generation, image/coverage freshness, browser layout/search and Letter PDF verification pass |

Each successful artifact has `artifact-manifest.json` with the actual checked-out `commit`, package `version` and a `files` inventory containing relative `path`/`sha256` pairs. Bedrock/Java manifests also identify their kind and runner platform. Guide metadata includes its `sourceDigest`; its `guidebook/manifest.json`, `print-proof.json` and PDF must agree. All downloads come from the current workflow run. Failed native test reports can still be uploaded separately as `java-test-reports-*`; failed binaries are not release inputs.

Full-artifact verification builds the guide once, then gates the Bedrock job on its success. A fresh Bedrock checkout downloads that same-run guide artifact and runs `prepare.py restore-guide` before `npm test` and `npm run check`. Restoration verifies the checkout commit, package version, complete file inventory and PDF proof, replaces generated output (including obsolete illustrations), and requires artifact CSS/JavaScript to match source without changing those files. Python bytecode caches stay under `.build-cache`, outside the source directories fingerprinted by the guide; fixture packagers are imported from temporary fixture copies. The full freshness check still compares restored HTML, source fingerprints and illustration hashes against the checkout. Release assembly consumes the same guide artifact; it does not launch a second render. A missing, corrupt or wrong-commit guide blocks full-artifact packaging and publication. Default source runs defer these rendered-output checks explicitly.

Assembly checks the Bedrock archive against the exact source pack contents, including explicitly pinned existing pack/module UUIDs. Both Java JARs must have the selected mod/Minecraft version and an exported catalog from the same Bedrock package version. Their uncompressed bytecode/resources must match; outer ZIP timestamps do not affect that comparison. A native-host mismatch blocks release rather than selecting an unchecked platform build.

The publication job alone has `contents: write`. Other jobs and reusable workflows have read-only repository permissions. Checkouts do not retain Git credentials. No Sites token, third-party publication secret, billing operation or self-hosted runner is used.

## Public files

For package version `X.Y.Z` and Java version `J`, the complete public set is:

- `LivingVillages-X.Y.Z.mcaddon`
- `living-villages-java-J.jar` (the verified Linux JAR, with matching macOS content)
- `LivingVillages-Java-Mac-J.zip` (that JAR, installation helper, instructions and the same guide PDF)
- `Living-Villages-Field-Guide.pdf`
- `LivingVillages-Field-Guide-X.Y.Z.zip` (HTML, scripts, styles, artwork, PDF and source metadata)
- `release-provenance.json`
- `SHA256SUMS.txt`

The checksum file covers every other public file. Provenance records the source tag/commit, package/Java versions, guide source digest, successful artifact inventories and public asset hashes. QA screenshots and build-environment evidence remain available in the Actions guide artifact; local settings and source credentials are excluded from the offline player guide.

The Mac packager also supports explicit build inputs without changing tracked files:

```sh
python3 tools/java/package.py --jar /path/to/verified.jar --guide /path/to/verified.pdf --output-dir /path/to/new-output
```

Normal `npm run java:package` keeps its existing defaults.

## Retry and failure recovery

The publisher first creates an owned **draft**, uploads the full set and downloads each asset to verify its SHA-256. It checks the remote tag and draft ownership again before changing the draft to a public prerelease. An interrupted upload leaves a draft. Retry the same version; matching draft assets are retained and changed incomplete assets can be replaced before publication. Lookup paginates releases (including authenticated drafts) and assets; duplicate releases for one tag stop the retry for coordinator inspection.

A retry of a complete public release verifies its recorded checksums and source, then leaves all public files unchanged. It does not replace public assets with bytes from a later rebuild. A moved tag, source mismatch, corrupt published file, incomplete public release, unknown user asset or preexisting manual release stops automatic publication and preserves that release. The coordinator must inspect the conflict; the workflow does not silently adopt or delete user files.

A failed prerequisite job creates no public release. Check its logs and downloadable test/QA evidence, fix the source under the normal workflow and use a new version when the source changes. Do not force a published tag to point at repaired source. For a transient runner or upload failure without source changes, rerun the failed workflow jobs.

At initial rollout, observed hosted runs were blocked before startup by a GitHub account billing lock; a macOS capacity wait was also observed. These are external blockers, not test passes. The workflow makes no billing changes. Local fixtures and static workflow lint establish preparation logic; an actual successful hosted run is required before claiming hosted build/publication evidence. Headless server checks and guide/PDF validation remain separate from graphical Minecraft, Android and Xbox device playtests.

## Local tooling checks

Release preparation and publisher tests use small fixture artifacts and a fake GitHub client. They do not build Minecraft, render the full guide or contact GitHub:

```sh
python3 -m pip install -r tools/release/requirements-test.txt
PYTHONPYCACHEPREFIX="$PWD/.build-cache/release-python" python3 -m unittest discover -s tests/release -p 'test_*.py'
```

Use a virtual environment when the system Python is managed. The hosted verification job supplies its own Python environment. Fixtures cover version/source mismatch, missing/corrupt artifacts, Java host mismatch, guide proof failures, itemized output/checksums, interrupted drafts, tag movement, safe retries and preservation of user release assets. Parsed workflow tests inspect success dependencies, commit binding and job permissions.

Implementation reference: [reusable workflow rules](https://docs.github.com/en/actions/how-tos/reuse-automations/reuse-workflows), [GitHub release API](https://docs.github.com/en/rest/releases/releases), and [GitHub release asset API](https://docs.github.com/en/rest/releases/assets).
