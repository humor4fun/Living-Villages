# Quarry gantry and reusable drill bits (#35)

The quarry now has a 40-tick base cycle, reduced by 5 ticks per Upgrade Drill Bit, with six effective bits and a 10-tick minimum. The final five ticks lift a cosmetic harvested block along the drill arm and over to storage. This is loaded-game time, with pauses and scheduling limits; it does not catch up offline.

The shaped recipe is `PRP / RDR / PRP`: four item pipes at the corners, four redstone at the edges, one diamond block in the center, one bit out. Bits stack to 64. No bit is consumed or rebuilt from a type/count description.

## Native inventory and controls

Bedrock uses the first slot of a separately linked native chest/barrel within eight blocks. The controller menu gains **Link upgrade slot**. The existing fuel/output links stay separate, including double-chest aliases. An absent link means zero bits; a missing linked container or wrong first-slot item reports an actionable shortage. Players can access all stores throughout work. Named and opaque bit metadata remain in the original inventory. Pause is saved and respected by the Quarry Operator. The operator's license, real part costs and fuel logistics remain in effect.

Java retains all nine historical controller fuel indices. The first slot of a new second screen row is the dedicated native bit slot; other second-row cells reject insertion. Normal pickup and shift-click remove/reuse exact native stacks. Sneak-use with an empty hand toggles a saved pause. Fuel values, the existing 5–32 outer frame, depth and native cursor order remain unchanged. Bedrock keeps its 4–17 outer frame, configured depth and serpentine cursor. These pre-existing edition differences are preserved for old layouts.

Bedrock keeps the existing quarry operation journal, with an optional animation marker. Its normal native diamond-pickaxe harvest creates no world drops. Legacy pending journals recover without an upgrade link, animation delay or another loot roll. Java keeps the one successful harvest in private native block-entity stacks during its lift, with the pinned output and mined block state saved in NBT; a full/missing output, changed work face or broken frame holds those stacks. Recovery never rolls their loot again. Dismantling a Java controller scatters its actual retained stacks and upgrades once through the normal native break path.

No generic custody journal, source-store lock or replacement upgrade carrier is introduced. #2 and #32 are merged dependencies. #221 reclamation is not used by this implementation. Java's controller harvest uses vanilla block-entity/chunk saves, not the stronger checked cross-chunk service custody protocol; coherent save/reload is covered, while arbitrary process/power failure between independent chunk saves is not claimed as proven.

## Visual source and guide

Bedrock's gantry/arm/drill/load are short-lived, nonpersistent, invulnerable projections with empty loot and no inventory. The load selects vanilla terrain textures from the mined block; unknown addon-tagged terrain falls back to stone. Only the existing operation journal controls delivery. A cosmetic spawn failure cannot fail a native transaction.

Java renders native block models directly from the controller's synchronized work face and saved harvest state, without visual entities. The renderer covers the frame outside the controller bounding box. The guide scene uses the same Bedrock visual model source, and the authored upgrade page includes the real recipe, slot instructions, timing table and six-bit cap.

Manual source review checked the alternating ingredients, output count, both editions' native slot numbering, pause/reuse instructions, actual fuel/frame differences, cap/excess behavior and recovery wording. The guide page and scene have not been rendered. Guide/PDF/package/release work remains paused.

## Validation status

Focused checks exercise the actual Bedrock runtime against the mock engine: timing from zero through eight bits, native stack metadata, removal/reuse, fuel/storage shortages, saved journal migration, reload, unloaded areas, player changes and worker pause. Asset tests execute the actual Java asset exporter and check the new alternating recipe and inventory-free projections. The entry-point regression advances real mock ticks rather than assuming an immediate quarry harvest.

New Java unit and headless server tests cover timing/cap, native recipe matching, metadata and excess preservation across NBT reload, removal/reuse, old fuel indices, delayed delivery, player edits, full storage, broken equipment, fuel exhaustion and saved pause. They are authored but require fresh manager-owned compile/unit/server execution. Java API signatures were inspected from the existing pinned mapped Minecraft 1.21.1 jar using Java 21 `javap`; that is API inspection, not compilation or native test success.

The draft PR and ignored `.build-cache/issue35/worker-state.json` bind the exact source, focused logs and frozen heavy plans. Full npm, source-only/catalog and native gates remain pending until the manager executes them. Local mock results do not establish Bedrock rendering, graphical Minecraft, Android, Xbox or hosted CI acceptance. GitHub Actions billing remains locked.
