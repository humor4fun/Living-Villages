import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import crypto from "node:crypto";
import {execFileSync} from "node:child_process";
import {MACHINE,DIRECTIONS,PIPE_AXES,ELBOWS,BEND} from "../packs/living_villages_bp/scripts/machinery.js";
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
 assert.deepEqual(block.description.traits["minecraft:placement_position"].enabled_states,["minecraft:block_face"]);assert.equal(block.permutations.length,15);
 for(const [axis,faces] of Object.entries(PIPE_AXES)) {
  const variant=block.permutations.find(p=>faces.every(f=>p.condition.includes("'"+f+"'"))),components=variant.components,model=models.find(m=>m.description.identifier===components["minecraft:geometry"]);
  assert.equal(model.bones[0].cubes.length,1);const part=model.bones[0].cubes[0],box={origin:part.origin,size:part.size};
  assert.equal(part.size['xyz'.indexOf(axis)],16);assert.equal(part.size.filter(n=>n===6).length,2);
  assert.deepEqual(components["minecraft:collision_box"],box);assert.deepEqual(components["minecraft:selection_box"],box);
  assert.deepEqual(Object.entries(part.uv).filter(([,uv])=>uv.material_instance==='accent').map(([f])=>f).sort(),[...faces].sort());
 }
 assert.equal(block.components["minecraft:geometry"],"geometry.living_villages.item_pipe");
});

test("Elbow assets have exactly two gold faces and one shared bend number across editions",()=>{
 const block=read("living_villages_bp/blocks/item_pipe.json")["minecraft:block"];
 const models=read("living_villages_rp/models/blocks/machinery.geo.json")["minecraft:geometry"];
 for(const [i,ports] of ELBOWS.entries()){
  const c=block.permutations[3+i].components;
  const parts=models.find(m=>m.description.identifier===c["minecraft:geometry"]).bones[0].cubes;
  assert.equal(parts.length,3);
  const gold=parts.flatMap(part=>Object.keys(part.uv).filter(face=>part.uv[face].material_instance==="accent"));
  assert.deepEqual(gold,ports);
  assert.deepEqual(c["minecraft:selection_box"],c["minecraft:collision_box"]);
  assert(javaBlock(MACHINE.pipe,{[BEND]:i+1}).includes("bend="+(i+1)));
 }
});

test("Straight pipe export: native Java axis follows each Bedrock end face and safe legacy defaults",()=>{
 for(const [axis,faces] of Object.entries(PIPE_AXES))for(const face of faces)assert.equal(javaBlock(MACHINE.pipe,{"minecraft:block_face":face}),MACHINE.pipe+'[axis='+axis+']');
 assert.equal(javaBlock(MACHINE.pipe),MACHINE.pipe+'[axis=y]');
 assert.throws(()=>javaBlock(MACHINE.pipe,{"minecraft:block_face":"invalid"}),/Invalid pipe orientation/);
});

test("Native machinery exporter executes real imports and preserves pipe/paver models, recipes, loot and textures",()=>{
 const exporter=path.resolve('tools/java/assets.mjs'),root=fs.mkdtempSync(path.join(os.tmpdir(),'living-villages-pipe-assets-'));
 let passed=false;
 try {
  const carrierTexture='packs/living_villages_rp/textures/items/tailor_carrier.png';
  const inputs=['package.json',carrierTexture,...['quarry','frame','pipe','pump','upgrade_drill_bit','tailor_carrier',...Array.from({length:7},(_,i)=>'pump_tier'+(i+2))].map(n=>'packs/living_villages_bp/recipes/'+n+'.json')];
  for(const file of inputs){const dest=path.join(root,file);fs.mkdirSync(path.dirname(dest),{recursive:true});fs.copyFileSync(file,dest);}
  const workers='packs/living_villages_rp/textures/entity/workers',textures=fs.readdirSync(workers).filter(f=>f.endsWith('.png'));
  fs.mkdirSync(path.join(root,workers),{recursive:true});
  for(const file of textures)fs.copyFileSync(path.join(workers,file),path.join(root,workers,file));
  execFileSync(process.execPath,[exporter],{cwd:root,stdio:'pipe'});
  const out=path.join(root,'java/src/generated/resources'),json=file=>JSON.parse(fs.readFileSync(path.join(out,file),'utf8'));
  // All source-derived tier/material/recipe writes must be in the shared writer
  // inventory. Compare the complete emitted tree, not a second output allowlist.
  const emitted=folder=>fs.readdirSync(folder,{withFileTypes:true}).flatMap(e=>e.isDirectory()?emitted(path.join(folder,e.name)):[path.join(folder,e.name)]);
  const actual=Object.fromEntries(emitted(out).map(file=>[path.relative(out,file).split(path.sep).join('/'),crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex')]));
  assert.deepEqual(JSON.parse(fs.readFileSync(path.join(root,'java/build/lv-generated.json'),'utf8')),actual);

  // Exercise the shared exporter with the authored survival carrier inputs,
  // including the native recipe, discovery reward, model and exact texture bytes.
  assert.deepEqual(json('data/living_villages/recipe/tailor_carrier.json'),{
   type:'minecraft:crafting_shaped',category:'misc',pattern:['S S','L L'],
   key:{S:{item:'minecraft:string'},L:{item:'minecraft:leather'}},result:{id:'living_villages:tailor_carrier',count:1}
  });
  const carrierUnlock=json('data/living_villages/advancement/recipes/tailor_carrier.json');
  assert.deepEqual(carrierUnlock.criteria.has_leather,{trigger:'minecraft:inventory_changed',conditions:{items:[{items:['minecraft:leather']}]}});
  assert.deepEqual(carrierUnlock.requirements,[['has_leather']]);
  assert.deepEqual(carrierUnlock.rewards,{recipes:['living_villages:tailor_carrier']});
  assert.deepEqual(json('assets/living_villages/models/item/tailor_carrier.json'),{parent:'minecraft:item/generated',textures:{layer0:'living_villages:item/tailor_carrier'}});
  assert.deepEqual(fs.readFileSync(path.join(out,'assets/living_villages/textures/item/tailor_carrier.png')),fs.readFileSync(carrierTexture));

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
  assert.deepEqual(Object.keys(json('assets/living_villages/blockstates/item_pipe.json').variants).sort(),['axis=x,bend=0','axis=y,bend=0','axis=z,bend=0',...Array.from({length:12},(_,i)=>'bend='+(i+1))].sort());
  assert.deepEqual(Object.keys(json('assets/living_villages/blockstates/light_paver.json').variants).sort(),['down','east','north','south','up','west'].map(f=>'facing='+f).sort());
  for(const id of ['item_pipe','quarry','quarry_frame','item_pump']){
   assert.equal(json('data/living_villages/recipe/'+id+'.json').result.id,'living_villages:'+id);
   assert.equal(json('data/living_villages/loot_table/blocks/'+id+'.json').pools[0].entries[0].name,'living_villages:'+id);
  }
  for(let tier=2;tier<=8;tier++) {
   const id='item_pump_tier'+tier,r=read('living_villages_bp/recipes/pump_tier'+tier+'.json')['minecraft:recipe_shaped'];
   const native=json('data/living_villages/recipe/'+id+'.json');assert.deepEqual(native.pattern,r.pattern);assert.deepEqual(native.key,r.key);assert.deepEqual(native.result,{id:r.result.item,count:1});
   assert.equal(json('data/living_villages/loot_table/blocks/'+id+'.json').pools[0].entries[0].name,r.result.item);
   assert.equal(Object.keys(json('assets/living_villages/blockstates/'+id+'.json').variants).length,24);
  }
  assert.equal(json('data/living_villages/recipe/item_pipe.json').result.count,16);
  for(const file of textures)assert.deepEqual(fs.readFileSync(path.join(out,'assets/living_villages/textures/entity/workers',file)),fs.readFileSync(path.join(workers,file)));
  // World-only Hostile outputs share the same writer as every Pump tier.
  // These behavior assertions supplement the complete tree/hash comparison above.
  for(const id of ['hostile_spawn_site','victory_monument']) {
   assert.equal(json('assets/living_villages/models/item/'+id+'.json').parent,'living_villages:block/'+id);
   assert.equal(json('assets/living_villages/blockstates/'+id+'.json').variants[''].model,'living_villages:block/'+id);
   assert.deepEqual(json('data/living_villages/loot_table/blocks/'+id+'.json').pools,[]);
  }
  assert.equal(json('assets/living_villages/models/block/hostile_spawn_site.json').textures.all,'minecraft:block/crying_obsidian');
  assert.equal(json('assets/living_villages/models/block/victory_monument.json').elements.length,3);
  assert.equal(json('assets/living_villages/lang/en_us.json')['block.living_villages.victory_monument'],'Permanent Victory Monument');
  passed=true;
 }finally{
  if(passed)fs.rmSync(root,{recursive:true,force:true});
  else console.error('Retained failed native asset exporter fixture: '+root);
 }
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

test('Pump tier recipes: exact native supplies and prior-tier quantities output exactly one self-dropping distinguishable pump',async()=>{
 const {PUMP_IDS,PUMP_SPEEDS,PUMP_MATERIALS}=await import('../packs/living_villages_bp/scripts/pump-tiers.js');
 const expected=[{'minecraft:piston':1,'minecraft:redstone':2,'minecraft:iron_ingot':6},
 {'living_villages:item_pump':1,'minecraft:iron_ingot':4,'minecraft:redstone':4},
 {'living_villages:item_pump_tier2':1,'minecraft:iron_block':8},
 {'living_villages:item_pump_tier3':1,'minecraft:gold_ingot':4,'minecraft:redstone':4},
 {'living_villages:item_pump_tier4':1,'minecraft:gold_block':8},
 {'living_villages:item_pump_tier5':1,'minecraft:diamond':4,'minecraft:redstone':4},
 {'living_villages:item_pump_tier6':1,'minecraft:diamond_block':8},
 {'living_villages:item_pump_tier7':4}];
 for(const [i,id] of PUMP_IDS.entries()) {
  const name=id.split(':')[1],r=read('living_villages_bp/recipes/'+(i?'pump_tier'+(i+1):'pump')+'.json')['minecraft:recipe_shaped'],actual={};
  for(const symbol of r.pattern.join(''))if(symbol!==' '){const key=r.key[symbol].item;actual[key]=(actual[key]??0)+1;}
  assert.deepEqual(actual,expected[i]);assert.deepEqual(r.result,{item:id,count:1});assert.deepEqual(r.tags,['crafting_table']);
  const b=read('living_villages_bp/blocks/'+name+'.json')['minecraft:block'];
  assert(b.components['minecraft:display_name'].includes(`Tier ${i+1}`));assert(b.components['minecraft:display_name'].includes(`${PUMP_SPEEDS[i]} blocks/s`));
  assert.equal(b.components['minecraft:material_instances'].body.texture,PUMP_MATERIALS[i]);assert.equal(b.permutations.length,24);
  assert.equal(read('living_villages_bp/loot_tables/blocks/'+name+'.json').pools[0].entries[0].name,id);
  for(const d of Object.keys(DIRECTIONS))assert.equal(javaBlock(id,{'living_villages:direction':d}),id+'[facing='+d+']');
 }
 assert.equal(new Set(PUMP_MATERIALS).size,8);
});

test('Pump packet tracer: visible beside opaque pipes without adding another item owner',()=>{
 const entity=read('living_villages_rp/entity/pump_packet.entity.json')['minecraft:client_entity'].description;
 assert.equal(entity.geometry.default,'geometry.living_villages.pump_packet');assert.equal(entity.textures.default,'textures/blocks/gold_block');
 const cube=read('living_villages_rp/models/entity/pump_packet.geo.json')['minecraft:geometry'][0].bones[0].cubes[0];
 assert.deepEqual(cube.origin,[4,4,4]);assert.deepEqual(cube.size,[2,2,2]); // Outside each pipe's 3-pixel perpendicular radius.
 const carrier=read('living_villages_bp/entities/pump_packet.json')['minecraft:entity'].components;
 assert.equal(carrier['minecraft:inventory'].inventory_size,2);assert.equal(carrier['minecraft:inventory'].private,true);assert.equal(carrier['minecraft:inventory'].can_be_siphoned_from,false);
});

test('Native elapsed fixture source guard keeps automatic scheduling separate from manual custody checks',()=>{
 const source=fs.readFileSync(new URL('../java/src/gametest/java/com/humor4fun/livingvillages/PumpTierGameTests.java',import.meta.url),'utf8');
 const elapsed=source.slice(source.indexOf('  public void automaticProductionTravelMeasuresAllEightRatesAcrossElapsedWorldTicks'),source.indexOf('  private static NbtCompound record('));
 assert(elapsed.includes('int[] expectedSpeeds = {1, 2, 3, 5, 6, 8, 10, 15}'));
 assert.equal((elapsed.match(/c\.runAtTick\(/g)??[]).length,1);
 assert(elapsed.includes('for (int sample = 1; sample <= 560; sample++)'));
 assert(!/\.tick\(|\.cycle\(|\.teleport\(|\.setPosition\(|PumpPackets\.(step|inject|carrier|flushCompleted)\(/.test(elapsed),'Observers must not drive the machinery or carrier');
 assert(!/runAtEveryTick\(|waitAndRun\(/.test(elapsed),'No callback-map mutation from an executing observer');
 assert(elapsed.includes('now - started'));assert(elapsed.includes('now - boundary'));
 assert(elapsed.includes('elapsed == 40'));assert(elapsed.includes('elapsed == 20'));
 assert(elapsed.includes('p.getX() - position.x - displacement'));
 assert(elapsed.includes('p == carrier'));assert(elapsed.includes('ItemStack.areEqual(p.item, expected)'));
 assert(source.includes('nativeTickTravelPinnedTierReloadWaitMergeAndReturnConserveComponents'));
 // This guard checks fixture structure only; an admitted real server run must
 // earn the elapsed-time/production-scheduling evidence.
});

test('Native fresh projection source guard hydrates captured WAL before spawn without moving custody boundaries',()=>{
 const source=fs.readFileSync(new URL('../java/src/main/java/com/humor4fun/livingvillages/DurablePumpPackets.java',import.meta.url),'utf8');
 const inject=source.slice(source.indexOf('  static void inject('),source.indexOf('  static PumpPacketEntity carrier('));
 const boundaries=['PacketJournal.checkpoint(w);','source.inventory().removeStack(source.index(), 1)','source.inventory().markDirty();','receipt(w, source.pos(), key(r, "extract"), true);','hydrate(w, r, p);','w.spawnEntity(p)'];
 let previous=-1;for(const boundary of boundaries){const position=inject.indexOf(boundary);assert(position>previous,boundary+' must retain write-ahead/debit/receipt/hydration/spawn order');previous=position;}
 const tests=fs.readFileSync(new URL('../java/src/gametest/java/com/humor4fun/livingvillages/PumpTierGameTests.java',import.meta.url),'utf8');
 assert(tests.includes('freshLiveProjectionMatchesCapturedWalBeforeFirstTickAcrossTierSwitchAndReload'));
 assert(tests.includes('c.assertEquals(returning.tier,newTier,"Next item adopts new tier");returning.tick();'));
 // Structural regression guard only. Native coherence still needs the admitted server test.
});
