import {createFarmerCustody} from './farmer-custody.js';
import {workerKey} from "./worker-catalog.js";
const chest=new Set(["minecraft:chest","minecraft:trapped_chest","minecraft:barrel"]);
export const sameWorkerItem=(a,b)=>JSON.stringify(a??null)===JSON.stringify(b??null);
export function workerItem(item,ItemStack){
 if(!item)return null;
 if(item.nameTag || item.getCanDestroy?.().length || item.getCanPlaceOn?.().length || item.getLore?.().length || item.getDynamicPropertyIds?.().length || item.getComponent("minecraft:enchantable")?.getEnchantments().length)throw Error("Personal or enchanted equipment is reserved for players");
 const d=item.getComponent("minecraft:durability");
 if(d && /^minecraft:(wooden|stone|iron|golden|diamond|netherite)_(pickaxe|axe|shovel|hoe)$/.test(item.typeId))return {typeId:item.typeId,amount:item.amount,damage:d.damage};
 if(item.typeId==="minecraft:water_bucket")return {typeId:item.typeId,amount:item.amount};
 if(!item.isStackableWith(new ItemStack(item.typeId,1)))throw Error("Special item is reserved for players");
 return {typeId:item.typeId,amount:item.amount};
}
export function workerStack(item,ItemStack){if(!item)return undefined;const value=new ItemStack(item.typeId,item.amount);if(item.damage!==undefined)value.getComponent("minecraft:durability").damage=item.damage;return value;}
export function createWorkerStores({world,read,entity,ItemStack,BlockPermutation,put,getJob,observeFarmer,mineAllowed,locked=()=>false}){
 function container(at){if(at.entity){const actor=entity(at.entity);const c=actor?.isValid&&actor.getComponent("minecraft:inventory")?.container;if(!c)throw Error("Worker pack is unloaded");return c;}const b=read(at);if(!b || !chest.has(b.typeId))throw Error("Supply chest or barrel unavailable");const c=b.getComponent("minecraft:inventory")?.container;if(!c)throw Error("Supply inventory unavailable");return c;}
 function plan(addresses,requirements={},outputs=[],tool){
  const unique=[];for(const at of addresses.filter(Boolean)){
   if(unique.some(p=>workerKey(p)===workerKey(at)||Math.abs(p.x-at.x)+Math.abs(p.y-at.y)+Math.abs(p.z-at.z)===1&&[p,at].every(p=>["minecraft:chest","minecraft:trapped_chest"].includes(read(p)?.typeId))&&(container(p).size>27||container(at).size>27)))continue;
   unique.push(at);
  }if(!unique.length)throw Error("Needs a personal or communal supply store");
  const cells=[];for(const at of unique){if(locked(at))throw Error("Supply chest is busy recovering another operation");let c;try{c=container(at);}catch{continue;}for(let slot=0;slot<c.size;slot++){const item=c.getItem(slot);let plain;try{plain=workerItem(item,ItemStack);}catch{continue;}cells.push({at,slot,before:plain,after:plain&&{...plain},max:item?.maxAmount??64});}}
  for(const [raw,n] of Object.entries(requirements)){const id=raw.includes(":")?raw:"minecraft:"+raw;let left=n;for(const cell of cells)if(cell.after?.typeId===id&&(cell.after.damage===undefined||cell.after.damage===0)){const take=Math.min(left,cell.after.amount);cell.after.amount-=take;left-=take;if(!cell.after.amount)cell.after=null;if(!left)break;}if(left)throw Error("Needs "+n+" "+raw.replace("minecraft:","").replaceAll("_"," "));}
  let equipment;
  if(tool){const c=cells.find(c=>c.after&&tool(c.after));if(!c)throw Error("Needs the right usable tool in a supply chest");equipment=workerStack(c.after,ItemStack);const d=equipment.getComponent("minecraft:durability");if(!d)throw Error("Tool durability unavailable");c.after=(c.after.damage??0)+1>=d.maxDurability?null:{...c.after,damage:(c.after.damage??0)+1};}
  // Output goes to the first (normally personal) store, never into input-only
  // linked containers. Capacity is checked before any block or item changes.
  const destination=workerKey(unique[0]);
  for(const value of outputs){const output=workerItem(value.getComponent?value:workerStack({...value,amount:1},ItemStack),ItemStack);output.amount=value.amount;let left=output.amount;
   for(const empty of [false,true])for(const c of cells){if(!left)break;if(workerKey(c.at)!==destination || (empty?!!c.after:!c.after||c.after.typeId!==output.typeId||c.after.damage!==output.damage))continue;const maximum=new ItemStack(output.typeId,1).maxAmount,n=Math.min(left,maximum-(c.after?.amount??0));if(n<=0)continue;c.after={...output,amount:(c.after?.amount??0)+n};left-=n;}
   if(left)throw Error("Output storage is full");
  }
  const slots=cells.filter(c=>!sameWorkerItem(c.before,c.after)).map(({max,...c})=>c);
  // Only this fresh plan can create native candidates. Recovery never uses the
  // JSON after-image to manufacture a delivered or missing stack.
  const candidates=slots.map(c=>{if(!c.after)return undefined;const original=container(c.at).getItem(c.slot),output=outputs.find(o=>o.typeId===c.after.typeId);let item=original?.typeId===c.after.typeId?original.clone():output?.getComponent?output.clone():workerStack(c.after,ItemStack);item.amount=c.after.amount;if(c.after.damage!==undefined)item.getComponent('minecraft:durability').damage=c.after.damage;return item;});
  return {slots,equipment,candidates};
 }
 const farmer=createFarmerCustody({world,read,entity,put,getJob,observe:observeFarmer,mineAllowed,container,describe:i=>workerItem(i,ItemStack),BlockPermutation});
 function recover(job,{fresh=false}={}){const t=job.pending;if(!t)return job;
  if(t.nativeFarmer)return farmer.recover(job);
  if(t.conservative&&!fresh)throw Error("Interrupted field transaction needs review; preserve pending record and inspect field/stores. No automatic replay");
  const inventories=new Map();for(const c of t.slots){const id=workerKey(c.at);if(!inventories.has(id))inventories.set(id,container(c.at));const inv=inventories.get(id);if(c.slot>=inv.size)throw Error("Supply container size changed");const current=workerItem(inv.getItem(c.slot),ItemStack);if(!sameWorkerItem(current,c.before)&&!sameWorkerItem(current,c.after))throw Error("Supply slot changed during recovery; restore its pending contents");}
  for(const e of t.blocks){const b=read(e.at);if(!b)throw Error("Work area unloaded");if(b.getComponent?.("minecraft:inventory"))throw Error("A container protects the work site");if(!b.permutation.matches(e.before.type,e.before.states)&&!b.permutation.matches(e.after.type,e.after.states))throw Error("Work site changed; preserve player edits");}
  for(const e of t.blocks){const b=read(e.at);if(!b.permutation.matches(e.after.type,e.after.states))b.setPermutation(BlockPermutation.resolve(e.after.type,e.after.states));}
  for(const c of t.slots){const inv=inventories.get(workerKey(c.at)),current=workerItem(inv.getItem(c.slot),ItemStack);if(!sameWorkerItem(current,c.after))inv.setItem(c.slot,workerStack(c.after,ItemStack));}
  return put({...job,...t.next,pending:null,clerkOutcome:{pending:job.clerkSource?.active?.pending?.id}});
 }
 function commit(job,{slots=[],blocks=[],next={},candidates,conservative=(job.role==="miner"&&!!job.store||job.role==="farmer"&&!!job.cropPlan||["gardener","herbalist"].includes(job.role)&&!!job.garden||job.role==="explorer"&&!!job.surveyActive)}){if(conservative)return farmer.begin(job,{slots,blocks,next,candidates});if(job.pending)throw Error("Finish the previous work operation first");if(blocks.length>16||slots.length>128)throw Error("Worker operation budget exceeded");const pending={slots,blocks,next,...(conservative?{conservative:true,applying:true}:{})};return recover(put({...job,pending}),{fresh:conservative});}
 function counts(addresses){const totals={};for(const at of addresses.filter(Boolean)){try{const c=container(at);for(let i=0;i<c.size;i++){let p;try{p=workerItem(c.getItem(i),ItemStack);}catch{continue;}if(p)totals[p.typeId]=(totals[p.typeId]??0)+p.amount;}}catch{/* Missing supplies pause work, not the settlement. */}}return totals;}
 const aliases=(a,b)=>workerKey(a)===workerKey(b)||!a.entity&&!b.entity&&Math.abs(a.x-b.x)+Math.abs(a.y-b.y)+Math.abs(a.z-b.z)===1&&[a,b].every(p=>["minecraft:chest","minecraft:trapped_chest"].includes(read(p)?.typeId))&&(container(a).size>27||container(b).size>27);
 function transfer(job,source,destination,type,amount){if(aliases(source,destination))return job;const take=plan([source],{[type]:amount}),give=plan([destination],{},[{typeId:type.includes(":")?type:"minecraft:"+type,amount}]);return commit(job,{slots:[...take.slots,...give.slots],candidates:[...take.candidates,...give.candidates]});}
 function moveSlot(job,source,destination,slot,amount){if(aliases(source,destination))return job;const item=workerItem(container(source).getItem(slot),ItemStack);if(!item)throw Error("Source slot emptied");const n=Math.min(item.amount,amount),out=(job.role==="miner"&&job.store||job.role==="farmer"&&job.cropPlan||["gardener","herbalist"].includes(job.role)&&job.garden)?container(source).getItem(slot):{...item};out.amount=n;const give=plan([destination],{},[out]);return commit(job,{slots:[{at:source,slot,before:item,after:n===item.amount?null:{...item,amount:item.amount-n}},...give.slots],candidates:[n===item.amount?undefined:(()=>{const stack=container(source).getItem(slot);stack.amount-=n;return stack;})(),...give.candidates]});}
 return {container,aliases,plan,recover,commit,counts,transfer,moveSlot,reconcileFarmer:farmer.reconcile,farmerReservedAt:farmer.reservedAt};
}
