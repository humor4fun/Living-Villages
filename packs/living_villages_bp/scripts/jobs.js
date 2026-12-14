import {hostile} from "./factions.js";
import {WORKER_JOBS,WORKER_ORDER} from "./worker-catalog.js";
import {blueprint} from "./blueprints.js";
import {designMetadata} from "./design-metadata.js";
const buy=(item,n)=>({item,n,buy:true}),sell=(item,n,price=1)=>({item,n,price});
const profile=(name,skin,stations,offers)=>({name,skin,stations:stations.map(t=>"minecraft:"+t),offers});
export const SPECIALISTS={
  baker:profile("Baker","farmer",["smoker","composter","barrel"],[buy("wheat",20),sell("bread",6),sell("cookie",12),sell("pumpkin_pie",2),sell("cake",1,4)]),
  miller:profile("Miller","farmer",["grindstone","composter","hay_block","barrel"],[buy("wheat",20),buy("wheat_seeds",32),sell("bread",6),sell("hay_block",2),sell("pumpkin_seeds",6)]),
  carpenter:profile("Carpenter","toolsmith",["crafting_table","smithing_table","barrel"],[buy("stick",32),sell("chest",1,2),sell("barrel",1,2),sell("crafting_table",1),sell("wooden_axe",1)]),
  gardener:profile("Gardener","farmer",["composter","cauldron","barrel"],[buy("wheat_seeds",24),sell("bone_meal",6),sell("flower_pot",3),sell("melon_seeds",6),sell("composter",1,2)]),
  herbalist:profile("Herbalist","cleric",["brewing_stand","cauldron","barrel"],[buy("brown_mushroom",12),buy("red_mushroom",12),sell("honey_bottle",2,3),sell("sugar",8),sell("glass_bottle",6)]),
  healer:profile("Healer","cleric",["brewing_stand","cauldron","barrel"],[buy("honey_bottle",4),sell("golden_apple",1,8),sell("honey_bottle",1,2),sell("bread",4),sell("white_wool",3)]),
  cook:profile("Cook","butcher",["smoker","crafting_table","barrel"],[buy("potato",26),buy("carrot",22),sell("cooked_beef",3,2),sell("cooked_chicken",4,2),sell("baked_potato",6)]),
  innkeeper:profile("Innkeeper","butcher",["barrel","smoker","crafting_table"],[buy("wheat",20),sell("bread",5),sell("cooked_porkchop",3,2),sell("white_bed",1,4),sell("lantern",2,3)]),
  teacher:profile("Teacher","librarian",["lectern","bookshelf","crafting_table"],[buy("paper",24),buy("book",12),sell("book",3,2),sell("feather",4),sell("bookshelf",1,4)]),
  archivist:profile("Archivist","librarian",["bookshelf","lectern","barrel"],[buy("paper",24),buy("ink_sac",12),sell("book",3,2),sell("bookshelf",1,4),sell("compass",1,4)]),
  courier:profile("Courier","cartographer",["barrel","bookshelf","chest"],[buy("paper",24),buy("feather",16),sell("compass",1,4),sell("lead",1,3),sell("bread",5)]),
  stablehand:profile("Stablehand","leatherworker",["cauldron","hay_block","barrel"],[buy("wheat",20),buy("leather",6),sell("lead",1,3),sell("hay_block",2),sell("leather_horse_armor",1,6)]),
  astronomer:profile("Astronomer","cartographer",["bookshelf","barrel","lectern"],[buy("amethyst_shard",12),buy("paper",24),sell("spyglass",1,6),sell("clock",1,5),sell("compass",1,4)]),
  miner:profile("Miner","toolsmith",["grindstone","anvil","barrel"],[buy("coal",16),buy("raw_iron",8),sell("iron_pickaxe",1,4),sell("torch",16),sell("stone_pickaxe",1)]),
  engineer:profile("Engineer","toolsmith",["smithing_table","crafting_table","barrel"],[buy("iron_ingot",6),buy("redstone",16),sell("living_villages:item_pipe",8,2),sell("living_villages:quarry_frame",8),sell("piston",1,4)]),
  clerk:profile("Town Clerk","librarian",["lectern","bookshelf","barrel"],[buy("paper",24),buy("book",12),sell("book",3,2),sell("clock",1,5),sell("lantern",2,3)]),
  petkeeper:profile("Pet Keeper","leatherworker",["cauldron","hay_block","barrel"],[buy("bone",16),buy("leather",6),sell("lead",1,3),sell("cod",4),sell("salmon",4)]),
  bath_attendant:profile("Bath Attendant","shepherd",["cauldron","barrel","crafting_table"],[buy("white_wool",18),sell("white_wool",3),sell("bucket",1,3),sell("glass_bottle",6),sell("honey_bottle",1,2)]),
  quartermaster:profile("Quartermaster","armorer",["barrel","chest","anvil"],[buy("iron_ingot",6),buy("coal",16),sell("shield",1,5),sell("arrow",16),sell("iron_helmet",1,5)]),
  storekeeper:profile("Storekeeper","farmer",["barrel","hay_block","chest"],[buy("wheat",20),buy("potato",26),sell("hay_block",2),sell("chest",1,2),sell("bread",5)])
};
// Citizens can take these familiar jobs without replacing their entity. Fresh
// native workers and all existing villagers retain their original trade state.
export const FAMILIAR={
  blacksmith:profile("Blacksmith","armorer",["blast_furnace"],[buy("iron_ingot",6),buy("coal",16),sell("iron_helmet",1,5),sell("iron_chestplate",1,9),sell("shield",1,5)]),
  repairer:profile("Repairer","toolsmith",["smithing_table"],[buy("iron_ingot",6),buy("coal",16),sell("iron_pickaxe",1,4),sell("iron_axe",1,4),sell("anvil",1,18)]),
  fletcher:profile("Fletcher","fletcher",["fletching_table"],[buy("stick",32),buy("flint",24),sell("arrow",16),sell("bow",1,3),sell("crossbow",1,7)]),
  tailor:profile("Tailor","shepherd",["loom"],[buy("white_wool",18),buy("string",24),sell("white_wool",3),sell("shears",1,2),sell("white_bed",1,4)]),
  librarian:profile("Librarian","librarian",["lectern"],[buy("paper",24),buy("book",12),sell("bookshelf",1,4),sell("book",3,2),sell("compass",1,4)]),
  farmer:profile("Farmer","farmer",["composter"],[buy("wheat",20),buy("carrot",22),buy("potato",26),sell("bread",6),sell("golden_carrot",3,3)]),
  cleric:profile("Cleric","cleric",["brewing_stand"],[buy("rotten_flesh",32),sell("redstone",4),sell("glowstone",2),sell("lapis_lazuli",2),sell("ender_pearl",1,5)]),
  armorer:profile("Armorer","armorer",["blast_furnace"],[buy("iron_ingot",6),buy("coal",16),sell("iron_helmet",1,5),sell("iron_chestplate",1,9),sell("shield",1,5)]),
  trader:profile("Trader","cartographer",["barrel"],[buy("wheat",20),sell("bread",6),sell("torch",16),sell("glass",8),sell("lead",1,3)])
};
export const JOBS={...SPECIALISTS,...FAMILIAR,...WORKER_JOBS};
// Numeric appearance IDs are a save contract: append new roles; never reorder.
export const JOB_ORDER=["baker","miller","carpenter","gardener","herbalist","healer","cook","innkeeper","teacher","archivist","courier","stablehand","astronomer","miner","engineer","clerk","petkeeper","bath_attendant","quartermaster","storekeeper","blacksmith","repairer","fletcher","tailor","librarian","farmer","cleric","armorer","trader",...WORKER_ORDER];
export const CUSTOM_RESIDENT="living_villages:resident";
export const POPULATION={defaultLimit:32,max:64,activeMax:128,arrivalInterval:400,recordAdmissionBytes:450000};
export const populationLimit=v=>v.populationLimit ?? (hostile(v) || v.completed.length>=20 ? POPULATION.max : v.completed.length>=10 ? 48 : POPULATION.defaultLimit);
export const roleLabel=role=>JOBS[role]?.name ?? (role==="citizen" ? "Villager" : role[0].toUpperCase()+role.slice(1));
const EXTRAS={school:["teacher"],library:["archivist"],doctor:["healer","herbalist"],restaurant:["cook"],tavern:["innkeeper","cook"],inn:["innkeeper","cook"],stable:["stablehand"],kennel:["petkeeper"],pet_store:["petkeeper"],observatory:["astronomer"],granary:["storekeeper"],greenhouse:["herbalist"],sawmill:["engineer"],repair:["miner","engineer"],blacksmith:["miner"],bathhouse:["bath_attendant"],armory:["quartermaster"]};
const ROOMS={teacher:["classroom"],archivist:["library","records_room","study"],healer:["ward","consulting_room"],herbalist:["herb_room","potting_room","plant_nursery"],cook:["kitchen"],innkeeper:["dining_room","taproom"],stablehand:["feed_room","stable"],petkeeper:["pet_room","kennel"],astronomer:["observatory"],storekeeper:["grain_store","storehouse"],engineer:["workshop","saw_room"],miner:["workshop"],bath_attendant:["changing_room","linen_room"],quartermaster:["storehouse","workshop"]};
const PRIMARY_STATIONS={baker:"minecraft:composter",miller:"minecraft:composter",carpenter:"minecraft:smithing_table",gardener:"minecraft:composter",courier:"minecraft:barrel",clerk:"minecraft:lectern"};
const cache=new Map(),key=p=>`${p.x},${p.y},${p.z}`;
const free=t=>t==="minecraft:air" || t?.endsWith("_carpet");
export function workplacesFor(b) {
  const id=[b.id,b.variant,b.layoutSeed ?? 0,b.decorVersion ?? 0].join(":");if(cache.has(id))return cache.get(id);
  const meta=designMetadata(b.id,b.variant,null,b.layoutSeed ?? 0,b.decorVersion ?? 0),base=meta.workplaces.map((j,i)=>({...j,slot:i,custom:Object.hasOwn(SPECIALISTS,j.role),stationType:PRIMARY_STATIONS[j.role] ?? FAMILIAR[j.role]?.stations[0]}));
  if(!EXTRAS[b.id])return base;
  const plan=blueprint(b.id,b.variant,null,b.layoutSeed ?? 0,b.decorVersion ?? 0),cells=new Map(plan.blocks.map(c=>[key(c),c]));
  const stations=new Set(base.map(j=>key(j.station))),standing=new Set(base.map(key));
  const forbidden=new Set((plan.beds ?? []).flatMap(p=>[key(p),key({...p,z:p.z+1})]));
  for(const stair of plan.stairs ?? [])for(const p of stair.steps)forbidden.add(key(p));
  const get=(x,y,z)=>cells.get(`${x},${y},${z}`)?.type;
  for(const role of EXTRAS[b.id]) {
    if(base.some(j=>j.role===role))continue;
    const types=JOBS[role].stations;
    const roomRank=c=>(plan.rooms ?? []).some(r=>(ROOMS[role] ?? []).includes(r.name) && c.y===r.y && c.x>r.x0 && c.x<r.x1 && c.z>r.z0 && c.z<r.z1) ? 0 : 1;
    const candidates=plan.blocks.filter(c=>types.includes(c.type) && !stations.has(key(c))).sort((a,b)=>roomRank(a)-roomRank(b) || types.indexOf(a.type)-types.indexOf(b.type) || a.y-b.y || a.x-b.x || a.z-b.z);
    let chosen;
    for(const station of candidates) {
      for(const [dx,dz] of [[1,0],[-1,0],[0,1],[0,-1]]) {
        const p={x:station.x+dx,y:station.y,z:station.z+dz};
        if(forbidden.has(key(p)) || standing.has(key(p)) || !free(get(p.x,p.y,p.z)) || get(p.x,p.y+1,p.z)!=="minecraft:air" || [undefined,"minecraft:air","minecraft:water","minecraft:ladder"].includes(get(p.x,p.y-1,p.z)))continue;
        chosen={...p,role,slot:"role:"+role,custom:true,station:{x:station.x,y:station.y,z:station.z},stationType:station.type};break;
      }
      if(chosen)break;
    }
    if(chosen){base.push(chosen);stations.add(key(chosen.station));standing.add(key(chosen));}
  }
  if(cache.size>=256)cache.delete(cache.keys().next().value);cache.set(id,base);return base;
}
export function residentPhase(time) {return time>=12000 || time<1000 ? "home" : time>=9000 ? "gather" : "work";}
export function biomeMark(palette) {
  const id=palette?.id;
  return ({desert:1,badlands:1,jungle:2,savanna:3,snowy:4,swamp:5,mangrove:5,taiga:6})[id] ?? ({acacia:3,jungle:2,mangrove:5,spruce:6})[palette?.wood] ?? 0;
}
