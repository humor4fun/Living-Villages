import test from "node:test";
import assert from "node:assert/strict";
import {inspectTree,chopAttempt,key,encodeTreeJob,decodeTreeJob,TREE_SPECIES} from "../packs/living_villages_bp/scripts/trees.js";

function model(species="oak",{height=5,x=0,z=0,wide=false}={}) {
  const blocks=new Map();
  const set=(at,typeId,states={})=>blocks.set(key(at),{typeId,states,location:at,waterlogged:false});
  for(let dx=0;dx<(wide ? 2 : 1);dx++)for(let dz=0;dz<(wide ? 2 : 1);dz++)for(let y=64;y<64+height;y++)set({x:x+dx,y,z:z+dz},`minecraft:${species}_log`,{pillar_axis:"y"});
  for(let dx=-2;dx<=2;dx++)for(let dz=-2;dz<=2;dz++)for(let dy=height-2;dy<=height+1;dy++) {
    const at={x:x+dx,y:64+dy,z:z+dz};
    if(!blocks.has(key(at)))set(at,`minecraft:${species}_leaves`,{persistent_bit:false,update_bit:false});
  }
  return {blocks,set,read(at){return blocks.get(key(at)) ?? {typeId:at.y===63 ? "minecraft:dirt" : "minecraft:air",states:{},location:at,waterlogged:false};}};
}
function scan(m,at={x:0,y:64,z:0},options) {
  const gen=inspectTree(p=>m.read(p),at,options);let step;
  do {step=gen.next();}while(!step.done);
  return step.value;
}
for(const species of TREE_SPECIES) {
  test(`${species}: any trunk log finds the same rooted tree and its canopy`,()=>{
    const m=model(species),bottom=scan(m),top=scan(m,{x:0,y:68,z:0});
    assert(bottom && top);assert.equal(bottom.logs.length,5);
    assert.deepEqual(new Set(bottom.logs.map(b=>key(b.location))),new Set(top.logs.map(b=>key(b.location))));
    assert.equal(bottom.leaves.length,top.leaves.length);
    assert(bottom.leaves.length>0);assert.equal(top.dropAt.y,64.5);
  });
}
test("A diagonal branch belongs to the rooted tree",()=>{
  const m=model();m.set({x:1,y:67,z:0},"minecraft:oak_log");m.set({x:2,y:68,z:0},"minecraft:oak_log");
  const p=scan(m,{x:2,y:68,z:0});assert(p);assert.equal(p.logs.length,7);
});
test("Large 2x2 trees are accepted without classifying them as four trees",()=>{
  const p=scan(model("dark_oak",{wide:true,height:8}));assert(p);assert.equal(p.logs.length,32);
});
test("Leafless beams, player-placed timber and village building timber are excluded",()=>{
  const m=model();
  assert.equal(scan(m,undefined,{placedAt:p=>p.x===0 && p.y===65}),null);
  assert.equal(scan(m,undefined,{protectedAt:p=>p.x===0 && p.y===65}),null);
  for(const [k,b] of m.blocks)if(b.typeId.endsWith("_leaves"))m.blocks.delete(k);
  assert.equal(scan(m),null);
});
test("Manufactured blocks adjoining a trunk prevent treehouse demolition",()=>{
  const m=model();m.set({x:1,y:65,z:0},"minecraft:birch_planks");assert.equal(scan(m),null);
});
test("Trees with a bee nest or creaking heart adjoining their logs aren't dismantled",()=>{
  for(const type of ["minecraft:bee_nest","minecraft:creaking_heart"]) {
    const m=model();m.set({x:1,y:66,z:0},type);assert.equal(scan(m),null);
  }
});
test("Persistent placed leaves are preserved",()=>{
  const m=model(),at={x:2,y:68,z:0};m.set(at,"minecraft:oak_leaves",{persistent_bit:true,update_bit:false});
  const p=scan(m);assert(p);assert(!p.leaves.some(b=>key(b.location)===key(at)));
});
test("Adjacent separate grounded trunks are not felled as one tree",()=>{
  const m=model();for(let y=64;y<=68;y++)m.set({x:2,y,z:0},"minecraft:oak_log");m.set({x:1,y:67,z:0},"minecraft:oak_log");
  assert.equal(scan(m),null);
});
test("Two adjacent oak trunks aren't mistaken for a natural two-by-two trunk",()=>{
  const m=model();for(let y=64;y<=68;y++)m.set({x:1,y,z:0},"minecraft:oak_log");
  assert.equal(scan(m),null);
});
test("Shared canopy leaves closer to a neighboring tree are preserved",()=>{
  const m=model();for(let y=64;y<=69;y++)m.set({x:4,y,z:0},"minecraft:oak_log");
  m.set({x:3,y:69,z:0},"minecraft:oak_leaves",{persistent_bit:false});
  const p=scan(m);assert(p);assert(!p.leaves.some(b=>b.location.x>=2 && b.location.z===0));
});
test("Cocoa attached to a jungle trunk is collected with its harvest state",()=>{
  const m=model("jungle"),at={x:1,y:65,z:0};m.set(at,"minecraft:cocoa",{age:2,direction:1});
  const p=scan(m);assert(p);assert.equal(p.attachments.find(b=>b.typeId==="minecraft:cocoa").states.age,2);
});
test("An unloaded tree boundary or oversized survey fails without returning a partial tree",()=>{
  const m=model(),original=m.read;m.read=p=>p.x===8 ? undefined : original(p);assert.equal(scan(m),null);
  const huge=model("spruce",{height:60});assert.equal(scan(huge),null);
});
test("Three full native intervals are required; rapid callbacks don't advance progress",()=>{
  const s={started:0,hits:0};
  assert.equal(chopAttempt(s,8),false);assert.equal(s.nativeTicks,8);
  for(let t=9;t<16;t++)assert.equal(chopAttempt(s,t),false);
  assert.equal(s.hits,1);assert.equal(chopAttempt(s,16),false);assert.equal(chopAttempt(s,24),true);
});
test("Fast, slow and bare-hand native intervals all require three times the interval",()=>{
  for(const interval of [1,3,8,15,60,200]) {
    const s={started:10,hits:0};
    assert(!chopAttempt(s,10+interval));assert(!chopAttempt(s,10+2*interval));assert(chopAttempt(s,10+3*interval));
  }
});
test("Tree journals round-trip positions, states and drop location compactly",()=>{
  const p=scan(model()),entries=[...p.attachments,...p.leaves,...p.logs],job=encodeTreeJob(entries,p.dropAt);
  const decoded=decodeTreeJob(job);
  assert.equal(decoded.length,entries.length);assert(JSON.stringify(job).length<30000);
  assert.deepEqual(new Set(decoded.map(b=>key(b.location))),new Set(entries.map(b=>key(b.location))));
  assert.throws(()=>decodeTreeJob({...job,cursor:entries.length+1}));
  assert.throws(()=>decodeTreeJob({...job,palette:[["minecraft:diamond_block",{},false]],groups:[[0]]}));
});
