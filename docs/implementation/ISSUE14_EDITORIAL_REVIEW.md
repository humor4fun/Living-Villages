# Issue 14: player-language review

This is an authored-source editorial change. It changes no game rules, runtime code, pack versions or UUIDs. Generated guide HTML, artwork, PDF and release files remain deferred under the current user policy. No page layout, visual, PDF, Minecraft, Android or Xbox pass is claimed.

## Manual mechanic review

Reviewed the instructions as player actions and results against the current merged source, based on `f4f3af8052e07f26233cffaea79b1c8c8a0ec36b`:

| Player instruction | Source and limits checked |
| --- | --- |
| Normal interaction opens the Village Builder project menu. Other trading residents retain trades; the Mayor opens workforce controls. | `packs/living_villages_bp/scripts/main.js` entity interaction dispatch; `workforce-ui.js` Mayor and non-trading worker handling. The Builder's extra sneak action is not needed for projects. |
| Sneak and interact opens the village menu through other residents, with a Healer exception. | `clinic.js` handles the Healer before general village dispatch. Treatment is not a trade action. |
| Java supplies and packs use different extra actions. | `java/.../WorkerEngine.java`: the Builder is excluded; a held stack is transferred to a resident worker if room permits. Empty-hand sneak opens a pack, or clinic care for a Healer. Keep the existing Java commands and supported-feature boundaries. |
| A staffed clinic provides requested, free care, up to four hearts with a 30-second patient cooldown. | `clinic.js`, Java `ClinicService.java`; clinic station, range and health-only conditions retained. No hunger, status-effect removal or automatic area healing is promised. |
| Spare accessible beds can attract a citizen about every twenty seconds. | `residents-runtime.js` immigration conditions and `jobs.js` 400-tick interval. Construction, missing housing, population target, safe arrival space and shared resident limits can delay arrivals. No pending #29 population change is claimed. |
| Distant construction and work may pause until the player returns. | Existing terrain availability and recovery behavior described as returning, reading status and keeping storage/approaches available. Save-journal, engine and chunk implementation notes are removed from player prose. |
| The builder provides basic lighting; stocked stores enable gradual worker upgrades. | `building-lighting.js`, `settlement-lighting.js` and infrastructure behavior. No complete instant lighting, universal hostile-spawn prevention or player-funded basic-light requirement is promised. |
| Decorative street objects may be removed without penalty or village-service effect. | Decorative benches/greenery/boards/meeting markers remain scenery, not jobs, storage or sitting services. Lightposts still provide actual light and are described separately. Preserve #21 card layout, names, biome badges and image references. |
| Four stone bricks around glowstone craft sixteen light pavers. | Preserve #19's native ingredient artwork, recipe marker, shape and count. No recipe or item identifier changes. |
| Place light pavers on any of six faces; reorient an existing paver with sneak-and-interact and an empty main hand. | Preserve merged #20 six-face placement, reorientation, upward defaults, model illustration references and Java offhand-empty requirement. Only input terminology and the player-facing persistence sentence are edited; model/device provenance remains a repository verification concern. |
| Read the grave name before interaction; mine it to recover belongings. | Preserve #38 nameplate helper and markup; retain long-name behavior, owner details and Java's existing stone-face description. Explain XP/item recovery as outcomes rather than transfer-guard internals. |
| Shop profile Supplies/Buys are trade offers; layout choices affect workplaces. | `jobs.js` and current generated job facts. Explain once before the directory rather than repeating qualifiers per row. Do not imply shop ingredients are automatically processed into chest output. |
| Refuges are chosen buildings entered through lobbies, stone-button doors and ladders. | Existing buried levels, two exits and player-only beds retained. No oxygen, filtration, food-production or apocalypse system is promised. |
| Planned services stay unavailable. | Retain explicit limits for mills, schools, pets, repairs, postal delivery, decorative amenities and landmark machinery. Keep Bedrock/Java feature differences. |

Displayed Living Villages versions use the `v` prefix; download filenames and Minecraft/Fabric selector values remain exact.

Keyboard/mouse, Bedrock touch and Bedrock controller instructions refer to configured Interact/Use and Sneak/Crouch actions and visible prompts. They do not claim a physical-device test or hard-code a possibly remapped button.

## Shared-source boundaries

The biome introduction/showcase source remains untouched for #27. Its source-biome meaning is retained and linked by the shared vocabulary helper. The pump routing/setup page remains untouched for #32. #6/#29 own pending native controls and population behavior; this change describes merged behavior, not those plans. New glossary and interaction pages live in `guidebook/player-language.mjs` to reduce shared-file edits.

## Source verification

Focused checks cover glossary reachability, input/trade exceptions, HTML-safe term links, command/existing-link preservation, controls preceding first use, and preservation of recipe, grave and street-card markers. They evaluate the guide in memory and compare the canonical artifact bytes before/after; they do not render or refresh artifacts. Full preflight commands, source/base/runtime bindings, exits and log hashes are recorded through the tracked workflow helper after the manager's slot grant.

Visual layout, typography, responsive screens, browser interaction and PDF pagination must be reviewed in the future authorized artifact batch. The contents keeps its existing chapter-card count; glossary access joins the compact appendix links, and new controls/glossary text is split into small dedicated pages.
