import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {factionParityFixtures} from '../tools/java/parity.mjs';
import {paletteForFaction} from '../packs/living_villages_bp/scripts/pillager-style.js';
import {nativeTemplate} from '../tools/java/template.mjs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {billOfMaterials} from '../packs/living_villages_bp/scripts/economy.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {postBlocks,postSupplies} from '../packs/living_villages_bp/scripts/infrastructure.js';
import {STREET_DESIGNS,streetDecoration} from '../packs/living_villages_bp/scripts/streetscape.js';
import {javaBlock,javaItem} from '../tools/java/block-map.mjs';

const generate=input=>JSON.parse(nativeTemplate(JSON.stringify(input)));
test('native reinforcement uses the full shared bill at ten percent, independent of construction credit',()=>{
 const input={id:'cottage',variant:'parlor',layoutSeed:42,decorVersion:3,palette:PALETTES.plains};
 const actual=generate(input),p=blueprint(input.id,input.variant,input.palette,42,3),bill=billOfMaterials(p);
 assert.deepEqual(actual.reinforcement.needs,Object.fromEntries(['logs','minecraft:cobblestone'].map(id=>[id,Math.floor((bill[id]??0)*.1+1e-8)]).filter(([,n])=>n>0)));
 assert.equal(actual.reinforcement.points,p.blocks.filter(b=>!['minecraft:air','minecraft:water','minecraft:flowing_water'].includes(b.type)).length);
 assert.deepEqual(generate(input),actual,'saved seed/palette reproduce the exact authored block identities');
});
for(const {id:design} of STREET_DESIGNS)test(`native ${design} shares real source-biome geometry and crafting costs`,()=>{
 const observations={biomeId:'example:granite_forest',at:{x:103,y:65,z:-77},samples:[
  {typeId:'minecraft:birch_log',isSolid:true},
  {typeId:'minecraft:granite',surface:true,isSolid:true},
  {typeId:'minecraft:grass_block',surface:true,isSolid:true},
  {typeId:'minecraft:birch_leaves',isSolid:false}
 ]};
 const input={mode:'public_furnishing',design,rotation:1,level:1,observations};
 const actual=generate(input),palette=actual.sourcePalette;
 assert.equal(palette.source.biomeId,observations.biomeId);
 assert.deepEqual(palette.source.at,observations.at);
 const post=['crook','twins','pagoda','beacon','pennant','garden'].includes(design);
 const raw=post?postBlocks({design,rotation:1,level:1,palette,origin:{x:0,y:0,z:0}}).map(b=>({...b,...b.at})):streetDecoration(design,palette,1).blocks;
 assert.deepEqual(actual.blocks,raw.map(b=>({x:b.x,y:b.y,z:b.z,state:javaBlock(b.type,b.states??{}),landscape:!!b.landscape})));
 const supplies=postSupplies(raw,{});
 assert.deepEqual(actual.inputs,supplies.inputs);
 assert.deepEqual(actual.outputs,supplies.outputs.map(i=>({...i,typeId:javaItem(i.typeId)})));
 assert.deepEqual(generate({...input,palette,observations:undefined}),actual,'saved source palette survives later worker movement');
 assert.ok(actual.blocks.length<=256);
});
test('post light upgrades change only supplied paver cells in the same saved design',()=>{
 const input={mode:'public_furnishing',design:'crook',palette:PALETTES.plains,level:1};
 const old=generate(input),up=generate({...input,level:2});
 const changed=up.blocks.filter(b=>!old.blocks.some(a=>a.x===b.x&&a.y===b.y&&a.z===b.z&&a.state===b.state));
 assert.ok(changed.length>0);
 assert.ok(changed.every(b=>b.state.startsWith('living_villages:light_paver')));
 assert.deepEqual(up.sourcePalette,old.sourcePalette);
});

// Preserve the pre-public-spaces hostile canonical building and verify every additive bill field.
test('hostile canonical Node bytes change only by the independently priced reinforcement extension',()=>{
 const input={id:'cottage',variant:'parlor',layoutSeed:42,faction:'pillager'};
 const actual=nativeTemplate(JSON.stringify(input)),parsed=JSON.parse(actual);
 const {reinforcement,...canonicalBuilding}=parsed;
 const hash=value=>createHash('sha256').update(value).digest('hex');
 assert.equal(hash(actual),'90ad039d3182f2370d606faa324eddb983971edb9fc56159ec2c174abb1c25c1');
 assert.equal(hash(JSON.stringify(canonicalBuilding)),'1ef346f1096d852bf4ccd6304691ad6a10ea9cb4069ce26d41b8190d1695e99b');
 const palette=paletteForFaction(PALETTES.plains,'pillager'),p=blueprint(input.id,input.variant,palette,input.layoutSeed,3),bill=billOfMaterials(p);
 assert.deepEqual(reinforcement,{
  points:p.blocks.filter(b=>!['minecraft:air','minecraft:water','minecraft:flowing_water'].includes(b.type)).length,
  needs:Object.fromEntries(['logs','minecraft:cobblestone'].map(id=>[id,Math.floor((bill[id]??0)*.1+1e-8)]).filter(([,n])=>n>0))
 });
 assert.deepEqual(reinforcement,{points:1519,needs:{logs:14,'minecraft:cobblestone':111}});
 const references=factionParityFixtures();assert.equal(references.length,2);
 for(const faction of ['pillager','friendly']){
  const exactInput=JSON.stringify({...input,faction}),reference=references.find(r=>r.input===exactInput);
  assert.ok(reference,'same exact input string, with no injected defaults or villageId');
  assert.equal(reference.output,nativeTemplate(exactInput));assert.equal(reference.sha256,hash(reference.output));
  const {reinforcement:cost,...building}=JSON.parse(reference.output);
  assert.equal(reference.canonicalBuildingSha256,hash(JSON.stringify(building)));
  const authored=blueprint(input.id,input.variant,paletteForFaction(PALETTES.plains,faction),input.layoutSeed,3),materials=billOfMaterials(authored);
  assert.deepEqual(reference.reinforcement,cost);
  assert.deepEqual(cost,{
   points:authored.blocks.filter(b=>!['minecraft:air','minecraft:water','minecraft:flowing_water'].includes(b.type)).length,
   needs:Object.fromEntries(['logs','minecraft:cobblestone'].map(id=>[id,Math.floor((materials[id]??0)*.1+1e-8)]).filter(([,n])=>n>0))
  });
 }
});
