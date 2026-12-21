import {world,system,ItemStack,StructureSaveMode} from '@minecraft/server';
import {createWorkforce} from '../../packs/living_villages_bp/scripts/workforce-runtime.js';
import {createFixture,check,tick,inventory} from './tailor-bedrock-fixture.js';
const key='lv_probe:tailor_transit';
const snapshot=(name,dimension,from,to,entities)=>world.structureManager.createFromWorld('living_villages:'+name,dimension,from,to,{includeBlocks:!entities,includeEntities:entities,saveMode:StructureSaveMode.World});
const around=p=>({x:Math.floor(p.x)-1,y:Math.floor(p.y)-1,z:Math.floor(p.z)-1});
const marked=(inv,id)=>Array.from({length:inv.size},(_,slot)=>inv.getItem(slot)).filter(item=>item?.getDynamicProperty('living_villages:tailor_batch')===id);
const intact=(carrier,id)=>{check(carrier?.typeId==='living_villages:tailor_carrier'&&carrier.getDynamicProperty('living_villages:tailor_batch')===id,'Same paid native carrier required');check(carrier.nameTag==='Native route owner'&&carrier.getDynamicProperty('foreign:opaque')==='retained','Native opaque outer metadata survived');const inv=inventory(carrier),items=Array.from({length:inv.size},(_,slot)=>inv.getItem(slot)).filter(Boolean);check(items.some(i=>i.typeId==='minecraft:banner'&&i.amount===1),'Real native output remains');check(items.some(i=>i.typeId==='minecraft:blue_wool'&&i.amount===2&&i.nameTag==='Unspent native wool'),'Actual unused matching special input remains');};
export async function run(probe){
 if(probe.phase==='initial')await probe.case('tailor_paid_transit_checkpoint_before_process_exit',async()=>{
  check(world.getDynamicProperty(key)===undefined,'New owned world only');const f=await createFixture(probe,'restart',0);const initial={...f.actor.location};
  for(let n=0;n<700;n++){
   f.workforce.tick();const bag=f.actor.getComponent('minecraft:inventory').container,paid=marked(bag,f.id);
   if(paid.length===1&&Math.hypot(f.actor.location.x-initial.x,f.actor.location.z-initial.z)>6){
    intact(paid[0],f.id);const volume=around(f.actor.location);snapshot('tailor_transit_before',f.dimension,volume,{x:volume.x+2,y:volume.y+3,z:volume.z+2},true);check(!f.from.getItem(0)&&!f.to.getItem(0),'Exactly one paid batch in actual transit');f.workforce.configure(f.v,{enabled:false});
    // Expectations and addresses only. Native stacks live exclusively in the world.
    world.setDynamicProperty(key,JSON.stringify({schema:1,token:probe.identity.probe_uuid,v:f.v,id:f.id,staff:f.actor.id,source:f.source,target:f.target}));
    return {staff:f.actor.id,order:f.id,scope:'Actual native carrier in original worker inventory before real owned BDS stop'};
   }
   check(f.workforce.services.records.get(f.id).state!=='completed','Checkpoint must precede target admission');await tick();
  }throw Error('No native transit checkpoint; process restart acceptance cannot proceed');
 });
 else {
  await probe.case('tailor_paid_native_transit_survives_process_restart_once',async()=>{
   const saved=JSON.parse(world.getDynamicProperty(key));check(saved?.schema===1&&saved.token===probe.identity.probe_uuid,'Actual previous process checkpoint required');
   let actor;for(let n=0;n<160&&!actor;n++){await tick();actor=world.getEntity(saved.staff);}check(actor?.isValid,'Same persisted native actor UUID must load; never spawn replacement');
   const v=saved.v,w=createWorkforce({world,system,ItemStack,getVillages:()=>[v],save:()=>{},roads:{all:()=>[]},protectedAt:()=>false});w.init();
   const bag=actor.getComponent('minecraft:inventory').container;check(marked(bag,saved.id).length===1,'Exactly one actual native batch survived process restart');intact(marked(bag,saved.id)[0],saved.id);
   check(!w.stores.container(saved.source).getItem(0),'Input did not reappear');w.configure(v,{enabled:true});w.tick();check(/Reapprove/.test(w.services.records.get(saved.id).reason),'Process restart must expire endpoint approval');w.services.approveDelivery(saved.id);
   for(let n=0;n<700;n++){w.tick();if(w.services.records.get(saved.id).state==='completed'){const to=w.stores.container(saved.target.at);intact(to.getItem(0),saved.id);snapshot('tailor_transit_after',world.getDimension('overworld'),saved.target.at,saved.target.at,false);check(marked(bag,saved.id).length===0,'Native custody leaves original worker exactly once');to.setItem(0,undefined);for(let j=0;j<12;j++){w.tick();await tick();}check(!to.getItem(0),'Collected restarted output never replays');actor.remove();return {same_uuid:saved.staff,native_metadata:true,source_empty_after_restart:true,same_native_batch_admitted:true,after_collection_replay:false};}await tick();}
   throw Error('Restarted native delivery did not finish');
  });
  await probe.case('tailor_worker_death_preserves_one_actual_native_drop_without_replay',async()=>{
   const f=await createFixture(probe,'death',100);const initial={...f.actor.location};let paid;
   for(let n=0;n<700;n++){f.workforce.tick();const items=marked(f.actor.getComponent('minecraft:inventory').container,f.id);if(items.length===1&&Math.hypot(f.actor.location.x-initial.x,f.actor.location.z-initial.z)>6){paid=items[0];break;}await tick();}
   intact(paid,f.id);const volume=around(f.actor.location);snapshot('tailor_death_before',f.dimension,volume,{x:volume.x+2,y:volume.y+3,z:volume.z+2},true);const death={x:Math.floor(f.actor.location.x),y:Math.floor(f.actor.location.y),z:Math.floor(f.actor.location.z)};
   // Test equipment catches actual native drops. It never creates/mirrors cargo.
   const hoppers=[];for(let x=-1;x<=1;x++)for(let z=-1;z<=1;z++){const p={x:death.x+x,y:death.y-1,z:death.z+z};f.set(p,'minecraft:hopper');hoppers.push(p);}
   check(f.actor.kill(),'Native worker kill must actually succeed');let recovered,observedDrop=false;
   for(let n=0;n<160;n++){
    f.workforce.tick();const candidates=[];let nativeDrops=0;
    for(const at of hoppers){const inv=f.dimension.getBlock(at)?.getComponent('minecraft:inventory')?.container;if(inv)candidates.push(...marked(inv,f.id));}
    for(const entity of f.dimension.getEntities({type:'minecraft:item',location:death,maxDistance:6})){const item=entity.getComponent('minecraft:item')?.itemStack;if(item?.getDynamicProperty('living_villages:tailor_batch')===f.id){intact(item,f.id);observedDrop=true;nativeDrops++;}}
    check(candidates.length+nativeDrops<=1,'Worker death cannot duplicate paid carrier');if(candidates.length===1&&!world.getEntity(f.actor.id)?.isValid){recovered=candidates[0];break;}await tick();
   }
   intact(recovered,f.id);snapshot('tailor_death_after',f.dimension,{x:death.x-1,y:death.y-1,z:death.z-1},{x:death.x+1,y:death.y-1,z:death.z+1},false);check(!f.from.getItem(0)&&!f.to.getItem(0),'No debit refund or phantom destination admission after death');
   for(let n=0;n<12;n++){f.workforce.tick();await tick();}check(f.workforce.services.records.get(f.id).state==='prepared','Dead worker order must retain custody status, never invent completion');check(!f.from.getItem(0)&&!f.to.getItem(0),'Dead staff order cannot replay goods or inputs');
   return {actual_native_drop_observed:observedDrop,native_hopper_recovery:true,unchanged_paid_metadata:true,unchanged_unused_inputs:true,duplicate_or_replacement:false,order:'Retained/paused for original dead staff; no spawned replacement'};
  });
 }
}
