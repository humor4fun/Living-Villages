import fs from "node:fs";
import {createHash} from "node:crypto";
import test from "node:test";
import assert from "node:assert/strict";
import {createRoads} from "../packs/living_villages_bp/scripts/roads-runtime.js";
import {BRIDGE,bridgePoint,bridgeSection,validateBridge,cellKey} from "../packs/living_villages_bp/scripts/bridge-geometry.js";
import {DIRECTIONS,roadEnd,roadPoints} from "../packs/living_villages_bp/scripts/roads.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {paletteForFaction} from "../packs/living_villages_bp/scripts/pillager-style.js";
import {resetRuntime,world,BlockPermutation,permutation} from "./fixtures.mjs";
const drain=it=>{let yields=0;for(;;){const n=it.next();if(n.done)return n.value;if(++yields>20000)throw new Error("Unbounded bridge work");}};
const flat=p=>p.y===63 ? "minecraft:grass_block" : p.y<63 ? "minecraft:dirt" : "minecraft:air";
function setup({water=true,depth=30,start=10,end=45,to=90,faction="friendly",palette=PALETTES.plains,reserved=()=>false,terrain,target,canWork=()=>true}={}){
 const r=resetRuntime();r.terrain=terrain ?? (p=>p.x>=start && p.x<=end ? p.y>=64 ? "minecraft:air" : p.y>=depth ? water ? "minecraft:water" : "minecraft:air" : "minecraft:stone" : flat(p));
 const sources=[],build=()=>createRoads({world,BlockPermutation,reserved,canWork,progressive:false,sourcePalette:p=>{sources.push({...p});return {palette:{...palette,source:{biomeId:`custom:${p.x<start ? "bank" : "water"}`,at:{...p}},local:{version:1,timber:"minecraft:oak_log",ground:"minecraft:grass_block",foliage:null,flower:null}}};}});
 const roads=build();roads.init();const town=x=>({id:`${x}_0`,center:{x,y:64,z:0},faction}),road=roads.ensure(town(0),target ? {id:`${target.x}_${target.z}`,center:{y:64,...target},faction} : town(to),0);let time=0;
 return {r,roads,road,build,sources,get current(){return roads.get(road.id);},pass(count=1){for(let i=0;i<count;i++){time+=100;drain(roads.work(time,[road.id]));}},until(predicate,limit=2000){for(let i=0;i<limit;i++){if(predicate())return;this.pass();}throw new Error("Bridge did not progress: "+roads.status(road.id));}};
}
function specimen(length,dy=0,direction=1){const from={x:0,y:80,z:0},[dx,dz]=DIRECTIONS[direction];return {version:1,id:"example_0",road:"example",faction:"friendly",pathStart:0,from,direction,palette:{...PALETTES.plains,source:{biomeId:"minecraft:plains",at:from},local:{version:1,timber:"minecraft:oak_log",ground:"minecraft:grass_block",foliage:null,flower:null}},length,to:{x:dx*length,y:80+dy,z:dz*length},cursor:length+1,gap:true,built:-1,offset:0,piers:{},pending:null,repair:null,dirty:false,auditedThrough:-1};}
test("Bridge geometry: level and unequal banks have one-block ramps, three walk lanes and guarded edges",()=>{
 for(const direction of [0,1,2,3])for(const [length,dy] of [[2,0],[3,-1],[12,4],[64,16],[4096,0]]){const b=specimen(length,dy,direction);assert.doesNotThrow(()=>validateBridge(b));assert.deepEqual(bridgePoint(b,0),b.from);assert.deepEqual(bridgePoint(b,length),b.to);let last=b.from;
  for(let n=0;n<=length;n++){const p=bridgePoint(b,n);assert(Math.abs(p.y-last.y)<=1);last=p;const ops=bridgeSection(b,n),map=new Map(ops.map(o=>[cellKey(o.at),o.after[0]]));assert.equal(map.size,ops.length);assert(ops.length<=BRIDGE.maxOps);
   for(let lane=-2;lane<=2;lane++){const q=bridgePoint(b,n,lane);assert.equal(map.get(cellKey({...q,y:q.y-1})),b.palette.base);if(Math.abs(lane)===2){assert.equal(map.get(cellKey(q)),b.palette.stone);assert(map.has(cellKey({...q,y:q.y+1})));}else for(const y of [q.y,q.y+1,q.y+2])assert(!map.has(cellKey({...q,y})));}
  }
 }
});
test("Bridge runtime: ocean crossing builds local decks, piers, fences and lighting before road connectivity",()=>{
 const s=setup();s.until(()=>s.current.ready);const b=s.roads.bridges()[0];assert(b);assert.equal(b.built,b.length);assert.equal(s.current.activeBridge,null);assert.equal(b.palette.source.biomeId,"custom:bank");assert.deepEqual(b.palette.source.at,b.from);assert.equal(s.sources.length,2,"Bridge chooses its own source biome at an abutment");
 assert(Object.values(b.piers).some(p=>p.some(Number.isInteger)));for(let n=0;n<=b.length;n++)for(const op of bridgeSection(b,n))assert(s.r.dimension.getBlock(op.at).permutation.matches(...op.after),cellKey(op.at));
 assert([...s.r.blocks.values()].some(p=>p.typeId==="minecraft:oak_fence"));assert([...s.r.blocks.values()].some(p=>p.typeId==="minecraft:lantern"));assert.equal(s.r.dimension.getBlock({x:25,y:35,z:0}).typeId,"minecraft:water","The crossing does not drain the ocean");
});
test("Bridge runtime: deep ravines use suspended spans instead of filling the valley",()=>{
 const s=setup({water:false,depth:-64});s.until(()=>s.current.ready);const b=s.roads.bridges()[0];assert(b);assert(Object.entries(b.piers).filter(([n])=>Number(n)>0 && Number(n)<b.length).some(([,p])=>p.every(y=>y===null)));assert.equal(s.r.dimension.getBlock({x:25,y:0,z:0}).typeId,"minecraft:air");assert(s.r.edits<2000);
});
test("Bridge runtime: a gently descending valley is crossed near bank height",()=>{
 const s=setup({terrain:p=>{const top=p.x<10 || p.x>60 ? 63 : p.x<25 ? 63-(p.x-9) : p.x>45 ? 63-(61-p.x) : 47;return p.y>top ? "minecraft:air" : p.y===top ? "minecraft:grass_block" : "minecraft:dirt";},to:100});s.until(()=>s.current.ready);const b=s.roads.bridges()[0];assert(b.length>35);assert(b.to.y>=b.from.y-2);assert(bridgePoint(b,Math.floor(b.length/2)).y>=b.from.y);
});
test("Bridge runtime: long ocean surveys checkpoint across unloaded chunks and never publish an unfinished crossing",()=>{
 const s=setup({end:700,to:760});s.r.unloaded=new Set();for(let y=45;y<90;y++)s.r.unloaded.add(`90,${y},0`);s.until(()=>s.roads.bridges().some(b=>b.cursor>=80));s.pass(5);const b=s.roads.bridges()[0];assert.equal(b.length,null);assert(!s.current.ready);assert.equal(s.r.dimension.getBlock({x:30,y:67,z:0}).typeId,"minecraft:air");
 const reload=s.build();reload.init();assert.equal(reload.bridges()[0].cursor,b.cursor);s.r.unloaded.clear();for(let t=10000;t<20000 && reload.bridges()[0].length===null;t+=100)drain(reload.work(t,[s.road.id]));assert(reload.bridges()[0].length>650);assert(!reload.get(s.road.id).ready);
});
test("Bridge runtime: both factions use biome-local masonry and matching wood fittings",()=>{
 for(const faction of ["friendly","pillager"]){const s=setup({faction,palette:PALETTES.desert});s.until(()=>s.current.ready);const b=s.roads.bridges()[0];assert.equal(b.palette.base,"minecraft:sandstone");for(const op of bridgeSection(b,16))assert(!["minecraft:cobblestone","minecraft:stone_bricks","minecraft:oak_fence"].includes(op.after[0]));
  if(faction==="pillager"){assert.equal(b.palette.theme,"pillager_v1");assert([...s.r.blocks.values()].some(p=>p.typeId==="living_villages:pillager_standard"));assert([...s.r.blocks.values()].some(p=>p.typeId==="minecraft:gray_wool"));}
 }
});
test("Bridge runtime: changed blocks and inventories pause work without overwriting player property",()=>{
 const s=setup();s.until(()=>s.roads.bridges()[0]?.length!==undefined && s.roads.bridges()[0].length!==null);const b=s.roads.bridges()[0],at=bridgePoint(b,5);s.r.blocks.set(cellKey(at),permutation("minecraft:chest"));s.pass(50);assert(!s.current.ready);assert.equal(s.r.dimension.getBlock(at).typeId,"minecraft:chest");s.r.blocks.delete(cellKey(at));s.until(()=>s.current.ready);
});
test("Bridge runtime: protected buildings stop bridge geometry and planned crossings protect new plots, quarries and trees",()=>{
 let blocked=true;const s=setup({reserved:p=>blocked && p.x===20 && p.y>=60});s.until(()=>s.roads.bridges()[0]?.length>0);s.pass(100);assert(!s.current.ready);const b=s.roads.bridges()[0],p=bridgePoint(b,20,2);assert(s.roads.protectedAt({...p,y:p.y+6}));assert(s.roads.collides({x:p.x,y:p.y,z:p.z},{width:3,depth:3,height:10}));blocked=false;s.until(()=>s.current.ready);
});
test("Bridge journals: partial native writes recover exactly, including the road's single time debit",()=>{
 const s=setup();s.until(()=>s.roads.bridges()[0]?.built>=0);const before=s.current.path.length;s.r.failEditAt=s.r.edits+3;s.pass();assert(s.roads.bridges()[0].pending);assert.equal(s.current.path.length,before);s.r.failEditAt=-1;const reload=s.build();reload.init();drain(reload.work(s.current.lastTick,[s.road.id]));assert.equal(reload.get(s.road.id).path.length,before+1);const bank=reload.get(s.road.id).bank,path=reload.get(s.road.id).path;drain(reload.work(s.current.lastTick,[s.road.id]));assert(reload.get(s.road.id).bank<=bank);assert(reload.get(s.road.id).path.startsWith(path));
});
test("Bridge journals: foreign changes during recovery are preserved",()=>{
 const s=setup();s.until(()=>s.roads.bridges()[0]?.built>=0);s.r.failEditAt=s.r.edits+2;s.pass();const b=s.roads.bridges()[0],w=b.pending.writes.at(-1);s.r.blocks.set(cellKey(w.at),permutation("minecraft:chest"));s.r.failEditAt=-1;s.pass(5);assert(s.roads.bridges()[0].pending);assert.equal(s.r.dimension.getBlock(w.at).typeId,"minecraft:chest");s.r.blocks.set(cellKey(w.at),permutation(...w.before));s.until(()=>s.current.ready);
});
test("Bridge repair: broken railings, deck or piers suspend connectivity until repaired and verified",()=>{
 for(const feature of ["rail","deck","pier"]){const s=setup();s.until(()=>s.current.ready);const b=s.roads.bridges()[0],n=16,p=bridgePoint(b,n,feature==="deck" ? 0 : 2),at={...p,y:feature==="deck" ? p.y-1 : feature==="rail" ? p.y+1 : p.y-5};s.r.blocks.set(cellKey(at),permutation("minecraft:air"));s.roads.invalidate(at);assert(!s.current.ready);s.until(()=>s.current.ready,1000);assert.notEqual(s.r.dimension.getBlock(at).typeId,"minecraft:air");}
});
test("Bridge repair: storage on a walkway and unloaded damaged sections cannot reopen the route",()=>{
 const s=setup();s.until(()=>s.current.ready);const b=s.roads.bridges()[0],at=bridgePoint(b,20);s.r.blocks.set(cellKey(at),permutation("minecraft:chest"));s.roads.invalidate(at);s.pass(30);assert(!s.current.ready);assert.equal(s.r.dimension.getBlock(at).typeId,"minecraft:chest");s.r.blocks.delete(cellKey(at));s.r.unloaded=new Set([cellKey(at)]);s.pass(10);assert(!s.current.ready);s.r.unloaded.clear();s.until(()=>s.current.ready);
});
test("Bridge validation: corrupt journals, sources, bounds and missing bridge records fail closed",()=>{
 const b=specimen(40);assert.throws(()=>validateBridge({...b,palette:PALETTES.plains}));assert.throws(()=>validateBridge({...b,length:5000}));assert.throws(()=>validateBridge({...b,to:{...b.to,x:39}}));
 const s=setup();s.until(()=>s.roads.bridges()[0]?.length>0);const key=[...s.r.props.keys()].find(k=>k.startsWith("living_villages:bridge_"));s.r.props.delete(key);const reload=s.build();reload.init();assert(reload.isDisabled());assert(reload.protectedAt({x:999,y:64,z:999}));
});
test("Bridge persistence: journal publication, section completion and road acknowledgement failures are idempotent",()=>{
 for(const phase of ["publish","complete","road"]){const s=setup();s.until(()=>s.roads.bridges()[0]?.built===0);const before=s.current.path.length,bank=s.current.bank,edits=s.r.edits,set=world.setDynamicProperty;let failed=false;
  world.setDynamicProperty=(id,value)=>{if(!failed && (id.startsWith("living_villages:bridge_") && (phase==="publish" ? !!JSON.parse(value).pending : phase==="complete" && JSON.parse(value).built===1) || phase==="road" && id.startsWith("living_villages:road_") && JSON.parse(value).path.length>before)){failed=true;throw new Error("bridge save");}set(id,value);};
  try{s.pass();}finally{world.setDynamicProperty=set;}assert(failed,phase);assert.equal(s.current.path.length,before);if(phase==="publish")assert.equal(s.r.edits,edits);
  const reload=s.build();reload.init();assert(!reload.isDisabled());drain(reload.work(s.current.lastTick,[s.road.id]));assert.equal(reload.get(s.road.id).path.length,before+1);assert.equal(reload.get(s.road.id).bank,bank+100-BRIDGE.tileTicks);
 }
});
test("Bridge persistence: reload after a fully completed crossing preserves geometry and source snapshots",()=>{
 const s=setup();s.until(()=>s.current.ready);const snapshot=JSON.stringify(s.roads.bridges()),path=s.current.path,edits=s.r.edits,reload=s.build();reload.init();assert(!reload.isDisabled());assert.equal(JSON.stringify(reload.bridges()),snapshot);drain(reload.work(s.current.lastTick,[s.road.id]));assert.equal(reload.get(s.road.id).path,path);assert.equal(s.r.edits,edits);assert(reload.get(s.road.id).ready);
});
test("Bridge construction: damage during a crossing is repaired before further connectivity",()=>{
 const s=setup();s.until(()=>s.roads.bridges()[0]?.built>=5);const b=s.roads.bridges()[0],point=bridgePoint(b,2),at={...point,y:point.y-1};s.r.blocks.set(cellKey(at),permutation("minecraft:air"));s.roads.invalidate(at);assert(!s.current.ready);s.until(()=>s.current.ready);assert.equal(s.r.dimension.getBlock(at).typeId,b.palette.base);
});
test("Bridge safety: lava and foreign solid blocks are not displaced",()=>{
 const s=setup({terrain:p=>p.x>=10 && p.x<=45 ? p.y>=64 ? "minecraft:air" : p.y>=30 ? "minecraft:lava" : "minecraft:stone" : flat(p)});s.pass(80);assert(!s.current.ready);assert.equal(s.r.dimension.getBlock({x:20,y:63,z:0}).typeId,"minecraft:lava");assert(s.r.edits<1000);
});
test("Bridge work: concurrent building construction suspends physical bridge edits",()=>{
 let enabled=true;const s=setup({canWork:()=>enabled});s.until(()=>s.roads.bridges()[0]?.built>=3);enabled=false;const edits=s.r.edits,path=s.current.path;s.pass(10);assert.equal(s.r.edits,edits);assert.equal(s.current.path,path);enabled=true;s.until(()=>s.current.ready);
});
test("Bridge routing: north, south and west crossings use the same protected construction path",()=>{
 for(const [dx,dz] of [[-1,0],[0,-1],[0,1]]){const s=setup({target:{x:90*dx,z:90*dz},terrain:p=>{const n=p.x*dx+p.z*dz;return n>=10 && n<=45 ? p.y>=64 ? "minecraft:air" : p.y>=30 ? "minecraft:water" : "minecraft:stone" : flat(p);}});s.until(()=>s.current.ready);assert.equal(s.roads.bridges().length,1);const b=s.roads.bridges()[0];assert.equal(b.to.x-b.from.x,dx*b.length);assert.equal(b.to.z-b.from.z,dz*b.length);}
});
test("Bridge routing: higher far banks have walkable ramps without cliff excavation",()=>{
 const s=setup({target:{x:90,y:69,z:0},terrain:p=>p.x<10 ? flat(p) : p.x<=45 ? p.y>=64 ? "minecraft:air" : p.y>=30 ? "minecraft:water" : "minecraft:stone" : p.y===68 ? "minecraft:grass_block" : p.y<68 ? "minecraft:dirt" : "minecraft:air"});s.until(()=>s.current.ready);const b=s.roads.bridges()[0];assert.equal(b.to.y,69);assert.equal(s.r.dimension.getBlock({x:60,y:67,z:0}).typeId,"minecraft:dirt");
});
test("Bridge journals: unloads during a partial batch retain the journal until the section loads again",()=>{
 const s=setup();s.until(()=>s.roads.bridges()[0]?.built===0);s.r.failEditAt=s.r.edits+2;s.pass();const b=s.roads.bridges()[0],at=b.pending.writes.at(-1).at;s.r.unloaded=new Set([cellKey(at)]);s.r.failEditAt=-1;const reload=s.build();reload.init();drain(reload.work(s.current.lastTick,[s.road.id]));assert(reload.bridges()[0].pending);assert.equal(reload.get(s.road.id).path.length,s.current.path.length);s.r.unloaded.clear();drain(reload.work(s.current.lastTick,[s.road.id]));assert.equal(reload.bridges()[0].pending,null);
});
test("Bridge validation: a road cannot adopt another road's bridge or alter its mapped geometry",()=>{
 const s=setup();s.until(()=>s.roads.bridges()[0]?.built>=5);const key="living_villages:road_"+s.road.id,record=JSON.parse(s.r.props.get(key));record.path=record.path.slice(0,-1)+"B";s.r.props.set(key,JSON.stringify(record));const reload=s.build();reload.init();assert(reload.isDisabled());
});
test("Bridge routing: frozen oceans receive suspended crossings without breaking the ice",()=>{
 const s=setup({terrain:p=>p.x>=10 && p.x<=45 ? p.y>=64 ? "minecraft:air" : p.y===63 ? "minecraft:ice" : p.y>=30 ? "minecraft:water" : "minecraft:stone" : flat(p)});s.until(()=>s.current.ready);assert(s.roads.bridges().length>0);assert.equal(s.r.dimension.getBlock({x:25,y:63,z:0}).typeId,"minecraft:ice");
});

test("Bridge versioning: original version-1 spans keep exact geometry across future upgrades",()=>{
 const fixtures=JSON.parse(fs.readFileSync(new URL("./bridge-geometry-v019.json",import.meta.url),"utf8"));assert.equal(fixtures.bridgeGeometryVersion,1);
 for(const {record:b,sha256} of fixtures.cases){validateBridge(b);const geometry=Array.from({length:b.length+1},(_,n)=>({point:bridgePoint(b,n),operations:bridgeSection(b,n)}));assert.equal(createHash("sha256").update(JSON.stringify(geometry)).digest("hex"),sha256);}
});
test("Bridge persistence: a saved survey is adopted after interrupted road activation without changing its source",()=>{
 const s=setup(),set=world.setDynamicProperty;let failed=false;
 world.setDynamicProperty=(id,value)=>{if(!failed && id.startsWith("living_villages:road_") && JSON.parse(value).activeBridge){failed=true;throw new Error("activation save");}set(id,value);};
 try{s.until(()=>s.roads.bridges().length>0);}finally{world.setDynamicProperty=set;}assert(failed);assert(!s.current.activeBridge);const source=JSON.stringify(s.roads.bridges()[0].palette),reload=s.build();reload.init();drain(reload.work(s.current.lastTick+100,[s.road.id]));assert(reload.get(s.road.id).activeBridge);assert.equal(reload.bridges().length,1);assert.equal(JSON.stringify(reload.bridges()[0].palette),source);
});
test("Bridge geometry: overhead stays have overlapping connections at each ramp step",()=>{
 for(const [length,dy] of [[12,0],[64,0],[64,12],[128,-2]]){const b=specimen(length,dy);let previous=bridgeSection(b,0);
  for(let n=1;n<=length;n++){const current=bridgeSection(b,n),a=bridgePoint(b,n-1),p=bridgePoint(b,n),minimum=Math.max(a.y,p.y)+2;
   for(const lane of [-2,2]){const left=bridgePoint(b,n-1,lane),right=bridgePoint(b,n,lane),heights=ops=>new Set(ops.filter(op=>op.at.y>=minimum && !["minecraft:lantern","living_villages:pillager_standard"].includes(op.after[0])).map(op=>op.at.y));
    const before=heights(previous.filter(op=>op.at.x===left.x && op.at.z===left.z)),after=heights(current.filter(op=>op.at.x===right.x && op.at.z===right.z));assert([...before].some(y=>after.has(y)),`Cable joins ${length}:${n}:${lane}`);
   }previous=current;
  }
 }
});
test("Bridge audits: save failures close a known-damaged live route even when flags cannot persist",()=>{
 for(const phase of ["bridge","road"]){const s=setup();s.until(()=>s.current.ready);const b=s.roads.bridges()[0],p=bridgePoint(b,16,2),at={...p,y:p.y+1};s.r.blocks.set(cellKey(at),permutation("minecraft:air"));const set=world.setDynamicProperty;
  world.setDynamicProperty=(id,value)=>{if(id.startsWith("living_villages:"+phase+"_") && JSON.parse(value).dirty)throw new Error("audit save");set(id,value);};
  try{s.pass(20);}finally{world.setDynamicProperty=set;}assert(!s.current.ready,phase);assert(s.current.dirty);s.until(()=>s.current.ready);
 }
});
test("Bridge repair journals: interrupted maintenance survives reload and finishes before reopening",()=>{
 const s=setup();s.until(()=>s.current.ready);const b=s.roads.bridges()[0],p=bridgePoint(b,16),at={...p,y:p.y-1};s.r.blocks.set(cellKey(at),permutation("minecraft:air"));s.roads.invalidate(at);s.r.failEditAt=s.r.edits+1;s.until(()=>!!s.roads.bridges()[0].pending);assert(s.roads.bridges()[0].pending.repair);assert(!s.current.ready);s.r.failEditAt=-1;const reload=s.build();reload.init();for(let t=s.current.lastTick;t<s.current.lastTick+20000 && !reload.get(s.road.id).ready;t+=100)drain(reload.work(t,[s.road.id]));assert(reload.get(s.road.id).ready);assert.equal(s.r.dimension.getBlock(at).typeId,b.palette.base);
});

test("Staffed bridge audit holds the route closed for exact replacement stock and preserves a later edit",()=>{
 const s=setup();s.until(()=>s.current.ready);
 const road=s.current,id=road.id,b=s.roads.bridges()[0],n=16,p=bridgePoint(b,n),at={...p,y:p.y-1};
 const crew=createRoads({world,BlockPermutation,reserved:()=>false,crewAt:()=>true});
 crew.init();crew.assignCrew(id,road.from,null);
 s.r.blocks.set(cellKey(at),permutation("minecraft:air"));crew.invalidate(at);
 for(let tick=10000;tick<15000;tick+=100)drain(crew.work(tick,[id]));
 const span=crew.bridges()[0],read=p=>s.r.dimension.getBlock(p);
 assert.equal(span.repair.section,n);assert(!crew.get(id).ready);assert(read(at).isAir);
 const plan=crew.bridgePlan(span,span.pathStart+n,read,()=>false,at=>({at}));
 assert.deepEqual(plan.inputs,{[b.palette.base]:1});assert.deepEqual(plan.blocks,[{at}]);
 s.r.blocks.set(cellKey(at),permutation("minecraft:chest"));
 assert.throws(()=>crew.bridgePlan(span,span.pathStart+n,read,()=>false,at=>({at})),/preserved/);
 assert.equal(read(at).typeId,"minecraft:chest");
});
