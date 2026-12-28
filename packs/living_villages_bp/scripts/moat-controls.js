import {surveyMoatVessels} from './moat-vessels.js';
import {blueprint} from './blueprints.js';
import {createMoatClaim,validateMoatClaim,previewMoat} from './moat-claims.js';

// Saved topology and original read-only preview remain compatible. Public request
// controls below delegate every action to a caller-bound, no-payment boundary.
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

// The UI holds no inventory authority or payment proof across an await. The
// request coordinator revalidates the actual player/building/store on each action.
export async function showMoatControls({player,village,building,requests,ActionFormData,ModalFormData}){
 const report=requests.inspect(player,village.id,building),s=report.supplies;
 const form=new ActionFormData().title('Moat controls').body(
  `${building.name}\n${report.claim.fillableCount} fillable cells · claim v${report.claim.version}\n`+
  `Dry: free\nWater: ${report.costs.water} filled water buckets\nLava: ${report.costs.lava} filled lava buckets\n`+
  `Eligible carried native packages: water ${s?.water.available??'?'}/${report.costs.water}; lava ${s?.lava.available??'?'}/${report.costs.lava}. One filled original per reusable bundle. No empty buckets are issued.\n`+
  `Already reserved packages: water ${s?.water.reserved??'?'}; lava ${s?.lava.reserved??'?'}. Keep original recovery records.\n`+
  `Refund endpoint: ${report.collector?Object.values(report.collector.at).join(', '):'approve your separate single chest/barrel'}\n`+
  `Legacy automatic water has no paid refund credit.\n${report.problems.length} current problems (first eight below):\n${report.problems.slice(0,8).join('\n')}\n\n`+
  'Paid filling remains unavailable: checked source/world/collector publication, edit ownership and flow containment are unproved. These requests cannot charge supplies. Dry preserves uncredited/player fluid.'
 );
 for(const label of ['Request dry (free)','Request water','Request lava','Approve my refund endpoint','Forget my endpoint approval','Close'])form.button(label);
 const choice=await form.show(player);if(choice.canceled||choice.selection===5)return;
 let result;
 try{
  if([0,1,2].includes(choice.selection))result=requests.request(player,village.id,building,['dry','water','lava'][choice.selection]);
  else if(choice.selection===4)result=requests.forgetCollector(player,village.id,building);
  else if(choice.selection===3){
   const at=report.collector?.at??player.location;
   const answer=await new ModalFormData().title('Your refund endpoint')
    .textField('Chest/barrel X','whole coordinate',{defaultValue:String(Math.floor(at.x))})
    .textField('Chest/barrel Y','whole coordinate',{defaultValue:String(Math.floor(at.y))})
    .textField('Chest/barrel Z','whole coordinate',{defaultValue:String(Math.floor(at.z))}).show(player);
   if(answer.canceled)return;
   const values=answer.formValues;
   if(!Array.isArray(values)||values.length!==3||values.some(v=>typeof v!=='string'||! /^-?\d+$/.test(v)))throw Error('Enter three whole refund-store coordinates');
   const [x,y,z]=values.map(Number);result=requests.approveCollector(player,village.id,building,{x,y,z});
  }else return;
 }catch(error){result={reason:error.message??String(error)};}
 await new ActionFormData().title('Moat request result').body(result.reason).button('Close').show(player);
}
