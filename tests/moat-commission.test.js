import test from 'node:test';
import assert from 'node:assert/strict';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {canonicalMoatPlan,moatCommissionPlan,completedMoatClaim} from '../packs/living_villages_bp/scripts/moat-commission.js';
import {moatCellKey} from '../packs/living_villages_bp/scripts/moat-claims.js';
import {buildingMoatClaim} from '../packs/living_villages_bp/scripts/moat-controls.js';
import {PALETTES,validatePalette} from '../packs/living_villages_bp/scripts/palettes.js';
import {paletteForFaction} from '../packs/living_villages_bp/scripts/pillager-style.js';
for(const variant of ['water_ring_hall','garden_citadel','twin_bridge_refuge'])test(`Bedrock commission changes only final claimed basin cells: ${variant}`,()=>{
 const original=blueprint('moated_fortress',variant,null,79,3),before=structuredClone(original),managed=moatCommissionPlan(original,1);
 const claim=completedMoatClaim(managed,{x:12,y:80,z:20},'test:commission');assert.ok(claim);assert.equal(claim.migration,'commissioned-dry');
 const local=new Set(claim.cells.map(p=>moatCellKey({x:p.x-12,y:p.y-80,z:p.z-20})));
 assert.equal(managed.blocks.length,original.blocks.length);assert.deepEqual(original,before);
 for(let i=0;i<original.blocks.length;i++){
  const old=original.blocks[i],next=managed.blocks[i];
  if(local.has(moatCellKey(old))){assert.equal(next.type,'minecraft:air');assert.deepEqual(next.states,{});}
  else assert.equal(next,old); // All decorative fluids/bridges/fixtures retain exact authored objects.
 }
 assert.equal(moatCommissionPlan(original),original);assert.equal(moatCommissionPlan(original,0),original);
 assert.equal(completedMoatClaim(original,{x:0,y:0,z:0},'legacy'),null);
 const legacy=buildingMoatClaim({id:original.id,variant:original.variant,layoutSeed:79,decorVersion:3,origin:{x:12,y:80,z:20}});
 assert.equal(legacy.migration,'legacy-uncredited');assert.equal(legacy.fillableCount,claim.fillableCount);
 assert.throws(()=>moatCommissionPlan(original,2),/Unsupported/);
});
test('Main freezes new commission policy on both construction paths and preserves absent old pending version',async()=>{
 const {readFile}=await import('node:fs/promises'),source=await readFile(new URL('../packs/living_villages_bp/scripts/main.js',import.meta.url),'utf8');
 assert.equal((source.match(/moatControlsVersion:plan.moatControlsVersion\?\?0/g)??[]).length,2);
 assert.ok(source.includes('pending.moatControlsVersion??0'));assert.ok(source.includes('project.moatControlsVersion??1'));
 assert.ok(source.includes('building.moatClaim=moatClaim'));
});

test('Saved project projection preserves explicit legacy0/new1 and old pending remains unmodified',async()=>{
 const {createVillage,nextProject,parseState}=await import('../packs/living_villages_bp/scripts/domain.js');
 for(const version of [undefined,0,1]){
  const v=createVillage({x:0,y:80,z:0});v.initialized=true;
  v.project={id:'moated_fortress',variant:'water_ring_hall',layoutSeed:79,decorVersion:3,site:{x:12,y:80,z:20},...(version===undefined?{}:{moatControlsVersion:version})};
  assert.equal(nextProject(v).moatControlsVersion,version);
  const old=structuredClone(v),state=parseState(JSON.stringify({schema:6,villages:[v]}));
  assert.equal(state.villages[0].project.moatControlsVersion,version);assert.deepEqual(v,old);
  if(version!==undefined){v.project.moatControlsVersion=2;assert.throws(()=>parseState(JSON.stringify({schema:6,villages:[v]})),/moat commission/);}
 }
});

for(const [id,variant,decor] of [['cottage','legacy',0],['cottage','gable',1],['mega_eiffel','mega_eiffel_heritage',1]])test(`Moat commissioning leaves hostile non-moat construction untouched: ${id}:${variant}`,()=>{
 const palette=paletteForFaction(PALETTES.taiga,'pillager'),plan=blueprint(id,variant,palette,79,decor),before=structuredClone(plan);
 assert.equal(moatCommissionPlan(plan,1),plan,'Ordinary and away-time construction must keep its exact plan');
 assert.equal(moatCommissionPlan(plan,0),plan,'Saved version0 must not acquire managed cells');
 assert.equal(completedMoatClaim(plan,{x:12,y:80,z:20},'nonmoat'),null);
 assert.deepEqual(plan,before);assert.deepEqual(plan.palette,palette);
 assert(plan.standards.length>0,'Keep the real hostile fixture overlay');
 assert.throws(()=>blueprint(id,variant,{theme:'pillager_v1'},79,decor),/Invalid building palette/,'The blueprint palette contract must stay strict');
});

for(const variant of ['water_ring_hall','garden_citadel','twin_bridge_refuge'])test(`Hostile arid moat topology retains saved faction fixtures and legacy no-credit policy: ${variant}`,()=>{
 const palette=paletteForFaction({...PALETTES.mangrove,source:{biomeId:'test:arid',at:{x:12,y:80,z:20}},local:{version:1,timber:'minecraft:mangrove_log',ground:'minecraft:sand',foliage:null,flower:null,water:false}},'pillager');
 const plan=blueprint('moated_fortress',variant,palette,79,3),before=structuredClone(plan),canonical=canonicalMoatPlan(plan);
 assert.throws(()=>canonicalMoatPlan({...plan,palette:{theme:'pillager_v1'}}),/Invalid building palette/,'Do not reinterpret an invalid saved appearance as a valid canonical claim');
 validatePalette(canonical.palette);assert.equal(canonical.theme,'pillager_v1');assert(canonical.blocks.some(p=>p.type==='minecraft:water'));
 assert(!plan.blocks.some(p=>p.type==='minecraft:water'),'Keep the actual saved arid material policy');
 const managed=moatCommissionPlan(plan,1),origin={x:12,y:80,z:20},claim=completedMoatClaim(managed,origin,'hostile:commission');
 assert(claim.fillableCount>0,'Water suppression in the local palette must not erase canonical basin topology');
 const oldBuilding={id:plan.id,variant,layoutSeed:79,decorVersion:3,palette,origin};
 const legacy=buildingMoatClaim(oldBuilding);assert.equal(legacy.migration,'legacy-uncredited');assert.deepEqual(legacy.cells,claim.cells);
 const saved=JSON.parse(JSON.stringify({...oldBuilding,moatControlsVersion:1,moatClaim:claim}));assert.deepEqual(buildingMoatClaim(saved),claim);
 assert.equal(moatCommissionPlan(plan,0),plan);assert.equal(completedMoatClaim(plan,origin,'legacy'),null);
 const cells=new Set(claim.cells.map(p=>moatCellKey({x:p.x-origin.x,y:p.y-origin.y,z:p.z-origin.z})));
 for(let i=0;i<plan.blocks.length;i++)if(cells.has(moatCellKey(plan.blocks[i])))assert.equal(managed.blocks[i].type,'minecraft:air');else assert.equal(managed.blocks[i],plan.blocks[i]);
 assert.equal(managed.palette,plan.palette);assert.deepEqual(managed.palette,palette);assert.deepEqual(managed.standards,plan.standards);assert.deepEqual(plan,before);
});
