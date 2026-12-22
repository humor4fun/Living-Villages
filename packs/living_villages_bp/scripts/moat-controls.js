import {surveyMoatVessels} from './moat-vessels.js';
import {blueprint} from './blueprints.js';
import {createMoatClaim,validateMoatClaim,previewMoat} from './moat-claims.js';

// Read-only player preview for the draft. Do not wire paid actions to this UI
// until the native custody/world adapters satisfy docs/implementation/ISSUE_26.md.
export function buildingMoatClaim(building){
 if(building.moatClaim)return validateMoatClaim(building.moatClaim);
 if(building.id!=='moated_fortress')return null;
 const p=blueprint(building.id,building.variant,building.palette?.theme==='pillager_v1'?{theme:'pillager_v1'}:null,
  building.layoutSeed??0,building.decorVersion??0);
 const o=building.origin;
 return createMoatClaim(`moat:${building.id}:${building.variant}:${o.x}:${o.y}:${o.z}`,o,p,building.moatControlsVersion===1?'commissioned-dry':'legacy-uncredited');
}
export async function showMoatPreview({player,building,read,save,ActionFormData}){
 const claim=buildingMoatClaim(building);if(!claim)return;
 if(!building.moatClaim){building.moatClaim=claim;save();}
 const snapshots=new Map(claim.cells.map(p=>{
  const b=read(p);return [`${p.x},${p.y},${p.z}`,b?{type:b.typeId}:undefined];
 }));
 const cost=previewMoat(claim,'lava',p=>snapshots.get(`${p.x},${p.y},${p.z}`));
 let supplies='';
 try{const inventory=player.getComponent('minecraft:inventory')?.container;const water=surveyMoatVessels(inventory,'water',claim.fillableCount),lava=surveyMoatVessels(inventory,'lava',claim.fillableCount);supplies=`Carried filled vessels: water ${water.available}/2; lava ${lava.available}/${lava.cost}. No inventory is charged by this preview.\n`;}catch(error){supplies=`Supply survey: ${error.message}\n`;}
 const problems=cost.problems.slice(0,6).map(p=>`${p.at.x}, ${p.at.y}, ${p.at.z}: ${p.message}`).join('\n');
 await new ActionFormData().title('Moat cost preview').body(
  `${building.name}\n${claim.fillableCount} fillable cells · claim v${claim.version}\n`+
  `Dry: free\nWater: 2 filled water buckets\nLava: ${cost.cost} filled lava buckets\n\n`+
  supplies+`Legacy automatic water has no paid refund credit.\n${cost.problems.length} blocked, uncredited or unloaded cells${problems?'\n'+problems:''}\n\n`+
  'Paid fill and refund controls are unavailable on Bedrock. This preview takes no items and changes no blocks. Legacy water has no paid refund credit.'
 ).button('Close').show(player);
}
