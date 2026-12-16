import fs from "node:fs";
import test from "node:test";
import assert from "node:assert/strict";
import {MEGAS,MEGA_VARIANTS} from "../packs/living_villages_bp/scripts/mega-catalog.js";
import {PROJECTS,createVillage,availableProjects,chooseProject,projectFor,nextProject,ready,parseState,SCHEMA,MAX_BUILDINGS} from "../packs/living_villages_bp/scripts/domain.js";
import {assignHomes} from "../packs/living_villages_bp/scripts/housing.js";
import {createAutonomy,AUTONOMY,autonomousChoice,validateAutonomy} from "../packs/living_villages_bp/scripts/autonomy.js";
import {PILLAGER_RESIDENT,PILLAGER_BUILDER,hostile,residentType,outpostAnchor} from "../packs/living_villages_bp/scripts/factions.js";
import {populationLimit} from "../packs/living_villages_bp/scripts/jobs.js";
import {saveState,loadState,SAVE} from "../packs/living_villages_bp/scripts/storage.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {newReinforcement} from "../packs/living_villages_bp/scripts/reinforcement.js";
const fresh=()=>{const v=createVillage({x:0,y:64,z:0});v.initialized=true;v.initialTarget=0;return v;};
const project=()=>({id:"cottage",variant:"gable",decorVersion:1});
function town(count=14,people=40) {
 const v=fresh();const houses=PROJECTS.flatMap(p=>p.variants.map(variant=>projectFor(p.id,variant))).filter(p=>!MEGAS[p.id]).sort((a,b)=>b.beds-a.beds);
 v.completed=houses.slice(0,count).map((p,i)=>({id:p.id,variant:p.variant,origin:{x:i*70,y:63,z:0},palette:PALETTES.desert,reinforcement:newReinforcement()}));
 v.residents=assignHomes(v.completed,Array.from({length:people},(_,i)=>({id:"person-"+i,role:"resident",home:null,work:null})));return v;
}
test("Building choice: a new settlement can commission all 89 families and every landmark composition",()=>{
 assert.equal(PROJECTS.length,89);assert.equal(Object.keys(MEGAS).length,35);assert.equal(Object.values(MEGA_VARIANTS).flat().length,105);
 for(const faction of ["friendly","pillager"]) {
  const v=fresh();if(faction==="pillager"){v.faction=faction;v.founders=["raider-1"];}
  v.populationLimit=16;
  const choices=availableProjects(v);assert.equal(new Set(choices.map(p=>p.id)).size,89);
  assert.equal(choices.filter(p=>MEGAS[p.id]).length,105);
  assert(chooseProject(v,"mega_empire","mega_empire_grand"));
  assert.equal(nextProject(v).variant,"mega_empire_grand");
 }
});
test("Building choice: duplicate layouts, capacity, active construction and materials still constrain work",()=>{
 const v=town(1,0),built=v.completed[0];assert(!chooseProject(v,built.id,built.variant));
 assert(chooseProject(v,"mega_empire",MEGA_VARIANTS.mega_empire[2]));assert(!ready(v));
 v.donations={...nextProject(v).needs};assert(ready(v));
 const projectBefore=structuredClone(v.project),creditBefore={...v.donations};v.pending={};
 assert.deepEqual(availableProjects(v),[]);assert(!chooseProject(v,"cottage","gable"));
 assert.deepEqual(v.project,projectBefore);assert.deepEqual(v.donations,creditBefore);
 const full=town(MAX_BUILDINGS,0);assert.deepEqual(availableProjects(full),[]);assert(!chooseProject(full,"mega_eiffel",MEGA_VARIANTS.mega_eiffel[0]));
});
test("Megas: saved commissions keep layout and supplies and remain ready after population loss",()=>{
 const v=town();chooseProject(v,"mega_empire",MEGA_VARIANTS.mega_empire[2]);v.donations={...nextProject(v).needs};const needs={...v.donations};v.residents=[];v.populationLimit=16;
 const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];assert.equal(restored.project.variant,MEGA_VARIANTS.mega_empire[2]);assert.deepEqual(restored.donations,needs);assert(ready(restored));
});
test("Autonomy: a small unpopulated settlement can select and fund a landmark",()=>{
 for(const faction of ["friendly","pillager"]) {
  const v=town(2,0);if(faction==="pillager"){v.faction=faction;v.founders=["raider-1"];}
  const choice=autonomousChoice(v);assert(MEGAS[choice.id]);
  const m=createAutonomy({save(){}});m.step(v,0);m.step(v,1200);
  assert(MEGAS[v.project.id]);assert(Object.values(v.donations).some(n=>n>0));assert.equal(v.autonomy.elapsed,1200);
 }
});
test("Autonomy: slow production keeps earned progress and carries saved away time across reloads",()=>{
 const v=fresh();v.project=project();let saves=0;const manager=createAutonomy({save(){saves++;}});
 assert(!manager.step(v,0));assert(!ready(v));
 for(let t=100;t<24000;t+=100)manager.step(v,t);assert(!ready(v));
 manager.step(v,24000);for(let t=24100;t<=36000;t+=100)manager.step(v,t);assert(ready(v));assert(saves>0);
 const elapsed=v.autonomy.elapsed;manager.step(v,2400000,{away:true});assert.equal(v.autonomy.elapsed,elapsed);assert.equal(v.autonomy.awayTicks,AUTONOMY.maxAway);
 const r=createAutonomy({save(){}});r.step(v,9999999);assert.equal(v.autonomy.elapsed,elapsed);assert.doesNotThrow(()=>validateAutonomy(v.autonomy));
});
test("Autonomy: players accelerate the last material, explicit projects/credit survive, and disabled towns stay still",()=>{
 const v=fresh();v.project=project();v.donations={logs:999};const manager=createAutonomy({save(){}});manager.step(v,0);
 for(let t=100;t<=12000;t+=100)manager.step(v,t);assert.equal(v.project.variant,"gable");assert.equal(v.donations.logs,999);assert(!ready(v));
 v.donations={...v.donations,...nextProject(v).needs};assert(ready(v));
 v.autonomy.enabled=false;const before=JSON.stringify({...v.autonomy,lastTick:12100}),supplies=JSON.stringify(v.donations);manager.step(v,12100);assert.equal(JSON.stringify(v.autonomy),before);assert.equal(JSON.stringify(v.donations),supplies);
});
test("Autonomy: mega funding needs at least two active hours and incomplete large requests keep earning",()=>{
 const v=town();chooseProject(v,"mega_eiffel",MEGA_VARIANTS.mega_eiffel[0]);const m=createAutonomy({save(){}});m.step(v,0);
 for(let t=100;t<144000;t+=100)m.step(v,t);assert(!ready(v));m.step(v,144000);
 assert.equal(v.autonomy.elapsed,AUTONOMY.megaMinimum);assert.doesNotThrow(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})));
 assert(Object.values(v.donations).some(n=>n>0));
});
test("Autonomy: housing priority, independent targets, blocked retries and save failure rollback",()=>{
 const v=fresh();assert(autonomousChoice(v).beds>=2);v.project=project();v.blocked=true;
 const m=createAutonomy({save(){}});m.step(v,0);for(let t=100;t<=5900;t+=100)m.step(v,t);assert(v.blocked);m.step(v,6000);assert(!v.blocked);
 const x=fresh(),before=JSON.stringify(x),bad=createAutonomy({save(){throw new Error("save");}});assert.throws(()=>bad.step(x,0));assert.throws(()=>bad.step(x,100));assert.equal(JSON.stringify(x),before);
 const large=town(10,24);assert.equal(populationLimit(large),128);large.populationLimit=16;assert.equal(populationLimit(large),16);
 large.faction="pillager";delete large.populationLimit;assert.equal(populationLimit(large),128);
});
test("Factions: old saves stay friendly, pillagers share building choice and malformed faction/autonomy data fail closed",()=>{
 const v=fresh();assert(!hostile(parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0]));
 v.faction="pillager";v.founders=["raider-1"];assert.equal(residentType(v),PILLAGER_RESIDENT);assert(availableProjects(v).some(p=>p.id==="mega_eiffel"));
 assert.doesNotThrow(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})));v.founders.push("raider-1");assert.throws(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})));
 v.founders=[];v.faction="unknown";assert.throws(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})));
 for(const a of [{enabled:true},{enabled:true,key:"",elapsed:-1,pulse:0,blockedTicks:0},{enabled:true,key:"",elapsed:0,pulse:1200,blockedTicks:0}])assert.throws(()=>validateAutonomy(a));
});
test("Factions: patrols alone cannot found camps, while a tall timber outpost can",()=>{
 assert(!outpostAnchor(()=>({typeId:"minecraft:air"}),{x:0,y:64,z:0}));
 assert(outpostAnchor(p=>({typeId:p.x>=-8 && p.x<=8 && p.z>=-8 && p.z<=8 ? "minecraft:dark_oak_planks" : "minecraft:air"}),{x:0,y:64,z:0}));
 assert(!outpostAnchor(p=>({typeId:p.y===65 ? "minecraft:dark_oak_planks" : "minecraft:air"}),{x:0,y:64,z:0}));
});
test("Large settlements: 64 additions round trip through bounded record shards and corrupt/missing chunks fail closed",()=>{
 const v=town(MAX_BUILDINGS,64);v.name="村の灯台 🏰";
 for(const b of v.completed)b.palette={...b.palette,source:{biomeId:"minecraft:desert",at:{x:b.origin.x+1,y:64,z:1}},local:{version:1,timber:"minecraft:sandstone",ground:"minecraft:sand",foliage:null,flower:null}};
 const state={schema:SCHEMA,villages:[v]},props=new Map(),cache=new Map();
 saveState(state,(k,value)=>props.set(k,value),cache);const raw=props.get("living_villages:v_"+v.id),ref=JSON.parse(raw).record;assert(ref,"Large town uses record shards");
 for(const value of props.values())if(typeof value==="string")assert(Buffer.byteLength(value)<=32767);
 assert.deepEqual(loadState(k=>props.get(k)),state);
 const name="living_villages:record_"+v.id+"__"+ref.id+"_0",old=props.get(name);props.set(name,"bad");assert.throws(()=>loadState(k=>props.get(k)));props.set(name,old);
 assert.throws(()=>loadState(k=>k===name ? undefined : props.get(k)));
 const pointer=props.get("living_villages:v_"+v.id);v.donations.logs=42;
 assert.throws(()=>saveState(state,(k,value)=>{if(k.startsWith("living_villages:record_"))throw new Error("storage");props.set(k,value);},cache));assert.equal(props.get("living_villages:v_"+v.id),pointer);
 assert.equal(loadState(k=>props.get(k)).villages[0].donations.logs,undefined);
});

test("Autonomy: existing partial donations pin the current request, and rare materials accrue once per ten pulses",()=>{
 const v=fresh();v.donations={logs:1};const expected=nextProject(v),m=createAutonomy({save(){}});m.step(v,0);m.step(v,100);assert.equal(v.project.id,expected.id);assert.equal(v.project.variant,expected.variant);
 const x=fresh();x.project={id:"enchanter",variant:"legacy",decorVersion:1};const a=createAutonomy({save(){}});a.step(x,0);
 for(let t=100;t<=24000;t+=100)a.step(x,t);x.donations["minecraft:amethyst_block"]=0;
 for(let t=24100;t<36000;t+=100)a.step(x,t);assert.equal(x.donations["minecraft:amethyst_block"],0);a.step(x,36000);assert.equal(x.donations["minecraft:amethyst_block"],1);
 x.pending={};const elapsed=x.autonomy.elapsed;for(let t=36100;t<=40000;t+=100)a.step(x,t);assert.equal(x.autonomy.elapsed,elapsed);
 assert.throws(()=>validateAutonomy({...x.autonomy,cycle:10}));
});
test("Hostile assets: separate illager entities keep role schedules, working foremen suppress combat, and no trade tables remain",()=>{
 const read=p=>JSON.parse(fs.readFileSync(new URL("../packs/"+p,import.meta.url),"utf8"));
 for(const id of ["pillager_resident","pillager_builder"]) {
  const b=read("living_villages_bp/entities/"+id+".json")["minecraft:entity"],r=read("living_villages_rp/entity/"+id+".entity.json")["minecraft:client_entity"].description;
  assert.equal(b.description.identifier,r.identifier);assert(b.components["minecraft:type_family"].family.includes("illager"));assert(!b.components["minecraft:type_family"].family.includes("villager"));
  assert(!JSON.stringify(b).includes("minecraft:economy_trade_table"));assert.equal(r.geometry.default,"geometry.pillager");assert(b.components["minecraft:persistent"]);
  if(id==="pillager_builder"){assert(b.component_groups["living_villages:idle"]["minecraft:behavior.melee_attack"]);assert(!b.component_groups["living_villages:working"]["minecraft:behavior.melee_attack"]);assert(b.events["living_villages:travel"].remove.component_groups.includes("living_villages:idle"));}
  else{assert(b.components["minecraft:behavior.nearest_attackable_target"]);assert(b.events["living_villages:work_baker"]);assert(b.events["living_villages:home"]);}
 }
});
