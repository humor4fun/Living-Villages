// Generated from tracked implementation plans. These proposed services are NOT runtime implementations.
export const SUPPLY_PLANS=[
  {
    "key": "building:cottage",
    "group": "food",
    "title": "[Building] Family cottage: Household pantry and supply requests",
    "summary": "Give each housed household a real pantry and visible basic food orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Food from communal or linked stores",
      "Player-approved household stock targets"
    ],
    "outputs": [
      "Stocked household pantry",
      "Shortage requests and surplus returns"
    ],
    "staff": [
      "storekeeper"
    ],
    "equipment": [
      "Assigned household chest or barrel"
    ],
    "issue": 86
  },
  {
    "key": "building:market",
    "group": "logistics",
    "title": "[Building] Market stalls: Shortage board, surplus and local orders",
    "summary": "Make the market a stock-backed meeting point for local supply and demand. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real seller surplus",
      "Buyer-held payment or player-approved material requests"
    ],
    "outputs": [
      "Funded local orders",
      "Completed item transfers and shortage notices"
    ],
    "staff": [
      "trader",
      "clerk",
      "storekeeper"
    ],
    "equipment": [
      "Intact market counter",
      "Linked buyer and seller stores"
    ],
    "issue": 87
  },
  {
    "key": "building:inn",
    "group": "logistics",
    "title": "[Building] Village inn: Lodging, meals and resupply",
    "summary": "Reserve real beds and prepare food and travel supplies for existing visitors and workers. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Available intact beds",
      "Actual meal ingredients and travel stock"
    ],
    "outputs": [
      "Temporary lodging reservations",
      "Cooked meals and accounted travel kits"
    ],
    "staff": [
      "innkeeper",
      "cook",
      "storekeeper"
    ],
    "equipment": [
      "Intact beds and kitchen station",
      "Pantry and loading store"
    ],
    "issue": 88
  },
  {
    "key": "building:enchanter",
    "group": "materials",
    "title": "[Building] Enchanter's lodge: Player-funded enchantment service",
    "summary": "Offer explicit enchantment work using actual equipment, experience, lapis and books. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Eligible native item or book",
      "Real lapis and explicitly supplied experience or payment"
    ],
    "outputs": [
      "Same item with selected supported enchantment",
      "Unused materials and a completion receipt"
    ],
    "staff": [
      "librarian",
      "cleric"
    ],
    "equipment": [
      "Intact enchanting equipment",
      "Safe native-item custody"
    ],
    "issue": 89
  },
  {
    "key": "building:trader",
    "group": "logistics",
    "title": "[Building] Trader: Stock-backed imports, exports and caravans",
    "summary": "Connect settlement shortages to real stock in other settlements or identifiable merchant cargo. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Seller stock and buyer payment",
      "Surveyed route and available transport crew"
    ],
    "outputs": [
      "Delivered imports or exports",
      "Trade contracts and delivery receipts"
    ],
    "staff": [
      "trader",
      "caravan_guard",
      "clerk"
    ],
    "equipment": [
      "Intact trade counter",
      "Loading stores and pack capacity"
    ],
    "issue": 90
  },
  {
    "key": "building:blacksmith",
    "group": "materials",
    "title": "[Building] Blacksmith: Smelting, tools and machine parts",
    "summary": "Run a supplied forge for real smelting and metalwork orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Raw ore or metal ingredients",
      "Actual supported furnace fuel and recipe materials"
    ],
    "outputs": [
      "Smelted metal",
      "Crafted tools and supported machine components"
    ],
    "staff": [
      "blacksmith",
      "miner"
    ],
    "equipment": [
      "Intact furnace or blast furnace",
      "Anvil or smithing station and stores"
    ],
    "issue": 91
  },
  {
    "key": "building:repair",
    "group": "materials",
    "title": "[Building] Repair shop: Repair existing equipment",
    "summary": "Repair the actual supplied item while retaining its identity, name, enchantments and other native metadata. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Player- or worker-owned damaged item",
      "Explicit repair materials and any declared payment"
    ],
    "outputs": [
      "The same repaired native item",
      "Accounted unused repair materials"
    ],
    "staff": [
      "repairer"
    ],
    "equipment": [
      "Intact supported repair station",
      "Safe native-item custody store"
    ],
    "issue": 92
  },
  {
    "key": "building:fletcher",
    "group": "materials",
    "title": "[Building] Fletcher: Ammunition and weapon production",
    "summary": "Produce real ammunition and bows or crossbows and maintain requested reserves. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Sticks, flint, feathers, string and metal as required",
      "Player-set ammunition targets"
    ],
    "outputs": [
      "Recipe-accounted arrows, bows and crossbows",
      "Guard resupply orders"
    ],
    "staff": [
      "fletcher",
      "quartermaster"
    ],
    "equipment": [
      "Intact fletching table",
      "Material and output stores"
    ],
    "issue": 93
  },
  {
    "key": "building:tailor",
    "group": "textiles",
    "title": "[Building] Tailor: Textiles, bedding, banners and bandages",
    "summary": "Produce useful textiles and medical consumables from supplied fibers and dyes. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Wool, string, dyes and other defined recipe ingredients",
      "Funded clothing, bedding or medical orders"
    ],
    "outputs": [
      "Beds, banners and supported clothing",
      "Defined bandage items or counted medical kits"
    ],
    "staff": [
      "tailor"
    ],
    "equipment": [
      "Intact loom and crafting station",
      "Dye, textile and output stores"
    ],
    "issue": 94
  },
  {
    "key": "building:well",
    "group": "logistics",
    "title": "[Building] Village well: Water collection and delivery",
    "summary": "Supply real water delivery orders with explicit bucket custody. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Reachable valid water source",
      "Real empty buckets or other defined water containers"
    ],
    "outputs": [
      "Filled water containers",
      "Delivered water requests and returned containers"
    ],
    "staff": [
      "storekeeper"
    ],
    "equipment": [
      "Intact accessible well source",
      "Water dispatch store"
    ],
    "issue": 95
  },
  {
    "key": "building:guard_station",
    "group": "defense",
    "title": "[Building] Guard station: Patrol, escort and resupply dispatch",
    "summary": "Organize real guards into patrol and escort shifts supplied from local stock. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing available guards",
      "Actual food, ammunition and equipment"
    ],
    "outputs": [
      "Assigned patrol or escort routes",
      "Resupply and shift records"
    ],
    "staff": [
      "town_guard",
      "caravan_guard",
      "quartermaster"
    ],
    "equipment": [
      "Intact guard post",
      "Armory or linked supply store"
    ],
    "issue": 96
  },
  {
    "key": "building:lookout",
    "group": "defense",
    "title": "[Building] Lookout tower: Threat and caravan observation",
    "summary": "Produce sourced reports of visible threats and approaching caravans. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing observer or guard",
      "Observed loaded events and optional report-copy materials"
    ],
    "outputs": [
      "Dated threat notices",
      "Caravan approach reports and dispatch requests"
    ],
    "staff": [
      "ranger",
      "town_guard",
      "explorer"
    ],
    "equipment": [
      "Accessible observation position",
      "Intact reporting station"
    ],
    "issue": 97
  },
  {
    "key": "building:wall",
    "group": "defense",
    "title": "[Building] Defensive wall: Maintained gates and patrol circuit",
    "summary": "Maintain defined wall and gate segments and organize accessible defensive patrols. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual repair materials and tools",
      "Assigned patrol or gate orders"
    ],
    "outputs": [
      "Repaired authored damage where commissioned",
      "Working gate and patrol status"
    ],
    "staff": [
      "town_guard",
      "road_builder"
    ],
    "equipment": [
      "Registered original wall cells and gates",
      "Maintenance supply store"
    ],
    "issue": 98
  },
  {
    "key": "building:armory",
    "group": "defense",
    "title": "[Building] Armory: Equipment manufacture, issue and return",
    "summary": "Stock and issue real military equipment with native-item custody. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual weapons, armor, ammunition or manufacture inputs",
      "Named guard equipment requests"
    ],
    "outputs": [
      "Issued gear",
      "Returned equipment, reserve counts and repair requests"
    ],
    "staff": [
      "armorer",
      "quartermaster",
      "fletcher"
    ],
    "equipment": [
      "Intact armor or smithing equipment",
      "Securely tracked but player-accessible stores"
    ],
    "issue": 99
  },
  {
    "key": "building:town_square",
    "group": "civic",
    "title": "[Building] Town square: Recruitment meetings and public orders",
    "summary": "Host real recruitment and trading meetings and expose settlement public work requests. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing eligible travelers or spare-housing recruitment opportunities",
      "Actual event supplies and funded trade orders"
    ],
    "outputs": [
      "Assigned recruitment meetings",
      "Public work board and completed exchanges"
    ],
    "staff": [
      "mayor",
      "trader",
      "clerk"
    ],
    "equipment": [
      "Accessible gathering point",
      "Public notice and order interface"
    ],
    "issue": 100
  },
  {
    "key": "building:bunker",
    "group": "defense",
    "title": "[Building] Underground bunker: Emergency stores and player shelter",
    "summary": "Maintain emergency supplies and explicit shelter logistics without treating bunker beds as ordinary automatic housing. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real emergency food, tools and medical supplies",
      "Authorized occupants or emergency work orders"
    ],
    "outputs": [
      "Stocked emergency reserve",
      "Shelter resupply and evacuation assistance requests"
    ],
    "staff": [
      "quartermaster",
      "storekeeper",
      "town_guard"
    ],
    "equipment": [
      "Intact accessible bunker stores",
      "Two usable access routes"
    ],
    "issue": 101
  },
  {
    "key": "building:survival_vault",
    "group": "defense",
    "title": "[Building] Survival vault: Seed, tool and rebuilding reserve",
    "summary": "Keep actual rebuilding and seed reserves and issue them through explicit recovery orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real seeds, tools, food and building materials",
      "Player-approved reserve targets and recovery requests"
    ],
    "outputs": [
      "Protected planning reservations",
      "Issued and returned recovery kits"
    ],
    "staff": [
      "quartermaster",
      "storekeeper",
      "farmer"
    ],
    "equipment": [
      "Intact vault storage",
      "Accessible issue point"
    ],
    "issue": 102
  },
  {
    "key": "building:moated_fortress",
    "group": "defense",
    "title": "[Building] Moated fortress: Fortified convoy depot and refuge",
    "summary": "Use the complete moated site as a stocked convoy depot and emergency refuge. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real convoy cargo, food and equipment",
      "Existing crews, refuge requests and route records"
    ],
    "outputs": [
      "Accounted convoy loading or unloading",
      "Temporary refuge reservations and resupply orders"
    ],
    "staff": [
      "quartermaster",
      "caravan_guard",
      "storekeeper"
    ],
    "equipment": [
      "Usable supported bridges and entrances",
      "Intact loading stores and refuge positions"
    ],
    "issue": 103
  },
  {
    "key": "building:church",
    "group": "civic",
    "title": "[Building] Church: Donations, community kitchen and relief",
    "summary": "Distribute donated real supplies through a staffed kitchen and relief queue. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Explicitly donated food, ingredients or relief goods",
      "Existing residents with supported relief needs"
    ],
    "outputs": [
      "Prepared community meals",
      "Accounted relief distributions"
    ],
    "staff": [
      "cleric",
      "cook",
      "clerk"
    ],
    "equipment": [
      "Intact kitchen or relief counter",
      "Clearly designated donation stores"
    ],
    "issue": 104
  },
  {
    "key": "building:cathedral",
    "group": "civic",
    "title": "[Building] Cathedral: Regional relief and gatherings",
    "summary": "Coordinate larger relief distributions, meals and temporary gatherings across settlements. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual donated regional relief stock",
      "Known recipient lists and transport routes"
    ],
    "outputs": [
      "Delivered relief packages",
      "Scheduled gatherings and temporary bed or meal requests"
    ],
    "staff": [
      "cleric",
      "clerk",
      "courier",
      "cook"
    ],
    "equipment": [
      "Intact relief station and kitchen",
      "Receiving and dispatch stores"
    ],
    "issue": 105
  },
  {
    "key": "building:castle",
    "group": "defense",
    "title": "[Building] Castle: Regional defence, training and logistics",
    "summary": "Coordinate guards, equipment and supported military training across connected settlements. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual military supplies and transport capacity",
      "Existing guard roster and funded training orders"
    ],
    "outputs": [
      "Regional patrol and escort orders",
      "Qualified guards and delivered equipment"
    ],
    "staff": [
      "mayor",
      "town_guard",
      "quartermaster",
      "teacher"
    ],
    "equipment": [
      "Intact command and training stations",
      "Armory and dispatch stores"
    ],
    "issue": 106
  },
  {
    "key": "building:spire",
    "group": "defense",
    "title": "[Building] Spire: Enchanting, navigation and research hub",
    "summary": "Combine supported enchanting, navigation and research services at intact spire stations. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual books, lapis, XP and chart materials as appropriate",
      "Sourced observations or eligible native equipment"
    ],
    "outputs": [
      "Supported enchantments",
      "Material-backed charts and research records"
    ],
    "staff": [
      "librarian",
      "cleric",
      "astronomer"
    ],
    "equipment": [
      "Intact enchanting and writing stations",
      "Native-item custody and record stores"
    ],
    "issue": 107
  },
  {
    "key": "building:apartment",
    "group": "civic",
    "title": "[Building] Apartment building: Shared kitchens and worker lodging",
    "summary": "Coordinate shared kitchens and temporary worker lodging without double-booking resident homes. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual meal ingredients",
      "Existing worker lodging requests"
    ],
    "outputs": [
      "Prepared meals",
      "Tracked bed reservations and supply orders"
    ],
    "staff": [
      "innkeeper",
      "cook",
      "storekeeper"
    ],
    "equipment": [
      "Intact beds",
      "Shared kitchen station and pantry"
    ],
    "issue": 108
  },
  {
    "key": "building:school",
    "group": "civic",
    "title": "[Building] School: Apprenticeships and advanced job training",
    "summary": "Train existing residents for advanced work using real teachers, tools and training supplies. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing apprentice and available teacher",
      "Books, practice materials and role-specific equipment"
    ],
    "outputs": [
      "Persistent completed training record",
      "Qualified worker and returned reusable equipment"
    ],
    "staff": [
      "teacher"
    ],
    "equipment": [
      "Intact classroom and teaching station",
      "Training supply store"
    ],
    "issue": 109
  },
  {
    "key": "building:tavern",
    "group": "food",
    "title": "[Building] Juice house: Fruit refreshments and snack orders",
    "summary": "Give the public Juice house real fruit-based refreshments and snacks while preserving legacy internal identifiers. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Fruit, honey, water or other explicitly defined recipe ingredients",
      "Reusable bottles or cups if the recipe uses them"
    ],
    "outputs": [
      "Defined non-alcoholic refreshments",
      "Accounted snack and travel drink orders"
    ],
    "staff": [
      "innkeeper",
      "cook"
    ],
    "equipment": [
      "Intact refreshment preparation station",
      "Ingredient and serving stores"
    ],
    "issue": 110
  },
  {
    "key": "building:restaurant",
    "group": "food",
    "title": "[Building] Restaurant: Meals, lunches and expedition rations",
    "summary": "Prepare real menu orders and packed meals for residents and work crews. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual recipe ingredients and fuel",
      "Funded customer orders or player-approved worker meal requests"
    ],
    "outputs": [
      "Cooked menu dishes",
      "Lunches and expedition ration kits"
    ],
    "staff": [
      "cook",
      "innkeeper"
    ],
    "equipment": [
      "Intact kitchen and serving counter",
      "Ingredient and output stores"
    ],
    "issue": 111
  },
  {
    "key": "building:library",
    "group": "civic",
    "title": "[Building] Library: Research, maps and manuals",
    "summary": "Provide material-backed reference copies, mapped knowledge and supported work manuals. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual books, paper and ink",
      "Already discovered records and qualified research work"
    ],
    "outputs": [
      "Physical maps or manuals",
      "Persistent supported research or route records"
    ],
    "staff": [
      "librarian",
      "archivist"
    ],
    "equipment": [
      "Intact lectern, bookshelves and writing station",
      "Record and material store"
    ],
    "issue": 112
  },
  {
    "key": "building:pet_store",
    "group": "civic",
    "title": "[Building] Pet store: Adoption of existing animals",
    "summary": "Arrange care and adoption of identifiable existing animals instead of spawning a free pet. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "An existing eligible animal with valid ownership or rescue provenance",
      "Actual food, lead and adoption supplies"
    ],
    "outputs": [
      "Transferred or newly established pet ownership",
      "Animal care and adoption records"
    ],
    "staff": [
      "petkeeper"
    ],
    "equipment": [
      "Safe animal enclosure",
      "Feed store and accessible service point"
    ],
    "issue": 113
  },
  {
    "key": "building:kennel",
    "group": "civic",
    "title": "[Building] Kennel: Dog boarding, feeding and training",
    "summary": "Board and care for existing dogs and provide explicit supported training tasks. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing dog and owner authorization",
      "Real food and defined training supplies"
    ],
    "outputs": [
      "Fed and boarded dog",
      "Persistent training or escort assignment where implemented"
    ],
    "staff": [
      "petkeeper"
    ],
    "equipment": [
      "Safe kennel positions",
      "Feed and equipment store"
    ],
    "issue": 114
  },
  {
    "key": "building:doctor",
    "group": "medicine",
    "title": "[Building] Doctor's clinic: Resident care and medicine preparation",
    "summary": "Extend existing requested basic clinic healing to resident and guard care, real medicine and packed medical kits. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual supported medicine ingredients and kit materials",
      "Injured resident or guard with a valid care request"
    ],
    "outputs": [
      "Supported treatment",
      "Recipe-accounted medicine and medical kits"
    ],
    "staff": [
      "healer",
      "herbalist"
    ],
    "equipment": [
      "Intact ward or consulting station",
      "Medicine store and safe treatment position"
    ],
    "issue": 115
  },
  {
    "key": "building:hut",
    "group": "logistics",
    "title": "[Building] Hut: Remote crew lodging and resupply",
    "summary": "Make a hut a small remote work lodging and supply stop. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing crew members",
      "Food, torches and spare tools supplied by a store"
    ],
    "outputs": [
      "Reserved overnight beds",
      "Requested expedition resupply"
    ],
    "staff": [
      "innkeeper",
      "storekeeper"
    ],
    "equipment": [
      "Intact hut beds",
      "Linked supply barrel"
    ],
    "issue": 116
  },
  {
    "key": "building:shed",
    "group": "materials",
    "title": "[Building] Shed: Tool issue, return and supply",
    "summary": "Make a shed a real tool depot for local crews. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing usable tools and spare materials",
      "Named worker equipment requests"
    ],
    "outputs": [
      "Issued tools with custody records",
      "Returned equipment and repair or restock requests"
    ],
    "staff": [
      "quartermaster",
      "storekeeper"
    ],
    "equipment": [
      "Accessible shed containers",
      "Safe issue and return point"
    ],
    "issue": 117
  },
  {
    "key": "building:house_timber",
    "group": "materials",
    "title": "[Building] Timber-frame house: Small household carpentry",
    "summary": "Support a resident carpentry workshop in a timber home. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real logs or planks",
      "Selected furniture or storage work order"
    ],
    "outputs": [
      "Recipe-accounted chests, barrels, doors or components"
    ],
    "staff": [
      "carpenter"
    ],
    "equipment": [
      "Intact crafting or smithing station",
      "Workshop supply and output containers"
    ],
    "issue": 118
  },
  {
    "key": "building:house_stone",
    "group": "civic",
    "title": "[Building] Stone house: Displaced resident refuge",
    "summary": "Use spare stone-house beds and pantry stores to house displaced residents temporarily. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Displaced existing residents",
      "Real bedding and optional food supplies"
    ],
    "outputs": [
      "Temporary bed assignments",
      "Tracked return or rehousing requests"
    ],
    "staff": [
      "innkeeper",
      "clerk"
    ],
    "equipment": [
      "Intact spare beds",
      "Accessible refuge pantry"
    ],
    "issue": 119
  },
  {
    "key": "building:house_townhouse",
    "group": "civic",
    "title": "[Building] Townhouse: Street shop with household orders",
    "summary": "Combine a household with a small street-facing business supplied by real stock. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Player-selected supported shop recipe or service",
      "Real business stock and order payment"
    ],
    "outputs": [
      "Completed shop orders",
      "Separate household and business stock records"
    ],
    "staff": [
      "trader",
      "clerk"
    ],
    "equipment": [
      "Intact household beds",
      "Accessible shop counter and linked containers"
    ],
    "issue": 120
  },
  {
    "key": "building:house_courtyard",
    "group": "food",
    "title": "[Building] Courtyard house: Communal meal preparation",
    "summary": "Turn the courtyard into a shared meal preparation and distribution point. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual ingredients and fuel",
      "Meal portions requested by occupants or nearby workers"
    ],
    "outputs": [
      "Crafted or cooked meals",
      "Delivered lunch portions and unmet requests"
    ],
    "staff": [
      "cook",
      "storekeeper"
    ],
    "equipment": [
      "Intact cooking station",
      "Ingredient and serving stores"
    ],
    "issue": 121
  },
  {
    "key": "building:house_chalet",
    "group": "logistics",
    "title": "[Building] Chalet: Expedition lodging and packing",
    "summary": "Prepare real expedition kits and bed reservations at a chalet. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Approved expedition roster and route",
      "Food, torches, tools and pack supplies from stock"
    ],
    "outputs": [
      "Assigned overnight beds",
      "Packed and accounted expedition kits"
    ],
    "staff": [
      "innkeeper",
      "explorer",
      "storekeeper"
    ],
    "equipment": [
      "Intact beds",
      "Kit assembly chest or barrel"
    ],
    "issue": 122
  },
  {
    "key": "building:house_farmhouse",
    "group": "food",
    "title": "[Building] Farmhouse: Field coordination and seed reserve",
    "summary": "Coordinate assigned fields and maintain a real replanting seed reserve. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Harvested crops and seeds",
      "Selected field assignments and reserve targets"
    ],
    "outputs": [
      "Protected seed stock",
      "Crop and delivery work orders"
    ],
    "staff": [
      "farmer",
      "storekeeper"
    ],
    "equipment": [
      "Farmhouse seed store",
      "Field tools and intact assigned fields"
    ],
    "issue": 123
  },
  {
    "key": "building:house_garden",
    "group": "medicine",
    "title": "[Building] Garden house: Flowers, berries and herb supplies",
    "summary": "Use assigned household garden plots to supply flowers, berries and medicinal ingredients. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Seeds, saplings or actual plant starters",
      "Optional bone meal and appropriate tools"
    ],
    "outputs": [
      "Harvested flowers, berries and supported herbs",
      "Replanting reserves"
    ],
    "staff": [
      "gardener",
      "herbalist"
    ],
    "equipment": [
      "Designated garden plots",
      "Planting supplies and output store"
    ],
    "issue": 124
  },
  {
    "key": "building:house_tower",
    "group": "civic",
    "title": "[Building] Tower house: Route and observation records",
    "summary": "Use a tower home as a staffed observation and route-recording station. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Observed loaded terrain or completed scout reports",
      "Paper and ink for physical copies"
    ],
    "outputs": [
      "Dated route records",
      "Threat or caravan observation notices"
    ],
    "staff": [
      "explorer",
      "archivist"
    ],
    "equipment": [
      "Accessible observation point",
      "Intact writing station and record store"
    ],
    "issue": 125
  },
  {
    "key": "building:house_hillside",
    "group": "materials",
    "title": "[Building] Hillside house: Mining depot and safe entrance",
    "summary": "Make the hillside home a mining crew depot with real equipment and recovery stock. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Mining tools, food, torches and support supplies",
      "Harvested ore and stone"
    ],
    "outputs": [
      "Issued mining kits",
      "Sorted deliveries and safe-entrance reports"
    ],
    "staff": [
      "miner",
      "storekeeper"
    ],
    "equipment": [
      "Accessible depot containers",
      "Recorded mine entrance"
    ],
    "issue": 126
  },
  {
    "key": "building:house_modern",
    "group": "logistics",
    "title": "[Building] Modern house: Connected workshop and storage",
    "summary": "Connect a modern home workshop to real local logistics and machine services. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Supported machine or craft work orders",
      "Actual components, fuel and inventory stock"
    ],
    "outputs": [
      "Produced components",
      "Machine maintenance and delivery requests"
    ],
    "staff": [
      "engineer",
      "storekeeper"
    ],
    "equipment": [
      "Intact workshop station",
      "Explicitly linked machines and containers"
    ],
    "issue": 127
  },
  {
    "key": "building:mini_mansion",
    "group": "civic",
    "title": "[Building] Mini-mansion: Specialist workshop commissions",
    "summary": "Host a specialist workshop and player-funded patron commissions. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Explicit commission payment and real recipe materials",
      "Assigned qualified specialist"
    ],
    "outputs": [
      "Commissioned specialist goods",
      "Delivery and shortage records"
    ],
    "staff": [
      "clerk",
      "carpenter"
    ],
    "equipment": [
      "Player-selected supported specialist station",
      "Separate commission store"
    ],
    "issue": 128
  },
  {
    "key": "building:mansion",
    "group": "civic",
    "title": "[Building] Mansion: Estate workshops and delivery contracts",
    "summary": "Coordinate several real workshops and estate supply or delivery contracts. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual workshop inputs and buyer-funded contract payment",
      "Available specialist staff"
    ],
    "outputs": [
      "Finished commissioned goods",
      "Accounted multi-workshop deliveries"
    ],
    "staff": [
      "clerk",
      "storekeeper",
      "trader"
    ],
    "equipment": [
      "Registered intact workshop stations",
      "Estate stores and loading point"
    ],
    "issue": 129
  },
  {
    "key": "building:bakery",
    "group": "food",
    "title": "[Building] Bakery: Ingredient-backed baking orders",
    "summary": "Bake bread and supported pastries from real ingredients and fuel. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Recipe-specific wheat, sugar, eggs, milk or other ingredients",
      "Actual required fuel"
    ],
    "outputs": [
      "Bread and selected supported baked goods",
      "Bakery shortage and delivery orders"
    ],
    "staff": [
      "baker"
    ],
    "equipment": [
      "Intact baking or smoker station",
      "Ingredient and output stores"
    ],
    "issue": 130
  },
  {
    "key": "building:granary",
    "group": "food",
    "title": "[Building] Granary: Seed reserve and crop distribution",
    "summary": "Maintain real food and seed reserves and distribute agricultural surplus. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Harvested crops and seeds",
      "Player-configured reserve targets and delivery requests"
    ],
    "outputs": [
      "Reserved planting stock",
      "Accounted deliveries to mills, kitchens and households"
    ],
    "staff": [
      "storekeeper",
      "farmer"
    ],
    "equipment": [
      "Intact granary containers",
      "Accessible loading position"
    ],
    "issue": 131
  },
  {
    "key": "building:windmill",
    "group": "food",
    "title": "[Building] Windmill: Grain milling and flour supply",
    "summary": "Process real grain into a defined flour ingredient for baking. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual grain",
      "Declared milling maintenance or power inputs if required"
    ],
    "outputs": [
      "Defined flour item with real downstream baking recipes",
      "Tracked milling orders"
    ],
    "staff": [
      "miller"
    ],
    "equipment": [
      "Intact mill equipment",
      "Grain and flour stores"
    ],
    "issue": 132
  },
  {
    "key": "building:sawmill",
    "group": "materials",
    "title": "[Building] Sawmill: Timber processing and components",
    "summary": "Process supplied logs into real planks, sticks and supported components. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual logs or planks",
      "Defined tool wear or fuel if the chosen process needs it"
    ],
    "outputs": [
      "Recipe-accounted planks, sticks and wooden components"
    ],
    "staff": [
      "carpenter",
      "lumberjack",
      "engineer"
    ],
    "equipment": [
      "Intact sawmill workstation",
      "Input and output storage"
    ],
    "issue": 133
  },
  {
    "key": "building:greenhouse",
    "group": "food",
    "title": "[Building] Greenhouse: Nursery, herbs and starter plants",
    "summary": "Grow nursery plants and medicinal ingredients in assigned supported growing cells. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual seeds, saplings or plant starters",
      "Watering and optional growth supplies when used"
    ],
    "outputs": [
      "Mature plants, herbs and renewable planting stock"
    ],
    "staff": [
      "herbalist",
      "gardener",
      "arborist"
    ],
    "equipment": [
      "Designated greenhouse growing cells",
      "Supply and harvest store"
    ],
    "issue": 134
  },
  {
    "key": "building:bathhouse",
    "group": "medicine",
    "title": "[Building] Bathhouse: Supplied bathing and recovery",
    "summary": "Offer explicit recovery services backed by water and clean towel supplies. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real water source or delivered water",
      "Clean wool or defined towel items and any supported washing supplies"
    ],
    "outputs": [
      "Documented supported recovery effect",
      "Returned or washable used towels"
    ],
    "staff": [
      "bath_attendant"
    ],
    "equipment": [
      "Intact bath and changing facilities",
      "Water and linen supply store"
    ],
    "issue": 135
  },
  {
    "key": "building:town_hall",
    "group": "civic",
    "title": "[Building] Town hall: Priorities, budgets and public work orders",
    "summary": "Coordinate real settlement orders and player-approved emergency budgets. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Player-set priorities and stock targets",
      "Actual earmarked supplies or payments"
    ],
    "outputs": [
      "Ordered job queues",
      "Visible shortage, budget and completion ledgers"
    ],
    "staff": [
      "mayor",
      "clerk"
    ],
    "equipment": [
      "Intact administration station",
      "Explicit communal stores"
    ],
    "issue": 136
  },
  {
    "key": "building:post_office",
    "group": "logistics",
    "title": "[Building] Post office: Letters and real parcel delivery",
    "summary": "Create trackable letters and move actual parcels between named stores or recipients. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual letter materials or native parcel items",
      "Known recipient and supported route"
    ],
    "outputs": [
      "Delivered letters and parcels",
      "Delivery receipts and recoverable failed deliveries"
    ],
    "staff": [
      "courier",
      "clerk"
    ],
    "equipment": [
      "Intact posting station",
      "Native-item-preserving dispatch and receiving custody"
    ],
    "issue": 137
  },
  {
    "key": "building:stable",
    "group": "logistics",
    "title": "[Building] Animal stable: Pack animal preparation and care",
    "summary": "Feed and prepare existing pack animals and load actual expedition or caravan cargo. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it. Train existing pack animals through supplied attended sessions, preserving ownership and cargo.",
    "inputs": [
      "Existing owned or authorized pack animals",
      "Actual feed, leads and cargo"
    ],
    "outputs": [
      "Fed and prepared animals",
      "Accounted loaded or unloaded cargo"
    ],
    "staff": [
      "stablehand"
    ],
    "equipment": [
      "Safe stable positions",
      "Feed and loading stores"
    ],
    "issue": 138
  },
  {
    "key": "building:observatory",
    "group": "civic",
    "title": "[Building] Observatory: Navigation charts and survey reports",
    "summary": "Compile observed navigation and expedition information into useful charts. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Completed real scout or astronomical observations",
      "Paper, ink and supported map materials"
    ],
    "outputs": [
      "Dated navigation charts",
      "Explorer briefing and route reports"
    ],
    "staff": [
      "astronomer",
      "archivist",
      "explorer"
    ],
    "equipment": [
      "Accessible observation station",
      "Intact cartography or writing equipment"
    ],
    "issue": 139
  },
  {
    "key": "building:mega_eiffel",
    "group": "landmarks",
    "title": "[Building] Sky lattice monument: Visitor decks and supplied kiosks",
    "summary": "Host bounded visits to accessible observation decks and stock-backed deck kiosks. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing visitors with route and lodging needs",
      "Actual food, souvenir goods and buyer-held payment"
    ],
    "outputs": [
      "Scheduled deck visits",
      "Completed food or souvenir orders and visitor demand records"
    ],
    "staff": [
      "trader",
      "innkeeper",
      "clerk"
    ],
    "equipment": [
      "Accessible deck route",
      "Registered kiosk and supply stores"
    ],
    "issue": 140
  },
  {
    "key": "building:mega_sphinx",
    "group": "landmarks",
    "title": "[Building] Great guardian sphinx: Exploration exhibits and discovery briefs",
    "summary": "Present actual discovered sites and prepare supplied exploration briefings. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Verified explorer discoveries and records",
      "Paper, books, display goods and expedition supplies"
    ],
    "outputs": [
      "Sourced exploration exhibits",
      "Material-backed briefs and expedition requests"
    ],
    "staff": [
      "explorer",
      "archivist",
      "astronomer"
    ],
    "equipment": [
      "Intact exhibit and writing stations",
      "Record and expedition stores"
    ],
    "issue": 141
  },
  {
    "key": "building:mega_clock",
    "group": "landmarks",
    "title": "[Building] Grand bell clock tower: Shift, departure and event scheduling",
    "summary": "Coordinate supported worker shifts, caravan departures and funded events with a shared clock schedule. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Player-configured schedules",
      "Existing worker, route and event records"
    ],
    "outputs": [
      "Visible departure and shift notices",
      "Timed dispatch requests and attendance records"
    ],
    "staff": [
      "clerk",
      "mayor"
    ],
    "equipment": [
      "Intact scheduling station",
      "Known safe gathering point"
    ],
    "issue": 142
  },
  {
    "key": "building:mega_empire",
    "group": "landmarks",
    "title": "[Building] Empire skyline tower: Regional guild and wholesale orders",
    "summary": "Coordinate guild specializations and large stock-backed wholesale orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real workshop surplus and buyer-funded demand",
      "Available specialists and transport routes"
    ],
    "outputs": [
      "Wholesale commissions",
      "Accounted intersettlement deliveries"
    ],
    "staff": [
      "trader",
      "clerk",
      "storekeeper"
    ],
    "equipment": [
      "Intact guild counters",
      "Wholesale receiving and dispatch stores"
    ],
    "issue": 143
  },
  {
    "key": "building:mega_stadium",
    "group": "landmarks",
    "title": "[Building] Grand football stadium: Matches and event supply contracts",
    "summary": "Run bounded scheduled matches with real participants and supplied food, banners and equipment. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing willing participants and event schedule",
      "Real event equipment, food and banners",
      "Buyer-held budgets for visitor orders"
    ],
    "outputs": [
      "Visible match event and attendance",
      "Completed event supply and visitor purchase orders"
    ],
    "staff": [
      "clerk",
      "innkeeper",
      "cook",
      "tailor"
    ],
    "equipment": [
      "Accessible marked playing and viewing areas",
      "Event supply and serving stores"
    ],
    "issue": 144
  },
  {
    "key": "building:mega_pyramid",
    "group": "landmarks",
    "title": "[Building] Great pyramid monument: Excavation and collection exhibitions",
    "summary": "Commission real safe excavation and exhibit identifiable recovered collections. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Surveyed excavation site and worker tools",
      "Actual recovered objects and supplied exhibit materials"
    ],
    "outputs": [
      "Harvested excavation materials",
      "Provenance-labelled collections and exhibition visits"
    ],
    "staff": [
      "miner",
      "explorer",
      "archivist"
    ],
    "equipment": [
      "Safe designated excavation entrance",
      "Display custody and output stores"
    ],
    "issue": 145
  },
  {
    "key": "building:mega_colosseum",
    "group": "landmarks",
    "title": "[Building] Grand ring amphitheatre: Guard training and recruitment trials",
    "summary": "Host supported training trials and recruitment meetings for existing candidates. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing trainee and instructor",
      "Real practice equipment, food and training supplies"
    ],
    "outputs": [
      "Recorded training completion",
      "Recruitment offers constrained by housing and population"
    ],
    "staff": [
      "teacher",
      "town_guard",
      "quartermaster"
    ],
    "equipment": [
      "Accessible arena and training stations",
      "Equipment custody store"
    ],
    "issue": 146
  },
  {
    "key": "building:mega_parthenon",
    "group": "landmarks",
    "title": "[Building] High column temple: Donated community kitchen",
    "summary": "Operate a large donated-food kitchen with visible preparation and relief orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual donated food and ingredients",
      "Fuel and recipient meal requests"
    ],
    "outputs": [
      "Prepared community meals",
      "Exactly-once relief meal receipts"
    ],
    "staff": [
      "cook",
      "cleric",
      "storekeeper"
    ],
    "equipment": [
      "Intact kitchen and serving positions",
      "Designated donation and output stores"
    ],
    "issue": 147
  },
  {
    "key": "building:mega_pantheon",
    "group": "landmarks",
    "title": "[Building] Grand oculus rotunda: Regional assemblies and trade fairs",
    "summary": "Schedule regional meetings and stock-backed trade fairs for actual participants. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Known settlement representatives and routes",
      "Real stall stock, event supplies and buyer budgets"
    ],
    "outputs": [
      "Assembly records and approved work requests",
      "Completed fair exchanges and delivery orders"
    ],
    "staff": [
      "mayor",
      "clerk",
      "trader"
    ],
    "equipment": [
      "Accessible assembly and fair positions",
      "Registered stall stores"
    ],
    "issue": 148
  },
  {
    "key": "building:mega_taj",
    "group": "landmarks",
    "title": "[Building] Moon garden mausoleum: Memorials and escorted grave recovery",
    "summary": "Record actual deaths and coordinate supplied recovery escorts to known gravestones. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing death and gravestone records",
      "Actual recovery equipment, food and available guards"
    ],
    "outputs": [
      "Persistent memorial records",
      "Escorted recovery orders and returned native belongings"
    ],
    "staff": [
      "clerk",
      "caravan_guard",
      "healer"
    ],
    "equipment": [
      "Memorial recording station",
      "Safe recovery supply store"
    ],
    "issue": 149
  },
  {
    "key": "building:mega_hagia",
    "group": "landmarks",
    "title": "[Building] Great pendentive hall: Regional medical and relief coordination",
    "summary": "Coordinate real medical stock, patients and relief deliveries across connected settlements. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual medicine, food and kit ingredients",
      "Injured patients and funded regional relief requests"
    ],
    "outputs": [
      "Delivered medical kits",
      "Supported treatment queues and relief receipts"
    ],
    "staff": [
      "healer",
      "herbalist",
      "courier",
      "clerk"
    ],
    "equipment": [
      "Intact medical and dispatch stations",
      "Medicine and aid stores"
    ],
    "issue": 150
  },
  {
    "key": "building:mega_notre",
    "group": "landmarks",
    "title": "[Building] Twin bell cathedral: Emergency lodging and meals",
    "summary": "Provide regional temporary lodging and real meals during explicit relief orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual displaced residents or visiting relief workers",
      "Available beds, real food and bedding"
    ],
    "outputs": [
      "Temporary shelter reservations",
      "Prepared meals and rehousing requests"
    ],
    "staff": [
      "innkeeper",
      "cook",
      "clerk"
    ],
    "equipment": [
      "Intact spare beds",
      "Kitchen, pantry and accessible entrances"
    ],
    "issue": 151
  },
  {
    "key": "building:mega_basil",
    "group": "landmarks",
    "title": "[Building] Many domes cathedral: Dye, banner and decoration commissions",
    "summary": "Generate buyer-funded decorative commissions and fulfill them through actual craft supply chains. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Explicit buyer budgets and chosen designs",
      "Real dyes, wool, wood, stone and recipe inputs"
    ],
    "outputs": [
      "Crafted banners and decorative goods",
      "Accounted delivery or installation commissions"
    ],
    "staff": [
      "tailor",
      "carpenter",
      "gardener",
      "clerk"
    ],
    "equipment": [
      "Intact craft stations",
      "Commission material and output stores"
    ],
    "issue": 152
  },
  {
    "key": "building:mega_angkor",
    "group": "landmarks",
    "title": "[Building] Temple mountain complex: Mountain expeditions and stonework",
    "summary": "Prepare real mountain expeditions and commissioned stonework projects. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Surveyed mountain routes",
      "Real expedition kits, stone and tool supplies"
    ],
    "outputs": [
      "Equipped expedition orders",
      "Harvested stone deliveries and completed masonry commissions"
    ],
    "staff": [
      "explorer",
      "miner",
      "road_builder",
      "quartermaster"
    ],
    "equipment": [
      "Accessible expedition assembly point",
      "Stonework and kit stores"
    ],
    "issue": 153
  },
  {
    "key": "building:mega_borobudur",
    "group": "landmarks",
    "title": "[Building] Terraced stupa sanctuary: Herbal gardens and medicine supply",
    "summary": "Coordinate actual terraced gardens and medicinal ingredient orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real herb or plant starters",
      "Supported growing conditions, tools and medicine recipes"
    ],
    "outputs": [
      "Harvested medicinal ingredients",
      "Delivered herbalist supplies and supported remedies"
    ],
    "staff": [
      "herbalist",
      "gardener",
      "healer"
    ],
    "equipment": [
      "Assigned terrace garden plots",
      "Intact preparation station and stores"
    ],
    "issue": 154
  },
  {
    "key": "building:mega_chichen",
    "group": "landmarks",
    "title": "[Building] Four stair step temple: Surveying and settlement expedition base",
    "summary": "Prepare surveyed founding expeditions with real settlers and supplies. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing Pioneer and settlers",
      "Verified marked settlement site and route",
      "Actual founding kit and food"
    ],
    "outputs": [
      "Prepared settlement expedition",
      "Survey records and founding delivery receipts"
    ],
    "staff": [
      "explorer",
      "pioneer",
      "quartermaster"
    ],
    "equipment": [
      "Accessible survey and assembly points",
      "Kit and expedition stores"
    ],
    "issue": 155
  },
  {
    "key": "building:mega_petra",
    "group": "landmarks",
    "title": "[Building] Carved treasury monument: Valuables consignment exchange",
    "summary": "Hold actual valuables in native-item custody for owner-approved consignment orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Owner-supplied native valuables",
      "Buyer-held payment and explicit listing terms"
    ],
    "outputs": [
      "Transferred consignment goods",
      "Seller payment and unsold-item returns"
    ],
    "staff": [
      "trader",
      "clerk"
    ],
    "equipment": [
      "Intact exchange counter",
      "Metadata-preserving consignment custody"
    ],
    "issue": 156
  },
  {
    "key": "building:mega_himeji",
    "group": "landmarks",
    "title": "[Building] White tiered mountain keep: Advanced guard training and equipment",
    "summary": "Run supplied advanced military training and equipment preparation. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing qualified instructor and trainees",
      "Real practice gear, ammunition and training supplies"
    ],
    "outputs": [
      "Supported advanced guard qualification",
      "Issued native equipment and training records"
    ],
    "staff": [
      "teacher",
      "town_guard",
      "quartermaster",
      "armorer"
    ],
    "equipment": [
      "Accessible training route and stations",
      "Armory and equipment custody"
    ],
    "issue": 157
  },
  {
    "key": "building:mega_forbidden",
    "group": "landmarks",
    "title": "[Building] Imperial axial palace: Intersettlement planning and priorities",
    "summary": "Coordinate player-approved priorities across connected friendly settlements. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Current settlement ledgers and player-authorized policies",
      "Actual reserved budgets and transport stock"
    ],
    "outputs": [
      "Regional priority plans",
      "Funded intersettlement work and supply orders"
    ],
    "staff": [
      "mayor",
      "clerk",
      "trader"
    ],
    "equipment": [
      "Intact planning station",
      "Regional ledger interface"
    ],
    "issue": 158
  },
  {
    "key": "building:mega_versailles",
    "group": "landmarks",
    "title": "[Building] Grand garden palace: Orchard, flower and decoration exports",
    "summary": "Organize supplied gardens and real horticultural or decorative exports. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual saplings, seed stock and garden tools",
      "Funded buyer orders and packing supplies"
    ],
    "outputs": [
      "Harvested fruit and flowers",
      "Accounted garden or decoration export consignments"
    ],
    "staff": [
      "gardener",
      "arborist",
      "trader",
      "tailor"
    ],
    "equipment": [
      "Assigned garden and orchard plots",
      "Packing and dispatch stores"
    ],
    "issue": 159
  },
  {
    "key": "building:mega_neuschwanstein",
    "group": "landmarks",
    "title": "[Building] Fairytale ridge castle: Festivals and visitor craft orders",
    "summary": "Host supplied festivals and stock-backed visitor craft commissions at the ridge castle. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual participants and travel routes",
      "Real food, banners, craft materials and visitor budgets"
    ],
    "outputs": [
      "Scheduled festival attendance",
      "Completed craft orders and event supply deliveries"
    ],
    "staff": [
      "clerk",
      "innkeeper",
      "tailor",
      "carpenter",
      "trader"
    ],
    "equipment": [
      "Safe castle visitor routes",
      "Event, craft and serving stores"
    ],
    "issue": 160
  },
  {
    "key": "building:mega_alhambra",
    "group": "landmarks",
    "title": "[Building] Court of arches palace: Craft guilds and decorative masonry",
    "summary": "Coordinate supplied craft guild commissions for decorative masonry and furnishings. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual stone, clay, pigments, timber and metal",
      "Funded craft commission and selected pattern"
    ],
    "outputs": [
      "Recipe-accounted decorative components",
      "Installed or delivered craft commissions"
    ],
    "staff": [
      "carpenter",
      "tailor",
      "engineer",
      "clerk"
    ],
    "equipment": [
      "Intact supported craft stations",
      "Material and finished-goods stores"
    ],
    "issue": 161
  },
  {
    "key": "building:mega_mont",
    "group": "landmarks",
    "title": "[Building] Terraced abbey citadel: Food preservation and regional reserves",
    "summary": "Prepare defined preserved foods and maintain real regional emergency reserves. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual food and preservation ingredients",
      "Packaging containers and declared fuel"
    ],
    "outputs": [
      "Defined preserved food or ration items",
      "Accounted regional reserve deliveries"
    ],
    "staff": [
      "cook",
      "storekeeper",
      "quartermaster"
    ],
    "equipment": [
      "Intact preservation station",
      "Food, packaging and reserve stores"
    ],
    "issue": 162
  },
  {
    "key": "building:mega_pisa",
    "group": "landmarks",
    "title": "[Building] Leaning arcade tower: Regional surveying and map copies",
    "summary": "Compile actual survey records into regional maps and measured site reports. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Completed explorer surveys",
      "Paper, ink, maps and surveying supplies"
    ],
    "outputs": [
      "Regional map copies",
      "Dated terrain and building-site reports"
    ],
    "staff": [
      "explorer",
      "archivist",
      "astronomer"
    ],
    "equipment": [
      "Accessible surveying point",
      "Intact cartography station and records store"
    ],
    "issue": 163
  },
  {
    "key": "building:mega_cn",
    "group": "landmarks",
    "title": "[Building] Needle observation tower: Regional observation and route notices",
    "summary": "Report actual observed threats and route conditions from a regional observation hub. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real observer staff",
      "Loaded observations and completed route inspections"
    ],
    "outputs": [
      "Dated regional observation notices",
      "Requested patrol or route-inspection work"
    ],
    "staff": [
      "ranger",
      "explorer",
      "clerk"
    ],
    "equipment": [
      "Accessible observation position",
      "Reporting station"
    ],
    "issue": 164
  },
  {
    "key": "building:mega_space",
    "group": "landmarks",
    "title": "[Building] Saucer observation tower: Caravan arrival and destination exchange",
    "summary": "Coordinate real caravan arrivals, route information and destination reception. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Tracked existing caravans and surveyed route records",
      "Actual receiving capacity and staffed unloading requests"
    ],
    "outputs": [
      "Arrival notices and reception orders",
      "Updated destination and route information"
    ],
    "staff": [
      "trader",
      "clerk",
      "storekeeper"
    ],
    "equipment": [
      "Observation and arrival reporting point",
      "Registered loading or reception stores"
    ],
    "issue": 165
  },
  {
    "key": "building:mega_burj",
    "group": "landmarks",
    "title": "[Building] Stepped desert supertower: Desert route supplies and rest stops",
    "summary": "Prepare real desert-route kits and coordinate supplied caravan rest stops. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Surveyed desert routes and existing travelers",
      "Actual water containers, food, tools and pack supplies"
    ],
    "outputs": [
      "Accounted route kits",
      "Rest-stop bookings and resupply deliveries"
    ],
    "staff": [
      "stablehand",
      "innkeeper",
      "trader",
      "quartermaster"
    ],
    "equipment": [
      "Accessible rest positions",
      "Water, food and kit stores"
    ],
    "issue": 166
  },
  {
    "key": "building:mega_chrysler",
    "group": "landmarks",
    "title": "[Building] Radiant crown skyscraper: Advanced engineering and machine parts",
    "summary": "Commission supported machinery components and repair or installation work. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual metal, redstone, wood and recipe inputs",
      "Funded machine work order and qualified engineer"
    ],
    "outputs": [
      "Crafted supported components",
      "Installed or repaired machine service receipts"
    ],
    "staff": [
      "engineer",
      "blacksmith",
      "repairer"
    ],
    "equipment": [
      "Intact engineering and metalwork stations",
      "Component and native-item custody stores"
    ],
    "issue": 167
  },
  {
    "key": "building:mega_flatiron",
    "group": "landmarks",
    "title": "[Building] Triangular city tower: Cargo sorting and transfer junction",
    "summary": "Sort actual incoming cargo into planned local or onward deliveries. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Real incoming cargo with destination records",
      "Available storage and transport capacity"
    ],
    "outputs": [
      "Sorted native stacks",
      "Accounted onward cargo manifests and delivery orders"
    ],
    "staff": [
      "storekeeper",
      "courier",
      "trader"
    ],
    "equipment": [
      "Accessible receiving and dispatch stores",
      "Registered route junction"
    ],
    "issue": 168
  },
  {
    "key": "building:mega_brandenburg",
    "group": "landmarks",
    "title": "[Building] Six passage ceremonial gate: Caravan check-in and unloading routes",
    "summary": "Check in real caravans and route them to available unloading positions. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Tracked arriving convoy and manifest",
      "Available unloading positions and assigned reception crew"
    ],
    "outputs": [
      "Ordered unloading queues",
      "Arrival and departure records"
    ],
    "staff": [
      "clerk",
      "trader",
      "storekeeper",
      "caravan_guard"
    ],
    "equipment": [
      "Usable gate passages",
      "Registered waiting and unloading positions"
    ],
    "issue": 169
  },
  {
    "key": "building:mega_arc",
    "group": "landmarks",
    "title": "[Building] Grand triumphal arch: Achievements and prestigious commissions",
    "summary": "Record actual settlement achievements and offer explicit funded commemorative commissions. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Verified achievement events",
      "Player-funded or real buyer-funded materials and payment"
    ],
    "outputs": [
      "Persistent achievement records",
      "Crafted or installed commissioned memorial goods"
    ],
    "staff": [
      "clerk",
      "carpenter",
      "tailor"
    ],
    "equipment": [
      "Intact records and commission station",
      "Material and completed-work stores"
    ],
    "issue": 170
  },
  {
    "key": "building:mega_bridge",
    "group": "landmarks",
    "title": "[Building] Twin tower raised viaduct: Functional route connection and maintenance",
    "summary": "Connect real road endpoints across a safe raised route and maintain commissioned bridge damage. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Surveyed compatible route endpoints",
      "Actual construction or maintenance materials and tools"
    ],
    "outputs": [
      "Traversable road connection",
      "Inspection and maintenance work orders"
    ],
    "staff": [
      "road_builder",
      "engineer"
    ],
    "equipment": [
      "Usable deck, approaches and guardrails",
      "Maintenance supply store"
    ],
    "issue": 171
  },
  {
    "key": "building:mega_opera",
    "group": "landmarks",
    "title": "[Building] Great sail opera house: Performances and event demand",
    "summary": "Run supported performances with actual participants and supplied visitor services. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Existing performers and audience with route or lodging records",
      "Actual food, banners, event equipment and buyer budgets"
    ],
    "outputs": [
      "Scheduled performance and attendance",
      "Funded food, lodging and craft orders"
    ],
    "staff": [
      "clerk",
      "innkeeper",
      "cook",
      "tailor"
    ],
    "equipment": [
      "Accessible stage and audience positions",
      "Event supply and serving stores"
    ],
    "issue": 172
  },
  {
    "key": "building:mega_spiral",
    "group": "landmarks",
    "title": "[Building] Spiral gallery museum: Artifact, painting and display commissions",
    "summary": "Curate real exhibition objects and commission supplied display materials. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Owner-approved actual artifacts or paintings",
      "Real books, labels, frames and display materials",
      "Funded craft commissions"
    ],
    "outputs": [
      "Provenance-labelled exhibits",
      "Completed painting or display orders"
    ],
    "staff": [
      "archivist",
      "carpenter",
      "tailor",
      "clerk"
    ],
    "equipment": [
      "Safe display locations",
      "Metadata-preserving exhibit custody and material stores"
    ],
    "issue": 173
  },
  {
    "key": "building:mega_crystal",
    "group": "landmarks",
    "title": "[Building] Great glass exhibition hall: Agricultural and industrial fairs",
    "summary": "Run real seed exchanges, product demonstrations and funded agricultural or industrial orders. This is a proposed runtime extension to the existing building layout; furnishing, trade tables or initial container loot alone do not fulfill it.",
    "inputs": [
      "Actual seed, crop or machine-product stock",
      "Qualified demonstrators and buyer-held budgets"
    ],
    "outputs": [
      "Accounted seed exchanges",
      "Completed fair orders and sourced demonstration records"
    ],
    "staff": [
      "farmer",
      "gardener",
      "engineer",
      "trader",
      "clerk"
    ],
    "equipment": [
      "Accessible exhibition and demonstration plots",
      "Registered fair and output stores"
    ],
    "issue": 174
  },
  {
    "key": "profession:baker",
    "group": "Food and agriculture",
    "title": "[Profession] Baker: Ingredient-backed baking orders",
    "summary": "Extend the Baker from abstract shop trades to physically supplied baking batches and settlement bread orders; preserve ordinary trading while showing separately which goods are manufactured.",
    "inputs": [
      "Real wheat or miller-produced flour under an explicit supported recipe",
      "Recipe-specific eggs, milk, sugar or other ingredients",
      "Furnace fuel for recipes that require heat",
      "Free output capacity in a linked bakery store"
    ],
    "outputs": [
      "Only the selected recipe’s baked goods",
      "Completed food-order receipts and visible missing-ingredient requests"
    ],
    "staff": [
      "Living housed Baker assigned to an intact bakery workstation"
    ],
    "equipment": [
      "Accessible smoker or furnace as required by recipe",
      "Linked ingredient and finished-goods storage",
      "Native carried inventory"
    ],
    "issue": 41
  },
  {
    "key": "profession:miller",
    "group": "Food and agriculture",
    "title": "[Profession] Miller: Grain processing and flour reserves",
    "summary": "Give the Miller real grain processing at a windmill, with flour as an explicit new ingredient and retained seed reserves rather than manufacturing food through trades.",
    "inputs": [
      "Wheat from real linked stores",
      "Configured minimum seed reserve",
      "Available flour-output capacity"
    ],
    "outputs": [
      "Counted flour batches",
      "Grain and flour stock levels",
      "Shortage orders for grain"
    ],
    "staff": [
      "Living housed Miller at an intact windmill station"
    ],
    "equipment": [
      "Intact milling fixture",
      "Accessible grain store and output store",
      "Recipe-defined processing equipment"
    ],
    "issue": 43
  },
  {
    "key": "profession:carpenter",
    "group": "Crafts and manufacturing",
    "title": "[Profession] Carpenter: Timber components and furniture commissions",
    "summary": "Extend the Carpenter to make useful timber components and furniture from real matching wood supplies, retaining source wood and commissioned quantities.",
    "inputs": [
      "Logs, planks, sticks and recipe-specific fittings",
      "Explicit furniture or construction-component orders",
      "Available linked storage"
    ],
    "outputs": [
      "Planks, sticks, chests, doors and supported furniture/components",
      "Completed commission receipts",
      "Material shortage requests"
    ],
    "staff": [
      "Living housed Carpenter at a supported sawmill or timber workshop"
    ],
    "equipment": [
      "Intact crafting and woodworking fixtures",
      "Accessible input/output stores",
      "Appropriate working tool where required"
    ],
    "issue": 45
  },
  {
    "key": "profession:gardener",
    "group": "Food and agriculture",
    "title": "[Profession] Gardener: Public planting and ingredient gardens",
    "summary": "Give Gardeners assigned public flower, berry and ornamental beds, renewable harvest rules and deliveries for Herbalists and decoration orders.",
    "inputs": [
      "Real seeds, saplings, flowers or berry plants for initial planting",
      "Optional bone meal and replacement planting stock",
      "Assigned garden plots and harvest demand"
    ],
    "outputs": [
      "Harvested flowers, berries and supported nursery ingredients",
      "Maintained public planting beds",
      "Visible requests for missing planting stock"
    ],
    "staff": [
      "Living housed Gardener assigned to a garden or greenhouse"
    ],
    "equipment": [
      "Accessible appropriate garden fixtures",
      "Suitable soil and loaded plot",
      "Real tools and free produce storage"
    ],
    "issue": 46
  },
  {
    "key": "profession:herbalist",
    "group": "Care and hospitality",
    "title": "[Profession] Herbalist: Herb cultivation and medicine ingredients",
    "summary": "Extend Herbalists to cultivate supported ingredients and prepare explicitly defined remedies or medicine ingredients for clinics; do not imply unsupported native curing effects.",
    "inputs": [
      "Real mushrooms, flowers, honey and other documented recipe ingredients",
      "Bottles and recipe-specific containers",
      "Assigned safe cultivation plots or supplied ingredient store"
    ],
    "outputs": [
      "Recipe-backed herbal ingredients, remedies and antidotes with defined effects",
      "Clinic supply deliveries",
      "Shortage orders"
    ],
    "staff": [
      "Living housed Herbalist at an intact herb room or greenhouse station"
    ],
    "equipment": [
      "Appropriate cultivation ground and brewing/preparation fixture",
      "Accessible ingredient and medicine stores",
      "Tools and containers required by each recipe"
    ],
    "issue": 47
  },
  {
    "key": "profession:healer",
    "group": "Care and hospitality",
    "title": "[Profession] Healer: Resident care and supplied medical kits",
    "summary": "Extend existing free requested player clinic care to resident and guard treatment, medicine stocks and supplied medical kits while retaining the implemented basic player-care rules.",
    "inputs": [
      "Real herbal medicine and recipe-backed bandages for additional treatments",
      "Explicit patient or medical-kit orders",
      "Free clinic/output storage and living eligible patients"
    ],
    "outputs": [
      "Documented treatment of eligible residents and guards",
      "Crafted medical kits and supply deliveries",
      "Patient cooldown/status records and shortages"
    ],
    "staff": [
      "Living housed Healer attending an intact clinic station"
    ],
    "equipment": [
      "Existing clinic fixture and patient access",
      "Linked medicine storage",
      "Recipe-defined medical preparation equipment"
    ],
    "issue": 49
  },
  {
    "key": "profession:cook",
    "group": "Food and agriculture",
    "title": "[Profession] Cook: Meals, packed lunches and expedition rations",
    "summary": "Extend Cooks to prepare real meals and food orders, including carried worker lunches and expedition rations, without turning abstract trades into a source of physical stock.",
    "inputs": [
      "Actual crop and animal products",
      "Fuel and bowls or bottles for recipes that need them",
      "Meal orders and free finished-food storage"
    ],
    "outputs": [
      "Documented cooked foods and packed rations",
      "Fulfilled lunch or expedition orders",
      "Visible missing-food/fuel requests"
    ],
    "staff": [
      "Living housed Cook at an intact kitchen"
    ],
    "equipment": [
      "Accessible smoker/furnace and recipe fixture",
      "Real fuel store",
      "Linked ingredient and output storage"
    ],
    "issue": 51
  },
  {
    "key": "profession:innkeeper",
    "group": "Care and hospitality",
    "title": "[Profession] Innkeeper: Guest lodging and travel resupply",
    "summary": "Give Innkeepers bounded guest reservations, real meal and travel-supply orders and identifiable rest stops without taking permanent resident beds or inventing visitors as free inventory.",
    "inputs": [
      "Available designated guest beds",
      "Real meals, lights and travel supplies",
      "Guest or caravan requests with defined payment/contract rules"
    ],
    "outputs": [
      "Temporary lodging reservations",
      "Issued meals and resupply goods",
      "Guest demand and completed-order records"
    ],
    "staff": [
      "Living housed Innkeeper at an intact inn or refreshment house"
    ],
    "equipment": [
      "Accessible designated guest beds and reception/dining fixture",
      "Linked real pantry and travel store",
      "Safe entrance and guest access"
    ],
    "issue": 53
  },
  {
    "key": "profession:teacher",
    "group": "Knowledge and training",
    "title": "[Profession] Teacher: Apprentices and equipped advanced workers",
    "summary": "Extend Teachers to run real apprentice training for advanced professions using an attended school, manuals, supplies and suitable equipment; training must not lock building selection.",
    "inputs": [
      "Eligible housed apprentice and chosen training course",
      "Real manuals and course materials",
      "Required tools/equipment and any explicitly documented training fee"
    ],
    "outputs": [
      "Persisted skill/course completion",
      "Equipped qualified workers",
      "Visible course shortages and progress"
    ],
    "staff": [
      "Living housed Teacher at an intact school",
      "Eligible apprentice who remains the same entity"
    ],
    "equipment": [
      "Accessible classroom fixture",
      "Training materials storage",
      "Course-specific tools and safe practice area"
    ],
    "issue": 57
  },
  {
    "key": "profession:archivist",
    "group": "Knowledge and training",
    "title": "[Profession] Archivist: Maps, settlement records and route archives",
    "summary": "Give Archivists a durable archive of observed discoveries, settlement history and verified routes, with real paper/book costs for physical copies.",
    "inputs": [
      "Explorer observations and verified route records",
      "Real paper, books, ink and map materials for copies",
      "Requested report/map orders"
    ],
    "outputs": [
      "Persisted archive entries",
      "Physical copied reports/maps/manual source material",
      "Searchable discovery and route records"
    ],
    "staff": [
      "Living housed Archivist at an intact archive/library fixture"
    ],
    "equipment": [
      "Accessible lectern/bookshelves",
      "Linked writing-material storage",
      "Native map or document representation with bounded metadata"
    ],
    "issue": 55
  },
  {
    "key": "profession:courier",
    "group": "Logistics and government",
    "title": "[Profession] Courier: Physical parcels and urgent deliveries",
    "summary": "Extend Couriers to carry actual parcel contents between stores and settlements with bounded route contracts, delivery receipts and urgent supply priorities.",
    "inputs": [
      "Native item stacks explicitly deposited for a parcel",
      "Reachable surveyed route and destination store",
      "Optional contracted travel food/payment"
    ],
    "outputs": [
      "The same native contents delivered once",
      "Pickup/delivery receipts and parcel location/status",
      "Blocked-route or full-store shortages"
    ],
    "staff": [
      "Living housed Courier assigned a delivery contract"
    ],
    "equipment": [
      "Real carried pack with reserved parcel space",
      "Accessible origin/destination stores",
      "Loaded traversable route and travel equipment"
    ],
    "issue": 58
  },
  {
    "key": "profession:stablehand",
    "group": "Care and hospitality",
    "title": "[Profession] Stablehand: Fed pack animals and departure preparation",
    "summary": "Extend Stablehands to feed, prepare and load existing pack animals for booked journeys using actual supplies and native animal ownership. Include supplied training of existing pack animals with persistent progress and a concrete supported trained behavior.",
    "inputs": [
      "Existing eligible horses/donkeys/mules/llamas with authorized use",
      "Real feed, leads, tack and travel cargo",
      "Journey preparation order and storage capacity"
    ],
    "outputs": [
      "Fed and journey-ready existing animals",
      "Cargo in actual animal inventories",
      "Preparation and animal reservation records"
    ],
    "staff": [
      "Living housed Stablehand at an intact stable"
    ],
    "equipment": [
      "Accessible stalls and feed store",
      "Native leads/tack where required",
      "Safe loading area and real animal inventory"
    ],
    "issue": 59
  },
  {
    "key": "profession:astronomer",
    "group": "Knowledge and training",
    "title": "[Profession] Astronomer: Navigation charts and explorer briefings",
    "summary": "Give Astronomers attended observatory sessions that turn verified geographical records and real writing supplies into useful navigation charts and briefings.",
    "inputs": [
      "Verified discoveries/routes from archive",
      "Real paper, compass/map materials and ink for physical charts",
      "Requested navigation briefing"
    ],
    "outputs": [
      "Charts of known routes and observation sites",
      "Explorer destination/route briefings",
      "Recorded observation sessions"
    ],
    "staff": [
      "Living housed Astronomer at an intact observatory"
    ],
    "equipment": [
      "Accessible observation deck and supported optical fixture",
      "Writing-material store",
      "Loaded sky observation conditions as documented"
    ],
    "issue": 60
  },
  {
    "key": "profession:miner",
    "group": "Exploration and construction",
    "title": "[Profession] Miner: Deposits, safe entrances and construction excavation",
    "summary": "Extend Miners from physical tunnelling to surveyed deposit reports, depletion records and commissioned construction clearing that saves recoverable ore and stone.",
    "inputs": [
      "Assigned mining or excavation region",
      "Suitable real pickaxe/shovel and replacement tools",
      "Actual torches, supports and free ore/stone storage"
    ],
    "outputs": [
      "Native harvested ore and terrain drops",
      "Safe-entrance/deposit/depletion reports",
      "Cleared cells only within an authorized excavation plan"
    ],
    "staff": [
      "Living housed Miner assigned to a safe worksite"
    ],
    "equipment": [
      "Harvest-tier-correct tools with real durability",
      "Accessible mine entrance and working position",
      "Lighting/support materials and native output store"
    ],
    "issue": 61
  },
  {
    "key": "profession:engineer",
    "group": "Crafts and manufacturing",
    "title": "[Profession] Engineer: Install, configure and repair machinery",
    "summary": "Extend Engineers to fulfill machinery installation/configuration/repair orders with real components, preserving active machine inventories and saved operation state.",
    "inputs": [
      "Explicit supported machine work order",
      "Actual controllers, frames, pipes, pumps or repair components",
      "Authorized accessible site and storage"
    ],
    "outputs": [
      "Installed/configured native machinery",
      "Repaired supported machine parts",
      "Inspection reports and component shortages"
    ],
    "staff": [
      "Living housed Engineer at an intact workshop and assigned worksite"
    ],
    "equipment": [
      "Suitable real tools",
      "Crafted machine parts and accessible stores",
      "Safe machine access and configuration authority"
    ],
    "issue": 63
  },
  {
    "key": "profession:clerk",
    "group": "Logistics and government",
    "title": "[Profession] Town Clerk: Orders, ledgers and shortage records",
    "summary": "Give Town Clerks persistent, bounded ledgers for actual work orders, shipments and shortages, with player-visible evidence and paper-backed physical copies.",
    "inputs": [
      "Real service/order transaction events",
      "Explicit administrative requests and priorities",
      "Paper/books/ink for requested physical records"
    ],
    "outputs": [
      "Accurate order and delivery ledger",
      "Visible shortage and blocked-work list",
      "Physical receipts or ledger copies"
    ],
    "staff": [
      "Living housed Town Clerk at an intact civic desk"
    ],
    "equipment": [
      "Accessible lectern/records fixture",
      "Writing supplies for copies",
      "Bounded persistent ledger storage"
    ],
    "issue": 64
  },
  {
    "key": "profession:petkeeper",
    "group": "Care and hospitality",
    "title": "[Profession] Pet Keeper: Care, boarding and adoption of existing pets",
    "summary": "Extend Pet Keepers to feed and board existing eligible animals and offer authorized adoption of actual available animals; never sell newly spawned animals as stock.",
    "inputs": [
      "Existing eligible unowned or explicitly relinquished animals",
      "Real species-appropriate feed and leads",
      "Boarding/adoption request and available enclosure"
    ],
    "outputs": [
      "Fed/boarded existing animals",
      "Native authorized ownership handoff where supported",
      "Boarding reservations and care shortages"
    ],
    "staff": [
      "Living housed Pet Keeper at a pet store or kennel"
    ],
    "equipment": [
      "Safe accessible enclosure",
      "Feed and lead storage",
      "Species-specific native interaction support"
    ],
    "issue": 65
  },
  {
    "key": "profession:bath_attendant",
    "group": "Care and hospitality",
    "title": "[Profession] Bath Attendant: Supplied bathing and recovery sessions",
    "summary": "Give Bath Attendants bounded bathhouse recovery sessions supplied with actual water and towels, with documented benefits and reusable-container rules.",
    "inputs": [
      "Real water supply and towel stock",
      "Eligible nearby guest request",
      "Available safe bathing place"
    ],
    "outputs": [
      "One documented recovery effect per eligible session",
      "Towel/water use and laundry/refill requests",
      "Session cooldown and completion record"
    ],
    "staff": [
      "Living housed Bath Attendant at an intact bathhouse"
    ],
    "equipment": [
      "Safe accessible bath and changing fixture",
      "Real water/towel storage",
      "No hazardous or lava-filled bathing cells"
    ],
    "issue": 66
  },
  {
    "key": "profession:quartermaster",
    "group": "Logistics and government",
    "title": "[Profession] Quartermaster: Equipment issue, returns and reserves",
    "summary": "Extend Quartermasters to issue actual equipment, ammunition and rations against duty orders, retaining item identity and accepting real returns.",
    "inputs": [
      "Native equipment, ammunition and food in linked armory stores",
      "Eligible worker/guard duty order",
      "Configured reserve targets"
    ],
    "outputs": [
      "Same native equipment issued to eligible workers",
      "Tracked returned equipment and shortages",
      "Accurate reserve and issue ledger"
    ],
    "staff": [
      "Living housed Quartermaster at an intact armory fixture"
    ],
    "equipment": [
      "Accessible native equipment stores",
      "Real worker equipment/pack slots",
      "Authorized issue/return station"
    ],
    "issue": 69
  },
  {
    "key": "profession:storekeeper",
    "group": "Logistics and government",
    "title": "[Profession] Storekeeper: Sorting, stock targets and real surplus",
    "summary": "Extend Storekeepers to sort actual native stacks, maintain public stock targets and publish real surplus/shortage orders while all player stores remain freely accessible.",
    "inputs": [
      "Linked authorized native inventories",
      "Player-configured category/stock targets",
      "Real items available for sorting or delivery"
    ],
    "outputs": [
      "Neatly merged and categorized native stacks",
      "Available surplus and shortage work orders",
      "Traceable transfers and stock counts"
    ],
    "staff": [
      "Living housed Storekeeper assigned to an intact granary/storehouse station"
    ],
    "equipment": [
      "Accessible linked stores with free destination space",
      "Native carried pack",
      "Configured public/personal storage links"
    ],
    "issue": 52
  },
  {
    "key": "profession:blacksmith",
    "group": "Crafts and manufacturing",
    "title": "[Profession] Blacksmith: Smelting, tools and machine parts",
    "summary": "Extend Blacksmiths to smelt real ore and forge supported tools/components for worker and machinery orders, retaining real fuel and recipe costs.",
    "inputs": [
      "Actual ore/ingots and recipe-specific fittings",
      "Real furnace fuel",
      "Tool or component orders and output capacity"
    ],
    "outputs": [
      "Smelted ingots",
      "Recipe-backed tools and machine components",
      "Fuel/material shortage orders"
    ],
    "staff": [
      "Living housed Blacksmith at an intact smithy"
    ],
    "equipment": [
      "Working furnace/blast furnace and forging fixture",
      "Accessible input/fuel/output stores",
      "Suitable smithing tools"
    ],
    "issue": 62
  },
  {
    "key": "profession:repairer",
    "group": "Crafts and manufacturing",
    "title": "[Profession] Repairer: Repair existing native equipment",
    "summary": "Give Repairers a repair service for the player’s or worker’s actual existing item, preserving identity, names, enchantments and all native components.",
    "inputs": [
      "Deposited existing repairable native item",
      "Explicit repair quote and real material cost",
      "Any documented experience or service fee"
    ],
    "outputs": [
      "The same item with bounded repaired durability",
      "Actual unused-material return",
      "Repair receipt or shortage explanation"
    ],
    "staff": [
      "Living housed Repairer at an intact repair shop"
    ],
    "equipment": [
      "Native item escrow with metadata-preserving custody",
      "Appropriate smithing/anvil fixture",
      "Real repair materials and safe return inventory"
    ],
    "issue": 70
  },
  {
    "key": "profession:fletcher",
    "group": "Crafts and manufacturing",
    "title": "[Profession] Fletcher: Ammunition and weapon production",
    "summary": "Extend Fletchers to craft real arrows, bows and supported ranged equipment, supplying guards and retaining actual ammunition reserves.",
    "inputs": [
      "Actual sticks, flint, feathers, string and recipe-specific materials",
      "Explicit ammunition or weapon order",
      "Output storage and configured reserve targets"
    ],
    "outputs": [
      "Recipe-backed arrows/bows/crossbows",
      "Guard ammunition replenishment",
      "Material and reserve shortages"
    ],
    "staff": [
      "Living housed Fletcher at an intact fletching station"
    ],
    "equipment": [
      "Accessible fletching/crafting fixture",
      "Input and finished-ammunition stores",
      "Real recipient pack/equipment slots"
    ],
    "issue": 68
  },
  {
    "key": "profession:tailor",
    "group": "Crafts and manufacturing",
    "title": "[Profession] Tailor: Textiles, bedding and bandages",
    "summary": "Extend Tailors to manufacture real textiles, beds, banners and defined bandages from supplied wool/string/dye, retaining color and pattern metadata.",
    "inputs": [
      "Actual wool, string, dyes and recipe-specific wood/fittings",
      "Textile, bedding, banner or bandage order",
      "Available finished-goods storage"
    ],
    "outputs": [
      "Recipe-backed bedding/textiles/banners",
      "Defined medical bandages",
      "Color/pattern-aware commission receipts"
    ],
    "staff": [
      "Living housed Tailor at an intact loom/workstation"
    ],
    "equipment": [
      "Accessible loom/crafting fixture",
      "Real input and output stores",
      "Native banner component support"
    ],
    "issue": 48
  },
  {
    "key": "profession:librarian",
    "group": "Knowledge and training",
    "title": "[Profession] Librarian: Research, maps and practical manuals",
    "summary": "Extend Librarians to produce real manuals and researched copies from verified archive material, supporting apprentices, maps and practical service improvements.",
    "inputs": [
      "Verified archive entries or documented research topic",
      "Actual books, paper, ink and recipe materials",
      "Explicit manual/map order"
    ],
    "outputs": [
      "Practical manuals and copied maps",
      "Persisted completed research records",
      "Training and route-document requests"
    ],
    "staff": [
      "Living housed Librarian at an intact library fixture"
    ],
    "equipment": [
      "Accessible lectern/bookshelves",
      "Writing-material and finished-book storage",
      "Native written-book/map metadata support"
    ],
    "issue": 56
  },
  {
    "key": "profession:farmer",
    "group": "Food and agriculture",
    "title": "[Profession] Farmer: Crop orders, rotation and seed reserves",
    "summary": "Extend existing physical farming with requested crop orders, configurable rotation and retained seed reserves, preserving real growth and harvest behavior.",
    "inputs": [
      "Actual crop seeds/planting items",
      "Real hoe, irrigation supplies and farmland",
      "Assigned plots, crop orders and output storage"
    ],
    "outputs": [
      "Native crop harvests",
      "Reserved replanting stock",
      "Crop-specific completed orders and shortages"
    ],
    "staff": [
      "Living housed Farmer assigned to a safe field"
    ],
    "equipment": [
      "Suitable real hoe with durability",
      "Safe irrigable plot and accessible produce storage",
      "Native crop growth and harvest support"
    ],
    "issue": 42
  },
  {
    "key": "profession:cleric",
    "group": "Care and hospitality",
    "title": "[Profession] Cleric: Ingredient-backed brewing services",
    "summary": "Extend Clerics to brew supported native potions from real ingredients and brewing fuel, preserving potion types and container metadata.",
    "inputs": [
      "Actual water bottles, nether wart and recipe-specific ingredients",
      "Real brewing fuel",
      "Explicit potion orders and output space"
    ],
    "outputs": [
      "Native recipe-backed potions",
      "Returned or retained containers according to recipe",
      "Brewing ingredient/fuel shortages"
    ],
    "staff": [
      "Living housed Cleric at an intact brewing station"
    ],
    "equipment": [
      "Accessible brewing stand",
      "Real ingredient, bottle and fuel storage",
      "Native potion component support"
    ],
    "issue": 71
  },
  {
    "key": "profession:armorer",
    "group": "Crafts and manufacturing",
    "title": "[Profession] Armorer: Manufacture, fit and recover armor",
    "summary": "Extend Armorers to craft and fit real armor/shields for workers and accept returned gear without replacing existing native enchantments or names.",
    "inputs": [
      "Actual metal/leather and recipe-specific materials",
      "Explicit equipment order and eligible recipient",
      "Real returned equipment for storage"
    ],
    "outputs": [
      "Recipe-backed armor/shields",
      "Fitted native equipment on eligible workers",
      "Returned items and replacement-shortage orders"
    ],
    "staff": [
      "Living housed Armorer at an intact armory/smithy station"
    ],
    "equipment": [
      "Suitable crafting/smithing fixture",
      "Accessible material and equipment storage",
      "Native armor/equipment slots"
    ],
    "issue": 67
  },
  {
    "key": "profession:trader",
    "group": "Logistics and government",
    "title": "[Profession] Trader: Intersettlement shortages and contracts",
    "summary": "Extend Traders to match observed intersettlement shortages with real surplus and create fulfilled-by-cargo contracts, preserving the existing neutral merchant identity and ordinary trades.",
    "inputs": [
      "Observed source surplus and destination shortage",
      "Real offered cargo and agreed payment/barter",
      "Reachable destination, store space and available delivery capacity"
    ],
    "outputs": [
      "Bounded import/export contracts",
      "Actual cargo and payment delivered once",
      "Route, shortage and contract status"
    ],
    "staff": [
      "Living housed Trader at an intact market/trader post"
    ],
    "equipment": [
      "Accessible cargo and payment stores",
      "Native item-preserving contract escrow",
      "Surveyed route and real courier/caravan capacity"
    ],
    "issue": 72
  },
  {
    "key": "profession:mayor",
    "group": "Logistics and government",
    "title": "[Profession] Mayor: Quotas, priorities and emergency contracts",
    "summary": "Extend the Mayor’s controls to set real stock quotas, order priorities and emergency budgets, with an informative supply tree and no building progression locks.",
    "inputs": [
      "Player-set quotas and priorities",
      "Observed real stocks, service staffing and shortages",
      "Explicitly authorized real budget/payment allocations"
    ],
    "outputs": [
      "Prioritized service work orders",
      "Emergency supply contracts and budget records",
      "Counts of present buildings/professions and lit supply-tree nodes"
    ],
    "staff": [
      "Living housed Mayor attending the settlement administration"
    ],
    "equipment": [
      "Intact civic administration fixture where required",
      "Accessible authorized communal stores",
      "Order ledger and supply-tree interface"
    ],
    "issue": 73
  },
  {
    "key": "profession:explorer",
    "group": "Exploration and construction",
    "title": "[Profession] Explorer: Deposits, route evidence and discovery reports",
    "summary": "Extend existing physical exploration with useful surveyed deposit reports and observed route evidence for archives, mining orders and future settlement planning.",
    "inputs": [
      "Chosen exploration objective and loaded traversable terrain",
      "Real travel food, torches and mapping supplies",
      "Safe return/delivery destination"
    ],
    "outputs": [
      "Verified deposit and landmark observations",
      "Walked route/trail records",
      "Delivered discovery reports and hazard notices"
    ],
    "staff": [
      "Living housed Explorer assigned to an expedition"
    ],
    "equipment": [
      "Real travel pack and required tools",
      "Mapping/writing supplies for physical reports",
      "Safe walkable paths without teleportation"
    ],
    "issue": 54
  },
  {
    "key": "profession:road_builder",
    "group": "Exploration and construction",
    "title": "[Profession] Road Builder: Traffic-aware road inspection and repair",
    "summary": "Extend existing Road Builders with inspection routes, recorded traffic demand and damage-prioritized maintenance using real materials and labor.",
    "inputs": [
      "Surveyed routes and observed traffic/damage records",
      "Actual paving, bridge, sign and lighting materials",
      "Real tools and authorized maintenance orders"
    ],
    "outputs": [
      "Repaired/upgraded route cells",
      "Road inspection reports and prioritized repair orders",
      "Actual signs, light posts and pavers where supplied"
    ],
    "staff": [
      "Living housed Road Builder assigned to a route crew"
    ],
    "equipment": [
      "Real roadwork tools and supplies",
      "Accessible worksite and linked storage",
      "Safe loaded terrain and saved route ownership"
    ],
    "issue": 74
  },
  {
    "key": "profession:pioneer",
    "group": "Exploration and construction",
    "title": "[Profession] Pioneer: Ongoing camp supply and recruitment needs",
    "summary": "Extend Pioneers beyond initial founding with real camp needs, resupply requests and bounded recruitment while retaining existing expedition recovery and founding tokens.",
    "inputs": [
      "Real founding kit and ongoing food/tools/seeds",
      "Existing travelling settlers and safe surveyed camp site",
      "Recruitment capacity and actual delivery contracts"
    ],
    "outputs": [
      "Persisted new settlement and supplied starter depot",
      "Ongoing camp shortage orders",
      "Safely transferred recruits and resupply receipts"
    ],
    "staff": [
      "Living Pioneer and required existing founding team"
    ],
    "equipment": [
      "Real carried kit and accessible depot",
      "Surveyed loaded route and safe construction plots",
      "Stable founding token and custody journal"
    ],
    "issue": 75
  },
  {
    "key": "profession:rancher",
    "group": "Food and agriculture",
    "title": "[Profession] Rancher: Wool, eggs, milk and breeding stock",
    "summary": "Extend Ranchers to maintain existing livestock and gather real wool, eggs and milk while managing breeding reserves, food and safe population limits.",
    "inputs": [
      "Existing authorized livestock",
      "Actual species-specific feed, shears and buckets",
      "Assigned safe paddocks and produce orders"
    ],
    "outputs": [
      "Native wool, eggs and milk containers",
      "Fed/bred livestock within configured local limits",
      "Feed, tool and breeding-stock shortages"
    ],
    "staff": [
      "Living housed Rancher assigned to livestock work"
    ],
    "equipment": [
      "Safe accessible enclosure",
      "Real tools/containers with durability and return rules",
      "Produce and feed storage"
    ],
    "issue": 50
  },
  {
    "key": "profession:lumberjack",
    "group": "Exploration and construction",
    "title": "[Profession] Lumberjack: Assigned forests and construction tree clearing",
    "summary": "Extend Lumberjacks to work assigned forests, deliver real timber to sawmills and safely clear commissioned construction plots without deleting trees or valuable attachments.",
    "inputs": [
      "Assigned forest or approved construction clearing plan",
      "Suitable real axe and replacement tools",
      "Free timber/drop storage and any required replanting stock"
    ],
    "outputs": [
      "Native logs and permitted tree drops",
      "Timber deliveries to Carpenters/sawmills",
      "Cleared approved plot cells and forestry shortages"
    ],
    "staff": [
      "Living housed Lumberjack at an assigned forest/site"
    ],
    "equipment": [
      "Real axe with native durability",
      "Safe reachable tree stand and haul route",
      "Accessible drop storage and replanting supplies"
    ],
    "issue": 44
  },
  {
    "key": "profession:arborist",
    "group": "Food and agriculture",
    "title": "[Profession] Arborist: Renewable forests and nurseries",
    "summary": "Extend Arborists with real nursery plots, species-specific replanting and forest renewal coordinated with Lumberjacks and ingredient gardens.",
    "inputs": [
      "Actual matching saplings/propagules and optional bone meal",
      "Assigned renewable forest/nursery plots",
      "Native suitable soil and replanting requests"
    ],
    "outputs": [
      "Planted renewable trees and nursery stock",
      "Species/age inventory and replanting status",
      "Missing sapling/soil requests"
    ],
    "staff": [
      "Living housed Arborist assigned to a nursery/forest"
    ],
    "equipment": [
      "Accessible nursery fixture and stock store",
      "Suitable loaded growing space",
      "Real planting supplies and safe paths"
    ],
    "issue": 76
  },
  {
    "key": "profession:quarry_operator",
    "group": "Exploration and construction",
    "title": "[Profession] Quarry Operator: Multi-machine fuel and output logistics",
    "summary": "Extend Quarry Operators to inspect and service multiple real machines, carrying fuel and mined output while retaining machine-native excavation, safety and upgrade state.",
    "inputs": [
      "Owned assigned quarry machines and service priorities",
      "Actual supported fuel and replacement parts",
      "Free output/depot storage and qualified equipped Operator"
    ],
    "outputs": [
      "Real refuelled/serviced machines",
      "Native harvested cargo delivered to stores",
      "Machine blockage, fuel and component shortage reports"
    ],
    "staff": [
      "Living trained housed Quarry Operator with a real machine assignment"
    ],
    "equipment": [
      "Suitable real tools",
      "Accessible controller/fuel/output inventories",
      "Native machine ownership and service locks"
    ],
    "issue": 77
  },
  {
    "key": "profession:town_guard",
    "group": "Defence",
    "title": "[Profession] Town Guard: Threat response and civilian evacuation",
    "summary": "Extend Town Guards from local combat to verified threat reports, supplied response duties and safe civilian evacuation, preserving native combat and real equipment.",
    "inputs": [
      "Observed threat reports and player-approved duty priorities",
      "Actual weapons, armor, ammunition and food",
      "Known safe refuge destinations and traversable routes"
    ],
    "outputs": [
      "Physical guard response and escort movement",
      "Safely escorted existing civilians",
      "Threat resolution and equipment/resupply reports"
    ],
    "staff": [
      "Living housed Town Guard assigned to a defense shift"
    ],
    "equipment": [
      "Real suitable equipment from actual stores",
      "Safe reachable post/refuge",
      "Native combat and navigation support"
    ],
    "issue": 78
  },
  {
    "key": "profession:caravan_guard",
    "group": "Defence",
    "title": "[Profession] Caravan Guard: Escort contracts and shift relief",
    "summary": "Extend Caravan Guards to accept real convoy escort contracts, carry supplied equipment and hand over shifts without changing cargo custody or teleporting escorts.",
    "inputs": [
      "Existing convoy and agreed escort contract",
      "Actual equipment, ammunition and rations",
      "Reachable muster/relief points and payment budget"
    ],
    "outputs": [
      "Physical escorted convoy movement",
      "Shift handoff and completed escort receipts",
      "Real resupply and threat reports"
    ],
    "staff": [
      "Living housed Caravan Guard assigned to a convoy/shift"
    ],
    "equipment": [
      "Real combat equipment and travel pack",
      "Existing caravan route and accessible muster point",
      "Authorized payment store"
    ],
    "issue": 79
  },
  {
    "key": "profession:ranger",
    "group": "Defence",
    "title": "[Profession] Ranger: Scouting and explorer escort",
    "summary": "Extend Rangers with scouting reports and protective explorer escorts using actual ranged equipment and ammunition.",
    "inputs": [
      "Chosen scouting/escort objective and existing explorer where relevant",
      "Real bow/crossbow, arrows, armor and food",
      "Known route and safe return destination"
    ],
    "outputs": [
      "Verified threat/path observations",
      "Physical explorer escort",
      "Ammunition usage and resupply requests"
    ],
    "staff": [
      "Living housed Ranger assigned to a scouting or escort duty"
    ],
    "equipment": [
      "Real ranged equipment and ammunition",
      "Safe loaded path and native line-of-sight combat",
      "Accessible return/resupply store"
    ],
    "issue": 80
  },
  {
    "key": "profession:raider",
    "group": "Defence",
    "title": "[Profession] Raider: Objectives and return-supply duties",
    "summary": "Extend Raiders to execute explicit military objectives with supplied equipment and return remaining supplies, keeping hostile/friendly faction restrictions and avoiding abstract destruction credit.",
    "inputs": [
      "Authorized objective against an actual opposing settlement/site",
      "Real military equipment, ammunition and rations",
      "Surveyed approach and return route"
    ],
    "outputs": [
      "Observed objective outcome",
      "Physical returned surviving equipment/supplies",
      "Casualty, blockage and resupply reports"
    ],
    "staff": [
      "Living eligible Raider assigned by the appropriate faction authority"
    ],
    "equipment": [
      "Real suitable combat loadout",
      "Known safe muster and return stores",
      "Native combat and bounded objective tracking"
    ],
    "issue": 81
  },
  {
    "key": "profession:builder",
    "group": "Special roles",
    "title": "[Profession] Village Builder: Commissioned repairs that preserve player edits",
    "summary": "Extend the dedicated Village Builder entity with commissioned structure repair from real materials and an authored-block repair plan; preserve the existing special identity and construction recovery.",
    "inputs": [
      "Explicit repair commission for an existing managed structure",
      "Actual bill of repair materials",
      "Saved authored layout and observed damage evidence"
    ],
    "outputs": [
      "Repaired approved missing/damaged authored cells",
      "Preserved player changes and inventories",
      "Repair receipt and blocked-cell/material shortages"
    ],
    "staff": [
      "Living dedicated Village Builder belonging to the settlement; not an ordinary Mayor-assigned profession"
    ],
    "equipment": [
      "Existing builder entity and navigation",
      "Accessible real repair supplies",
      "Saved layout version and recoverable before/after block journal"
    ],
    "issue": 82
  },
  {
    "key": "profession:foreman",
    "group": "Special roles",
    "title": "[Profession] Pillager Foreman: Outpost repairs and military construction",
    "summary": "Extend the dedicated Pillager Foreman with faction-owned repair and military commissions, while permanent defeat and destroyed spawn sites remain authoritative.",
    "inputs": [
      "Faction-authorized outpost/military construction or repair plan",
      "Actual materials and surviving faction stores",
      "Existing live Foreman or valid undestroyed recruitment mechanism"
    ],
    "outputs": [
      "Commissioned faction structures/approved repairs",
      "Real military construction shortages",
      "Tracked repair/construction outcomes"
    ],
    "staff": [
      "Dedicated hostile Pillager Foreman entity; never present in a friendly Mayor profession dropdown"
    ],
    "equipment": [
      "Faction construction supplies and safe work access",
      "Saved original layouts and recovery journals",
      "Authoritative settlement defeat/spawn-site records"
    ],
    "issue": 83
  },
  {
    "key": "profession:citizen",
    "group": "Special roles",
    "title": "[Profession] Ordinary Resident: Casual hauling and safe cleanup",
    "summary": "Extend ordinary managed Residents with optional casual hauling and safe item cleanup while preserving citizen appearance0, existing native villagers and freely accessible player stores.",
    "inputs": [
      "Approved public hauling/cleanup request",
      "Actual loose items or linked-store surplus",
      "Available real destination storage and worker pack space"
    ],
    "outputs": [
      "The same items physically hauled into approved stores",
      "Safe cleanup status and shortages",
      "Unchanged resident identity and home reservation"
    ],
    "staff": [
      "Living managed ordinary Resident/citizen; do not convert existing native villagers or special entities"
    ],
    "equipment": [
      "Native carried inventory",
      "Accessible approved public stores",
      "Safe loaded path and explicit cleanup area"
    ],
    "issue": 84
  },
  {
    "key": "profession:caravan_crew",
    "group": "Special roles",
    "title": "[Profession] Caravan Crew: Real loading, unloading and rest-stop deliveries",
    "summary": "Extend existing caravan crew entities with physical loading/unloading, local deliveries and supplied rest stops, preserving journey/cargo journals and their distinct crew identities.",
    "inputs": [
      "Existing convoy and actual accepted cargo contract",
      "Native source/destination and pack-animal inventories",
      "Real food/rest-stop supplies and reachable loading areas"
    ],
    "outputs": [
      "The same cargo loaded, transported and unloaded once",
      "Local delivery and rest-stop receipts",
      "Visible space, food, route and crew shortages"
    ],
    "staff": [
      "Existing caravan crew and pack animals tied to one journey; not ordinary Mayor-assigned professions"
    ],
    "equipment": [
      "Native carried/animal inventories",
      "Accessible source, destination and rest-stop stores",
      "Surveyed physical route and cargo custody journal"
    ],
    "issue": 85
  }
];
export const SUPPLY_HOSTS={
  "cottage": [],
  "market": [
    "trader"
  ],
  "inn": [
    "innkeeper",
    "cook"
  ],
  "enchanter": [
    "librarian"
  ],
  "trader": [
    "trader"
  ],
  "blacksmith": [
    "blacksmith",
    "miner"
  ],
  "repair": [
    "repairer",
    "miner",
    "engineer"
  ],
  "fletcher": [
    "fletcher"
  ],
  "tailor": [
    "tailor"
  ],
  "well": [],
  "guard_station": [],
  "lookout": [],
  "wall": [],
  "armory": [
    "armorer",
    "quartermaster"
  ],
  "town_square": [],
  "bunker": [],
  "survival_vault": [],
  "moated_fortress": [],
  "church": [
    "cleric"
  ],
  "cathedral": [
    "cleric"
  ],
  "castle": [],
  "spire": [],
  "apartment": [],
  "school": [
    "librarian",
    "teacher"
  ],
  "tavern": [
    "trader",
    "innkeeper",
    "cook"
  ],
  "restaurant": [
    "trader",
    "cook"
  ],
  "library": [
    "librarian",
    "archivist"
  ],
  "pet_store": [
    "trader",
    "petkeeper"
  ],
  "kennel": [
    "petkeeper"
  ],
  "doctor": [
    "cleric",
    "healer",
    "herbalist"
  ],
  "hut": [],
  "shed": [],
  "house_timber": [],
  "house_stone": [],
  "house_townhouse": [],
  "house_courtyard": [],
  "house_chalet": [],
  "house_farmhouse": [],
  "house_garden": [
    "gardener"
  ],
  "house_tower": [],
  "house_hillside": [],
  "house_modern": [],
  "mini_mansion": [],
  "mansion": [],
  "bakery": [
    "baker"
  ],
  "granary": [
    "farmer",
    "storekeeper"
  ],
  "windmill": [
    "miller"
  ],
  "sawmill": [
    "carpenter",
    "engineer"
  ],
  "greenhouse": [
    "gardener",
    "herbalist"
  ],
  "bathhouse": [
    "bath_attendant"
  ],
  "town_hall": [
    "clerk"
  ],
  "post_office": [
    "courier"
  ],
  "stable": [
    "stablehand"
  ],
  "observatory": [
    "astronomer"
  ],
  "mega_eiffel": [],
  "mega_sphinx": [],
  "mega_clock": [],
  "mega_empire": [],
  "mega_stadium": [],
  "mega_pyramid": [],
  "mega_colosseum": [],
  "mega_parthenon": [],
  "mega_pantheon": [],
  "mega_taj": [],
  "mega_hagia": [],
  "mega_notre": [],
  "mega_basil": [],
  "mega_angkor": [],
  "mega_borobudur": [],
  "mega_chichen": [],
  "mega_petra": [],
  "mega_himeji": [],
  "mega_forbidden": [],
  "mega_versailles": [],
  "mega_neuschwanstein": [],
  "mega_alhambra": [],
  "mega_mont": [],
  "mega_pisa": [],
  "mega_cn": [],
  "mega_space": [],
  "mega_burj": [],
  "mega_chrysler": [],
  "mega_flatiron": [],
  "mega_brandenburg": [],
  "mega_arc": [],
  "mega_bridge": [],
  "mega_opera": [],
  "mega_spiral": [],
  "mega_crystal": []
};
