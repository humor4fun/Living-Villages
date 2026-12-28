import {workerItem} from './worker-stores.js';
import {farmerHoused} from './farmer-plan.js';
import {workplacesFor} from './jobs.js';
import {herbalSiteFacts} from './herbalist-sites.js';
import {blueprint} from './blueprints.js';
export {herbalSiteFacts};
import {workerDistance} from './worker-catalog.js';

// Service recipes, not potion effects. Patients consume the real vanilla output.
export const HERBAL_RECIPES=Object.freeze({
 herbal_honey:{name:'Floral honey — Poison antidote',inputs:{honey_block:1,glass_bottle:4,dandelion:1},output:'honey_bottle',amount:4,effect:'Player drinks one: removes Poison only, restores up to 6 hunger; returns one glass bottle. No Wither, infection, villager or undead cure. Usable at full hunger.'},
 herbal_stew:{name:'Poppy mushroom meal — food recovery',inputs:{brown_mushroom:1,red_mushroom:1,bowl:1,poppy:1},output:'mushroom_stew',amount:1,effect:'Hungry living player eats one: restores up to 6 hunger; returns one bowl. No instant health or status removal. Full-hunger players cannot eat it.'}
});
export const herbalService=id=>Object.hasOwn(HERBAL_RECIPES,id);
export const HERBAL_BATCH='living_villages:herbal_batch';
const bundle=i=>i&&(i.typeId==='minecraft:bundle'||i.typeId.endsWith('_bundle'));
export function herbalPackage(o,original,ItemStack){
 const recipe=HERBAL_RECIPES[o.service];if(!recipe)throw Error('Unknown Herbalist recipe; supplies preserved');
 if(!bundle(original)||original.amount!==1)throw Error('Put the complete recipe in one real reusable bundle');
 const paid=original.clone(),inv=paid.getComponent('minecraft:inventory')?.container;
 if(!inv)throw Error('Native bundle inventory unavailable; supplies untouched');
 for(const [type,amount] of Object.entries(recipe.inputs)){
  let remaining=amount;
  for(let n=0;n<inv.size&&remaining;n++){
   const stack=inv.getItem(n);if(stack?.typeId!=='minecraft:'+type)continue;
   try{workerItem(stack,ItemStack);}catch{continue;}
   const take=Math.min(remaining,stack.amount);remaining-=take;
   if(take===stack.amount)inv.setItem(n,undefined);else{stack.amount-=take;inv.setItem(n,stack);}
  }
  if(remaining)throw Error(`Shortage: ${remaining} plain ${type}; supply complete recipe in the selected bundle`);
 }
 if(inv.addItem(new ItemStack('minecraft:'+recipe.output,recipe.amount)))throw Error('Recipe output does not fit the bundle; remove surplus contents before ordering');
 paid.setDynamicProperty(HERBAL_BATCH,o.id);return paid;
}
export function recoverHerbal(o,{from,to,validate=()=>{}}){
 const tagged=i=>bundle(i)&&i.getDynamicProperty(HERBAL_BATCH)===o.id;
 const inputs=[],outputs=[];
 for(let n=0;n<from.size;n++)if(tagged(from.getItem(n)))inputs.push(n);
 for(let n=0;n<to.size;n++)if(tagged(to.getItem(n)))outputs.push(n);
 if(inputs.length+outputs.length>1)throw Error('Ambiguous duplicate Herbalist batch markers; preserve all kits and inspect the original input and clinic stores');
 if(outputs.length)return {state:'completed',reason:'Clinic recipe delivered in the original native bundle'};
 const input=inputs[0]??-1;
 if(input<0)return {state:'cancelled',reason:'No retained native batch: unspent bundle or paid bundle collected; no replay'};
 if(o.cancelRequested)return {state:'cancelled',reason:'Paid remedy remains in the input bundle; no guessed refund or replay'};
 validate();let output=-1;for(let n=0;n<to.size;n++)if(!to.getItem(n)){output=n;break;}
 if(output<0)throw Error('Clear one clinic output slot; paid native bundle retained at input');
 from.moveItem(input,output,to);return {state:'completed',reason:'Clinic recipe delivered in the original native bundle'};
}
export function prepareHerbal({o,from,to,slot,ItemStack,ready}){
 herbalPackage(o,from.getItem(o.slot),ItemStack);
 if(typeof from.moveItem!=='function')throw Error('Native bundle handoff unavailable; supplies untouched');
 return {reservation:{slot},attend:ready,commit(){
  ready();if(to.getItem(slot))throw Error('Clinic output changed; ingredients untouched');
  const paid=herbalPackage(o,from.getItem(o.slot),ItemStack);
  from.setItem(o.slot,paid);
  return recoverHerbal(o,{from,to,validate:ready});
 }};
}
export function herbalStation(v,job,read){
 if(!job)throw Error('Load the assigned Herbalist work record');
 const r=v?.residents.find(r=>r.id===job.id),b=v?.completed.find(b=>b.id+':'+b.variant===r?.work?.building);
 if(r?.role!=='herbalist'||!farmerHoused(v,job.id,read))throw Error('Herbalist needs a loaded intact assigned home bed');
 if(!b||!['doctor','greenhouse'].includes(b.id))throw Error('Assign Herbalist to an herb room or greenhouse');
 const s=workplacesFor(b).find(s=>s.role==='herbalist'&&String(s.slot)===String(r.work.slot));
 if(!s)throw Error('Assign Herbalist workstation');
 const fact=herbalSiteFacts(b).find(f=>String(f.slot)===String(s.slot));
 if(!fact)throw Error('Use the herb clinic herb room or a greenhouse; legacy clinic layouts stay intact');
 const absolute=p=>({x:b.origin.x+p.x,y:b.origin.y+p.y,z:b.origin.z+p.z});
 const at=absolute(s.station),stand=absolute(s);
 if(read(at)?.typeId!==s.stationType)throw Error('Restore/load assigned Herbalist preparation fixture');
 const plan=blueprint(b.id,b.variant,b.palette,b.layoutSeed??0,b.decorVersion??0);
 const types=new Map(plan.blocks.map(p=>[`${p.x},${p.y},${p.z}`,p.type]));
 for(const p of fact.shell)if(read(absolute(p))?.typeId!==types.get(`${p.x},${p.y},${p.z}`))throw Error('Restore/load the original herb room floor, walls and ceiling');
 if(!read(stand)?.isAir||!read({...stand,y:stand.y+1})?.isAir||!read({...stand,y:stand.y-1})?.isSolid)throw Error('Clear Herbalist workstation standing space');
 return {at,stand};
}
// A request is demand for this real clinic store, not an abstract supply counter.
export function clinicDestination(v,destination,read,entity){
 for(const b of v.completed.filter(b=>b.id==='doctor'))for(const s of workplacesFor(b).filter(s=>s.role==='healer')){
  const at={x:b.origin.x+s.station.x,y:b.origin.y+s.station.y,z:b.origin.z+s.station.z};
  if(workerDistance(at,destination)>8||read(at)?.typeId!==s.stationType)continue;
  const healer=v.residents.filter(r=>r.role==='healer').map(r=>entity(r.id)).find(a=>a?.isValid&&(a.getComponent('minecraft:health')?.currentValue??0)>0&&workerDistance(a.location,at)<=8);
  if(healer)return at;
 }
 throw Error('Link a public clinic chest/barrel within eight blocks of an intact treatment station attended by a living Healer');
}
export function herbalContext({v,job,actor,read,go,now,o,entity,reportOnly=false}){
 if(!actor?.isValid||(actor.getComponent('minecraft:health')?.currentValue??0)<=0)throw Error('Load the living Herbalist');
 const {at,stand}=herbalStation(v,job,read);clinicDestination(v,o.destination,read,entity);
 if(workerDistance(actor.location,stand)>3){if(!reportOnly)go(job,actor,stand,now);throw Error(reportOnly?'Herbalist must reach the preparation station':'Herbalist walking to preparation station');}
 if([o.source,o.destination].some(p=>workerDistance(actor.location,p)>8))throw Error('Keep input and clinic output within eight blocks of attended Herbalist');
 return at;
}
