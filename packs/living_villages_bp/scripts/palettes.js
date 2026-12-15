import {PILLAGER_THEME} from "./pillager-style.js";
import {architecturalMaterial} from "./architectural-materials.js";
// Persist complete material snapshots; registry changes affect future work only.
export const WOODS=["oak","spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"];
const profile=(id,wood,wall,roof,base,stone,accent="green")=>({id,wood,wall:"minecraft:"+wall,roof:"minecraft:"+roof,base:"minecraft:"+base,stone:"minecraft:"+stone,accent,trim:"white"});
export const PALETTES={
  plains:profile("plains","oak","oak_planks","spruce_planks","cobblestone","stone_bricks"),
  taiga:profile("taiga","spruce","spruce_planks","dark_oak_planks","cobblestone","stone_bricks","blue"),
  snowy:profile("snowy","spruce","spruce_planks","deepslate_tiles","stone_bricks","stone_bricks","light_blue"),
  desert:profile("desert","acacia","smooth_sandstone","cut_sandstone","sandstone","cut_sandstone","orange"),
  savanna:profile("savanna","acacia","acacia_planks","dark_oak_planks","cobblestone","stone_bricks","yellow"),
  jungle:profile("jungle","jungle","jungle_planks","mossy_stone_bricks","mossy_cobblestone","mossy_stone_bricks","lime"),
  birch:profile("birch","birch","birch_planks","spruce_planks","stone_bricks","stone_bricks","yellow"),
  dark_forest:profile("dark_forest","dark_oak","dark_oak_planks","deepslate_bricks","mossy_cobblestone","mossy_stone_bricks","purple"),
  swamp:profile("swamp","oak","oak_planks","mud_bricks","mossy_cobblestone","mud_bricks"),
  mangrove:profile("mangrove","mangrove","mangrove_planks","mud_bricks","mud_bricks","mud_bricks","cyan"),
  cherry:profile("cherry","cherry","cherry_planks","dark_oak_planks","calcite","stone_bricks","pink"),
  badlands:profile("badlands","acacia","smooth_red_sandstone","cut_red_sandstone","red_sandstone","cut_red_sandstone","red"),
  volcanic:profile("volcanic","dark_oak","dark_oak_planks","polished_blackstone_bricks","blackstone","polished_blackstone_bricks","red"),
  pale:profile("pale","pale_oak","pale_oak_planks","dark_oak_planks","cobbled_deepslate","deepslate_bricks","gray")
};
const colors=new Set(["white","orange","magenta","light_blue","yellow","lime","pink","gray","light_gray","cyan","purple","blue","brown","green","red","black"]);
const identifier=/^[a-z0-9_.-]+:[a-z0-9_./-]+$/;
export function validatePalette(p) {
  if(!p || typeof p.id!=="string" || !/^[a-z0-9_.:/-]{1,80}$/.test(p.id) || !WOODS.includes(p.wood) || !colors.has(p.accent) || !colors.has(p.trim))throw new Error("Invalid building palette");
  for(const role of ["wall","roof","base","stone"])if(typeof p[role]!=="string" || !identifier.test(p[role]))throw new Error("Invalid palette material");
  if(p.theme!==undefined && p.theme!==PILLAGER_THEME)throw new Error("Unsupported building theme");
  if(p.frame!==undefined && (typeof p.frame!=="string" || !identifier.test(p.frame)))throw new Error("Invalid frame material");
  if(p.local!==undefined || p.source!==undefined) {
    if(!p.local || p.local.version!==1 || !p.source || typeof p.source.biomeId!=="string" || p.source.biomeId.length>160 || !identifier.test(p.source.biomeId) || !p.source.at || ![p.source.at.x,p.source.at.y,p.source.at.z].every(Number.isInteger))throw new Error("Invalid source biome snapshot");
    for(const key of ["timber","ground"])if(typeof p.local[key]!=="string" || !identifier.test(p.local[key]))throw new Error("Invalid local material");
    for(const key of ["foliage","flower"])if(p.local[key]!==null && (typeof p.local[key]!=="string" || !identifier.test(p.local[key])))throw new Error("Invalid local landscaping");
    if(p.local.water!==undefined && typeof p.local.water!=="boolean")throw new Error("Invalid local water observation");
  }
  if(p.costs && (typeof p.costs!=="object" || Array.isArray(p.costs) || Object.keys(p.costs).length>5))throw new Error("Invalid palette costs");
  if(p.costs)for(const [id,cost] of Object.entries(p.costs)) {
    if(![p.wall,p.roof,p.base,p.stone,p.frame].includes(id) || !identifier.test(id) || !cost || typeof cost!=="object" || Array.isArray(cost) || !Object.values(cost).some(n=>n>0) || Object.entries(cost).some(([resource,n])=>!["logs","wool","minecraft:cobblestone","minecraft:sand"].includes(resource) || !Number.isFinite(n) || n<0 || n>64))throw new Error("Invalid palette cost");
  }
  return p;
}
export function transformPalette(plan,palette) {
  if(!palette)return plan;validatePalette(palette);
  const wood=palette.wood,replacements={
    "minecraft:oak_log":palette.local?.timber ?? "minecraft:"+wood+"_log","minecraft:oak_planks":palette.wall,"minecraft:spruce_planks":palette.roof,
    "minecraft:cobblestone":palette.base,"minecraft:stone_bricks":palette.stone,
    "minecraft:oak_fence":"minecraft:"+wood+"_fence",
    "minecraft:wooden_door":wood==="oak" ? "minecraft:wooden_door" : "minecraft:"+wood+"_door",
    "minecraft:fence_gate":wood==="oak" ? "minecraft:fence_gate" : "minecraft:"+wood+"_fence_gate"
  };
  if(palette.local)Object.assign(replacements,{"minecraft:grass_block":palette.local.ground,"minecraft:dirt":palette.local.ground,"minecraft:oak_leaves":palette.local.foliage ?? "minecraft:air","minecraft:poppy":palette.local.flower ?? "minecraft:air"});
  // Unknown or arid source biomes get a dry defensive ditch unless water was
  // actually sampled within that same biome. Existing water features are fixed.
  if(plan.id==="moated_fortress" && palette.local && palette.local.water!==true)replacements["minecraft:water"]="minecraft:air";
  return {...plan,palette,blocks:plan.blocks.map(block=>{
    if(plan.exteriorRevision){const detail=architecturalMaterial(block.type,palette,block.states);if(detail)return {...block,...detail,canonicalType:block.type};}
    let type=replacements[block.type] ?? block.type;
    if(block.type.endsWith("_wool"))type="minecraft:"+(block.type==="minecraft:white_wool" ? palette.trim : palette.accent)+"_wool";
    if(block.type.endsWith("_carpet"))type="minecraft:"+(block.type==="minecraft:white_carpet" ? palette.trim : palette.accent)+"_carpet";
    let states=block.states,recipe=palette.costs?.[type];
    if(palette.local) {
      if(block.type==="minecraft:oak_log" && (!type.startsWith("minecraft:") || !type.endsWith("_log")))states={};
      if(["minecraft:grass_block","minecraft:dirt","minecraft:oak_leaves","minecraft:poppy"].includes(block.type)) {
        recipe={};
        if(type!==block.type)states=type.startsWith("minecraft:") && type.endsWith("_leaves") ? {persistent_bit:true,update_bit:false} : {};
      }
    }
    return {...block,type,states,recipe,...(plan.exteriorRevision?{canonicalType:block.canonicalType??block.type}:{})};
  })};
}
const words=id=>String(id ?? "").toLowerCase().split(":").at(-1).split(/[^a-z0-9]+/).filter(Boolean);
export function selectPalette({biomeId="",tags=[],samples=[]},rules=[],extra={}) {
  const all={...PALETTES,...extra},normalized=tags.map(t=>String(t).replace(/^minecraft:/,""));
  const explicit=[...rules].sort((a,b)=>(b.priority ?? 0)-(a.priority ?? 0)).find(r=>Object.hasOwn(all,r.palette) &&
    (r.ids?.includes(biomeId) || r.namespaces?.includes(biomeId.split(":")[0]) || r.tags?.some(t=>normalized.includes(t) || tags.includes(t))));
  if(explicit)return {...all[explicit.palette]};
  const tokens=new Set([...words(biomeId),...normalized.flatMap(words)]),has=(...terms)=>terms.some(t=>tokens.has(t));
  let id=has("mangrove") ? "mangrove" : has("cherry") ? "cherry" : has("pale") ? "pale" : has("badlands","mesa") ? "badlands" :
    has("desert") ? "desert" : has("snow","snowy","frozen","ice","cold") ? "snowy" : has("taiga","conifer","coniferous") ? "taiga" :
    has("savanna") ? "savanna" : has("jungle","rainforest","tropical") ? "jungle" : has("birch") ? "birch" : has("dark","roofed") ? "dark_forest" :
    has("swamp","wetland","marsh") ? "swamp" : has("volcanic","basalt","ash") ? "volcanic" : undefined;
  if(!id) {
    const counts=new Map(),add=(name,n=1)=>counts.set(name,(counts.get(name) ?? 0)+n);
    for(const sample of samples) {
      const type=sample.typeId ?? "";
      for(const wood of WOODS)if(type.endsWith(":"+wood+"_log") || type.endsWith(":"+wood+"_leaves"))add(wood);
      if(type.includes("red_sand") || type.includes("terracotta"))add("badlands");
      else if(type.includes("snow") || type.includes("ice"))add("snowy");
      else if(type.endsWith(":sand") || type.endsWith(":sandstone"))add("desert");
      for(const tag of sample.tags ?? [])if(tag.startsWith("living_villages:palette/")) {
        const tagged=tag.slice("living_villages:palette/".length);if(Object.hasOwn(all,tagged))add(tagged,8);
      }
    }
    const winner=[...counts].sort((a,b)=>b[1]-a[1] || a[0].localeCompare(b[0]))[0]?.[0];
    id=({oak:"plains",spruce:"taiga",birch:"birch",jungle:"jungle",acacia:"savanna",dark_oak:"dark_forest",mangrove:"mangrove",cherry:"cherry",pale_oak:"pale"})[winner] ?? winner;
  }
  return {...(Object.hasOwn(all,id) ? all[id] : all.plains)};
}
export function validateRules(rules,extra={}) {
  if(!Array.isArray(rules) || rules.length>64)throw new Error("Too many biome rules");
  for(const r of rules) {
    if(!r || !(Object.hasOwn(PALETTES,r.palette) || Object.hasOwn(extra,r.palette)) || !Number.isFinite(r.priority ?? 0) || Math.abs(r.priority ?? 0)>1000)throw new Error("Invalid biome rule");
    if(!["ids","tags","namespaces"].some(k=>r[k]?.length))throw new Error("Biome rule needs a matcher");
    for(const kind of ["ids","tags","namespaces"])if(r[kind] && (!Array.isArray(r[kind]) || r[kind].length>32 || r[kind].some(s=>typeof s!=="string" || s.length>120)))throw new Error("Invalid biome matcher");
  }
  return rules;
}
