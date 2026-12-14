# Biome and material extension contract

Living Villages does not override biome definitions or vanilla village generation. It reads a preliminary style at a discovered center and pins one source biome at the actual selected building plot. Canonical building geometry is shared across material palettes.

## One source per structure (version 0.11+)

All newly surveyed structures use the local-material route. The sample point is the footprint center at entry height: `origin + (floor(width/2), entryY, floor(depth/2))`. It necessarily touches a biome occupied by the structure. Source `biomeId` and integer `at` coordinates are saved inside the palette, together with local material version 1. Load validation rejects source coordinates outside a pinned building footprint. A border-spanning structure never mixes neighboring palettes.

Each terrain/vegetation sample is checked against the exact source biome ID; observations from other biomes or unloaded positions are skipped. Native Overworld ecology may supply local timber/geology missed by the small grid. Structural walls, floors, roof, framing and masonry use source materials. Source-only surface ground and vegetation replace generic landscaping; unavailable foliage/flowers are omitted. Crafted fixtures, glass, furnishings, light sources, cloth and special-purpose fittings remain allowed. Missing nonlocal log-axis properties are cleared when structural timber becomes masonry.

Unknown biome IDs do not need to be in an allowlist. Observed supported native trees/rock work automatically; explicit rules can match an unknown ID, namespace or climate tag and declare a registered palette’s shell materials local. Truly opaque biomes without supported local shell material need a declaration. A missing/unpriced declared material or unavailable source biome prevents new construction, retains credit and permits retry. The old unfiltered neutral fallback is only a preliminary estimate, not a final construction choice. Already-pinned older jobs and completed structures keep their exact historical palette without resampling.

## Automatic selection

Selection proceeds in this order:

1. An explicitly registered rule, highest priority first. Ties retain registration order. A rule matches if **any** listed biome ID, namespace or biome tag matches; lists are not an AND condition. IDs/namespaces are exact, case-sensitive values without wildcards.
2. Climate/type words in the biome's identifier and tags. Mangrove, cherry, pale garden, mesa/badlands, desert, snow/ice/cold, taiga/conifer, savanna, jungle/rainforest/tropical, birch, dark/roofed forest, swamp/wetland/marsh and volcanic/basalt/ash are recognized.
3. Nearby vanilla logs/leaves, snow/ice/sand/terracotta, or blocks tagged `living_villages:palette/<palette-id>`.
4. Neutral plains materials.

Built-in palette IDs are `plains`, `taiga`, `snowy`, `desert`, `savanna`, `jungle`, `birch`, `dark_forest`, `swamp`, `mangrove`, `cherry`, `badlands`, `volcanic` and `pale`. A snowy taiga selects the snowy profile; mangrove takes precedence over swamp. Nearby samples cover a small fixed grid, rather than an exhaustive scan. For actual construction the final shell/landscape is localized after this style choice; the original style profiles remain intact for historical saves.

Unfamiliar terrain can build on ordinary supported soil, sand, snow blocks, moss and terracotta. Local custom foliage and flowers may opt in with `living_villages:local_foliage` and `living_villages:local_flower`; their blocks must be available and use compatible default states. These tags declare landscape suitability, not new tree harvesting shapes. Custom solid ground may opt in with the block tag `living_villages:buildable_ground`. Repeated custom surface blocks can also be inferred when at least four sampled surface positions have solid subsoil and no inventory component. Ordinary plots require a supported clear footprint and builder approach. Basement/hillside templates can additionally carve accepted natural soil/stone inside their saved volume, while rejecting inventories, ores, timber and liquids. This inference is a heuristic: another add-on's large solid construction could resemble terrain. No slope flattening or liquid filling is performed.

## Register rules from another add-on

Use a `scriptevent` command or script command with a JSON message. For example, this selects an existing profile for an exact future biome ID:

```mcfunction
scriptevent living_villages:register_biome_rule {"id":"example:crystal_rule","ids":["example:crystal_grove"],"palette":"cherry","priority":10}
```

A namespace or tag rule works without knowing every biome ID:

```mcfunction
scriptevent living_villages:register_biome_rule {"id":"example:cold_rule","namespaces":["example_cold_world"],"tags":["example:frigid"],"palette":"snowy","priority":5}
```

Re-registering a rule with the same `id` replaces it. Omitting `id` appends a rule. Register dependent palettes before their rules; rejected registrations leave saved settings unchanged. Rules and palettes are saved per world under `living_villages:biome_styles`.

## Register material palettes

Custom palettes need a namespaced ID. `wood` is one of the nine supported vanilla Overworld wood names; this supplies compatible logs, doors, fences and gates. `wall`, `roof`, `base` and `stone` are block identifiers. `accent` and `trim` are vanilla wool color names. A complete example using vanilla masonry:

```mcfunction
scriptevent living_villages:register_biome_palette {"id":"example:chalk","wood":"birch","wall":"minecraft:calcite","roof":"minecraft:deepslate_tiles","base":"minecraft:stone_bricks","stone":"minecraft:stone_bricks","accent":"cyan","trim":"white"}
scriptevent living_villages:register_biome_rule {"id":"example:chalk_rule","tags":["example:chalk_country"],"palette":"example:chalk","priority":20}
```

A custom material must resolve to an available block and supply a nonzero recipe-equivalent cost for one placed block. Example palette field:

```json
{
  "wall": "example:limestone_bricks",
  "costs": {
    "example:limestone_bricks": { "minecraft:cobblestone": 1 }
  }
}
```

Include that field in the complete palette registration. Costs may reference `logs`, `wool`, `minecraft:cobblestone` (common masonry units), and `minecraft:sand`. Quantities are finite numbers from 0 to 64, with at least one positive quantity. At most five cost entries are accepted, for wall/roof/base/stone and an optional `frame` material. Registering `frame` permits a custom log or solid framing block while `wood` continues to select compatible vanilla crafted fixtures. Custom frames use default block states; native log-axis properties are not copied onto them. The builder charges 25% of the resulting full-building totals, rounded down; unrequested ingredients are supplied by the village.

Blocks used as wall/roof/base/stone must be compatible full solid building blocks using their default states. Resolution and recipe checks do not verify a custom block's collision, support behavior, lighting or placement scripts. Beds, ladders, workstations, water, anvils and special decorations keep their existing functional blocks. Custom frames may be declared with `frame`; custom doors and tree harvesting shapes are not added by this registration contract.

Optional **item** tags let custom supplies contribute to shared requests: `minecraft:logs` or `living_villages:builder_logs`, `living_villages:builder_wool`, and `living_villages:builder_masonry`. The item needs the tag; a block tag alone does not tag its item stack. Named, enchanted or lore-bearing stacks remain excluded from donations.

## Persistence and bounds

A center palette gives the initial estimate. Surveying captures the actual plot's palette and pins its coordinates. If the changed materials need more supplies, construction waits and keeps existing credit. Prepared projects, interrupted work and completed buildings store full material/cost snapshots, including their single source biome and landscape decisions. Later registration changes affect newly surveyed work; they do not recolor finished buildings or change an interrupted job. Dependencies supplying saved custom blocks must remain available to resume those jobs.

Older schema-3 buildings and pending jobs migrate with a null palette, preserving their original material layout and resource credit. Existing tree harvest journals also remain readable.

Limits: 16 extension palettes, 64 rules, 32 matchers per matcher list, priorities from -1000 to 1000, 12,000 characters per registration message and 24,000 characters for the serialized registry. Missing/unpriced roles may use neutral alternatives for preliminary estimates; final local construction fails safely instead of using that fallback. Invalid settings fall back to automatic built-in selection and log a diagnostic.

Node tests cover selection, every built-in palette/design combination, budgets, registration, snapshots, plot-specific materials and interrupted recovery. Actual compatibility still needs playtesting with each target biome add-on, especially custom terrain, collision shapes and concurrent world-edit scripts.
