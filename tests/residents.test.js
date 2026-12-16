import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {JOBS,SPECIALISTS,CUSTOM_RESIDENT,POPULATION,workplacesFor,populationLimit,residentPhase} from "../packs/living_villages_bp/scripts/jobs.js";
import {createResidents} from "../packs/living_villages_bp/scripts/residents-runtime.js";
import {housingSlots,validateResidents} from "../packs/living_villages_bp/scripts/housing.js";
import {CATALOG_VARIANTS,blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {createVillage,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {resetRuntime,world,permutation} from "./fixtures.mjs";
import {navigate} from "./navigation.mjs";
import {saveState,loadState,utf8Bytes} from "../packs/living_villages_bp/scripts/storage.js";
const b=(id="cottage",variant="legacy",x=0)=>({id,variant,origin:{x,y:63,z:0},decorVersion:1});
function setup(buildings=[b()]) {
  const r=resetRuntime(),v=createVillage({x:0,y:64,z:0});v.initialized=true;v.completed=buildings;
  const state={schema:SCHEMA,villages:[v]};let fail=false;
  const put=building=>{const p=blueprint(building.id,building.variant,building.palette,building.layoutSeed ?? 0,building.decorVersion ?? 0);for(const cell of p.blocks)r.blocks.set(`${cell.x+building.origin.x},${cell.y+building.origin.y},${cell.z+building.origin.z}`,permutation(cell.type,cell.states));};
  buildings.forEach(put);
  const manager=createResidents({world,getState:()=>state,save(){if(fail)throw new Error("Injected resident save failure");r.props.set("resident_test",JSON.stringify(state));}});
  return {r,v,state,manager,put,fail(value){fail=value;}};
}
test("Specialist jobs: twenty useful profiles, five offers each and all jobs have real workplaces",()=>{
  assert.equal(Object.keys(SPECIALISTS).length,20);const roles=new Set();
  for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants) {
    const building=b(id,variant),plan=blueprint(id,variant,null,0,1),before=JSON.stringify(plan),jobs=workplacesFor(building);
    const n=navigate(plan);
    assert.equal(new Set(jobs.map(j=>String(j.slot))).size,jobs.length);
    for(const job of jobs) {
      roles.add(job.role);
      if(typeof job.slot==="string") {
        assert(job.slot.startsWith("role:"));assert(n.visited.has(`${job.x},${job.y},${job.z}`),id+":"+variant+":"+job.role+" is reachable");
        assert.equal(n.get(job.station.x,job.station.y,job.station.z).type,job.stationType);
      }
    }
    assert.equal(JSON.stringify(blueprint(id,variant,null,0,1)),before,"Jobs never alter existing structure cells");
  }
  for(const [role,job] of Object.entries(SPECIALISTS)){assert(roles.has(role),role+" can be hired");assert.equal(job.offers.length,5);assert(job.offers.every(o=>o.n>0 && o.n<=64));}
});
test("Population: intact spare beds fill gradually, with unique homes, persisted cooldown and no endless arrivals",()=>{
  const s=setup();assert.equal(populationLimit(s.v),128);assert(s.manager.immigrate(s.v));assert.equal(s.v.residents.length,1);assert.equal(s.manager.immigrate(s.v),false);
  for(let i=0;i<10;i++){s.r.absoluteTime=(s.r.absoluteTime ?? world.getAbsoluteTime())+400;s.manager.reconcile(s.v);s.manager.immigrate(s.v);}
  assert.equal(s.v.residents.length,housingSlots(s.v.completed).length);assert.equal(new Set(s.v.residents.map(r=>r.home.building+":"+r.home.bed)).size,s.v.residents.length);
  const saved=parseState(s.r.props.get("resident_test"));assert.equal(saved.villages[0].lastResidentArrival,s.v.lastResidentArrival);assert.doesNotThrow(()=>validateResidents(s.v.completed,s.v.residents));
});
test("Population: broken or unloaded beds, construction and no housing do not admit homeless villagers",()=>{
  for(const mode of ["broken","unloaded","building","no homes"]) {
    const s=setup(mode==="no homes" ? [] : [b()]);
    if(mode==="building")s.v.pending={phase:"building"};
    if(mode==="broken" || mode==="unloaded")for(const home of housingSlots(s.v.completed)) {
      const p={x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};
      if(mode==="broken")s.r.dimension.getBlock(p).setType("minecraft:air");else(s.r.unloaded ??= new Set()).add(`${p.x},${p.y},${p.z}`);
    }
    assert.equal(s.manager.immigrate(s.v),false,mode);assert.equal(s.v.residents.length,0);
  }
});
test("Population: original untagged villagers keep their identity, trades and native inventory",()=>{
  const s=setup(),original=s.r.dimension.spawnEntity("minecraft:villager_v2",{x:50,y:64,z:0});
  original.nameTag="Old friend";const inventory={precious:"named keepsake"};original.inventory=inventory;
  s.manager.tick([s.v]);assert(!s.v.residents.some(r=>r.id===original.id));
  assert.equal(original.nameTag,"Old friend");assert.equal(original.inventory,inventory);assert.deepEqual(original.events,[]);
});
test("Population: unloaded saved entities keep their beds and are not replaced as dead",()=>{
  const s=setup();s.manager.immigrate(s.v);const first=s.v.residents[0],actor=s.r.entities[0];actor.isValid=false;
  s.r.absoluteTime=world.getAbsoluteTime()+400;s.manager.reconcile(s.v);s.manager.immigrate(s.v);
  assert(s.v.residents.some(r=>r.id===first.id));assert.equal(s.v.residents.length,2);assert.notEqual(s.v.residents[1].home.bed,first.home.bed);
});
test("Population: ordinary spawn/save failures return the bed and remove partially created actors",()=>{
  for(const mode of ["spawn","save"]) {
    const s=setup();if(mode==="spawn")s.r.failSpawnAt=1;else s.fail(true);
    assert.throws(()=>s.manager.immigrate(s.v));assert.equal(s.v.residents.length,0);assert.equal(s.v.lastResidentArrival,undefined);assert.equal(s.r.entities.filter(e=>e.isValid).length,0);
    s.fail(false);s.r.failSpawnAt=-1;assert(s.manager.immigrate(s.v));assert.equal(s.v.residents.length,1);
  }
});
test("Resident recovery: a tagged actor missing from the save is adopted into its original home once",()=>{
  const s=setup();s.manager.immigrate(s.v);const first=s.v.residents[0];s.v.residents=[];s.manager.reconcile(s.v);s.manager.reconcile(s.v);
  assert.equal(s.v.residents.length,1);assert.equal(s.v.residents[0].id,first.id);assert.deepEqual(s.v.residents[0].home,first.home);assert.equal(s.r.entities.filter(e=>e.isValid).length,1);
});
test("Specialist hiring: a citizen becomes a baker without replacing their entity or taking another bed",()=>{
  const s=setup();s.manager.immigrate(s.v);const first={...s.v.residents[0]},actor=s.r.entities[0],shop=b("bakery","hearth_bakery",30);shop.palette=PALETTES.desert;s.v.completed.push(shop);s.put(shop);
  s.manager.reconcile(s.v);const record=s.v.residents.find(r=>r.id===first.id);assert.equal(record.role,"baker");assert.deepEqual(record.home,first.home);assert.equal(actor.typeId,CUSTOM_RESIDENT);assert(actor.events.includes("living_villages:job_baker"));assert(actor.events.includes("living_villages:style_1"));assert(actor.nameTag.endsWith("the Baker"));
  assert.doesNotThrow(()=>parseState(s.r.props.get("resident_test")));
});
test("Promotion recovery: failed save never rerolls a citizen's trades; failed setup retries from the saved assignment",()=>{
  for(const mode of ["save","event"]) {
    const s=setup();s.manager.immigrate(s.v);const actor=s.r.entities[0],shop=b("bakery","hearth_bakery",30);s.v.completed.push(shop);s.put(shop);
    const trigger=actor.triggerEvent;if(mode==="save")s.fail(true);else actor.triggerEvent=function(event){if(event==="living_villages:job_baker")throw new Error("Injected role setup failure");return trigger.call(this,event);};
    assert.throws(()=>s.manager.reconcile(s.v));assert.equal(actor.getDynamicProperty("living_villages:role"),"citizen");assert.equal(s.v.residents[0].role,mode==="save" ? "citizen" : "baker");
    s.fail(false);actor.triggerEvent=trigger;s.manager.reconcile(s.v);assert.equal(s.v.residents[0].role,"baker");assert.equal(actor.getDynamicProperty("living_villages:role"),"baker");assert.equal(s.v.residents[0].id,actor.id);
  }
});
test("Daily life: specialists visit work/gather/home and restock at their station at most once per day",()=>{
  const s=setup();s.manager.immigrate(s.v);const shop=b("bakery","hearth_bakery",30);s.v.completed.push(shop);s.put(shop);s.manager.reconcile(s.v);
  const r=s.v.residents.find(r=>r.role==="baker"),actor=s.r.entities.find(e=>e.id===r.id),job=workplacesFor(shop).find(j=>j.slot===r.work.slot);
  actor.location={x:shop.origin.x+job.station.x,y:shop.origin.y+job.station.y,z:shop.origin.z+job.station.z};s.manager.activities(s.v);s.manager.activities(s.v);
  assert.equal(actor.events.filter(e=>e==="living_villages:resupply").length,1);assert(actor.events.includes("living_villages:work_baker"));
  s.r.timeOfDay=10000;s.manager.activities(s.v);assert(actor.events.includes("living_villages:gather"));s.r.timeOfDay=14000;s.manager.activities(s.v);assert(actor.events.includes("living_villages:home"));
  s.r.absoluteTime=world.getAbsoluteTime()+24000;s.r.timeOfDay=2000;s.manager.activities(s.v);assert.equal(actor.events.filter(e=>e==="living_villages:resupply").length,2);
  assert.deepEqual([0,2000,10000,14000].map(residentPhase),["home","work","gather","home"]);
});
test("Population limits: two loaded settlements independently admit 128 and retain stable homes through reload",()=>{
  const buildings=[];let beds=0;
  for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants) {
    if(beds>=132 || ["bunker","survival_vault"].includes(id))continue;
    const building=b(id,variant,buildings.length*80);
    const slots=housingSlots([building]);if(!slots.length)continue;
    buildings.push(building);beds+=slots.length;
  }
  const s=setup(buildings),other=createVillage({x:0,y:64,z:1000});other.id="second-town";other.initialized=true;
  other.completed=buildings.map(building=>({...building,origin:{...building.origin,z:1000}}));other.completed.forEach(s.put);s.state.villages.push(other);
  for(let n=0;n<128;n++) {
    s.r.absoluteTime=n*400;
    assert(s.manager.immigrate(s.v),"first settlement arrival "+n);
    assert(s.manager.immigrate(other),"second settlement arrival "+n);
  }
  assert.deepEqual(s.state.villages.map(v=>v.residents.length),[128,128]);
  assert.equal(s.manager.loadedCount(),256);s.r.absoluteTime+=400;
  assert(!s.manager.immigrate(s.v));assert(!s.manager.immigrate(other));
  const homes=s.state.villages.map(v=>v.residents.map(r=>r.home));
  const reloaded=parseState(JSON.stringify(s.state));
  assert.deepEqual(reloaded.villages.map(v=>v.residents.map(r=>r.home)),homes);
  for(const v of s.state.villages)assert.equal(new Set(v.residents.map(r=>r.home.building+":"+r.home.bed)).size,128);
  s.v.populationLimit=16;s.manager.reconcile(s.v);assert.equal(s.v.residents.length,128);assert(!s.manager.canAdd(s.v));
  // Exercise real record sharding, including non-ASCII expansion and assigned
  // home/work fields, rather than only the domain JSON parser.
  for(const v of s.state.villages) {
    v.name="村🌲".repeat(40);
    for(const [n,r] of v.residents.entries())r.name=`住民🌲${n} ${"É".repeat(65)}`;
    const resident=v.residents.find(r=>r.work)??v.residents[0];
    if(!resident.work){const building=v.completed.find(b=>workplacesFor(b).length),job=workplacesFor(building)[0];resident.role=job.role;resident.work={building:`${building.id}:${building.variant}`,slot:job.slot};}
    resident.manualRole=true;
  }
  const props=new Map(),cache=new Map();let maxBytes=0;
  saveState(s.state,(key,value)=>{
    if(typeof value==="string"){const bytes=utf8Bytes(value);assert(bytes<=32767,"Native string UTF-8 limit: "+key);maxBytes=Math.max(maxBytes,bytes);}
    props.set(key,value);
  },cache);
  for(const v of s.state.villages)assert(JSON.parse(props.get(`living_villages:v_${v.id}`)).record.count>1,"Full Unicode roster uses actual record shards");
  assert(maxBytes<=32767);assert([...props.keys()].some(key=>key.startsWith("living_villages:record_")));
  const restored=loadState(key=>props.get(key),new Map());assert.deepEqual(restored,s.state);
  assert.deepEqual(restored.villages.map(v=>v.residents.length),[128,128]);
  assert.equal(populationLimit(restored.villages[0]),16);
});
test("Population targets: every previous explicit lower target survives migration and stops admission",()=>{
  for(const target of [16,32,48,64]) {
    const s=setup();s.v.populationLimit=target;
    s.v.residents=Array.from({length:target},(_,n)=>({id:"saved-"+n,role:"resident",home:null,work:null}));
    const loaded=parseState(JSON.stringify(s.state)).villages[0];assert.equal(populationLimit(loaded),target);
    assert(!s.manager.immigrate(s.v));assert.equal(s.v.residents.length,target);
  }
});
test("Resident scheduler: bounded town batches and activities eventually visit every saved resident",()=>{
  const s=setup([]);s.state.villages=Array.from({length:5},(_,n)=>({...createVillage({x:n*200,y:64,z:0}),id:"town-"+n,initialized:true,residents:[]}));
  for(const v of s.state.villages)for(let n=0;n<128;n++) {
    const e=s.r.dimension.spawnEntity(CUSTOM_RESIDENT,{x:v.center.x,y:64,z:n});
    v.residents.push({id:e.id,role:"citizen",kind:"custom",home:null,work:null});
  }
  // Missing native actors still consume their place in rotation without culling.
  const first=s.state.villages[0].residents[0];s.r.entities.find(e=>e.id===first.id).isValid=false;
  for(let tick=0;tick<20;tick++) {
    const before=s.r.entities.filter(e=>e.events.includes("living_villages:work_citizen")||e.events.includes("living_villages:gather")).length;
    s.manager.tick(s.state.villages);
    const after=s.r.entities.filter(e=>e.events.includes("living_villages:gather")).length;
    assert(after-before<=POPULATION.settlementsPerScan*POPULATION.activitiesPerScan);
  }
  assert.equal(s.r.entities.filter(e=>e.events.includes("living_villages:gather")).length,639);
  assert(s.state.villages[0].residents.some(r=>r.id===first.id));
});
test("Saved populations: optional settings migrate implicitly while invalid limits and unknown custom roles fail closed",()=>{
  const s=setup();assert.equal(populationLimit(parseState(JSON.stringify(s.state)).villages[0]),128);
  s.v.populationLimit=500;assert.throws(()=>parseState(JSON.stringify(s.state)));delete s.v.populationLimit;
  s.manager.immigrate(s.v);s.v.residents[0].role="unknown_job";assert.throws(()=>parseState(JSON.stringify(s.state)));
});
test("Resident stock: intact workplaces replenish daily even when native path selection stays elsewhere",()=>{
  const s=setup();s.manager.immigrate(s.v);const shop=b("bakery","hearth_bakery",30);s.v.completed.push(shop);s.put(shop);s.manager.reconcile(s.v);
  const baker=s.v.residents.find(r=>r.role==="baker"),actor=s.r.entities.find(e=>e.id===baker.id);assert(actor.location.x<30);s.manager.activities(s.v);assert(actor.events.includes("living_villages:resupply"));
  const job=workplacesFor(shop).find(j=>j.slot===baker.work.slot),at={x:shop.origin.x+job.station.x,y:shop.origin.y+job.station.y,z:shop.origin.z+job.station.z};s.r.dimension.getBlock(at).setType("minecraft:air");
  s.r.absoluteTime=world.getAbsoluteTime()+24000;s.manager.activities(s.v);assert.equal(actor.events.filter(x=>x==="living_villages:resupply").length,1);
});
test("Residents: player names are preserved through promotion and nearly full town records defer new births",()=>{
  const s=setup();s.manager.immigrate(s.v);const actor=s.r.entities[0];actor.nameTag="My Kid's Friend";const shop=b("bakery","hearth_bakery",30);s.v.completed.push(shop);s.put(shop);s.manager.reconcile(s.v);assert.equal(actor.nameTag,"My Kid's Friend");
  const t=setup();t.v.padding="x".repeat(POPULATION.recordAdmissionBytes);assert.equal(t.manager.immigrate(t.v),false);assert.equal(t.r.entities.length,0);
});
test("Worker assets: all roles have distinct trade tables, native clothing references and repeatable daily schedules",()=>{
  const load=p=>JSON.parse(fs.readFileSync(new URL("../packs/"+p,import.meta.url),"utf8"));
  const e=load("living_villages_bp/entities/resident.json")["minecraft:entity"],visual=load("living_villages_rp/entity/resident.entity.json")["minecraft:client_entity"].description;
  assert.equal(e.description.identifier,CUSTOM_RESIDENT);assert.equal(visual.identifier,CUSTOM_RESIDENT);
  const signatures=new Set();for(const role of Object.keys(JOBS)) {
    const table=load("living_villages_bp/trading/jobs/"+role+".json"),group=e.component_groups["living_villages:job_"+role];
    assert.equal(table.tiers[0].trades.length,JOBS[role].offers.length);if(JOBS[role].offers.length)assert(group["minecraft:economy_trade_table"].persist_trades);else assert.equal(group["minecraft:economy_trade_table"],undefined);assert(e.events["living_villages:work_"+role]);assert(visual.textures[role]);
    if(Object.hasOwn(SPECIALISTS,role))signatures.add(JSON.stringify(table));
  }
  assert.equal(signatures.size,20);for(const phase of ["home","gather","work"])assert(e.events["living_villages:"+phase].remove.component_groups.includes("living_villages:resupply"));
});
test('Manual professions: a chosen trading role can staff its matching workshop without replacing a retired citizen',()=>{
 for(const role of ['citizen','baker']){const s=setup();s.manager.immigrate(s.v);const r=s.v.residents[0];r.role=role;r.manualRole=true;const shop=b('bakery','hearth_bakery',30);s.v.completed.push(shop);s.put(shop);s.manager.reconcile(s.v);const saved=s.v.residents.find(t=>t.id===r.id);assert.equal(saved.role,role);assert.equal(saved.manualRole,true);if(role==='baker')assert.equal(saved.work.building,'bakery:hearth_bakery');else assert.equal(saved.work,null);}
});
