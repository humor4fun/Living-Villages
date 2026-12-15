import test from "node:test";
import assert from "node:assert/strict";
import {VARIANTS,blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {roomLoot,lootProfile} from "../packs/living_villages_bp/scripts/room-loot.js";
import {stockBuilding} from "../packs/living_villages_bp/scripts/loot-runtime.js";
import {resetRuntime,ItemStack,permutation} from "./fixtures.mjs";
const finish=job=>{let s;do{s=job.next();}while(!s.done);return s.value;};
function setup(id="school",variant="schoolhouse",palette=PALETTES.plains,decorVersion=1) {
  const r=resetRuntime(),building={id,variant,palette,decorVersion,layoutSeed:0,origin:{x:0,y:63,z:0}},village={id:"test_village",completed:[building]},p=blueprint(id,variant,palette,0,decorVersion);
  for(const b of p.blocks)r.blocks.set(`${b.x},${b.y+63},${b.z}`,permutation(b.type,b.states));
  const save=()=>r.props.set("building",JSON.stringify(building));
  const options={village,building,dimension:r.dimension,ItemStack,save};
  const inventory=chest=>r.dimension.getBlock({x:chest.x,y:63+chest.y,z:chest.z}).getComponent("minecraft:inventory").container;
  return {r,building,p,options,inventory};
}
test("Decorated variants provide reachable supply chests, without altering historical variants",()=>{
  for(const [id,variants] of Object.entries(VARIANTS))for(const variant of variants) {
    const plain=blueprint(id,variant),p=blueprint(id,variant,null,0,1);assert(p.containers.length>0,id+":"+variant);
    assert.equal(p.blocks.length,plain.blocks.length);
    for(const chest of p.containers)assert.equal(p.blocks.find(b=>b.x===chest.x && b.y===chest.y && b.z===chest.z).type,"minecraft:chest");
    assert.equal(plain.decorVersion,undefined);
  }
});
test("Loot tables match room purpose and saved biome, and vary reproducibly across buildings",()=>{
  assert.equal(lootProfile("mansion","kitchen"),"kitchen");assert.equal(lootProfile("mansion","library"),"library");
  assert.equal(lootProfile("castle","treasury"),"treasury");assert.equal(lootProfile("doctor","ward"),"ward");assert.equal(lootProfile("kennel","kennel"),"pet");
  const chest={key:"3_1_5",room:"library"},building={id:"library",variant:"reading_hall",palette:PALETTES.desert};
  const a=roomLoot(building,chest,"village1");assert.deepEqual(a,roomLoot(building,chest,"village1"));
  assert(a.slice(0,-1).every(e=>["book","paper","feather","ink_sac","torch"].some(s=>e.typeId==="minecraft:"+s)));
  assert(["minecraft:sand","minecraft:cactus","minecraft:sandstone"].includes(a.at(-1).typeId));
  const variations=new Set(Array.from({length:10},(_,i)=>JSON.stringify(roomLoot(building,chest,"village"+i))));assert(variations.size>3);
  const swamp=Array.from({length:20},(_,i)=>roomLoot({...building,palette:PALETTES.swamp},chest,"swamp"+i).at(-1).typeId);
  assert(swamp.includes("minecraft:waterlily"));assert(!swamp.includes("minecraft:lily_pad"));
  for(const palette of Object.values(PALETTES))for(const room of ["kitchen","bedroom","library","ward","treasury","stable","workshop"]) {
    const items=roomLoot({...building,palette},{...chest,room});assert(items.length>=4 && items.length<=5);
    assert(items.every(e=>Number.isInteger(e.amount) && e.amount>0 && e.amount<=64));
  }
});
test("Stocking claims each chest before filling it and never refills after looting or reloading",()=>{
  const {r,building,p,options,inventory}=setup(),inv=inventory(p.containers[0]),set=inv.setItem;
  inv.setItem=(i,item)=>{if(item)assert(JSON.parse(r.props.get("building")).stocked.includes(p.containers[0].key));return set(i,item);};
  finish(stockBuilding(options));assert.equal(building.stocked.length,p.containers.length);
  const initial=r.containerWrites;finish(stockBuilding(options));assert.equal(r.containerWrites,initial);
  for(let i=0;i<inv.size;i++)inv.setItem(i,undefined);
  const reloaded=JSON.parse(r.props.get("building"));finish(stockBuilding({...options,building:reloaded}));
  assert.equal(inv.getItem(0),undefined);
});
test("Stocking preserves player-stored items and does not recreate broken supply chests",()=>{
  const {building,p,options,inventory,r}=setup(),a=p.containers[0],b=p.containers[1];
  inventory(a).setItem(0,new ItemStack("minecraft:diamond",2));r.dimension.getBlock({x:b.x,y:63+b.y,z:b.z}).setType("minecraft:air");
  finish(stockBuilding(options));assert.equal(inventory(a).getItem(0).typeId,"minecraft:diamond");assert.equal(inventory(a).getItem(0).amount,2);
  assert(building.stocked.includes(a.key) && building.stocked.includes(b.key));
});
test("A failed chest write rolls back its contents and claim before retry",()=>{
  const {r,building,p,options,inventory}=setup();r.failContainerAt=2;
  assert.throws(()=>finish(stockBuilding(options)),/Injected/);assert.deepEqual(building.stocked,[]);
  assert.equal(inventory(p.containers[0]).getItem(0),undefined);r.failContainerAt=-1;
  finish(stockBuilding(options));assert.equal(building.stocked.length,p.containers.length);
  assert(inventory(p.containers[0]).getItem(0));
});
test("A failed claim save cannot insert items, and historical buildings are not restocked",()=>{
  const {r,building,p,options,inventory}=setup();
  assert.throws(()=>finish(stockBuilding({...options,save(){throw new Error("Save failed");}})),/Save failed/);
  assert.equal(inventory(p.containers[0]).getItem(0),undefined);assert.deepEqual(building.stocked,[]);
  building.decorVersion=0;finish(stockBuilding(options));assert.equal(r.containerWrites,0);
});

test("Current revision-3 buildings receive room supplies once and retain player inventories",()=>{
 const {building,p,options,inventory,r}=setup('school','schoolhouse',PALETTES.plains,3);const own=inventory(p.containers[0]);own.setItem(0,new ItemStack('minecraft:diamond',3));finish(stockBuilding(options));assert.equal(building.stocked.length,p.containers.length);assert.equal(own.getItem(0).amount,3);assert(inventory(p.containers[1]).getItem(0));const writes=r.containerWrites;finish(stockBuilding(options));assert.equal(r.containerWrites,writes);
});
