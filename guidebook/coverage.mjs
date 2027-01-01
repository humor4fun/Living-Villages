// Every gameplay module needs a reader-facing topic, or an explicit support mapping.
// New modules/entities/recipes fail guidebook checks until they are documented.
export const TOPIC_SOURCES={
 villages:['survey-preview','construction-clearing','construction-clearing-runtime','construction-clearing-native','main','domain','economy','storage','journal','block-states','lighting','light-paver','building-lighting','settlement-lighting','streetscape','streetscape-runtime'],
 buildings:['blueprints','architecture','architecture-catalog','architectural-details','architectural-materials','civic','design-index','design-metadata','mega-structures','mega-catalog'],
 // #moats-and-gardens and #moat-control-status cover the current player controls,
 // dry commissioning, unpaid legacy claims and PRIVATE custody/journal support.
 // A support mapping is not a claim that paid Bedrock filling is implemented.
 defences:['defensive-architecture','moat-claims','moat-commission','moat-controls','moat-journal','moat-native-custody','moat-native-payments','moat-requests','moat-runtime','moat-vessels'],
 interiors:['decorations','room-catalog','room-interiors','room-loot','loot-runtime','building-safety'],
 // Town Clerk capture, priorities and supplied copies: #town-clerk-ledger.
 // Supplied bath eligibility, real water/towel use and interruption: #bath-recovery.
 people:['block-support','roster-scheduler','role-catalog','clinic','herbalist','herbalist-sites','bathhouse','housing','jobs','residents-runtime','worker-catalog','worker-validation','workforce-runtime','workforce-ui','service-orders','service-native','baker','baker-custody','tailor','tailor-delivery','bakery-custody','bakery-recipes','miller','miller-plan','miller-signature','household-pantry','storekeeper','worker-stores','worker-navigation','worker-production','worker-quarries','worker-exploration','worker-colonies','infrastructure','worker-upgrades','clerk-events','clerk-reports','clerk-sources','clerk-ledger','clerk-runtime','clerk','clerk-copy'],

 biomes:['palettes','biome-runtime','local-materials'],
 factions:['factions','pillager-style','hostile-sites','hostile-markers'],
 reinforcement:['building-info','building-plaques','reinforcement','reinforcement-runtime'],
 // Farmer plans/reserves and native pending ownership: #field-and-forest,
 // #farmer-crop-plans, #farmer-seed-reserves, #farmer-harvest-recovery.
 // Gardener explicit planting, reserves, demand and native recovery:
 // #gardener-public-plots on the same field-and-forest reader-facing page.
 // Rancher orders and retained native carrier are described on field-and-forest; milk/breeding remain explicitly unfinished in Bedrock.
 // #field-and-forest covers marking one tree, hauling timber and Arborist renewal.
 forestry:['lumberjack','trees','tree-runtime','stumps','farmer-plan','farmer-custody','gardener','rancher-policy','rancher'],
 // Miner surveys, harvest supplies and single-cell commissions: #mining-crews.
 machinery:['miner','machinery','machinery-runtime','pump-packets','pump-tiers','quarry-cargo','quarry-visuals'],
 roads:['road-materials','road-inspection','roads','roads-runtime','bridge-geometry','bridges-runtime','explorer-evidence','explorer-report','explorer-expedition','explorer-motion'],
 supplies:['networks','supply-plans','supply-graph','supply-status','supply-bedrock','supply-ui'],caravans:['caravans','caravans-runtime'],gravestones:['gravestones-runtime'],autonomy:['autonomy']
};
export const ENTITY_TOPICS={builder:'villages',merchant:'people',resident:'people',pillager_builder:'factions',pillager_resident:'factions',hostile_marker:'factions',grave_inventory:'gravestones',pump_packet:'machinery',quarry_arm:'machinery',quarry_beam:'machinery',quarry_drill:'machinery',quarry_load:'machinery',caravan_crew:'caravans',caravan_llama:'caravans',caravan_guide:'caravans',worker_guide:'people',farmer_custody:'forestry',rancher_custody:'forestry'};
export const BLOCK_TOPICS={construction_site:'villages',light_paver:'villages',gravestone:'gravestones',quarry:'machinery',quarry_frame:'machinery',item_pipe:'machinery',item_pump:'machinery',...Object.fromEntries(Array.from({length:7},(_,i)=>['item_pump_tier'+(i+2),'machinery'])),pillager_standard:'factions',hostile_spawn_site:'factions',victory_monument:'factions',...Object.fromEntries(['oak','spruce','birch','jungle','acacia','dark_oak','mangrove','cherry','pale_oak'].map(w=>[w+'_stump','forestry']))};
export const RECIPE_TOPICS={tailor_carrier:'people',light_paver:'villages',quarry:'machinery',quarry_frame:'machinery',item_pipe:'machinery',item_pump:'machinery',...Object.fromEntries(Array.from({length:7},(_,i)=>['item_pump_tier'+(i+2),'machinery'])),upgrade_drill_bit:'machinery',pillager_standard:'factions'};
export const ENTITY_ART={builder:'person--builder.png',merchant:'person--trader.png',resident:'person--citizen.png',pillager_builder:'person--foreman.png',pillager_resident:'person--settler.png',hostile_marker:'hostile-sites.svg',grave_inventory:null,pump_packet:null,quarry_arm:null,quarry_beam:null,quarry_drill:null,quarry_load:null,caravan_crew:'person--trader.png',caravan_llama:'scene--caravan.png',caravan_guide:null,worker_guide:null,farmer_custody:null,rancher_custody:null};

// Native issue-10 modules use the same reader topics and illustrated Java command page.
export const JAVA_PUBLIC_SPACE_SOURCES={
 'PublicSpaces.java':'villages',
 'PublicSpaceRules.java':'reinforcement',
 'PublicBlastLedger.java':'reinforcement',
 'PublicBlastRecovery.java':'reinforcement',
 'PublicDropPublication.java':'reinforcement',
 'mixin/PublicDropItemMixin.java':'reinforcement',
 'mixin/PublicDropHopperMixin.java':'reinforcement',
 'mixin/PublicBlastMutationMixin.java':'reinforcement',
 'PublicSpaceCommands.java':'commands',
 'mixin/PublicExplosionMixin.java':'reinforcement'
};
