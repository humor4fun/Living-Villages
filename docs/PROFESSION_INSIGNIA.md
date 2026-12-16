# Reading worker backs

Every managed profession now wears a dark back panel with a light silhouette.
Use the silhouette as well as the outfit color: the healer wears a cross, miner
a pickaxe, farmer wheat, and mayor a crown. The marker is on the outer robe's
back, below the shoulders. Turn around a worker to compare front and back.
Original Minecraft villagers keep their native outfits.

![All 41 professions and special identifiers, front and back at three pixel scales](previews/profession-insignia.png)

The contact sheet uses actual committed PNGs and pinned native model UVs,
with front/back orthographic views at 72, 36 and 18 pixels in height. The smallest
sample loses detail; use a closer view when silhouettes cannot be distinguished.
These samples are texture inspections, not measured in-game viewing distances
or Minecraft, Android or Xbox acceptance.

![Hostile profession variants and foreman](previews/profession-insignia-hostile.png)

Ordinary Residents wear a door; Village Builders wear a hammer. Hostile Pillager
Foremen wear a standard. Foreman is a faction-specific special role, not a
friendly Mayor assignment. Caravan crews wear wagon signs: plain wagon for a
worker, coin for trader, shield for guard, crop for farmer, and anvil for
blacksmith. Raider caravan cloaks repeat the same signs on their backs.
![Raider convoy cloak back variants](previews/profession-insignia-cloaks.png)

The caravan guard profession's shield-and-road sign remains different from the
convoy guard's wagon-and-shield sign.

Bedrock keeps its existing resident variants (citizen 0, professions 1–41),
crew variants 0–4, entity identities and factions. Java uses matching profession,
citizen and builder PNGs, drawn over the native villager skin. The hostile resident and foreman renderer paths use the native illager model
and pillager base face, with matching silver profession/foreman marks drawn
as a separate transparent outfit pass. Physical caravan crews remain unavailable
in the Java preview; their exported textures do not implement their lifecycle. No assignment, saved role, inventory,
work supply, clinic, store access or building behavior changes.

The authored field guide embeds front/back outfit UV details from these PNGs
for every profession and special identifier. Full guide rendering, page/PDF
inspection, packaging and publication are deferred under the current artifact
pause. The contact sheets here are focused source texture previews.

## Reproduce the focused previews

`python3 tools/preview_insignia.py` uses Pillow and the already cached Mojang
assets bound in `tools/guidebook/render-assets.lock.json`; it verifies each input
hash before reading it. `--check` compares the exact preview bytes. This does
not invoke the guide build. All marks are original code-authored pixel art in
`tools/profession-insignia.mjs`, keyed by role name rather than numeric appearance.
The outer robe's south UV is `(20,44,8,18)` in the pinned Bedrock models.
Java's native `VillagerResemblingModel` and `IllagerEntityModel` have taller
20-pixel jackets with south
UV `(20,44,8,20)`; the shared upper-back patch fits both. The patch occupies `(20,45,8,10)`;
no head, front or limb UV shares those pixels. Native tests inspect emitted
model vertices and the exported PNG resources.
