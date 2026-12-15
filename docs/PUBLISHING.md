# Marketplace publishing handoff

Research checked 2026-12-15. **No publisher agreement, application or Marketplace release has been completed.** The public repository and GitHub release downloads are available independently of Marketplace.

Living Villages is a Bedrock add-on prototype with an early separate Java port. The strongest pitch is cooperative, gradual settlement development: modest builder deliveries, furnished local-material architecture, working professions, quarries and connected settlements. The printable visual guide provides a substantial portfolio sample. Device acceptance and performance work are still required before presenting it as release-ready.

## Publishers to approach

| Publisher | Fit and next step |
| --- | --- |
| [Waypoint Studios](https://waypointstudios.com/) | Explicitly publishes add-ons and offers submission, marketing and QA support. Best initial fit inferred from its stated add-on focus. [Apply](https://waypointstudios.com/apply) or contact its published partnership address, partners@waypointstudios.com. Commercial terms are negotiated. |
| [Pathway Studios](https://www.pathway.studio/) | Offers Marketplace publishing support and says creators retain underlying rights. Its public pitch emphasizes maps; confirm support for standalone scripted add-ons before applying through its linked creator portal. |

Minecraft's [official Partner Program](https://www.minecraft.net/en-us/partner) describes the curated partner route. Publishing a GitHub artifact does not place it on Xbox Marketplace. Waypoint estimates 8–12 weeks from a finished build to a Marketplace launch; that is the publisher's estimate, not an accepted timeline for this project.

The Waypoint form requires the owner's email verification, age, country, Discord identity and declarations about existing publishing/partner relationships and rights. Those facts have not been supplied. They must come from the owner; an agent cannot truthfully invent them or accept a publishing contract on their behalf. No outreach was sent during this work.

## Ready-to-use initial inquiry

**Subject:** Living Villages — scripted Bedrock settlement add-on partnership inquiry

Hello Waypoint team,

Humor4Fun is developing Living Villages, a cooperative settlement add-on for Minecraft Bedrock. Players contribute a modest part of the materials to a resident builder, then watch villages grow through furnished homes, workplaces and landmark projects. The current catalog contains 89 building families and 273 layouts, with 41 professions, local-biome material rules, whole-tree harvesting, framed quarries, item pipes and a richly illustrated printable guide.

The source and prototype downloads are public at https://github.com/humor4fun/Living-Villages/releases. The guide demonstrates the actual authored geometry using textured renders; these images are not retail gameplay captures. A separate early Fabric preview supports Mac/Java testing, with its differences documented.

We are seeking a publisher's assessment of standalone add-on fit, console/mobile performance and QA requirements, Marketplace submission support, and the commercial terms for publishing. Automated Bedrock tests use a mock engine; Java has additional native headless server tests. Android, Xbox split-screen and retail Bedrock acceptance are still pending. We would welcome an initial technical review before setting a launch date.

Thank you.

## Technical review packet

- [Public repository](https://github.com/humor4fun/Living-Villages), [release downloads](https://github.com/humor4fun/Living-Villages/releases), [printable guide](../guidebook/Living-Villages-Field-Guide.pdf).
- [Bedrock acceptance checklist](TESTING.md), [Java implementation and differences](JAVA_EDITION.md), [architecture](DESIGN.md), [provenance](RENDERING.md) and root [NOTICE](../NOTICE).
- Review current Bedrock engine/API targets and native runtime behavior on a copied world. Assess tick/memory budgets with large settlements and Xbox split-screen, suspended/unloaded areas, interrupted construction, death capture, mixed add-on inventories, tree recognition and cargo recovery.
- Confirm rights to original worker textures, generated source, monument-inspired designs, fonts and any proposed marketing assets. Documentation includes pinned Mojang sample textures/base meshes with attribution; the guide art should not be assumed cleared for commercial store marketing. Public source visibility does not change third-party rights. AI-assisted development should be disclosed when a publisher asks about process or provenance.
- Discuss territory, exclusivity, revenue share, QA costs, update obligations, withdrawal and ownership directly with the publisher. There is no authorization here to invent personal declarations or sign binding terms.
