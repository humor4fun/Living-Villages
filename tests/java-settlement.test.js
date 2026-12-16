import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {generatorSource} from '../tools/java/generator.mjs';
import {nativeTemplate} from '../tools/java/template.mjs';
import {blueprint,constructionOrder} from '../packs/living_villages_bp/scripts/blueprints.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {contributionCost} from '../packs/living_villages_bp/scripts/economy.js';
import {javaBlock} from '../tools/java/block-map.mjs';

const api=vm.runInNewContext(generatorSource(),{}, {timeout:5000});
const mappedNeeds=needs=>Object.fromEntries(Object.entries(needs).map(([id,n])=>[id==='logs'?'minecraft:oak_log':id==='wool'?'minecraft:white_wool':id,n]));
const fixtures=[
 ['cottage','parlor',0,'plains'],['cottage','parlor',4294967295,'desert'],
 ['house_chalet','cellar',42,'taiga'],['doctor','clinic',123,'cherry'],
 ['castle','spiral_palace_fort',4294967295,'badlands'],
 ['mega_stadium','mega_stadium_grand',17,'plains'],
 ['mega_chichen','mega_chichen_terraces',4294967295,'plains']
];
for(const [id,variant,layoutSeed,theme]of fixtures)test(`Java shared generator preserves ${id}/${variant} seed ${layoutSeed} and ${theme} bill/capacity`,()=>{
 const input={id,variant,layoutSeed,decorVersion:3,villageId:'parity-fixture',palette:PALETTES[theme],special:id.startsWith('mega_')};
 const generated=JSON.parse(api.nativeTemplate(JSON.stringify(input)));
 assert.deepEqual(generated,JSON.parse(nativeTemplate(JSON.stringify(input))),'linked and ES module execution agree');
 const p=blueprint(id,variant,input.palette,layoutSeed,3),cells=generated.blocks.map(([x,y,z,index])=>({x,y,z,state:generated.palette[index]}));
 assert.deepEqual(cells,constructionOrder(p.blocks).map(b=>({x:b.x,y:b.y,z:b.z,state:javaBlock(b.type,b.states??{})})));
 assert.deepEqual(generated.beds,p.beds);
 assert.deepEqual(generated.workplaces.map(j=>j.slot),workplacesFor({id,variant,layoutSeed,decorVersion:3}).map(j=>j.slot));
 assert.deepEqual(generated.needs,mappedNeeds(contributionCost(p,input.special)));
 assert.ok(JSON.stringify(generated).length<8*1024*1024);
});

test('Java creation seeds change interiors and saved JSON is deterministic across fresh contexts',()=>{
 const input={id:'cottage',variant:'parlor',layoutSeed:42};
 const first=api.nativeTemplate(JSON.stringify(input));
 const second=vm.runInNewContext(generatorSource()).nativeTemplate(JSON.stringify(input));
 assert.equal(first,second);
 assert.notDeepEqual(JSON.parse(first).rooms,JSON.parse(api.nativeTemplate(JSON.stringify({...input,layoutSeed:43}))).rooms);
 assert.throws(()=>api.nativeTemplate(JSON.stringify({...input,layoutSeed:-1})),/Invalid layout seed/);
});

test('Java observations use exact shared source palette and local bill, including unfamiliar biomes',()=>{
 for(const biomeId of ['minecraft:desert','example:crystal_forest']) {
  const observations={biomeId,at:{x:24,y:65,z:0},samples:[{typeId:'minecraft:granite',surface:true,isSolid:true,hasInventory:false},{typeId:'minecraft:birch_log'}]};
  const input={id:'cottage',variant:'parlor',layoutSeed:123,observations};
  const result=JSON.parse(api.nativeTemplate(JSON.stringify(input)));
  const p=blueprint(input.id,input.variant,result.sourcePalette,input.layoutSeed,3);
  assert.deepEqual(result.needs,mappedNeeds(contributionCost(p,false)));
  assert.equal(result.sourcePalette.source.biomeId,biomeId);
  assert.equal(result.sourcePalette.local.timber,'minecraft:birch_log');
 }
 assert.throws(()=>api.nativeTemplate(JSON.stringify({id:'cottage',variant:'parlor',layoutSeed:1,observations:{biomeId:'unknown:void',at:{x:0,y:0,z:0},samples:[]}})),/No supported local shell/);
});
