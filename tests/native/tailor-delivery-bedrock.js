// Source-wired BDS acceptance entry; preparation/execution require separate admission.
// Schema-2 manifests pin the exact production scripts/data/resources beside this
// entry. No mocked ItemStack, Container, navigation or success receipts.
import {ItemStack,world} from '@minecraft/server';
import {createFixture,check,tick,inventory,logNativeCarrier} from './tailor-bedrock-fixture.js';
import {workerItem} from '../../packs/living_villages_bp/scripts/worker-stores.js';
function diagnoseSuppliedInputs(from){
 const inspect=fn=>{try{return fn();}catch(error){return {error:String(error).slice(0,300)};}};
 try{
  const original=from.getItem(0),clone=original?.clone(),templates=['minecraft:blue_wool','minecraft:stick','minecraft:black_dye'].map(id=>({id,item:new ItemStack(id)})),rows=[];
  for(const [label,carrier]of [['original',original],['detached-clone',clone]]){
   if(!carrier){rows.push({label,absent:true});continue;}
   const native=inventory(carrier);check(native&&Number.isInteger(native.size)&&native.size<=64,'Bounded diagnostic native carrier required');
   const items=[];
   for(let slot=0;slot<native.size;slot++){
    const item=native.getItem(slot);if(!item)continue;
    const list=fn=>inspect(()=>fn().slice(0,8).map(v=>String(v).slice(0,100)));
    items.push({slot,type:item.typeId,amount:item.amount,maxAmount:item.maxAmount,nameTag:inspect(()=>item.nameTag??null),lore:list(()=>item.getLore()),dynamicIds:list(()=>item.getDynamicPropertyIds()),canDestroy:list(()=>item.getCanDestroy()),canPlace:list(()=>item.getCanPlaceOn()),workerDescription:inspect(()=>workerItem(item,ItemStack)),canonicalStackable:inspect(()=>{const prototype=new ItemStack(item.typeId);return item.isStackableWith(prototype);}),requested:templates.map(t=>({id:t.id,nativeType:t.item.typeId,stackable:inspect(()=>item.isStackableWith(t.item))}))});
   }
   rows.push({label,type:carrier.typeId,items});
  }
  console.warn('[Tailor native input diagnostic] '+JSON.stringify(rows));
 }catch(error){console.warn('[Tailor native input diagnostic] '+JSON.stringify({error:String(error).slice(0,300)}));}
}
export async function run(probe){
 await route(probe,'arrival','tailor_native_pickup_walk_sealed_arrival_and_collection_no_replay',0);
 await route(probe,'reload','tailor_native_reinit_and_replacement_require_explicit_endpoint_reapproval',100);
 await route(probe,'full','tailor_native_full_destination_retains_paid_transit_batch',200);
 await route(probe,'cancel','tailor_native_transit_cancellation_physically_returns_paid_carrier',300);
}
async function route(probe,mode,name,offset){
 await probe.case(name,async()=>{
  const f=await createFixture(probe,mode,offset);let {workforce,to}=f;const {dimension,origin,at,set,v,source,target,actor,make,from,id}=f;
  logNativeCarrier('before-first-workforce-tick',from.getItem(0));
  let picked=false,walked=false,challenged=false,fullObserved=false,finished=false,lastProgress='',progressCount=0,inputsReported=false;const initial={...actor.location};
  const controls=mode==='arrival'?[0,1,2].map(n=>{const entity=dimension.spawnEntity('minecraft:pig',{x:origin.x+48.5+n*3,y:initial.y,z:origin.z+24.5});return {entity,initial:{...entity.location}};}):[];
  const diagnoseTravel=n=>{
   const inspect=fn=>{try{return fn();}catch(error){return {error:String(error).slice(0,200)};}};
   const guides=dimension.getEntities({type:'living_villages:worker_guide'}).slice(0,16);
   console.warn('[Tailor native travel diagnostic] '+JSON.stringify({iteration:n,players:world.getAllPlayers().length,daytime:world.getTimeOfDay(),worker:{at:actor.location,velocity:inspect(()=>actor.getVelocity()),ground:actor.isOnGround,movement:inspect(()=>actor.getComponent('minecraft:movement')?.currentValue),target:inspect(()=>actor.target?.typeId),components:inspect(()=>actor.getComponents().map(c=>c.typeId).slice(0,64))},guides:guides.map(g=>({at:g.location,slot0Family:inspect(()=>g.getComponent('minecraft:type_family')?.hasTypeFamily('living_villages_worker_guide_0')),components:inspect(()=>g.getComponents().map(c=>c.typeId).slice(0,32))})),slot0SelectorCount:dimension.getEntities({type:'living_villages:worker_guide',families:['living_villages_worker_guide_0']}).length,vanillaControls:controls.map(c=>({initial:c.initial,at:inspect(()=>c.entity.location),velocity:inspect(()=>c.entity.getVelocity())}))}));
  };
  try{
   for(let n=0;n<1600;n++){
    workforce.tick();const bag=actor.getComponent('minecraft:inventory').container;
    if(mode==='arrival'&&[40,200,600].includes(n))diagnoseTravel(n);
    if(Array.from({length:bag.size},(_,i)=>bag.getItem(i)).some(i=>i?.getDynamicProperty('living_villages:tailor_batch')===id)){picked=true;check(!from.getItem(0),'Single native source debit');}
    if(Math.hypot(actor.location.x-initial.x,actor.location.z-initial.z)>6)walked=true;
    if(picked&&!challenged&&mode==='reload'){
     challenged=true;workforce=make();workforce.init();workforce.tick();check(/Reapprove/.test(workforce.services.records.get(id).reason),'Script reinit cannot automatically adopt old endpoint');workforce.services.approveDelivery(id);
     const marker=to.getItem(26);set(target.at,'minecraft:air');set(target.at,'minecraft:barrel');to=workforce.stores.container(target.at);to.setItem(26,marker);workforce.tick();check(/Reapprove/.test(workforce.services.records.get(id).reason),'Portable marker cannot silently approve replaced container');workforce.services.approveDelivery(id);
    }
    if(picked&&!challenged&&mode==='full'){challenged=true;for(let slot=0;slot<26;slot++)to.setItem(slot,new ItemStack('minecraft:stone',64));}
    if(picked&&walked&&!challenged&&mode==='cancel'){challenged=true;workforce.services.cancel(id);}
    const order=workforce.services.records.get(id);
    if(!inputsReported&&/Tailor needs/.test(order.reason??'')){inputsReported=true;diagnoseSuppliedInputs(from);}
    const progress=JSON.stringify({state:order.state,reason:String(order.reason??'').slice(0,300)});
    if(progress!==lastProgress&&progressCount<12){lastProgress=progress;progressCount++;console.warn('[Tailor native route progress] '+JSON.stringify({mode,picked,walked,worker:actor.location,source,target:target.at,order:JSON.parse(progress)}));}
    if(mode==='full'&&/full/.test(order.reason)){fullObserved=true;check(Array.from({length:bag.size},(_,i)=>bag.getItem(i)).some(i=>i?.getDynamicProperty('living_villages:tailor_batch')===id),'Full target retains actual native transit cargo');to.setItem(0,undefined);}
    if(mode==='cancel'&&order.state==='cancelled'){
     check(picked&&walked&&challenged,'Actual outward travel required before cancellation');check(Math.hypot(actor.location.x-source.x,actor.location.z-source.z)<5,'Cancellation must physically return to input');check(from.getItem(0)?.getDynamicProperty('living_villages:tailor_batch')===id,'Paid native batch returned without refund');check(!to.getItem(0),'No unintended target output');finished=true;return {native_pickup:true,native_outward_walk:true,native_return:true,paid_batch_retained:true};
    }
    if(order.state==='completed'){
     if(mode==='full')check(fullObserved,'Actual full destination refusal required');
     check(picked&&walked,'Actual native carrier pickup and worker walking required');check(Math.hypot(actor.location.x-target.at.x,actor.location.z-target.at.z)<5,'No remote destination admission');
     const delivered=to.getItem(0);check(delivered?.nameTag==='Native route owner'&&delivered.getDynamicProperty('foreign:opaque')==='retained','Real native outer metadata retained');const contents=inventory(delivered),items=Array.from({length:contents.size},(_,slot)=>contents.getItem(slot)).filter(Boolean),output=items.find(i=>i.typeId==='minecraft:banner');check(output?.amount===1,'One real native banner admitted');check(items.some(i=>i.typeId==='minecraft:blue_wool'&&i.amount===2&&i.nameTag==='Unspent native wool'),'Special matching input remains native and unspent');
     to.setItem(0,undefined);for(let i=0;i<10;i++){workforce.tick();await tick();}check(!to.getItem(0),'Collected native carrier cannot replay');
     finished=true;return {native_pickup:true,native_actor_walk:true,native_arrival:true,collected_no_replay:true,banner_layers:'REQUIRES independent native output inspection; no Script API layer getter claimed'};
    }
    await tick();
   }throw Error('Native production route timed out; no completion receipt');
  }finally{if(finished){actor.remove();for(const c of controls)if(c.entity.isValid)c.entity.remove();} /* Preserve failed world/native inventories for inspection. */}
 });
}
