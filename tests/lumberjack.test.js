import test from 'node:test';
import assert from 'node:assert/strict';
import {nativeInventory} from './native-inventory-fixture.mjs';
import {workerFixture,SupplyItem,BlockPermutation,world} from './worker-fixtures.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {validateWorker} from '../packs/living_villages_bp/scripts/worker-validation.js';
import {createWorkerProduction} from '../packs/living_villages_bp/scripts/worker-production.js';
import {createWorkerStores} from '../packs/living_villages_bp/scripts/worker-stores.js';

const root={x:20,y:64,z:20},store={x:10,y:64,z:10};
function stand(){
 const s=workerFixture();
 nativeInventory(s.r,s.actor.inventory,'bag');
 const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);
 s.r.dimension.spawnEntity=(type,at)=>{
  const e=spawn(type,at);
  if(type==='living_villages:farmer_custody')nativeInventory(s.r,e.inventory,'custody');
  return e;
 };
 const depot=nativeInventory(s.r,s.chest(store),'depot');
 s.v.completed=[{id:'house_farmhouse',variant:'low',origin:{x:0,y:63,z:0}}];
 const home=housingSlots(s.v.completed)[0];
 const bed={x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};
 s.read(bed).setType('minecraft:bed');
 s.read({...bed,z:bed.z+1}).setType('minecraft:bed');
 s.v.residents=[{id:s.job.id,kind:'custom',role:'lumberjack',home:{building:home.building,bed:home.bed}}];
 s.put({...s.job,role:'lumberjack',store});
 Object.assign(s.api,{approach:p=>({...p,x:p.x-1}),sourceAddresses:()=>[s.bag,store]});
 s.give('iron_axe');
 const at=(x,y,z)=>({x:20+x,y:64+y,z:20+z});
 for(let y=0;y<4;y++)s.read(at(0,y,0)).setType('minecraft:oak_log');
 for(let x=-2;x<=2;x++)for(let z=-2;z<=2;z++)for(let y=2;y<=4;y++)
  if(x||z||y===4)s.read(at(x,y,z)).setPermutation(BlockPermutation.resolve('minecraft:oak_leaves',{persistent_bit:false}));
 s.r.loot=(p,axe)=>{
  assert.equal(axe.typeId,'minecraft:iron_axe');
  return p.typeId.endsWith('_log')?[new SupplyItem(p.typeId)]:[];
 };
 const job=()=>s.records.get(s.job.id);
 const assign=()=>s.production.assignTree(job(),s.v,root);
 const step=()=>s.production.lumber(job(),s.v,s.actor,100);
 const restart=()=>{
  const stores=createWorkerStores({...s.api,getJob:id=>s.records.get(id)});
  const saved=JSON.parse(JSON.stringify(job()));
  validateWorker(saved);
  s.put(saved);
  if(saved.pending)stores.recover(saved);
 };
 return {...s,depot,at,job,assign,step,restart};
}

test('Marked tree: real native logs, leaf blocks, one axe use, carry, walk and deliver once',()=>{
 const s=stand();
 assert.throws(s.step,/mark one natural tree/);
 s.assign();
 s.v.residents.push({...s.v.residents[0],id:"other"});
 assert.throws(()=>s.production.assignTree({...s.job(),id:'other',task:null},s.v,root),/crew/);
 s.restart();
 s.step();
 assert.match(s.read(root).typeId,/oak_stump/);
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
 assert.equal(s.actor.inventory.getItem(0).damage,1);
 assert.equal(s.depot.getItem(0),undefined);
 s.restart();
 for(let i=0;i<6&&s.job().timberDelivery;i++)s.step();
 assert.equal(s.stores.counts([store])['minecraft:oak_log'],3);
 assert.equal(s.stores.counts([store])['minecraft:oak_leaves'],73);
 assert.throws(s.step,/stump/);
 assert.equal(s.job().renewal.species,'oak');
});

test('Marked tree: stock, living staff, edits, protected faces and unsupported crowns pause the whole order',()=>{
 for(const mode of ['axe','bed','staff','placed','barrel','site','attachment','oversize','full','pack','loot','changed','unloaded']){
  const s=stand();
  s.assign();
  const trunk=s.at(0,2,0);
  switch(mode){
   case 'axe':s.actor.inventory.setItem(0);break;
   case 'bed':s.v.residents[0].home=null;break;
   case 'staff':s.actor.isValid=false;break;
   case 'placed':s.api.placedAt=p=>p.y===66;break;
   case 'barrel':s.read(s.at(1,1,0)).setType('minecraft:barrel');break;
   case 'site':s.api.protect=p=>p.x===20;break;
   case 'attachment':s.read(s.at(1,1,0)).setType('minecraft:bee_nest');break;
   case 'oversize':s.read(s.at(3,3,0)).setType('minecraft:oak_leaves');break;
   case 'full':for(let n=0;n<s.depot.size;n++)s.depot.setItem(n,new SupplyItem('minecraft:stone',64));break;
   case 'pack':for(let n=1;n<16;n++)s.give('stone',64,n);break;
   case 'loot':s.r.loot=()=>undefined;break;
   case 'changed':s.read(trunk).setPermutation(BlockPermutation.resolve('minecraft:oak_log',{pillar_axis:'x'}));break;
   case 'unloaded':s.r.unloaded=new Set(['20,66,20']);break;
  }
  const edits=s.r.edits;
  assert.throws(s.step,Error,mode);
  assert.equal(s.r.edits,edits,mode);
  assert.equal(s.stores.counts([store])['minecraft:oak_log'],undefined);
  assert.equal(s.job().pending,null);
 }
});

test('Marked tree: interruption halfway through the crown retains one native batch across reload',()=>{
 const s=stand();
 s.assign();
 s.r.failEditAt=s.r.edits+4;
 assert.throws(s.step,/Injected/);
 assert.ok(s.job().pending.nativeFarmer);
 s.restart();
 s.restart();
 assert.match(s.read(root).typeId,/oak_stump/);
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
 assert.equal(s.actor.inventory.getItem(0).damage,1);
});

test('Commissioned survey, overlapping officials and legacy jobs cannot authorize a marked tree twice',()=>{
 const s=stand();
 s.v.clearing={state:'review'};
 assert.throws(s.assign,/Builder/);
 delete s.v.clearing;
 s.assign();
 const signed=s.job();
 s.v.clearing={state:'approved'};
 assert.throws(s.step,/Builder/);
 delete s.v.clearing;
 s.put({...signed,task:{...signed.task,assigned:undefined}});
 assert.throws(s.step,/old survey/);
 s.put(signed);
 s.step();
 assert.throws(()=>s.production.lumber(signed,s.v,s.actor,120));
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
 assert.equal(s.actor.inventory.getItem(0).damage,1);
});

test('Haul waits through a full store. A supplied Arborist must find the original root free',()=>{
 const s=stand();
 s.assign();
 s.step();
 for(let n=0;n<s.depot.size;n++)s.depot.setItem(n,new SupplyItem("minecraft:stone",64));
 assert.throws(s.step,/full|slot/);
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
 const bag=s.r.dimension.spawnEntity('living_villages:resident',{x:19,y:64,z:20});
 const planter={...s.job,id:bag.id,role:"arborist",store};
 const items=[];
 bag.inventory=nativeInventory(s.r,{size:16,getItem:n=>items[n]?.clone(),setItem(n,item){items[n]=item?.clone();}},'arborist');
 bag.getComponent=type=>type==='minecraft:inventory'?{container:bag.inventory}:undefined;
 s.v.residents.push({...s.v.residents[0],role:"arborist",id:bag.id});
 s.put(planter);
 const plant=()=>s.production.forest(s.records.get(bag.id),s.v,bag,120);
 assert.throws(plant,/stump/);
 s.read(root).setType('minecraft:air');
 assert.throws(plant,/sapling/);
 assert.equal(s.read(root).isAir,true);
 bag.inventory.setItem(0,new SupplyItem('minecraft:oak_sapling',2));
 plant();
 assert.equal(s.read(root).typeId,'minecraft:oak_sapling');
 assert.equal(s.job().renewal,null);
 assert.equal(bag.inventory.getItem(0).amount,1);
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
});

test('Every native axe and output boundary resumes with one output and one wear',()=>{
 const probe=stand();probe.assign();let count=0;
 probe.r.nativeHook=e=>{if(!e.after)count++;};
 probe.step();
 assert(count>6);
 for(let i=1;i<=count;i++)for(const after of [false,true]){
  const s=stand();
  s.assign();
  let n=0,hit=false;
  s.r.nativeHook=e=>{
   if(!e.after)n++;
   if(!hit&&n===i&&after===e.after){hit=true;throw Error("Injected timber boundary");}
  };
  try{s.step();}catch(error){assert.match(error.message,/Injected|Farmer|native/);}
  assert.equal(hit,true);
  s.r.nativeHook=undefined;
  for(let j=0;j<4;j++)s.restart();
  if(s.read(root).typeId==='minecraft:oak_log')s.step();
  s.restart();
  assert.match(s.read(root).typeId,/oak_stump/);
  assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
  assert.equal(s.actor.inventory.getItem(0).damage,1);
 }
});

test('Mayor worker form and actual sneaking interaction persist one isolated forest order',async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 const {createWorkforceUI}=await import('../packs/living_villages_bp/scripts/workforce-ui.js');
 const s=stand(),w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});
 await s.r.flush();
 w.api.put(s.job());
 const choices=[0,0,11],buttons=[];
 class Form{
  title(){return this;}
  body(){return this;}
  button(label){buttons.push(label);return this;}
  async show(){assert(choices.length);return {canceled:false,selection:choices.shift()};}
 }
 const ui=createWorkforceUI({world,system:s.api.system,ActionFormData:Form,workforce:w,getVillages:()=>[s.v]});
 const player=s.r.player();
 await ui.menu(player,s.v);
 assert.ok(buttons.some(b=>b.startsWith('Assign forest tree')));
 assert.equal(choices.length,0);
 const event={player,block:s.read(root)};
 assert.equal(ui.blockInteraction(event),true);
 assert.equal(event.cancel,true);
 await s.r.flush();
 const saved=w.records.get(s.actor.id);
 assert.ok(saved?.task?.assigned,JSON.stringify(s.r.messages??player.messages));
 const restored=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});
 await s.r.flush();
 const order=restored.records.get(s.actor.id);
 assert.deepEqual(order.task,saved.task);
 assert.equal(s.read(root).typeId,'minecraft:oak_log');
 s.actor.location={x:root.x-.5,y:root.y,z:root.z+.5};
 restored.refreshBudget();
 restored.production.lumber(order,s.v,s.actor,200);
 const carried=restored.records.get(s.actor.id);
 assert.ok(carried.timberDelivery.includes('minecraft:oak_log'));
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
 assert.ok(carried.farmReceipt>0);
 assert.match(s.read(root).typeId,/oak_stump/);
});

test('A real stock chest, player sapling provenance, detached foliage and a reachable stand are all required',()=>{
 for(const mode of ['prior','tool','terrain','actor','route','native','leaf','root','noStore']){
  const s=stand();
  s.assign();
  switch(mode){
   case 'prior':s.give('oak_leaves',1);break;
   case 'tool':s.actor.inventory.setItem(0,new SupplyItem('minecraft:iron_pickaxe'));break;
   case 'terrain':s.read({...root,y:63}).setType('minecraft:stone');break;
   case 'actor':s.actor.getComponent=(fn=>name=>name==='minecraft:health'?{currentValue:0}:fn(name))(s.actor.getComponent.bind(s.actor));break;
   case 'route':s.api.go=()=>false;break;
   case 'native':s.r.loot=()=>[];break;
   case 'leaf':s.read(s.at(1,2,1)).setPermutation(BlockPermutation.resolve('minecraft:oak_leaves',{persistent_bit:true}));break;
   case 'root':s.api.placedAt=p=>p.x===root.x&&p.y===root.y&&p.z===root.z;break;
   case 'noStore':s.read(store).setType('minecraft:air');break;
  }
  if(mode==='route'){
   s.actor.location={x:70,y:64,z:70};
   createWorkerProduction(s.api).lumber(s.job(),s.v,s.actor,10);
  }else assert.throws(s.step,Error,mode);
  assert.equal(s.read(root).typeId,'minecraft:oak_log');
  assert.equal(s.read(s.at(0,3,0)).typeId,'minecraft:oak_log');
  assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],undefined);
 }
 const s=stand();
 for(let y=2;y<=4;y++)s.read(s.at(2,y,2)).setType('minecraft:air');
 s.read(s.at(2,5,2)).setType('minecraft:oak_leaves');
 assert.throws(s.assign,/complete crown|detached|oversized/);
});

test('Changing the still-unpaid trunk after native interruption holds the batch until the original condition is restored',()=>{
 const s=stand();
 s.assign();
 s.r.failEditAt=s.r.edits+12;
 assert.throws(s.step,/Injected/);
 const log=s.at(0,3,0);
 s.read(log).setType('minecraft:barrel');
 assert.throws(s.restart,/changed/);
 assert.equal(s.read(log).typeId,'minecraft:barrel');
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],undefined);
 assert.ok(s.job().pending);
 s.read(log).setType('minecraft:oak_log');
 s.restart();
 s.restart();
 assert.equal(s.stores.counts([s.bag])['minecraft:oak_log'],3);
 assert.equal(s.actor.inventory.getItem(0).damage,1);
});
