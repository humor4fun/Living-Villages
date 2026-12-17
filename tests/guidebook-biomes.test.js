import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {facts,buildingIllustrationModel,sha} from '../tools/guidebook/data.mjs';
import {illustrationSources,sourceTheme,sceneIllustrations} from '../tools/guidebook/render-catalog.mjs';
import {illustrationHelpers,verifyIllustrationBadges,verifyBiomeComparison} from '../tools/guidebook/illustrations.mjs';
import {showcaseModels} from '../tools/guidebook/render-scenes.mjs';
import {themePalette} from '../tools/guidebook/render-themes.mjs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {paletteForFaction} from '../packs/living_villages_bp/scripts/pillager-style.js';
import {bridgeSection,bridgePierSection} from '../packs/living_villages_bp/scripts/bridge-geometry.js';
const F=facts(),sources=illustrationSources(F);
let generated;
function guide(){return generated??=JSON.parse(execFileSync(process.execPath,['--input-type=module','-e',`process.argv=[process.execPath,'tools/guidebook/generate.mjs','--source-only'];console.log=()=>{};const {html,manifest}=await import('./tools/guidebook/generate.mjs');process.stdout.write(JSON.stringify({html,manifest}));`],{encoding:'utf8',maxBuffer:20*1024*1024}));}
test('Biome guide: one authored page includes all twelve palettes and the native faction comparison',()=>{
 const {html,manifest}=guide();verifyBiomeComparison(F,html,manifest.pages);
 const audit=verifyIllustrationBadges(F,html,manifest.illustrations);assert(audit.images>100);
 assert(!manifest.pages.some(p=>p.id.startsWith('biome-showcase-')));
 for(const id of ['cover','editions','streetlights','street-decorations','infrastructure-upgrades','paver-orientation'])assert(html.includes('id="'+id+'"'));
 assert.throws(()=>verifyBiomeComparison(F,html,[...manifest.pages,{id:'extra-biome-page',topic:'biomes'}]),/one authored page/);
});
test('Biome badges: missing, forged and generic labels fail, including repeated site images',()=>{
 const {html,manifest}=guide();
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('data-biome="plains"','data-biome="desert"'),manifest.illustrations),/Wrong illustration theme/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('<span class="biome-badge">Plains</span>',''),manifest.illustrations),/visible biome badge/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('data-source-biome="minecraft:plains"','data-source-biome="minecraft:desert"'),manifest.illustrations),/Wrong saved source biome/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('<figure class="person">','<figure class="person"><span class="biome-badge">Plains</span>'),manifest.illustrations),/generic blocks or portraits/);
 const {fig}=illustrationHelpers(F,s=>String(s));for(const file of ['block--quarry.png','paver--south.png','person--builder.png','ingredient--iron_ingot.png'])assert(!fig(file,'Generic').includes('biome-badge'));
 assert.throws(()=>fig('unknown-landscape.png','Unregistered'),/Register guide illustration/);
 assert.throws(()=>verifyIllustrationBadges(F,html,manifest.illustrations.slice(1)),/metadata synchronized/);
});
test('Pillager comparison: model cells and native block states come from the same cottage layout',()=>{
 const friendly=sources.find(s=>s.key==='cottage--parlor'),hostile=sources.find(s=>s.key==='cottage--pillager');
 for(const source of [friendly,hostile]){
  const model=buildingIllustrationModel(source),palette=paletteForFaction(themePalette(sourceTheme(source.theme)),source.faction),native=blueprint(source.family,source.variant,palette,0,3);
  assert.equal(model.biome,'minecraft:plains');assert.equal(model.theme,'plains');
  assert.deepEqual(model.blocks,native.blocks.filter(b=>b.type!=='minecraft:air').map(b=>[b.x,b.y,b.z,b.type,b.states??{}]));
  assert(model.blocks.length>100);assert(!model.type,'Use the native textured block renderer');
 }
 assert.notDeepEqual(buildingIllustrationModel(friendly).blocks,buildingIllustrationModel(hostile).blocks);
 const materials=new Set(buildingIllustrationModel(hostile).blocks.map(b=>b[3]));for(const id of ['minecraft:gray_carpet','minecraft:iron_bars','minecraft:web','living_villages:pillager_standard'])assert(materials.has(id),'Keep native faction detail '+id);
});
test('Site render recipes: each scene has truthful biome metadata and bridges retain every native cell/state',()=>{
 const models=new Map([...showcaseModels()].map(m=>[m.key,m]));
 assert.deepEqual([...models.keys()].sort(),sceneIllustrations(F.streetDesigns).map(s=>s.key).sort());
 for(const source of sceneIllustrations(F.streetDesigns)){const model=models.get(source.key);assert.equal(model.theme,source.theme);assert.equal(model.biome,source.biome);}
 for(const [key,deep] of [['bridge--ocean',false],['bridge--ravine',true],['bridge--pillager',false]]){
  const model=models.get(key),palette=paletteForFaction(themePalette(sourceTheme(model.theme)),model.faction),b={from:{x:0,y:64,z:0},to:{x:64,y:64,z:0},direction:1,length:64,piers:{},palette,faction:model.faction};
  for(let n=0;n<=64;n++)if(bridgePierSection(b,n))b.piers[n]=deep&&n!==0&&n!==64?[null,null]:[n===0||n===64?62:31,n===0||n===64?62:31];
  const cells=new Map(model.blocks.map(b=>[b.slice(0,3).join(','),b.slice(3)]));
  for(let n=0;n<=64;n++)for(const op of bridgeSection(b,n))assert.deepEqual(cells.get([op.at.x,op.at.y-31,op.at.z+4].join(',')),[op.after[0],op.after[1]??{}],key+': context must not overwrite native bridge cells');
 }
});
test('Cutaway rendering preserves cached full blueprints across full-cutaway-full calls',()=>{
 for(const source of sources.filter(s=>s.cutaway)){
  const full={...source,key:source.key+'--full-probe',cutaway:undefined};
  const palette=paletteForFaction(themePalette(sourceTheme(source.theme)),source.faction);
  const cached=blueprint(source.family,source.variant,palette,0,3),originalBlocks=cached.blocks;
  const before=buildingIllustrationModel(full),cutaway=buildingIllustrationModel(source),after=buildingIllustrationModel(full);
  assert(cutaway.blocks.length<before.blocks.length,'Cutaway should actually crop '+source.key);
  assert.equal(cached.blocks===originalBlocks,true,'Do not replace the shared cached block array: '+source.key);
  assert.equal(sha(JSON.stringify(after)),sha(JSON.stringify(before)),'Full render must remain identical after '+source.key);
 }
});

test('Public works illustrations bind the real reinforced armory and all three site images to saved source badges',()=>{
 const source=sources.find(s=>s.key==='armory--reinforced');assert(source);
 assert.equal(source.family,'armory');assert.equal(source.variant,'reinforced');assert.equal(source.faction,'friendly');
 assert(F.buildings.find(b=>b.id==='armory').variants.some(v=>v.id===source.variant));
 const palette=paletteForFaction(themePalette(sourceTheme(source.theme)),source.faction);
 const actual=blueprint('armory','reinforced',palette,0,3),model=buildingIllustrationModel(source);
 assert.deepEqual([model.width,model.depth,model.height],[actual.width,actual.depth,actual.height]);
 assert.deepEqual(model.blocks,actual.blocks.filter(b=>b.type!=='minecraft:air').map(b=>[b.x,b.y,b.z,b.type,b.states??{}]));
 assert.notDeepEqual(model.blocks,buildingIllustrationModel(sources.find(s=>s.key==='armory--storehouse')).blocks,'Never alias the different equipment-store model');
 const {html,manifest}=guide();
 for(const [page,keys] of [['commands-java-public-spaces',['armory--reinforced','streetscape--crook']],['commands-java-public-furnishings',['streetscape--bench']]]){
  const body=html.match(new RegExp('<article\\b[^>]*id="'+page+'"[^>]*>([\\s\\S]*?)</article>'))?.[1];assert(body,page);
  for(const key of keys){assert(body.includes('data-render-key="'+key+'"'),key);assert(body.includes('assets/'+key+'.png'),key);}
 }
 verifyIllustrationBadges(F,html,manifest.illustrations);
});
