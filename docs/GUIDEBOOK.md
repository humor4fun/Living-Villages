# Maintaining the visual field guide

The user requires every new add-on feature and content addition to be documented in the guidebook materials. This applies to new buildings/layouts, professions/entities, blocks/recipes and mechanics, as well as changes that make existing instructions inaccurate.

The canonical web edition is [guidebook/index.html](../guidebook/index.html). Its matching [PDF](../guidebook/Living-Villages-Field-Guide.pdf) is intentional source-controlled documentation. The layouts use exact 8.5 x 11 inch sheets, `@page` Letter dimensions, controlled page breaks and print-safe margins. The book uses textured 3D renders: actual building cells and block states, custom cuboids/UVs, native entity meshes/idle poses, and pinned Minecraft textures. These are orthographic studio renders, not Minecraft screenshots. Hardcoded vanilla fixtures use reconstructed shape profiles. See [rendering inputs and limits](RENDERING.md).

The book is a field guide rather than an exhaustive visual catalog. Use two large, biome-labeled structure showcases per page, show one representative example per family, and explain placement, usefulness, supported jobs and meaningful rules. Players choose variations in the builder menu. Keep the full layout inventory in the generated manifest and the technical [catalog](CATALOG.md); every variation does not need a picture in the book. Use only one page of room renders (four examples), then describe the remaining rooms in a compact text directory. Do not expand room pictures beyond that page.

Profession profiles explain what each worker does, the goods supplied through trades, purchases, supporting buildings and workstations or machines. Describe implemented behavior accurately: a workstation is not automatically an ingredient-processing machine, and trade stock is not chest output. Explain the separate abstract village production ledger and preserve existing vanilla trade history distinctions.

## Update workflow

1. Update player-facing mechanic instructions in `guidebook/content.mjs`, structure/profession explanations in `guidebook/reference.mjs`, and templates in `tools/guidebook/generate.mjs` when behavior changes. New non-landmark families need purpose/rule notes; new professions need task/machine notes. Keep prototype limits and unimplemented services explicit.
2. Register new gameplay modules and public entities/blocks/recipes in `guidebook/coverage.mjs`. Every public entity needs referenced artwork; internal invisible helpers may be explicitly marked without an illustration.
3. Run `npm run guidebook`. It exports current facts/models, renders changed artwork, generates every page and prints the same HTML through Chromium. Structure families, professions, supporting workplaces across all layouts and room functions are enumerated from pack data. The manifest retains every active layout, while structure profiles show one example per family.
4. Inspect the page images and the final PDF. `npm run guidebook:verify` waits for every image to decode, then checks every sheet in print and at browser widths of 1100, 768 and 600 pixels. It checks Letter size, missing images, overflow and footer clearance, tests web search and enlarged render inspection, exports the PDF, and verifies every PDF MediaBox, extracted text and folio. It writes `guidebook/print-proof.json` and a delivery copy under ignored `output/pdf/`. `node tools/guidebook/print.mjs --layout-only` runs the image/layout audits without replacing the PDF or its proof.
5. Run `npm test` and `npm run check`, then commit and push the coherent feature, including updated guidebook materials. Pack changes invalidate the guide source fingerprint, even if building geometry did not change.

`npm run check` also validates all module/content registrations, every family profile and representative example, the complete machine-readable layout inventory, profession task/equipment explanations, room entries, construction-image input/output hashes, generated HTML/manifest freshness and the matching verified PDF hash. These checks detect omissions and stale artifacts; they do not replace reviewing prose for a semantic behavior change. Do not update fingerprints by hand to bypass the workflow.

## Tools and preview

The portable Ubuntu toolchain pins Node and Python in `tools/guidebook/node-version` and `python-version`. Install those versions, Python's `venv` support and the GitHub CLI (`gh`, needed for asset downloads and included on hosted Ubuntu runners), then run:

```sh
node tools/guidebook/setup.mjs --with-deps
npm run guidebook
node tools/guidebook/artifact.mjs
```

Setup creates an ignored `.build-cache/guidebook/venv`, installs the exact Python versions and SHA-256 hashes in `requirements.lock`, runs `npm ci` against the separate guide `package-lock.json`, and installs the matching Playwright Chromium. The explicit `--with-deps` option installs Chromium's Ubuntu system libraries and may use sudo; omit it if these libraries are already installed. Select another bootstrap interpreter with `--python=/path/to/python`. Ordinary builds do not install packages or run sudo.

The pinned stack is Node 22.23.3, Python 3.12.16 and Playwright 1.62.1 with Chromium revision 1234 (151.0.7922.34). `node tools/guidebook/environment.mjs` reports the actual versions used. Python packages include Pillow 13.0.0, NumPy 2.3.5, pypdf 6.21.4 and pdfplumber 0.11.9; their transitive dependencies are locked too. To intentionally update dependencies, test the chosen versions, update the pins and run `python3 tools/guidebook/lock-requirements.py` to refresh PyPI hashes. Never regenerate locks during CI. Dependency locks participate in render fingerprints, so changing them requires fresh artwork and guide verification. Font files and licenses are source-controlled under `guidebook/assets`; their bytes participate in guide freshness and artifact checksums.

`npm run guidebook` remains the canonical asset verification, model export, textured rendering, HTML generation, browser/PDF verification and coverage/freshness pipeline. It uses the portable environment when installed. Existing local fallbacks still work without setup; explicit `GUIDEBOOK_PYTHON`, `GUIDEBOOK_PLAYWRIGHT` and `GUIDEBOOK_CHROMIUM` overrides take precedence. The optional bundled runtime is a local fallback, never a CI requirement.

Pinned official Bedrock textures/models are verified by both Git blob SHA-1 and SHA-256 before use. They remain outside the repository and import archive. Set `GUIDEBOOK_ASSET_CACHE` to choose their cache; its legacy default remains `/tmp/living-villages-bedrock-assets/<pinned commit>`. `GUIDEBOOK_WORK_DIR` selects the model/facts directory and `GUIDEBOOK_PRINT_TMP` selects PDF parts and QA output; the portable build defaults both to the worktree's `.build-cache/guidebook/work`. Use disk-backed scratch directories when `/tmp` is RAM-backed or constrained. Independent workers must use distinct scratch directories and avoid regenerating shared canonical outputs concurrently. Each build starts with a fresh QA directory. Subsequent builds can reuse verified source assets and artwork; cache hits never replace hash or freshness checks.

For an isolated layout-only check after HTML generation, run `GUIDEBOOK_PRINT_TMP=/path/to/qa-work npm run guidebook:verify -- --layout-only`. The verifier decodes all artwork before checking every page in print and screen widths 1100, 768 and 600. Inspect `qa/layout.json`, `qa/screen-layout.json` and the screenshots. A failed print/layout/image check stops the build. Fix its authored content, geometry or CSS and regenerate; do not edit a proof or fingerprint to make it pass. Final PDFs remain in `guidebook/` and ignored `output/pdf/`.

Run `npm run guidebook:preview` and open `http://127.0.0.1:8765/index.html`. Search and chapter jumps do not hide book pages from print. The Print PDF control opens the prebuilt PDF, which avoids loading the entire illustrated book into a browser print preview. Native HTML print styles remain available through the browser. Readers can choose native page ranges or use the already verified PDF. The PDF is generated from the HTML rather than maintained as a second layout. The large book is printed in bounded page ranges and joined with internal links restored against the full page map. Duplicate font and image objects are removed after the page views are joined. Searchable text and vector artwork are retained; printed construction illustrations are limited to 600 pixels and encoded at high JPEG quality to keep the download portable. Full-resolution PNG illustrations remain in the web edition.

## GitHub Actions and release artifacts

The [Illustrated guide workflow](../.github/workflows/guidebook.yml) exposes `workflow_call` and manual `workflow_dispatch` entrypoints. Its optional `ref` input accepts the source SHA already resolved and validated by the caller. Push/PR execution belongs to the companion edition-verification workflow from #176: that workflow must call the guide once and reuse the successful same-run artifact for Bedrock freshness checks and release assembly. Keep standalone push/PR triggers out of the guide producer so verification does not render the same commit twice. Provenance uses the checked-out Git commit, including manual tag builds. The job has read-only repository permissions. It needs no personal login, Sites credential or publishing secret; GitHub's read-only job token is used only to fetch public pinned source assets.

The job caches npm/pip downloads by dependency locks and public official assets by the complete asset lock hash. It does not cache the virtual environment, browser binaries, generated PDFs or proof files. `npm ci`, hash-checked Python installation, asset verification and normal freshness checks run even after cache restoration. Official assets are fetched and verified with `GH_TOKEN` before renderer fixture tests import their metadata, repairing cold or corrupt caches. The canonical build verifies them again. Run `node --test tests/guidebook-ci.test.js` for the offline cold/corrupt-cache, workflow-order and artifact regression checks.

After all checks pass, `artifact.mjs` stages `dist/guidebook/` and Actions uploads it as **living-villages-guide**. Its layout is:

- `guidebook/`: HTML, all root CSS/JavaScript, assets and licenses, searchable linked Letter PDF, manifest, print proof and renderer provenance.
- `qa/`: decoded-artwork print and responsive layout reports plus captured page images.
- `build-environment.json`: actual Node, Python package, Playwright and Chromium versions.
- `artifact-manifest.json`: checked-out source commit, package version, guide source digest and SHA-256 for every staged file.

Authoring modules, `.openai` metadata, external raw source caches and credentials are excluded. The release workflow can download this successful same-run artifact, validate its commit/version/proof and publish the PDF and offline web bundle to GitHub Releases. A failed build uploads only **living-villages-guide-failure** diagnostics, when present; it never uploads an incomplete successful guide or publishes a Site. Reproduce a runner failure with the pinned setup and environment overrides above. Runner billing/capacity failures before job startup provide no build evidence and must be reported separately from local verification.

## Hosting

`guidebook/.openai/hosting.json` records the private Sites project identity without credentials. Prepare a separate temporary Site checkout, copy the web assets and PDF into its `dist/`, and use the Sites source/deployment workflow. Never change the Living-Villages GitHub origin or put Site write credentials in files, command arguments or commits. Preserve the existing audience when updating.

Native Minecraft, Android and Xbox acceptance is separate from guidebook/browser/PDF validation. Publishing the guide does not establish Marketplace approval or native gameplay acceptance.

Version 0.27 includes a rendered infrastructure progression page, compact worker-built lightposts and the updated Road Builder supply profile. Basic safety torches and resource-backed improvements are described separately.

Version 0.28 adds two edition setup pages, native ingredient artwork in recipes, footprint/floor/room facts in the building atlas, field/defense/shop worker badges, a two-page alphabetical index and nested PDF bookmarks. All main gameplay chapters are labeled Bedrock; the Java preview pages and its included setup notes describe the supported subset explicitly. A former eight-layout bedroom gallery was removed so the room directory has exactly one rendering page. Java runtime/setup source fingerprints participate in guide freshness. Successful renders checkpoint their cache records so interrupted builds can resume without rerendering completed images with unchanged inputs.

## Setup and lookup appendices

Keep edition selection, full Bedrock/Java installation tutorials and command references after the main chapters, atlas and room directory. `guidebook/java.mjs` owns these player instructions and derives the pinned Java versions from `java/gradle.properties`. A reader must be able to finish installation without opening a repository Markdown document. Optional official download links supplement the tutorial.

Document each edition’s actual commands separately. `tools/guidebook/commands.mjs` compares the reference with native Java command registrations and the Bedrock script-event controls; new commands must update the player reference. The building, profession/special-role and new-block indexes use generated page maps and stable anchors. Their entries are recorded in `manifest.lookups`, used to restore PDF links and create nested appendix bookmarks. Keep special-role lookup separate from ordinary profession assignment.

`guidebook/appendices.css` styles the setup tutorials and command cards without changing the cover or main chapter layouts. Review these pages at the supported web widths as well as in the Letter PDF; fitting a printed page alone does not establish that a scaled browser page is clear of its footer.

The Mac tutorial distinguishes the Launcher’s game runtime from system Java needed to open Fabric’s installer JAR. Keep this release pinned to Minecraft 1.21.1 / Java 21, with macOS `.pkg` architecture choices (`aarch64` for Apple Silicon, `x64` for Intel). See the official [Fabric macOS installer instructions](https://docs.fabricmc.net/players/installing-fabric/macos). Optional Bedrock `/scriptevent` examples must include the required message, and explain cheats and Game Directors command permission; see the official [script-event grammar](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/commandsreference/examples/commands/scriptevent?view=minecraft-bedrock-stable).
