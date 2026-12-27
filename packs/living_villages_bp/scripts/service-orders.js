import {CLERK_COPY} from './clerk.js';
import {validateTailorDelivery} from './tailor-delivery.js';
import {commission,textileReceipt} from './tailor.js';
import {HERBAL_RECIPES,herbalService} from './herbalist.js';
import {BAKERY_SERVICES,bakerOrder,bakeryBatch,BAKERY_RECIPES} from './bakery-recipes.js';
import {PROCESSING,millerPolicy} from './miller-plan.js';
// The registry lists implemented services only. Native custody never lives in JSON.
export const SERVICE_DEFINITIONS=Object.freeze({
 clerk_copy:Object.freeze({id:"clerk_copy",version:1,name:"Town Clerk ledger copy",steps:2,inputs:[{item:"minecraft:paper",count:1},{item:"minecraft:book",count:1},{item:"minecraft:ink_sac",count:1}],outputs:[{kind:"native_ledger_copy_bundle"}],equipment:[{kind:"assigned_civic_lectern"},{kind:"ingredient_carrier",items:["living_villages:tailor_carrier","minecraft:bundle"],reusable:true}]}),
 tailor_commission:Object.freeze({id:"tailor_commission",version:1,name:"Tailor commission",steps:2,inputs:[{kind:"commission_recipe"}],outputs:[{kind:"native_textile_in_supplied_carrier"}],equipment:[{kind:"minecraft:loom",accessible:true},{kind:"ingredient_carrier",items:["living_villages:tailor_carrier","minecraft:bundle"],reusable:true}]}),


 ...Object.fromEntries(Object.entries(HERBAL_RECIPES).map(([id,r])=>[id,Object.freeze({id,version:1,name:r.name,steps:2,inputs:Object.entries(r.inputs).map(([item,count])=>({item:"minecraft:"+item,count})),outputs:[{item:"minecraft:"+r.output,count:r.amount}],equipment:[{kind:"assigned_herb_station"},{kind:"native_recipe_kit",bedrock:"minecraft:bundle",java:["minecraft:shulker_box","minecraft:bundle"],reusable:true}],effect:r.effect})])),

 ...BAKERY_SERVICES,
 miller_flour:Object.freeze({id:'miller_flour',version:1,name:'Mill flour',steps:2,inputs:[{item:'minecraft:wheat',count:3}],outputs:[{item:'living_villages:flour',count:3}],equipment:[{kind:'assigned_intact_windmill'},{kind:'minecraft:grindstone'},{kind:'minecraft:bundle',edition:'bedrock',reusable:true}]}),
 baker_flour:Object.freeze({id:'baker_flour',version:1,name:'Bake flour bread',steps:2,inputs:[{item:'living_villages:flour',count:3}],outputs:[{item:'minecraft:bread',count:1}],equipment:[{kind:'assigned_bakery_station'},{kind:'minecraft:bundle',edition:'bedrock',reusable:true}],heat:false}),
 household_pantry:Object.freeze({id:"household_pantry",version:1,name:"Household pantry food delivery",steps:2,inputs:[{kind:"native_food_stack",whole:true}],outputs:[{kind:"same_native_stack",carried:true}],equipment:[{kind:"player_assigned_household_pantry"},{kind:"assigned_storekeeper_station"}]}),


 baker_bread:Object.freeze({id:"baker_bread",version:1,name:"Bake bread",steps:2,inputs:[{item:"minecraft:wheat",count:3}],outputs:[{item:"minecraft:bread",count:1}],equipment:[{kind:"assigned_bakery_station",accessible:true},{kind:"minecraft:bundle",edition:"bedrock",reusable:true}],heat:false}),
 storekeeper_sort:Object.freeze({id:"storekeeper_sort",version:1,name:"Storekeeper sorting",steps:2,inputs:[{kind:"native_stack",whole:true}],outputs:[{kind:"same_native_stack",merge:true}],equipment:[{kind:"assigned_storekeeper_station"}]}),
 native_delivery:Object.freeze({id:"native_delivery",version:1,name:"Depot delivery",steps:2,
  inputs:[{kind:"native_stack",source:"personal_store_slot",whole:true}],
  outputs:[{kind:"same_native_stack",destination:"communal_store",emptySlot:true}],
  equipment:[{kind:"native_store",count:2,accessible:true,staffDistance:8}]})
});
export const SERVICE_RECOVERY="Native handoff uncertain; inspect both stores. Original items are preserved; this order will not replay.";
const terminal=new Set(["completed","cancelled","paused"]);
export function validateServiceOrder(o){
 const point=p=>p&&!p.entity&&[p.x,p.y,p.z].every(Number.isSafeInteger);
 if(!o||o.version!==1||typeof o.id!=="string"||!/^[-\w:]{1,100}$/.test(o.id)||typeof o.village!=="string"||typeof o.staff!=="string"||typeof o.role!=="string"||typeof o.service!=="string"||!Number.isSafeInteger(o.definition)||o.definition<1||typeof o.reason!=="string"||!point(o.source)||!point(o.destination)||!Number.isInteger(o.slot)||o.slot<0||o.slot>=54||!Number.isInteger(o.progress)||o.progress<0||o.progress>2||!["queued","waiting","working","prepared",...terminal].includes(o.state))throw Error("Unsupported service order; saved record preserved");
 if(o.bakeryLedger!==undefined){
  const j=o.bakeryLedger,count=1+(BAKERY_RECIPES[o.service]?.milk??0),mask=(1<<count)-1;
  if(!bakeryBatch(o.service)||!j||Object.keys(j).sort().join(',')!=='paid,phase'||!['staging','converting','paid'].includes(j.phase)||!Number.isInteger(j.paid)||j.paid<0||j.paid>mask||j.phase==='staging'&&j.paid!==0||j.phase==='paid'&&j.paid!==mask)throw Error('Invalid bakery custody progress');
 }
 if(o.service==='tailor_commission'){commission(o.commission);if(o.delivery)validateTailorDelivery(o.delivery);}
 if(o.gardenDemand!==undefined&&typeof o.gardenDemand!=='boolean')throw Error('Invalid garden demand marker');
 if(o.service===CLERK_COPY&&(typeof o.clerkText!=="string"||!o.clerkText.length||o.clerkText.length>768))throw Error("Invalid Clerk copy text; preserve order");
 if(o.reservation&&(!Number.isInteger(o.reservation.slot)||o.reservation.slot<0||o.reservation.slot>=54))throw Error("Invalid service reservation");
 if(o.customer!==undefined&&(typeof o.customer!=="string"||o.customer.length>64))throw Error("Invalid service customer");
 if(o.reservation?.slots!==undefined&&(!Array.isArray(o.reservation.slots)||o.reservation.slots.length<1||o.reservation.slots.length>4||new Set(o.reservation.slots).size!==o.reservation.slots.length||o.reservation.slots[0]!==o.reservation.slot||o.reservation.slots.some(n=>!Number.isInteger(n)||n<0||n>=54)))throw Error("Invalid native batch reservation");
 if(o.service==='miller_flour')millerPolicy(o);
 return o;
}
// put must persist before publishing the replacement record. A prepared record
// is a non-replayable intent, never an item before-image or virtual inventory.
export function createServiceOrders({records,put,adapter,ready,canAssign=()=>true}){
 const save=o=>put(validateServiceOrder(o));
 function outputAvailable(o){
  if(o.service!=='miller_flour')return;
  for(const other of records.values())if(other.id!==o.id&&other.service==='miller_flour'&&other.state==='prepared'){
   if(typeof adapter.sameOutput!=='function')throw Error('Native milling output-domain inspection unavailable');
   if(adapter.sameOutput(o.destination,other.destination))throw Error('Shared flour output has a retained milling batch; restore/finish it before another debit');
  }
 }

 function enqueue(o){
  if(!canAssign(o.staff))throw Error("Assigned staff has a retained household pantry delivery; finish it first");
  if(o.service==="household_pantry")throw Error("Use household pantry controls; native lifecycle owns these requests");
  if(records.has(o.id))throw Error("Service order ID already exists");
  if(records.size>=256)throw Error("World service history is full (256); archive finished orders first");
  if([...records.values()].some(t=>t.staff===o.staff&&!terminal.has(t.state)))throw Error("Assigned staff already has a service order");
  if([...records.values()].filter(t=>t.village===o.village).length>=32)throw Error("Service order history is full (32); archive finished orders first");
  if(o.service===CLERK_COPY&&o.role!=="clerk")throw Error("Choose a Town Clerk for ledger copies");
  if(PROCESSING[o.service]&&PROCESSING[o.service].role!==o.role)throw Error('Choose assigned staff for the selected processing recipe');
  if(herbalService(o.service)&&o.role!=='herbalist')throw Error('Choose an assigned Herbalist for clinic recipe supplies');
  if(!SERVICE_DEFINITIONS[o.service]||o.definition!==1)throw Error("Service recipe is not registered");
  return save({...o,...((o.service===CLERK_COPY||bakerOrder(o.service)||!!PROCESSING[o.service]||herbalService(o.service)||o.service==='tailor_commission')?{bedrockCustody:2}:{}),...(bakeryBatch(o.service)?{bakeryLedger:{phase:'staging',paid:0}}:{}),version:1,progress:0,state:"queued",reason:"Waiting for assigned staff",reservation:null});

 }
 function step(id){
  let o=records.get(id);if(!o||terminal.has(o.state))return o;
  const custody={read:()=>records.get(id)?.bakeryLedger,write:bakeryLedger=>{
   try{o=save({...records.get(id),bakeryLedger});}
   catch(error){
    // Persistence may have reached disk before reporting failure. Never overwrite
    // that newer receipt with a stale catch-path record; reopen it on recovery.
    const fault=Error('Bakery progress persistence uncertain; retain native packages',{cause:error});fault.custodyCheckpoint=true;throw fault;
   }
  }};
  if(o.state==="prepared"){
   if(!(o.service===CLERK_COPY||bakerOrder(o.service)||!!PROCESSING[o.service]||herbalService(o.service)||o.service==='tailor_commission')||o.bedrockCustody!==2)return save({...o,state:"paused",reason:SERVICE_RECOVERY});
   try{
    // Staff/site checks guard new delivery, but cancellation never needs to recreate or refund items.
    if(!o.cancelRequested)ready(o);
    const result=adapter.recover(o,custody);
    return save({...o,...result});
   }catch(e){if(e.custodyCheckpoint)return records.get(id);return save({...o,state:"prepared",reason:"Native recipe custody retained; "+String(e.message??e).slice(0,190)});}

  }
  const d=SERVICE_DEFINITIONS[o.service];
  if(!d||d.version!==o.definition)return save({...o,state:"paused",reason:"Service definition unavailable; supplies untouched"});
  let plan;
  try{ready(o);outputAvailable(o);plan=adapter.prepare(o,custody);}catch(e){const reason=String(e.message??e).slice(0,240);return o.state==="waiting"&&o.reason===reason?o:save({...o,state:"waiting",reason});}
  if(plan.attend){
   o=save({...o,reservation:plan.reservation});
   try{plan.attend();}catch(e){return save({...o,state:"waiting",reason:String(e.message??e).slice(0,240)});}
  }
  if(o.progress<d.steps)return save({...o,state:"working",progress:o.progress+1,reason:`Preparing ${o.progress+1}/${d.steps}`});
  // No yields between final validation and native handoff. Players remain free
  // to edit stores between ticks; each plan is fresh and capacity checked first.
  o=save({...o,state:"prepared",reservation:plan.reservation,reason:"Native handoff prepared"});
  let result;
  try{outputAvailable(o);result=plan.commit();if(o.delivery&&result)return save({...o,...result});}catch(e){
   if(e.custodyCheckpoint)return records.get(id);
   if((o.service===CLERK_COPY||bakerOrder(o.service)||!!PROCESSING[o.service]||herbalService(o.service)||o.service==='tailor_commission')&&o.bedrockCustody===2)return save({...o,state:"prepared",reason:"Native bundle custody pending: "+String(e.message??e).slice(0,190)});
   return save({...o,state:"paused",reason:SERVICE_RECOVERY});
  }
  if((bakeryBatch(o.service)||herbalService(o.service)||o.service==='tailor_commission')&&result)return save({...o,...result});
  return save({...o,state:"completed",reason:o.service===CLERK_COPY?"Writing supplies paid; ledger copy bundle delivered":o.service==='tailor_commission'?textileReceipt(o):o.service==="baker_bread"?"Food order completed: 3 wheat paid, 1 bread delivered":(o.service===CLERK_COPY||bakerOrder(o.service)||!!PROCESSING[o.service]||herbalService(o.service)||o.service==='tailor_commission')?"Processing completed: paid native recipe output delivered":"Delivered one whole native stack"});
 }
 // Report reads share current readiness/capacity and recipe checks, never step an
 // order. The real journal is readable; attempted checkpoints fail before save.
 function diagnose(id){
  const o=records.get(id);if(!o)throw Error('Service order is no longer available');
  if(['completed','cancelled'].includes(o.state))return;
  if(['prepared','paused'].includes(o.state)){adapter.inspect?.(o);throw Error('Inspect both linked stores; delivery is awaiting recovery or inspection');}
  const d=SERVICE_DEFINITIONS[o.service];if(!d||d.version!==o.definition)throw Error('Service definition unavailable; supplies untouched');
  ready(o);outputAvailable(o);
  const custody={read:()=>records.get(id)?.bakeryLedger,write(){throw Error('Report diagnosis cannot write native custody progress');}};
  const plan=adapter.prepare(o,custody,{reportOnly:true});plan.attend?.();
 }
 function cancel(id){const o=records.get(id);if(!o||terminal.has(o.state))return o;
  if((o.service===CLERK_COPY||bakerOrder(o.service)||!!PROCESSING[o.service]||herbalService(o.service)||o.service==='tailor_commission')&&o.bedrockCustody===2&&o.state==="prepared")return save({...o,cancelRequested:true,reason:o.service===CLERK_COPY?"Cancel requested; retained paid ledger copy stays accessible without refund or replay":o.service==='tailor_commission'?"Cancel requested; retained native carrier returns physically without refund or replay":herbalService(o.service)?"Cancel requested; retained paid remedy stays accessible without refund or replay":"Cancel requested; a started bakery batch must finish; retained native packages will not be refunded or replayed"});

  return save({...o,state:o.state==="prepared"?"paused":"cancelled",reason:o.state==="prepared"?SERVICE_RECOVERY:"Cancelled before handoff; supplies untouched",cancelRequested:true});}
 function archive(id){const o=records.get(id);if(o&&["completed","cancelled"].includes(o.state)){put(null,id);adapter.release?.(id);}else throw Error("Only completed or cancelled orders can be archived");}
 function acknowledge(id){const o=records.get(id);if(o?.service!=='storekeeper_sort'||o.state!=='paused')throw Error('Inspect a paused Storekeeper order first');return save({...o,state:'cancelled',reason:'Player acknowledged inspected native stores; no replay or replacement items'});}
 function approveDelivery(id){const o=records.get(id);if(!o||terminal.has(o.state))throw Error('Only a pending destination order can be reapproved');adapter.approve(o);return o;}
 return {enqueue,step,diagnose,cancel,archive,acknowledge,approveDelivery,outputAvailable,records};
}
