import {workerItem} from './worker-stores.js';
import {BAKER_BATCH} from './baker-custody.js';
import {BAKERY_RECIPES,bakeryDescription} from './bakery-recipes.js';
const PHASE='living_villages:bakery_phase';
const inventory=item=>{
 if(!item||!(item.typeId==='minecraft:bundle'||item.typeId.endsWith('_bundle')))throw Error('Supply reusable native bundles; cake needs the main bundle and three following milk bundles');
 const inv=item.getComponent('minecraft:inventory')?.container;
 if(!inv)throw Error('Native bundle inventory unavailable; supplies untouched');return inv;
};
function ingredient(item,ItemStack){
 if(item.typeId!=='minecraft:milk_bucket')return workerItem(item,ItemStack);
 // Milk is natively non-stackable, so isStackableWith would reject even ordinary milk.
 // Only the built-in one-bucket ingredient is admitted, with all public custom-data
 // exclusions used by workerItem. Never reconstruct its native remainder.
 if(item.amount!==1||item.maxAmount!==1||item.nameTag||item.getCanDestroy?.().length||item.getCanPlaceOn?.().length||item.getLore?.().length||item.getDynamicPropertyIds?.().length||item.getComponent('minecraft:enchantable')?.getEnchantments().length)throw Error('Personal milk bucket is reserved for players');
 return {typeId:item.typeId,amount:1};
}
function consume(inv,id,count,ItemStack){
 const slots=[];let total=0;
 for(let n=0;n<inv.size;n++){
  const item=inv.getItem(n);if(item?.typeId!=='minecraft:'+id)continue;
  try{const plain=ingredient(item,ItemStack);if(plain){slots.push([n,item]);total+=plain.amount;}}catch{/* Keepsakes are never ingredients. */}
 }
 if(total<count)throw Error(`Missing ${count} plain ${id} in ingredient bundle`);
 for(const [n,item] of slots){const take=Math.min(item.amount,count);count-=take;if(take===item.amount)inv.setItem(n,undefined);else{item.amount-=take;inv.setItem(n,item);}if(!count)break;}
}
function paid(original,o,part,ItemStack){
 try{inventory(original);const copy=original.clone(),inv=inventory(copy),recipe=BAKERY_RECIPES[o.service];
 if(part){consume(inv,'milk_bucket',1,ItemStack);if(inv.addItem(new ItemStack('minecraft:bucket',1)))throw Error('Milk bundle needs returned-bucket capacity');}
 else{
  for(const [id,n] of [...recipe.inputs,['coal',1]])consume(inv,id,n,ItemStack);
  if(inv.addItem(new ItemStack('minecraft:'+recipe.output[0],recipe.output[1])))throw Error('Ingredient bundle needs capacity for finished food; remove unused contents');
 }
 copy.setDynamicProperty(BAKER_BATCH,`${o.id}/${part}`);copy.setDynamicProperty(PHASE,'paid');return copy;
 }catch(error){throw Error(`Input slot ${o.slot+part+1}: ${error.message??error}`);}
}
const parts=o=>Array.from({length:1+(BAKERY_RECIPES[o.service].milk??0)},(_,n)=>n);
function locate(o,from,to){
 return parts(o).map(part=>{
  const matches=[];for(const [inv,output] of [[from,false],[to,true]])for(let n=0;n<inv.size;n++){
   const item=inv.getItem(n);if(item?.getDynamicProperty?.(BAKER_BATCH)===`${o.id}/${part}`)matches.push({inv,n,item,output,part});
  }
  if(matches.length>1)throw Error('Duplicate native batch marker; inspect stores without replay');return matches[0];
 });
}
function room(to,n){const slots=[];for(let s=0;s<to.size;s++)if(!to.getItem(s))slots.push(s);if(slots.length<n)throw Error(`Bakery output needs ${n} empty package slots; ingredients untouched or paid packages retained`);return slots.slice(0,n);}
export function recoverBakery(o,{from,to,ItemStack,ready=()=>{}}){
 let found=locate(o,from,to);
 if(o.cancelRequested)return {state:'cancelled',reason:'Batch cancelled; retained native packages stay accessible. Spent ingredients are not refunded; no replay'};
 // Missing means unstarted or collected, never evidence authorizing another debit/credit.
 if(found.some(p=>!p))return {state:'cancelled',reason:'Batch package absent: unspent or collected. Inspect linked stores; no replacement food, milk or bucket'};
 if(found.some(p=>!['staged','paid'].includes(p.item.getDynamicProperty(PHASE))))throw Error('Unknown native batch phase; preserve packages');
 if(found.some(p=>p.output&&p.item.getDynamicProperty(PHASE)!=='paid'))throw Error('Staged package moved to output; restore it to input');
 ready();room(to,found.filter(p=>!p.output).length);
 // Staged before-images are NEVER authority to manufacture on recovery. An older source
 // snapshot can coexist with a collected paid package. Cancel incomplete conversion;
 // each already-paid milk bundle retains its exact one returned bucket, never a refund.
 if(found.some(p=>p.item.getDynamicProperty(PHASE)!=='paid'))return {state:'cancelled',reason:'Interrupted before complete conversion. Inspect accessible staged/paid bundles: unspent ingredients and any returned buckets remain; no further debit, refund or replacement food'};
 // The complete delivery loop is synchronous. The readiness gate above applies to
 // every move; a throwing move exits, and a later recovery rechecks the live site.
 // Re-scanning the whole oven area per package can exhaust the bounded world-read
 // budget and falsely report a missing home after a valid cake conversion.
 for(const p of found){if(p.output)continue;const slot=room(to,1)[0];p.inv.moveItem(p.n,slot,to);}
 return {state:'completed',reason:'Delivered paid native batch: '+bakeryDescription(o.service)};
}
export function prepareBakery({o,from,to,ItemStack,ready}){
 if(typeof from.moveItem!=='function')throw Error('Native whole-package delivery unavailable; ingredients untouched');
 const count=parts(o).length,slots=room(to,count);
 if(o.slot+count>from.size)throw Error('Cake needs main bundle plus three following input slots');
 for(const part of parts(o))paid(from.getItem(o.slot+part),o,part,ItemStack);
 return {reservation:{slot:slots[0],slots},attend:ready,commit(){
  ready();room(to,count);const prepared=new Map();
  for(const part of parts(o))prepared.set(part,paid(from.getItem(o.slot+part),o,part,ItemStack));
  // Stage native identity without consuming anything. After interruption, missing participants
  // cancel without replay. No JSON counter authorizes a replacement package.
  for(const part of parts(o)){
   const original=from.getItem(o.slot+part),copy=original.clone();inventory(copy);
   copy.setDynamicProperty(BAKER_BATCH,`${o.id}/${part}`);copy.setDynamicProperty(PHASE,'staged');from.setItem(o.slot+part,copy);
  }
  // One synchronous attempt only. Prepared recovery never repeats a staged payment.
  for(const part of [...parts(o).slice(1),0])from.setItem(o.slot+part,prepared.get(part));
  return recoverBakery(o,{from,to,ItemStack,ready});
 }};
}
