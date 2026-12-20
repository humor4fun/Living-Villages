import {blueprint} from './blueprints.js';
import {createMoatClaim,moatCellKey} from './moat-claims.js';
// Blueprint geometry remains canonical. Freeze this version on a NEW job;
// absent versions on saved pending jobs mean the original automatic fill policy.
export function moatCommissionPlan(plan,version=0){
 if(![0,1].includes(version))throw Error('Unsupported moat commission version; preserve saved construction');
 if(version===0)return plan;
 const canonical=blueprint(plan.id,plan.variant,plan.palette?.theme==='pillager_v1'?{theme:'pillager_v1'}:null,plan.layoutSeed??0,plan.decorVersion??0);
 const claim=createMoatClaim('commission',{x:0,y:0,z:0},canonical,'commissioned-dry');
 if(!claim)return plan;
 const cells=new Set(claim.cells.map(moatCellKey));
 return {...plan,moatControlsVersion:1,blocks:plan.blocks.map(block=>cells.has(moatCellKey(block))?{...block,type:'minecraft:air',states:{}}:block)};
}
export function completedMoatClaim(plan,origin,id){
 if(!plan.moatControlsVersion)return null;
 const canonical=blueprint(plan.id,plan.variant,plan.palette?.theme==='pillager_v1'?{theme:'pillager_v1'}:null,plan.layoutSeed??0,plan.decorVersion??0);
 return createMoatClaim(id,origin,canonical,'commissioned-dry');
}
