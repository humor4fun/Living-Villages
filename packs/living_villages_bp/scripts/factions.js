import {validateHostileSites} from './hostile-sites.js';
export const PILLAGER_RESIDENT="living_villages:pillager_resident";
export const PILLAGER_BUILDER="living_villages:pillager_builder";
export const hostile=v=>v.faction==="pillager";
export const builderType=v=>hostile(v) ? PILLAGER_BUILDER : "living_villages:builder";
export const residentType=v=>hostile(v) ? PILLAGER_RESIDENT : "living_villages:resident";
export const customResident=e=>["living_villages:resident",PILLAGER_RESIDENT].includes(e?.typeId);
export function validateFaction(v) {
  validateHostileSites(v);
  if(v.faction!==undefined && !["friendly","pillager"].includes(v.faction))throw new Error("Invalid settlement faction");
  if(v.defeated!==undefined && (typeof v.defeated!=="boolean" || !hostile(v)))throw new Error("Invalid defeated settlement");
  if(v.founders!==undefined && (!hostile(v) || !Array.isArray(v.founders) || v.founders.length>32 || new Set(v.founders).size!==v.founders.length || v.founders.some(id=>typeof id!=="string" || id.length>160)))throw new Error("Invalid settlement founders");
}
// Outpost heuristic: tall manufactured timber/masonry near a pillager cluster.
// Patrols alone do not found towns. No vanilla entities/structures are converted.
export function outpostAnchor(getBlock,center) {
  let crafted=0,high=0;
  for(let x=-16;x<=16;x+=4)for(let z=-16;z<=16;z+=4)for(let y=1;y<=21;y+=4) {
    let b;try{b=getBlock({x:Math.floor(center.x)+x,y:Math.floor(center.y)+y,z:Math.floor(center.z)+z});}catch{continue;}
    if(["minecraft:dark_oak_planks","minecraft:dark_oak_log","minecraft:cobblestone","minecraft:oak_fence","minecraft:dark_oak_fence"].includes(b?.typeId)){crafted++;if(y>=9)high++;}
    if(crafted>=12 && high>=4)return true;
  }
  return false;
}
