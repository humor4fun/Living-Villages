# Settlement street furnishings (0.25–0.27)

From 0.27, Road Builders construct and enhance the six lightpost styles using real supplies; see [worker upgrades](INFRASTRUCTURE_UPGRADES.md). The six other decorative arrangements retain their village-supplied placement below. Older version-1 posts remain intact.

The original 0.25 system gradually furnished loaded public space with **six lightpost styles** and **six other decorative arrangements**. These original designs were small village-supplied native-block compositions, separate from the 89 commissioned building families and 273 selectable building layouts. They do not consume contributed building resources or introduce another profession.

Lightposts include a shepherd's crook, twin hanging lanterns, a canopied lamp, a stone-and-glass beacon, a pennant post and a garden lamp. Public decorations include a lantern bench, planter handcart, roofed noticeboard, wayside trough, meeting cairn and walk-through trellis. Lanterns and inset light pavers illuminate the compositions, including their roof surfaces. Existing public-ground lighting still fills the gaps between them.

Each furnishing samples one source biome using the existing local-material registry. Timber, posts, masonry, roofs and foliage use that same source snapshot for its placement; a border does not mix sources. Unknown materials keep registered full blocks instead of invented stair, fence or slab identifiers. Dry sources produce dry trough planters; water requires a same-biome observation. Landscaping contains only source foliage. Pillager versions use gray/black cloth, ominous standards, barred beacon windows and local stone roofs.

## Placement and persistence

Candidate coordinates are deterministic: eight sparse locations around the village core, approach-side pockets near completed buildings, then path-adjacent positions on a 16-block lattice. At most 64 candidates are considered for one settlement. The central gathering space stays clear. A path-only candidate needs an existing native or managed road nearby; this feature does not lay new village streets. One furnishing may be placed per job, with four candidates tried every ten seconds. Work rotates among active initialized settlements and checks proximity to loaded players. Unloaded terrain defers without forced chunk loading.

A candidate requires a flat 7-by-7 pocket, two continuous layers of eligible ground and clear air above it. An empty margin surrounds the actual furniture. Existing buildings, protected roads, cargo, storage, worker areas and surveyed building requests are excluded. Native paths, crops, inventories and occupied blocks are preserved. Nearby actors postpone placement. Construction pauses new work; a yielding survey rechecks its entire pocket before writing.

Small batches use normal block construction ordering: supports first, attached fixtures afterward, water last. A failed batch attempts to restore only its own still-matching writes. No inventory transfers, loot containers, saved village fields or schema migrations are added. World blocks provide persistence; fixed candidate coordinates and occupied-pocket checks prevent duplicate or vertically stacked furnishings after reload. Partial damage is left alone. If players completely clear a candidate, it can eventually be furnished again. A hard engine interruption or conflicting add-on may leave a partial composition that needs manual clearing.

All pieces are mineable normal blocks. New building and road surveys retain their normal terrain rules; clear a furnishing if it occupies a desired expansion site. Noticeboards and carts are decorative, with no quest menu or inventory. Benches have no added sitting interaction. Troughs do not create a new animal-feeding mechanic. These compositions do not count toward building/population/mega-structure gates or receive a building identity, reinforcement budget or plaque.

## Guide and acceptance

The illustrated guide includes all twelve styles and a pillager comparison. Cover statistics are generated from the actual catalogs: 273 building layouts, 520 room arrangements and 41 professions, with 89 building families, 35 landmark families and twelve illustrated biome themes identified separately. The 520 count is 65 room functions times eight authored arrangements; these are not 520 entirely unrelated room functions or a count of randomized whole buildings.

Mock checks cover deterministic placement, reload idempotence, every design in every guide biome/faction/rotation, conservative block light 8+, unknown materials, source-water restrictions, blocked/unloaded pockets, actors, prepared sites, edits during yielding and write rollback. Native Minecraft rendering, block attachments, pathfinding, water behavior, night spawning, Android performance and Xbox split-screen acceptance remain pending.
