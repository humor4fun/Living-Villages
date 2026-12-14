// New geometry uses versioned variant IDs. Historical plans remain readable.
export const HOUSE_STYLES={
  house_timber:"Timber-frame house",house_stone:"Stone house",house_townhouse:"Townhouse",
  house_courtyard:"Courtyard house",house_chalet:"Chalet",house_farmhouse:"Farmhouse",
  house_garden:"Garden house",house_tower:"Tower house",house_hillside:"Hillside house",house_modern:"Modern house"
};
export const NEW_TYPES={
  church:"Church",cathedral:"Cathedral",castle:"Castle",spire:"Spire",apartment:"Apartment building",
  school:"School",tavern:"Tavern",restaurant:"Restaurant",library:"Library",pet_store:"Pet store",kennel:"Kennel",
  doctor:"Doctor's clinic",hut:"Hut",shed:"Shed",...HOUSE_STYLES,mini_mansion:"Mini-mansion",mansion:"Mansion"
};
export const EXPANSION_VARIANTS={
  cottage:["parlor","gable","terrace"],market:["bazaar"],inn:["coaching"],enchanter:["observatory"],trader:["arcade"],
  blacksmith:["foundry"],repair:["courtyard_shop"],fletcher:["range"],tailor:["cloth_hall"],well:["garden_well"],
  guard_station:["border_fort"],lookout:["beacon"],armory:["vault"],town_square:["garden_square"],
  church:["chapel","bell_church","cloister"],cathedral:["basilica","cruciform","twin_spires"],
  castle:["courtyard_keep","citadel","viking_hold","border_castle","palace_fort"],spire:["wizard","astronomer","stepped"],
  apartment:["walkup","gallery","courtyard_block"],school:["schoolhouse","academy","garden_school"],
  tavern:["taproom","beer_garden","roadside"],restaurant:["bistro","dining_hall","roof_terrace"],
  library:["reading_hall","stacked_archive","cloister_library"],pet_store:["pet_gallery","pet_courtyard","boarding_shop"],
  kennel:["kennel_row","exercise_yard","boarding_house"],doctor:["clinic","infirmary","herb_clinic"],
  hut:["round_hut","long_hut","raised_hut"],shed:["tool_shed","work_shed","garden_shed"],
  ...Object.fromEntries(Object.keys(HOUSE_STYLES).map(id=>[id,["low","tall","cellar"]])),
  mini_mansion:["garden_villa","courtyard_manor","roof_garden_manor"],mansion:["grand_estate","courtyard_palace","sky_estate"]
};
export const DESIGN_LABELS={
  parlor:"Parlor cottage",gable:"Gabled cottage",terrace:"Terraced cottage",bazaar:"Covered bazaar",coaching:"Coaching inn",
  observatory:"Enchanter's observatory",arcade:"Trading arcade",foundry:"Courtyard foundry",courtyard_shop:"Courtyard repair shop",
  range:"Fletcher's range",cloth_hall:"Cloth hall",garden_well:"Garden well",border_fort:"Border fort",beacon:"Beacon lookout",
  vault:"Vault armory",garden_square:"Garden square",chapel:"Village chapel",bell_church:"Bell-tower church",cloister:"Cloister church",
  basilica:"Basilica",cruciform:"Cruciform cathedral",twin_spires:"Twin-spire cathedral",courtyard_keep:"Courtyard keep",
  citadel:"Layered citadel",viking_hold:"Viking great-hall hold",border_castle:"Border castle",palace_fort:"Palace fortress",
  wizard:"Wizard's spire",astronomer:"Astronomer's spire",stepped:"Stepped spire",walkup:"Walk-up apartments",
  gallery:"Gallery apartments",courtyard_block:"Courtyard apartments",schoolhouse:"Village schoolhouse",academy:"Two-story academy",
  garden_school:"Garden school",taproom:"Timber taproom",beer_garden:"Beer-garden tavern",roadside:"Roadside tavern",
  bistro:"Village bistro",dining_hall:"Grand dining hall",roof_terrace:"Terrace restaurant",reading_hall:"Reading hall",
  stacked_archive:"Stacked archive",cloister_library:"Cloister library",pet_gallery:"Pet gallery",pet_courtyard:"Pet courtyard",
  boarding_shop:"Boarding shop",kennel_row:"Kennel row",exercise_yard:"Exercise-yard kennel",boarding_house:"Boarding house",
  clinic:"Village clinic",infirmary:"Town infirmary",herb_clinic:"Herb-garden clinic",round_hut:"Chamfered hut",
  long_hut:"Long hut",raised_hut:"Raised hut",tool_shed:"Tool shed",work_shed:"Workshop shed",garden_shed:"Garden shed",
  low:"Low-rise design",tall:"Tall design",cellar:"Basement design",garden_villa:"Garden villa",courtyard_manor:"Courtyard manor",
  roof_garden_manor:"Roof-garden manor",grand_estate:"Grand estate",courtyard_palace:"Courtyard palace",sky_estate:"Sky estate"
};
export const MAX_PLAN_CELLS=90000;
