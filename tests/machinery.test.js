import test from "node:test";
import assert from "node:assert/strict";
import {DRILL_BIT,quarryTicks,MACHINE,DIRECTIONS,FUELS,LIMITS,add,posKey,framePositions,detectFrame,digPosition,volume,pipeRoutes,depositPlan,validateMachine,pipeAxis,PIPE_AXES,ELBOWS,BEND,pipePorts} from "../packs/living_villages_bp/scripts/machinery.js";
import {installMachinery} from "../packs/living_villages_bp/scripts/machinery-runtime.js";
import {runtime,resetRuntime,world,system,BlockPermutation,ItemStack,ActionFormData,permutation,stack} from "./fixtures.mjs";
// Quarry safety cases advance one full cycle. Pump safety cases advance one
// second of loaded ticks, stopping at handoff/injection boundaries for assertions.
function cycle(api) {
 runtime.tick+=40;api.tick(false);
 if([...api.status.values()].includes("Lifting native harvest")){runtime.tick+=5;api.tick(false);}
 runtime.tick=Math.ceil(runtime.tick/20)*20;
 const before=new Map([...api.records.values()].filter(m=>m.kind==="pump").map(m=>[m,m.packet?.id]));
 for(let i=0;i<20;i++) {
  api.tick(true,false);
  if([...before].some(([m,id])=>id?m.packet?.id!==id||m.packet?.phase!=="transit":!!m.packet))break;
 }
}
const at={x:0,y:64,z:0},frame={minX:0,maxX:3,minZ:0,maxZ:3,y:64};
const inventory=(r,p)=>r.dimension.getBlock(p).getComponent("minecraft:inventory").container;
const make=(r,p,type,states={})=>r.dimension.getBlock(p).setPermutation(permutation(type,states));
async function setup({fuel="minecraft:coal",count=2,villages=[]}={}) {
  const r=resetRuntime(),player=r.player(),getVillages=()=>villages;
  r.loot=(p,tool)=>{assert.equal(tool.typeId,"minecraft:diamond_pickaxe");return [new ItemStack(p.typeId==="minecraft:grass_block" ? "minecraft:dirt" : p.typeId==="minecraft:stone" ? "minecraft:cobblestone" : p.typeId,1)];};
  for(const p of framePositions(frame))make(r,p,MACHINE.frame);make(r,at,MACHINE.quarry);
  const fuelAt={x:-1,y:64,z:0},outAt={x:0,y:64,z:-1};make(r,fuelAt,"minecraft:chest");make(r,outAt,"minecraft:chest");
  inventory(r,fuelAt).setItem(0,new ItemStack(fuel,count));
  let api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages});await r.flush();
  const q=api.get("quarry",at,true);api.detect(q);api.put(q,{fuel:fuelAt,output:outAt,running:true},true);
  return {r,player,q,api,fuelAt,outAt,reload:async()=>{r.handlers={};r.extraIntervals=[];api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages});await r.flush();return api;}};
}
test("Quarry frames: all four corner orientations, closed boundaries and exact serpentine volumes",()=>{
  for(const sx of [-1,1])for(const sz of [-1,1]) {
    const f={minX:Math.min(0,4*sx),maxX:Math.max(0,4*sx),minZ:Math.min(0,6*sz),maxZ:Math.max(0,6*sz),y:64},blocks=new Map(framePositions(f).map(p=>[posKey(p),{typeId:MACHINE.frame}]));blocks.set(posKey(at),{typeId:MACHINE.quarry});
    assert.deepEqual(detectFrame(p=>blocks.get(posKey(p)),at),f);
    const positions=Array.from({length:volume(f,16)},(_,i)=>digPosition(f,i));assert.equal(new Set(positions.map(posKey)).size,240);
    assert(positions.every(p=>p.x>f.minX && p.x<f.maxX && p.z>f.minZ && p.z<f.maxZ && p.y>=48 && p.y<64));
    blocks.delete(posKey({x:4*sx,y:64,z:0}));assert.throws(()=>detectFrame(p=>blocks.get(posKey(p)),at),/Complete a level/);
  }
});
test("Quarry: mines inside the frame with native tool drops and fuel paid only for solid blocks",async()=>{
  const {r,q,api,fuelAt,outAt}=await setup();const target=digPosition(frame,0);cycle(api);
  assert.equal(r.dimension.getBlock(target).typeId,"minecraft:air");assert.equal(q.cursor,1);assert.equal(q.fuelCredit,31);assert.equal(inventory(r,fuelAt).getItem(0).amount,1);assert.equal(inventory(r,outAt).getItem(0).typeId,"minecraft:dirt");
  make(r,digPosition(frame,1),"minecraft:air");cycle(api);assert.equal(q.cursor,2);assert.equal(q.fuelCredit,31);
  assert.equal(r.dimension.getBlock(at).typeId,MACHINE.quarry);assert(framePositions(frame).filter(p=>posKey(p)!==posKey(at)).every(p=>r.dimension.getBlock(p).typeId===MACHINE.frame));
});
test("Quarry: full output never spends fuel, removes blocks or advances progress; draining resumes automatically",async()=>{
  const {r,q,api,fuelAt,outAt}=await setup(),out=inventory(r,outAt);
  for(let i=0;i<out.size;i++)out.setItem(i,new ItemStack("minecraft:cobblestone",64));
  cycle(api);assert.equal(q.cursor,0);assert.equal(q.fuelCredit,0);assert.equal(inventory(r,fuelAt).getItem(0).amount,2);assert.equal(r.dimension.getBlock(digPosition(frame,0)).typeId,"minecraft:grass_block");assert.match(api.status.values().next().value,/full/);
  out.setItem(3,undefined);cycle(api);assert.equal(q.cursor,1);assert.equal(out.getItem(3).typeId,"minecraft:dirt");
});
test("Quarry: partial stack capacity and unusual items elsewhere in storage remain intact",async()=>{
  const {r,q,api,outAt}=await setup(),out=inventory(r,outAt),named=stack("minecraft:diamond_sword",1,"Keepsake");named.lore=["Family sword"];named.enchantments=["unbreaking"];
  out.setItem(0,named);out.setItem(1,new ItemStack("minecraft:dirt",63));for(let i=2;i<out.size;i++)out.setItem(i,new ItemStack("minecraft:cobblestone",64));
  cycle(api);assert.equal(q.cursor,1);assert.equal(out.getItem(1).amount,64);assert.equal(out.getItem(0).nameTag,"Keepsake");assert.deepEqual(out.getItem(0).enchantments,["unbreaking"]);
});
test("Quarry fuels: every supported fuel yields its declared block credit; named fuel stays protected",async()=>{
  for(const [fuel,units] of Object.entries(FUELS)) {
    const {q,api}=await setup({fuel,count:1});cycle(api);assert.equal(q.fuelCredit,units-1,fuel);assert.equal(q.cursor,1);
  }
  const {r,q,api,fuelAt}=await setup();inventory(r,fuelAt).setItem(0,stack("minecraft:coal",1,"Display coal"));cycle(api);assert.equal(q.cursor,0);assert.equal(inventory(r,fuelAt).getItem(0).nameTag,"Display coal");
});
test("Quarry: unloaded frame, target, storage and absent players pause without spending; returning resumes",async()=>{
  for(const which of ["frame","target","fuel","output","player"]) {
    const s=await setup(),p=which==="frame" ? {x:3,y:64,z:3} : which==="target" ? digPosition(frame,0) : which==="fuel" ? s.fuelAt : s.outAt;
    if(which==="player")s.player.location={x:1000,y:64,z:0};else s.r.unloaded=new Set([posKey(p)]);
    cycle(s.api);assert.equal(s.q.cursor,0,which);assert.equal(s.q.fuelCredit,0);
    s.r.unloaded=new Set();s.player.location={...at};cycle(s.api);assert.equal(s.q.cursor,1,which);
  }
});
test("Quarry: liquids, containers, bedrock, protected tags and village volumes are left in place",async()=>{
  for(const type of ["minecraft:water","minecraft:lava","minecraft:chest","minecraft:bedrock","minecraft:oak_planks"]) {
    const {r,q,api}=await setup(),p=digPosition(frame,0);make(r,p,type);cycle(api);assert.equal(q.cursor,0);assert.equal(r.dimension.getBlock(p).typeId,type);
  }
  const s=await setup();s.r.blockTags=new Map([["minecraft:grass_block",["living_villages:quarry_protected"]]]);cycle(s.api);assert.equal(s.q.cursor,0);
  const v={completed:[{id:"cottage",variant:"legacy",origin:{x:1,y:63,z:1}}]};const t=await setup({villages:[v]});cycle(t.api);assert.equal(t.q.cursor,0);
});
test("Quarry: broken frames pause and repaired frames resume; depth completes and stops at the configured volume",async()=>{
  const {r,q,api}=await setup({count:64});make(r,{x:3,y:64,z:3},"minecraft:air");cycle(api);assert.equal(q.cursor,0);
  make(r,{x:3,y:64,z:3},MACHINE.frame);for(let i=0;i<volume(frame,16)+1;i++)cycle(api);assert.equal(q.cursor,64);assert.equal(q.running,false);assert.equal(r.dimension.getBlock({x:1,y:47,z:1}).typeId,"minecraft:dirt");
});
test("Quarry journal: intent-save failure edits nothing; partial writes recover once through reload",async()=>{
  for(const failure of ["intent","block","output","final"]) {
    const s=await setup(),set=world.setDynamicProperty;let saves=0;
    if(failure==="intent" || failure==="final")world.setDynamicProperty=(id,value)=>{if(id.startsWith("living_villages:machine_") && ++saves===(failure==="intent" ? 1 : 2))throw new Error("Injected operation save failure");set(id,value);};
    if(failure==="block")s.r.failEditAt=s.r.edits+1;
    if(failure==="output")s.r.failContainerAt=s.r.containerWrites+2;
    try{cycle(s.api);}finally{world.setDynamicProperty=set;}
    if(failure==="intent"){assert.equal(s.q.pending,null);assert.equal(s.r.dimension.getBlock(digPosition(frame,0)).typeId,"minecraft:grass_block");assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,2);}
    else assert(s.q.pending,failure);
    const api=await s.reload();cycle(api);const q=api.get("quarry",at);assert.equal(q.cursor,1,failure);assert.equal(q.pending,null);assert.equal(q.fuelCredit,31);assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,1);
  }
});
test("Quarry recovery: unloads wait, conflicting inventory/terrain is preserved and pending chests block pumps",async()=>{
  const s=await setup();s.r.failEditAt=s.r.edits+1;cycle(s.api);assert(s.q.pending);
  s.r.unloaded=new Set([posKey({x:3,y:64,z:3})]);cycle(s.api);assert(s.q.pending);assert.equal(s.q.cursor,0);
  s.r.unloaded=new Set([posKey(s.outAt)]);cycle(s.api);assert(s.q.pending);assert.equal(s.q.cursor,0);
  s.r.unloaded.clear();inventory(s.r,s.outAt).setItem(0,stack("minecraft:diamond",3));cycle(s.api);assert.equal(inventory(s.r,s.outAt).getItem(0).amount,3);assert.equal(s.q.cursor,0);
  inventory(s.r,s.outAt).setItem(0,undefined);make(s.r,digPosition(frame,0),"minecraft:glass");cycle(s.api);assert.equal(s.r.dimension.getBlock(digPosition(frame,0)).typeId,"minecraft:glass");assert(s.q.pending);
  make(s.r,digPosition(frame,0),"minecraft:grass_block");cycle(s.api);assert.equal(s.q.cursor,1);
});
test("Quarry saves: corruption fails closed without touching saved records or terrain",async()=>{
  const s=await setup(),id=[...s.r.props.keys()].find(k=>k.startsWith("living_villages:machine_"));s.r.props.set(id,"broken json");const warn=console.error;console.error=()=>{};
  let api;try{api=await s.reload();}finally{console.error=warn;}
  assert(api.isHalted());const edits=s.r.edits;cycle(api);assert.equal(s.r.edits,edits);assert.equal(s.r.props.get(id),"broken json");
});
async function pipeSetup(direction="east") {
  const r=resetRuntime(),player=r.player(),p={...at},vector=DIRECTIONS[direction],source=add(p,vector,-1),pipe=add(p,vector),target=add(p,vector,2);
  make(r,p,MACHINE.pump,{"living_villages:direction":direction});make(r,source,"minecraft:chest");make(r,pipe,MACHINE.pipe,{"minecraft:block_face":direction});make(r,target,"minecraft:barrel");
  const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await r.flush();const m=api.get("pump",p,true);api.put(m,{direction,running:true},true);return {r,player,api,m,p,vector,source,pipe,target};
}
function finishPacket(s,api=s.api){for(let i=0;api.get("pump",s.p).packet&&i<270;i++)cycle(api);assert.equal(api.get("pump",s.p).packet,null,api.status.get([...api.records.keys()].find(k=>k.includes("machine_p"))));}
test("Pumps: all six directions transfer native named, enchanted and lore-bearing items without reversing",async()=>{
  for(const direction of Object.keys(DIRECTIONS)) {
    const s=await pipeSetup(direction),item=stack("minecraft:diamond_sword",1,"Family blade");item.lore=["Keep safe"];item.enchantments=["mending"];
    inventory(s.r,s.source).setItem(0,item);cycle(s.api);assert.equal(inventory(s.r,s.source).getItem(0),undefined,direction);assert.equal(inventory(s.r,s.target).getItem(0),undefined);finishPacket(s);const moved=inventory(s.r,s.target).getItem(0);assert.equal(moved.nameTag,item.nameTag);assert.deepEqual(moved.lore,item.lore);assert.deepEqual(moved.enchantments,item.enchantments);
    cycle(s.api);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
  }
});
test("Pumps: full destinations, broken pipes, unloads and native transfer failures leave items in the source",async()=>{
  for(const failure of ["full","pipe","unloaded","transfer"]) {
    const s=await pipeSetup();inventory(s.r,s.source).setItem(0,new ItemStack("minecraft:iron_ingot",12));const out=inventory(s.r,s.target);
    if(failure==="full")for(let i=0;i<out.size;i++)out.setItem(i,new ItemStack("minecraft:cobblestone",64));
    if(failure==="pipe")make(s.r,s.pipe,"minecraft:air");if(failure==="unloaded")s.r.unloaded=new Set([posKey(s.target)]);if(failure==="transfer")s.r.failTransfer=true;
    cycle(s.api);assert.equal(inventory(s.r,s.source).getItem(0).amount,12,failure);
    s.r.failTransfer=false;s.r.unloaded=new Set();make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"east"});if(failure==="full")out.setItem(0,undefined);if(failure==="transfer")s.api.packets.recover(s.m);cycle(s.api);assert.equal(inventory(s.r,s.source).getItem(0).amount,11,failure);finishPacket(s);assert.equal(out.getItem(0).amount,1);
  }
});
test("Straight pipes: side contacts and old loops never bypass a full end store; bounds reject 129 segments",async()=>{
  const s=await pipeSetup(),full=inventory(s.r,s.target);for(let i=0;i<full.size;i++)full.setItem(i,new ItemStack("minecraft:dirt",64));
  const branch=add(s.pipe,DIRECTIONS.south);make(s.r,branch,MACHINE.pipe,{"minecraft:block_face":"south"});const next=add(branch,DIRECTIONS.south);make(s.r,next,"minecraft:chest");
  inventory(s.r,s.source).setItem(0,new ItemStack("minecraft:gold_ingot",3));
  for(const p of [{x:2,y:64,z:1},{x:3,y:64,z:1}])make(s.r,p,MACHINE.pipe,{"minecraft:block_face":"east"});
  cycle(s.api);assert.equal(inventory(s.r,s.source).getItem(0).amount,3);assert.equal(inventory(s.r,next).getItem(0),undefined);
  const visited=[];const route=pipeRoutes(p=>{visited.push(posKey(p));return s.r.dimension.getBlock(p);},s.p,"east");
  assert.equal(route.pipes.length,1);assert.deepEqual(visited,[posKey(s.pipe),posKey(s.target)]);
  // Unloaded side branches are not ports and cannot affect this complete line.
  s.r.unloaded=new Set([posKey(branch)]);full.setItem(0,undefined);cycle(s.api);assert.equal(inventory(s.r,s.source).getItem(0).amount,2);finishPacket(s);assert.equal(full.getItem(0).amount,1);
  s.r.unloaded.clear();for(let x=1;x<=129;x++)make(s.r,{x,y:64,z:0},MACHINE.pipe,{"minecraft:block_face":"east"});
  assert.throws(()=>pipeRoutes(p=>s.r.dimension.getBlock(p),s.p,"east"),/128/);
  make(s.r,{x:129,y:64,z:0},"minecraft:barrel");assert.equal(pipeRoutes(p=>s.r.dimension.getBlock(p),s.p,"east").pipes.length,128);
});
for(const face of ["east","west"])test("S bridge from "+face+" turns both tips and keeps the bridge straight",async()=>{
  const {r,player}=await setup();
  const read=p=>r.dimension.getBlock(p);
  for(const x of [-1,1]){
    make(r,{...at,x},MACHINE.pipe,{"minecraft:block_face":"north"});
    make(r,{...at,x,z:x},MACHINE.pipe,{"minecraft:block_face":"north"});
  }
  make(r,at,MACHINE.pipe,{"minecraft:block_face":face});
  r.treePlace({block:read(at),player});
  assert.equal(pipeAxis(read(at)),"x");
  assert.deepEqual(pipeRoutes(read,{...at,x:-1,z:-2},"south").pipes.map(posKey),
    [[-1,-1],[-1,0],[0,0],[1,0],[1,1]].map(([x,z])=>posKey({...at,x,z})));
  const brokenBlockPermutation=read(at).permutation;
  make(r,at,"minecraft:air");
  r.treeAfter({dimension:r.dimension,block:read(at),brokenBlockPermutation,player});
  for(const x of [-1,1])assert.deepEqual(pipePorts(read({...at,x})),PIPE_AXES.z);
});

test("Elbows: protect busy lines, honor pumps, and defer ambiguous or unloaded contacts",async()=>{
  const {r,player}=await setup(),gap={x:20,y:70,z:20},read=p=>r.dimension.getBlock(p);
  const put=(p,face)=>make(r,p,MACHINE.pipe,{"minecraft:block_face":face});
  const place=face=>{put(gap,face);r.treePlace({block:read(gap),player});};
  const left=add(gap,DIRECTIONS.west),right=add(gap,DIRECTIONS.east),north=add(left,DIRECTIONS.north);
  put(left,"north");put(right,"north");
  make(r,north,MACHINE.pump,{"living_villages:direction":"south"});
  make(r,add(left,DIRECTIONS.south),"minecraft:barrel");
  make(r,add(right,DIRECTIONS.north),"minecraft:barrel");
  place("east");
  assert.deepEqual(pipePorts(read(left)),PIPE_AXES.z);
  assert.deepEqual(pipePorts(read(right)),["west","north"]);
  make(r,add(left,DIRECTIONS.south),"minecraft:air");
  r.unloaded=new Set([posKey(north)]);place("east");
  assert.deepEqual(pipePorts(read(left)),PIPE_AXES.z);
  r.unloaded.clear();place("east");
  assert.deepEqual(pipePorts(read(left)),["east","north"]);
  const flank=add(gap,DIRECTIONS.south);
  put(flank,"east");put(left,"north");put(right,"north");
  place("up"); // Click the floor in a crowded group.
  assert.deepEqual(pipePorts(read(gap)),PIPE_AXES.y);
  assert.deepEqual(pipePorts(read(left)),PIPE_AXES.z);
  assert.deepEqual(pipePorts(read(flank)),PIPE_AXES.x);
  make(r,flank,"minecraft:air");place("up");
  assert.deepEqual(pipePorts(read(gap)),PIPE_AXES.x);
  assert.deepEqual(pipePorts(read(left)),["east","north"]);
  assert.deepEqual(pipePorts(read(right)),["west","north"]);
});

test("Elbows: a rising staircase counts 128 turns and rejects one extra before inventory access",()=>{
  for(const count of [128,129]){
    const cells=new Map();
    let pos=add(at,DIRECTIONS.east);
    for(let i=0;i<count;i++){
      const pair=i%2?["down","east"]:["up","west"];
      const bend=ELBOWS.findIndex(ports=>ports.every(d=>pair.includes(d)))+1;
      cells.set(posKey(pos),{typeId:MACHINE.pipe,permutation:permutation(MACHINE.pipe,{[BEND]:bend})});
      pos=add(pos,i%2?DIRECTIONS.east:DIRECTIONS.up);
    }
    cells.set(posKey(pos),{typeId:"minecraft:barrel"});
    const trace=()=>pipeRoutes(p=>cells.get(posKey(p)),at,"east");
    if(count===128)assert.deepEqual(trace().containers,[pos]);
    else assert.throws(trace,/128/);
  }
});

test("Elbows: every orientation accepts either entry and rejects the four sides",()=>{
  assert.equal(new Set(ELBOWS.map(ports=>ports.join())).size,12);
  for(const [i,ports] of ELBOWS.entries())for(const direction of Object.keys(DIRECTIONS)){
    const first=add(at,DIRECTIONS[direction]);
    const read=p=>posKey(p)===posKey(at)?{typeId:MACHINE.pipe,permutation:permutation(MACHINE.pipe,{[BEND]:i+1})}:{typeId:"minecraft:barrel"};
    const entry=Object.keys(DIRECTIONS).find(d=>posKey(add(first,DIRECTIONS[d]))===posKey(at));
    if(!ports.includes(direction))assert.throws(()=>pipeRoutes(read,first,entry),/misaligned/);
    else {
      const end=add(at,DIRECTIONS[ports.find(face=>face!==direction)]);
      assert.deepEqual(pipeRoutes(read,first,entry).containers,[end]);
    }
  }
});

test("Elbows: a vertical offset pins both turns across blocked output, reload, repair and return",async()=>{
  for(const returning of [false,true]){
    const s=await pipeSetup(),source=inventory(s.r,s.source);
    const elbow=(pos,a,b)=>make(s.r,pos,MACHINE.pipe,{[BEND]:1+ELBOWS.findIndex(ports=>ports.includes(a)&&ports.includes(b))});
    const bridge=add(s.pipe,DIRECTIONS.up),tip=add(bridge,DIRECTIONS.up),end=add(tip,DIRECTIONS.east);
    elbow(s.pipe,"west","up");make(s.r,bridge,MACHINE.pipe);elbow(tip,"down","east");
    make(s.r,end,"minecraft:barrel");
    const output=inventory(s.r,end),item=stack("minecraft:diamond_sword",1,"Offset blade");
    item.damage=37;item.lore=["Pinned"];source.setItem(0,item);
    for(let i=0;i<output.size;i++)output.setItem(i,new ItemStack("minecraft:dirt",64));
    cycle(s.api);assert.equal(source.getItem(0).damage,37);
    output.setItem(0,undefined);cycle(s.api);
    const id=s.m.packet.carrier;
    for(let i=0;i<26;i++)s.api.tick(true,false);
    assert.equal(s.m.packet.units,26);
    assert.deepEqual(world.getEntity(id).location,{x:1.5,y:64.8,z:.5});
    s.r.handlers={};s.r.extraIntervals=[];
    const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});
    await s.r.flush();
    const m=api.get("pump",s.p);
    assert.equal(m.packet.carrier,id);
    if(returning)api.packets.cancel(m);
    // A shortcut to the same store must not replace the captured cells.
    make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"east"});
    elbow(s.target,"west","up");make(s.r,add(s.target,DIRECTIONS.up),MACHINE.pipe);
    cycle(api);assert.equal(m.packet.units,26);
    elbow(s.pipe,"west","up");s.r.unloaded=new Set([posKey(bridge)]);
    cycle(api);assert.equal(m.packet.units,26);
    s.r.unloaded.clear();finishPacket(s,api);
    const delivered=(returning?source:output).getItem(0);
    assert.equal(delivered.damage,37);assert.deepEqual(delivered.lore,["Pinned"]);
    assert.equal((returning?output:source).getItem(0),undefined);
    assert(!world.getEntity(id));
  }
});
test("Straight pipes: each axis rejects side entry and non-port inventories, retaining native items",async()=>{
  for(const direction of Object.keys(DIRECTIONS)) {
    const s=await pipeSetup(direction),item=stack("minecraft:diamond_sword",1,"Do not reroute");item.lore=["Custody remains native"];item.enchantments=["mending"];
    inventory(s.r,s.source).setItem(0,item);
    const axis=pipeAxis(s.r.dimension.getBlock(s.pipe)),wrong=Object.keys(PIPE_AXES).find(a=>a!==axis);
    make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":PIPE_AXES[wrong][0]});cycle(s.api);
    assert.equal(inventory(s.r,s.source).getItem(0).nameTag,item.nameTag);assert.equal(inventory(s.r,s.target).getItem(0),undefined);
    assert.match(s.api.status.get([...s.api.records.keys()][0]),/misaligned/);
    make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":direction});make(s.r,s.target,"minecraft:air");
    const side=Object.values(DIRECTIONS).find(v=>!v[axis]),sideStore=add(s.pipe,side);make(s.r,sideStore,"minecraft:barrel");cycle(s.api);
    assert.equal(inventory(s.r,sideStore).getItem(0),undefined);assert.deepEqual(inventory(s.r,s.source).getItem(0).lore,item.lore);
  }
});
test("Straight pipes: legacy defaults pause safely, empty-hand repair survives reload with the original pump save",async()=>{
  const s=await pipeSetup(),item=stack("minecraft:diamond_sword",1,"Saved blade");item.enchantments=["mending"];item.lore=["Legacy source inventory"];
  inventory(s.r,s.source).setItem(0,item);make(s.r,s.pipe,MACHINE.pipe);assert.equal(pipeAxis(s.r.dimension.getBlock(s.pipe)),"y");
  cycle(s.api);assert.equal(inventory(s.r,s.source).getItem(0).nameTag,item.nameTag);
  s.player.isSneaking=true;const event={player:s.player,block:s.r.dimension.getBlock(s.pipe),isFirstEvent:true};s.r.blockInteract(event);await s.r.flush();assert(event.cancel);
  assert.equal(pipeAxis(s.r.dimension.getBlock(s.pipe)),"x");
  s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();cycle(api);
  assert.equal(inventory(s.r,s.source).getItem(0),undefined);finishPacket(s,api);const moved=inventory(s.r,s.target).getItem(0);assert.equal(moved.nameTag,item.nameTag);assert.deepEqual(moved.lore,item.lore);assert.deepEqual(moved.enchantments,item.enchantments);
  assert.equal(api.get("pump",s.p).schema,1);assert.equal(api.get("pump",s.p).direction,"east");cycle(api);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
});
test("Straight pipes: orientation changes between partial transfers and reload never reroute remaining custody",async()=>{
  const s=await pipeSetup(),item=new ItemStack("minecraft:gold_ingot",8),target=inventory(s.r,s.target);
  inventory(s.r,s.source).setItem(0,item);for(let i=0;i<target.size;i++)target.setItem(i,new ItemStack("minecraft:dirt",64));
  const partial=item.clone();partial.amount=63;target.setItem(0,partial);cycle(s.api);
  assert.equal(inventory(s.r,s.source).getItem(0).amount,7);assert.equal(target.getItem(0).amount,63);
  make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"south"});target.setItem(1,undefined);cycle(s.api);
  assert.equal(inventory(s.r,s.source).getItem(0).amount,7);assert.equal(target.getItem(1),undefined);
  s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();cycle(api);
  assert.equal(inventory(s.r,s.source).getItem(0).amount,7);
  make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"east"});finishPacket(s,api);assert.equal(target.getItem(0).amount,64);
  for(let i=0;i<7;i++){cycle(api);finishPacket(s,api);}
  assert.equal(inventory(s.r,s.source).getItem(0),undefined);assert.equal(target.getItem(1).amount,7);assert.equal(target.getItem(1).typeId,item.typeId);
});
test("Storage plans: multi-item drops fit atomically, never partly mine into insufficient space",()=>{
  const r=resetRuntime(),p={...at};make(r,p,"minecraft:chest");const c=inventory(r,p);for(let i=0;i<26;i++)c.setItem(i,new ItemStack("minecraft:dirt",64));
  assert.equal(depositPlan(c,[new ItemStack("minecraft:raw_iron",1),new ItemStack("minecraft:diamond",1)],ItemStack),undefined);assert.equal(c.getItem(26),undefined);
  assert.equal(depositPlan(c,[new ItemStack("minecraft:raw_iron",3)],ItemStack)[0].after.amount,3);
});
test("Quarry and pump: saved operations lock their chests until recovery, then normal pumping resumes",async()=>{
  const s=await setup(),p={x:1,y:64,z:-1},pipe={x:2,y:64,z:-1},target={x:3,y:64,z:-1};
  make(s.r,p,MACHINE.pump,{"living_villages:direction":"east"});make(s.r,pipe,MACHINE.pipe,{"minecraft:block_face":"east"});make(s.r,target,"minecraft:chest");const pump=s.api.get("pump",p,true);s.api.put(pump,{direction:"east",running:true},true);
  const set=world.setDynamicProperty;let writes=0;world.setDynamicProperty=(id,value)=>{if(id.startsWith("living_villages:machine_q") && ++writes===4)throw new Error("Injected final save failure");set(id,value);};
  try{cycle(s.api);}finally{world.setDynamicProperty=set;}
  assert(s.q.pending);assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);assert.equal(inventory(s.r,target).getItem(0),undefined);
  cycle(s.api);assert.equal(s.q.pending,null);assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);assert.equal(inventory(s.r,target).getItem(0),undefined);assert.equal(s.q.cursor,1);s.api.put(s.q,{running:false},true);finishPacket({...s,p});assert.equal(inventory(s.r,target).getItem(0).amount,1);
});
test("Pump aliases: a second half of the source double chest is never an output destination",async()=>{
  const s=await pipeSetup(),source=inventory(s.r,s.source);source.size=54;source.setItem(0,new ItemStack("minecraft:iron_ingot",20));
  const half={x:-1,y:64,z:1};make(s.r,half,"minecraft:chest");s.r.inventories.set(posKey(half),source);
  for(const p of [{x:1,y:64,z:1},{x:0,y:64,z:1}])make(s.r,p,MACHINE.pipe);
  const target=inventory(s.r,s.target);for(let i=0;i<target.size;i++)target.setItem(i,new ItemStack("minecraft:dirt",64));
  cycle(s.api);assert.equal(source.getItem(0).amount,20);
});
test("Quarry protection: metadata-bearing loot stays unmined and doTileDrops is respected",async()=>{
  const s=await setup();s.r.loot=()=>[stack("minecraft:diamond",1,"Special ore")];cycle(s.api);assert.equal(s.q.cursor,0);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,2);
  const drops=world.gameRules.doTileDrops;world.gameRules.doTileDrops=false;
  try{cycle(s.api);assert.equal(s.q.cursor,1);assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);}finally{world.gameRules.doTileDrops=drops;}
});
test("Machinery controls: stale forms and chest links cannot overwrite another player's configuration",async()=>{
  const s=await setup();s.api.put(s.q,{running:false},true);let respond;
  s.r.formResponses.push(new Promise(resolve=>{respond=resolve;}));const form=s.api.menu(s.player,s.q);await s.r.flush();
  s.api.put(s.q,{depth:8},true);respond({canceled:false,selection:0});await form;assert.equal(s.q.running,false);assert.equal(s.q.depth,8);assert(s.r.messages.some(m=>m.includes("Another player")));
  s.r.formResponses.push({canceled:false,selection:2});await s.api.menu(s.player,s.q);s.api.put(s.q,{depth:16},true);
  const event={block:s.r.dimension.getBlock({x:0,y:64,z:-1}),player:s.player,isFirstEvent:true};s.r.blockInteract(event);await s.r.flush();assert(event.cancel);assert.deepEqual(s.q.fuel,s.fuelAt);assert(s.r.messages.some(m=>m.includes("expired")));
});
test("Machinery lifecycle: breaking a controller retires it; pending operations prevent dismantling",async()=>{
  const s=await setup();s.r.failEditAt=s.r.edits+1;cycle(s.api);assert(s.q.pending);
  const event={block:s.r.dimension.getBlock(at),player:s.player};s.r.treeBefore(event);assert(event.cancel);
  cycle(s.api);assert.equal(s.q.pending,null);make(s.r,at,"minecraft:air");s.r.treeAfter({block:s.r.dimension.getBlock(at),dimension:s.r.dimension,player:s.player});assert.equal(s.api.records.size,0);
});
test("Machinery limits and malformed journals fail closed without discarding existing progress",async()=>{
  const s=await setup();assert.throws(()=>s.api.put(s.q,{depth:0}));assert.equal(s.q.depth,16);
  assert.throws(()=>s.api.put(s.q,{fuelCredit:10000}));assert.throws(()=>s.api.put(s.q,{pending:{at:digPosition(frame,0)}}));
  const otherAt={x:1,y:64,z:1};for(const p of framePositions({minX:1,maxX:4,minZ:1,maxZ:4,y:64}))make(s.r,p,MACHINE.frame);make(s.r,otherAt,MACHINE.quarry);const other=s.api.get("quarry",otherAt,true);assert.throws(()=>s.api.detect(other),/reserves/);
});
test("Machinery lifecycle: unloaded controllers stay registered; loaded destroyed machines free their slots",async()=>{
  const s=await setup();s.api.put(s.q,{running:false},true);s.r.unloaded=new Set([posKey(at)]);cycle(s.api);assert.equal(s.api.records.size,1);
  s.r.unloaded.clear();make(s.r,at,"minecraft:air");cycle(s.api);assert.equal(s.api.records.size,0);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,2);
});

test("Native packets: one-item extraction, real location and component-compatible merging precede empty slots",async()=>{
 const s=await pipeSetup(),source=inventory(s.r,s.source),out=inventory(s.r,s.target),item=stack("minecraft:gold_ingot",4,"Parcel");
 item.lore=["Owner's supplies"];item.components={addon:{unrecognized:[1,"two"]}};item.maxAmount=16;
 source.setItem(0,item);const compatible=item.clone();compatible.amount=15;out.setItem(7,compatible);
 const other=item.clone();other.amount=8;other.components.addon.unrecognized=["different"];out.setItem(2,other);
 cycle(s.api);assert.equal(source.getItem(0).amount,3);assert.equal(out.getItem(7).amount,15);assert(!out.getItem(0));
 const id=s.m.packet.carrier,carrier=world.getEntity(id);assert.equal(carrier.inventory.getItem(1).amount,1);assert.equal(s.m.packet.index,0);
 cycle(s.api);assert.equal(s.m.packet.index,1);assert.equal(Math.floor(carrier.location.x),s.pipe.x);assert.equal(out.getItem(7).amount,15);
 finishPacket(s);assert.equal(out.getItem(7).amount,16);assert.equal(out.getItem(2).amount,8);assert(!out.getItem(0));assert.deepEqual(out.getItem(7).components,item.components);assert.equal(source.getItem(0).amount,3);
});
test("Native packets: destroyed source/controller, reload, route break, unload and full output retain one exact native owner",async()=>{
 const s=await pipeSetup(),source=inventory(s.r,s.source),out=inventory(s.r,s.target),item=stack("minecraft:diamond_sword",1,"Family blade");
 item.enchantments=[{id:"mending",level:1}];item.damage=43;item.components={unknown:{owner:"original"}};source.setItem(0,item);cycle(s.api);
 const id=s.m.packet.carrier;assert(!source.getItem(0));make(s.r,s.source,"minecraft:air");make(s.r,s.p,"minecraft:air");cycle(s.api);assert(s.m.packet);assert.equal(world.getEntity(id).inventory.getItem(1).damage,43);
 s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();const m=api.get("pump",s.p);assert.equal(m.packet.carrier,id);
 make(s.r,s.p,MACHINE.pump,{"living_villages:direction":"east"});api.put(m,{running:true});make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"up"});cycle(api);assert(!out.getItem(0));
 make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"east"});s.r.unloaded=new Set([posKey(s.pipe)]);cycle(api);assert.equal(m.packet.index,0);s.r.unloaded.clear();
 for(let n=0;n<out.size;n++)out.setItem(n,new ItemStack("minecraft:dirt",64));cycle(api);cycle(api);cycle(api);assert.equal(world.getEntity(id).inventory.getItem(1).amount,1);
 out.setItem(5,undefined);finishPacket(s,api);const moved=out.getItem(5);assert.equal(moved.nameTag,item.nameTag);assert.equal(moved.damage,43);assert.deepEqual(moved.enchantments,item.enchantments);assert.deepEqual(moved.components,item.components);assert(!world.getEntity(id));
});
test("Native packets: prepared extraction is never replayed, including native write-then-throw and private split recovery",async()=>{
 for(const failure of ["before-move","after-move","split-copy","split-debit"]){
  const s=await pipeSetup(),source=inventory(s.r,s.source),out=inventory(s.r,s.target),item=stack("minecraft:iron_ingot",5,"Tracked");item.components={opaque:{value:7}};source.setItem(0,item);
  const move=source.moveItem.bind(source);source.moveItem=(...args)=>{if(failure==="before-move")throw Error("before native handoff");move(...args);if(failure==="after-move")throw Error("after native handoff");};
  const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);let injected=false;s.r.dimension.spawnEntity=(...args)=>{const e=spawn(...args);if(e.typeId==="living_villages:pump_packet"){const set=e.inventory.setItem.bind(e.inventory);e.inventory.setItem=(slot,value)=>{set(slot,value);if(!injected&&((failure==="split-copy"&&slot===1)||(failure==="split-debit"&&slot===0&&value?.amount===4))){injected=true;throw Error("native split wrote before throwing");}};}return e;};
  cycle(s.api);source.moveItem=move;s.r.dimension.spawnEntity=spawn;const identity=s.m.packet.id;
  s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();cycle(api);
  if(failure==="before-move"){assert.equal(source.getItem(0).amount,5);assert.equal(api.get("pump",s.p).packet.id,identity);assert(!out.getItem(0));api.packets.recover(api.get("pump",s.p));cycle(api);}
  assert.equal(source.getItem(0).amount,4);finishPacket(s,api);assert.equal(out.getItem(0).amount,1);assert.deepEqual(out.getItem(0).components,item.components);
 }
});
test("Native packets: arrival intent failures do not replay into player-edited output",async()=>{
 for(const after of [false,true]){
  const s=await pipeSetup(),out=inventory(s.r,s.target);inventory(s.r,s.source).setItem(0,stack("minecraft:diamond",1,"Delivery"));cycle(s.api);cycle(s.api);cycle(s.api);
  const holder=world.getEntity(s.m.packet.carrier).inventory,transfer=holder.transferItem.bind(holder);holder.transferItem=(...args)=>{if(after)transfer(...args);throw Error("ambiguous native arrival");};cycle(s.api);assert.equal(s.m.packet.phase,"arrival");holder.transferItem=transfer;
  const delivered=out.getItem(0);if(delivered){assert.equal(delivered.amount,1);out.setItem(0,stack("minecraft:dirt",12));}
  s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();cycle(api);
  if(after){assert.equal(api.get("pump",s.p).packet,null);assert.equal(out.getItem(0).amount,12);}
  else{assert.equal(api.get("pump",s.p).packet.phase,"paused");assert(!out.getItem(0));api.packets.recover(api.get("pump",s.p));finishPacket(s,api);assert.equal(out.getItem(0).amount,1);}
 }
});
test("Native packets: cancellation retraces real custody and pauses before any reinjection",async()=>{
 const s=await pipeSetup(),source=inventory(s.r,s.source),out=inventory(s.r,s.target);source.setItem(0,stack("minecraft:iron_ingot",3,"Return me"));
 cycle(s.api);cycle(s.api);assert.equal(s.m.packet.index,1);assert.equal(source.getItem(0).amount,2);s.api.packets.cancel(s.m);finishPacket(s);
 assert.equal(source.getItem(0).amount,3);assert(!out.getItem(0));assert.equal(s.m.running,false);cycle(s.api);assert.equal(source.getItem(0).amount,3);
});
test("Native packets: source edits can hold return escrow without locking or overwriting any player slot",async()=>{
 const s=await pipeSetup(),source=inventory(s.r,s.source),out=inventory(s.r,s.target),item=stack("minecraft:gold_ingot",5,"Escrow");source.setItem(0,item);
 const move=source.moveItem.bind(source);source.moveItem=(...args)=>{move(...args);for(let n=0;n<source.size;n++)source.setItem(n,new ItemStack("minecraft:dirt",64));};cycle(s.api);source.moveItem=move;
 assert.equal(s.m.packet.phase,"return");const carrier=world.getEntity(s.m.packet.carrier);assert.equal(carrier.inventory.getItem(0).amount,4);assert.equal(carrier.inventory.getItem(1).amount,1);assert(!out.getItem(0));
 source.setItem(4,new ItemStack("minecraft:diamond",3));cycle(s.api);assert.equal(source.getItem(4).amount,3);
 source.setItem(7,undefined);cycle(s.api);assert.equal(source.getItem(7).amount,4);assert.equal(s.m.packet.phase,"transit");finishPacket(s);assert.equal(out.getItem(0).amount,1);assert.equal(source.getItem(4).amount,3);
});
test("Native packets: unloaded carrier never creates a replacement or re-debits its source",async()=>{
 const s=await pipeSetup(),source=inventory(s.r,s.source);source.setItem(0,new ItemStack("minecraft:iron_ingot",3));cycle(s.api);const id=s.m.packet.carrier,count=s.r.spawnCount;
 s.r.unloadedEntities=new Set([id]);cycle(s.api);cycle(s.api);assert.equal(source.getItem(0).amount,2);assert.equal(s.r.spawnCount,count);assert.equal(s.m.packet.carrier,id);
 s.r.unloadedEntities.clear();finishPacket(s);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);assert.equal(source.getItem(0).amount,2);
});
test("Native packets: replacement controls restore only the saved arrow while custody waits",async()=>{
 const s=await pipeSetup();inventory(s.r,s.source).setItem(0,new ItemStack("minecraft:diamond",1));cycle(s.api);s.api.put(s.m,{running:false},true);
 make(s.r,s.p,MACHINE.pump,{"living_villages:direction":"north"});s.r.formResponses.push({canceled:false,selection:5},{canceled:true});await s.api.menu(s.player,s.m);
 assert.equal(s.r.dimension.getBlock(s.p).permutation.getAllStates()["living_villages:direction"],"east");assert.equal(s.m.packet.direction,"east");s.api.put(s.m,{running:true});finishPacket(s);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
});
test("Native packets: opaque non-mergeable native data can still be split without a lossy codec",async()=>{
 const s=await pipeSetup(),source=inventory(s.r,s.source),item=stack("minecraft:gold_ingot",4,"Nonmergeable");item.components={nonmergeable:true,opaque:{bytes:[3,4,5]}};source.setItem(0,item);
 cycle(s.api);assert.equal(source.getItem(0).amount,3);finishPacket(s);assert.deepEqual(inventory(s.r,s.target).getItem(0).components,item.components);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
});
test("Native packets: interrupted physical movement resolves from the same carrier without another extraction",async()=>{
 for(const after of [false,true]){
  const s=await pipeSetup(),source=inventory(s.r,s.source);source.setItem(0,new ItemStack("minecraft:iron_ingot",3));cycle(s.api);const id=s.m.packet.carrier,set=world.setDynamicProperty;let failed=false;
  world.setDynamicProperty=(key,value)=>{const p=typeof value==="string"?JSON.parse(value)?.packet:undefined;if(!failed&&p?.phase==="transit"&&p.index===1){failed=true;if(after)set(key,value);throw Error("movement receipt failure");}set(key,value);};
  try{cycle(s.api);}finally{world.setDynamicProperty=set;}
  assert.equal(Math.floor(world.getEntity(id).location.x),s.pipe.x);s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();
  finishPacket(s,api);assert.equal(source.getItem(0).amount,2);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);assert.equal(s.r.entities.filter(e=>e.typeId==="living_villages:pump_packet"&&e.isValid).length,0);
 }
});
test("Pump mechanism: committed extraction/admission pulses in six orientations, stopped waits and reload",async()=>{
 const motion=s=>s.r.dimension.getBlock(s.p).permutation.getAllStates()["living_villages:motion"];
 for(const direction of Object.keys(DIRECTIONS)) {
  const s=await pipeSetup(direction),from=inventory(s.r,s.source),out=inventory(s.r,s.target);
  s.api.tick();assert.equal(motion(s),"waiting");
  from.setItem(0,stack("minecraft:iron_ingot",3,"Parcel"));s.api.tick();assert.equal(motion(s),"extracting");assert.equal(from.getItem(0).amount,2);
  // A reload cannot replay the saved extraction pose or debit.
  s.r.handlers={};s.r.extraIntervals=[];
  const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();
  api.tick();assert.equal(motion(s),"waiting");assert.equal(from.getItem(0).amount,2);
  for(let i=0;i<out.size;i++)out.setItem(i,new ItemStack("minecraft:dirt",64));
  cycle(api);cycle(api);assert.equal(motion(s),"waiting");assert(api.get("pump",s.p).packet);
  make(s.r,s.pipe,"minecraft:air");api.tick();assert.equal(motion(s),"waiting");
  make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":direction});s.r.unloaded=new Set([posKey(s.target)]);api.tick();assert.equal(motion(s),"waiting");
  s.r.unloaded=new Set();out.setItem(0,undefined);api.tick();assert.equal(motion(s),"pushing");assert.equal(out.getItem(0).amount,1);assert.equal(from.getItem(0).amount,2);
  api.put(api.get("pump",s.p),{running:false});s.r.tick+=10;api.tick();assert.equal(motion(s),"idle");
 }
});
test("Pump presentation failure cannot interrupt committed native transport",async()=>{
 const s=await pipeSetup();inventory(s.r,s.source).setItem(0,new ItemStack("minecraft:iron_ingot",2));
 const original=s.r.dimension.getBlock.bind(s.r.dimension);let failures=0;
 s.r.dimension.getBlock=p=>{const b=original(p);if(b?.typeId===MACHINE.pump)b.setPermutation=()=>{failures++;throw Error("visual unavailable");};return b;};
 s.api.tick();finishPacket(s);assert(failures>0);assert.equal(inventory(s.r,s.source).getItem(0).amount,1);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);s.r.dimension.getBlock=original;
});

test("Drill bits: actual native slot preserves named opaque stacks, removable reuse and all capped cycle times",async()=>{
 for(let bits=0;bits<=8;bits++) {
  const s=await setup(),upgrade={x:-2,y:64,z:0};make(s.r,upgrade,"minecraft:barrel");
  s.api.put(s.q,{upgrade},true);
  const native=stack(DRILL_BIT,bits||1,'Reusable family drill bits');native.lore=['Keep me'];native.components={opaque:{foreign:42}};
  if(bits)inventory(s.r,upgrade).setItem(0,native);
  const duration=quarryTicks(bits),target=digPosition(frame,0);
  for(let tick=5;tick<duration;tick+=5){s.r.tick=tick;s.api.tick();assert.equal(s.q.cursor,0,`not delivered early: ${bits}/${tick}`);}
  // Final five ticks are the cosmetic lift after one actual successful harvest.
  assert.equal(s.r.dimension.getBlock(target).typeId,"minecraft:air");
  assert(s.q.pending);assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);
  const drill=s.r.entities.find(e=>e.isValid&&e.typeId==='living_villages:quarry_drill');
  assert.equal(drill.location.x,target.x+.5);assert.equal(drill.location.z,target.z+.5);
  assert(!s.r.entities.some(e=>e.typeId==='minecraft:item'));
  s.r.tick=duration;s.api.tick();assert.equal(s.q.cursor,1);assert.equal(s.q.pending,null);
  assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);
  if(bits) {
   assert.deepEqual(JSON.parse(JSON.stringify(inventory(s.r,upgrade).getItem(0))),JSON.parse(JSON.stringify(native)));
   inventory(s.r,upgrade).moveItem(0,1,inventory(s.r,upgrade));assert.equal(s.api.bits(s.q),0);
   inventory(s.r,upgrade).moveItem(1,0,inventory(s.r,upgrade));assert.equal(s.api.bits(s.q),bits);
   assert.deepEqual(JSON.parse(JSON.stringify(inventory(s.r,upgrade).getItem(0))),JSON.parse(JSON.stringify(native)));
  }
  assert.equal(quarryTicks(bits),Math.max(10,40-5*bits));
 }
});

test("Drill bits: native upgrade store stays accessible; edits restart work and unload/reload never fabricate bits",async()=>{
 const s=await setup(),upgrade={x:-2,y:64,z:0};make(s.r,upgrade,"minecraft:barrel");s.api.put(s.q,{upgrade},true);
 inventory(s.r,upgrade).setItem(0,stack(DRILL_BIT,6,'Six'));
 s.r.tick=5;s.api.tick();assert(s.q.pending); // Fastest bit cycle is a 5-tick drill + 5-tick lift.
 const savedBits=inventory(s.r,upgrade).getItem(0);
 s.r.unloaded=new Set([posKey(s.outAt)]);s.r.tick=10;s.api.tick();assert(s.q.pending);
 inventory(s.r,upgrade).setItem(0,undefined); // A player can remove bits even while output is unloaded.
 const api=await s.reload();s.r.unloaded.clear();cycle(api);assert.equal(api.get('quarry',at).cursor,1);
 assert.equal(inventory(s.r,upgrade).getItem(0),undefined);assert.equal(savedBits.amount,6);
 assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);
 const q=api.get('quarry',at);s.r.tick+=5;api.tick();assert.equal(q.cursor,1);
 make(s.r,digPosition(frame,1),'minecraft:stone');s.r.tick+=5;api.tick();
 for(let i=0;i<6;i++){s.r.tick+=5;api.tick();assert.equal(q.cursor,1);}
 s.r.tick+=5;api.tick();assert(q.pending);s.r.tick+=5;api.tick();assert.equal(q.cursor,2);
});

test("Drill bits: missing/wrong upgrade store, fuel exhaustion and full output pause before real extraction",async()=>{
 for(const failure of ['wrong','missing','unloaded','fuel','full']) {
  const s=await setup(),upgrade={x:-2,y:64,z:0};make(s.r,upgrade,'minecraft:barrel');s.api.put(s.q,{upgrade},true);
  inventory(s.r,upgrade).setItem(0,new ItemStack(DRILL_BIT,64));
  if(failure==='wrong')inventory(s.r,upgrade).setItem(0,new ItemStack('minecraft:diamond',1));
  if(failure==='missing')make(s.r,upgrade,'minecraft:air');
  if(failure==='unloaded')s.r.unloaded=new Set([posKey(upgrade)]);
  if(failure==='fuel')inventory(s.r,s.fuelAt).setItem(0,undefined);
  if(failure==='full')for(let i=0;i<27;i++)inventory(s.r,s.outAt).setItem(i,new ItemStack('minecraft:cobblestone',64));
  s.r.tick=40;s.api.tick();assert.equal(s.q.cursor,0,failure);assert.equal(s.q.pending,null);assert.equal(s.q.fuelCredit,0);
  assert.equal(s.r.dimension.getBlock(digPosition(frame,0)).typeId,'minecraft:grass_block');
 }
});

test("Quarry migration: a phase-less legacy intent preserves bytes and pauses without guessing harvest ownership",async()=>{
 const s=await setup();s.r.failEditAt=s.r.edits+1;cycle(s.api);assert(s.q.pending);
 const old={...s.q,pending:{...s.q.pending}};delete old.pending.animate;delete old.pending.phase;delete old.upgrade;
 const id=[...s.r.props.keys()].find(k=>k.includes('machine_q_'));s.r.props.set(id,JSON.stringify(old));
 s.r.loot=()=>{throw Error('Recovery must not reroll loot');};const api=await s.reload();api.tick();
 assert.equal(api.get('quarry',at).cursor,0);assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);
 assert.equal(s.r.props.get(id),JSON.stringify(old));assert.match([...api.status.values()].join(' '),/Legacy quarry intent/);
 assert.equal(api.bits(api.get('quarry',at)),0);
});

test('Quarry controls persist an explicit pause so workers cannot undo it',async()=>{
 const s=await setup();s.r.formResponses.push({canceled:false,selection:0},{canceled:true});
 await s.api.menu(s.player,s.q);assert.equal(s.q.manualPaused,true);assert.equal(s.q.running,false);
 const api=await s.reload(),q=api.get('quarry',at);assert.equal(q.manualPaused,true);assert.equal(q.running,false);
 s.r.formResponses.push({canceled:false,selection:0},{canceled:true});await api.menu(s.player,q);
 assert.equal(q.manualPaused,false);assert.equal(q.running,true);
});

test('Quarry debit receipt preserves an identical player replacement during lift, repeated recovery and reload',async()=>{
 const s=await setup(),target=digPosition(frame,0);make(s.r,target,'minecraft:stone');
 s.r.tick=35;s.api.tick();assert.equal(s.r.dimension.getBlock(target).typeId,'minecraft:air');assert.equal(s.q.pending.phase,'harvested');
 make(s.r,target,'minecraft:stone');const edits=s.r.edits;
 s.api.recover(s.q);s.api.recover(s.q);assert.equal(s.r.edits,edits);assert.equal(s.r.dimension.getBlock(target).typeId,'minecraft:stone');
 const api=await s.reload(),q=api.get('quarry',at);api.recover(q);s.r.tick+=5;api.recover(q);api.recover(q);
 assert.equal(s.r.dimension.getBlock(target).typeId,'minecraft:stone');assert.equal(s.r.edits,edits);
 assert.equal(q.cursor,1);assert.equal(q.fuelCredit,31);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,1);
 assert.equal(inventory(s.r,s.outAt).getItem(0).typeId,'minecraft:cobblestone');assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);
 assert(!s.r.entities.some(e=>e.typeId==='minecraft:item'));
});

test('Quarry unresolved removal intent after restart never re-mines identical replacement or guesses a credit',async()=>{
 const s=await setup(),target=digPosition(frame,0);make(s.r,target,'minecraft:stone');
 const set=world.setDynamicProperty;let injected=false;
 world.setDynamicProperty=(id,value)=>{if(!injected&&value&&JSON.parse(value).pending?.phase==='harvested'){injected=true;throw Error('receipt save fault');}set(id,value);};
 try{s.r.tick=35;s.api.tick();}finally{world.setDynamicProperty=set;}
 assert(injected);assert.equal(s.q.pending.phase,'removing');make(s.r,target,'minecraft:stone');const edits=s.r.edits;
 const api=await s.reload(),q=api.get('quarry',at);
 for(let n=0;n<3;n++){s.r.tick+=40;api.tick();}
 assert.equal(q.pending.phase,'removing');assert.equal(s.r.edits,edits);assert.equal(s.r.dimension.getBlock(target).typeId,'minecraft:stone');
 assert.equal(q.cursor,0);assert.equal(q.fuelCredit,0);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,2);assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);
 assert.match([...api.status.values()].join(' '),/Uncertain quarry removal/);
});

test('Pump/quarry scheduled union: tick-resolution transport preserves five-tick quarry lift and speed-scaled strokes',async()=>{
 const s=await setup(),intervals=[];
 const scheduler=Object.create(system);scheduler.runInterval=(fn,period)=>intervals.push({fn,period});
 s.r.handlers={};s.r.extraIntervals=[];
 const api=installMachinery({world,system:scheduler,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();
 assert.deepEqual(intervals.map(i=>i.period),[1,1]);
 const update=intervals.at(-1).fn;
 const p={x:-4,y:64,z:0},source={x:-5,y:64,z:0},pipe={x:-3,y:64,z:0},output={x:-2,y:64,z:0};
 make(s.r,p,MACHINE.pump,{'living_villages:direction':'east'});make(s.r,source,'minecraft:chest');
 make(s.r,pipe,MACHINE.pipe,{'minecraft:block_face':'east'});make(s.r,output,'minecraft:chest');
 const pump=api.get('pump',p,true);api.put(pump,{running:true,direction:'east'},true);
 inventory(s.r,source).setItem(0,stack('minecraft:iron_ingot',3,'Parcel'));
 const pose=()=>s.r.dimension.getBlock(p).permutation.getAllStates()['living_villages:motion'];
 for(let tick=1;tick<=66;tick++) {
  s.r.tick=tick;update();
  if(tick<20){assert.equal(pump.packet,undefined);assert.equal(inventory(s.r,source).getItem(0).amount,3);}
  else if(tick<=65){assert.equal(pump.packet.units,tick-20-(tick>=35?Math.min(5,tick-34):0));assert.equal(inventory(s.r,source).getItem(0).amount,2);assert.equal(inventory(s.r,output).getItem(0),undefined);}
  else {assert.equal(pump.packet,null);assert.equal(inventory(s.r,output).getItem(0).amount,1);assert.equal(pose(),'pushing');}
  if(tick>=20&&tick<30)assert.equal(pose(),'extracting');
  if(tick>=30&&tick<=65)assert.equal(pose(),'waiting');
  const q=api.get('quarry',at);
  if(tick===35){assert.equal(q.pending.phase,'harvested');assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);}
  if(tick===40){assert.equal(q.cursor,1);assert.equal(q.pending,null);assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);api.put(q,{running:false});}
 }
});

test('Pump tiers: every loaded tick measures exact per-item speed on all six axes; waits never accrue distance',async()=>{
 const {PUMP_SPEEDS,pumpId}=await import('../packs/living_villages_bp/scripts/pump-tiers.js');
 for(const [i,speed] of PUMP_SPEEDS.entries())for(const direction of Object.keys(DIRECTIONS)) {
  const s=await pipeSetup(direction),item=stack('minecraft:gold_ingot',12,'Tier cargo'),out=inventory(s.r,s.target);
  // A 40-cell line leaves room to measure a full second at even the fastest tier.
  make(s.r,s.target,MACHINE.pipe,{'minecraft:block_face':direction});
  for(let cell=3;cell<40;cell++)make(s.r,add(s.p,s.vector,cell),MACHINE.pipe,{'minecraft:block_face':direction});
  const end=add(s.p,s.vector,40);make(s.r,end,'minecraft:chest');
  make(s.r,s.p,pumpId(i+1),{'living_villages:direction':direction});item.components={opaque:{owner:'same native item'}};inventory(s.r,s.source).setItem(0,item);
  s.api.tick();const carrier=world.getEntity(s.m.packet.carrier);assert.equal(s.m.packet.tier,i+1);assert.equal(inventory(s.r,s.source).getItem(0).amount,11);
  for(let tick=1;tick<=20;tick++) {
   s.r.tick=tick;s.api.tick();assert.equal(s.m.packet.units,tick*speed);assert.equal(carrier.inventory.getItem(1).amount,1);
   for(const axis of ['x','y','z'])assert(Math.abs(carrier.location[axis]-(s.p[axis]+.5+s.vector[axis]*tick*speed/20))<1e-9,`${direction} T${i+1} tick${tick} ${axis}`);
  }
  const before=s.m.packet.units;s.r.unloaded=new Set([posKey(s.pipe)]);
  for(let tick=21;tick<=40;tick++){s.r.tick=tick;s.api.tick();assert.equal(s.m.packet.units,before);}
  s.r.unloaded.clear();s.r.tick=1000;s.api.tick();assert.equal(s.m.packet.units,before+speed,'no offline catch-up');assert(!out.getItem(0));
 }
});

test('Pump tiers: fractional reload, controller tier replacement, destination merge and return conserve opaque items',async()=>{
 const {PUMP_SPEEDS,pumpId}=await import('../packs/living_villages_bp/scripts/pump-tiers.js');
 for(const [i,speed] of PUMP_SPEEDS.entries()) {
  const s=await pipeSetup(),source=inventory(s.r,s.source),out=inventory(s.r,s.target),item=stack('minecraft:gold_ingot',4,'Heirloom');item.components={opaque:{bytes:[4,8,15]}};item.lore=['Keep'];item.maxAmount=16;
  make(s.r,s.p,pumpId(i+1),{'living_villages:direction':'east'});source.setItem(0,item);out.setItem(7,Object.assign(item.clone(),{amount:15}));s.api.tick();s.r.tick=1;s.api.tick();
  const units=s.m.packet.units,id=s.m.packet.id,location={...world.getEntity(id).location};assert.equal(units,speed);
  // A different physical controller may resume retained custody, but cannot retime it.
  make(s.r,s.p,pumpId(i===7?1:8),{'living_villages:direction':'north'});
  s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();const m=api.get('pump',s.p);api.tick();assert.equal(m.packet.units,units);assert.deepEqual(world.getEntity(id).location,location);
  api.put(m,{running:false});s.r.formResponses.push({canceled:false,selection:5},{canceled:true});await api.menu(s.player,m);
  assert.equal(s.r.dimension.getBlock(s.p).typeId,pumpId(i===7?1:8),'arrow repair preserves the crafted tier');api.put(m,{running:true});s.r.tick=2;api.tick();assert.equal(m.packet.tier,i+1);assert.equal(m.packet.units,Math.min(40,units+speed));
  for(let tick=3;m.packet&&tick<100;tick++){s.r.tick=tick;api.tick();}
  assert.equal(m.packet,null);assert.equal(source.getItem(0).amount,3);assert.equal(out.getItem(7).amount,16);assert.deepEqual(out.getItem(7).components,item.components);assert(!out.getItem(0));
  // Next extraction adopts the installed controller, not the delivered packet's old tier.
  out.setItem(7,undefined);s.r.tick=100;api.tick();assert.equal(m.packet.tier,i===7?1:8);api.packets.cancel(m);
  for(let tick=101;m.packet&&tick<150;tick++){s.r.tick=tick;api.tick();}
  assert.equal(m.packet,null);assert.equal(m.running,false);assert.equal(source.getItem(0).amount,3);assert(!out.getItem(7));assert(!out.getItem(0));
 }
});

test('Pump tiers: legacy packets default to tier1 without changing arrow, item or fractional movement intents',async()=>{
 const s=await pipeSetup('down');inventory(s.r,s.source).setItem(0,stack('minecraft:diamond',2,'Legacy'));
 s.api.tick();const raw={...s.m.packet};delete raw.tier;delete raw.units;s.api.put(s.m,{packet:raw});
 s.r.tick=1;s.api.tick();assert.equal(s.m.packet.units,1);assert.equal(s.m.direction,'down');assert.equal(world.getEntity(raw.carrier).inventory.getItem(1).amount,1);
 const before=JSON.stringify(s.m);assert.throws(()=>s.api.put(s.m,{packet:{...s.m.packet,tier:9}}),/Invalid pump tier/);assert.equal(JSON.stringify(s.m),before);
 assert.throws(()=>s.api.put(s.m,{packet:{...s.m.packet,units:21}}),/Invalid native packet distance/);
});

test('Pump tiers: all 64 controllers receive one tick at their own speed',async()=>{
 const {pumpId,PUMP_SPEEDS}=await import('../packs/living_villages_bp/scripts/pump-tiers.js');
 const r=resetRuntime();r.player();const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await r.flush();
 const pumps=[];
 for(let i=0;i<64;i++) {
  const p={x:(i%8)*4-16,y:64,z:Math.floor(i/8)*4-16},source=add(p,DIRECTIONS.west),end=add(p,DIRECTIONS.east),tier=i%8+1;
  make(r,p,pumpId(tier),{'living_villages:direction':'east'});make(r,source,'minecraft:chest');make(r,end,'minecraft:chest');inventory(r,source).setItem(0,new ItemStack('minecraft:iron_ingot',1));
  const m=api.get('pump',p,true);api.put(m,{running:true,direction:'east'});pumps.push({m,p,tier});
 }
 api.tick();assert(pumps.every(({m})=>m.packet));
 for(let tick=1;tick<=10;tick++) {
  r.tick=tick;api.tick();for(const {m,p,tier} of pumps) {
   assert.equal(m.packet.units,Math.min(20,tick*PUMP_SPEEDS[tier-1]));
   const pose=r.dimension.getBlock(p).permutation.getAllStates()['living_villages:motion'];
   if(tick<Math.ceil(10/PUMP_SPEEDS[tier-1]))assert.equal(pose,'extracting');
  }
  // Stop before fast packets hand off; measured fairness is a tick-one requirement.
  if(tick===1)break;
 }
});


test('Pump tiers: committed collar strokes expire at the captured per-item speed',async()=>{
 const {pumpId,PUMP_SPEEDS}=await import('../packs/living_villages_bp/scripts/pump-tiers.js');
 for(const [i,speed] of PUMP_SPEEDS.entries()) {
  const s=await pipeSetup();make(s.r,s.p,pumpId(i+1),{'living_villages:direction':'east'});inventory(s.r,s.source).setItem(0,new ItemStack('minecraft:iron_ingot',1));s.api.tick();
  const duration=Math.ceil(10/speed),pose=()=>s.r.dimension.getBlock(s.p).permutation.getAllStates()['living_villages:motion'];assert.equal(pose(),'extracting');
  for(let tick=1;tick<=duration;tick++){s.r.tick=tick;s.api.tick();assert.equal(pose(),tick<duration?'extracting':'waiting');}
  for(let tick=duration+1;s.m.packet&&tick<60;tick++){s.r.tick=tick;s.api.tick();}
  assert.equal(s.m.packet,null);const deliveredAt=s.r.tick;assert.equal(pose(),'pushing');s.api.put(s.m,{running:false});
  for(let tick=1;tick<=duration;tick++){s.r.tick=deliveredAt+tick;s.api.tick();assert.equal(pose(),tick<duration?'pushing':'idle');}
  assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
 }
});

test('Pump tiers: fractional movement write failures recover the same intent once after reload',async()=>{
 const {pumpId}=await import('../packs/living_villages_bp/scripts/pump-tiers.js');
 for(const after of [false,true]) {
  const s=await pipeSetup();make(s.r,s.p,pumpId(8),{'living_villages:direction':'east'});inventory(s.r,s.source).setItem(0,stack('minecraft:gold_ingot',3,'Exact'));
  s.api.tick();const id=s.m.packet.id,set=world.setDynamicProperty;let failed=false;
  world.setDynamicProperty=(key,value)=>{const p=typeof value==='string'?JSON.parse(value)?.packet:undefined;if(!failed&&p?.phase==='transit'&&p.units===15){failed=true;if(after)set(key,value);throw Error('fractional write uncertainty');}set(key,value);};
  try{s.r.tick=1;s.api.tick();}finally{world.setDynamicProperty=set;}
  const location={...world.getEntity(id).location};s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();const m=api.get('pump',s.p);
  assert.equal(m.packet.id,id);assert.equal(m.packet.phase,after?'transit':'moving');api.packets.recover(m);
  assert.equal(m.packet.units,after?30:15); // Committed transit may take its next explicit tick; pending intent resolves once.
  if(!after)assert.deepEqual(world.getEntity(id).location,location);
  for(let tick=2;m.packet&&tick<20;tick++){s.r.tick=tick;api.tick();}
  assert.equal(m.packet,null);assert.equal(inventory(s.r,s.source).getItem(0).amount,2);assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
 }
});

test('Pump tiers: authored illustrated guide lists all exact recipes and honest timing/recovery instructions',async()=>{
 const {pumpTierGuide}=await import('../guidebook/pump-tiers.mjs');const html=pumpTierGuide();
 for(let tier=1;tier<=8;tier++)assert(html.includes('data-recipe="living_villages:item_pump'+(tier===1?'':'_tier'+tier)+'"'));
 assert(html.includes('4 tier 7 pumps'));assert(html.includes('individual item'));assert(html.includes('20 ticks per second'));assert(html.includes('captured'));assert(html.includes('<svg'));assert(!html.includes('future work'));
});


test('Pump tick scheduling preserves round-robin admission for more than four quarries',async()=>{
 const r=resetRuntime();r.player();const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await r.flush();
 for(let i=0;i<5;i++){const p={x:i*4,y:64,z:0};make(r,p,MACHINE.quarry);api.put(api.get('quarry',p,true),{running:true});}
 r.tick=5;api.tick(true,true);assert.equal(api.status.size,4);
 for(let tick=6;tick<10;tick++){r.tick=tick;api.tick(true,false);assert.equal(api.status.size,4);}
 r.tick=10;api.tick(true,true);assert.equal(api.status.size,5);assert(api.status.has('living_villages:machine_q_16_64_0'));
});
