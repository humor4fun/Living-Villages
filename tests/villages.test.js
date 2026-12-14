import test from "node:test";
import assert from "node:assert/strict";
import {createVillage, closestVillage, donationPlan, ready, visitorDue, parseState, PROJECTS,SCHEMA,stage,remainingCredit,projectFor} from "../packs/living_villages_bp/scripts/domain.js";
import {blueprint, inspectSite, candidateSites, overlaps,MAX_PLAN_CELLS} from "../packs/living_villages_bp/scripts/blueprints.js";
import {billOfMaterials,contributionCost,CONTRIBUTION_RATE} from "../packs/living_villages_bp/scripts/economy.js";
import {snapshot,expandSnapshot} from "../packs/living_villages_bp/scripts/journal.js";

function inspect(getBlock, origin, plan) {
  const iterator=inspectSite(getBlock,origin,plan);
  let step=iterator.next();
  while(!step.done) step=iterator.next();
  return step.value;
}
const center={x:0,y:63,z:0};
const flat=p=>({typeId:p.y===63 ? "minecraft:grass_block" : "minecraft:air"});

test("Different discovered villages start at all three development targets, deterministically",()=>{
  const targets=new Set();
  for(let x=-1000;x<=1000;x+=100) {
    const village=createVillage({x,y:64,z:40});
    assert.deepEqual(village,createVillage({x,y:64,z:40}));
    targets.add(village.initialTarget);
  }
  assert.deepEqual([...targets].sort(),[0,1,2]);
});
test("A second player finds the same village; distant villages remain independent",()=>{
  const first=createVillage(center), second=createVillage({x:500,y:63,z:0});
  assert.equal(closestVillage([first,second],{x:50,z:20}),first);
  assert.equal(closestVillage([first,second],{x:490,z:20}),second);
  assert.equal(closestVillage([first,second],{x:250,z:0}),undefined);
});
test("Shared donations cap at remaining needs across multiple slots and players",()=>{
  const village=createVillage(center);
  village.donations={logs:PROJECTS[0].needs.logs-4};
  const first=donationPlan(village,[{typeId:"minecraft:oak_log",amount:3},{typeId:"minecraft:oak_log",amount:64},{typeId:"minecraft:diamond",amount:64}]);
  assert.deepEqual(first.map(e=>e.amount),[3,1]);
  for(const entry of first) village.donations[entry.resource]+=entry.amount;
  assert.deepEqual(donationPlan(village,[{typeId:"minecraft:oak_log",amount:64}]),[]);
  assert.equal(ready(village),false);
  village.donations={...PROJECTS[0].needs};
  assert.equal(ready(village),true);
});
test("Named or enchanted materials and unrelated items are never taken",()=>{
  const v=createVillage(center);
  assert.deepEqual(donationPlan(v,[{typeId:"minecraft:oak_log",amount:64,protected:true},{typeId:"minecraft:dirt",amount:64}]),[]);
});
test("Contribution progress and development survive reload without new random rolls",()=>{
  const v=createVillage(center);
  v.donations={logs:11};
  const raw=JSON.stringify({schema:SCHEMA,villages:[v]});
  assert.deepEqual(parseState(raw).villages[0],v);
  assert.throws(()=>parseState('{broken'));
  assert.throws(()=>parseState(JSON.stringify({schema:99,villages:[]})));
  v.pending={id:"cottage",origin:center};
  assert.throws(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})),/interrupted/);
});
test("No daily visitor duplication after reload, at night, or before a market",()=>{
  const v=createVillage(center); v.initialized=true;
  assert.equal(visitorDue(v,4,2000),false);
  v.completed=[{id:"cottage",origin:center},{id:"market",origin:{x:30,y:63,z:0}}];
  assert.equal(visitorDue(v,4,2000),true);
  v.lastVisitorDay=4;
  const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];
  assert.equal(visitorDue(restored,4,2000),false);
  assert.equal(visitorDue(restored,5,14000),false);
  assert.equal(visitorDue(restored,5,2000),true);
  assert.equal(visitorDue(restored,3,2000),false); // Time moved backwards.
});
for(const {id} of PROJECTS) {
  test(`${id}: plans fit bounds, have unique cells and unobstructed arrival points`,()=>{
    const p=blueprint(id);
    const cells=new Map();
    for(const b of p.blocks) {
      assert(b.x>=0 && b.x<p.width && b.y>=0 && b.y<p.height && b.z>=0 && b.z<p.depth);
      const key=`${b.x},${b.y},${b.z}`;
      assert(!cells.has(key)); cells.set(key,b);
    }
    for(const a of p.arrivals) {
      assert(cells.has(`${a.x},0,${a.z}`));
      assert.equal(cells.get(`${a.x},${a.y},${a.z}`).type,"minecraft:air");
      assert.equal(cells.get(`${a.x},${a.y+1},${a.z}`).type,"minecraft:air");
    }
    assert.equal(inspect(flat,center,p),true);
    assert(p.blocks.length<=MAX_PLAN_CELLS,"Bounded recoverable building transaction");
  });
  test(`${id}: refuses water, hills, existing structures and unloaded blocks without edits`,()=>{
    const plan=blueprint(id);
    for(const type of ["minecraft:chest","minecraft:stone","minecraft:water","minecraft:oak_log"]) {
      assert.equal(inspect(p=>p.x===2 && p.z===2 && p.y===65 ? {typeId:type} : flat(p),center,plan),false);
    }
    assert.equal(inspect(p=>p.x===2 && p.z===2 && p.y===63 ? {typeId:"minecraft:air"} : flat(p),center,plan),false);
    assert.equal(inspect(p=>p.x===2 && p.z===2 ? undefined : flat(p),center,plan),false);
  });
}
test("Outskirts search is bounded and excludes previously built plots",()=>{
  const cottage=blueprint("cottage"), market=blueprint("market");
  assert.equal(candidateSites(center,cottage).length,24);
  assert.equal(overlaps(center,cottage,{x:5,y:63,z:0},market),true);
  assert.equal(overlaps(center,cottage,{x:40,y:63,z:0},market),false);
});
test("Each builder request stays below 30% of recipe-equivalent materials, including special costs",()=>{
  for(const project of PROJECTS) {
    const bill=billOfMaterials(blueprint(project.id,project.variant,null,0,1));
    assert.deepEqual(project.needs,contributionCost(blueprint(project.id,project.variant,null,0,1),project.special));
    for(const [resource,n] of Object.entries(project.needs)) {
      assert(n<=bill[resource]*CONTRIBUTION_RATE+1e-8);
      assert(n/bill[resource]<0.30);
    }
    assert(Object.values(project.needs).reduce((a,b)=>a+b,0) / Object.values(bill).reduce((a,b)=>a+b,0) <0.30);
    if(!project.special) assert(Object.keys(project.needs).every(id=>["logs","wool","minecraft:sand","minecraft:cobblestone"].includes(id)));
  }
  assert(PROJECTS.find(p=>p.special).needs["minecraft:amethyst_block"]>0);
});
test("Mixed nearby logs and wool share a single goal and never overcharge",()=>{
  const v=createVillage(center);
  const result=donationPlan(v,[{typeId:"minecraft:birch_log",amount:10},{typeId:"minecraft:spruce_log",amount:64},{typeId:"minecraft:oak_log",amount:64},{typeId:"minecraft:red_wool",amount:64}]);
  assert.equal(result.filter(e=>e.resource==="logs").reduce((n,e)=>n+e.amount,0),PROJECTS[0].needs.logs);
  assert.equal(result.find(e=>e.resource==="wool").amount,PROJECTS[0].needs.wool);
});
test("Schema-1 contributions migrate to cheaper goals without losing village credit",()=>{
  const v=createVillage(center);delete v.builderId;
  v.donations={"minecraft:oak_log":48,"minecraft:white_wool":16,"minecraft:cobblestone":64};
  const state=parseState(JSON.stringify({schema:1,villages:[v]}));
  assert.equal(state.schema,SCHEMA);
  const restored=state.villages[0],oldCost=projectFor("cottage","legacy").needs;
  assert.equal(restored.builderId,null);
  assert.deepEqual(restored.donations,{logs:48,wool:16,"minecraft:cobblestone":64});
  assert.deepEqual(remainingCredit(restored),{logs:48-oldCost.logs,wool:16-oldCost.wool,"minecraft:cobblestone":64-oldCost["minecraft:cobblestone"]});
});
test("Optional special buildings keep a thriving village's stage",()=>{
  const v=createVillage(center);
  v.completed=PROJECTS.map(p=>({id:p.id,origin:center}));
  assert.equal(stage(v),"Thriving village");
});
test("Terrain journals round-trip and reject malformed or oversized runs",()=>{
  const original=Array.from({length:968},(_,i)=>({type:{id:i<121 ? "minecraft:grass_block" : "minecraft:air"},getAllStates(){return {};}}));
  const encoded=snapshot(original);
  assert(JSON.stringify(encoded).length<200);
  assert.equal(expandSnapshot(encoded,968).length,968);
  assert.equal(expandSnapshot(encoded,968)[120][0],"minecraft:grass_block");
  assert.equal(expandSnapshot(encoded,968)[121][0],"minecraft:air");
  assert.throws(()=>expandSnapshot({palette:encoded.palette,runs:[[0,9999999]]},968));
  assert.throws(()=>expandSnapshot({palette:encoded.palette,runs:[[10,968]]},968));
  assert.throws(()=>expandSnapshot({palette:encoded.palette,runs:[[0,967]]},968));
});
