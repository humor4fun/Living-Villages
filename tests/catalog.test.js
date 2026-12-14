import test from "node:test";
import assert from "node:assert/strict";
import {VARIANTS,blueprint,MAX_PLAN_CELLS} from "../packs/living_villages_bp/scripts/blueprints.js";
import {PROJECTS,createVillage,projectFor,chooseProject,nextProject,availableProjects,buildingKey,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";
import {assignHomes,planStaffing,validateResidents} from "../packs/living_villages_bp/scripts/housing.js";
import {saveState,loadState,SAVE} from "../packs/living_villages_bp/scripts/storage.js";

for(const project of PROJECTS) for(const variant of VARIANTS[project.id]) {
  test(`${project.id}:${variant}: usable beds, entrances, workplaces and contribution budget`,()=>{
    const p=blueprint(project.id,variant),lookup=new Map(p.blocks.map(b=>[`${b.x},${b.y},${b.z}`,b]));
    assert(p.blocks.length<=MAX_PLAN_CELLS);
    assert.equal(lookup.size,p.width*p.depth*p.height);
    for(const b of p.blocks) assert(b.x>=0 && b.x<p.width && b.y>=0 && b.y<p.height && b.z>=0 && b.z<p.depth);
    for(const b of p.beds) {
      assert.equal(lookup.get(`${b.x},${b.y},${b.z}`).type,"minecraft:bed");
      assert.equal(lookup.get(`${b.x},${b.y},${b.z+1}`).type,"minecraft:bed");
      assert.equal(lookup.get(`${b.x},${b.y+1},${b.z}`).type,"minecraft:air");
    }
    if(!p.rooms) {
    const passable=(x,z)=>{
      if(x<0 || x>=p.width || z<0 || z>=p.depth)return false;
      return [1,2].every(y=>["minecraft:air","minecraft:wooden_door"].includes(lookup.get(`${x},${y},${z}`)?.type));
    };
    const visited=new Set(),queue=[];
    for(let x=0;x<p.width;x++) for(const z of [0,p.depth-1]) if(passable(x,z))queue.push([x,z]);
    for(let z=0;z<p.depth;z++)for(const x of [0,p.width-1])if(passable(x,z))queue.push([x,z]);
    while(queue.length) {
      const [x,z]=queue.shift(),key=`${x},${z}`;
      if(visited.has(key))continue;visited.add(key);
      for(const [dx,dz] of [[1,0],[-1,0],[0,1],[0,-1]])if(passable(x+dx,z+dz) && !visited.has(`${x+dx},${z+dz}`))queue.push([x+dx,z+dz]);
    }
    for(const b of p.beds) assert([[1,0],[-1,0],[0,-1]].some(([dx,dz])=>visited.has(`${b.x+dx},${b.z+dz}`)),"A resident can reach a side of every bed");
    for(const work of p.workplaces) {
      assert(visited.has(`${work.x},${work.z}`),"Worker standing area is accessible");
      assert.notEqual(lookup.get(`${work.station.x},${work.station.y},${work.station.z}`).type,"minecraft:air");
    }
    }
    const bill=billOfMaterials(p),cost=projectFor(project.id,variant).needs;
    for(const [id,n] of Object.entries(cost)) assert(n/bill[id]<0.30);
  });
}
const building=(id,variant,x=0)=>({id,variant,origin:{x,y:63,z:0}});
test("Standalone workshop employs an existing housed villager and retains their home",()=>{
  const houses=[building("cottage","legacy"),building("repair","workshop",40)];
  const resident={id:"villager",role:"resident",home:{building:"cottage:legacy",bed:0},work:null};
  const [job]=planStaffing(houses,[resident]);
  assert.equal(job.id,"villager");assert.equal(job.home.building,"cottage:legacy");assert.equal(job.work.building,"repair:workshop");
});
test("Attached shop reserves its own housing for a new shopkeeper",()=>{
  const [job]=planStaffing([building("trader","shop_home")],[]);
  assert.equal(job.role,"trader");assert.equal(job.home.building,"trader:shop_home");
  assert.equal(job.work.building,"trader:shop_home");assert.equal(job.id,undefined);
});
test("Standalone shops wait for housing instead of spawning homeless workers",()=>{
  assert.deepEqual(planStaffing([building("trader","store")],[]),[]);
  const [job]=planStaffing([building("trader","store"),building("cottage","longhouse",40)],[]);
  assert.equal(job.home.building,"cottage:longhouse");assert.equal(job.work.building,"trader:store");
});
test("Multiple workplaces cannot hire the same villager or reserve the same bed",()=>{
  const buildings=[building("cottage","longhouse"),building("blacksmith","forge",30),building("repair","workshop",60)];
  const resident={id:"resident",role:"resident",home:{building:"cottage:longhouse",bed:0},work:null};
  const jobs=planStaffing(buildings,[resident]);
  assert.equal(jobs.length,2);
  assert.equal(jobs.filter(j=>j.id==="resident").length,1);
  const records=jobs.map((job,i)=>({id:job.id ?? `new-${i}`,role:job.role,home:job.home,work:job.work}));
  assert.doesNotThrow(()=>validateResidents(buildings,records));
  assert.throws(()=>validateResidents(buildings,[records[0],{...records[1],home:records[0].home}]));
});
test("Choosing variants preserves credit, rejects duplicates and survives reload",()=>{
  const v=createVillage({x:0,y:64,z:0});v.donations={logs:8};
  assert(chooseProject(v,"blacksmith","forge_home"));
  assert.equal(nextProject(v).variant,"forge_home");assert.deepEqual(v.donations,{logs:8});
  const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];
  assert.equal(nextProject(restored).variant,"forge_home");
  v.completed.push(building("blacksmith","forge_home"));v.project=null;
  assert(!chooseProject(v,"blacksmith","forge_home"));
  assert(availableProjects(v).some(p=>buildingKey(p)==="blacksmith:forge"));
  v.pending={};assert(!chooseProject(v,"repair","workshop"));
});
test("Earlier saves retain original blueprint variants and current contributions",()=>{
  const v=createVillage({x:0,y:64,z:0});delete v.project;delete v.residents;
  v.completed=[{id:"cottage",origin:{x:20,y:63,z:0}}];v.donations={logs:2};
  const restored=parseState(JSON.stringify({schema:2,villages:[v]})).villages[0];
  assert.equal(restored.completed[0].variant,"legacy");assert.equal(nextProject(restored).id,"market");
  assert.deepEqual(restored.donations,{logs:2});assert.deepEqual(restored.residents,[]);
});
test("Growing villages use separate property records and reject missing records",()=>{
  const props=new Map(),cache=new Map(),v=createVillage({x:0,y:64,z:0});
  const state={schema:SCHEMA,villages:[v]};saveState(state,(k,value)=>props.set(k,value),cache);
  assert.equal(JSON.parse(props.get(SAVE)).villageIds.length,1);
  assert.deepEqual(loadState(k=>props.get(k)),state);
  assert.throws(()=>loadState(k=>k===SAVE ? props.get(k) : undefined));
});

test("Themed towns retain room for residents and a terrain journal within the property byte limit",async()=>{
  const {PALETTES}=await import("../packs/living_villages_bp/scripts/palettes.js");
  const v=createVillage({x:0,y:64,z:0});v.palette=PALETTES.desert;
  const options=Object.entries(VARIANTS).flatMap(([id,variants])=>variants.map(variant=>({id,variant}))).sort((a,b)=>blueprint(b.id,b.variant).beds.length-blueprint(a.id,a.variant).beds.length);
  for(const [index,b] of options.slice(0,15).entries())v.completed.push({...b,palette:PALETTES.desert,origin:{x:index*40,y:63,z:0}});
  v.residents=assignHomes(v.completed,Array.from({length:24},(_,i)=>({id:'resident-'+i,role:'resident',home:null,work:null})));
  const next=options.find(b=>!v.completed.some(done=>buildingKey(done)===buildingKey(b)));
  v.project={...next,palette:PALETTES.desert};
  v.pending={...v.project,phase:'initial',origin:{x:0,y:63,z:100},terrain:{palette:[['minecraft:air',{}],['minecraft:grass_block',{}]],runs:blueprint(next.id,next.variant).blocks.map((_,i)=>[i%2,1])}};
  const props=new Map();saveState({schema:SCHEMA,villages:[v]},(k,value)=>props.set(k,value),new Map());
  assert(Buffer.byteLength(props.get('living_villages:v_'+v.id))<30000);
  assert.doesNotThrow(()=>loadState(k=>props.get(k)));
  v.name='🪵'.repeat(8000);
  assert.throws(()=>saveState({schema:SCHEMA,villages:[v]},()=>{},new Map()),/too large/);
});
