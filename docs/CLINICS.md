# Clinic treatment (0.29)

Doctor's clinics now provide **requested player healing** in Bedrock and the Java preview. A living resident **Healer** restores up to **eight health points / four hearts**, capped at the patient's current maximum. Care is free in this first version: it does not consume emeralds, supplies or inventory items.

- **Bedrock:** sneak and interact with the Healer, then choose **Request free treatment**.
- **Java:** sneak and interact with the Healer using an empty hand. Use `/livingvillages pack <number>` to open that Healer's carried pack instead. Holding a stack still gives supplies to the worker.
- Interact without sneaking for ordinary trades.

The patient, Healer and an intact clinic treatment station must all be within eight blocks of one another. The station must match the Healer slot in a completed `doctor` building; a random barrel or a clinic with no Healer is insufficient. Friendly clinics only provide the Bedrock service. Healers must be loaded and alive. Existing completed clinics qualify without replacing rooms, blocks or stored items.

Successful care starts a **30-second cooldown per patient**, shared between Healers. The cooldown persists on the Bedrock player or in Java settlement state. Full-health visits do not start it. Requests recheck the live Healer, patient position, building and station after any open form, so walking away or breaking a station prevents treatment.

Treatment restores health directly. It does not remove poison, wither or other status effects, refill hunger, grant absorption, revive dead players, treat villagers automatically, or provide a passive healing aura. Separate native food, potion and trade behavior remains available. A Healer assigned elsewhere must attend a real clinic before providing this service.

Java automatic workplace assignment now reads the actual station coordinate rather than the adjacent standing square. This allows an intact clinic station to recruit its Healer and fixes the same station lookup for other shops. Existing assignments, worker packs and trade inventories are preserved.

## Refreshment themes

Current player-facing names use **Juice house**, **Timber refreshment hall**, **Orchard juice garden**, **Roadside juice house** and **Juice cellar**. New refreshment-room supply rolls contain apples, melon slices, sweet berries, honey bottles and glass bottles, plus the saved biome contribution. Juice processing is decorative; no new fermentation or drink-production machine is added. Existing looted/player-owned chests are not refilled.

Older internal room/family/layout identifiers are retained as compatibility keys. Their labels change without changing historical geometry, saved room seeds, pending construction, resident addresses or inventory claims. Vanilla brewing stands remain ordinary potion/bottling fittings.

## Verification

Automated Bedrock tests check healing amounts, custom maximum health, independent patients, shared cooldowns between Healers, invalid/full/dead patients, inventory preservation, live form revalidation, station/staff/range restrictions and new refreshment labels/supplies. Native Java GameTests exercise a real clinic station, automatic Healer assignment, actual player health, cooldown, maximum-health clamp and broken-station refusal. Graphical Minecraft, Android and Xbox interaction/playtesting remain separate acceptance work.

## Herbalist supply requests

[Herbalist clinic supplies](HERBALIST.md) defines the paid native honey and mushroom-meal recipes, patient restrictions and real clinic deliveries. Bedrock Healer forms include **Request Herbalist clinic supplies**. This does not charge for, delay or change free basic first aid. Java uses `herbalorder`; collect and consume real native outputs.
