import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {TREE_SPECIES} from "../packs/living_villages_bp/scripts/trees.js";
import {STUMP_BLOCKS,stumpBlock,stumpLog,createStumpStore,validateStumps} from "../packs/living_villages_bp/scripts/stumps.js";
import {world,resetRuntime} from "./fixtures.mjs";
const read=path=>JSON.parse(fs.readFileSync(new URL('../'+path,import.meta.url),'utf8'));
test("Stump geometry: three-quarter height, bottom-quarter flare on all four sides, and matching bounds",()=>{
  const model=read('packs/living_villages_rp/models/blocks/stump.geo.json')['minecraft:geometry'][0];
  assert.equal(model.description.identifier,'geometry.living_villages.stump');
  const cubes=model.bones[0].cubes,top=Math.max(...cubes.map(c=>c.origin[1]+c.size[1])),stem=cubes.find(c=>c.origin[1]+c.size[1]===top);
  assert.equal(top/16,0.75);assert.equal(stem.origin[1]/top,0.25);
  const flare=cubes.filter(c=>c!==stem).sort((a,b)=>a.origin[1]-b.origin[1]);assert(flare.length>=2);
  for(const c of flare) {
    assert(c.origin[1]+c.size[1]<=3);assert(c.origin[0]<stem.origin[0]);assert(c.origin[2]<stem.origin[2]);
    assert(c.origin[0]+c.size[0]>stem.origin[0]+stem.size[0]);assert(c.origin[2]+c.size[2]>stem.origin[2]+stem.size[2]);
  }
  for(let i=1;i<flare.length;i++){assert(flare[i].size[0]<flare[i-1].size[0]);assert(flare[i].size[2]<flare[i-1].size[2]);}
  for(const c of cubes) {
    assert(c.origin[0]>=-8 && c.origin[0]+c.size[0]<=8);assert(c.origin[2]>=-8 && c.origin[2]+c.size[2]<=8);
    assert.deepEqual(Object.keys(c.uv).sort(),['down','east','north','south','up','west']);
    assert(Object.values(c.uv).every(face=>['bark','end'].includes(face.material_instance)));
  }
  assert.equal(stem.uv.up.material_instance,'end');
});
for(const wood of TREE_SPECIES)test(`Custom stump ${wood}: wood materials, stable mining and exactly two native plank drops`,()=>{
  const id='living_villages:'+wood+'_stump',b=read('packs/living_villages_bp/blocks/'+wood+'_stump.json')['minecraft:block'],c=b.components;
  assert.equal(b.description.identifier,id);assert.equal(STUMP_BLOCKS.get(id),wood);
  assert.equal(stumpBlock('minecraft:'+wood+'_log'),id);assert.equal(stumpLog(id),'minecraft:'+wood+'_log');
  assert.equal(c['minecraft:geometry'],'geometry.living_villages.stump');
  for(const name of ['minecraft:collision_box','minecraft:selection_box'])assert.deepEqual(c[name],{origin:[-8,0,-8],size:[16,12,16]});
  assert.equal(c['minecraft:material_instances'].bark.texture,wood+'_log_side');assert.equal(c['minecraft:material_instances'].end.texture,wood+'_log_top');
  assert.equal(c['minecraft:destructible_by_mining'].seconds_to_destroy,2);assert(!c['minecraft:destructible_by_mining'].item_specific_speeds,'No experimental mining-speed component');
  const loot=read('packs/living_villages_bp/'+c['minecraft:loot']);assert.equal(loot.pools.length,1);assert.equal(loot.pools[0].rolls,1);
  assert.deepEqual(loot.pools[0].entries,[{type:'item',name:'minecraft:'+wood+'_planks',weight:1,functions:[{function:'set_count',count:2}]}]);
});
test("Legacy stump enumeration preserves negative section coordinates and validates both journal formats",()=>{
  resetRuntime();const store=createStumpStore(world),points=[{x:-17,y:-63,z:32},{x:0,y:64,z:0},{x:15,y:79,z:-1}];
  points.forEach(p=>store.set(p,'minecraft:birch_log'));
  assert.deepEqual(new Set([...store.entries()].map(e=>JSON.stringify(e.location))),new Set(points.map(p=>JSON.stringify(p))));
  for(const type of ['minecraft:birch_log','living_villages:birch_stump'])assert.doesNotThrow(()=>validateStumps([{typeId:type,location:points[0],states:type.startsWith('minecraft:') ? {pillar_axis:'y'} : {},source:{typeId:'minecraft:birch_log',states:{pillar_axis:'y'}}}]));
  assert.throws(()=>validateStumps([{typeId:'other:fake_stump',location:points[0],states:{},source:{typeId:'minecraft:birch_log',states:{}}}]));
});
