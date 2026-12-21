// Authored BDS acceptance entry. NOT wired/admitted/executed by source/mock tests.
// A future reviewed private probe must copy the exact production script closure
// beside this entry and load both real packs. No mocked ItemStack/Container/AI.
import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {createWorkforce} from '../../packs/living_villages_bp/scripts/workforce-runtime.js';
import {tailorDestinations,sealTailorDestination} from '../../packs/living_villages_bp/scripts/tailor-delivery.js';
import {workplacesFor} from '../../packs/living_villages_bp/scripts/jobs.js';
import {housingSlots} from '../../packs/living_villages_bp/scripts/housing.js';
const check=(value,text)=>{if(!value)throw Error(text);};
const tick=()=>new Promise(resolve=>system.runTimeout(resolve,1));
const inventory=item=>item.getComponent('minecraft:inventory')?.container;
export async function run(probe){
 await route(probe,'arrival','tailor_native_pickup_walk_sealed_arrival_and_collection_no_replay',0);
 await route(probe,'reload','tailor_native_reinit_and_replacement_require_explicit_endpoint_reapproval',100);
 await route(probe,'full','tailor_native_full_destination_retains_paid_transit_batch',200);
 await route(probe,'cancel','tailor_native_transit_cancellation_physically_returns_paid_carrier',300);
}
async function route(probe,mode,name,offset){
 await probe.case(name,async()=>{
  const dimension=world.getDimension('overworld'),origin={x:offset,y:100,z:0};
  const at=(p,x=0,y=0,z=0)=>({x:p.x+x,y:p.y+y,z:p.z+z});
  const set=(p,id)=>dimension.getBlock(p).setPermutation(BlockPermutation.resolve(id));
  // Private, separately admitted disposable world only. Never a player world.
  const buildings=[{id:'tailor',variant:'workshop_home',origin,decorVersion:0},{id:'doctor',variant:'clinic',origin:at(origin,30),decorVersion:3}];
  const v={id:'tailor-native-delivery-'+mode,name:'Native route fixture',palette:{wood:'oak'},center:origin,completed:buildings,residents:[]};
  const site=workplacesFor(buildings[0]).find(s=>s.role==='tailor'),stand=at(origin,site.x,site.y,site.z),loom=at(origin,site.station.x,site.station.y,site.station.z);
  const target=tailorDestinations(v).find(d=>d.kind==='clinic');check(target,'Real clinic catalog container required');
  const source=at(origin,0,site.y,2);
  for(let x=-2;x<=60;x++)for(let z=-5;z<=30;z++){set(at(origin,x,site.y-1,z),'minecraft:stone');set(at(origin,x,site.y,z),'minecraft:air');set(at(origin,x,site.y+1,z),'minecraft:air');}
  set(loom,'minecraft:loom');const home=housingSlots(buildings)[0];const bed={x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};set(bed,'minecraft:bed');set(at(bed,0,0,1),'minecraft:bed');
  for(const p of [source,target.at]){set(p,'minecraft:barrel');for(const [x,z]of [[1,0],[-1,0],[0,1],[0,-1]]){set(at(p,x,-1,z),'minecraft:stone');set(at(p,x,0,z),'minecraft:air');set(at(p,x,1,z),'minecraft:air');}}
  const actor=dimension.spawnEntity('living_villages:resident',{x:stand.x+.5,y:stand.y,z:stand.z+.5});actor.triggerEvent('living_villages:job_tailor');
  v.residents.push({id:actor.id,kind:'custom',role:'tailor',home:{building:'tailor:workshop_home',bed:home.bed},work:{building:'tailor:workshop_home',slot:site.slot}});
  const make=()=>createWorkforce({world,system,ItemStack,BlockPermutation,getVillages:()=>[v],save:()=>{},roads:{all:()=>[]},protectedAt:()=>false});let workforce=make();workforce.init();workforce.configure(v,{enabled:true,automatic:false});const job=workforce.getJob(v,v.residents[0]);workforce.api.put({...job,store:source});
  const from=workforce.stores.container(source);let to=workforce.stores.container(target.at);
  const carrier=new ItemStack('living_villages:tailor_carrier');carrier.nameTag='Native route owner';carrier.setDynamicProperty('foreign:opaque','retained');
  const cargo=inventory(carrier);check(cargo,'Real native carrier inventory API required');check(!cargo.addItem(new ItemStack('minecraft:blue_wool',6)),'Native wool fits');check(!cargo.addItem(new ItemStack('minecraft:stick')),'Native stick fits');check(!cargo.addItem(new ItemStack('minecraft:black_dye')),'Native dye fits');const keepsake=new ItemStack('minecraft:blue_wool',2);keepsake.nameTag='Unspent native wool';check(!cargo.addItem(keepsake),'Native keepsake fits');from.setItem(0,carrier);
  to.setItem(26,new ItemStack('living_villages:tailor_carrier'));const seal=sealTailorDestination(to,26,'seal:'+mode+':'+probe.identity.probe_uuid);
  const id='tailor:'+mode+':'+probe.identity.probe_uuid;workforce.services.enqueue({id,village:v.id,staff:actor.id,role:'tailor',service:'tailor_commission',definition:1,source,destination:target.at,slot:0,commission:{kind:'banner',color:'blue',pattern:'black_border'},delivery:{...target,seal}});workforce.services.approveDelivery(id);
  let picked=false,walked=false,challenged=false,fullObserved=false,finished=false;const initial={...actor.location};
  try{
   for(let n=0;n<1600;n++){
    workforce.tick();const bag=actor.getComponent('minecraft:inventory').container;
    if(Array.from({length:bag.size},(_,i)=>bag.getItem(i)).some(i=>i?.getDynamicProperty('living_villages:tailor_batch')===id)){picked=true;check(!from.getItem(0),'Single native source debit');}
    if(Math.hypot(actor.location.x-initial.x,actor.location.z-initial.z)>6)walked=true;
    if(picked&&!challenged&&mode==='reload'){
     challenged=true;workforce=make();workforce.init();workforce.tick();check(/Reapprove/.test(workforce.services.records.get(id).reason),'Script reinit cannot automatically adopt old endpoint');workforce.services.approveDelivery(id);
     const marker=to.getItem(26);set(target.at,'minecraft:air');set(target.at,'minecraft:barrel');to=workforce.stores.container(target.at);to.setItem(26,marker);workforce.tick();check(/Reapprove/.test(workforce.services.records.get(id).reason),'Portable marker cannot silently approve replaced container');workforce.services.approveDelivery(id);
    }
    if(picked&&!challenged&&mode==='full'){challenged=true;for(let slot=0;slot<26;slot++)to.setItem(slot,new ItemStack('minecraft:stone',64));}
    if(picked&&walked&&!challenged&&mode==='cancel'){challenged=true;workforce.services.cancel(id);}
    const order=workforce.services.records.get(id);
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
  }finally{if(finished)actor.remove(); /* Preserve failed world/native inventories for inspection. */}
 });
}
