import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import {execFileSync} from "node:child_process";
import {MACHINE,DIRECTIONS,PIPE_AXES} from "../packs/living_villages_bp/scripts/machinery.js";
import {javaBlock} from '../tools/java/block-map.mjs';
const read=p=>JSON.parse(fs.readFileSync(new URL("../packs/"+p,import.meta.url),"utf8"));
test("Machinery assets: craftable self-dropping blocks, bounded original models and six arrow directions",()=>{
  const models=read("living_villages_rp/models/blocks/machinery.geo.json")["minecraft:geometry"],ids=new Set(models.map(m=>m.description.identifier));
  for(const [kind,id] of Object.entries(MACHINE)) {
    const name=id.split(":")[1],b=read("living_villages_bp/blocks/"+name+".json")["minecraft:block"],recipe=read("living_villages_bp/recipes/"+kind+".json")["minecraft:recipe_shaped"],loot=read("living_villages_bp/loot_tables/blocks/"+name+".json");
    assert.equal(b.description.identifier,id);assert(ids.has(b.components["minecraft:geometry"]));assert.equal(recipe.result.item,id);assert(recipe.tags.includes("crafting_table"));assert.equal(loot.pools[0].entries[0].name,id);
    assert(b.description.menu_category);for(const row of recipe.pattern)for(const token of row)if(token!==" ")assert(recipe.key[token]);
    if(kind==="pump") {
      assert.deepEqual(b.description.states["living_villages:direction"],Object.keys(DIRECTIONS));assert.equal(b.permutations.length,24);
      for(const variant of b.permutations)assert(ids.has(variant.components["minecraft:geometry"]));
      for(const d of Object.keys(DIRECTIONS)) {
        const pose=state=>models.find(m=>m.description.identifier==='geometry.living_villages.item_pump_'+d+(state==='idle'?'':'_'+state)).bones[0].cubes.at(-2);
        const a=pose('extracting'),b=pose('pushing'),axis=[...'xyz'].findIndex(c=>DIRECTIONS[d][c]);
        assert.equal((b.origin[axis]-a.origin[axis])*DIRECTIONS[d]['xyz'[axis]],8, d+' collar travels toward outlet');
        assert.deepEqual(pose('idle'),pose('waiting'));
      }
    }
  }
  for(const model of models)for(const bone of model.bones)for(const c of bone.cubes) {
    assert(c.size.every(n=>n>0));for(let axis=0;axis<3;axis++){assert(c.origin[axis]>=(axis===1 ? 0 : -8));assert(c.origin[axis]+c.size[axis]<=(axis===1 ? 16 : 8));}
  }
});

test("Straight pipe assets: all axes expose only two opposite end faces and exact matching collision/selection bounds",()=>{
 const block=read("living_villages_bp/blocks/item_pipe.json")["minecraft:block"],models=read("living_villages_rp/models/blocks/machinery.geo.json")["minecraft:geometry"];
 assert.deepEqual(block.description.traits["minecraft:placement_position"].enabled_states,["minecraft:block_face"]);assert.equal(block.permutations.length,3);
 for(const [axis,faces] of Object.entries(PIPE_AXES)) {
  const variant=block.permutations.find(p=>faces.every(f=>p.condition.includes("'"+f+"'"))),components=variant.components,model=models.find(m=>m.description.identifier===components["minecraft:geometry"]);
  assert.equal(model.bones[0].cubes.length,1);const part=model.bones[0].cubes[0],box={origin:part.origin,size:part.size};
  assert.equal(part.size['xyz'.indexOf(axis)],16);assert.equal(part.size.filter(n=>n===6).length,2);
  assert.deepEqual(components["minecraft:collision_box"],box);assert.deepEqual(components["minecraft:selection_box"],box);
  assert.deepEqual(Object.entries(part.uv).filter(([,uv])=>uv.material_instance==='accent').map(([f])=>f).sort(),[...faces].sort());
 }
 assert.equal(block.components["minecraft:geometry"],"geometry.living_villages.item_pipe");
});

test("Straight pipe export: native Java axis follows each Bedrock end face and safe legacy defaults",()=>{
 for(const [axis,faces] of Object.entries(PIPE_AXES))for(const face of faces)assert.equal(javaBlock(MACHINE.pipe,{"minecraft:block_face":face}),MACHINE.pipe+'[axis='+axis+']');
 assert.equal(javaBlock(MACHINE.pipe),MACHINE.pipe+'[axis=y]');
 assert.throws(()=>javaBlock(MACHINE.pipe,{"minecraft:block_face":"invalid"}),/Invalid pipe orientation/);
});

test("Native machinery exporter executes real imports and preserves pipe/paver models, recipes, loot and textures",()=>{
 const exporter=path.resolve('tools/java/assets.mjs'),root=fs.mkdtempSync(path.join(os.tmpdir(),'living-villages-pipe-assets-'));
 try {
  const inputs=['package.json',...['quarry','frame','pipe','pump','upgrade_drill_bit'].map(n=>'packs/living_villages_bp/recipes/'+n+'.json')];
  for(const file of inputs){const dest=path.join(root,file);fs.mkdirSync(path.dirname(dest),{recursive:true});fs.copyFileSync(file,dest);}
  const workers='packs/living_villages_rp/textures/entity/workers',sample=fs.readdirSync(workers).find(f=>f.endsWith('.png')&&!f.startsWith('pillager_'));
  fs.mkdirSync(path.join(root,workers),{recursive:true});fs.copyFileSync(path.join(workers,sample),path.join(root,workers,sample));
  execFileSync(process.execPath,[exporter],{cwd:root,stdio:'pipe'});
  const out=path.join(root,'java/src/generated/resources'),json=file=>JSON.parse(fs.readFileSync(path.join(out,file),'utf8'));
  const variants=json('assets/living_villages/blockstates/item_pump.json').variants;
  assert.equal(Object.keys(variants).length,24);
  for(const f of Object.keys(DIRECTIONS))for(const stroke of [0,1,2,3]) {
    const v=variants[`facing=${f},stroke=${stroke}`];assert(v);
    assert.equal(v.model,'living_villages:block/item_pump'+(stroke?'_'+stroke:''));
    assert.equal(v.x,f==='up'?270:f==='down'?90:0);
    assert.equal(v.y,({north:0,east:90,south:180,west:270,up:0,down:0})[f]);
  }
  const collar=n=>json('assets/living_villages/models/block/item_pump'+(n?'_'+n:'')+'.json').elements.at(-2);
  assert(collar(1).from[2]>collar(2).from[2]); // north outlet is negative Z
  const model=json('assets/living_villages/models/block/item_pipe.json');assert.equal(model.elements.length,1);
  assert.deepEqual(model.elements[0].from,[5,0,5]);assert.deepEqual(model.elements[0].to,[11,16,11]);
  assert.equal(model.elements[0].faces.up.texture,'#port');assert.equal(model.elements[0].faces.down.texture,'#port');
  assert.deepEqual(Object.keys(json('assets/living_villages/blockstates/item_pipe.json').variants).sort(),['axis=x','axis=y','axis=z']);
  assert.deepEqual(Object.keys(json('assets/living_villages/blockstates/light_paver.json').variants).sort(),['down','east','north','south','up','west'].map(f=>'facing='+f).sort());
  for(const id of ['item_pipe','quarry','quarry_frame','item_pump']){
   assert.equal(json('data/living_villages/recipe/'+id+'.json').result.id,'living_villages:'+id);
   assert.equal(json('data/living_villages/loot_table/blocks/'+id+'.json').pools[0].entries[0].name,'living_villages:'+id);
  }
  assert.equal(json('data/living_villages/recipe/item_pipe.json').result.count,16);
  assert.deepEqual(fs.readFileSync(path.join(out,'assets/living_villages/textures/entity/workers',sample)),fs.readFileSync(path.join(workers,sample)));
 }finally{fs.rmSync(root,{recursive:true,force:true});}
});

test('Drill bit recipe: four alternating pipes/redstone around one diamond block; projections own no inventory',()=>{
 const recipe=read('living_villages_bp/recipes/upgrade_drill_bit.json')['minecraft:recipe_shaped'];
 assert.deepEqual(recipe.pattern,['PRP','RDR','PRP']);assert.equal(recipe.key.P.item,'living_villages:item_pipe');assert.equal(recipe.key.R.item,'minecraft:redstone');assert.equal(recipe.key.D.item,'minecraft:diamond_block');
 assert.deepEqual(recipe.result,{item:'living_villages:upgrade_drill_bit',count:1});
 assert.equal(recipe.pattern.join('').split('P').length-1,4);assert.equal(recipe.pattern.join('').split('R').length-1,4);
 const item=read('living_villages_bp/items/upgrade_drill_bit.json')['minecraft:item'];assert.equal(item.components['minecraft:max_stack_size'],64);
 for(const part of ['beam','arm','drill','load']) {
  const entity=read('living_villages_bp/entities/quarry_'+part+'.json')['minecraft:entity'];
  assert.equal(entity.components['minecraft:inventory'],undefined);assert.equal(entity.components['minecraft:persistent'],undefined);
  assert.deepEqual(entity.components['minecraft:loot'],{table:'loot_tables/empty.json'});
  assert(entity.components['minecraft:timer']);
 }
});
