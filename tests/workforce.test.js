import {createWorkforceUI} from "../packs/living_villages_bp/scripts/workforce-ui.js";
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {workerFixture,SupplyItem,world,system,BlockPermutation,SignSide} from './worker-fixtures.mjs';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {createWorkerNavigation} from '../packs/living_villages_bp/scripts/worker-navigation.js';
import {createWorkerExploration} from '../packs/living_villages_bp/scripts/worker-exploration.js';
import {createWorkerColonies,COLONY_SUPPLIES} from '../packs/living_villages_bp/scripts/worker-colonies.js';
import {createWorkerQuarries} from '../packs/living_villages_bp/scripts/worker-quarries.js';
import {validateWorker,validateWorkforce,validateTrail} from '../packs/living_villages_bp/scripts/worker-validation.js';
import {WORKER_ORDER,WORKER,miningTool,suitableTool,mineRoute} from '../packs/living_villages_bp/scripts/worker-catalog.js';
import {JOB_ORDER} from '../packs/living_villages_bp/scripts/jobs.js';
const count=(s,id)=>s.stores.counts([s.bag])['minecraft:'+id]??0;
test('Workforce: role IDs append after the 29 existing jobs; every role has a distinct native outfit',()=>{
 assert.deepEqual(JOB_ORDER.slice(-12),WORKER_ORDER);assert.equal(JOB_ORDER.length,41);
 for(const prefix of ['', 'pillager_']){const signatures=new Set(JOB_ORDER.map(role=>fs.readFileSync(`packs/living_villages_rp/textures/entity/workers/${prefix}${role}.png`).toString('base64')));assert.equal(signatures.size,41);}
 const guide=JSON.parse(fs.readFileSync('packs/living_villages_bp/entities/worker_guide.json'))['minecraft:entity'];assert.equal(guide.description.is_summonable,true,'Native spawnEntity requires summonable worker guides');assert.equal(guide.description.is_spawnable,false,'Internal navigation guides have no spawn egg');
 const native=JSON.parse(fs.readFileSync('packs/living_villages_bp/entities/resident.json'))['minecraft:entity'];assert.equal(native.components['minecraft:inventory'].inventory_size,16);assert.equal(native.components['minecraft:inventory'].private,false);
 for(const role of ['town_guard','caravan_guard','ranger','raider'])assert(native.component_groups['living_villages:job_'+role]['minecraft:behavior.nearest_attackable_target']);
 const rival=JSON.parse(fs.readFileSync('packs/living_villages_bp/entities/pillager_resident.json'))['minecraft:entity'];assert(!JSON.stringify(rival.component_groups['living_villages:job_town_guard']['minecraft:behavior.nearest_attackable_target']).includes('"monster"'));
 for(const mob of [native,rival]){assert.equal(mob.components['minecraft:follow_range'],undefined,'Pursuit range belongs only to active worker navigation');for(let n=0;n<WORKER.active;n++)for(const prefix of ['worker_nav_','worker_survey_nav_']){const group=mob.component_groups['living_villages:'+prefix+n],range=group['minecraft:behavior.follow_mob'].search_range;assert.deepEqual(group['minecraft:follow_range'],{value:range,max:range});}}
});
for(const pattern of ['branch','gallery','straight'])test('Miners: '+pattern+' routes are contiguous and above the bottom safety floor',()=>{for(const y of [64,-55,-58]){const path=mineRoute({x:0,y,z:0},pattern,64);let before={x:0,y,z:0};for(const p of path){assert.equal(Math.abs(p.x-before.x)+Math.abs(p.z-before.z),1);assert(Math.abs(p.y-before.y)<=1);assert(p.y>=-58);before=p;}}});
for(const [block,good,bad] of [['diamond_ore','iron_pickaxe','stone_pickaxe'],['obsidian','diamond_pickaxe','iron_pickaxe'],['iron_ore','stone_pickaxe','golden_pickaxe'],['dirt','wooden_shovel','iron_pickaxe']])test('Miners: suitable tool for '+block,()=>{assert(suitableTool('minecraft:'+block,{typeId:'minecraft:'+good}));assert(!suitableTool('minecraft:'+block,{typeId:'minecraft:'+bad}));assert.equal(miningTool('other:unknown_ore'),null);});
test('Stores: output capacity checked before excavation or consumption',()=>{const s=workerFixture();for(let i=0;i<16;i++)s.give('cobblestone',64,i);const at={x:3,y:63,z:0};assert.throws(()=>s.production.act(s.job,{},[new SupplyItem('minecraft:diamond')],[s.production.edit(at,'air')]),/full/);assert.equal(s.read(at).typeId,'minecraft:grass_block');assert.equal(s.job.pending,null);});
test('Stores: write-ahead journal recovers a partial chest write once after reload',()=>{const s=workerFixture();s.give('wheat_seeds',4);const at={x:4,y:64,z:0};s.r.failContainerAt=s.r.containerWrites+1;assert.throws(()=>s.production.act(s.job,{wheat_seeds:1},[],[s.production.edit(at,'wheat',{growth:0})]),/Injected/);assert.equal(s.read(at).typeId,'minecraft:wheat');const persisted=JSON.parse(world.getDynamicProperty('test-worker:'+s.job.id));s.r.failContainerAt=-1;s.stores.recover(persisted);assert.equal(count(s,'wheat_seeds'),3);s.stores.recover(s.records.get(s.job.id));assert.equal(count(s,'wheat_seeds'),3);});
test('Stores: player edits during recovery are preserved and leave the journal pending',()=>{const s=workerFixture();s.give('coal',2);s.r.failContainerAt=s.r.containerWrites+1;assert.throws(()=>s.stores.commit(s.job,{slots:s.stores.plan([s.bag],{coal:1}).slots}));s.give('diamond',1,0);assert.throws(()=>s.stores.recover(s.records.get(s.job.id)),/changed/);assert.equal(count(s,'diamond'),1);assert(s.records.get(s.job.id).pending);});
test('Stores: full destination, aliases, damaged and named tools never duplicate or erase equipment',()=>{const s=workerFixture(),at={x:2,y:64,z:2},c=s.chest(at,[['coal',5]]);s.stores.transfer(s.job,at,at,'coal',5);assert.equal(c.getItem(0).amount,5);s.give('iron_pickaxe');let tool=s.actor.inventory.getItem(0);tool.damage=37;s.actor.inventory.setItem(0,tool);s.stores.moveSlot(s.job,s.bag,at,0,1);assert.equal(c.getItem(1).damage,37);tool=new SupplyItem('minecraft:iron_axe');tool.nameTag='Family heirloom';s.actor.inventory.setItem(0,tool);assert.throws(()=>s.stores.moveSlot(s.records.get(s.job.id),s.bag,at,0,1),/reserved/);assert.equal(s.actor.inventory.getItem(0).nameTag,'Family heirloom');});
test('Stores: double chest halves refer to one inventory, including opposite aliases',()=>{const s=workerFixture(),a={x:2,y:64,z:2},b={x:3,y:64,z:2},c=s.chest(a,[['coal',5]]);s.chest(b);c.size=54;s.r.inventories.set('3,64,2',c);const p=s.stores.plan([a,b],{coal:5});assert.equal(p.slots.length,1);s.stores.transfer(s.job,a,b,'coal',5);assert.equal(c.getItem(0).amount,5);});
test('Stores: real tools wear once and break only at the durability limit',()=>{const s=workerFixture();s.give('iron_pickaxe');const t=s.actor.inventory.getItem(0);t.damage=248;s.actor.inventory.setItem(0,t);for(let n=0;n<2;n++)s.stores.commit(s.records.get(s.job.id),{slots:s.stores.plan([s.bag],{},[],i=>i.typeId.endsWith('_pickaxe')).slots});assert.equal(s.actor.inventory.getItem(0),undefined);});
test('Farmers: distinct crop plots spend a bucket, hoe durability and the matching real seed',()=>{const s=workerFixture();let j=s.put({...s.job,role:'farmer',task:{kind:'farm',site:{x:10,y:64,z:10},crop:'carrot',cursor:0,irrigated:false}});s.give('water_bucket');s.give('iron_hoe');s.give('carrot',3);for(let n=0;n<3;n++){s.production.farm(j,s.v,s.actor,100);j=s.records.get(j.id);}assert.equal(s.read({x:12,y:63,z:12}).typeId,'minecraft:water');assert.equal(count(s,'bucket'),1);assert.equal(count(s,'carrot'),2);assert.equal(s.read({x:10,y:64,z:10}).typeId,'minecraft:carrots');assert.equal(s.read({x:10,y:63,z:10}).typeId,'minecraft:farmland');});
test('Farmers: native crop loot reserves replanting before storing surplus',()=>{const s=workerFixture(),at={x:10,y:64,z:10};s.read({...at,y:63}).setType('minecraft:farmland');s.read(at).setPermutation(BlockPermutation.resolve('minecraft:wheat',{growth:7}));s.r.loot=()=>[new SupplyItem('minecraft:wheat',2),new SupplyItem('minecraft:wheat_seeds',3)];s.r.dimension.getBlock=(original=>p=>{const b=original(p);Object.defineProperty(b.permutation,'getState',{value:k=>b.permutation.getAllStates()[k],configurable:true});return b;})(s.r.dimension.getBlock);const j=s.put({...s.job,role:'farmer',task:{kind:'farm',site:at,crop:'wheat',cursor:0,irrigated:true}});s.production.farm(j,s.v,s.actor,100);assert.equal(count(s,'wheat'),2);assert.equal(count(s,'wheat_seeds'),2);assert.equal(s.read(at).permutation.getAllStates().growth,0);});
import {createWorkerStores} from '../packs/living_villages_bp/scripts/worker-stores.js';
import {excavation,mineReport} from '../packs/living_villages_bp/scripts/miner.js';
import {nativeInventory} from './native-inventory-fixture.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';

function mineFixture(){
 const s=workerFixture(),site={x:10,y:64,z:10},face={x:11,y:63,z:10};
 nativeInventory(s.r,s.actor.inventory,'pack');
 const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);s.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at);if(type==='living_villages:farmer_custody')nativeInventory(s.r,e.inventory,'custody');return e;};
 const depot={x:8,y:64,z:10};nativeInventory(s.r,s.chest(depot),'depot');
 s.v.completed=[{id:'house_farmhouse',variant:'low',origin:{x:0,y:63,z:0}}];
 const home=housingSlots(s.v.completed)[0];const bed={x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};s.read(bed).setType('minecraft:bed');s.read({...bed,z:bed.z+1}).setType('minecraft:bed');
 s.v.residents=[{id:s.job.id,kind:'custom',role:'miner',home:{building:home.building,bed:home.bed}}];
 s.read({...face,y:62}).setType('minecraft:stone');
 s.read({...site,y:63}).setType('minecraft:stone');
 s.read({x:11,y:66,z:10}).setType('minecraft:stone');
 s.job=s.put({...s.job,store:depot,task:{kind:'mine',site,path:[[11,63,10]],cursor:0,lit:-1}});
 s.step=()=>s.production.mine(s.records.get(s.job.id),s.v,s.actor,100);
 return {...s,site,face};
}
test('Miners: place a real torch before digging and stop for wrong tools without destroying ore',()=>{const s=mineFixture(),{site,face}=s;let j=s.job;s.give('torch',2);s.production.mine(j,s.v,s.actor,100);assert.equal(s.read(site).typeId,'minecraft:torch');assert.equal(count(s,'torch'),1);j=s.records.get(j.id);s.read(face).setType('minecraft:diamond_ore');s.give('stone_pickaxe');assert.throws(()=>s.production.mine(j,s.v,s.actor,100),/right usable tool/);assert.equal(s.read(face).typeId,'minecraft:diamond_ore');s.give('iron_pickaxe');s.r.loot=()=>undefined;assert.throws(()=>s.production.mine(j,s.v,s.actor,100),/cannot harvest/);assert.equal(s.read(face).typeId,'minecraft:diamond_ore');s.r.loot=()=>[new SupplyItem('minecraft:diamond')];s.production.mine(j,s.v,s.actor,100);assert.equal(s.read(face).typeId,'minecraft:air');assert.equal(count(s,'diamond'),1);});
test('Miners: commissioned native ore, torch and brace are paid once through custody',()=>{
 const s=mineFixture(),face={...s.site,x:s.site.x+1};
 s.read(face).setType('minecraft:diamond_ore');
 s.put(excavation({...s.job,task:null},s.site,s.read));
 s.give('iron_pickaxe');s.give('torch',2);s.give('oak_planks',2);
 s.r.loot=()=>[new SupplyItem('minecraft:diamond')];
 s.step();s.step();
 assert.equal(s.read({...s.site,y:66}).typeId,'minecraft:oak_planks');
 assert.equal(count(s,'oak_planks'),1);
 assert.equal(count(s,'torch'),1);
 assert.equal(s.read(face).typeId,'minecraft:diamond_ore');
 s.step();
 assert.equal(s.read(face).typeId,'minecraft:air');
 assert.equal(count(s,'diamond'),1);
 assert.equal(s.actor.inventory.getItem(0).damage,1);
 assert.match(mineReport(s.records.get(s.job.id).task),/Depleted minecraft:diamond_ore/);
 assert.throws(s.step,/complete/);
 assert.equal(count(s,'diamond'),1);
});

test('Miners: an unsafe face, missing home, player edit or full pack leaves terrain and tools intact',()=>{
 for(const hazard of ['water','lava','gravel','unloaded','home','placed','full','protected','floor','dead','empty']){
  const s=mineFixture(),at={...s.face,z:11};
  let walked=false;
  const go=s.api.go;
  s.api.go=(...args)=>{walked=true;return go(...args);};
  s.read(s.face).setType('minecraft:diamond_ore');
  s.read(s.site).setType('minecraft:torch');
  s.give('iron_pickaxe');
  s.r.loot=()=>hazard==='empty'?[]:[new SupplyItem('minecraft:diamond')];
  if(hazard==='home')s.v.residents[0].home=null;
  if(hazard==='floor')s.read({...s.face,y:62}).setType('minecraft:air');
  if(hazard==='placed')s.api.placedAt=p=>p.x===11&&p.y===63;
  if(hazard==='protected')s.api.protect=p=>p.x===11&&p.y===63;
  if(hazard==='unloaded')s.r.unloaded=new Set(['11,63,11']);
  if(hazard==='dead')s.actor.isValid=false;
  if(hazard==='full')for(let i=1;i<16;i++)s.give('cobblestone',64,i);
  if(['water','lava','gravel'].includes(hazard))s.read(at).setType('minecraft:'+hazard);
  assert.throws(s.step,Error,hazard);
  if(!['full','empty'].includes(hazard))assert.equal(walked,false,'No approach into '+hazard);
  assert.equal(s.read(s.face).typeId,'minecraft:diamond_ore',hazard);
  assert.equal(s.actor.inventory.getItem(0).damage,0);
  assert.equal(count(s,'diamond'),0);
 }
});

test('Miners: full output, a replaced survey face and a forged extension all stop before cutting',()=>{
 const s=mineFixture(),target={...s.site,x:11};
 s.read(target).setType('minecraft:diamond_ore');s.read(s.site).setType('minecraft:torch');
 s.give('iron_pickaxe');s.give('oak_planks');s.r.loot=()=>[new SupplyItem('minecraft:diamond')];
 const order=excavation({...s.job,task:null},s.site,s.read);
 const store=s.stores.container(order.store);
 for(let i=0;i<store.size;i++)store.setItem(i,new SupplyItem('minecraft:stone',64));
 s.put(order);
 assert.throws(s.step,/full/);
 assert.equal(count(s,'oak_planks'),1);
 s.read(target).setType('minecraft:iron_ore');
 assert.throws(s.step,/changed/);
 const extended={...order,task:{...order.task,path:[[11,64,10],[12,64,10]]}};
 assert.throws(()=>validateWorker(extended));
 s.put(extended);assert.throws(s.step,/commissioned/);
 assert.equal(s.read(target).typeId,'minecraft:iron_ore');
 assert.equal(s.actor.inventory.getItem(0).damage,0);
});

test('Miners: a distant order or missing native supply cannot excavate or record depletion',()=>{
 for(const supply of ['torch','oak_planks','iron_pickaxe']){
  const s=mineFixture(),target={...s.site,x:11};
  s.read(target).setType('minecraft:diamond_ore');
  s.put(excavation({...s.job,task:null},s.site,s.read));
  for(const item of ['torch','oak_planks','iron_pickaxe'])if(item!==supply)s.give(item);
  s.r.loot=()=>[new SupplyItem('minecraft:diamond')];
  if(supply!=='torch')s.step();
  assert.throws(s.step,/Needs/);
  assert.equal(s.read(target).typeId,'minecraft:diamond_ore');
  assert.equal(count(s,'diamond'),0);
 }
 const s=mineFixture();
 s.api.go=()=>true;
 s.actor.location={x:0,y:64,z:0};
 assert.throws(s.step,/reach/);
 assert.equal(s.read(s.site).typeId,'minecraft:air');
});

test('Miners: interruption after native reservation pauses on death or fluid before any world change',()=>{
 const s=mineFixture();
 s.read(s.face).setType('minecraft:diamond_ore');s.read(s.site).setType('minecraft:torch');
 s.give('iron_pickaxe');s.r.loot=()=>[new SupplyItem('minecraft:diamond')];
 s.r.nativeHook=e=>{if(e.label==='pack'&&e.name==='moveItem'&&e.after)s.actor.isValid=false;};
 assert.throws(s.step,/original living Miner/);
 const pending=s.records.get(s.job.id);
 assert(pending.pending.nativeFarmer);
 const api=createWorkerStores(s.api);
 s.actor.isValid=true;
 s.read({...s.face,z:11}).setType('minecraft:water');
 assert.throws(()=>api.recover(pending),/dry/);
 assert.equal(s.read(s.face).typeId,'minecraft:diamond_ore');
 assert.equal(count(s,'diamond'),0);
 s.read({...s.face,z:11}).setType('minecraft:air');
 api.recover(pending);
 assert.equal(count(s,'diamond'),1);
});

test('Miners: escrow cannot treat a replacement air block as a paid native write',()=>{
 const s=mineFixture();
 s.read(s.face).setType('minecraft:diamond_ore');
 s.read(s.site).setType('minecraft:torch');
 s.give('iron_pickaxe');s.r.loot=()=>[new SupplyItem('minecraft:diamond')];
 s.r.nativeHook=event=>{if(event.label==='pack'&&event.name==='moveItem'&&event.after)s.actor.isValid=false;};
 assert.throws(s.step,/original living Miner/);
 const held=s.records.get(s.job.id);
 s.actor.isValid=true;
 s.read(s.face).setType('minecraft:air');
 const resumed=createWorkerStores(s.api);
 resumed.recover(held);
 assert.equal(count(s,'diamond'),0);
 assert.equal(count(s,'iron_pickaxe'),1);
 assert.equal(s.actor.inventory.getItem(0).damage,0);
 assert.equal(s.records.get(s.job.id).pending,null);
});

test('Miners: ordinary walking transfers retain native wear and return small recovered stacks',()=>{
 const s=mineFixture(),depot=s.job.store,inv=s.stores.container(depot);
 const tool=new SupplyItem('minecraft:diamond_pickaxe');tool.damage=71;
 inv.setItem(0,tool);
 s.stores.moveSlot(s.job,depot,s.bag,0,1);
 assert.equal(s.actor.inventory.getItem(0).damage,71);
 assert.equal(inv.getItem(0),undefined);
 s.give('raw_copper',3);
 s.stores.moveSlot(s.records.get(s.job.id),s.bag,depot,1,3);
 assert.equal(count(s,'raw_copper'),0);
 assert.equal(s.stores.counts([depot])['minecraft:raw_copper'],3);
});

test('Miners: reload after a native ore write credits original custody exactly once',()=>{
 const s=mineFixture();
 s.read(s.face).setType('minecraft:diamond_ore');s.read(s.site).setType('minecraft:torch');
 s.give('iron_pickaxe');s.r.loot=()=>[new SupplyItem('minecraft:diamond')];
 let failed=false;
 s.r.nativeHook=e=>{if(!failed&&e.label==='custody'&&e.name==='moveItem'&&e.after){failed=true;throw Error('Interrupted delivery');}};
 assert.throws(s.step,/Interrupted delivery/);
 assert.equal(s.read(s.face).typeId,'minecraft:air');
 const pending=JSON.parse(JSON.stringify(s.records.get(s.job.id)));
 const restored=createWorkerStores(s.api);
 restored.recover(pending);
 restored.recover(pending);
 assert.equal(count(s,'diamond'),1);
 assert.equal(s.records.get(s.job.id).task.ores,1);
});
test('Ranchers: legacy prototype cannot consume food or synthesize a native baby',()=>{const s=workerFixture();s.give('wheat',4);for(const x of [2,4])s.r.dimension.spawnEntity('minecraft:cow',{x,y:64,z:0});const j=s.put({...s.job,role:'rancher'}),before=JSON.stringify(j);assert.throws(()=>s.production.animals(j,s.v,s.actor,100),/Explicitly register/);assert.equal(count(s,'wheat'),4);assert.equal(JSON.stringify(s.records.get(j.id)),before);assert.equal(s.r.entities.filter(e=>e.typeId.includes('entity_born')).length,0);});
for(const phase of ['reserved','spawning'])test('Ranchers: legacy '+phase+' receipt remains quarantined unchanged without native action proof',()=>{const s=workerFixture(),j=s.put({...s.job,birth:{kind:'cow',at:{x:1,y:64,z:1},parents:['a','b'],token:'t',phase}}),before=JSON.stringify(j),spawns=s.r.spawnCount;assert.throws(()=>s.production.birth(j,100),/quarantined unchanged/);assert.equal(s.r.spawnCount,spawns);assert.equal(JSON.stringify(s.records.get(j.id)),before);});
test('Explorers: blaze a single-width path; never put bridges over a water gap',()=>{const s=workerFixture(),e=createWorkerExploration({...s.api,roads:{all:()=>[]}});let j=s.put({...s.job,role:'explorer'});e.trail(j,s.v,s.actor,100);j=s.records.get(j.id);e.trail(j,s.v,s.actor,100);const t=e.trailsFor(s.v.id)[0];assert.equal(t.points.length,2);const p=t.points[1];assert.equal(s.read({x:p[0],y:p[1]-1,z:p[2]}).typeId,'minecraft:grass_path');for(const [dx,dz] of [[1,0],[-1,0],[0,1],[0,-1]])for(const y of [62,63,64,65])s.read({x:p[0]+dx,y,z:p[2]+dz}).setType('minecraft:water');assert.throws(()=>e.trail(s.records.get(j.id),s.v,s.actor,100),/never bridge/);assert.equal(e.trailsFor(s.v.id)[0].points.length,2);});
test('Explorers: pending route append replays once, survives reload and detects a real destination',()=>{const s=workerFixture(),road={all:()=>[]},e=createWorkerExploration({...s.api,roads:road});let j=s.put({...s.job,role:'explorer'});e.trail(j,s.v,s.actor,100);const t=e.trailsFor(s.v.id)[0],point=[1,64,0];j=s.put({...s.records.get(j.id),trailAppend:{id:t.id,point}});e.recoverAppend(j);e.recoverAppend(j);assert.equal(e.getTrail(t.id).points.length,2);const loaded=createWorkerExploration({...s.api,roads:road,getVillages:()=>[s.v,{id:'other',center:{x:10,y:64,z:0}}]});loaded.init();loaded.trail(s.records.get(j.id),s.v,s.actor,100);assert.equal(loaded.getTrail(t.id).to,'other');assert(loaded.getTrail(t.id).complete);});
test('Navigation: moves only an internal guide, never teleports the worker; unloaded destinations pause',()=>{const s=workerFixture(),nav=createWorkerNavigation(s.api);let moved=false;s.actor.teleport=()=>{moved=true;};assert.equal(nav.go(s.job,s.actor,{x:12,y:64,z:0},100),false);assert.equal(moved,false);assert(s.actor.events.some(e=>e.startsWith('living_villages:worker_nav_')));s.r.unloaded=new Set(['12,64,0']);assert.throws(()=>nav.go(s.records.get(s.job.id),s.actor,{x:12,y:64,z:0},120),/unloaded/);nav.release(s.job.id);assert.equal(s.r.entities.filter(e=>e.typeId==='living_villages:worker_guide'&&e.isValid).length,0);});
test('Mayor: reassignment preserves native inventory, manual job and player name across reload',()=>{const s=workerFixture(),r={id:s.actor.id,role:'citizen',kind:'custom',name:'Rowan',home:null,work:null};s.v.residents=[r];s.actor.nameTag='My named friend';s.give('diamond',3);const options={...s.api,roads:{all:()=>[]},save:()=>{},paused:()=>false},w=createWorkforce(options);w.init();w.assign(s.v,r,'explorer');assert.equal(r.manualRole,true);assert.equal(r.work,null);assert.equal(count(s,'diamond'),3);assert.equal(s.actor.nameTag,'My named friend');w.getJob(s.v,r);const loaded=createWorkforce(options);loaded.init();assert.equal(loaded.records.get(r.id).role,'explorer');assert.throws(()=>w.assign(s.v,r,'quarry_operator'),/license/);});
test('Workforce: quarry machinery may dig its own site while farmers and other mines stay protected',()=>{const s=workerFixture(),w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.api.put({...s.job,role:'quarry_operator',task:{kind:'quarry',site:{x:10,y:64,z:10},cursor:0,built:false}});const at={x:12,y:60,z:12};assert(w.protectedAt(at));assert(!w.protectedAt(at,null,{machinery:true}));w.api.put({...s.job,role:'farmer',task:{kind:'farm',site:{x:10,y:64,z:10},cursor:0,crop:'wheat',irrigated:false}});assert(w.protectedAt({...at,y:64},null,{machinery:true}));});
test('Colonies: the complete kit fits a native pack and dispatch retains real supplies',()=>{const s=workerFixture(),site={id:'site',from:s.v.id,marked:true,claimed:null,trail:'trail',at:[180,64,0]},exploration={trailsFor:()=>[{id:'trail'}],saveSite:x=>Object.assign(site,x)};let slot=0;for(const [id,n] of Object.entries(COLONY_SUPPLIES)){let left=n;while(left){const amount=Math.min(left,new SupplyItem('minecraft:'+id).maxAmount);s.give(id,amount,slot++);left-=amount;}}assert(slot<=16);const c=createWorkerColonies({...s.api,exploration,navigation:{}}),j=s.put({...s.job,role:'pioneer'});c.send(j,s.v,site);assert.equal(count(s,'oak_log'),64);assert.equal(site.claimed,j.id);assert.equal(s.records.get(j.id).colony.stage,'forming');assert.throws(()=>c.send(s.records.get(j.id),s.v,site),/unclaimed/);});
for(const [label,mutate] of [['bad role',j=>j.role='unknown'],['bad coordinates',j=>j.store={x:0,y:NaN,z:0}],['invalid pending item',j=>j.pending={slots:[{at:{entity:j.id},slot:0,before:null,after:{typeId:'minecraft:diamond',amount:-1}}],blocks:[],next:{}}],['identity overwritten by journal',j=>j.pending={slots:[],blocks:[],next:{id:'another'}}]])test('Worker save validation rejects '+label,()=>{const s=workerFixture(),j=structuredClone(s.job);mutate(j);assert.throws(()=>validateWorker(j),/Invalid workforce/);});
test('Worker save validation rejects invalid settings and disconnected trail points',()=>{assert.throws(()=>validateWorkforce({version:1,village:'x',enabled:true,automatic:true,quarryLicense:false,public:[{x:0,y:999,z:0}]}));assert.throws(()=>validateTrail({version:1,id:'x',from:'a',to:null,goal:[12,64,0],direction:0,complete:false,road:null,points:[[0,64,0],[10,64,0]]}));});
test('Navigation: repeated travel ticks and retargeting preserve the active native follow goal',()=>{
 const s=workerFixture(),nav=createWorkerNavigation(s.api),target={x:12,y:64,z:0};
 for(let n=0;n<5;n++)assert.equal(nav.go(s.records.get(s.job.id),s.actor,target,100+n),false);
 const events=()=>s.actor.events.filter(e=>e.startsWith('living_villages:worker_nav_'));
 assert.equal(events().length,1,'One native goal start, no per-tick remove/readd');
 const guide=s.r.entities.find(e=>e.typeId==='living_villages:worker_guide');nav.go(s.records.get(s.job.id),s.actor,{...target,x:14},106);assert.equal(guide.location.x,14.5);assert.equal(events().length,1,'Moving the guide retains the same follow goal');
 nav.release(s.job.id);assert(!guide.isValid);nav.go(s.records.get(s.job.id),s.actor,target,107);assert.equal(events().length,2,'Release and a fresh guide must start a new native goal');assert.equal(s.actor.location.x,.5,'No worker teleport');
});
test('Navigation interval cleanup retains used guides and releases unused or unscheduled owners',()=>{
 const s=workerFixture(),nav=createWorkerNavigation(s.api),active=new Set([s.job.id]);let guide;
 for(let n=0;n<3;n++){nav.beginTick(active);nav.go(s.records.get(s.job.id),s.actor,{x:12,y:64,z:0},100+n);nav.endTick();const current=s.r.entities.find(e=>e.isValid&&e.typeId==='living_villages:worker_guide');if(guide)assert.equal(current,guide,'Continuing travel retains its original guide');guide=current;}
 nav.beginTick(active);nav.endTick();assert.equal(guide.isValid,false,'A selected worker that no longer requests travel releases its slot');
 nav.beginTick(active);nav.go(s.records.get(s.job.id),s.actor,{x:12,y:64,z:0},104);nav.endTick();const fresh=s.r.entities.find(e=>e.isValid&&e.typeId==='living_villages:worker_guide');nav.beginTick();nav.endTick();assert.equal(fresh.isValid,false,'Unscheduled owners release slots at interval end');
});
test('Navigation slot pressure reclaims only unused old guides and never evicts current requests',()=>{
 const s=workerFixture(),nav=createWorkerNavigation(s.api),target={x:12,y:64,z:0};
 const owners=[s.actor,...Array.from({length:WORKER.active-1},()=>s.r.dimension.spawnEntity('living_villages:resident',{x:.5,y:64,z:.5}))].map(actor=>({actor,job:s.put({...s.job,id:actor.id,nav:null})}));
 const live=()=>s.r.entities.filter(e=>e.isValid&&e.typeId==='living_villages:worker_guide');
 nav.beginTick();for(const o of owners)nav.go(o.job,o.actor,target,100);nav.endTick();assert.equal(live().length,WORKER.active);const first=live()[0];
 const actor=s.r.dimension.spawnEntity('living_villages:resident',{x:.5,y:64,z:.5}),job=s.put({...s.job,id:actor.id,nav:null});
 nav.beginTick();nav.go(job,actor,target,101);assert.equal(live().length,WORKER.active);assert(first.isValid,'A continuing guide need not be recreated to admit one new owner');nav.go(owners[0].job,owners[0].actor,target,101);nav.endTick();assert.equal(live().length,2);
 nav.beginTick();for(const o of owners)nav.go(o.job,o.actor,target,102);assert.throws(()=>nav.go(job,actor,target,102),/active travel budget/);assert.equal(live().length,WORKER.active);nav.endTick();assert.equal(live().length,WORKER.active);
});
test('Navigation: a distant unloaded goal still permits safe loaded intermediate travel',()=>{const s=workerFixture(),nav=createWorkerNavigation(s.api);s.r.unloaded=new Set(['180,64,0']);assert.equal(nav.go(s.job,s.actor,{x:180,y:64,z:0},100),false);const guide=s.r.entities.find(e=>e.typeId==='living_villages:worker_guide');assert(guide.location.x<32);assert.equal(s.actor.location.x,.5);});
test('Road crews: unfinished surveyed connections wait for paid native work-face presence',()=>{const s=workerFixture(),r={id:'r',from:'town',to:'other',crewVillage:'town',origin:s.v.center,goal:{x:8,y:64,z:0},start:{x:0,y:64,z:0},path:'',started:false,ready:false,dirty:false,audit:0};const roads={all:()=>[r],workStamp:()=> 'r:0:build:road'},e=createWorkerExploration({...s.api,roads});s.give('cobblestone',6);const j=s.put({...s.job,role:'road_builder'});e.roadCrew(j,s.v,s.actor,100);assert.equal(count(s,'cobblestone'),3);assert.equal(s.records.get(j.id).roadCredit.stamp,'r:0:build:road');e.roadCrew(s.records.get(j.id),s.v,s.actor,120);assert.equal(count(s,'cobblestone'),3);});
test('Colonies: incomplete team loading never silently drops a settler from the camp',()=>{const s=workerFixture(),site={id:'site',claimed:s.job.id,at:[180,64,0],trail:'t'},e=s.r.dimension.spawnEntity('living_villages:resident',{x:1,y:64,z:0});const c=createWorkerColonies({...s.api,exploration:{sites:()=>[site]},navigation:{}}),j=s.put({...s.job,role:'pioneer',colony:{site:'site',stage:'travelling',members:[e.id,'unloaded','other','last'],token:'team',wood:'oak',cursor:0}});assert.throws(()=>c.step(j,s.v,s.actor,100),/unloaded or missing/);assert.equal(s.records.get(j.id).colony.members.length,4);});
test('Colonies: cancellation keeps supplies in the native pack and releases only its own site',()=>{const s=workerFixture(),site={id:'site',claimed:s.job.id},e=s.r.dimension.spawnEntity('living_villages:resident',{x:1,y:64,z:0});s.give('oak_log',64);const c=createWorkerColonies({...s.api,exploration:{sites:()=>[site],saveSite:x=>Object.assign(site,x)},navigation:{release:()=>{}}}),j=s.put({...s.job,role:'pioneer',colony:{site:'site',stage:'travelling',members:[e.id],token:'team',wood:'oak',cursor:0}});c.cancel(j,s.v);assert.equal(site.claimed,null);assert.equal(count(s,'oak_log'),64);assert(e.tags.has('lv_home:town'));assert.equal(s.records.get(j.id).colony,null);});
test('Quarry Operator: no license means no world edits or invented machine parts',()=>{const s=workerFixture(),q=createWorkerQuarries({...s.api,machinery:{}}),j=s.put({...s.job,role:'quarry_operator'}),before=s.r.edits;assert.throws(()=>q.step(j,s.v,s.actor,100,{quarryLicense:false}),/unlock/);assert.equal(s.r.edits,before);assert.equal(count(s,'coal'),0);});
test('Colonies: complete formation, travel, funded founding and depot unload replay without a second camp',()=>{const s=workerFixture(),site={id:'site',from:s.v.id,marked:true,claimed:null,trail:'trail',at:[12,64,0]},trail={id:'trail',points:Array.from({length:13},(_,n)=>[n,64,0])},exploration={trailsFor:()=>[trail],getTrail:()=>trail,sites:()=>[site],toPoint:p=>({x:p[0],y:p[1],z:p[2]}),saveSite:x=>Object.assign(site,x)};let slot=0;for(const [id,n] of Object.entries(COLONY_SUPPLIES)){let left=n;while(left){const amount=Math.min(left,new SupplyItem('minecraft:'+id).maxAmount);s.give(id,amount,slot++);left-=amount;}}const camps=new Map(),api={...s.api,exploration,navigation:{go:s.api.go},configure:()=>{},foundSettlement(v,at,actors,token){if(!camps.has(token))camps.set(token,{id:'camp',actors:actors.map(e=>e.id)});return camps.get(token);}},c=createWorkerColonies(api);c.send(s.put({...s.job,role:'pioneer'}),s.v,site);let funded;for(let n=0;n<60&&s.records.get(s.job.id).colony;n++){let j=s.records.get(s.job.id);if(j.colony.funded)funded=structuredClone(j);c.step(j,s.v,s.actor,100+n);}assert.equal(camps.size,1);assert.equal([...camps.values()][0].actors.length,5);assert.equal(s.records.get(s.job.id).village,'camp');assert.equal(s.records.get(s.job.id).colony,null);const depot={x:9,y:64,z:0},contents=s.stores.counts([depot]);assert.equal(contents['minecraft:iron_pickaxe'],1);assert.equal(contents['minecraft:wheat_seeds'],16);assert.equal(contents['minecraft:bread'],16);assert.equal(contents['minecraft:oak_log'],undefined);assert.equal(count(s,'oak_log'),0);c.step(s.put(funded),s.v,s.actor,200);assert.equal(camps.size,1);assert.deepEqual(s.stores.counts([depot]),contents);});
test('Mayor: a failed save leaves the previous profession and native pack untouched',()=>{const s=workerFixture(),r={id:s.actor.id,role:'citizen',kind:'custom',name:'Rowan',home:null,work:null};s.v.residents=[r];s.give('diamond',3);const w=createWorkforce({...s.api,roads:{all:()=>[]},save(){throw Error('Injected save failure');}});w.init();assert.throws(()=>w.assign(s.v,r,'explorer'),/Injected/);assert.equal(r.role,'citizen');assert.equal(r.manualRole,undefined);assert.equal(count(s,'diamond'),3);});
test('Worker startup: invalid saved journals disable work and preserve the original property',()=>{const s=workerFixture(),key='living_villages:worker_bad',raw=JSON.stringify({...s.job,id:'bad',pending:{slots:[],blocks:[],next:{id:'overwrite'}}});world.setDynamicProperty(key,raw);const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();assert(w.isDisabled());assert.equal(world.getDynamicProperty(key),raw);});
test('Founding camps: the first farmer uses the supplied wheat seeds regardless of resident index',()=>{const s=workerFixture();s.v.founding={version:1,token:'camp',from:'origin'};const r={id:s.actor.id,role:'farmer',kind:'custom',home:null,work:null};s.v.residents=[{id:'leader',role:'pioneer',kind:'custom',home:null,work:null},r];const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();assert.equal(w.getJob(s.v,r).crop,'wheat');});
test('Founding camps: the housed Pioneer becomes Mayor only after its real kit is unloaded',()=>{const s=workerFixture();s.v.founding={version:1,token:'camp',from:'origin'};s.v.workforceEnabled=true;const r={id:s.actor.id,role:'pioneer',kind:'custom',name:'Founder',home:{building:'cottage:parlor',bed:0},work:null,manualRole:true};s.v.residents=[r];const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(s.v,{automatic:false});w.api.put({...s.job,role:'pioneer',colony:{site:'x',token:'team',stage:'founding',cursor:0,members:[],wood:'oak'}});w.tick();assert.equal(r.role,'pioneer');w.api.put({...w.records.get(r.id),colony:null});w.tick();assert.equal(r.role,'mayor');assert.equal(r.manualRole,true);});
test('Quarry Operator logistics: collects the actual controller, frames and chests, then stops restocking used parts',()=>{const s=workerFixture();s.v.workforceEnabled=true;const r={id:s.actor.id,role:'quarry_operator',kind:'custom',home:null,work:null};s.v.residents=[r];const at={x:2,y:64,z:2},c=s.chest(at,[['coal',32],['chest',2]]);c.setItem(2,new SupplyItem('living_villages:quarry',2));c.setItem(3,new SupplyItem('living_villages:quarry_frame',23));const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(s.v,{automatic:false,quarryLicense:true,public:[at]});w.navigation.go=(j,a,p)=>{a.location={x:p.x+.5,y:p.y,z:p.z+.5};return true;};for(let n=0;n<4;n++)w.tick();assert.equal(s.stores.counts([s.bag])['living_villages:quarry'],1);assert.equal(s.stores.counts([s.bag])['living_villages:quarry_frame'],23);assert.equal(count(s,'chest'),2);assert.equal(count(s,'coal'),32);let j=w.records.get(r.id);w.stores.commit(j,{slots:w.stores.plan([s.bag],{'living_villages:quarry':1}).slots,next:{task:{kind:'quarry',site:{x:52,y:64,z:0},cursor:1,built:false}}});w.tick();assert.equal(s.stores.counts([s.bag])['living_villages:quarry']??0,0);assert.equal(s.stores.counts([at])['living_villages:quarry'],1);});
test('Mayor: stale menu snapshots update the current resident record after reconciliation',()=>{const s=workerFixture(),old={id:s.actor.id,role:'citizen',kind:'custom',name:'Rowan',home:null,work:null};s.v.residents=[old];const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();s.v.residents=[{...old}];w.assign(s.v,old,'explorer');assert.equal(s.v.residents[0].role,'explorer');assert.equal(old.role,'citizen');});
test('Worker scheduler: expensive blocked sites rotate fairly after exhausting the read budget',()=>{const s=workerFixture();s.r.terrain=p=>p.y<64?'minecraft:stone':'minecraft:air';s.v.workforceEnabled=true;s.v.residents=Array.from({length:32},()=>{const e=s.r.dimension.spawnEntity('living_villages:resident',{x:.5,y:64,z:.5});e.getComponent=s.actor.getComponent;return {id:e.id,kind:'custom',role:'farmer',home:null,work:null};});const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(s.v,{automatic:false});for(let n=0;n<12;n++)w.tick();assert.equal(w.statuses.size,32);});
test('Worker scheduler: two full towns progress with bounded dispatch, including unloaded records and blocked farms',()=>{
 const s=workerFixture();s.r.terrain=p=>p.y<64?'minecraft:stone':'minecraft:air';
 const villages=[s.v,{...s.v,id:'second',residents:[],center:{x:300,y:64,z:0}}];
 for(const v of villages){v.workforceEnabled=true;v.residents=Array.from({length:128},()=>{
  const e=s.r.dimension.spawnEntity('living_villages:resident',{x:v.center.x+.5,y:64,z:.5});e.getComponent=s.actor.getComponent;
  return {id:e.id,kind:'custom',role:'farmer',home:null,work:null};
 });}
 const missing=villages[0].residents[0];s.r.entities.find(e=>e.id===missing.id).isValid=false;
 const before=JSON.stringify(villages.map(v=>v.residents));
 const w=createWorkforce({...s.api,getVillages:()=>villages,roads:{all:()=>[]},save:()=>{}});w.init();
 for(const v of villages)w.configure(v,{automatic:false});
 for(let n=0;n<256;n++){const before=w.statuses.size;w.tick();assert(w.statuses.size-before<=WORKER.active);}
 assert.equal(w.statuses.size,255);assert.equal(JSON.stringify(villages.map(v=>v.residents)),before);
 assert(villages.every(v=>v.residents.some(r=>w.statuses.has(r.id))));
});
test('Worker scheduler: later travel batches acquire guide slots and earlier owners stop following reused families',()=>{
 const s=workerFixture();s.v.workforceEnabled=true;
 s.v.residents=Array.from({length:32},()=>{const e=s.r.dimension.spawnEntity('living_villages:resident',{x:.5,y:64,z:.5});e.getComponent=s.actor.getComponent;return {id:e.id,kind:'custom',role:'town_guard',home:null,work:null};});
 const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(s.v,{automatic:false});
 w.tick();const first=s.v.residents.slice(0,16).map(r=>s.r.entities.find(e=>e.id===r.id));
 assert(first.every(e=>e.events.some(event=>event.startsWith('living_villages:worker_nav_'))));
 w.tick();const second=s.v.residents.slice(16).map(r=>s.r.entities.find(e=>e.id===r.id));
 assert(first.every(e=>e.events.includes('living_villages:worker_stop')));
 assert(second.every(e=>e.events.some(event=>event.startsWith('living_villages:worker_nav_'))));
 assert(s.r.entities.filter(e=>e.isValid&&e.typeId==='living_villages:worker_guide').length<=WORKER.active);
 assert([...w.statuses.values()].every(status=>!status.includes('active travel budget')));
});
test('Colonies: a second Mayor cannot dispatch to a stale copy of an already claimed site',()=>{const s=workerFixture(),site={id:'x',marked:true,claimed:'first-team'},c=createWorkerColonies({...s.api,exploration:{sites:()=>[site]}});assert.throws(()=>c.send({...s.job,role:'pioneer'},s.v,{...site,claimed:null}),/unclaimed/);assert.equal(site.claimed,'first-team');});
test('Worker menus: long-open dialogs survive periodic resident-record replacement',async()=>{const s=workerFixture(),r={id:s.actor.id,kind:'custom',role:'explorer',name:'Rowan',home:null,work:null};s.v.residents=[r];const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();const dialogs=[];class Form{title(){return this;}body(){return this;}button(){return this;}show(){return new Promise(resolve=>dialogs.push(resolve));}}const ui=createWorkforceUI({world,system,ActionFormData:Form,workforce:w,getVillages:()=>[s.v]}),player=s.r.player();player.isSneaking=false;const event={player,target:s.actor};assert(ui.entityInteraction(event));await s.r.flush();assert.equal(dialogs.length,1);s.v.residents=s.v.residents.map(r=>({...r}));dialogs.shift()({canceled:false,selection:0});await s.r.flush();assert.equal(dialogs.length,1);s.v.residents=s.v.residents.map(r=>({...r}));dialogs.shift()({canceled:false,selection:0});await s.r.flush();assert.equal(s.v.residents[0].role,'citizen');assert(s.actor.events.includes('living_villages:job_citizen'));});

test('Navigation accepts lowered earth-road support even when it is not a full solid cube',()=>{const s=workerFixture();s.r.terrain=p=>p.y===63?'minecraft:grass_path':p.y<63?'minecraft:dirt':'minecraft:air';const nav=createWorkerNavigation({...s.api,read:p=>{const b=s.read(p);return b?.typeId==='minecraft:grass_path'?{...b,isSolid:false}:b;}});assert.equal(nav.go(s.job,s.actor,{x:180,y:64,z:0},100),false);assert(s.r.entities.some(e=>e.typeId==='living_villages:worker_guide'));});

test('Quarry Operator respects a saved player pause without refueling or restarting the machine',()=>{
 const s=workerFixture(),machine={manualPaused:true,running:false,pending:null};
 const q=createWorkerQuarries({...s.api,machinery:{get:()=>machine,put:()=>{throw Error('Player pause must not be overwritten');}}});
 const job=s.put({...s.job,role:'quarry_operator',task:{kind:'quarry',site:{x:10,y:64,z:10},cursor:0,built:true}});
 assert.throws(()=>q.step(job,s.v,s.actor,100,{quarryLicense:true}),/paused by player/);
 assert.equal(machine.running,false);
});
