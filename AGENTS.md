# Living Villages workflow

- Commit each completed feature or fix as a coherent Git change and push it to the GitHub origin, unless the user requests otherwise. Do not leave completed work uncommitted.
- Run `npm test` and `npm run check` before committing code changes, and rebuild the import archive with `npm run package` when pack contents or versions change.
- After changing structure geometry, run `npm run catalog`; the checks verify generated catalog facts and documentation.
- Document every new player-visible feature or content change in the illustrated guidebook before committing. Run `npm run guidebook` to refresh the data, artwork, HTML and verified Letter PDF; `npm run check` enforces guide coverage and freshness. Review mechanic instructions manually, and never describe planned services as implemented. See `docs/GUIDEBOOK.md`.
- Keep behavior/resource pack UUIDs stable. Preserve older building layouts, save migrations, inventories and pending construction recovery.
- Automated tests use a mock engine. Report Minecraft, Android and Xbox acceptance separately; never describe those playtests as passed without actual device evidence.
- Do not commit credentials, environment files, local agent settings, dependency folders or generated `dist/` archives. Source-controlled documentation previews are intentional.
