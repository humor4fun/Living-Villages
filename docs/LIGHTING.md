# Village and building lighting (0.24)

Revision-3 building designs include a conservative block-light coverage pass after their architectural details. It targets level **8 or higher**, without any skylight contribution, across modeled surface positions on floors, roof slopes, flat roofs, awnings, yards, platforms and built water features. Glass roofs and shapes that could become full blocks in an unknown biome are included. Native fixtures provide the light: lanterns emit 14 and the new Village Light Paver emits 15.

Ordinary light-dependent hostile spawning is the target. Lighting does not cancel raids, patrols, spawners, mobs walking in, or other add-ons' special spawn conditions. The coverage calculation is authored geometry evidence, not a retail-game playtest or a claim that every type of hostile spawn is disabled. Damage, player alterations and removed lights can make areas dark again.

## Fixtures and movement

Standing roof lanterns occupy only space outside reserved circulation; additional ceiling lanterns avoid walking/jumping clearance. Full-height light pavers fit flush into suitable floors or roof surfaces. Their inset glowing face and stone casing are an original block model, with a normal full-block collision box and native light emission. New lamps preserve furniture, inventories, chest lids, stairs, ladders, rails, access gates and required exits.

Four stone-brick blocks around a central glowstone block craft **four light pavers**. Mining a paver normally drops the block. There is no fuel requirement. Builder bills include the actual fixture recipes; village effort supplies materials outside the normal contribution categories. Pavers are crafted fixtures under the existing local-shell rule. Timber, structural posts and masonry finishes still come from the saved source biome; crafted guardrails retain native fence height rather than using an unsafe unknown full-block rail.

The light model accounts for opaque barriers, light attenuation, and conservative water absorption. Known native fences and glass transmit light; unknown structural post fallbacks are treated conservatively as full blocks. Virtual air above the plan includes the topmost roof without enlarging its construction footprint. Old revisions 0/1/2 stay byte-identical and are not retrofitted.

## Public-ground audit

An initialized active settlement gradually audits its loaded public ground. Its managed rectangle includes a 32-block core around the center and extends to every completed building plot plus a six-block margin. This includes the ground inside managed wall compounds and gaps between growing building plots; it does not define or build a new physical town wall.

Audits use actual loaded terrain and existing light sources, ignore daylight, and consider opaque barriers. Each job handles up to four 12-by-12 tiles and eight fixture writes, yielding frequently while reading. Larger or multi-height areas take several jobs. Work rotates across settlements near players; unloaded samples defer without forced loading. Construction pauses new writes. Light fixtures are ordinary persistent world blocks, so reopening the world does not reset or duplicate them.

Only eligible continuous ground with clear space above receives recessed pavers. Known add-on building footprints, pending construction, trade-road surfaces, cargo, storage and protected worker areas are excluded. Unknown or conflicting player edits are rechecked before each write; inventories, crops and occupied spaces are not cleared. Nearby public lights can illuminate protected paths and fields. Existing saved building interiors and protected/blocked areas may need player-placed fixtures; the audit never claims those areas are fully safe. Natural deep water, caves, changed terrain and external mob rules are not a universal spawn-proofing guarantee.

Light pavers remain valid building ground, so public lighting does not prevent future village construction. They are excluded from source-biome landscape sampling, avoiding accidental all-paver gardens. A builder may safely construct over them using the normal terrain snapshot and recovery journal. No new settlement save fields, inventory transfers, entity despawning or global spawn-rule overrides are used.

## Evidence and native acceptance

Automated checks cover light attenuation and occlusion, the actual decorated building cells, seeded/faction/custom-material cases, fixture collision/recipe/loot, idempotent audits, bounds, unloaded chunks, protected cells and edits made during a yielding survey. The guide uses textured model renders with studio lighting, not screenshots or a native night-lighting proof.

In Minecraft, test at midnight with daylight cycling disabled in a copied test world. Inspect roof corners, stair roofs, balconies, awnings, compounds, basements and pools; verify light emission and connected block shapes, then observe ordinary hostile spawning over several nights. Test new and damaged fixtures, partial loading, a settlement expansion and construction over a public paver. Repeat on Android and Xbox split-screen and record Content Log errors and performance. These device checks remain pending.

References: [native light emission](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/blockreference/examples/blockcomponents/minecraftblock_light_emission?view=minecraft-bedrock-stable), [light dampening](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/blockreference/examples/blockcomponents/minecraftblock_light_dampening?view=minecraft-bedrock-stable), and [surface-column API](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/dimension?view=minecraft-bedrock-stable#gettopmostblock).
