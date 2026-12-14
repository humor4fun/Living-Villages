import {PALETTES,validatePalette,selectPalette,validateRules} from "./palettes.js";
import {localPalette} from "./local-materials.js";
import {materialRecipe} from "./economy.js";
const CONFIG="living_villages:biome_styles";
export function createBiomeStyles({world,system,BlockPermutation}) {
  function settings() {
    try {
      const data=JSON.parse(world.getDynamicProperty(CONFIG) ?? '{"palettes":{},"rules":[]}');
      if(!data.palettes || typeof data.palettes!=="object" || Array.isArray(data.palettes) || Object.keys(data.palettes).length>16)throw new Error("Invalid palette registry");
      Object.values(data.palettes).forEach(validatePalette);validateRules(data.rules,data.palettes);
      return data;
    } catch(error) {console.warn("[Living Villages] Biome settings ignored: "+error);return {palettes:{},rules:[]};}
  }
  function sample(dimension,at,{local=false}={}) {
    at={x:Math.floor(at.x),y:Math.floor(at.y),z:Math.floor(at.z)};
    let biomeId="",tags=[];
    try {const biome=dimension.getBiome(at);biomeId=biome.id;tags=biome.getTags?.() ?? [];} catch {/* Terrain fallback remains available. */}
    if(local && !biomeId)throw new Error("The source biome is unavailable; retry when the plot is loaded");
    const samples=[],ground=new Map(),eligible=new Set();
    for(const dx of [-12,-6,0,6,12])for(const dz of [-12,-6,0,6,12])for(const dy of [-2,-1,0,3,7]) {
      try {
        const p={x:at.x+dx,y:at.y+dy,z:at.z+dz};
        if(local && dimension.getBiome(p).id!==biomeId)continue;
        const block=dimension.getBlock(p);
        if(!block)continue;
        const blockTags=block.getTags?.() ?? [];
        samples.push({typeId:block.typeId,tags:blockTags,surface:dy===-1,isSolid:block.isSolid,hasInventory:!!block.getComponent?.("minecraft:inventory")});
        if(dy===-1 && block.isSolid && !block.getComponent?.("minecraft:inventory")) {
          ground.set(block.typeId,(ground.get(block.typeId) ?? 0)+1);
          if(blockTags.includes("living_villages:buildable_ground"))eligible.add(block.typeId);
          const below=dimension.getBlock({x:block.location.x,y:block.location.y-1,z:block.location.z});
          // Unknown custom surface blocks can be inferred from a repeated,
          // solid ground/subsoil layer; arbitrary isolated custom blocks aren't.
          if(!block.typeId.startsWith("minecraft:") && below?.isSolid && (ground.get(block.typeId) ?? 0)>=4)eligible.add(block.typeId);
        }
      } catch {/* Skip unloaded samples. */}
    }
    const config=settings(),selected=selectPalette({biomeId,tags,samples},config.rules,config.palettes);
    const fallback=PALETTES.plains,palette={...selected,costs:selected.costs ? {...selected.costs} : undefined};
    for(const role of ["wall","roof","base","stone",...(palette.frame ? ["frame"] : [])]) {
      try {
        BlockPermutation.resolve(palette[role]);
        if(!materialRecipe(palette[role]) && !palette.costs?.[palette[role]])throw new Error("Custom materials need contribution costs");
      } catch(error) {if(local)throw new Error("Source palette material unavailable: "+palette[role]);palette[role]=fallback[role];}
    }
    let result=palette;
    if(local) {
      const normalized=tags.map(t=>t.replace(/^minecraft:/,""));
      const registered=config.rules.some(r=>r.palette===selected.id && (r.ids?.includes(biomeId) || r.namespaces?.includes(biomeId.split(":")[0]) || r.tags?.some(t=>tags.includes(t) || normalized.includes(t))));
      result=localPalette(palette,{biomeId,at,samples,registered,groundTypes:[...eligible]});
      for(const id of [result.wall,result.roof,result.base,result.stone,result.local.timber,result.local.ground,result.local.foliage,result.local.flower].filter(Boolean))BlockPermutation.resolve(id);
    }
    return {palette:JSON.parse(JSON.stringify(result)),groundTypes:[...eligible],biomeId};
  }
  system.afterEvents.scriptEventReceive.subscribe(event=>{
    if(!["living_villages:register_biome_palette","living_villages:register_biome_rule"].includes(event.id))return;
    try {
      if(typeof event.message!=="string" || event.message.length>12000)throw new Error("Invalid biome registration");
      const input=JSON.parse(event.message),config=settings();
      if(event.id==="living_villages:register_biome_palette") {
        validatePalette(input);
        if(!/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(input.id))throw new Error("Extension palette IDs need a namespace");
        for(const role of ["wall","roof","base","stone",...(input.frame ? ["frame"] : [])]) {
          BlockPermutation.resolve(input[role]);
          if(!materialRecipe(input[role]) && !input.costs?.[input[role]])throw new Error("Custom materials need explicit costs");
        }
        config.palettes[input.id]=input;if(Object.keys(config.palettes).length>16)throw new Error("Too many custom palettes");
      } else {
        const rules=config.rules.filter(r=>!input.id || r.id!==input.id);rules.push(input);
        validateRules(rules,config.palettes);config.rules=rules;
      }
      const value=JSON.stringify(config);if(value.length>24000)throw new Error("Biome registry too large");
      world.setDynamicProperty(CONFIG,value);
    } catch(error) {console.warn("[Living Villages] Biome registration rejected: "+error);}
  });
  function samplePlot(dimension,origin,plan) {
    // The center point is inside the footprint, including on a biome border.
    // All subsequent ecology/material sampling is filtered to this exact biome.
    try {return sample(dimension,{x:origin.x+Math.floor(plan.width/2),y:origin.y+(plan.entry?.y ?? 1),z:origin.z+Math.floor(plan.depth/2)},{local:true});}
    catch(cause){const error=new Error(String(cause));error.sourceBiome=true;throw error;}
  }
  return {sample,samplePlot};
}
