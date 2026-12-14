// Recipe-equivalent materials, excluding smelting fuel. Decoration costs that
// aren't requested are supplied entirely by the village. Bed/door halves count
// as half an item, and all timber is interchangeable in a builder's request.
export const CONTRIBUTION_RATE = 0.25;
export const LOGS = ["oak","spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"].map(wood=>`minecraft:${wood}_log`);
export const WOOL = ["white","orange","magenta","light_blue","yellow","lime","pink","gray","light_gray","cyan","purple","blue","brown","green","red","black"].map(color=>`minecraft:${color}_wool`);
const RECIPES = {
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
export function billOfMaterials(plan) {
  const result={};
  for(const block of plan.blocks) {
    const id=block.type.replace("minecraft:","");
    if(id==="air") continue;
    const recipe=RECIPES[id];
    if(!recipe) throw new Error(`No material recipe for ${block.type}`);
    for(const [resource,quantity] of Object.entries(recipe)) result[resource]=(result[resource] ?? 0)+quantity;
  }
  return result;
}
export function contributionCost(plan,special=false) {
  const bill=billOfMaterials(plan);
  const allowed=["logs","minecraft:cobblestone","wool","minecraft:sand"];
  if(special) allowed.push("minecraft:book","minecraft:amethyst_block","minecraft:obsidian","minecraft:iron_block");
  return Object.fromEntries(allowed.map(id=>[id,Math.floor((bill[id] ?? 0)*CONTRIBUTION_RATE+1e-8)]).filter(([,n])=>n>0));
}
export function resourceForItem(typeId) {
  if(LOGS.includes(typeId)) return "logs";
  if(WOOL.includes(typeId)) return "wool";
  return typeId;
}
export function resourceName(id) {
  return id==="logs" ? "Any logs" : id==="wool" ? "Any wool" : id.replace("minecraft:","").replaceAll("_"," ");
}
