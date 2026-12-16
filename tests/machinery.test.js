import test from "node:test";
import assert from "node:assert/strict";
import {MACHINE,DIRECTIONS,FUELS,LIMITS,add,posKey,framePositions,detectFrame,digPosition,volume,pipeRoutes,depositPlan,validateMachine,pipeAxis,PIPE_AXES} from "../packs/living_villages_bp/scripts/machinery.js";
import {installMachinery} from "../packs/living_villages_bp/scripts/machinery-runtime.js";
import {resetRuntime,world,system,BlockPermutation,ItemStack,ActionFormData,permutation,stack} from "./fixtures.mjs";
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
  const {r,q,api,fuelAt,outAt}=await setup();const target=digPosition(frame,0);api.tick();
  assert.equal(r.dimension.getBlock(target).typeId,"minecraft:air");assert.equal(q.cursor,1);assert.equal(q.fuelCredit,31);assert.equal(inventory(r,fuelAt).getItem(0).amount,1);assert.equal(inventory(r,outAt).getItem(0).typeId,"minecraft:dirt");
  make(r,digPosition(frame,1),"minecraft:air");api.tick();assert.equal(q.cursor,2);assert.equal(q.fuelCredit,31);
  assert.equal(r.dimension.getBlock(at).typeId,MACHINE.quarry);assert(framePositions(frame).filter(p=>posKey(p)!==posKey(at)).every(p=>r.dimension.getBlock(p).typeId===MACHINE.frame));
});
test("Quarry: full output never spends fuel, removes blocks or advances progress; draining resumes automatically",async()=>{
  const {r,q,api,fuelAt,outAt}=await setup(),out=inventory(r,outAt);
  for(let i=0;i<out.size;i++)out.setItem(i,new ItemStack("minecraft:cobblestone",64));
  api.tick();assert.equal(q.cursor,0);assert.equal(q.fuelCredit,0);assert.equal(inventory(r,fuelAt).getItem(0).amount,2);assert.equal(r.dimension.getBlock(digPosition(frame,0)).typeId,"minecraft:grass_block");assert.match(api.status.values().next().value,/full/);
  out.setItem(3,undefined);api.tick();assert.equal(q.cursor,1);assert.equal(out.getItem(3).typeId,"minecraft:dirt");
});
test("Quarry: partial stack capacity and unusual items elsewhere in storage remain intact",async()=>{
  const {r,q,api,outAt}=await setup(),out=inventory(r,outAt),named=stack("minecraft:diamond_sword",1,"Keepsake");named.lore=["Family sword"];named.enchantments=["unbreaking"];
  out.setItem(0,named);out.setItem(1,new ItemStack("minecraft:dirt",63));for(let i=2;i<out.size;i++)out.setItem(i,new ItemStack("minecraft:cobblestone",64));
  api.tick();assert.equal(q.cursor,1);assert.equal(out.getItem(1).amount,64);assert.equal(out.getItem(0).nameTag,"Keepsake");assert.deepEqual(out.getItem(0).enchantments,["unbreaking"]);
});
test("Quarry fuels: every supported fuel yields its declared block credit; named fuel stays protected",async()=>{
  for(const [fuel,units] of Object.entries(FUELS)) {
    const {q,api}=await setup({fuel,count:1});api.tick();assert.equal(q.fuelCredit,units-1,fuel);assert.equal(q.cursor,1);
  }
  const {r,q,api,fuelAt}=await setup();inventory(r,fuelAt).setItem(0,stack("minecraft:coal",1,"Display coal"));api.tick();assert.equal(q.cursor,0);assert.equal(inventory(r,fuelAt).getItem(0).nameTag,"Display coal");
});
test("Quarry: unloaded frame, target, storage and absent players pause without spending; returning resumes",async()=>{
  for(const which of ["frame","target","fuel","output","player"]) {
    const s=await setup(),p=which==="frame" ? {x:3,y:64,z:3} : which==="target" ? digPosition(frame,0) : which==="fuel" ? s.fuelAt : s.outAt;
    if(which==="player")s.player.location={x:1000,y:64,z:0};else s.r.unloaded=new Set([posKey(p)]);
    s.api.tick();assert.equal(s.q.cursor,0,which);assert.equal(s.q.fuelCredit,0);
    s.r.unloaded=new Set();s.player.location={...at};s.api.tick();assert.equal(s.q.cursor,1,which);
  }
});
test("Quarry: liquids, containers, bedrock, protected tags and village volumes are left in place",async()=>{
  for(const type of ["minecraft:water","minecraft:lava","minecraft:chest","minecraft:bedrock","minecraft:oak_planks"]) {
    const {r,q,api}=await setup(),p=digPosition(frame,0);make(r,p,type);api.tick();assert.equal(q.cursor,0);assert.equal(r.dimension.getBlock(p).typeId,type);
  }
  const s=await setup();s.r.blockTags=new Map([["minecraft:grass_block",["living_villages:quarry_protected"]]]);s.api.tick();assert.equal(s.q.cursor,0);
  const v={completed:[{id:"cottage",variant:"legacy",origin:{x:1,y:63,z:1}}]};const t=await setup({villages:[v]});t.api.tick();assert.equal(t.q.cursor,0);
});
test("Quarry: broken frames pause and repaired frames resume; depth completes and stops at the configured volume",async()=>{
  const {r,q,api}=await setup({count:64});make(r,{x:3,y:64,z:3},"minecraft:air");api.tick();assert.equal(q.cursor,0);
  make(r,{x:3,y:64,z:3},MACHINE.frame);for(let i=0;i<volume(frame,16)+1;i++)api.tick();assert.equal(q.cursor,64);assert.equal(q.running,false);assert.equal(r.dimension.getBlock({x:1,y:47,z:1}).typeId,"minecraft:dirt");
});
test("Quarry journal: intent-save failure edits nothing; partial writes recover once through reload",async()=>{
  for(const failure of ["intent","block","output","final"]) {
    const s=await setup(),set=world.setDynamicProperty;let saves=0;
    if(failure==="intent" || failure==="final")world.setDynamicProperty=(id,value)=>{if(id.startsWith("living_villages:machine_") && ++saves===(failure==="intent" ? 1 : 2))throw new Error("Injected operation save failure");set(id,value);};
    if(failure==="block")s.r.failEditAt=s.r.edits+1;
    if(failure==="output")s.r.failContainerAt=s.r.containerWrites+2;
    try{s.api.tick();}finally{world.setDynamicProperty=set;}
    if(failure==="intent"){assert.equal(s.q.pending,null);assert.equal(s.r.dimension.getBlock(digPosition(frame,0)).typeId,"minecraft:grass_block");assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,2);}
    else assert(s.q.pending,failure);
    const api=await s.reload();api.tick();const q=api.get("quarry",at);assert.equal(q.cursor,1,failure);assert.equal(q.pending,null);assert.equal(q.fuelCredit,31);assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,1);
  }
});
test("Quarry recovery: unloads wait, conflicting inventory/terrain is preserved and pending chests block pumps",async()=>{
  const s=await setup();s.r.failEditAt=s.r.edits+1;s.api.tick();assert(s.q.pending);
  s.r.unloaded=new Set([posKey({x:3,y:64,z:3})]);s.api.tick();assert(s.q.pending);assert.equal(s.q.cursor,0);
  s.r.unloaded=new Set([posKey(s.outAt)]);s.api.tick();assert(s.q.pending);assert.equal(s.q.cursor,0);
  s.r.unloaded.clear();inventory(s.r,s.outAt).setItem(0,stack("minecraft:diamond",3));s.api.tick();assert.equal(inventory(s.r,s.outAt).getItem(0).amount,3);assert.equal(s.q.cursor,0);
  inventory(s.r,s.outAt).setItem(0,undefined);make(s.r,digPosition(frame,0),"minecraft:glass");s.api.tick();assert.equal(s.r.dimension.getBlock(digPosition(frame,0)).typeId,"minecraft:glass");assert(s.q.pending);
  make(s.r,digPosition(frame,0),"minecraft:grass_block");s.api.tick();assert.equal(s.q.cursor,1);
});
test("Quarry saves: corruption fails closed without touching saved records or terrain",async()=>{
  const s=await setup(),id=[...s.r.props.keys()].find(k=>k.startsWith("living_villages:machine_"));s.r.props.set(id,"broken json");const warn=console.error;console.error=()=>{};
  let api;try{api=await s.reload();}finally{console.error=warn;}
  assert(api.isHalted());const edits=s.r.edits;api.tick();assert.equal(s.r.edits,edits);assert.equal(s.r.props.get(id),"broken json");
});
async function pipeSetup(direction="east") {
  const r=resetRuntime(),player=r.player(),p={...at},vector=DIRECTIONS[direction],source=add(p,vector,-1),pipe=add(p,vector),target=add(p,vector,2);
  make(r,p,MACHINE.pump,{"living_villages:direction":direction});make(r,source,"minecraft:chest");make(r,pipe,MACHINE.pipe,{"minecraft:block_face":direction});make(r,target,"minecraft:barrel");
  const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await r.flush();const m=api.get("pump",p,true);api.put(m,{direction,running:true},true);return {r,player,api,m,p,vector,source,pipe,target};
}
test("Pumps: all six directions transfer native named, enchanted and lore-bearing items without reversing",async()=>{
  for(const direction of Object.keys(DIRECTIONS)) {
    const s=await pipeSetup(direction),item=stack("minecraft:diamond_sword",1,"Family blade");item.lore=["Keep safe"];item.enchantments=["mending"];
    inventory(s.r,s.source).setItem(0,item);s.api.tick();assert.equal(inventory(s.r,s.source).getItem(0),undefined,direction);const moved=inventory(s.r,s.target).getItem(0);assert.equal(moved.nameTag,item.nameTag);assert.deepEqual(moved.lore,item.lore);assert.deepEqual(moved.enchantments,item.enchantments);
    s.api.tick();assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
  }
});
test("Pumps: full destinations, broken pipes, unloads and native transfer failures leave items in the source",async()=>{
  for(const failure of ["full","pipe","unloaded","transfer"]) {
    const s=await pipeSetup();inventory(s.r,s.source).setItem(0,new ItemStack("minecraft:iron_ingot",12));const out=inventory(s.r,s.target);
    if(failure==="full")for(let i=0;i<out.size;i++)out.setItem(i,new ItemStack("minecraft:cobblestone",64));
    if(failure==="pipe")make(s.r,s.pipe,"minecraft:air");if(failure==="unloaded")s.r.unloaded=new Set([posKey(s.target)]);if(failure==="transfer")s.r.failTransfer=true;
    s.api.tick();assert.equal(inventory(s.r,s.source).getItem(0).amount,12,failure);
    s.r.failTransfer=false;s.r.unloaded=new Set();make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"east"});if(failure==="full")out.setItem(0,undefined);s.api.tick();assert.equal(inventory(s.r,s.source).getItem(0),undefined,failure);
  }
});
test("Straight pipes: side contacts and old loops never bypass a full end store; bounds reject 129 segments",async()=>{
  const s=await pipeSetup(),full=inventory(s.r,s.target);for(let i=0;i<full.size;i++)full.setItem(i,new ItemStack("minecraft:dirt",64));
  const branch=add(s.pipe,DIRECTIONS.south);make(s.r,branch,MACHINE.pipe,{"minecraft:block_face":"south"});const next=add(branch,DIRECTIONS.south);make(s.r,next,"minecraft:chest");
  inventory(s.r,s.source).setItem(0,new ItemStack("minecraft:gold_ingot",3));
  for(const p of [{x:2,y:64,z:1},{x:3,y:64,z:1}])make(s.r,p,MACHINE.pipe,{"minecraft:block_face":"east"});
  s.api.tick();assert.equal(inventory(s.r,s.source).getItem(0).amount,3);assert.equal(inventory(s.r,next).getItem(0),undefined);
  const visited=[];const route=pipeRoutes(p=>{visited.push(posKey(p));return s.r.dimension.getBlock(p);},s.p,"east");
  assert.equal(route.pipes.length,1);assert.deepEqual(visited,[posKey(s.pipe),posKey(s.target)]);
  // Unloaded side branches are not ports and cannot affect this complete line.
  s.r.unloaded=new Set([posKey(branch)]);full.setItem(0,undefined);s.api.tick();assert.equal(inventory(s.r,s.source).getItem(0),undefined);
  s.r.unloaded.clear();for(let x=1;x<=129;x++)make(s.r,{x,y:64,z:0},MACHINE.pipe,{"minecraft:block_face":"east"});
  assert.throws(()=>pipeRoutes(p=>s.r.dimension.getBlock(p),s.p,"east"),/128/);
  make(s.r,{x:129,y:64,z:0},"minecraft:barrel");assert.equal(pipeRoutes(p=>s.r.dimension.getBlock(p),s.p,"east").pipes.length,128);
});
test("Straight pipes: each axis rejects side entry and non-port inventories, retaining native items",async()=>{
  for(const direction of Object.keys(DIRECTIONS)) {
    const s=await pipeSetup(direction),item=stack("minecraft:diamond_sword",1,"Do not reroute");item.lore=["Custody remains native"];item.enchantments=["mending"];
    inventory(s.r,s.source).setItem(0,item);
    const axis=pipeAxis(s.r.dimension.getBlock(s.pipe)),wrong=Object.keys(PIPE_AXES).find(a=>a!==axis);
    make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":PIPE_AXES[wrong][0]});s.api.tick();
    assert.equal(inventory(s.r,s.source).getItem(0).nameTag,item.nameTag);assert.equal(inventory(s.r,s.target).getItem(0),undefined);
    assert.match(s.api.status.get([...s.api.records.keys()][0]),/misaligned/);
    make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":direction});make(s.r,s.target,"minecraft:air");
    const side=Object.values(DIRECTIONS).find(v=>!v[axis]),sideStore=add(s.pipe,side);make(s.r,sideStore,"minecraft:barrel");s.api.tick();
    assert.equal(inventory(s.r,sideStore).getItem(0),undefined);assert.deepEqual(inventory(s.r,s.source).getItem(0).lore,item.lore);
  }
});
test("Straight pipes: legacy defaults pause safely, empty-hand repair survives reload with the original pump save",async()=>{
  const s=await pipeSetup(),item=stack("minecraft:diamond_sword",1,"Saved blade");item.enchantments=["mending"];item.lore=["Legacy source inventory"];
  inventory(s.r,s.source).setItem(0,item);make(s.r,s.pipe,MACHINE.pipe);assert.equal(pipeAxis(s.r.dimension.getBlock(s.pipe)),"y");
  s.api.tick();assert.equal(inventory(s.r,s.source).getItem(0).nameTag,item.nameTag);
  s.player.isSneaking=true;const event={player:s.player,block:s.r.dimension.getBlock(s.pipe),isFirstEvent:true};s.r.blockInteract(event);await s.r.flush();assert(event.cancel);
  assert.equal(pipeAxis(s.r.dimension.getBlock(s.pipe)),"x");
  s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();api.tick();
  assert.equal(inventory(s.r,s.source).getItem(0),undefined);const moved=inventory(s.r,s.target).getItem(0);assert.equal(moved.nameTag,item.nameTag);assert.deepEqual(moved.lore,item.lore);assert.deepEqual(moved.enchantments,item.enchantments);
  assert.equal(api.get("pump",s.p).schema,1);assert.equal(api.get("pump",s.p).direction,"east");api.tick();assert.equal(inventory(s.r,s.target).getItem(0).amount,1);
});
test("Straight pipes: orientation changes between partial transfers and reload never reroute remaining custody",async()=>{
  const s=await pipeSetup(),item=new ItemStack("minecraft:gold_ingot",8),target=inventory(s.r,s.target);
  inventory(s.r,s.source).setItem(0,item);for(let i=0;i<target.size;i++)target.setItem(i,new ItemStack("minecraft:dirt",64));
  const partial=item.clone();partial.amount=63;target.setItem(0,partial);s.api.tick();
  assert.equal(inventory(s.r,s.source).getItem(0).amount,7);assert.equal(target.getItem(0).amount,64);
  make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"south"});target.setItem(1,undefined);s.api.tick();
  assert.equal(inventory(s.r,s.source).getItem(0).amount,7);assert.equal(target.getItem(1),undefined);
  s.r.handlers={};s.r.extraIntervals=[];const api=installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>[]});await s.r.flush();api.tick();
  assert.equal(inventory(s.r,s.source).getItem(0).amount,7);
  make(s.r,s.pipe,MACHINE.pipe,{"minecraft:block_face":"east"});api.tick();api.tick();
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
  const set=world.setDynamicProperty;let writes=0;world.setDynamicProperty=(id,value)=>{if(id.startsWith("living_villages:machine_q") && ++writes===2)throw new Error("Injected final save failure");set(id,value);};
  try{s.api.tick();}finally{world.setDynamicProperty=set;}
  assert(s.q.pending);assert.equal(inventory(s.r,s.outAt).getItem(0).amount,1);assert.equal(inventory(s.r,target).getItem(0),undefined);
  s.api.tick();assert.equal(s.q.pending,null);assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);assert.equal(inventory(s.r,target).getItem(0).amount,1);assert.equal(s.q.cursor,1);
});
test("Pump aliases: a second half of the source double chest is never an output destination",async()=>{
  const s=await pipeSetup(),source=inventory(s.r,s.source);source.size=54;source.setItem(0,new ItemStack("minecraft:iron_ingot",20));
  const half={x:-1,y:64,z:1};make(s.r,half,"minecraft:chest");s.r.inventories.set(posKey(half),source);
  for(const p of [{x:1,y:64,z:1},{x:0,y:64,z:1}])make(s.r,p,MACHINE.pipe);
  const target=inventory(s.r,s.target);for(let i=0;i<target.size;i++)target.setItem(i,new ItemStack("minecraft:dirt",64));
  s.api.tick();assert.equal(source.getItem(0).amount,20);
});
test("Quarry protection: metadata-bearing loot stays unmined and doTileDrops is respected",async()=>{
  const s=await setup();s.r.loot=()=>[stack("minecraft:diamond",1,"Special ore")];s.api.tick();assert.equal(s.q.cursor,0);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,2);
  const drops=world.gameRules.doTileDrops;world.gameRules.doTileDrops=false;
  try{s.api.tick();assert.equal(s.q.cursor,1);assert.equal(inventory(s.r,s.outAt).getItem(0),undefined);}finally{world.gameRules.doTileDrops=drops;}
});
test("Machinery controls: stale forms and chest links cannot overwrite another player's configuration",async()=>{
  const s=await setup();s.api.put(s.q,{running:false},true);let respond;
  s.r.formResponses.push(new Promise(resolve=>{respond=resolve;}));const form=s.api.menu(s.player,s.q);await s.r.flush();
  s.api.put(s.q,{depth:8},true);respond({canceled:false,selection:0});await form;assert.equal(s.q.running,false);assert.equal(s.q.depth,8);assert(s.r.messages.some(m=>m.includes("Another player")));
  s.r.formResponses.push({canceled:false,selection:2});await s.api.menu(s.player,s.q);s.api.put(s.q,{depth:16},true);
  const event={block:s.r.dimension.getBlock({x:0,y:64,z:-1}),player:s.player,isFirstEvent:true};s.r.blockInteract(event);await s.r.flush();assert(event.cancel);assert.deepEqual(s.q.fuel,s.fuelAt);assert(s.r.messages.some(m=>m.includes("expired")));
});
test("Machinery lifecycle: breaking a controller retires it; pending operations prevent dismantling",async()=>{
  const s=await setup();s.r.failEditAt=s.r.edits+1;s.api.tick();assert(s.q.pending);
  const event={block:s.r.dimension.getBlock(at),player:s.player};s.r.treeBefore(event);assert(event.cancel);
  s.api.tick();assert.equal(s.q.pending,null);make(s.r,at,"minecraft:air");s.r.treeAfter({block:s.r.dimension.getBlock(at),dimension:s.r.dimension,player:s.player});assert.equal(s.api.records.size,0);
});
test("Machinery limits and malformed journals fail closed without discarding existing progress",async()=>{
  const s=await setup();assert.throws(()=>s.api.put(s.q,{depth:0}));assert.equal(s.q.depth,16);
  assert.throws(()=>s.api.put(s.q,{fuelCredit:10000}));assert.throws(()=>s.api.put(s.q,{pending:{at:digPosition(frame,0)}}));
  const otherAt={x:1,y:64,z:1};for(const p of framePositions({minX:1,maxX:4,minZ:1,maxZ:4,y:64}))make(s.r,p,MACHINE.frame);make(s.r,otherAt,MACHINE.quarry);const other=s.api.get("quarry",otherAt,true);assert.throws(()=>s.api.detect(other),/reserves/);
});
test("Machinery lifecycle: unloaded controllers stay registered; loaded destroyed machines free their slots",async()=>{
  const s=await setup();s.api.put(s.q,{running:false},true);s.r.unloaded=new Set([posKey(at)]);s.api.tick();assert.equal(s.api.records.size,1);
  s.r.unloaded.clear();make(s.r,at,"minecraft:air");s.api.tick();assert.equal(s.api.records.size,0);assert.equal(inventory(s.r,s.fuelAt).getItem(0).amount,2);
});
