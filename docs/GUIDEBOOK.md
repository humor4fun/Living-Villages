# Maintaining the visual field guide

The user requires every new add-on feature and content addition to be documented in the guidebook materials. This applies to new buildings/layouts, professions/entities, blocks/recipes and mechanics, as well as changes that make existing instructions inaccurate.

The canonical web edition is [guidebook/index.html](../guidebook/index.html). Its matching [PDF](../guidebook/Living-Villages-Field-Guide.pdf) is intentional source-controlled documentation. The layouts use exact 8.5 x 11 inch sheets, `@page` Letter dimensions, controlled page breaks and print-safe margins. Generated building/room illustrations use actual construction cells; character art is original role illustration. Neither is a Minecraft screenshot.

## Update workflow

1. Update player-facing mechanic instructions in `guidebook/content.mjs` and the atlas templates in `tools/guidebook/generate.mjs` when behavior changes. Keep prototype limits and unimplemented services explicit.
2. Register new gameplay modules and public entities/blocks/recipes in `guidebook/coverage.mjs`. Every public entity needs referenced artwork; internal invisible helpers may be explicitly marked without an illustration.
3. Run `npm run guidebook`. It exports current facts/models, renders changed artwork, generates every page and prints the same HTML through Chromium. Existing active building layouts, professions and room functions are enumerated from pack data; added entries cannot quietly disappear from the directories.
4. Inspect the page images and the final PDF. `npm run guidebook:verify` checks every HTML sheet for Letter size, missing images and overflow, tests web search, exports the PDF, and verifies every PDF MediaBox, extracted text and folio. It writes `guidebook/print-proof.json` and a delivery copy under ignored `output/pdf/`.
5. Run `npm test` and `npm run check`, then commit and push the coherent feature, including updated guidebook materials. Pack changes invalidate the guide source fingerprint, even if building geometry did not change.

`npm run check` also validates all module/content registrations, every building layout/profession/room entry, construction-image input/output hashes, generated HTML/manifest freshness and the matching verified PDF hash. These checks detect omissions and stale artifacts; they do not replace reviewing prose for a semantic behavior change. Do not update fingerprints by hand to bypass the workflow.

## Tools and preview

Generation needs Node.js, Python with Pillow, and Chromium through Playwright. PDF inspection needs Python `pypdf` and `pdfplumber`. The scripts can use the bundled Codex runtime, or installed dependencies. Override `GUIDEBOOK_PLAYWRIGHT`, `GUIDEBOOK_CHROMIUM` and `GUIDEBOOK_PYTHON` for another installation. Fonts are included under their license; the site has no CDN or font-network dependency.

Run `npm run guidebook:preview` and open `http://127.0.0.1:8765/index.html`. Search and chapter jumps do not hide book pages from print. The print button waits for fonts and images. Readers can choose native page ranges or use the already verified PDF. The PDF is generated from the HTML rather than maintained as a second layout. Searchable text and vector artwork are retained; printed construction illustrations are limited to 600 pixels and encoded at high JPEG quality to keep the download portable. Full-resolution PNG illustrations remain in the web edition.

## Hosting

`guidebook/.openai/hosting.json` records the private Sites project identity without credentials. Prepare a separate temporary Site checkout, copy the web assets and PDF into its `dist/`, and use the Sites source/deployment workflow. Never change the MyWorld GitHub origin or put Site write credentials in files, command arguments or commits. Preserve the existing audience when updating.

Native Minecraft, Android and Xbox acceptance is separate from guidebook/browser/PDF validation. Publishing the guide does not establish Marketplace approval or native gameplay acceptance.
