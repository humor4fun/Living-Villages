import test from "node:test";
import fs from "node:fs";
import {createStumpStore,STUMP_BLOCKS} from "../packs/living_villages_bp/scripts/stumps.js";
import assert from "node:assert/strict";
import {resetRuntime,world,system,ItemStack,permutation,BlockPermutation} from "./fixtures.mjs";
import {installTreeFelling} from "../packs/living_villages_bp/scripts/tree-runtime.js";

function addTree(r,species="oak",x=100) {
  for(let y=64;y<=68;y++)r.blocks.set(`${x},${y},0`,permutation(`minecraft:${species}_log`,{pillar_axis:"y"}));
  for(let dx=-2;dx<=2;dx++)for(let z=-2;z<=2;z++)for(let y=67;y<=70;y++)if(!r.blocks.has(`${x+dx},${y},${z}`))r.blocks.set(`${x+dx},${y},${z}`,permutation(`minecraft:${species}_leaves`,{persistent_bit:false,update_bit:false}));
}
async function setup() {
  const r=resetRuntime();r.loot=p=>p.typeId.endsWith("_log") ? [new ItemStack(p.typeId,1)] : p.typeId.endsWith("_leaves") ? [new ItemStack("minecraft:oak_sapling",1),new ItemStack("minecraft:stick",1),new ItemStack("minecraft:apple",1)] : [];
  const player=r.player();player.location={x:100,y:64,z:1};
  installTreeFelling({world,system,ItemStack,BlockPermutation,getVillages:()=>[]});await r.flush();r.finishJobs();addTree(r);
  return {r,player};
}
async function start(r,player,location={x:100,y:64,z:0},item=new ItemStack("minecraft:iron_axe")) {
  player.inventory.setItem(player.selectedSlotIndex,item ?? undefined);
  const block=r.dimension.getBlock(location);
  r.treeStart({player,block,dimension:r.dimension,heldItemStack:item});r.finishJobs();await r.flush();
  return {block,player,dimension:r.dimension,itemStack:item};
}
async function finish(r,event) {
  await r.drain();
}
test("Runtime: third complete chop fells the tree and drops leaves, logs and native extras once",async()=>{
  const {r,player}=await setup(),event=await start(r,player);
  r.tick=8;r.treeBefore(event);assert(event.cancel);
  r.tick=16;event.cancel=false;r.treeBefore(event);assert(event.cancel);
  r.tick=24;event.cancel=false;r.treeBefore(event);assert(event.cancel);
  await finish(r,event);
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="living_villages:oak_stump").length,1);
  assert(![...r.blocks.values()].some(b=>b.typeId==="minecraft:oak_leaves"));
  const items=r.entities.filter(e=>e.isValid && e.typeId==="minecraft:item");
  const total=type=>items.filter(e=>e.itemStack.typeId===type).reduce((n,e)=>n+e.itemStack.amount,0);
  assert.equal(total("minecraft:oak_log"),4,"The base is retained as a stump, so four logs drop");
  assert(total("minecraft:oak_leaves")>0);assert(total("minecraft:oak_sapling")>0);
  assert(total("minecraft:stick")>0);assert(total("minecraft:apple")>0);
  assert(items.every(e=>e.location.y===64.5));assert.deepEqual(JSON.parse(r.props.get("living_villages:tree_jobs")),[]);
});
test("Runtime: stopping a chop resets the three-cycle progress",async()=>{
  const {r,player}=await setup();let event=await start(r,player);
  r.tick=8;r.treeBefore(event);
  r.treeCancel({player,block:event.block,breakProgress:0.4});
  event=await start(r,player);r.tick=16;r.treeBefore(event);assert(event.cancel);
  r.tick=24;event.cancel=false;r.treeBefore(event);assert(event.cancel);
});
test("Runtime: switching tools or target logs resets progress",async()=>{
  const {r,player}=await setup();let event=await start(r,player);
  r.tick=8;r.treeBefore(event);
  event=await start(r,player,{x:100,y:65,z:0},new ItemStack("minecraft:diamond_axe"));
  r.tick=16;r.treeBefore(event);assert(event.cancel);
  r.tick=24;event.cancel=false;r.treeBefore(event);assert(event.cancel);
});
test("Runtime: two players cannot fell and duplicate the same tree",async()=>{
  const {r,player}=await setup(),other=r.player("child");
  const a=await start(r,player),b=await start(r,other,{x:100,y:65,z:0});
  for(const tick of [8,16]) {r.tick=tick;r.treeBefore(a);r.treeBefore(b);}
  r.tick=24;a.cancel=false;b.cancel=false;r.treeBefore(a);r.treeBefore(b);
  assert(a.cancel);assert(b.cancel);
  await finish(r,a);
  assert.equal(r.entities.filter(e=>e.isValid && e.itemStack?.typeId==="minecraft:oak_log").reduce((n,e)=>n+e.itemStack.amount,0),4);
});
test("Runtime: player-placed logs remain ordinary single-block mining",async()=>{
  const {r,player}=await setup(),block=r.dimension.getBlock({x:100,y:64,z:0});
  r.treePlace({player,block,dimension:r.dimension});
  const event=await start(r,player);r.tick=8;r.treeBefore(event);assert(!event.cancel);
  assert([...r.props.keys()].some(key=>key.startsWith("living_villages:placed_")));
});
test("Runtime: a failed item spawn restores the current batch and can retry without duplicate loot",async()=>{
  const {r,player}=await setup(),event=await start(r,player);
  for(const tick of [8,16,24]) {r.tick=tick;event.cancel=false;r.treeBefore(event);}
  r.failSpawnAt=1;await finish(r,event);
  assert.equal(r.entities.filter(e=>e.isValid).length,0);
  assert(JSON.parse(r.props.get("living_villages:tree_jobs")).length===1);
  r.failSpawnAt=-1;r.scan();for(const poll of r.extraIntervals)poll();await r.drain();
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="living_villages:oak_stump").length,1);
  assert(![...r.blocks.values()].some(b=>b.typeId==="minecraft:oak_leaves"));
  assert.equal(r.entities.filter(e=>e.isValid && e.itemStack?.typeId==="minecraft:oak_log").reduce((n,e)=>n+e.itemStack.amount,0),4);
});
test("Runtime: interrupted harvests resume from their saved batch without duplicating drops",async()=>{
  const {r,player}=await setup(),event=await start(r,player);
  const leafCount=[...r.blocks.values()].filter(b=>b.typeId==="minecraft:oak_leaves").length;
  for(const tick of [8,16,24]) {r.tick=tick;event.cancel=false;r.treeBefore(event);}
  await r.flush();
  const job=r.jobs.shift();assert(!job.next().done);
  assert(r.entities.some(e=>e.typeId==="minecraft:item"));
  r.jobs=[];r.timers=[];r.deferred=[];r.scan=null;r.extraIntervals=[];
  installTreeFelling({world,system,ItemStack,BlockPermutation,getVillages:()=>[]});await r.flush();await r.drain();
  const total=type=>r.entities.filter(e=>e.isValid && e.itemStack?.typeId===type).reduce((n,e)=>n+e.itemStack.amount,0);
  assert.equal(total("minecraft:oak_leaves"),leafCount);
  assert.equal(total("minecraft:oak_sapling"),leafCount);assert.equal(total("minecraft:oak_log"),4);
  assert.deepEqual(JSON.parse(r.props.get("living_villages:tree_jobs")),[]);
});
test("Runtime: newly placed timber inside a reserved harvest is preserved",async()=>{
  const {r,player}=await setup(),event=await start(r,player);
  for(const tick of [8,16,24]) {r.tick=tick;event.cancel=false;r.treeBefore(event);}
  await r.flush();
  const location={x:100,y:66,z:0},block=r.dimension.getBlock(location);
  r.treePlace({player,block,dimension:r.dimension});await r.drain();
  assert.equal(block.typeId,"minecraft:oak_log");
});
test("Runtime: a placed-timber protection record survives reload",async()=>{
  const {r,player}=await setup();
  const block=r.dimension.getBlock({x:100,y:64,z:0});r.treePlace({player,block,dimension:r.dimension});
  r.scan=null;r.extraIntervals=[];installTreeFelling({world,system,ItemStack,BlockPermutation,getVillages:()=>[]});await r.flush();
  const event=await start(r,player);r.tick=8;r.treeBefore(event);assert(!event.cancel);
});
test("Runtime: the world tile-drop rule is respected",async()=>{
  const {r,player}=await setup(),event=await start(r,player);
  world.gameRules.doTileDrops=false;
  try {
    for(const tick of [8,16,24]) {r.tick=tick;event.cancel=false;r.treeBefore(event);}
    await finish(r,event);
    assert.equal(r.entities.filter(e=>e.isValid).length,0);
  } finally {world.gameRules.doTileDrops=true;}
});
test("Runtime: bare-hand tree chopping requires three normal hand-mining intervals",async()=>{
  const {r,player}=await setup(),event=await start(r,player,undefined,null);
  r.tick=60;r.treeBefore(event);assert(event.cancel);
  r.tick=120;event.cancel=false;r.treeBefore(event);assert(event.cancel);
  r.tick=180;event.cancel=false;r.treeBefore(event);assert(event.cancel);
  await finish(r,event);
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="living_villages:oak_stump").length,1);
});
test("Runtime: Creative mining remains a normal single-block operation",async()=>{
  const {r,player}=await setup();player.getGameMode=()=>"Creative";
  const event=await start(r,player);r.tick=1;r.treeBefore(event);assert(!event.cancel);
  assert.equal(r.props.get("living_villages:tree_jobs"),undefined);
});

async function nativeStumpBreak(r,event) {
  const type=event.block.typeId;assert(STUMP_BLOCKS.has(type));
  r.treeBefore(event);assert(!event.cancel,"The custom stump uses one native mining cycle");
  const wood=STUMP_BLOCKS.get(type),loot=JSON.parse(fs.readFileSync(new URL("../packs/living_villages_bp/loot_tables/blocks/"+wood+"_stump.json",import.meta.url),"utf8"));
  const entry=loot.pools[0].entries[0],item=event.player.inventory.getItem(0),durability=item?.getComponent("minecraft:durability");
  event.block.setType("minecraft:air");
  if(world.gameRules.doTileDrops!==false)r.dimension.spawnItem(new ItemStack(entry.name,entry.functions[0].count),event.block.location);
  if(durability && durability.getDamageChance()===100){durability.damage++;event.player.inventory.setItem(0,item);}
  r.treeAfter(event);await r.drain();
}

const dropped=(r,type)=>r.entities.filter(e=>e.isValid && e.itemStack?.typeId===type).reduce((n,e)=>n+e.itemStack.amount,0);
async function fell(r,event) {
  const from=r.tick;
  for(const delta of [8,16,24]) {r.tick=from+delta;event.cancel=false;r.treeBefore(event);assert(event.cancel);}
  await r.drain();
}
for(const species of ["oak","birch","spruce","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"]) {
  test(`Stumps: ${species} leaves a custom stump after an upper cut, then natively pays two matching planks`,async()=>{
    const {r,player}=await setup();r.blocks.clear();addTree(r,species);
    await fell(r,await start(r,player,{x:100,y:67,z:0}));
    assert.equal(r.dimension.getBlock({x:100,y:64,z:0}).typeId,`living_villages:${species}_stump`);
    assert.equal(dropped(r,`minecraft:${species}_log`),4);
    const stump=await start(r,player);r.tick+=8;await nativeStumpBreak(r,stump);
    assert.equal(stump.block.typeId,"minecraft:air");
    assert.equal(dropped(r,`minecraft:${species}_planks`),2);
    assert.equal(dropped(r,`minecraft:${species}_log`),4);
    assert(![...r.props.keys()].some(k=>k.startsWith("living_villages:stumps_") && r.props.get(k)!==undefined));
  });
}
test("Stumps: a two-by-two tree keeps four individually harvestable base logs",async()=>{
  const {r,player}=await setup();r.blocks.clear();addTree(r,"dark_oak");
  for(const x of [100,101])for(const z of [0,1])for(let y=64;y<=68;y++)r.blocks.set(`${x},${y},${z}`,permutation("minecraft:dark_oak_log",{pillar_axis:"y"}));
  await fell(r,await start(r,player,{x:101,y:67,z:1}));
  assert.equal([...r.blocks.values()].filter(p=>p.typeId==="living_villages:dark_oak_stump").length,4);
  assert.equal(dropped(r,"minecraft:dark_oak_log"),16);
  for(const x of [100,101])for(const z of [0,1]) {
    const event=await start(r,player,{x,y:64,z});r.tick+=8;await nativeStumpBreak(r,event);
  }
  assert.equal(dropped(r,"minecraft:dark_oak_planks"),8);
});
test("Stumps: an elevated mangrove trunk leaves one grounded mangrove log",async()=>{
  const {r,player}=await setup();r.blocks.clear();addTree(r,"mangrove");
  const elevated=[...r.blocks];r.blocks.clear();
  for(const [key,p] of elevated){const [x,y,z]=key.split(",").map(Number);r.blocks.set(`${x},${y+2},${z}`,p);}
  for(const y of [64,65])r.blocks.set(`100,${y},0`,permutation("minecraft:mangrove_roots",{}));
  await fell(r,await start(r,player,{x:100,y:67,z:0}));
  assert.equal(r.dimension.getBlock({x:100,y:64,z:0}).typeId,"living_villages:mangrove_stump");
  assert.equal([...r.blocks.values()].filter(p=>p.typeId==="living_villages:mangrove_stump").length,1);
  assert.equal(dropped(r,"minecraft:mangrove_log"),5);assert.equal(dropped(r,"minecraft:mangrove_roots"),1);
});
test("Stumps: rewards survive reload and player replacement clears the reward",async()=>{
  const {r,player}=await setup();await fell(r,await start(r,player));
  r.scan=null;r.extraIntervals=[];installTreeFelling({world,system,ItemStack,BlockPermutation,getVillages:()=>[]});await r.flush();
  const stump=await start(r,player);r.tick+=8;await nativeStumpBreak(r,stump);
  assert.equal(dropped(r,"minecraft:oak_planks"),2);
  stump.block.setPermutation(permutation("minecraft:oak_log",{pillar_axis:"y"}));r.treePlace(stump);
  const ordinary=await start(r,player);r.tick+=8;r.treeBefore(ordinary);assert(!ordinary.cancel);
  assert.equal(dropped(r,"minecraft:oak_planks"),2);
});
test("Stumps: a replacement placed before the first stump cut cannot inherit its reward",async()=>{
  const {r,player}=await setup();await fell(r,await start(r,player));
  const block=r.dimension.getBlock({x:100,y:64,z:0});block.setPermutation(permutation("minecraft:oak_log",{pillar_axis:"y"}));r.treePlace({player,block,dimension:r.dimension});
  const event=await start(r,player);r.tick+=8;r.treeBefore(event);assert(!event.cancel);
  assert.equal(dropped(r,"minecraft:oak_planks"),0);
});
test("Legacy stumps: failed plank spawning restores the log and two players cannot duplicate it",async()=>{
  const {r,player}=await setup();createStumpStore(world).set({x:100,y:64,z:0},"minecraft:oak_log");
  r.failSpawnAt=r.spawnCount+1;
  let event=await start(r,player);r.tick+=8;r.treeBefore(event);await r.drain();
  assert.equal(event.block.typeId,"minecraft:oak_log");assert.equal(dropped(r,"minecraft:oak_planks"),0);
  r.failSpawnAt=-1;
  event=await start(r,player);const other=await start(r,r.player("second"));
  r.tick+=8;r.treeBefore(event);r.treeBefore(other);assert(event.cancel && other.cancel);await r.drain();
  assert.equal(dropped(r,"minecraft:oak_planks"),2);
});
function wearable(typeId,damage=0,maxDurability=100,chance=100) {
  const durability={damage,maxDurability,getDamageChance(){return chance;}};
  return {typeId,amount:1,getComponent(name){return name==="minecraft:durability" ? durability : undefined;},clone(){return wearable(typeId,durability.damage,maxDurability,chance);}};
}
test("Stumps: felling and a separate stump cut each wear an axe once",async()=>{
  const {r,player}=await setup();await fell(r,await start(r,player,undefined,wearable("minecraft:iron_axe")));
  assert.equal(player.inventory.getItem(0).getComponent("minecraft:durability").damage,1);
  const event=await start(r,player,undefined,player.inventory.getItem(0));r.tick+=8;await nativeStumpBreak(r,event);
  assert.equal(player.inventory.getItem(0).getComponent("minecraft:durability").damage,2);
});
test("Stumps: tool breakage and Unbreaking checks do not bypass tree work",async()=>{
  for(const [damage,chance,expected] of [[99,100,undefined],[50,0,50]]) {
    const {r,player}=await setup();await fell(r,await start(r,player,undefined,wearable("minecraft:iron_axe",damage,100,chance)));
    assert.equal(player.inventory.getItem(0)?.getComponent("minecraft:durability").damage,expected);
    assert.equal(dropped(r,"minecraft:oak_log"),4);
  }
});
test("Stumps: the tile-drop rule also suppresses stump planks",async()=>{
  const {r,player}=await setup();await fell(r,await start(r,player));world.gameRules.doTileDrops=false;
  try {const event=await start(r,player);r.tick+=8;await nativeStumpBreak(r,event);assert.equal(dropped(r,"minecraft:oak_planks"),0);assert.equal(event.block.typeId,"minecraft:air");}
  finally {world.gameRules.doTileDrops=true;}
});

test("Stump migration: saved log-shaped stumps convert without drops and keep their species",async()=>{
  const {r}=await setup(),store=createStumpStore(world),at={x:100,y:64,z:0};
  store.set(at,"minecraft:oak_log");r.scan();await r.drain();
  assert.equal(r.dimension.getBlock(at).typeId,"living_villages:oak_stump");assert.equal(store.get(at),undefined);
  assert.equal(dropped(r,"minecraft:oak_log"),0);assert.equal(dropped(r,"minecraft:oak_planks"),0);
});
test("Stump migration: unloaded old stumps wait, while replaced or player-placed logs are preserved",async()=>{
  const {r,player}=await setup(),store=createStumpStore(world),at={x:100,y:64,z:0},placed={x:102,y:64,z:0},replaced={x:104,y:64,z:0};
  for(const p of [at,placed,replaced])store.set(p,"minecraft:oak_log");
  r.dimension.getBlock(placed).setType("minecraft:oak_log");r.treePlace({player,block:r.dimension.getBlock(placed),dimension:r.dimension});
  r.dimension.getBlock(replaced).setType("minecraft:diamond_block");
  const get=r.dimension.getBlock;r.dimension.getBlock=p=>p.x===at.x && p.y===at.y && p.z===at.z ? undefined : get(p);
  r.scan();await r.drain();assert.equal(store.get(at),"minecraft:oak_log");
  assert.equal(get(placed).typeId,"minecraft:oak_log");assert.equal(get(replaced).typeId,"minecraft:diamond_block");
  r.dimension.getBlock=get;r.scan();await r.drain();assert.equal(get(at).typeId,"living_villages:oak_stump");
});
test("Stump migration: interrupted version-0.8 tree journals finish with the custom stump",async()=>{
  const {r,player}=await setup(),event=await start(r,player);
  for(const tick of [8,16,24]){r.tick=tick;event.cancel=false;r.treeBefore(event);}await r.flush();
  const id=JSON.parse(r.props.get("living_villages:tree_jobs"))[0],name="living_villages:tree_job_"+id;
  const job=JSON.parse(r.props.get(name));job.stumps=job.stumps.map(s=>({...s,typeId:"minecraft:oak_log",states:{pillar_axis:"y"}}));r.props.set(name,JSON.stringify(job));
  r.jobs=[];r.deferred=[];r.scan=null;r.extraIntervals=[];
  installTreeFelling({world,system,ItemStack,BlockPermutation,getVillages:()=>[]});await r.flush();await r.drain();
  assert.equal(r.dimension.getBlock({x:100,y:64,z:0}).typeId,"living_villages:oak_stump");assert.equal(dropped(r,"minecraft:oak_log"),4);
});
test("Stump migration: a failed custom-block write keeps its legacy record for retry",async()=>{
  const {r}=await setup(),store=createStumpStore(world),at={x:100,y:64,z:0};store.set(at,"minecraft:oak_log");r.failEditAt=r.edits+1;
  r.scan();await r.drain();assert.equal(store.get(at),"minecraft:oak_log");assert.equal(r.dimension.getBlock(at).typeId,"minecraft:oak_log");
  r.failEditAt=-1;r.scan();await r.drain();assert.equal(store.get(at),undefined);assert.equal(r.dimension.getBlock(at).typeId,"living_villages:oak_stump");
});
