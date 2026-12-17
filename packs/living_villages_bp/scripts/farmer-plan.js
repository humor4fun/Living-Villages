import {housingSlots} from './housing.js';
import {CROP} from './worker-catalog.js';

// Quotas count native produce, not shop credit. A cycle drains naturally before
// the next crop is planted; vanilla has no shared season clock to simulate.
export function validateCropPlan(p){
 if(!p||p.version!==1||!Array.isArray(p.crops)||!p.crops.length||p.crops.length>4||new Set(p.crops).size!==p.crops.length||p.crops.some(c=>!CROP[c])||!Number.isInteger(p.quota)||p.quota<1||p.quota>4096||!Number.isInteger(p.reserve)||p.reserve<0||p.reserve>64||typeof p.repeat!=='boolean'||!Number.isInteger(p.index)||p.index<0||p.index>=p.crops.length||!Number.isSafeInteger(p.progress)||p.progress<0||!Number.isSafeInteger(p.completed)||p.completed<0||typeof p.done!=='boolean'||typeof p.draining!=='boolean')throw Error('Invalid crop plan; saved field preserved');
 return p;
}
export function cropPlan(crops,quota=24,reserve=24,repeat=false){return validateCropPlan({version:1,crops:[...crops],quota,reserve,repeat,index:0,progress:0,completed:0,draining:false,done:false});}
export function farmerReserves(job){
 const p=job.cropPlan,crops=new Set([...(p?.crops??[]),job.task?.crop??job.crop??'wheat']);
 return Object.fromEntries([...crops].map(c=>[CROP[c].seed,p?.reserve??16]));
}
export function requestCropPlan(job,plan){
 validateCropPlan(plan);
 if(job.role!=='farmer')throw Error('Assign a Farmer first');
 if(job.pending||job.farmUncertain||job.haul||job.infraReceipt||job.birth||job.colony)throw Error('Finish or review pending work before changing the crop plan');
 // Retain the old crop until the field is empty, including a legacy field.
 return {...job,cropPlan:plan,task:job.task?{...job.task,draining:true}:null};
}
export function farmerHoused(v,id,read){
 const home=v.residents?.find(r=>r.id===id)?.home;if(!home)return false;
 const slot=housingSlots(v.completed).find(s=>s.building===home.building&&s.bed===home.bed);if(!slot)return false;
 const at={x:Math.floor(slot.location.x),y:slot.location.y,z:Math.floor(slot.location.z)};
 return read(at)?.typeId==='minecraft:bed'&&read({...at,z:at.z+1})?.typeId==='minecraft:bed';
}
export const cropSummary=p=>p?`${p.done?'Completed':p.draining?'Draining mature crops':'Growing'}: ${p.crops[p.index]}, ${p.progress}/${p.quota} native produce; ${p.completed} crop orders completed. Rotation ${p.crops.join(' → ')}${p.repeat?' (repeat)':''}; keep ${p.reserve} of each planting item before export.`:'Legacy dedicated crop field';

export function createFarmerOrders(api){
 const {world,put,read,protect,go,stores,stepBudget,supplyAddresses}=api;
 const id=s=>'minecraft:'+s;
 function step(job,v,actor,now,production){
  const p=validateCropPlan(job.cropPlan);
  if(job.farmUncertain)throw Error('Interrupted field transaction needs review; inspect field and inventories. No automatic replay');
  if(p.done)throw Error(cropSummary(p));
  if(!farmerHoused(v,job.id,read))throw Error('Farmer needs a loaded intact assigned home bed');
  if(!job.task){const site=production.findSite(v,job,5,5,{radius:56});put({...job,task:{kind:'farm',site,crop:p.crops[p.index],cursor:0,irrigated:false}});return;}
  const t=job.task,crop=CROP[t.crop],cells=[];
  for(let x=0;x<5;x++)for(let z=0;z<5;z++)if(x!==2||z!==2)cells.push({x:t.site.x+x,y:t.site.y,z:t.site.z+z});
  const draining=t.draining||p.draining||p.progress>=p.quota;
  if(draining){
   // Inspect the entire loaded plot before changing its crop. Different player
   // crops and structures are never removed or credited to this order.
   const blocks=cells.map(at=>read(at));if(blocks.some(b=>!b))throw Error('Load the whole field before rotation');
   if(!blocks.some(b=>b.typeId===id(crop.block))){
    if(t.draining){put({...job,task:{...t,crop:p.crops[p.index],draining:false,cursor:0}});return;}
    const next=p.index+1,done=next>=p.crops.length&&!p.repeat,index=next%p.crops.length;
    put({...job,cropPlan:{...p,index,progress:0,completed:p.completed+1,draining:false,done},task:{...t,crop:p.crops[index],cursor:0,draining:false}});return;
   }
  }
  const at=cells[t.cursor%24];if(!go(job,actor,at,now))return;
  // Require a real intact hoe even when existing soil needs no new tilling.
  const addresses=[{entity:job.id}];stores.plan(addresses,{},[],i=>i.typeId.endsWith('_hoe'));
  const next={task:{...t,irrigated:true,cursor:(t.cursor+1)%24},cropPlan:{...p,draining:!!(p.draining||p.progress>=p.quota)}};
  function act(inputs,outputs,blocks,patch={},tool){
   stepBudget();const plan=stores.plan(addresses,inputs,outputs,tool);
   // Live native candidates enter guarded custody before any field/input debit.
   stores.commit(job,{slots:plan.slots,candidates:plan.candidates,blocks,next:{...next,...patch},conservative:true});
  }
  const water={x:t.site.x+2,y:t.site.y-1,z:t.site.z+2};
  if(read(water)?.typeId!=='minecraft:water'){
   if(t.irrigated)throw Error('Restore field irrigation water; player terrain is preserved');
   if(protect(water,job.id)||!['minecraft:dirt','minecraft:grass_block'].includes(read(water)?.typeId))throw Error('Irrigation site changed');
   act({water_bucket:1},[{typeId:'minecraft:bucket',amount:1}],[production.edit(water,'water')],{task:{...t,irrigated:true}});return;
  }
  if(protect(at,job.id)||protect({...at,y:at.y-1},job.id))throw Error('Field overlaps a protected work site');
  const b=read(at),floor=read({...at,y:at.y-1});if(!b||!floor)throw Error('Field is unloaded');
  if(b.typeId===id(crop.block)){
   if(b.permutation.getState('growth')<crop.mature){put({...job,...next});return;}
   const drops=world.getLootTableManager().generateLootFromBlock(b);if(!drops)throw Error('Native crop drops unavailable; crop preserved');
   const produce={wheat:'wheat',carrot:'carrot',potato:'potato',beetroot:'beetroot'}[t.crop];
   const amount=drops.filter(s=>s.typeId===id(produce)).reduce((n,s)=>n+s.amount,0);
   // Draining crops may be from the previous configuration: never count them
   // toward a different requested crop.
   const progress=p.progress+(t.draining?0:amount),stop=draining||progress>=p.quota;
   // Harvest is always a distinct AIR transaction. Planting from the actual
   // received stock is a later batch, so growth cannot disguise a replayed debit.
   act({},drops,[production.edit(at,'air')],{task:{...next.task,cursor:stop?next.task.cursor:t.cursor},cropPlan:{...p,progress,draining:!t.draining&&stop}});return;
  }
  if(!draining&&b.isAir){
   if(floor.typeId!=='minecraft:farmland'){
    if(!['minecraft:dirt','minecraft:grass_block'].includes(floor.typeId))throw Error('Field soil changed; preserve player edits');
    act({},[],[production.edit({...at,y:at.y-1},'farmland',{moisturized_amount:7})],{},i=>i.typeId.endsWith('_hoe'));return;
   }
   act({[crop.seed]:1},[],[production.edit(at,crop.block,{growth:0})]);return;
  }
  put({...job,...next}); // Immature/foreign crops and player blocks stay intact.
 }
 return {step};
}
