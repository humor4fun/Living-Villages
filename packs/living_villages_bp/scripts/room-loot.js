import {ROOM_TYPES} from "./room-catalog.js";
import {pillagerStyle,PILLAGER_STANDARD} from "./pillager-style.js";
// Original, modest supply tables. Room purpose chooses the main contents;
// the saved building palette contributes local materials and food.
const e=(id,min=1,max=min,weight=1)=>({id:"minecraft:"+id,min,max,weight});
const TABLES={
  refreshments:[e("apple",2,5,4),e("melon_slice",3,7,4),e("sweet_berries",2,5,3),e("honey_bottle",1,2,3),e("glass_bottle",2,5,4)],
  grain:[e("wheat",6,16,5),e("wheat_seeds",4,12,4),e("bread",2,5,3),e("hay_block",1,3,3),e("potato",2,6)],
  mail:[e("paper",4,12,5),e("feather",1,4,3),e("ink_sac",1,3,3),e("book",1,3,2),e("string",2,5)],
  garden:[e("wheat_seeds",3,8,4),e("melon_seeds",1,4,3),e("pumpkin_seeds",1,4,3),e("bone_meal",2,6,4),e("flower_pot",1,3)],
  bath:[e("bowl",1,4,3),e("glass_bottle",2,5,3),e("white_wool",1,3,4),e("bucket",1,1,2),e("honey_bottle",1,2)],
  stable:[e("wheat",3,9,4),e("hay_block",1,3,4),e("leather",1,4,3),e("lead",1,1,2),e("apple",1,3,3)],
  kitchen:[e("bread",2,5,4),e("apple",1,4,3),e("carrot",2,6,3),e("potato",2,6,3),e("coal",1,4),e("bowl",1,3),e("cooked_beef",1,3)],
  bedroom:[e("bread",1,3,3),e("apple",1,2,3),e("paper",1,4),e("string",1,3),e("feather",1,2),e("white_wool",1,2)],
  library:[e("book",1,4,4),e("paper",3,10,4),e("feather",1,3,2),e("ink_sac",1,3,2),e("torch",2,6)],
  workshop:[e("stick",3,9,4),e("coal",2,6,3),e("iron_ingot",1,3,2),e("stone_pickaxe"),e("flint",1,4),e("oak_planks",3,8,3)],
  ward:[e("honey_bottle",1,2,3),e("glass_bottle",1,4,4),e("sugar",2,5,3),e("red_mushroom",1,2),e("brown_mushroom",1,2),e("bread",1,3)],
  treasury:[e("gold_ingot",1,4,3),e("emerald",1,2,2),e("iron_ingot",2,6,4),e("gold_nugget",3,9,4),e("amethyst_shard",1,3),e("book",1,2)],
  storehouse:[e("oak_log",2,5,3),e("cobblestone",4,12,4),e("wheat",3,9,3),e("coal",2,6,2),e("string",2,5),e("torch",3,8)],
  pet:[e("bone",3,8,4),e("beef",1,3,3),e("salmon",1,3,3),e("lead",1,1,2),e("string",2,6),e("bowl",1,2)],
  armory:[e("iron_ingot",1,4,3),e("stone_sword",1,1,2),e("arrow",3,9,4),e("leather",1,4,3),e("coal",1,4),e("shield",1,1,1)],
  church:[e("book",1,2,3),e("paper",2,6,3),e("bread",1,4,3),e("gold_nugget",1,4),e("torch",2,5)]
};
// Modest raider supplies retain the room's purpose and add a saved-theme token.
const RAID_TABLES={
 kitchen:[e("potato",3,8,5),e("carrot",3,7,4),e("bread",2,5,4),e("cooked_beef",1,3,3),e("bowl",1,3),e("coal",2,5)],
 bedroom:[e("bread",1,3,3),e("potato",2,5,4),e("gray_wool",1,3,4),e("string",2,5,3),e("leather",1,3),e("arrow",2,5)],
 library:[e("paper",4,10,5),e("book",1,3,3),e("ink_sac",1,3,4),e("feather",1,3,3),e("string",2,5)],
 workshop:[e("iron_ingot",1,3,4),e("coal",2,6,4),e("flint",2,5,4),e("stick",3,8,3),e("string",2,5,3),e("stone_axe")],
 armory:[e("crossbow",1,1,2),e("arrow",6,14,6),e("flint",2,5,3),e("iron_ingot",1,3,3),e("leather",1,3,3),e("string",2,5,3)],
 treasury:[e("emerald",1,3,4),e("gold_ingot",1,3,3),e("iron_ingot",2,5,4),e("gold_nugget",3,8,4),e("paper",2,5,2)],
 storehouse:[e("oak_log",2,5,4),e("cobblestone",4,12,4),e("potato",2,6,3),e("wheat",3,8,3),e("coal",2,5,3),e("string",2,5,3)],
 church:[e("book",1,2,3),e("paper",2,6,4),e("bone",1,3,3),e("gold_nugget",1,4,2),e("coal",1,3,2)]
};
const BIOMES={
  plains:[e("wheat",2,5),e("oak_sapling",1,2),e("apple",1,2)],taiga:[e("spruce_sapling",1,2),e("sweet_berries",2,5)],
  snowy:[e("snowball",2,6),e("spruce_sapling",1,2),e("rabbit_hide",1,2)],desert:[e("sand",2,5),e("cactus",1,3),e("sandstone",1,3)],
  savanna:[e("acacia_sapling",1,2),e("wheat",2,5)],jungle:[e("bamboo",2,6),e("cocoa_beans",2,5),e("jungle_sapling",1,2)],
  birch:[e("birch_sapling",1,2),e("honey_bottle",1,1)],dark_forest:[e("dark_oak_sapling",1,2),e("brown_mushroom",1,3)],
  swamp:[e("waterlily",1,3),e("brown_mushroom",1,3)],mangrove:[e("mangrove_propagule",1,2),e("mud",2,5)],
  cherry:[e("cherry_sapling",1,2),e("pink_petals",2,5)],badlands:[e("red_sand",2,5),e("gold_nugget",1,3)],
  volcanic:[e("blackstone",2,6),e("flint",1,3)],pale:[e("pale_oak_sapling",1,2),e("resin_clump",1,3)]
};
export function lootProfile(id,room) {
  if(room==="wine_cellar"||room==="taproom")return "refreshments";
  if(ROOM_TYPES[room])return ROOM_TYPES[room].profile;
  if(["mail_room","sorting_room","records_room","council_room","meeting_room"].includes(room))return "mail";
  if(["plant_nursery","potting_room","seed_room"].includes(room) || id==="greenhouse")return "garden";
  if(["bath_room","changing_room","linen_room"].includes(room))return "bath";
  if(["grain_store","weigh_room","mill_room"].includes(room))return "grain";
  if(id==="stable")return "stable";
  if(room==="bakery")return "kitchen";
  if(["saw_room","timber_store"].includes(room))return "workshop";
  if(["treasury","throne_room"].includes(room))return "treasury";
  if(["library","study","classroom","reading_room","observatory"].includes(room))return "library";
  if(["kitchen","dining_room","taproom","feed_room"].includes(room))return "kitchen";
  if(["ward","consulting_room","herb_room"].includes(room) || id==="doctor")return "ward";
  if(["pet_room","kennel","stable"].includes(room) || ["pet_store","kennel"].includes(id))return "pet";
  if(["bedroom","living_room","sitting_room","foyer","jail_cell"].includes(room))return "bedroom";
  if(room==="workshop" || ["blacksmith","repair","fletcher","tailor","shed"].includes(id))return "workshop";
  if(["armory","guard_station","lookout","wall"].includes(id) || room==="guard_room")return "armory";
  if(["church","cathedral"].includes(id))return "church";
  if(["library","school","enchanter","spire"].includes(id))return "library";
  if(["restaurant","tavern","inn"].includes(id))return "kitchen";
  return "storehouse";
}
function random(seed) {
  let state=2166136261;for(const c of seed)state=Math.imul(state^c.charCodeAt(0),16777619);
  return n=>{state=(Math.imul(state,1664525)+1013904223)>>>0;return state%n;};
}
export function roomLoot(building,container,villageId="") {
  const raider=pillagerStyle(building.palette);
  const roll=random(villageId+":"+building.id+":"+building.variant+":"+(building.layoutSeed ?? 0)+":"+container.key+(raider ? ":pillager_v1" : ""));
  const profile=lootProfile(building.id,container.room),pool=[...(raider ? RAID_TABLES[profile] ?? TABLES[profile] : TABLES[profile])],items=[];
  const draws=3+roll(2);
  for(let i=0;i<draws && pool.length;i++) {
    let pick=roll(pool.reduce((n,e)=>n+e.weight,0)),index=0;
    while(pick>=pool[index].weight){pick-=pool[index].weight;index++;}
    const [entry]=pool.splice(index,1);items.push({typeId:entry.id,amount:entry.min+roll(entry.max-entry.min+1)});
  }
  const local=BIOMES[building.palette?.id] ?? [e(building.palette?.wood==="mangrove" ? "mangrove_propagule" : (building.palette?.wood ?? "oak")+"_sapling",1,2)],entry=local[roll(local.length)];
  items.push({typeId:entry.id,amount:entry.min+roll(entry.max-entry.min+1)});
  if(raider)items.push({typeId:["armory","workshop"].includes(profile) ? "minecraft:arrow" : profile==="treasury" ? PILLAGER_STANDARD : "minecraft:gray_wool",amount:profile==="armory" ? 4 : 1});
  return items.map(item=>({...item,typeId:raider && item.typeId==="minecraft:white_wool" ? "minecraft:gray_wool" : item.typeId==="minecraft:oak_log" ? "minecraft:"+(building.palette?.wood ?? "oak")+"_log" : item.typeId==="minecraft:oak_planks" ? "minecraft:"+(building.palette?.wood ?? "oak")+"_planks" : item.typeId}));
}
