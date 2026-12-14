import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {createHash} from "node:crypto";
import {blueprint,constructionOrder,constructionBatches,inspectSite} from "../packs/living_villages_bp/scripts/blueprints.js";
import {DEFENSIVE_VARIANTS} from "../packs/living_villages_bp/scripts/defensive-architecture.js";
import {designMetadata} from "../packs/living_villages_bp/scripts/design-metadata.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {localPalette} from "../packs/living_villages_bp/scripts/local-materials.js";
import {paletteForFaction} from "../packs/living_villages_bp/scripts/pillager-style.js";
import {housingSlots} from "../packs/living_villages_bp/scripts/housing.js";
import {createVillage,chooseProject,nextProject,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";
import {navigate} from "./navigation.mjs";
const key=p=>[p.x,p.y,p.z].join(","),dirs=[[1,0],[-1,0],[0,1],[0,-1]];
const finish=job=>{let r;do{r=job.next();}while(!r.done);return r.value;};
for(const [id,variants] of Object.entries(DEFENSIVE_VARIANTS))for(const variant of variants)for(const faction of ["friendly","pillager"])test(`Refuges ${id}:${variant}:${faction}: rooms, controls, chests and independent exits`,()=>{
 const palette=paletteForFaction(PALETTES.plains,faction),p=blueprint(id,variant,palette,473,2),n=navigate(p),m=designMetadata(id,variant,palette,473,2);
 assert.equal(p.exits.length,2);assert.notEqual(key(p.exits[0]),key(p.exits[1]));
 for(const point of [...p.rooms.map(r=>r.point),...p.exits])assert(n.visited.has(key(point)),`Reachable ${key(point)}`);
 for(const chest of p.containers){assert.equal(n.get(chest.x,chest.y+1,chest.z).type,"minecraft:air");assert(dirs.some(([x,z])=>n.visited.has(`${chest.x+x},${chest.y},${chest.z+z}`)),"A reachable chest side");}
 for(const bed of p.beds)assert(dirs.some(([x,z])=>n.visited.has(`${bed.x+x},${bed.y},${bed.z+z}`)),"A reachable bed side");
 const perimeter=p.doorControls.filter(d=>d.perimeter);assert.equal(perimeter.length,2);
 for(const d of p.doorControls){
  assert.equal(d.controls.length,2);
  for(const c of d.controls){assert.equal(n.get(c.x,c.y,c.z).type,"minecraft:"+c.type);if(d.perimeter){assert.equal(c.type,"stone_button");assert.equal(n.get(c.support.x,c.support.y,c.support.z).type,palette.stone);assert.equal(n.get(c.x,c.y,c.z).states.facing_direction,c.z<d.door.z?2:3);}else assert.equal(c.type,"stone_pressure_plate");}
  if(d.perimeter)for(const dy of [0,1])assert.equal(n.get(d.door.x,d.door.y+dy,d.door.z).type,"minecraft:iron_door");
 }
 assert.deepEqual(m.doorControls,p.doorControls);assert.deepEqual(m.moats,p.moats??[]);assert.deepEqual(m.bridges,p.bridges??[]);
 const a=billOfMaterials(m),b=billOfMaterials(p);assert.deepEqual(Object.keys(a).sort(),Object.keys(b).sort());for(const k in a)assert(Math.abs(a[k]-b[k])<1e-7);
 if(p.underground){const rooms=p.rooms.filter(r=>r.y<p.entry.y-2);assert.equal(rooms.length,p.underground.buriedRooms);assert(rooms.length/p.rooms.length>=.8);assert.equal(p.basementFloors,p.underground.levels);assert.equal(p.ladders.length,2);assert.deepEqual(housingSlots([{id,variant,palette,layoutSeed:473,decorVersion:2,origin:{x:0,y:0,z:0}}]),[]);}
 else{
  assert.equal(p.bridges.length,2);assert(p.moats[0].lined);
  const wet=p.blocks.filter(b=>b.type==="minecraft:water");assert(wet.length>100);
  for(const water of wet){for(const [dx,dz] of dirs){const adjacent=n.get(water.x+dx,water.y,water.z+dz);assert(adjacent&&!["minecraft:air","minecraft:ladder"].includes(adjacent.type),"Moat walls retain water");}assert.notEqual(n.get(water.x,water.y-1,water.z).type,"minecraft:air");}
  for(const bridge of p.bridges)for(let z=bridge.z0;z<=bridge.z1;z++){assert(n.visited.has(`${p.entry.x},3,${z}`));for(const x of [bridge.x0-1,bridge.x1+1])assert.notEqual(n.get(x,3,z).type,"minecraft:air");}
 }
});
test("Buried site surveys reject ore, storage, liquids, unloaded cells and the world floor",()=>{
 const p=blueprint("survival_vault","community_refuge",null,0,2),origin={x:0,y:40,z:0},bad={x:10,y:43,z:10};let obstacle="minecraft:stone";
 const get=at=>({typeId:key(at)===key(bad)?obstacle:at.y<=origin.y+p.entry.y-1?"minecraft:stone":"minecraft:air",getComponent:id=>id==="minecraft:inventory"&&obstacle==="minecraft:chest"&&key(at)===key(bad)?{}:undefined});
 assert(finish(inspectSite(get,origin,p)));
 for(const type of ["minecraft:diamond_ore","minecraft:chest","minecraft:water"]){obstacle=type;assert(!finish(inspectSite(get,origin,p)),type);}
 assert(!finish(inspectSite(()=>undefined,origin,p)));assert(!finish(inspectSite(get,{...origin,y:-65},p)));
});
test("Construction places button supports and complete moat lining before mechanisms and water",()=>{
 const p=blueprint("moated_fortress","garden_citadel",null,0,2),ordered=constructionOrder(p.blocks),positions=new Map(ordered.map((b,i)=>[key(b),i]));
 const firstWater=ordered.findIndex(b=>b.type==="minecraft:water");assert(firstWater>0);assert(ordered.slice(firstWater).every(b=>b.type==="minecraft:water"));
 assert(constructionBatches(p.blocks).at(-1).length<=1024);assert.throws(()=>constructionBatches(Array.from({length:1025},(_,x)=>({x,y:1,z:0,type:"minecraft:water"}))));
 for(const door of p.doorControls)for(const c of door.controls)assert(positions.get(key(c.support))<positions.get(key(c)));
 assert.equal(new Set(ordered.map(key)).size,p.blocks.length);assert.equal(ordered.length,p.blocks.length);
});
test("Unknown source biomes supply local shells and plants; unobserved water becomes a dry moat",()=>{
 const observations=[{typeId:"minecraft:stone",surface:true,isSolid:true},{typeId:"other:blue_shrub",tags:["living_villages:local_foliage"]}];
 for(const wet of [false,true]){
  const palette=localPalette(PALETTES.plains,{biomeId:"other:unfamiliar_steppe",at:{x:0,y:64,z:0},samples:[...observations,...(wet?[{typeId:"minecraft:water"}]:[])]});
  const p=blueprint("moated_fortress","water_ring_hall",palette,0,2);
  assert.equal(p.blocks.some(b=>b.type==="minecraft:water"),wet);assert(p.blocks.some(b=>b.type==="other:blue_shrub"));assert(!p.blocks.some(b=>["minecraft:grass_block","minecraft:oak_leaves","minecraft:poppy","minecraft:oak_planks","minecraft:spruce_planks"].includes(b.type)));
  assert.deepEqual(p.palette.source,palette.source);
 }
});
test("Every published v0.21 guarded layout retains its exact geometry and faction details",()=>{
 const old=JSON.parse(fs.readFileSync(new URL("./historical-layouts-v021.json",import.meta.url)));assert.equal(Object.keys(old.hashes).length,528);
 for(const [id,hash] of Object.entries(old.hashes)){const [type,variant,faction]=id.split(":"),p=blueprint(type,variant,faction==="pillager"?paletteForFaction(PALETTES.plains,"pillager"):null,0,2);assert.equal(createHash("sha256").update(JSON.stringify(p)).digest("hex"),hash,id);}
});
test("New defensive commissions preserve design, supplies, source palette and seed across save/reload",()=>{
 const v=createVillage({x:0,y:64,z:0});v.initialized=true;
 for(const [id,vs] of Object.entries(DEFENSIVE_VARIANTS))for(const variant of vs){assert(chooseProject(v,id,variant));const before=nextProject(v);const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];assert.deepEqual(nextProject(restored),before);}
});
