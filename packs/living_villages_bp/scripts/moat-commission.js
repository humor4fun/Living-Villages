import {blueprint} from './blueprints.js';
import {createMoatClaim,moatCellKey} from './moat-claims.js';
import {PALETTES,validatePalette} from './palettes.js';
import {paletteForFaction,pillagerStyle} from './pillager-style.js';
// Topology must retain the saved faction's fixtures without applying an arid
// source biome's water->air substitution. blueprint requires a COMPLETE palette;
// a theme-only object is not a supported palette. This canonical material choice
// is only used to find cells, never persisted or substituted into the placed plan.
const hostileTopologyPalette=Object.freeze(paletteForFaction(PALETTES.plains,'pillager'));
export function canonicalMoatPlan(plan){
 if(plan.palette)validatePalette(plan.palette);
 return blueprint(plan.id,plan.variant,pillagerStyle(plan.palette)?hostileTopologyPalette:null,
  plan.layoutSeed??0,plan.decorVersion??0);
}
// Blueprint geometry remains canonical. Freeze this version on a NEW job;
// absent versions on saved pending jobs mean the original automatic fill policy.
export function moatCommissionPlan(plan,version=0){
 if(![0,1].includes(version))throw Error('Unsupported moat commission version; preserve saved construction');
 if(version===0||plan.id!=='moated_fortress')return plan;
 const canonical=canonicalMoatPlan(plan);
 const claim=createMoatClaim('commission',{x:0,y:0,z:0},canonical,'commissioned-dry');
 if(!claim)return plan;
 const cells=new Set(claim.cells.map(moatCellKey));
 return {...plan,moatControlsVersion:1,blocks:plan.blocks.map(block=>cells.has(moatCellKey(block))?{...block,type:'minecraft:air',states:{}}:block)};
}
export function completedMoatClaim(plan,origin,id){
 if(!plan.moatControlsVersion||plan.id!=='moated_fortress')return null;
 const canonical=canonicalMoatPlan(plan);
 return createMoatClaim(id,origin,canonical,'commissioned-dry');
}
