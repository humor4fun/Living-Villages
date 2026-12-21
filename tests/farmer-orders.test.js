import {createWorkerStores} from '../packs/living_villages_bp/scripts/worker-stores.js';
import {nativeInventory} from './native-inventory-fixture.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {workerFixture,SupplyItem,BlockPermutation,world} from './worker-fixtures.mjs';
import {cropPlan,requestCropPlan,farmerReserves,validateCropPlan} from '../packs/living_villages_bp/scripts/farmer-plan.js';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';

function field(crops=['wheat'],quota=2){
 const s=workerFixture(),site={x:10,y:64,z:10};
 nativeInventory(s.r,s.actor.inventory,'pack');
 const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);s.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at);if(type==='living_villages:farmer_custody')nativeInventory(s.r,e.inventory,'custody');return e;};
 const depot={x:8,y:64,z:10};nativeInventory(s.r,s.chest(depot),'depot');
 s.v.completed=[{id:'house_farmhouse',variant:'low',origin:{x:0,y:63,z:0}}];
 const home=housingSlots(s.v.completed)[0];const bed={x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};s.read(bed).setType('minecraft:bed');s.read({...bed,z:bed.z+1}).setType('minecraft:bed');
 s.v.residents=[{id:s.job.id,kind:'custom',role:'farmer',home:{building:home.building,bed:home.bed}}];
 s.give('iron_hoe');s.give('wheat_seeds',24);s.give('carrot',24);
 s.read({x:12,y:63,z:12}).setType('minecraft:water');
 for(let x=10;x<15;x++)for(let z=10;z<15;z++)if(x!==12||z!==12)s.read({x,y:63,z}).setType('minecraft:farmland');
 s.r.dimension.getBlock=(original=>p=>{const b=original(p);Object.defineProperty(b.permutation,'getState',{value:k=>b.permutation.getAllStates()[k],configurable:true});return b;})(s.r.dimension.getBlock);
 s.put({...s.job,store:depot,role:'farmer',cropPlan:cropPlan(crops,quota,24,false),task:{kind:'farm',site,crop:'wheat',cursor:0,irrigated:true}});
 s.storesFactory=()=>createWorkerStores({...s.api,ItemStack:class{constructor(){throw Error('Recovery must never reconstruct an ItemStack');}},getJob:id=>s.records.get(id)});
 s.step=()=>s.production.farm(s.records.get(s.job.id),s.v,s.actor,100);
 s.grow=(at=site,crop='wheat',growth=7)=>s.read(at).setPermutation(BlockPermutation.resolve('minecraft:'+crop,{growth}));
 s.r.loot=()=>[new SupplyItem('minecraft:wheat',2),new SupplyItem('minecraft:wheat_seeds',3)];
 return s;
}
const count=(s,id)=>{let count=0;for(let n=0;n<s.actor.inventory.size;n++){const item=s.actor.inventory.getItem(n);if(item?.typeId==='minecraft:'+id)count+=item.amount;}return count;};
test('Farmer orders: native mature loot counts quota and drains without destroying foreign crops',()=>{
 const s=field(['wheat','carrot']);s.grow();s.grow({x:10,y:64,z:11},'wheat',2);s.grow({x:10,y:64,z:12},'potatoes',7);
 s.step();assert.equal(count(s,'wheat'),2);assert.equal(count(s,'wheat_seeds'),27);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:air');
 s.step();assert.equal(s.records.get(s.job.id).task.crop,'wheat');assert.equal(s.read({x:10,y:64,z:11}).permutation.getState('growth'),2);
 s.grow({x:10,y:64,z:11});s.put({...s.records.get(s.job.id),task:{...s.records.get(s.job.id).task,cursor:1}});s.step();s.step();
 const j=s.records.get(s.job.id);assert.equal(j.task.crop,'carrot');assert.equal(j.cropPlan.completed,1);assert.equal(j.cropPlan.progress,0);assert.equal(s.read({x:10,y:64,z:12}).typeId,'minecraft:potatoes');
 s.step();assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:carrots');assert.equal(count(s,'carrot'),23);
});
test('Farmer orders: configuration drains the legacy crop before a different planting order',()=>{
 const s=field(['carrot']);s.grow();s.put(requestCropPlan({...s.records.get(s.job.id),cropPlan:undefined},cropPlan(['carrot'],24,32,true)));
 s.step();assert.equal(s.records.get(s.job.id).cropPlan.progress,0);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:air');s.step();assert.equal(s.records.get(s.job.id).task.crop,'carrot');
 assert.deepEqual(farmerReserves(s.records.get(s.job.id)),{carrot:32});
});
test('Farmer orders: no hoe, no home, broken irrigation and protected plot leave crops intact',()=>{
 for(const mode of ['hoe','home','water']){const s=field();s.grow();if(mode==='hoe')s.actor.inventory.setItem(0,undefined);if(mode==='home')s.v.residents[0].home=null;if(mode==='water')s.read({x:12,y:63,z:12}).setType('minecraft:stone');assert.throws(s.step,/hoe|tool|home|irrigation/);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:wheat');assert.equal(count(s,'wheat'),0);}
});
test('Farmer orders: blocked output fails before native harvest or supply consumption',()=>{
 const s=field();s.grow();for(let n=3;n<16;n++)s.give('cobblestone',64,n);s.give('cobblestone',64,2);assert.throws(s.step,/full/);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:wheat');assert.equal(count(s,'wheat_seeds'),24);
});
test('Farmer orders: completed native harvest persists once across a fresh workforce load',()=>{
 const s=field();s.grow();s.step();const j=s.records.get(s.job.id);world.setDynamicProperty('living_villages:worker_'+j.id,JSON.stringify(j));
 const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();assert.equal(w.records.get(j.id).cropPlan.progress,2);assert.equal(w.records.get(j.id).pending,null);assert.equal(count(s,'wheat'),2);
});
test('Farmer orders: finite order completes only after natural drain; repeat resumes a fresh cycle',()=>{
 for(const repeat of [false,true]){const s=field();s.put({...s.records.get(s.job.id),cropPlan:{...s.records.get(s.job.id).cropPlan,repeat}});s.grow();s.step();s.step();const p=s.records.get(s.job.id).cropPlan;assert.equal(p.completed,1);assert.equal(p.done,!repeat);if(!repeat)assert.throws(s.step,/Completed/);else {s.step();assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:wheat');}}
});
test('Farmer orders: reserves include every rotation crop and the crop still draining',()=>{
 const p=cropPlan(['carrot','potato'],64,32,true);assert.deepEqual(farmerReserves({cropPlan:p,task:{crop:'wheat'}}),{carrot:32,potato:32,wheat_seeds:32});
 for(const patch of [{reserve:-1},{reserve:65},{quota:0},{crops:['wheat','wheat']},{index:2},{progress:-1}])assert.throws(()=>validateCropPlan({...p,...patch}));
});
test('Farmer orders: active delivery and changed public seed counts revalidate at the native service boundary',()=>{
 const s=field(),source={x:1,y:64,z:1},destination={x:3,y:64,z:1};s.chest(source,[['wheat_seeds',24]]);s.chest(destination);
 const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.api.put({...s.records.get(s.job.id),store:source});w.configure(s.v,{enabled:true,automatic:false,upgrades:false,public:[destination]});
 const o={id:'seed-export',village:s.v.id,staff:s.job.id,role:'farmer',service:'native_delivery',definition:1,source,destination,slot:0};w.services.enqueue(o);w.services.step(o.id);
 assert.match(w.services.records.get(o.id).reason,/Keep 24 planting items/);assert.equal(s.stores.container(source).getItem(0).amount,24);
});

test('Farmer orders: paused service tail fences actual workforce harvest until resolved',()=>{
 for(const resolved of ['completed','cancelled']){
  const s=field();s.grow();s.actor.location={x:10.5,y:64,z:10.5};
  const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.api.put(s.records.get(s.job.id));w.configure(s.v,{enabled:true,automatic:false,upgrades:false});
  const o={version:1,id:'farmer-tail',village:s.v.id,staff:s.job.id,role:'farmer',service:'native_delivery',definition:1,source:s.records.get(s.job.id).store,destination:{x:8,y:64,z:8},slot:0,progress:0,state:'paused',reason:'Retained uncertain native handoff'};
  w.services.records.set(o.id,o);
  const before=JSON.stringify(w.records.get(s.job.id));
  for(let n=0;n<8;n++)w.tick();
  assert.equal(JSON.stringify(w.records.get(s.job.id)),before);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:wheat');assert.equal(count(s,'wheat'),0);assert.match(w.statuses.get(s.job.id),/Assigned to a service order/);
  assert.equal(s.v.residents[0].role,'farmer','Automatic mayor election also respects paused field-service fence');
  s.v.residents[0].manualRole=true;
  w.services.records.set(o.id,{...o,state:resolved});
  for(let n=0;n<8;n++)w.tick();
  assert.notEqual(JSON.stringify(w.records.get(s.job.id)),before,'Resolved service releases field production');assert.equal(count(s,'wheat'),2);
 }
});

test('Farmer controls: Mayor wizard configures an existing field without clearing crops',async()=>{
 const {createWorkforceUI}=await import('../packs/living_villages_bp/scripts/workforce-ui.js');
 const s=field();s.grow();s.v.residents[0].name='Rowan';
 const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.api.put({...s.records.get(s.job.id),cropPlan:undefined});
 const selections=[0,0,7,0,1,0,0,0,0],titles=[];
 class Form{title(t){titles.push(t);return this;}body(){return this;}button(){return this;}async show(){assert(selections.length,'unexpected form');return {canceled:false,selection:selections.shift()};}}
 const ui=createWorkforceUI({world,system:s.api.system,ActionFormData:Form,workforce:w,getVillages:()=>[s.v]});await ui.menu(s.r.player(),s.v);
 const j=w.records.get(s.job.id);assert.deepEqual(j.cropPlan.crops,['wheat','carrot']);assert.equal(j.cropPlan.reserve,24);assert(j.task.draining);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:wheat');assert.equal(selections.length,0);assert(titles.includes('Harvest-cycle rotation'));
});

// Restart reconstruction copies actual native stacks independently from saved
// worker/receipt JSON. No item is reconstructed from pending slot after-images.
function restart(s,saved=s.records.get(s.job.id)){
 const remake=(inv,label)=>{const slots=new Map();for(let n=0;n<inv.size;n++)if(inv.getItem(n))slots.set(n,inv.getItem(n));return nativeInventory(s.r,{size:inv.size,getItem:n=>slots.get(n)?.clone(),setItem(n,item){if(item)slots.set(n,item.clone());else slots.delete(n);}},label);};
 s.actor.inventory=remake(s.actor.inventory,'pack');
 for(const e of [...s.r.entities])if(e.typeId==='living_villages:farmer_custody'&&e.isValid){const fresh={...e,props:structuredClone(e.props),inventory:remake(e.inventory,'custody')};fresh.getComponent=k=>k==='minecraft:inventory'?{container:fresh.inventory}:undefined;e.isValid=false;fresh.isValid=true;s.r.entities.push(fresh);}
 const factory=s.storesFactory;
 s.stores=factory();s.api.stores=s.stores;s.records.set(s.job.id,structuredClone(saved));return s.records.get(s.job.id);
}
const carrier=s=>s.r.entities.findLast(e=>e.isValid&&e.typeId==='living_villages:farmer_custody');
const owned=(s,type)=>{const e=carrier(s);if(!e)return 0;const phase=JSON.parse(e.getDynamicProperty('living_villages:farmer_batch')).phase;if(!['world','spending','credit'].includes(phase))return 0;let n=0;for(let i=27;i<54;i++){const item=e.inventory.getItem(i);if(item?.typeId==='minecraft:'+type)n+=item.amount;}return n;};
function recoverAll(s,job=s.records.get(s.job.id)){
 for(let n=0;n<8&&job.pending;n++)job=s.stores.recover(job);
 assert.equal(job.pending,null);return job;
}
function assertHarvestOwner(s){
 const paid=s.read({x:10,y:64,z:10}).typeId==='minecraft:air';
 if(paid)assert.equal(count(s,'wheat')+owned(s,'wheat'),2,'AIR must retain exactly one actual native harvest owner');
 else assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:wheat');
}

test('Farmer custody: every before/after native inventory boundary retains crop or native paid harvest through restart',()=>{
 const baseline=field();baseline.grow();let operations=0;baseline.r.nativeHook=event=>{if(!event.after)operations++;};baseline.step();assert(operations>=6);
 for(let target=1;target<=operations;target++)for(const after of [false,true]){
  const s=field();s.grow();let current=0,fired=false;
  s.r.nativeHook=event=>{if(!event.after)current++;if(!fired&&current===target&&event.after===after){fired=true;throw Error('Injected native boundary');}};
  try{s.step();}catch(error){assert.match(error.message,/Injected/);}assert(fired);s.r.nativeHook=undefined;assertHarvestOwner(s);
  const saved=JSON.parse(world.getDynamicProperty('test-worker:'+s.job.id));const job=restart(s,saved);recoverAll(s,job);
  if(s.read({x:10,y:64,z:10}).typeId==='minecraft:wheat')s.step();
  assert.equal(count(s,'wheat'),2,'one native loot batch, no loss/replay');assert.equal(count(s,'wheat_seeds'),27);assert.equal(owned(s,'wheat'),0);
  s.stores.reconcileFarmer();s.stores.reconcileFarmer();assert.equal(count(s,'wheat'),2);
 }
});

test('Farmer custody: first output failure retains native wheat, reload delivers despite player field/slot edits',()=>{
 const s=field();s.grow();let fired=false;
 s.r.nativeHook=event=>{if(!fired&&event.label==='custody'&&event.name==='moveItem'&&!event.after){fired=true;throw Error('First output failed');}};
 assert.throws(s.step,/First output/);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:air');assert.equal(count(s,'wheat'),0);assert.equal(owned(s,'wheat'),2);
 s.r.nativeHook=undefined;s.give('diamond',5,1);s.read({x:10,y:64,z:10}).setType('minecraft:stone');
 recoverAll(s,restart(s));assert.equal(count(s,'wheat'),2);assert.equal(count(s,'diamond'),5);assert.equal(count(s,'wheat_seeds'),27);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:stone');
});

test('Farmer custody: native third-recipient pickup plus ABA public replacement never authorizes replay after restart',()=>{
 const s=field();s.grow();let credits=0;
 s.r.nativeHook=event=>{if(event.label==='custody'&&event.name==='moveItem'&&event.after&&++credits===2)throw Error('After final native credit');};
 assert.throws(s.step,/After final/);const pending=structuredClone(s.records.get(s.job.id));assert.equal(count(s,'wheat'),2);assert.equal(owned(s,'wheat'),0);s.r.nativeHook=undefined;
 const third=nativeInventory(s.r,s.chest({x:6,y:64,z:10}),'third');let wheatSlot;for(let i=0;i<16;i++)if(s.actor.inventory.getItem(i)?.typeId==='minecraft:wheat')wheatSlot=i;
 s.actor.inventory.moveItem(wheatSlot,0,third);s.give('wheat',7,wheatSlot);
 // Actual native recipient storage survives independently of the old worker projection.
 const recipient=third.getItem(0);recoverAll(s,restart(s,pending));s.stores.recover(pending);s.stores.reconcileFarmer();
 assert.equal(count(s,'wheat'),7);assert.equal(third.getItem(0).amount,recipient.amount);assert.equal(recipient.amount,2);assert.equal(s.records.get(s.job.id).cropPlan.progress,2);
});

test('Farmer custody: dead or unloaded staff and full public depot preserve native batch until space returns',()=>{
 for(const dead of [false,true]){
  const s=field();s.grow();s.r.nativeHook=event=>{if(event.label==='custody'&&event.name==='moveItem'&&!event.after)throw Error('Credit interruption');};assert.throws(s.step,/Credit interruption/);s.r.nativeHook=undefined;
  const dropped=[];if(dead){for(let n=0;n<16;n++)if(s.actor.inventory.getItem(n))dropped.push(s.actor.inventory.getItem(n));s.actor.isValid=false;s.v.residents=[];}
  else {s.r.unloadedEntities=new Set([s.job.id]);s.actor.isValid=false;}
  const depot=s.stores.container(s.records.get(s.job.id).store);for(let n=0;n<27;n++)depot.setItem(n,new SupplyItem('minecraft:cobblestone',64));
  restart(s);s.stores.reconcileFarmer();assert.equal(owned(s,'wheat'),2);assert.equal(depot.getItem(0).typeId,'minecraft:cobblestone');
  depot.setItem(0,undefined);depot.setItem(1,undefined);s.stores.reconcileFarmer();
  assert.equal(depot.getItem(0).typeId,'minecraft:wheat_seeds');assert.equal(depot.getItem(0).amount,27);assert.equal(depot.getItem(1).typeId,'minecraft:wheat');assert.equal(depot.getItem(1).amount,2);assert.equal(owned(s,'wheat'),0);
  s.stores.reconcileFarmer();assert.equal(depot.getItem(1).amount,2);assert(dropped.every(i=>i.typeId!=='minecraft:wheat_seeds'));
 }
});

test('Farmer custody: unloaded carrier waits, then recovers native stacks without constructing items from JSON',()=>{
 const s=field();s.grow();s.r.nativeHook=event=>{if(event.label==='custody'&&event.name==='moveItem'&&!event.after)throw Error('Before credit');};assert.throws(s.step,/Before credit/);s.r.nativeHook=undefined;
 const e=carrier(s);s.r.unloadedEntities=new Set([e.id]);assert.throws(()=>s.stores.recover(s.records.get(s.job.id)),/Load/);assert.equal(owned(s,'wheat'),2);
 s.r.unloadedEntities.clear();recoverAll(s,restart(s));assert.equal(count(s,'wheat'),2);
});

test('Farmer custody: native crop writes failing before/after retain harvest and recover with no JSON output decoder',()=>{
 for(const after of [false,true]){
  const s=field();s.grow();const original=s.r.dimension.getBlock.bind(s.r.dimension);let fired=false;
  s.r.dimension.getBlock=at=>{const b=original(at),write=b.setPermutation.bind(b);b.setPermutation=value=>{if(!fired&&at.x===10&&at.y===64&&at.z===10){fired=true;if(!after)throw Error('Before native field write');write(value);throw Error('After native field write');}return write(value);};return b;};
  try{s.step();}catch(error){assert.match(error.message,/Before native field/);}assert(fired);assertHarvestOwner(s);recoverAll(s,restart(s));
  if(s.read({x:10,y:64,z:10}).typeId==='minecraft:wheat')s.step();
  assert.equal(count(s,'wheat'),2);assert.equal(count(s,'wheat_seeds'),27);assert.equal(owned(s,'wheat'),0);
 }
});

test('Farmer custody: interrupted water bucket and hoe transformations retain actual tools and supplies',()=>{
 for(const kind of ['water','hoe'])for(const after of [false,true]){
  const s=field(['wheat'],24);if(kind==='water'){s.read({x:12,y:63,z:12}).setType('minecraft:dirt');s.put({...s.records.get(s.job.id),task:{...s.records.get(s.job.id).task,irrigated:false}});s.give('water_bucket',1,4);}else s.read({x:10,y:63,z:10}).setType('minecraft:dirt');
  let fired=false;s.r.nativeHook=e=>{if(!fired&&e.label==='custody'&&e.name==='moveItem'&&e.after===after){fired=true;throw Error('Output boundary');}};
  assert.throws(s.step,/Output boundary/);assert(fired);s.r.nativeHook=undefined;recoverAll(s,restart(s));
  if(kind==='water'){assert.equal(s.read({x:12,y:63,z:12}).typeId,'minecraft:water');assert.equal(count(s,'bucket'),1);assert.equal(count(s,'water_bucket'),0);}
  else {assert.equal(s.read({x:10,y:63,z:10}).typeId,'minecraft:farmland');let hoes=[];for(let n=0;n<16;n++){const item=s.actor.inventory.getItem(n);if(item?.typeId==='minecraft:iron_hoe')hoes.push(item);}assert.equal(hoes.length,1);assert.equal(hoes[0].damage,1);}
 }
});

test('Farmer custody: carrier sequence reuse defeats a stale older pending batch without changing newer crop orders',()=>{
 const s=field();s.grow();let outputs=0;s.r.nativeHook=e=>{if(e.label==='custody'&&e.name==='moveItem'&&e.after&&++outputs===2)throw Error('After credit');};assert.throws(s.step,/After credit/);const stale=structuredClone(s.records.get(s.job.id));s.r.nativeHook=undefined;recoverAll(s);
 const owner=carrier(s).id;s.put(requestCropPlan(s.records.get(s.job.id),cropPlan(['carrot'],24,24,false)));s.step();s.step();
 const latest=s.records.get(s.job.id);assert.equal(latest.farmReceipt,2);assert.equal(count(s,'carrot'),23);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:carrots');
 s.stores.recover(stale);assert.equal(s.records.get(s.job.id).farmReceipt,2);assert.deepEqual(s.records.get(s.job.id).cropPlan.crops,['carrot']);assert.equal(count(s,'wheat'),2);assert.equal(carrier(s).id,owner);assert.equal(s.r.entities.filter(e=>e.isValid&&e.typeId==='living_villages:farmer_custody').length,1);
});

test('Farmer custody: failure before/after final worker receipt write cannot replay already delivered native output',()=>{
 for(const after of [false,true]){
  const s=field();s.grow();const original=world.setDynamicProperty;let fired=false;
  world.setDynamicProperty=(key,value)=>{if(!fired&&key==='test-worker:'+s.job.id&&value){const job=JSON.parse(value);if(job.pending===null&&job.cropPlan?.progress===2){fired=true;if(after)original(key,value);throw Error('Final worker receipt failed');}}return original(key,value);};
  try{assert.throws(s.step,/Final worker receipt/);}finally{world.setDynamicProperty=original;}
  assert(fired);assert.equal(count(s,'wheat'),2);assert.equal(owned(s,'wheat'),0);
  recoverAll(s,restart(s));s.stores.reconcileFarmer();assert.equal(count(s,'wheat'),2);assert.equal(s.records.get(s.job.id).farmReceipt,1);
 }
});

test('Farmer custody: staff death after partial credit preserves dropped native seeds and delivers only the remaining native wheat',()=>{
 const s=field();s.grow();let failed=false;s.r.nativeHook=e=>{if(!failed&&e.label==='custody'&&e.name==='moveItem'&&e.after){failed=true;throw Error('After seed credit');}};assert.throws(s.step,/After seed credit/);s.r.nativeHook=undefined;
 assert.equal(count(s,'wheat_seeds'),27);assert.equal(owned(s,'wheat'),2);
 const dropped=nativeInventory(s.r,s.chest({x:6,y:64,z:12}),'actual-death-drops');let seedSlot;for(let n=0;n<16;n++)if(s.actor.inventory.getItem(n)?.typeId==='minecraft:wheat_seeds')seedSlot=n;
 s.actor.inventory.moveItem(seedSlot,0,dropped);s.actor.isValid=false;s.v.residents=[];
 restart(s);s.stores.reconcileFarmer();s.stores.reconcileFarmer();const depot=s.stores.container(s.records.get(s.job.id).store);
 assert.equal(dropped.getItem(0).amount,27);assert.equal(depot.getItem(0).typeId,'minecraft:wheat');assert.equal(depot.getItem(0).amount,2);assert.equal(depot.getItem(1),undefined);assert.equal(owned(s,'wheat'),0);
});
