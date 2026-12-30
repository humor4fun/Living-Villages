// Append new role IDs; numeric appearances and saved assignments are stable.
export const WORKER_ORDER=["mayor","explorer","road_builder","pioneer","rancher","lumberjack","arborist","quarry_operator","town_guard","caravan_guard","ranger","raider"];
const role=(name,skin,stations,task,keep={})=>({name,skin,stations:stations.map(s=>"minecraft:"+s),offers:[],task,keep});
export const WORKER_JOBS={
 mayor:role("Mayor","librarian",["lectern","bell","barrel"],"administration"),
 explorer:role("Explorer","cartographer",["cartography_table","barrel"],"explore",{torch:16,bread:8}),
 road_builder:role("Road Builder","toolsmith",["crafting_table","barrel"],"roads",{cobblestone:64,oak_planks:32,torch:16}),
 pioneer:role("Pioneer","farmer",["barrel","crafting_table"],"settle",{bread:16,oak_log:32,cobblestone:64}),
 rancher:role("Rancher","leatherworker",["hay_block","cauldron","barrel"],"animals",{wheat:24,carrot:24,wheat_seeds:24}),
 lumberjack:role("Lumberjack","toolsmith",["crafting_table","barrel"],"lumber",{oak_log:16}),
 arborist:role("Arborist","farmer",["composter","barrel"],"forest",{oak_sapling:16,spruce_sapling:16}),
 quarry_operator:role("Quarry Operator","toolsmith",["smithing_table","barrel"],"quarry",{coal:32,"living_villages:quarry":1,"living_villages:quarry_frame":23,chest:2}),
 town_guard:role("Town Guard","armorer",["bell","barrel"],"defend"),
 caravan_guard:role("Caravan Guard","armorer",["barrel","hay_block"],"escort"),
 ranger:role("Ranger","fletcher",["fletching_table","barrel"],"ranged"),
 raider:role("Raider","armorer",["barrel","anvil"],"attack")
};
export const WORKER={version:1,interval:20,active:16,reads:2048,operations:4,trailLength:1024,trails:48,candidates:24,sitesPerVillage:12,toolReach:3.2,arrival:1.8,stuckTicks:600,advanced:{buildings:10,residents:24,cost:{emerald:32,iron_ingot:32}},colonyCost:{oak_log:64,cobblestone:128,bread:32,white_wool:24}};
export const CROP={wheat:{block:"wheat",seed:"wheat_seeds",mature:7},carrot:{block:"carrots",seed:"carrot",mature:7},potato:{block:"potatoes",seed:"potato",mature:7},beetroot:{block:"beetroot",seed:"beetroot_seeds",mature:7}};
export const LIVESTOCK={cow:{food:"wheat",limit:12},sheep:{food:"wheat",limit:12},pig:{food:"carrot",limit:12},chicken:{food:"wheat_seeds",limit:16}};
export const COMBAT=new Set(["town_guard","caravan_guard","ranger","raider"]);
export const toolTier=id=>({wooden:1,stone:2,iron:3,diamond:4,netherite:5,golden:1})[id?.replace("minecraft:","").split("_")[0]]??0;
const stone=new Set(["stone","cobblestone","granite","diorite","andesite","deepslate","cobbled_deepslate","tuff","calcite","netherrack","end_stone","sandstone","red_sandstone"]);
export function miningTool(type){
 if(typeof type!=="string"||!type.startsWith("minecraft:"))return null;
 const id=type.slice(10);
 if(["dirt","grass_block","coarse_dirt","rooted_dirt","gravel","sand","red_sand","clay","snow_block","mud"].includes(id))return {kind:"shovel",tier:1};
 if(stone.has(id)||["tuff","calcite","sandstone","red_sandstone"].includes(id))return {kind:"pickaxe",tier:1};
 const ore=id.replace(/^lit_/,"").replace(/^deepslate_/,"");
 if(["coal_ore","nether_quartz_ore","nether_gold_ore"].includes(ore))return {kind:"pickaxe",tier:1};
 if(["iron_ore","copper_ore","lapis_ore"].includes(ore))return {kind:"pickaxe",tier:2};
 if(["gold_ore","redstone_ore","lit_redstone_ore","diamond_ore","emerald_ore"].includes(ore))return {kind:"pickaxe",tier:3};
 if(["obsidian","crying_obsidian","ancient_debris"].includes(ore))return {kind:"pickaxe",tier:4};
 return null;
}
export function suitableTool(type,item){
 const need=miningTool(type);
 return !!need&&/^minecraft:(?:wooden|golden|stone|iron|diamond|netherite)_(?:pickaxe|shovel)$/.test(item?.typeId)
  &&item.typeId.endsWith('_'+need.kind)&&toolTier(item.typeId)>=need.tier;
}
export function mineRoute(origin,pattern="branch",count=48){
 const path=[];let p={...origin};const add=(x,y,z)=>{if(path.length>=count||p.y+y< -58)return false;p={x:p.x+x,y:p.y+y,z:p.z+z};path.push({...p});return true;};
 for(let n=0;n<8;n++)if(!add(1,-1,0))return path;
 for(let n=0;path.length<count;n++){
  if(pattern==="gallery"){for(let i=0;i<7;i++)add(n%2?-1:1,0,0);add(0,0,1);}
  else if(pattern==="branch"){for(let i=0;i<3;i++)add(1,0,0);for(let i=0;i<5;i++)add(0,0,n%2?1:-1);for(let i=0;i<5;i++)add(0,0,n%2?-1:1);}
  else add(1,0,0);
 }
 return path;
}
export const workerKey=p=>p.entity?"entity:"+p.entity:`${p.x},${p.y},${p.z}`;
export const workerDistance=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y,a.z-b.z);
