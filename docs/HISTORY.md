# Imported development history

## 0.22.0 — Underground refuges and protected entrances

- Added nine layouts across bunkers, survival vaults and moated fortresses; total catalog: 89 families and 273 designs.
- Added buried rooms, planted caps, independent surface exits, guarded ladder access, lined wet/dry moats and guarded entrance bridges.
- Added player-operated perimeter iron doors with paired stone buttons and interior pressure-plate doors. Player-only buried beds do not create inaccessible villager housing slots.
- Kept source-biome materials and sampled water decisions flexible for new biome add-ons. Place supporting blocks and completed basins before attached controls and water.
- Expanded the illustrated Letter guide to 134 pages, with cutaways and access instructions. Native redstone/fluid/device acceptance remains pending.


The project was initially developed without a Git repository. Eight original local `.mcaddon` archives survived. Git history was created afterward by importing each release's actual behavior/resource pack files in version order; these are recovered source snapshots, not the original development commits. Commit dates are the import dates.

Versions 0.1.0–0.7.0 contain the archived pack source only. Version 0.8.0 also includes the current tests, tooling, documentation and workflow instructions. Historical test/tool revisions were not available and have not been invented.

The version tags identify these snapshots. The original generated archives remain in local `dist/`, which is excluded from Git. Their hashes record provenance:

| Version | Feature snapshot | Original archive SHA-256 |
| --- | --- | --- |
| 0.1.0 | Village-growth prototype | `0bb85708ddef1b34e7c3995c899d9daed9b9ece26081a83bfc25eb2b13845fbb` |
| 0.2.0 | Builder-led construction and contributions | `acea561eb517ba7a1bcf152d898c6738393d44a62a68f7d3165e2680308f4366` |
| 0.3.0 | Building variants, shops and housing | `f156d6cc3f433f9da5b74680bc74fab947afea751f5bf39156e806b6b07738aa` |
| 0.4.0 | Civic and defensive structures | `65ad2f53cd292b21f4ba2c0aa87659faeea080d5783e6837f8bfb6ffe6b41c08` |
| 0.5.0 | Whole-tree harvesting | `1d9603b5a07575de706844d65201cc1fa397f71746e1ba385084970f3d6b0a39` |
| 0.6.0 | Biome materials and five-plank stumps | `c1d5ffeda88bc55aefd27ed1923ea119e5749f8256da89c035a57d927391b30d` |
| 0.7.0 | Stackable reinforcement | `8595a0f7f077e1fec8c040b28ccf70e004399a50e5b923246650f23a2c4ab080` |
| 0.8.0 | Expanded architecture, decoration and contextual loot | `134ccfa6be5d6dcb13493254d650176580ec388af7382d4864f2e3b56beb0ffa` |

New completed features and fixes should be validated, committed as coherent changes, and pushed to the GitHub origin. See [AGENTS.md](../AGENTS.md).
