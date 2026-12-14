import {PALETTES,validatePalette,selectPalette,validateRules} from "./palettes.js";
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
  function sample(dimension,at) {
    let biomeId="",tags=[];
    try {const biome=dimension.getBiome(at);biomeId=biome.id;tags=biome.getTags?.() ?? [];} catch {/* Terrain fallback remains available. */}
    const samples=[],ground=new Map(),eligible=new Set();
    for(const dx of [-12,-6,0,6,12])for(const dz of [-12,-6,0,6,12])for(const dy of [-2,-1,0,3,7]) {
      try {
        const block=dimension.getBlock({x:Math.floor(at.x)+dx,y:Math.floor(at.y)+dy,z:Math.floor(at.z)+dz});
        if(!block)continue;
        const blockTags=block.getTags?.() ?? [];
        samples.push({typeId:block.typeId,tags:blockTags});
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
    for(const role of ["wall","roof","base","stone"]) {
      try {
        BlockPermutation.resolve(palette[role]);
        if(!materialRecipe(palette[role]) && !palette.costs?.[palette[role]])throw new Error("Custom materials need contribution costs");
      } catch {palette[role]=fallback[role];}
    }
    return {palette:JSON.parse(JSON.stringify(palette)),groundTypes:[...eligible],biomeId};
  }
  system.afterEvents.scriptEventReceive.subscribe(event=>{
    if(!["living_villages:register_biome_palette","living_villages:register_biome_rule"].includes(event.id))return;
    try {
      if(typeof event.message!=="string" || event.message.length>12000)throw new Error("Invalid biome registration");
      const input=JSON.parse(event.message),config=settings();
      if(event.id==="living_villages:register_biome_palette") {
        validatePalette(input);
        if(!/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(input.id))throw new Error("Extension palette IDs need a namespace");
        for(const role of ["wall","roof","base","stone"]) {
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
  return {sample};
}
