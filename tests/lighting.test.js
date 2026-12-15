import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {LIGHT_PAVER,LIGHT_TARGET,lightField,spawnSurfaces} from '../packs/living_villages_bp/scripts/lighting.js';
import {createSettlementLighting,lightingBounds} from '../packs/living_villages_bp/scripts/settlement-lighting.js';
import {blueprint,isBuildableGround} from '../packs/living_villages_bp/scripts/blueprints.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {paletteForFaction} from '../packs/living_villages_bp/scripts/pillager-style.js';
import {localPalette} from '../packs/living_villages_bp/scripts/local-materials.js';
import {billOfMaterials} from '../packs/living_villages_bp/scripts/economy.js';
import {permutation} from './fixtures.mjs';
const key=p=>`${p.x},${p.y},${p.z}`;
const finish=generator=>{let result;do{result=generator.next();}while(!result.done);return result.value;};
function fieldPlan(){const blocks=[];for(let x=0;x<9;x++)for(let y=0;y<5;y++)for(let z=0;z<3;z++)blocks.push({x,y,z,type:'minecraft:air',states:{}});return {width:9,height:5,depth:3,blocks};}
test('Lighting physics: block-light attenuation works without any skylight, and opaque walls block it',()=>{
 const p=fieldPlan();p.blocks.find(b=>b.x===1&&b.y===1&&b.z===1).type=LIGHT_PAVER;let f=lightField(p);assert.equal(f.at({x:1,y:2,z:1}),14);assert.equal(f.at({x:7,y:2,z:1}),8);
 for(const b of p.blocks)if(b.x===4)b.type='minecraft:stone_bricks';f=lightField(p);assert.equal(f.at({x:4,y:1,z:1}),0);assert.equal(f.at({x:5,y:1,z:1}),3,'Only the longer path over the wall contributes');
});
test('Lighting geometry: new roofs, awnings, rooms, yards and built water features remain above the darkness target',()=>{
 for(const [id,v] of [['cottage','parlor'],['market','legacy'],['bathhouse','spa_court'],['mega_clock','mega_clock_heritage'],['mega_opera','mega_opera_heritage'],['castle','spiral_keep']])for(const faction of ['friendly','pillager']){
  const p=blueprint(id,v,paletteForFaction(PALETTES.taiga,faction),917,3),f=lightField(p);assert(p.lighting.lanterns+p.lighting.pavers>0);
  for(const at of spawnSurfaces(p))assert(f.at(at)>=LIGHT_TARGET,id+':'+faction+':'+key(at));
 }
 const palette=localPalette({...PALETTES.plains,id:'future:stone',wall:'future:stone',roof:'future:stone',base:'future:stone',stone:'future:stone',frame:'future:timber',costs:{'future:stone':{'minecraft:cobblestone':1},'future:timber':{logs:1}}},{biomeId:'future:land',at:{x:0,y:0,z:0},registered:true,samples:[]});
 const p=blueprint('cottage','parlor',palette,917,3),f=lightField(p);for(const at of spawnSurfaces(p))assert(f.at(at)>=LIGHT_TARGET,key(at));
});
function setup({unloaded,inventory,reserved=()=>false,surface='minecraft:grass_block',subsoil='minecraft:dirt',groundTypes=[]}={}){
 const blocks=new Map(),writes=[],jobs=[],v={id:'lighting_test',center:{x:0,y:64,z:0},initialized:true,completed:[],groundTypes};
 const get=p=>{if(unloaded?.(p))return;const value=()=>blocks.get(key(p))??permutation(p.y===63?surface:p.y<63?subsoil:'minecraft:air');return {location:{...p},get typeId(){return value().typeId;},get isSolid(){return value().typeId!=='minecraft:air';},get permutation(){return value();},getTags(){return [];},getComponent(){return inventory?.(p)?{}:undefined;},setPermutation(next){writes.push({...p});blocks.set(key(p),next);}};};
 const dimension={id:'minecraft:overworld',heightRange:{min:-64,max:320},getBlock:get,getTopmostBlock(p){return get({...p,y:63});},getLightLevel(){return 15;},getSkyLightLevel(){return 15;}};
 const world={getDimension(){return dimension;},getAllPlayers(){return [{location:{x:0,y:64,z:0},dimension}];}},system={runInterval(){},runJob(g){jobs.push(g);}};
 const lighting=createSettlementLighting({world,system,BlockPermutation:{resolve:permutation},getVillages:()=>[v],reserved});
 return {lighting,v,blocks,writes,jobs,dimension,bounds:{x0:-6,x1:5,z0:-6,z1:5}};
}
test('Settlement lighting: daytime sky brightness does not hide dark ground; repeated audits do not duplicate fixtures',()=>{
 const r=setup();let result;for(let n=0;n<8;n++){result=finish(r.lighting.patch(r.v,-6,-6,r.bounds,8));if(!result.retry)break;}
 assert(r.writes.length>0);assert(r.writes.length<20);for(const p of r.writes)assert(p.x>=-6&&p.x<=5&&p.z>=-6&&p.z<=5);
 const count=r.writes.length;assert.equal(finish(r.lighting.patch(r.v,-6,-6,r.bounds,8)).writes,0);assert.equal(r.writes.length,count);
});
test('Settlement lighting: unloaded samples, storage and reserved construction cells are never overwritten',()=>{
 const unloaded=setup({unloaded:p=>p.x===0&&p.z===0});finish(unloaded.lighting.patch(unloaded.v,-6,-6,unloaded.bounds,8));assert.equal(unloaded.writes.length,0);
 const r=setup({inventory:p=>p.x===-6,reserved:p=>p.x===-5});finish(r.lighting.patch(r.v,-6,-6,r.bounds,8));assert(!r.writes.some(p=>[-6,-5].includes(p.x)));
});
test('Settlement lighting: declared unknown-biome ground works above a different custom subsoil',()=>{
 const r=setup({surface:'future:meadow',subsoil:'future:loam',groundTypes:['future:meadow']});finish(r.lighting.patch(r.v,-6,-6,r.bounds,8));assert(r.writes.length>0);for(const p of r.writes)assert.equal(r.blocks.get(key(p)).typeId,LIGHT_PAVER);
});
test('Settlement lighting: edits made after sampling are preserved and pending construction pauses maintenance',()=>{
 const r=setup(),g=r.lighting.patch(r.v,-6,-6,r.bounds,8);for(let n=0;n<3;n++)g.next();r.blocks.set('-6,63,-6',permutation('minecraft:diamond_block'));finish(g);assert.equal(r.blocks.get('-6,63,-6').typeId,'minecraft:diamond_block');assert(!r.writes.some(p=>p.x===-6&&p.z===-6));
 r.v.pending={};r.lighting.tick();assert.equal(r.jobs.length,0);
});
test('Lighting boundaries include the village core and light pavers remain valid future building ground',()=>{
 const r=setup();assert.deepEqual(lightingBounds(r.v),{x0:-32,z0:-32,x1:32,z1:32});assert(isBuildableGround({typeId:LIGHT_PAVER}));
 const palette=localPalette(PALETTES.plains,{biomeId:'minecraft:plains',at:{x:0,y:0,z:0},samples:[{typeId:LIGHT_PAVER,surface:true,isSolid:true,tags:['living_villages:buildable_ground']},{typeId:'minecraft:grass_block',surface:true,isSolid:true}]});assert.notEqual(palette.local.ground,LIGHT_PAVER);
});
test('Light paver assets: full-height footing, emission, native loot and recipe are consistent',()=>{
 const block=JSON.parse(fs.readFileSync('packs/living_villages_bp/blocks/light_paver.json'))['minecraft:block'];assert.equal(block.components['minecraft:light_emission'],15);assert.equal(block.components['minecraft:collision_box'],true);
 const recipe=JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/light_paver.json'))['minecraft:recipe_shaped'];assert.equal(recipe.result.item,LIGHT_PAVER);assert.equal(recipe.result.count,16);
 assert.deepEqual(billOfMaterials({blocks:[{type:LIGHT_PAVER,amount:recipe.result.count}]}),{'minecraft:cobblestone':4,'minecraft:glowstone_dust':4});
 const loot=JSON.parse(fs.readFileSync('packs/living_villages_bp/loot_tables/blocks/light_paver.json'));assert.equal(loot.pools[0].entries[0].name,LIGHT_PAVER);
});
