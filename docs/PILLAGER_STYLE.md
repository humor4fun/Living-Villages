# Pillager building style

Version 0.16 adds a versioned **pillager_v1** appearance for all **${Object.values(CATALOG_VARIANTS).flat().length} active layouts across ${Object.keys(CATALOG_VARIANTS).length} building types**, including the 105 mega-structure designs. It uses the same room layouts and source biome, with a distinct hostile presentation.

- Charcoal gray and black cloth, awnings, carpets and rugs.
- Fortified roofs made from the source biome's saved masonry; local timber, wall materials and foliage remain local. Ordinary flowers are omitted for a more austere settlement.
- Iron bars on suitable vertical windows, preserving glass floors/skylights and protected walking/furniture positions.
- Cobwebs in safe upper room corners, clear of chest lids, stairs, beds and work positions.
- One or two original illager standards per structure, including open wells, market stalls and monuments. Their collision-free cloth-and-mask model occupies one block.
- Room-appropriate raider supplies: crossbows/arrows and repair materials in armories/workshops, stolen-looking ledgers and cloth in libraries/homes, provisions in kitchens, and modest valuables/standards in treasuries. The existing biome contribution remains in every supply cache.

The standard is a decorative marker, not a raid-captain or settlement-conversion mechanic. One gray wool and one stick craft two standards. They can also be recovered by breaking them normally. They reference vanilla gray/silver/black cloth and dark-oak pole materials through an original geometry asset. Crafted fittings are allowed by the existing local-material rule; the marker does not import dark-oak structural walls into other biomes.

## Preview

[Ordinary pillager buildings](previews/pillager-buildings.png) · [all 35 pillager mega families](previews/pillager-mega-structures.png) · [standard model close-up](previews/illager-standard.png). The building previews use a dark-forest palette and actual construction cells. They are schematics, not Minecraft screenshots. Use --pillager --desert with tools/preview_catalog.mjs to inspect a desert palette.

## Save compatibility

New hostile commissions receive the style in their material snapshot. The source plot pins the final palette before edits. The saved theme controls geometry, costs, reinforcement and one-time supplies; current allegiance alone never reinterprets an old building. Older finished structures, prepared plots and pending journals keep their saved look, inventories, loot claims and durability. An older unprepared commission can receive a revised material request before construction. Existing village credit is retained. New autonomous and away-time builds use the same styling path.

Footprints, cell ordering, rooms, bedrooms, jobs, stairs, doors and container keys remain fixed. Additional details occupy safe cells inside the existing volume; statistics and contribution/reinforcement bills come from compiled styled facts. Unknown/registered biome palettes retain their shell material choices, local-source snapshot and applicable custom cost rules. Unsupported future theme versions fail closed. Friendly neutral layouts and older pillager buildings are not recolored or refilled retroactively.

## Generated coverage

All three-to-five layouts of each type are covered below. Counts reflect the actual decorated geometry (castle counts use seed zero; other saved seeds are also supported).

| Type | Layouts | Standards per layout | Barred window cells | Upper-corner cobwebs |
| --- | ---: | --- | --- | --- |
| Family cottage | 3 | 2 | 18–40 | 2–4 |
| Market | 3 | 2 | 0 | 0 |
| Inn | 3 | 2 | 16–58 | 0–8 |
| Enchanter | 3 | 2 | 14–58 | 0–8 |
| Trader | 4 | 2 | 0–28 | 0–4 |
| Blacksmith | 3 | 2 | 14–28 | 0–4 |
| Repair shop | 3 | 2 | 14–28 | 0–4 |
| Fletcher | 3 | 2 | 14–28 | 0–4 |
| Tailor | 3 | 2 | 14–28 | 0–4 |
| Well | 3 | 2 | 0 | 0 |
| Guard station | 3 | 2 | 10–28 | 0–4 |
| Lookout | 4 | 2 | 0–54 | 0–4 |
| Defensive wall | 4 | 2 | 0 | 0 |
| Armory | 3 | 2 | 10–28 | 0–4 |
| Town square | 3 | 2 | 0 | 0 |
| Underground bunker | 3 | 2 | 26 | 9–13 |
| Survival vault | 3 | 2 | 26 | 13–25 |
| Moated fortress | 3 | 2 | 44–48 | 4 |
| Bakery | 3 | 2 | 20–54 | 2–8 |
| Granary | 3 | 2 | 24–42 | 3–4 |
| Windmill | 3 | 2 | 30–60 | 2–4 |
| Sawmill | 3 | 2 | 18–54 | 2–8 |
| Greenhouse | 3 | 2 | 181–1068 | 2–8 |
| Bathhouse | 3 | 2 | 36–68 | 4–8 |
| Town hall | 3 | 2 | 28–70 | 4–12 |
| Post office | 3 | 2 | 20–54 | 2–8 |
| Animal stable | 3 | 2 | 32–56 | 4–8 |
| Observatory | 3 | 2 | 26–40 | 2–3 |
| Sky lattice monument | 3 | 2 | 24 | 2 |
| Great guardian sphinx | 3 | 2 | 14 | 2 |
| Grand bell clock tower | 3 | 2 | 595 | 2 |
| Empire skyline tower | 3 | 2 | 507–529 | 2 |
| Grand football stadium | 3 | 2 | 22 | 2 |
| Great pyramid monument | 3 | 2 | 16 | 2 |
| Grand ring amphitheatre | 3 | 2 | 22 | 2 |
| High column temple | 3 | 2 | 8 | 2 |
| Grand oculus rotunda | 3 | 2 | 24 | 2 |
| Moon garden mausoleum | 3 | 2 | 24 | 2 |
| Great pendentive hall | 3 | 2 | 24 | 2 |
| Twin bell cathedral | 3 | 2 | 57 | 2 |
| Many domes cathedral | 3 | 2 | 8 | 2 |
| Temple mountain complex | 3 | 2 | 16 | 2 |
| Terraced stupa sanctuary | 3 | 2 | 16 | 2 |
| Four stair step temple | 3 | 2 | 16 | 2 |
| Carved treasury monument | 3 | 2 | 12 | 2 |
| White tiered mountain keep | 3 | 2 | 384 | 2 |
| Imperial axial palace | 3 | 2 | 24 | 2 |
| Grand garden palace | 3 | 2 | 452 | 2 |
| Fairytale ridge castle | 3 | 2 | 392 | 2 |
| Court of arches palace | 3 | 2 | 24 | 2 |
| Terraced abbey citadel | 3 | 2 | 16 | 2 |
| Leaning arcade tower | 3 | 2 | 22 | 2 |
| Needle observation tower | 3 | 2 | 196 | 2 |
| Saucer observation tower | 3 | 2 | 196 | 2 |
| Stepped desert supertower | 3 | 2 | 516 | 2 |
| Radiant crown skyscraper | 3 | 2 | 558 | 2 |
| Triangular city tower | 3 | 2 | 1744 | 2 |
| Six passage ceremonial gate | 3 | 2 | 12 | 2 |
| Grand triumphal arch | 3 | 2 | 8 | 2 |
| Twin tower raised viaduct | 3 | 2 | 24 | 2 |
| Great sail opera house | 3 | 2 | 805 | 2 |
| Spiral gallery museum | 3 | 2 | 401 | 2 |
| Great glass exhibition hall | 3 | 2 | 9317–9349 | 2 |
| Church | 3 | 2 | 34–42 | 2–3 |
| Cathedral | 3 | 2 | 50–58 | 3–5 |
| Castle | 5 | 2 | 46–150 | 12 |
| Spire | 4 | 2 | 34–78 | 2–6 |
| Apartment building | 3 | 2 | 86–148 | 12–24 |
| School | 3 | 2 | 18–56 | 2–8 |
| Juice house | 3 | 2 | 18–56 | 2–8 |
| Restaurant | 3 | 2 | 18–56 | 2–8 |
| Library | 3 | 2 | 18–56 | 2–8 |
| Pet store | 3 | 2 | 18–56 | 2–8 |
| Kennel | 3 | 2 | 18–56 | 2–8 |
| Doctor's clinic | 3 | 2 | 18–56 | 2–8 |
| Hut | 3 | 2 | 18–40 | 2–4 |
| Shed | 3 | 2 | 18–56 | 2–8 |
| Timber-frame house | 3 | 2 | 18–62 | 2–6 |
| Stone house | 3 | 2 | 24–84 | 4–12 |
| Townhouse | 3 | 2 | 40–106 | 4–10 |
| Courtyard house | 3 | 2 | 28–88 | 4–12 |
| Chalet | 3 | 2 | 24–84 | 4–12 |
| Farmhouse | 3 | 2 | 34–110 | 6–18 |
| Garden house | 3 | 2 | 23–71 | 2–6 |
| Tower house | 3 | 2 | 60–126 | 6–12 |
| Hillside house | 3 | 2 | 26–86 | 4–12 |
| Modern house | 3 | 2 | 62–198 | 8–24 |
| Mini-mansion | 3 | 2 | 88–264 | 12–42 |
| Mansion | 3 | 2 | 278–378 | 56–60 |

Reference checks: [Mojang's outpost supply table](https://github.com/Mojang/bedrock-samples/blob/main/behavior_pack/loot_tables/chests/pillager_outpost.json), [native terrain material names](https://github.com/Mojang/bedrock-samples/blob/main/resource_pack/textures/terrain_texture.json), and [collision-box component](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/blockreference/examples/blockcomponents/minecraftblock_collision_box?view=minecraft-bedrock-stable). The standard geometry and supply tables here are original. Actual rendering, placement, native collisions and device performance remain pending [Minecraft, Android and Xbox acceptance](TESTING.md).
