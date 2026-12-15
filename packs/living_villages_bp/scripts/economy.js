// Recipe-equivalent materials, excluding smelting fuel. Decoration costs that
// aren't requested are supplied entirely by the village. Bed/door halves count
// as half an item, and all timber is interchangeable in a builder's request.
export const CONTRIBUTION_RATE = 0.25;
export const LOGS = ["oak","spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"].map(wood=>`minecraft:${wood}_log`);
export const WOOL = ["white","orange","magenta","light_blue","yellow","lime","pink","gray","light_gray","cyan","purple","blue","brown","green","red","black"].map(color=>`minecraft:${color}_wool`);
const RECIPES = {
  "living_villages:light_paver":{"minecraft:cobblestone":.25,"minecraft:glowstone_dust":.25},
  glass_pane:{"minecraft:sand":6/16},smooth_stone:{"minecraft:cobblestone":1},
  spruce_stairs:{logs:3/8},spruce_slab:{logs:1/8},oak_stairs:{logs:3/8},oak_slab:{logs:1/8},stripped_oak_log:{logs:1},
  stone_brick_stairs:{"minecraft:cobblestone":1.5},stone_brick_slab:{"minecraft:cobblestone":.5},
  "living_villages:pillager_standard":{logs:1/16,wool:.5},web:{"minecraft:web":1},
  cobblestone:{"minecraft:cobblestone":1}, oak_log:{logs:1},
  oak_planks:{logs:0.25},spruce_planks:{logs:0.25},oak_fence:{logs:5/12},
  wooden_door:{logs:0.25},glass:{"minecraft:sand":1},
  bed:{logs:3/8,wool:1.5},
  lantern:{logs:1/32,"minecraft:iron_ingot":8/9,"minecraft:coal":0.25},
  crafting_table:{logs:1},loom:{logs:0.5,"minecraft:string":2},
  smoker:{logs:4,"minecraft:cobblestone":8},barrel:{logs:7/4},
  composter:{logs:7/8},fletching_table:{logs:1,"minecraft:flint":2},
  white_wool:{wool:1},green_wool:{wool:1,"minecraft:green_dye":1},
  amethyst_block:{"minecraft:amethyst_block":1},obsidian:{"minecraft:obsidian":1},
  bookshelf:{logs:1.5,"minecraft:book":3},
  enchanting_table:{"minecraft:obsidian":4,"minecraft:diamond":2,"minecraft:book":1},
  lectern:{logs:2,"minecraft:book":3}
};
Object.assign(RECIPES,{
  iron_door:{"minecraft:iron_ingot":1},stone_button:{"minecraft:cobblestone":1},stone_pressure_plate:{"minecraft:cobblestone":2},
  noteblock:{logs:2,"minecraft:redstone":1},cartography_table:{logs:1,"minecraft:paper":2},
  stone_bricks:{"minecraft:cobblestone":1},water:{},
  blast_furnace:{"minecraft:cobblestone":11,"minecraft:iron_ingot":5},
  anvil:{"minecraft:iron_ingot":31},grindstone:{logs:0.75,"minecraft:cobblestone":0.5},
  smithing_table:{logs:1,"minecraft:iron_ingot":2},
  red_wool:{wool:1,"minecraft:red_dye":1},orange_wool:{wool:1,"minecraft:orange_dye":1},
  blue_wool:{wool:1,"minecraft:blue_dye":1},yellow_wool:{wool:1,"minecraft:yellow_dye":1}
});
Object.assign(RECIPES,{
  iron_bars:{"minecraft:iron_ingot":6/16},iron_block:{"minecraft:iron_block":1},
  ladder:{logs:7/24},fence_gate:{logs:1},bell:{"minecraft:bell":1}
});
for(const wood of ["spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"]) {
  RECIPES[wood+"_log"]={logs:1};RECIPES[wood+"_planks"]={logs:0.25};
  RECIPES[wood+"_fence"]={logs:5/12};RECIPES[wood+"_door"]={logs:0.25};RECIPES[wood+"_fence_gate"]={logs:1};
}
export const MASONRY=["granite","diorite","andesite","deepslate","tuff","basalt","terracotta","cobblestone","stone","stone_bricks","mossy_cobblestone","mossy_stone_bricks","sandstone","cut_sandstone","smooth_sandstone","red_sandstone","cut_red_sandstone","smooth_red_sandstone","mud_bricks","cobbled_deepslate","deepslate_bricks","deepslate_tiles","blackstone","polished_blackstone_bricks","calcite"].map(id=>"minecraft:"+id);
MASONRY.push(...["smooth_stone","polished_granite","polished_diorite","polished_andesite","polished_basalt","polished_deepslate","polished_blackstone","polished_tuff","tuff_bricks"].map(id=>"minecraft:"+id));
for(const id of MASONRY)if(!RECIPES[id.replace("minecraft:","")])RECIPES[id.replace("minecraft:","")]={"minecraft:cobblestone":1};
for(const color of ["magenta","light_blue","lime","cyan","pink","purple","gray","light_gray","brown","black"])RECIPES[color+"_wool"]={wool:1,["minecraft:"+color+"_dye"]:1};
Object.assign(RECIPES,{chest:{logs:2},red_carpet:{wool:2/3},green_carpet:{wool:2/3},white_carpet:{wool:2/3},grass_block:{},dirt:{},poppy:{},oak_leaves:{},hay_block:{"minecraft:wheat":9},cauldron:{"minecraft:iron_ingot":7},brewing_stand:{"minecraft:cobblestone":3,"minecraft:blaze_rod":1},gold_block:{"minecraft:gold_block":1}});
for(const wool of WOOL)RECIPES[wool.replace("minecraft:","").replace("_wool","_carpet")]={wool:2/3};
export function billOfMaterials(plan) {
  const result={};
  for(const block of plan.blocks) {
    const id=block.type.replace("minecraft:","");
    if(id==="air") continue;
    const recipe=block.recipe ?? RECIPES[id];
    if(!recipe) throw new Error(`No material recipe for ${block.type}`);
    for(const [resource,quantity] of Object.entries(recipe)) result[resource]=(result[resource] ?? 0)+quantity*(block.amount ?? 1);
  }
  return result;
}
export const materialRecipe=typeId=>RECIPES[typeId.replace("minecraft:","")];
export function contributionCost(plan,special=false) {
  const bill=billOfMaterials(plan);
  const allowed=["logs","minecraft:cobblestone","wool","minecraft:sand"];
  if(special) allowed.push("minecraft:book","minecraft:amethyst_block","minecraft:obsidian","minecraft:iron_block");
  return Object.fromEntries(allowed.map(id=>[id,Math.floor((bill[id] ?? 0)*CONTRIBUTION_RATE+1e-8)]).filter(([,n])=>n>0));
}
export function resourceForItem(typeId,tags=[]) {
  if(LOGS.includes(typeId) || tags.includes("minecraft:logs") || tags.includes("living_villages:builder_logs")) return "logs";
  if(WOOL.includes(typeId) || tags.includes("living_villages:builder_wool")) return "wool";
  if(MASONRY.includes(typeId) || tags.includes("living_villages:builder_masonry"))return "minecraft:cobblestone";
  return typeId;
}
export function resourceName(id) {
  return id==="logs" ? "Any logs" : id==="wool" ? "Any wool" : id==="minecraft:cobblestone" ? "Common masonry" : id.replace("minecraft:","").replaceAll("_"," ");
}

// Shared slot planning for construction and per-building reinforcements.
export function planSupplies(needs,delivered,stacks) {
  const remaining=Object.fromEntries(Object.entries(needs).map(([id,n])=>[id,Math.max(0,n-(delivered[id] ?? 0))]));
  const result=[];
  stacks.forEach((stack,slot)=>{
    if(!stack || stack.protected)return;
    const resource=resourceForItem(stack.typeId,stack.tags);
    const amount=Math.min(stack.amount,remaining[resource] ?? 0);
    if(amount>0) {result.push({slot,typeId:stack.typeId,resource,amount});remaining[resource]-=amount;}
  });
  return result;
}
