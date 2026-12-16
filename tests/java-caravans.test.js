import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {caravanFixtures} from '../tools/java/caravan-parity.mjs';
import {CARAVAN,ROSTER} from '../packs/living_villages_bp/scripts/caravans.js';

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
