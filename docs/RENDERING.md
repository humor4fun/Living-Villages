# Textured guidebook rendering

The field guide now presents the add-on through textured 3D model renders and colorful chapter layouts. The atlas shows two larger structure examples per page; each example carries its actual source-biome material badge. Twelve palettes are distributed across the atlas, with two six-biome comparison galleries. Four room examples on one page, machines, professions, the village, a quarry cutaway and caravans have dedicated visual plates. The remaining 61 room functions use a compact description directory instead of repeated cutaway cards. Web readers can select a render for a larger view. Exact US Letter sheets, printable text and page links remain shared with the PDF. The Print PDF link opens the verified document rather than forcing a tablet to decode the full HTML book for printing.

![Cover, biome gallery, landmarks and workshop pages](previews/guidebook-showcase.jpg)

## What the pictures use

- Structure images use real `blueprint()` blocks **and block states**. Source-biome palettes come through the same `localPalette()` and `paletteForFaction()` code as the add-on. These are illustrative saved palette snapshots, not sampled terrain from a live world.
- Street cards show all six lightposts and six decorations with centered Title Case names and matching source-biome badges. Their portraits contain the complete furnishing and its native footing, without an added lawn plate; the same rasterizer fits every face without clipping the object. Placement, supplies and decoration limits remain shared player instructions below the galleries.
- Custom blocks use their authored Bedrock cuboids, face UV rectangles and material-instance mappings. The stump therefore has its real 12/16 height and flared lower cuboids.
- Workers use the actual resource-pack texture layers on the pinned native villager/pillager mesh. Portraits apply the native general idle pose referenced by their client definition. No invented helmets, tools or weapons are added to a portrait.
- Pack llamas use their native mesh and the add-on's actual cargo mesh/texture. Caravan scenes arrange real crew/animal models on a representative road.
- A depth-buffered orthographic rasterizer retains pixel textures, cutouts, alpha and directional studio lighting. Transparent margins are trimmed so towers, people and small objects can fill their page space.

These are **not screenshots, a Bedrock renderer, or gameplay/device acceptance evidence**. Native fixture shapes such as doors, fences, beds, lanterns and workstations are reconstructed profiles because their built-in renderer meshes are not supplied as resource-pack geometry. Their shape/state handling is distinct from directly loaded custom cuboids. Water uses the source biome's native surface color; foliage uses representative biome tints. Runtime connected textures, dynamic shadows, random ticks, animated fluids, equipment and poses can differ. The provenance file is published at `guidebook/assets/render-provenance.json`.

## Asset provenance and rebuilding

Official source: [Mojang/bedrock-samples](https://github.com/Mojang/bedrock-samples), pinned to revision `8f675ac1018d3c170a8cc1027421275c7867ad2b`. Minecraft textures and base meshes © Mojang AB; the source repository's [license notice](https://github.com/Mojang/bedrock-samples/blob/8f675ac1018d3c170a8cc1027421275c7867ad2b/LICENSE.md) refers to the Minecraft EULA. The lock file records source paths, Git blob IDs and SHA-256 digests. The rendered guide is independent Living Villages documentation.

`npm run guidebook:assets` uses `gh api` to download only locked files into `/tmp/living-villages-bedrock-assets/<revision>` by default. Set `GUIDEBOOK_ASSET_CACHE` to retain them elsewhere. No raw vanilla assets are copied into `packs/` or committed to this repository. Downloads verify both Git blob identity and SHA-256. The renderer checks every locked source before producing images and rejects missing materials rather than substituting schematic colors.

Run `npm run guidebook:render:test` for UV/depth/alpha/custom-model checks, then `npm run guidebook` for export, rendering, HTML and PDF. The bundled Python runtime is selected when available; otherwise install Pillow and NumPy and use `GUIDEBOOK_PYTHON`. `npm run check` validates every render against the renderer code, palette/scenery definitions, asset lock, pack geometry, material definitions and custom textures. It also checks the biome badges, all content coverage and the verified PDF.

The asset-lock vocabulary check exposed an invalid `planks_oak` atlas alias on the temporary construction marker; version 0.23.1 uses the actual `wood_oak` alias. Custom villagers, the builder, merchant and caravan crew now reference the native `animation.villager.general` folded-arm idle pose. UUIDs, building layouts, worker behavior, inventories and save schemas are unchanged.
