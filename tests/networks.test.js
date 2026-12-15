import test from "node:test";
import assert from "node:assert/strict";
import {createNetworks,validateSupply} from "../packs/living_villages_bp/scripts/networks.js";
import {createRoads} from "../packs/living_villages_bp/scripts/roads-runtime.js";
import {ROAD,CODES,DIRECTIONS,roadId,roadPoints,roadEnd,stepCode,validateRoad,planRoadSegment} from "../packs/living_villages_bp/scripts/roads.js";
import {createAutonomy,AUTONOMY,validateAutonomy} from "../packs/living_villages_bp/scripts/autonomy.js";
import {createVillage,MAX_BUILDINGS,SCHEMA,parseState,nextProject,ready} from "../packs/living_villages_bp/scripts/domain.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {resetRuntime,world,BlockPermutation,permutation} from "./fixtures.mjs";
const drain=iterator=>{for(let i=0;i<20000;i++){const n=iterator.next();if(n.done)return n.value;}throw new Error("Unbounded road job");};
function village(x,full=false,faction){const v={...createVillage({x,y:64,z:0}),initialized:true,initialTarget:0};if(full)v.completed=Array.from({length:MAX_BUILDINGS},(_,n)=>({id:"cottage",variant:"legacy",origin:{x:5000+n*30,y:63,z:5000}}));if(faction)v.faction=faction;return v;}
function networkSetup(villages){const runtime=resetRuntime(),routes=new Map();let connected=true;
 const roads={init(){},isDisabled:()=>false,ensure(a,b){const id=roadId(a.id,b.id);if(!routes.has(id))routes.set(id,{id,ready:connected});return routes.get(id);},get:id=>routes.get(id),status(){}};
 const build=()=>createNetworks({world,getVillages:()=>villages,roads});const n=build();n.init();return {n,build,runtime,routes,roads,setConnected:x=>{connected=x;}};
}
function roadSetup({reserved=()=>false,palette=PALETTES.plains,canWork=()=>true}={}){const runtime=resetRuntime();
 const build=()=>createRoads({world,BlockPermutation,reserved,canWork,progressive:false,sourcePalette:p=>({palette:{...palette,source:{biomeId:"custom:test",at:{...p}},local:{version:1,timber:"minecraft:oak_log",ground:"minecraft:grass_block",foliage:null,flower:null}}})});
 const roads=build();roads.init();const road=roads.ensure(village(0,true),village(40),0);let now=0;
 return {runtime,roads,road,build,pass(count=1){for(let i=0;i<count;i++){now+=100;drain(roads.work(now,[road.id]));}},get current(){return roads.get(road.id);}};
}
test("Networks: nearest unfinished discovered ally wins; factions, paused and defeated towns are excluded",()=>{
 const a=village(0,true),b=village(100),hostile=village(10,false,"pillager"),paused=village(20),dead=village(30);paused.autonomy={enabled:false};dead.defeated=true;
 const {n}=networkSetup([a,b,hostile,paused,dead]);n.tick(0);assert.equal(n.records()[0].target,b.id);n.tick(2400);assert.equal(n.getSupport(b)[0].total,1200);assert.deepEqual(n.getSupport(hostile),[]);
});
test("Networks: empty frontier waits, then resumes on discovery; equal-distance choice is stable",()=>{
 const a=village(0,true),villages=[a],{n}=networkSetup(villages);n.tick(0);n.tick(1000);assert.equal(n.records()[0].target,null);villages.push(village(100),village(-100));n.tick(1200);assert.equal(n.records()[0].target,"-100_0");assert.equal(n.getSupport(villages[2])[0].total,600);
});
test("Networks: no supply shipment precedes a completed physical road",()=>{
 const a=village(0,true),b=village(100),s=networkSetup([a,b]);s.setConnected(false);const needed=s.n.tick(0);s.n.tick(5000);assert.equal(needed.length,1);assert.equal(s.n.getSupport(b).length,0);assert.equal(s.n.records()[0].bank,2500);
 s.routes.get(needed[0]).ready=true;s.n.tick(5000);assert.equal(s.n.getSupport(b)[0].total,2500);
 s.routes.get(needed[0]).dirty=true;s.n.tick(6000);assert.equal(s.n.getSupport(b)[0].total,2500);
});
test("Networks: cumulative grants survive sender/recipient reload and save failure exactly once",()=>{
 const a=village(0,true),b=village(100),{n,build}=networkSetup([a,b]);n.tick(0);n.tick(4800);let fail=true;const auto=createAutonomy({getSupport:v=>n.getSupport(v),save(){if(fail)throw new Error("save");}}),before=JSON.stringify(b);
 assert.throws(()=>auto.step(b,0,{away:true}));assert.equal(JSON.stringify(b),before);fail=false;auto.step(b,0,{away:true});assert.equal(b.autonomy.awayTicks,2400);assert.equal(b.autonomy.supportReceived[a.id],2400);
 const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[b]})).villages[0],reloaded=build();reloaded.init();const next=createAutonomy({save(){},getSupport:v=>reloaded.getSupport(v)});next.step(restored,0,{away:true});assert.equal(restored.autonomy.awayTicks,2400);assert.deepEqual(reloaded.getSupport(restored),[]);
});
test("Networks: support funds ordinary builder requests and accelerates the local timetable",()=>{
 const a=village(0,true),b=village(100),{n}=networkSetup([a,b]);b.project={id:"cottage",variant:"gable",decorVersion:1};n.tick(0);n.tick(72000);const m=createAutonomy({save(){},getSupport:v=>n.getSupport(v)});m.step(b,0);assert(ready(b));assert(m.catchUpDue(b));assert.equal(b.autonomy.supportReceived[a.id],36000);assert.deepEqual(Object.keys(b.donations).sort(),Object.keys(nextProject(b).needs).sort());
});
test("Networks: full recipients extend a connected chain and forward undelivered earlier supplies",()=>{
 const a=village(0,true),b=village(100),c=village(300),{n}=networkSetup([a,b,c]);n.tick(0);n.tick(2400);assert.equal(n.getSupport(b)[0].total,1200);b.completed=a.completed.slice();n.tick(2400);
 assert.equal(n.records().find(r=>r.id===a.id).target,b.id);assert.equal(n.records().find(r=>r.id===b.id).target,c.id);assert.equal(n.getSupport(c).find(g=>g.origin===b.id).total,1200);
 n.tick(4800);const grants=n.getSupport(c);assert.equal(grants.find(g=>g.origin===a.id).total,1200);assert.equal(grants.find(g=>g.origin===b.id).total,2400);
 const total=grants.reduce((sum,g)=>sum+g.total,0);n.tick(4800);assert.equal(n.getSupport(c).reduce((sum,g)=>sum+g.total,0),total);assert.equal(n.records().find(r=>r.id===b.id).forwardReceived[a.id],1200);
 c.completed=a.completed.slice();n.tick(4800);assert.equal(n.getSupport(c).length,0);
});
test("Networks: a broken or paused intermediate route suspends upstream shipments",()=>{
 const a=village(0,true),b=village(100),c=village(300),s=networkSetup([a,b,c]);s.n.tick(0);b.completed=a.completed.slice();s.n.tick(0);const second=s.n.records().find(r=>r.id===b.id);s.routes.get(second.road).ready=false;s.n.tick(2400);assert.equal(s.n.getSupport(c).length,0);
 s.routes.get(second.road).ready=true;b.autonomy={enabled:false};s.n.tick(4800);assert.equal(s.n.getSupport(c).length,0);b.autonomy.enabled=true;s.n.tick(4800);assert(s.n.getSupport(c).length>0);
});
test("Networks: bounded outboxes, fractional production, paused time and backward clocks",()=>{
 const a=village(0,true),b=village(100),{n}=networkSetup([a,b]);n.tick(0);n.tick(1);assert.equal(n.getSupport(b).length,0);n.tick(2);assert.equal(n.getSupport(b)[0].total,1);n.tick(AUTONOMY.maxAway*10);n.tick(AUTONOMY.maxAway*20);assert.equal(n.getSupport(b)[0].total,AUTONOMY.maxAway);
 a.autonomy={enabled:false};n.tick(AUTONOMY.maxAway*30);const before=n.records()[0].bank;a.autonomy.enabled=true;n.tick(AUTONOMY.maxAway*30);assert.equal(n.records()[0].bank,before);n.tick(0);assert.equal(n.records()[0].bank,before);
});
test("Networks: recipient ledger caps preserve unclaimed deliveries and paused villages claim nothing",()=>{
 const a=village(0,true),b=village(100),{n}=networkSetup([a,b]);n.tick(0);n.tick(2400);const m=createAutonomy({save(){},getSupport:v=>n.getSupport(v)});m.step(b,0,{away:true});b.autonomy.awayTicks=AUTONOMY.maxAway;b.autonomy.enabled=false;n.tick(4800);m.step(b,0,{away:true});assert.equal(b.autonomy.supportReceived[a.id],1200);b.autonomy.enabled=true;n.tick(4800);m.step(b,0,{away:true});assert.equal(b.autonomy.supportReceived[a.id],1200);b.autonomy.awayTicks-=100;m.step(b,0,{away:true});assert.equal(b.autonomy.supportReceived[a.id],1300);
});
test("Networks: sender save failures neither debit bank nor publish extra supplies",()=>{
 const a=village(0,true),b=village(100),s=networkSetup([a,b]);s.n.tick(0);const set=world.setDynamicProperty;world.setDynamicProperty=(id,value)=>{if(id.startsWith("living_villages:supply_") && JSON.parse(value).grants[b.id])throw new Error("write");return set(id,value);};
 try{assert.throws(()=>s.n.tick(2400));assert.equal(s.n.records()[0].bank,1200);assert.equal(s.n.getSupport(b).length,0);}finally{world.setDynamicProperty=set;}
 s.n.tick(2400);assert.equal(s.n.getSupport(b)[0].total,1200);
});
test("Networks: malformed persistent records fail closed without overwriting them",()=>{
 const s=networkSetup([village(0,true)]);s.runtime.props.set("living_villages:supply_bad","{}");const n=s.build();n.init();assert(n.isDisabled());assert.deepEqual(n.tick(0),[]);assert.equal(s.runtime.props.get("living_villages:supply_bad"),"{}");assert.throws(()=>validateSupply({}));
 assert.throws(()=>validateAutonomy({enabled:true,key:"",elapsed:0,pulse:0,blockedTicks:0,supportReceived:{"0_0":-1}}));
});
test("Road geometry: all slope/direction codes round-trip and invalid/corrupt journals are rejected",()=>{
 const s=roadSetup();s.pass();const base=s.current,start=base.start;
 for(const [i,c] of [...CODES].entries()){const [x,z]=DIRECTIONS[Math.floor(i/3)],p={x:start.x+x,y:start.y+i%3-1,z:start.z+z};assert.equal(stepCode(start,p),c);assert.deepEqual(roadEnd({...base,path:c}),p);}
 assert.throws(()=>stepCode(start,{...start,x:start.x+2}));assert.throws(()=>validateRoad({...base,path:"Z"}));assert.throws(()=>validateRoad({...base,ready:true}));
 assert.throws(()=>validateRoad({...base,pending:{point:start,code:"Z",writes:[{at:{...start,y:start.y-1},before:["minecraft:dirt",{}]}],repair:false}}));
});
test("Road search: bounded detour and one-block slopes; unloaded terrain reports a wait",()=>{
 const start={x:0,y:64,z:0},goal={x:40,y:64,z:0};let reads=0;
 const p=drain(planRoadSegment(start,goal,p=>{reads++;return p.y===64 && !(p.x===1 && Math.abs(p.z)<2);}));assert(p.points.length>0);assert.notEqual(p.points[0].x,1);assert(reads<=ROAD.nodes*12);
 const slope=drain(planRoadSegment(start,goal,p=>p.y===(p.x>0 ? 65 : 64)));assert.equal(slope.points[0].y,65);
 const unloaded=drain(planRoadSegment(start,goal,()=>undefined));assert.deepEqual(unloaded,{points:[],missing:true});
});
test("Road runtime: local materials, shoulders, bounded jobs, persistent reload and spatial protection",()=>{
 const s=roadSetup({palette:PALETTES.desert});s.pass(50);assert(s.current.ready);assert(s.runtime.edits>50);assert.equal(s.current.palette.source.biomeId,"custom:test");assert.equal(s.current.material,"minecraft:sandstone");
 const mid=[...roadPoints(s.current)][10];assert(s.roads.protectedAt({...mid,y:63}));assert(s.roads.collides({x:mid.x,y:63,z:mid.z},{width:3,depth:3,height:3}));assert(!s.roads.protectedAt({...mid,y:10}));
 const reload=s.build();reload.init();assert.deepEqual(reload.get(s.road.id),s.current);assert(reload.protectedAt(mid));
});
test("Road runtime: pillager material snapshot carries its theme and keeps the original source",()=>{
 const s=roadSetup(),from=village(100,true,"pillager"),to=village(140,false,"pillager"),r=s.roads.ensure(from,to,0);drain(s.roads.work(100,[r.id]));const saved=s.roads.get(r.id);assert.equal(saved.palette.theme,"pillager_v1");assert.equal(saved.palette.source.biomeId,"custom:test");assert.equal(saved.material,saved.palette.base);
});
test("Road runtime: unloaded terrain pauses placement and resumes; changed/player storage blocks are preserved",()=>{
 const s=roadSetup();s.pass(3);const edits=s.runtime.edits,end=roadEnd(s.current);s.runtime.unloaded=new Set();for(let x=end.x-1;x<end.x+15;x++)for(let z=end.z-2;z<end.z+3;z++)for(let y=62;y<=66;y++)s.runtime.unloaded.add(`${x},${y},${z}`);s.pass();assert.equal(s.runtime.edits,edits);s.runtime.unloaded.clear();s.pass(50);assert(s.current.ready);
 const middle=[...roadPoints(s.current)][10],at={...middle,y:middle.y-1};s.runtime.blocks.set(`${at.x},${at.y},${at.z}`,permutation("minecraft:chest"));s.roads.invalidate(at);s.pass(10);assert(!s.current.ready);assert.equal(s.runtime.dimension.getBlock(at).typeId,"minecraft:chest");
});
test("Road runtime: interrupted block writes leave an idempotent journal that survives reload",()=>{
 const s=roadSetup();s.runtime.failEditAt=2;s.pass();assert(s.current.pending);assert.equal(s.current.started,false);assert.equal(s.runtime.edits,2);const reload=s.build();reload.init();drain(reload.work(200,[s.road.id]));const after=reload.get(s.road.id);assert.equal(after.pending,null);assert(after.started);assert.equal(after.bank,160);assert.equal(s.runtime.edits,4);
 drain(reload.work(200,[s.road.id]));assert.equal(reload.get(s.road.id).path.length,1);
});
test("Road runtime: journal recovery waits for foreign edits and center obstructions",()=>{
 const s=roadSetup();s.runtime.failEditAt=1;s.pass();const t=s.current.pending,at=t.point;s.runtime.blocks.set(`${at.x},${at.y},${at.z}`,permutation("minecraft:chest"));s.runtime.failEditAt=-1;s.pass();assert(s.current.pending);assert.equal(s.runtime.dimension.getBlock(at).typeId,"minecraft:chest");s.runtime.blocks.delete(`${at.x},${at.y},${at.z}`);s.pass();assert.equal(s.current.pending,null);
});
test("Road runtime: a missing road tile repairs, then a complete verification reopens shipments",()=>{
 const s=roadSetup();s.pass(50);const mid=[...roadPoints(s.current)][10],at={...mid,y:mid.y-1};s.runtime.blocks.set(`${at.x},${at.y},${at.z}`,permutation("minecraft:air"));s.roads.invalidate(at);assert(!s.current.ready);s.pass(8);assert(s.current.ready);assert.equal(s.runtime.dimension.getBlock(at).typeId,s.current.material);
});
test("Road runtime: corrupt records stop all road work and protect existing terrain",()=>{
 const s=roadSetup();s.pass();s.runtime.props.set("living_villages:road_bad","{}");const reload=s.build();reload.init();assert(reload.isDisabled());assert(reload.protectedAt({x:999,y:64,z:999}));assert(reload.collides({x:0,y:64,z:0},{width:1,height:1,depth:1}));
});
test("Road runtime: failed repair journals recover after reload before auditing resumes",()=>{
 const s=roadSetup();s.pass(50);const mid=[...roadPoints(s.current)][10],at={...mid,y:mid.y-1};s.runtime.blocks.set(`${at.x},${at.y},${at.z}`,permutation("minecraft:air"));s.roads.invalidate(at);s.runtime.failEditAt=s.runtime.edits+1;s.pass();assert(s.current.pending?.repair);
 s.runtime.failEditAt=-1;const reload=s.build();reload.init();for(let t=6000;t<7000;t+=100)drain(reload.work(t,[s.road.id]));assert.equal(reload.get(s.road.id).pending,null);assert(reload.get(s.road.id).ready);
});
test("Road runtime: journal publication and completion save failures preserve recovery and debit only once",()=>{
 for(const phase of ["publish","complete"]){const s=roadSetup(),set=world.setDynamicProperty;let failed=false;
 world.setDynamicProperty=(id,value)=>{const r=JSON.parse(value);if(!failed && id.startsWith("living_villages:road_") && (phase==="publish" ? r.pending : r.started)){failed=true;throw new Error("road save");}set(id,value);};
 try{s.pass();}finally{world.setDynamicProperty=set;}assert(failed);if(phase==="publish")assert.equal(s.runtime.edits,0);else assert(s.current.pending);
 const reload=s.build();reload.init();drain(reload.work(100,[s.road.id]));assert(reload.get(s.road.id).started);assert.equal(reload.get(s.road.id).bank,60);
 }
});
test("Road runtime: failed damage saves close the live route and retry without permitting shipments",()=>{
 const s=roadSetup();s.pass(50);const set=world.setDynamicProperty,at={...roadEnd(s.current),y:63};world.setDynamicProperty=()=>{throw new Error("damage save");};try{s.roads.invalidate(at);}finally{world.setDynamicProperty=set;}assert(!s.current.ready);assert(s.current.dirty);s.pass(10);assert(s.current.ready);
});
test("Networks: a mismatched persisted road reference is rejected",()=>{
 const a=village(0,true),b=village(100),s=networkSetup([a,b]);s.n.tick(0);assert.throws(()=>validateSupply({...s.n.records()[0],road:"unrelated"}));
});
