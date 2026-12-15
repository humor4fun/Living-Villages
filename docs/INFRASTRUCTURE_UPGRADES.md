# Worker infrastructure improvements (0.27)

Road Builders autonomously improve finished ground roads and settlement lighting using real carried items. Construction and damaged assigned routes take priority. Upgrades run during loaded daytime work; they do not force chunks to load or simulate block edits offline. The Mayor has an independent **Pause automatic upgrades** toggle, enabled by default. Pausing all working professions also pauses upgrades.

## Paving progression

New roads begin with local earthwork: suitable dirt becomes a grass path, while sand or registered custom ground stays in its source family. This initial shaping requires labor, without a masonry payment. Structural bridge construction retains its previous costs and designs.

On a finished, undamaged route, the assigned Road Builder chooses the highest affordable improvement for a small three-wide strip. A plains route can progress from grass path through cobblestone and smooth stone to stone bricks, skipping intermediate finishes when sufficient better stock exists. Native sandstone, red sandstone, deepslate, blackstone, tuff and polished stone families have explicit alternatives. Each route keeps its original saved source biome. Unknown custom material families use declared local ground and masonry; the system does not guess third-party recipes or block IDs.

Each replaced road cell consumes one actual finished paving block. Old paving becomes construction rubble without a refund. Light pavers are preserved. The crew does not downgrade a known higher finish, overwrite inventories, change bridge geometry, or excavate obstacles. Storage, foreign blocks, absent ground support, occupied headroom and unloaded cells postpone work. This improves existing managed routes; it does not generate a new internal street grid.

Per-strip grade codes persist alongside the existing version-1 road record. Older roads keep their original finish and remain valid; upgrading one lazily adds the grade ledger. Repair targets the recorded grade, including the maximum grade where neighboring strips overlap at bends. Supplied repair work requests the actual missing finished blocks. A monotonic repair serial distinguishes repeated damage at the same point, preventing reuse of an older work payment.

## Lighting progression

Public-ground safety now starts with ordinary floor torches. Existing building retrofit torches and authored new-building fixtures retain their separate behavior. Existing pavers and older decorative lightposts remain in the world.

Road Builders use stocked materials to construct compact versions of six lantern-post styles: crook, twins, pennant, canopy, beacon and garden. These compositions have their own immutable version, leaving previous street-decoration geometry intact. A flat supported seven-by-seven pocket must be clear, outside protected sites and storage. The worker travels to its approach; other nearby actors defer placement. One source biome supplies posts, masonry and plants; pillager cloth and standards retain faction styling.

Supply finished parts, or local native logs, iron ingots and coal/charcoal for on-site carpentry and lantern crafting. Whole native crafting batches return spare planks, sticks, shaped blocks, torches and iron nuggets to the worker pack. Native stone shapes use finished source masonry. Unknown custom blocks and special fixtures require their actual items. Local planter soil/foliage is village-supplied landscaping. Pavers must already be crafted (four stone bricks plus one glowstone block makes sixteen); workers do not autonomously smelt stone or craft pavers.

A later payment of actual light pavers enhances registered lantern posts with luminous footings/caps, depending on style. Player-edited posts are preserved instead of reset. A suitable floor torch can also become a recessed paver: replace its plain floor with a level-15 paver before removing the level-14 torch and return the torch once. The air cell above the new paver still receives level 14, so that conversion cannot reduce the old source light. Wall torches, structural floors, waterlogged blocks and unrelated fittings are preserved. Public lighting continues to fill dark gaps as terrain changes.

## Stores, scheduling and recovery

Link a communal chest/barrel at the Mayor, or a worker's personal store. Crews inspect real available stock, carry needed supplies to the work face and pay from their packs. Players may freely add/remove store contents. If supplies disappear before payment, an unpaid plan is canceled and reconsidered; carried items remain with the worker. Missing supplies, bag space or a reachable approach postpone the job. The worker menu lists the pending upgrade and its materials.

Planning checks a bounded set of eight candidate points and uses at most sixteen block edits per upgrade. The existing workforce read/operation budgets apply. Checks and successive jobs are spaced by at least 100 world ticks. The registry allows 256 worker-built lightposts per world, counting outstanding reservations. Existing posts can still be enhanced at the limit.

Each payment and its world changes use the existing native worker inventory journal. A saved completion receipt publishes the paving grade or post registry after that transaction completes. Metadata publication is idempotent; retries do not repeat payments or crafting outputs. A route remains locked against maintenance until its receipt is saved, including after reload. Pending work recovers before the next job, reassignment or clearing a work order. If another add-on changes an in-flight journal cell, recovery waits rather than erasing that edit: restore the expected value to let it finish. Disabling new upgrades does not discard an already paid journal.

The feature does not automatically replace building shells, workshops or machinery. Their saved layouts, reinforcement, pending construction, inventories and loot claims are retained. Decoration-only benches/carts/boards keep their earlier village-supplied placement behavior.

## Validation

Mock tests cover biome/faction compositions, modeled night lighting, actual payments and stock collection, no downgrades, torch salvage, graded repair, repeated repair identities, interrupted inventory writes and metadata saves, changed sites, old save validation and pause controls. Textured guide artwork uses the same compact post and paving definitions. Native Minecraft physics, navigation, torch attachment, retail night spawning, Android and Xbox split-screen acceptance remain pending.
