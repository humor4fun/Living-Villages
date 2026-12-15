import {WOODS} from "./palettes.js";
import {LIGHT_PAVER} from "./lighting.js";

const ROCK=new Set(["stone","cobblestone","sandstone","red_sandstone","granite","diorite","andesite","deepslate","cobbled_deepslate","tuff","calcite","blackstone","basalt","terracotta"].map(t=>"minecraft:"+t));
const SOIL=new Set(["grass_block","dirt","coarse_dirt","podzol","sand","red_sand","stone","mud","snow_block","moss_block","mycelium","terracotta"].map(t=>"minecraft:"+t));
const FLOWERS=new Set(["poppy","dandelion","fern","deadbush","brown_mushroom","red_mushroom"].map(t=>"minecraft:"+t));
const TREE_BIOMES=new Set(["plains","taiga","savanna","jungle","birch","dark_forest","swamp","mangrove","cherry","pale"]);
function common(values) {
  const counts=new Map();for(const value of values)counts.set(value,(counts.get(value) ?? 0)+1);
  return [...counts].sort((a,b)=>b[1]-a[1] || a[0].localeCompare(b[0]))[0]?.[0];
}
// Source-filtered observations take priority. Native biome ecology supplies
// resources that a small sampling grid may miss. Extension rules explicitly
// declare their palette's shell materials local to their matching source biome.
export function localPalette(selected,{biomeId,at,samples,registered=false,groundTypes=[]}) {
  const native=biomeId.startsWith("minecraft:"),woodSeen=common(samples.flatMap(s=>WOODS.filter(w=>["minecraft:"+w+"_log","minecraft:"+w+"_leaves"].includes(s.typeId))));
  const wood=woodSeen ?? (registered || (native && /plains|forest|meadow|taiga|savanna|jungle|swamp|cherry|pale|grove/.test(biomeId) && TREE_BIOMES.has(selected.id)) ? selected.wood : null);
  const observedRock=common(samples.filter(s=>ROCK.has(s.typeId)).map(s=>s.typeId));
  let stone=observedRock;
  if(stone==="minecraft:stone")stone="minecraft:cobblestone";
  if(stone==="minecraft:deepslate")stone="minecraft:cobbled_deepslate";
  if(!stone && native)stone=selected.id==="desert" ? "minecraft:sandstone" : selected.id==="badlands" ? "minecraft:red_sandstone" : "minecraft:cobblestone";
  if(!stone && registered)stone=selected.stone;
  if(!stone && !wood)throw new Error("No supported local shell material in source biome "+biomeId+"; register its local palette or expose native wood/stone within that biome");
  stone ??= "minecraft:"+wood+"_planks";
  const timber=registered && selected.frame ? selected.frame : wood ? "minecraft:"+wood+"_log" : stone,planks=wood ? "minecraft:"+wood+"_planks" : stone;
  let wall=planks,roof=planks,base=stone;
  if(registered){wall=selected.wall;roof=selected.roof;base=selected.base;stone=selected.stone;}
  else if(native && selected.id==="desert"){wall="minecraft:smooth_sandstone";roof="minecraft:cut_sandstone";}
  else if(native && selected.id==="badlands"){wall="minecraft:smooth_red_sandstone";roof="minecraft:cut_red_sandstone";}
  const ground=common(samples.filter(s=>s.typeId!==LIGHT_PAVER && s.surface && s.isSolid && !s.hasInventory && (SOIL.has(s.typeId) || s.tags?.includes("living_villages:buildable_ground") || groundTypes.includes(s.typeId))).map(s=>s.typeId)) ?? base;
  const foliage=common(samples.filter(s=>s.typeId.endsWith("_leaves") || s.tags?.includes("living_villages:local_foliage")).map(s=>s.typeId)) ?? (wood && native ? "minecraft:"+wood+"_leaves" : null);
  const flower=common(samples.filter(s=>FLOWERS.has(s.typeId) || s.tags?.includes("living_villages:local_flower")).map(s=>s.typeId)) ?? null;
  const palette={...selected,wood:wood ?? selected.wood,wall,roof,base,stone,source:{biomeId,at:{...at}},local:{version:1,timber,ground,foliage,flower,water:samples.some(s=>["minecraft:water","minecraft:flowing_water"].includes(s.typeId))}};
  // Recipes for observed raw stone variants are the same common masonry unit.
  // Landscape blocks are village-supplied and receive zero cost at transform.
  return palette;
}
