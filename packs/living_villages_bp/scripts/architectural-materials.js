import {materialRecipe} from "./economy.js";
// Explicit native families only. Unknown add-on materials retain their real
// full block; never invent a mod's stair/slab identifiers or import new timber.
const native=id=>"minecraft:"+id;
const woods=new Set(["oak","spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"]);
const families=[
 ["stone cobblestone stone_bricks mossy_cobblestone mossy_stone_bricks","stone_bricks","smooth_stone","stone_brick"],
 ["sandstone cut_sandstone smooth_sandstone","cut_sandstone","smooth_sandstone","sandstone"],
 ["red_sandstone cut_red_sandstone smooth_red_sandstone","cut_red_sandstone","smooth_red_sandstone","red_sandstone"],
 ["deepslate cobbled_deepslate deepslate_bricks deepslate_tiles polished_deepslate","deepslate_bricks","polished_deepslate","deepslate_brick"],
 ["blackstone polished_blackstone polished_blackstone_bricks","polished_blackstone_bricks","polished_blackstone","polished_blackstone_brick"],
 ["mud_bricks","mud_bricks","mud_bricks","mud_brick"],
 ["tuff tuff_bricks polished_tuff","tuff_bricks","polished_tuff","tuff_brick"],
 ["granite polished_granite","polished_granite","granite","granite"],
 ["diorite polished_diorite","polished_diorite","diorite","diorite"],
 ["andesite polished_andesite","polished_andesite","andesite","andesite"],
 ["basalt polished_basalt","polished_basalt","basalt",null]
];
function family(id){return families.find(([ids])=>ids.split(" ").some(t=>native(t)===id));}
function wood(id){if(!id?.startsWith("minecraft:"))return null;const w=id.slice(10).replace(/^stripped_/,"").replace(/_(?:log|planks)$/ ,"");return woods.has(w)?w:null;}
function shaped(id,shape){const w=wood(id);if(w)return native(w+"_"+shape);const f=family(id);return f?.[3]?native(f[3]+"_"+shape):id;}
const scaled=(recipe,n)=>Object.fromEntries(Object.entries(recipe).map(([id,value])=>[id,value*n]));
export function architecturalMaterial(type,palette,states={}){
 const timber=palette.local?.timber??native(palette.wood+"_log"),rock=palette.stone,f=family(rock);
 let source,typeId=type,shape,ratio=1;
 if(type===native("stone_bricks")){source=rock;typeId=f?native(f[1]):rock;}
 else if(type===native("smooth_stone")){source=rock;typeId=f?native(f[2]):rock;}
 else if(type===native("stripped_oak_log")){source=timber;const w=wood(timber);typeId=w?native("stripped_"+w+"_log"):timber;}
 else if([native("spruce_stairs"),native("spruce_slab"),native("oak_stairs"),native("oak_slab"),native("stone_brick_stairs"),native("stone_brick_slab")].includes(type)){
  source=type.includes("spruce_")?palette.roof:type.includes("stone_brick_")?rock:wood(timber)?native(wood(timber)+"_planks"):timber;
  shape=type.endsWith("_stairs")?"stairs":"slab";typeId=shaped(source,shape);if(typeId!==source)ratio=shape==="stairs"?1.5:.5;
 }else if(type===native("oak_fence"))return {type:native(palette.wood+"_fence"),states};
 else if(type===native("spruce_fence")){
  if(wood(timber))return {type:native(wood(timber)+"_fence"),states};
  source=timber;typeId=shaped(source,"wall");
 }else return null;
 let next=states??{};
 if(shape && typeId===source || type===native("stripped_oak_log") && (!typeId.startsWith("minecraft:") || !typeId.endsWith("_log")))next={};
 if(type===native("spruce_fence"))next={};
 const recipe=palette.costs?.[source]??materialRecipe(source);
 if(!recipe)throw new Error("Missing local detail recipe for "+source);
 return {type:typeId,states:next,recipe:scaled(recipe,ratio)};
}
