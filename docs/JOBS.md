# Residents and village jobs

Version 0.13 introduced **20 specialist trading jobs**, backed by native trading screens and original trade tables. They use vanilla villager body, biome clothing and profession overlays. Existing villagers keep their IDs, names, native trades and inventories. New citizens can take jobs without replacing their entity.

## Growing a village

Build houses, apartments or other designs with beds. While players remain nearby, an intact unreserved bed attracts one new citizen about every 20 seconds. Vacant workplaces recruit housed workers first and may hire up to two new workers per survey. Added residents start with a default target of **32 per village**. Without an explicit player setting, this grows to 48 at ten completed additions and 64 at twenty; pillager settlements default to 64. An explicit target always wins; the builder’s **Population and jobs** menu offers 16, 32, 48 or 64. Targets count addon-managed residents in addition to the original vanilla population. Lowering a target never removes existing people.

There is a budget of **128 loaded managed residents** across the world. Full targets, occupied/broken/unloaded beds, unavailable spawn space and large town save records defer recruitment. Old unloaded resident IDs keep their reserved homes/jobs and are not replaced as dead. Actual observed deaths release their records for later recruitment. A loaded tagged resident missing from the save is adopted before new people arrive.

## Specialist trade catalog

Each offer has 16 uses before restocking. Buying an item row pays one emerald; sales show quantities and emerald prices. Trading uses abstract shop supplies, leaving player chests and one-time structure loot untouched.

| Job | Buildings | Buys | Sells |
| --- | --- | --- | --- |
| Baker | Bakery | 20 wheat | 6 bread (1 emeralds); 12 cookie (1 emeralds); 2 pumpkin pie (1 emeralds); 1 cake (4 emeralds) |
| Miller | Windmill | 20 wheat; 32 wheat seeds | 6 bread (1 emeralds); 2 hay block (1 emeralds); 6 pumpkin seeds (1 emeralds) |
| Carpenter | Sawmill | 32 stick | 1 chest (2 emeralds); 1 barrel (2 emeralds); 1 crafting table (1 emeralds); 1 wooden axe (1 emeralds) |
| Gardener | Greenhouse, Garden house | 24 wheat seeds | 6 bone meal (1 emeralds); 3 flower pot (1 emeralds); 6 melon seeds (1 emeralds); 1 composter (2 emeralds) |
| Herbalist | Greenhouse, Doctor's clinic | 12 brown mushroom; 12 red mushroom | 2 honey bottle (3 emeralds); 8 sugar (1 emeralds); 6 glass bottle (1 emeralds) |
| Healer | Doctor's clinic | 4 honey bottle | 1 golden apple (8 emeralds); 1 honey bottle (2 emeralds); 4 bread (1 emeralds); 3 white wool (1 emeralds) |
| Cook | Village inn, Juice house, Restaurant | 26 potato; 22 carrot | 3 cooked beef (2 emeralds); 4 cooked chicken (2 emeralds); 6 baked potato (1 emeralds) |
| Innkeeper | Village inn, Juice house | 20 wheat | 5 bread (1 emeralds); 3 cooked porkchop (2 emeralds); 1 white bed (4 emeralds); 2 lantern (3 emeralds) |
| Teacher | School | 24 paper; 12 book | 3 book (2 emeralds); 4 feather (1 emeralds); 1 bookshelf (4 emeralds) |
| Archivist | Library | 24 paper; 12 ink sac | 3 book (2 emeralds); 1 bookshelf (4 emeralds); 1 compass (4 emeralds) |
| Courier | Post office | 24 paper; 16 feather | 1 compass (4 emeralds); 1 lead (3 emeralds); 5 bread (1 emeralds) |
| Stablehand | Animal stable | 20 wheat; 6 leather | 1 lead (3 emeralds); 2 hay block (1 emeralds); 1 leather horse armor (6 emeralds) |
| Astronomer | Observatory | 12 amethyst shard; 24 paper | 1 spyglass (6 emeralds); 1 clock (5 emeralds); 1 compass (4 emeralds) |
| Miner | Blacksmith, Repair shop | 16 coal; 8 raw iron | 1 iron pickaxe (4 emeralds); 16 torch (1 emeralds); 1 stone pickaxe (1 emeralds) |
| Engineer | Repair shop, Sawmill | 6 iron ingot; 16 redstone | 8 item pipe (2 emeralds); 8 quarry frame (1 emeralds); 1 piston (4 emeralds) |
| Town Clerk | Town hall | 24 paper; 12 book | 3 book (2 emeralds); 1 clock (5 emeralds); 2 lantern (3 emeralds) |
| Pet Keeper | Pet store, Kennel | 16 bone; 6 leather | 1 lead (3 emeralds); 4 cod (1 emeralds); 4 salmon (1 emeralds) |
| Bath Attendant | Bathhouse | 18 white wool | 3 white wool (1 emeralds); 1 bucket (3 emeralds); 6 glass bottle (1 emeralds); 1 honey bottle (2 emeralds) |
| Quartermaster | Armory | 6 iron ingot; 16 coal | 1 shield (5 emeralds); 16 arrow (1 emeralds); 1 iron helmet (5 emeralds) |
| Storekeeper | Granary | 20 wheat; 26 potato | 2 hay block (1 emeralds); 1 chest (2 emeralds); 5 bread (1 emeralds) |

Citizens can also take familiar blacksmith, repairer, fletcher, tailor, librarian, farmer, cleric, armorer and trader jobs through nine additional trade profiles. Fresh ordinary workers still use their established native/merchant behavior; existing villagers are not converted into a new entity or given replacement trades. Vacancy and housing determine who can be hired.

## Daily life and limits

Specialists seek role fixtures during the day, gathering points in the evening and nearby beds at night. Their native navigation searches for nearby block types; planning addresses do not force exact bed ownership or exact path destinations. Custom specialists approach beds but do not use the vanilla-only sleep goal. Ordinary villagers retain native sleeping/breeding/POI behavior. No teleport commuting is used.

A specialist can restock once per Minecraft day during work hours when their assigned work fixture is intact and loaded. The restock day is saved on the entity before resupply. Profession tables persist across reload; repeated surveys never deliberately reset trades. Stock availability depends on an intact loaded worksite, independently of approximate native path selection. Blocked doors/paths can still prevent visible commuting. Individual travel, masks, native stock behavior and performance require real Minecraft, Android and Xbox acceptance.

New logical job slots are appended alongside existing numeric slots using stable `role:<job>` IDs. No structure blocks, rooms, loot claims or existing home/work addresses are replaced. Bed reservations and resident admission are planning records, not Minecraft POI ownership. Personal generated names follow job changes; player names are preserved.

Version 0.23 adds a loaded-area workforce alongside the established trade jobs: Mayor, Explorer, Road Builder, Pioneer, Rancher, Lumberjack, Arborist, Quarry Operator, Town Guard, Caravan Guard, Ranger and Raider. Managed farmers now maintain crop-specific fields; miners excavate lit tunnels using suitable real tools. Workers carry 16-slot native packs, draw from linked personal/communal chests, and share surplus without theft penalties. Every job has an original colored outfit and insignia. See [WORKFORCE.md](WORKFORCE.md) for supplies, mayor controls, road surveys, founding teams and limits. Abstract shop trades and autonomous builder credit remain separate from these physical supplies. Healers provide requested clinic treatment, free, up to four hearts with a 30-second patient cooldown at an intact attended clinic station. See [CLINICS.md](CLINICS.md). Teaching classes and pet sales as spawned animals are not implemented.
