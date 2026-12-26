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
// This receipt records progress only, never native item contents or credit authority.
// A staged item may be converted only under a durable converting receipt and only
// while every participant is present. A paid receipt forbids replay of an older item.
const allPaid=o=>(1<<parts(o).length)-1;
function receipt(custody){return custody?.read();}
function checkpoint(custody,value){
 if(!custody?.write)throw Error('Durable bakery progress unavailable; supplies untouched');
 custody.write(value);
}
function legacy(o,found){
 if(found.some(p=>!p||p.item.getDynamicProperty(PHASE)!=='paid'))throw Error('Legacy incomplete batch has no conversion receipt; preserve all native packages for inspection, no replay');
 return allPaid(o);
}
export function recoverBakery(o,{from,to,ItemStack,ready=()=>{},custody}){
 const found=locate(o,from,to);let journal=receipt(custody);
 if(!journal){
  // Pre-upgrade paid batches retain their original delivery route. Incomplete
  // legacy operations cannot acquire new conversion authority retroactively.
  legacy(o,found);
  if(o.cancelRequested)return {state:'cancelled',reason:'Legacy paid cancellation: complete food and returns stay accessible; no debit or refund'};
 }else{
  if(journal.phase==='staging')return {state:'cancelled',reason:'Interrupted before conversion; all native ingredients remain unspent in accessible bundles'};
  if(found.some(p=>p&&!['staged','paid'].includes(p.item.getDynamicProperty(PHASE))))throw Error('Unknown native batch phase; preserve packages');
  for(const p of found.filter(Boolean)){
   const paid=p.item.getDynamicProperty(PHASE)==='paid';
   if((journal.paid&(1<<p.part))&&!paid)throw Error('Older staged package conflicts with durable paid receipt; restore coherent native packages, no replay');
   if(p.output&&!paid)throw Error('Staged package moved to output; restore it to input');
  }
  if(journal.phase!=='paid'){
   if(found.some(p=>!p))throw Error('Incomplete cake custody: return all marked native packages to linked stores; no replacement or cancellation of spent ingredients');
   const spent=found.some(p=>p.item.getDynamicProperty(PHASE)==='paid')||journal.paid!==0;
   if(o.cancelRequested&&!spent)return {state:'cancelled',reason:'Cancelled before conversion; native ingredients remain unspent'};
   // Recovery of a started batch, including cancel requests, must complete its
   // committed recipe. Staff/equipment/capacity shortages retain the pending intent.
   ready();room(to,found.filter(p=>!p.output).length);
   // Revalidate the entire remaining recipe on detached clones before any debit,
   // including a reload that stopped after the converting receipt but before payment.
   const prepared=new Map();
   for(const p of found)if(p.item.getDynamicProperty(PHASE)!=='paid')prepared.set(p.part,paid(p.item,o,p.part,ItemStack));
   for(const part of [...parts(o).slice(1),0]){
    const p=found[part],bit=1<<part;
    if(p.item.getDynamicProperty(PHASE)!=='paid'){
     const transformed=prepared.get(part);
     p.inv.setItem(p.n,transformed);p.item=transformed;
    }
    // A thrown write is resolved from the actual native paid marker next time.
    // A thrown receipt write likewise never permits an acknowledged part to replay.
    if(!(journal.paid&bit)){journal={phase:'converting',paid:journal.paid|bit};checkpoint(custody,journal);}
   }
   journal={phase:'paid',paid:allPaid(o)};checkpoint(custody,journal);
  }
 }
 // Complete durable payment permits delivery of surviving packages. Missing paid
 // packages may have been collected; neither a missing item nor JSON mints a copy.
 ready();room(to,found.filter(p=>p&&!p.output).length);
 for(const p of found){if(!p||p.output)continue;const slot=room(to,1)[0];p.inv.moveItem(p.n,slot,to);}
 return {state:'completed',reason:'Delivered paid native batch: '+bakeryDescription(o.service)+(o.cancelRequested?'; cancellation arrived after payment began':'')};
}
export function prepareBakery({o,from,to,ItemStack,ready,custody}){
 if(!custody?.write||!custody?.read)throw Error('Durable bakery progress unavailable; ingredients untouched');
 if(typeof from.moveItem!=='function')throw Error('Native whole-package delivery unavailable; ingredients untouched');
 const count=parts(o).length,slots=room(to,count);
 if(o.slot+count>from.size)throw Error('Cake needs main bundle plus three following input slots');
 for(const part of parts(o))paid(from.getItem(o.slot+part),o,part,ItemStack);
 return {reservation:{slot:slots[0],slots},attend:ready,commit(){
  ready();room(to,count);
  for(const part of parts(o))paid(from.getItem(o.slot+part),o,part,ItemStack);
  checkpoint(custody,{phase:'staging',paid:0});
  for(const part of parts(o)){
   const original=from.getItem(o.slot+part),copy=original.clone();inventory(copy);
   copy.setDynamicProperty(BAKER_BATCH,`${o.id}/${part}`);copy.setDynamicProperty(PHASE,'staged');from.setItem(o.slot+part,copy);
  }
  checkpoint(custody,{phase:'converting',paid:0});
  return recoverBakery(o,{from,to,ItemStack,ready,custody});
 }};
}
