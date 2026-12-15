import {MEGA_TYPES,MEGA_VARIANTS,MEGA_LABELS} from "./mega-catalog.js";
// New geometry uses versioned variant IDs. Historical plans remain readable.
export const HOUSE_STYLES={
  house_timber:"Timber-frame house",house_stone:"Stone house",house_townhouse:"Townhouse",
  house_courtyard:"Courtyard house",house_chalet:"Chalet",house_farmhouse:"Farmhouse",
  house_garden:"Garden house",house_tower:"Tower house",house_hillside:"Hillside house",house_modern:"Modern house"
};
export const COMMUNITY_TYPES={bakery:"Bakery",granary:"Granary",windmill:"Windmill",sawmill:"Sawmill",greenhouse:"Greenhouse",bathhouse:"Bathhouse",town_hall:"Town hall",post_office:"Post office",stable:"Animal stable",observatory:"Observatory"};
export const COMMUNITY_VARIANTS={
  bakery:["hearth_bakery","bakers_home","bread_court"],granary:["raised_granary","grain_exchange","silo_house"],
  windmill:["post_mill","tower_mill","sail_mill"],sawmill:["timber_yard","sawyer_loft","lumber_court"],
  greenhouse:["glasshouse","winter_garden","conservatory"],bathhouse:["village_baths","bath_lodge","spa_court"],
  town_hall:["council_hall","guild_hall","assembly_court"],post_office:["postal_cottage","sorting_house","courier_court"],
  stable:["pony_barn","coach_stables","riding_court"],observatory:["sky_dome","star_tower","sky_terrace"]
};
export const NEW_TYPES={
  bunker:"Underground bunker",survival_vault:"Survival vault",moated_fortress:"Moated fortress",
  church:"Church",cathedral:"Cathedral",castle:"Castle",spire:"Spire",apartment:"Apartment building",
  school:"School",tavern:"Juice house",restaurant:"Restaurant",library:"Library",pet_store:"Pet store",kennel:"Kennel",
  doctor:"Doctor's clinic",hut:"Hut",shed:"Shed",...HOUSE_STYLES,mini_mansion:"Mini-mansion",mansion:"Mansion",...COMMUNITY_TYPES,...MEGA_TYPES
};
export const RETIRED_CASTLES=["courtyard_keep","citadel","viking_hold","border_castle","palace_fort"];
export const SPIRAL_CASTLES=["spiral_keep","spiral_citadel","spiral_viking_hold","spiral_border_castle","spiral_palace_fort"];
export const EXPANSION_VARIANTS={
  bunker:["buried_shelter","long_supply_bunker","deep_command_bunker"],
  survival_vault:["seed_vault","community_refuge","deep_archive_vault"],
  moated_fortress:["water_ring_hall","garden_citadel","twin_bridge_refuge"],
  ...COMMUNITY_VARIANTS,...MEGA_VARIANTS,
  cottage:["parlor","gable","terrace"],market:["bazaar"],inn:["coaching"],enchanter:["observatory"],trader:["arcade"],
  blacksmith:["foundry"],repair:["courtyard_shop"],fletcher:["range"],tailor:["cloth_hall"],well:["garden_well"],
  guard_station:["border_fort"],lookout:["beacon","spiral_watch"],armory:["vault"],town_square:["garden_square"],
  church:["chapel","bell_church","cloister"],cathedral:["basilica","cruciform","twin_spires"],
  castle:[...RETIRED_CASTLES,...SPIRAL_CASTLES],spire:["wizard","astronomer","stepped","sky_spiral"],
  apartment:["walkup","gallery","courtyard_block"],school:["schoolhouse","academy","garden_school"],
  tavern:["taproom","beer_garden","roadside"],restaurant:["bistro","dining_hall","roof_terrace"],
  library:["reading_hall","stacked_archive","cloister_library"],pet_store:["pet_gallery","pet_courtyard","boarding_shop"],
  kennel:["kennel_row","exercise_yard","boarding_house"],doctor:["clinic","infirmary","herb_clinic"],
  hut:["round_hut","long_hut","raised_hut"],shed:["tool_shed","work_shed","garden_shed"],
  ...Object.fromEntries(Object.keys(HOUSE_STYLES).map(id=>[id,["low","tall","cellar"]])),
  mini_mansion:["garden_villa","courtyard_manor","roof_garden_manor"],mansion:["grand_estate","courtyard_palace","sky_estate"]
};
export const DESIGN_LABELS={
  buried_shelter:"Buried shelter",long_supply_bunker:"Long supply bunker",deep_command_bunker:"Deep command bunker",
  seed_vault:"Seed preservation vault",community_refuge:"Community survival refuge",deep_archive_vault:"Deep archive vault",
  water_ring_hall:"Water-ring hall",garden_citadel:"Garden citadel",twin_bridge_refuge:"Twin-bridge refuge",
  ...MEGA_LABELS,
  spiral_watch:"Spiral watchtower",sky_spiral:"Sky-stair spire",spiral_keep:"Spiral courtyard keep",spiral_citadel:"Spiral citadel",spiral_viking_hold:"Spiral great-hall hold",spiral_border_castle:"Spiral border castle",spiral_palace_fort:"Spiral palace fortress",
  hearth_bakery:"Hearth bakery",bakers_home:"Baker’s townhouse",bread_court:"Bread courtyard",raised_granary:"Raised granary",grain_exchange:"Grain exchange",silo_house:"Silo house",
  post_mill:"Post windmill",tower_mill:"Tower windmill",sail_mill:"Sail windmill",timber_yard:"Timber yard",sawyer_loft:"Sawyer’s loft",lumber_court:"Lumber courtyard",
  glasshouse:"Village glasshouse",winter_garden:"Winter garden",conservatory:"Courtyard conservatory",village_baths:"Village baths",bath_lodge:"Bath lodge",spa_court:"Spa courtyard",
  council_hall:"Council hall",guild_hall:"Guild hall",assembly_court:"Assembly courtyard",postal_cottage:"Postal cottage",sorting_house:"Sorting house",courier_court:"Courier courtyard",
  pony_barn:"Pony barn",coach_stables:"Coach stables",riding_court:"Riding courtyard",sky_dome:"Sky dome",star_tower:"Star tower",sky_terrace:"Sky terrace",
  parlor:"Parlor cottage",gable:"Gabled cottage",terrace:"Terraced cottage",bazaar:"Covered bazaar",coaching:"Coaching inn",
  observatory:"Enchanter's observatory",arcade:"Trading arcade",foundry:"Courtyard foundry",courtyard_shop:"Courtyard repair shop",
  range:"Fletcher's range",cloth_hall:"Cloth hall",garden_well:"Garden well",border_fort:"Border fort",beacon:"Beacon lookout",
  vault:"Vault armory",garden_square:"Garden square",chapel:"Village chapel",bell_church:"Bell-tower church",cloister:"Cloister church",
  basilica:"Basilica",cruciform:"Cruciform cathedral",twin_spires:"Twin-spire cathedral",courtyard_keep:"Courtyard keep",
  citadel:"Layered citadel",viking_hold:"Viking great-hall hold",border_castle:"Border castle",palace_fort:"Palace fortress",
  wizard:"Wizard's spire",astronomer:"Astronomer's spire",stepped:"Stepped spire",walkup:"Walk-up apartments",
  gallery:"Gallery apartments",courtyard_block:"Courtyard apartments",schoolhouse:"Village schoolhouse",academy:"Two-story academy",
  garden_school:"Garden school",taproom:"Timber refreshment hall",beer_garden:"Orchard juice garden",roadside:"Roadside juice house",
  bistro:"Village bistro",dining_hall:"Grand dining hall",roof_terrace:"Terrace restaurant",reading_hall:"Reading hall",
  stacked_archive:"Stacked archive",cloister_library:"Cloister library",pet_gallery:"Pet gallery",pet_courtyard:"Pet courtyard",
  boarding_shop:"Boarding shop",kennel_row:"Kennel row",exercise_yard:"Exercise-yard kennel",boarding_house:"Boarding house",
  clinic:"Village clinic",infirmary:"Town infirmary",herb_clinic:"Herb-garden clinic",round_hut:"Chamfered hut",
  long_hut:"Long hut",raised_hut:"Raised hut",tool_shed:"Tool shed",work_shed:"Workshop shed",garden_shed:"Garden shed",
  low:"Low-rise design",tall:"Tall design",cellar:"Basement design",garden_villa:"Garden villa",courtyard_manor:"Courtyard manor",
  roof_garden_manor:"Roof-garden manor",grand_estate:"Grand estate",courtyard_palace:"Courtyard palace",sky_estate:"Sky estate"
};
export const MAX_PLAN_CELLS=90000;
