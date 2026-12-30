import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {caravanFixtures} from '../tools/java/caravan-parity.mjs';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {seedFor,chestCount,cargoPool,cargoSlot,CARAVAN,ROSTER} from '../packs/living_villages_bp/scripts/caravans.js';

test('Native convoy export derives existing Bedrock limits, roles and actual specialist trades',()=>{
 const f=caravanFixtures();assert.deepEqual(f.limits,CARAVAN);assert.deepEqual(f.roster,ROSTER);
 for(const [role,file] of Object.entries({trader:'caravan',farmer:'jobs/farmer',blacksmith:'jobs/blacksmith'})) {
  const original=JSON.parse(fs.readFileSync(new URL('../packs/living_villages_bp/trading/'+file+'.json',import.meta.url)));
  assert.deepEqual(f.trades[role],original.tiers.flatMap(t=>t.trades));
  for(const offer of f.trades[role]) {assert.equal(offer.wants.length,1);assert.equal(offer.gives.length,1);}
 }
 for(const id of f.appearances) for(const prefix of ['', 'raider_'])
  assert(fs.existsSync(new URL('../packs/living_villages_rp/textures/entity/workers/'+prefix+id+'.png',import.meta.url)));
});


test('Native recipe vectors are derived from each actual Bedrock palette and all bag boundaries',()=>{
 const f=caravanFixtures();assert.deepEqual(f.palettes,PALETTES);
 assert.equal(f.recipeVectors.length,Object.keys(PALETTES).length);
 for(const v of f.recipeVectors){
  assert.equal(v.seed,seedFor(v.id));assert.equal(v.bags,chestCount(v.seed));assert.deepEqual(v.pool,cargoPool(v.palette));
  assert.deepEqual(v.slots.map(s=>[s.bag,s.slot]),[[0,0],[0,26],[1,0],[4,26]]);
  for(const s of v.slots)assert.deepEqual(s.cargo,cargoSlot({version:1,seed:v.seed,pool:v.pool},s.bag,s.slot));
 }
});


test('Existing cargo recipe retains first occurrence when native palette inputs collide',()=>{
 const tail=['minecraft:coal','minecraft:wheat','minecraft:bread','minecraft:carrot',
  'minecraft:potato','minecraft:white_wool','minecraft:iron_ingot','minecraft:leather','minecraft:paper'];
 const palette={wood:'oak',base:'minecraft:cobblestone',local:{timber:'foreign:log'}};
 assert.deepEqual(cargoPool(palette),['foreign:log','minecraft:cobblestone',...tail]);
 assert.deepEqual(cargoPool({...palette,base:'foreign:stone'}),
  ['foreign:log','foreign:stone','minecraft:cobblestone',...tail]);
 assert.deepEqual(cargoPool({...palette,local:{timber:'minecraft:cobblestone'}}),
  ['minecraft:cobblestone',...tail]);
});
