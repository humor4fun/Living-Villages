# Buildings with character (0.24)

New commissions use exterior revision 3 with [built-in lighting](LIGHTING.md) across the existing 273 selectable designs. Details fit the original surveyed volume and follow the structure's form; an open market keeps its awnings and posts, a flat terrace keeps a guarded deck, and a landmark keeps its original silhouette. This is a finish pass over authored structures, not a replacement layout catalog.

- Suitable pitched roof edges become oriented stairs, with slabs on narrow ridges and supported entrance canopies. Roofs and decks that are part of existing circulation remain intact.
- Exterior corners use posts or masonry pilasters. Bark, stripped timber and horizontal beams add contrast to wooden infill, with log grain following each beam's axis.
- Foundations and wall bases mix rough masonry, dressed blocks and smooth footings. Shaped stone sills sit below paired two-high exterior windows. Both glass blocks and connected panes are used.
- A small front canopy gets two fence-post supports only when the existing yard, clear space, footing and reserved routes permit it. It never expands the plot or replaces furnishings.
- Pillager commissions retain gray/black fabric, standards and barred vertical windows; their shaped roofs use saved local masonry.

## Materials and unknown biomes

All structural finishes use the saved source-biome snapshot. A known native material family can be crafted into its corresponding dressed stone, smooth stone, stairs, slabs or walls. For example, sandstone yields sandstone shapes and cut/smooth finishes rather than imported cobblestone or timber. Stripped logs and beams use the source timber. Arid and registered stone-only sources use masonry support posts rather than introducing structural wood. Crafted guardrails and gates keep native fence/gate shapes and safe height. Crafted doors, gates, glass, storage and workstations remain allowed fixtures.

The shape table is explicit. A registered custom full block without a known shape stays that same full block, with its registered recipe and valid empty states. No custom stair/slab identifiers are guessed. Existing biome registrations and palette snapshots retain their format. Buildings crossing a border still use exactly one saved source biome.

Bills use the actual final geometry and recipe-equivalent quantities, including fractional stair/slab/pane costs. Builder contributions remain rounded down at 25%; reinforcement uses the same saved design. Additional polished stone types are accepted as common masonry. Compiled and full-geometry bills must agree, including seeded and pillager designs.

## Saves and access

Versions 0, 1 and 2 retain their exact geometry, ordering, supply keys, beds, jobs and inventories. Completed buildings do not receive new architectural finishes. The separate [lighting retrofit](LIGHTING.md) can add torches in their empty space without replacing old blocks. Existing requests, prepared sites and interrupted construction retain their saved revision, seed, costs, credit and recovery journal. New commissions save revision 3; unknown future revisions fail validation. Pack UUIDs and the world schema stay stable.

The finish pass protects existing circulation floors/headroom, stair/ladder positions, furniture, chest lids, work positions, guardrails, gates and exits. Porch posts also avoid the saved required routes. Mock geometry checks cover all selectable layouts and compare native fixture positions with revision 2; they do not establish native pathfinding or collisions.

The [illustrated field guide](../guidebook/index.html) shows the new geometry across twelve biome themes and includes a dedicated building-character page. Native shape/state checks follow [Microsoft's Bedrock block listings](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/vanillalistingsreference/blocks?view=minecraft-bedrock-stable). Retail Minecraft, Android and Xbox acceptance remains [pending](TESTING.md).
