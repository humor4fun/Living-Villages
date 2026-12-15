# Maintaining the visual field guide

The user requires every new add-on feature and content addition to be documented in the guidebook materials. This applies to new buildings/layouts, professions/entities, blocks/recipes and mechanics, as well as changes that make existing instructions inaccurate.

The canonical web edition is [guidebook/index.html](../guidebook/index.html). Its matching [PDF](../guidebook/Living-Villages-Field-Guide.pdf) is intentional source-controlled documentation. The layouts use exact 8.5 x 11 inch sheets, `@page` Letter dimensions, controlled page breaks and print-safe margins. The book uses textured 3D renders: actual building cells and block states, custom cuboids/UVs, native entity meshes/idle poses, and pinned Minecraft textures. These are orthographic studio renders, not Minecraft screenshots. Hardcoded vanilla fixtures use reconstructed shape profiles. See [rendering inputs and limits](RENDERING.md).

The book is a field guide rather than an exhaustive visual catalog. Use two large, biome-labeled structure showcases per page, show one representative example per family, and explain placement, usefulness, supported jobs and meaningful rules. Players choose variations in the builder menu. Keep the full layout inventory in the generated manifest and the technical [catalog](CATALOG.md); every variation does not need a picture in the book. Use only one page of room renders (four examples), then describe the remaining rooms in a compact text directory. Do not expand room pictures beyond that page.

Profession profiles explain what each worker does, the goods supplied through trades, purchases, supporting buildings and workstations or machines. Describe implemented behavior accurately: a workstation is not automatically an ingredient-processing machine, and trade stock is not chest output. Explain the separate abstract village production ledger and preserve existing vanilla trade history distinctions.

## Update workflow

1. Update player-facing mechanic instructions in `guidebook/content.mjs`, structure/profession explanations in `guidebook/reference.mjs`, and templates in `tools/guidebook/generate.mjs` when behavior changes. New non-landmark families need purpose/rule notes; new professions need task/machine notes. Keep prototype limits and unimplemented services explicit.
2. Register new gameplay modules and public entities/blocks/recipes in `guidebook/coverage.mjs`. Every public entity needs referenced artwork; internal invisible helpers may be explicitly marked without an illustration.
3. Run `npm run guidebook`. It exports current facts/models, renders changed artwork, generates every page and prints the same HTML through Chromium. Structure families, professions, supporting workplaces across all layouts and room functions are enumerated from pack data. The manifest retains every active layout, while structure profiles show one example per family.
4. Inspect the page images and the final PDF. `npm run guidebook:verify` checks every HTML sheet for Letter size, missing images and overflow, tests web search and enlarged render inspection, exports the PDF, and verifies every PDF MediaBox, extracted text and folio. It writes `guidebook/print-proof.json` and a delivery copy under ignored `output/pdf/`.
5. Run `npm test` and `npm run check`, then commit and push the coherent feature, including updated guidebook materials. Pack changes invalidate the guide source fingerprint, even if building geometry did not change.

`npm run check` also validates all module/content registrations, every family profile and representative example, the complete machine-readable layout inventory, profession task/equipment explanations, room entries, construction-image input/output hashes, generated HTML/manifest freshness and the matching verified PDF hash. These checks detect omissions and stale artifacts; they do not replace reviewing prose for a semantic behavior change. Do not update fingerprints by hand to bypass the workflow.

## Tools and preview

Generation needs Node.js, Python with Pillow and NumPy, and Chromium through Playwright. Run `npm run guidebook:assets` once to populate an external cache with the pinned official Bedrock assets. Raw Minecraft textures/models stay out of the repository and import archive. Subsequent cached builds work offline. PDF inspection needs Python `pypdf` and `pdfplumber`. The scripts can use the bundled Codex runtime, or installed dependencies. Override `GUIDEBOOK_PLAYWRIGHT`, `GUIDEBOOK_CHROMIUM` and `GUIDEBOOK_PYTHON` for another installation. Fonts are included under their license; the site has no CDN or font-network dependency.

Run `npm run guidebook:preview` and open `http://127.0.0.1:8765/index.html`. Search and chapter jumps do not hide book pages from print. The Print PDF control opens the prebuilt PDF, which avoids loading the entire illustrated book into a browser print preview. Native HTML print styles remain available through the browser. Readers can choose native page ranges or use the already verified PDF. The PDF is generated from the HTML rather than maintained as a second layout. The large book is printed in bounded page ranges and joined with internal links restored against the full page map. Duplicate font and image objects are removed after the page views are joined. Searchable text and vector artwork are retained; printed construction illustrations are limited to 600 pixels and encoded at high JPEG quality to keep the download portable. Full-resolution PNG illustrations remain in the web edition.

## Hosting

`guidebook/.openai/hosting.json` records the private Sites project identity without credentials. Prepare a separate temporary Site checkout, copy the web assets and PDF into its `dist/`, and use the Sites source/deployment workflow. Never change the MyWorld GitHub origin or put Site write credentials in files, command arguments or commits. Preserve the existing audience when updating.

Native Minecraft, Android and Xbox acceptance is separate from guidebook/browser/PDF validation. Publishing the guide does not establish Marketplace approval or native gameplay acceptance.

Version 0.27 includes a rendered infrastructure progression page, compact worker-built lightposts and the updated Road Builder supply profile. Basic safety torches and resource-backed improvements are described separately.
