// The registry lists implemented services only. Native custody never lives in JSON.
export const SERVICE_DEFINITIONS=Object.freeze({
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
  return save({...o,version:1,progress:0,state:"queued",reason:"Waiting for assigned staff",reservation:null});
 }
 function step(id){
  let o=records.get(id);if(!o||terminal.has(o.state))return o;
  if(o.state==="prepared")return save({...o,state:"paused",reason:SERVICE_RECOVERY});
  const d=SERVICE_DEFINITIONS[o.service];
  if(!d||d.version!==o.definition)return save({...o,state:"paused",reason:"Service definition unavailable; supplies untouched"});
  let plan;
  try{ready(o);plan=adapter.prepare(o);}catch(e){const reason=String(e.message??e).slice(0,240);return o.state==="waiting"&&o.reason===reason?o:save({...o,state:"waiting",reason});}
  if(o.progress<d.steps)return save({...o,state:"working",progress:o.progress+1,reason:`Preparing ${o.progress+1}/${d.steps}`});
  // No yields between final validation and native handoff. Players remain free
  // to edit stores between ticks; each plan is fresh and capacity checked first.
  o=save({...o,state:"prepared",reservation:plan.reservation,reason:"Native handoff prepared"});
  try{plan.commit();}catch{return save({...o,state:"paused",reason:SERVICE_RECOVERY});}
  return save({...o,state:"completed",reason:"Delivered one whole native stack"});
 }
 function cancel(id){const o=records.get(id);if(!o||terminal.has(o.state))return o;return save({...o,state:o.state==="prepared"?"paused":"cancelled",reason:o.state==="prepared"?SERVICE_RECOVERY:"Cancelled before handoff; supplies untouched",cancelRequested:true});}
 function archive(id){const o=records.get(id);if(o&&["completed","cancelled"].includes(o.state))put(null,id);else throw Error("Only completed or cancelled orders can be archived");}
 function acknowledge(id){const o=records.get(id);if(o?.service!=='storekeeper_sort'||o.state!=='paused')throw Error('Inspect a paused Storekeeper order first');return save({...o,state:'cancelled',reason:'Player acknowledged inspected native stores; no replay or replacement items'});}
 return {enqueue,step,cancel,archive,acknowledge,records};
}
