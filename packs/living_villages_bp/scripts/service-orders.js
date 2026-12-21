import {HERBAL_RECIPES,herbalService} from './herbalist.js';
// The registry lists implemented services only. Native custody never lives in JSON.
export const SERVICE_DEFINITIONS=Object.freeze({
 ...Object.fromEntries(Object.entries(HERBAL_RECIPES).map(([id,r])=>[id,Object.freeze({id,version:1,name:r.name,steps:2,inputs:Object.entries(r.inputs).map(([item,count])=>({item:"minecraft:"+item,count})),outputs:[{item:"minecraft:"+r.output,count:r.amount}],equipment:[{kind:"assigned_herb_station"},{kind:"native_recipe_kit",bedrock:"minecraft:bundle",java:["minecraft:shulker_box","minecraft:bundle"],reusable:true}],effect:r.effect})])),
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
 if(o.gardenDemand!==undefined&&typeof o.gardenDemand!=='boolean')throw Error('Invalid garden demand marker');
 if(o.reservation&&(!Number.isInteger(o.reservation.slot)||o.reservation.slot<0||o.reservation.slot>=54))throw Error("Invalid service reservation");
 return o;
}
// put must persist before publishing the replacement record. A prepared record
// is a non-replayable intent, never an item before-image or virtual inventory.
export function createServiceOrders({records,put,adapter,ready}){
 const save=o=>put(validateServiceOrder(o));
 function enqueue(o){
  if(records.has(o.id))throw Error("Service order ID already exists");
  if(records.size>=256)throw Error("World service history is full (256); archive finished orders first");
  if([...records.values()].some(t=>t.staff===o.staff&&!terminal.has(t.state)))throw Error("Assigned staff already has a service order");
  if([...records.values()].filter(t=>t.village===o.village).length>=32)throw Error("Service order history is full (32); archive finished orders first");
  if(!SERVICE_DEFINITIONS[o.service]||o.definition!==1)throw Error("Service recipe is not registered");
  return save({...o,...((o.service==="baker_bread"||herbalService(o.service))?{bedrockCustody:2}:{}),version:1,progress:0,state:"queued",reason:"Waiting for assigned staff",reservation:null});
 }
 function step(id){
  let o=records.get(id);if(!o||terminal.has(o.state))return o;
  if(o.state==="prepared"){
   if(!(o.service==="baker_bread"||herbalService(o.service))||o.bedrockCustody!==2)return save({...o,state:"paused",reason:SERVICE_RECOVERY});
   try{
    // Staff/site checks guard new delivery, but cancellation never needs to recreate or refund items.
    if(!o.cancelRequested)ready(o);
    return save({...o,...adapter.recover(o)});
   }catch(e){return save({...o,state:"prepared",reason:"Native recipe bundle retained; "+String(e.message??e).slice(0,190)});}
  }
  const d=SERVICE_DEFINITIONS[o.service];
  if(!d||d.version!==o.definition)return save({...o,state:"paused",reason:"Service definition unavailable; supplies untouched"});
  let plan;
  try{ready(o);plan=adapter.prepare(o);}catch(e){const reason=String(e.message??e).slice(0,240);return o.state==="waiting"&&o.reason===reason?o:save({...o,state:"waiting",reason});}
  if(plan.attend){
   o=save({...o,reservation:plan.reservation});
   try{plan.attend();}catch(e){return save({...o,state:"waiting",reason:String(e.message??e).slice(0,240)});}
  }
  if(o.progress<d.steps)return save({...o,state:"working",progress:o.progress+1,reason:`Preparing ${o.progress+1}/${d.steps}`});
  // No yields between final validation and native handoff. Players remain free
  // to edit stores between ticks; each plan is fresh and capacity checked first.
  o=save({...o,state:"prepared",reservation:plan.reservation,reason:"Native handoff prepared"});
  try{plan.commit();}catch(e){
   if((o.service==="baker_bread"||herbalService(o.service))&&o.bedrockCustody===2)return save({...o,state:"prepared",reason:"Native bundle custody pending: "+String(e.message??e).slice(0,190)});
   return save({...o,state:"paused",reason:SERVICE_RECOVERY});
  }
  return save({...o,state:"completed",reason:herbalService(o.service)?"Clinic demand fulfilled: paid native recipe bundle delivered":o.service==="baker_bread"?"Food order completed: 3 wheat paid, 1 bread delivered":"Delivered one whole native stack"});
 }
 function cancel(id){const o=records.get(id);if(!o||terminal.has(o.state))return o;
  if((o.service==="baker_bread"||herbalService(o.service))&&o.bedrockCustody===2&&o.state==="prepared")return save({...o,cancelRequested:true,reason:"Cancel requested; retained native bundle will not be refunded or replayed"});
  return save({...o,state:o.state==="prepared"?"paused":"cancelled",reason:o.state==="prepared"?SERVICE_RECOVERY:"Cancelled before handoff; supplies untouched",cancelRequested:true});}
 function archive(id){const o=records.get(id);if(o&&["completed","cancelled"].includes(o.state))put(null,id);else throw Error("Only completed or cancelled orders can be archived");}
 function acknowledge(id){const o=records.get(id);if(o?.service!=='storekeeper_sort'||o.state!=='paused')throw Error('Inspect a paused Storekeeper order first');return save({...o,state:'cancelled',reason:'Player acknowledged inspected native stores; no replay or replacement items'});}
 return {enqueue,step,cancel,archive,acknowledge,records};
}
