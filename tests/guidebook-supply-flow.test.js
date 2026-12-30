import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {createHash} from 'node:crypto';
import {SUPPLY_FLOW,supplyFlowModel} from '../tools/guidebook/supply-flow.mjs';
import {sceneIllustrations,sourceTheme} from '../tools/guidebook/render-catalog.mjs';
import {showcaseModels} from '../tools/guidebook/render-scenes.mjs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {themePalette} from '../tools/guidebook/render-themes.mjs';
import {facts,renderSourcePaths} from '../tools/guidebook/data.mjs';
import {illustrationHelpers} from '../tools/guidebook/illustrations.mjs';
import {mechanics} from '../guidebook/content.mjs';
const source=sceneIllustrations([]).find(s=>s.key==='scene--supply-flow');

test('Funding scene retains both complete native cottages, including states, and grays only the next-house slice',()=>{
 const model=supplyFlowModel(source),house=blueprint('cottage','parlor',themePalette(sourceTheme(source.theme)),0,3);
 const count=house.blocks.filter(b=>b.type!=='minecraft:air').length;
 for(const [i,offset] of [SUPPLY_FLOW.first,SUPPLY_FLOW.second].entries()){
  assert.deepEqual(model.blocks.slice(i*count,(i+1)*count),house.blocks.filter(b=>b.type!=='minecraft:air').map(b=>[b.x+offset[0],b.y,b.z,b.type,b.states??{}]));
 }
 const gray=new Set(model.grayBlocks.map(String));
 assert(gray.size>0&&gray.size<count);
 for(const b of model.blocks.slice(0,2*count))assert.equal(gray.has(String(b.slice(0,3))),b[0]>=SUPPLY_FLOW.second[0]+Math.ceil(house.width*.4));
 assert.deepEqual(model.funding,{illustrative:true,percent:40});
 assert(model.blocks.some(b=>b[3]==='minecraft:oak_log'&&b[0]<9));
 assert(model.blocks.some(b=>b[3]==='minecraft:cobblestone'&&b[0]<9));
 assert(model.blocks.some(b=>b[0]>30&&b[0]<36));
 assert(!model.blocks.some(b=>b[0]<17&&/chest|barrel/.test(b[3])),'No source chest implies automatic collection');
});
test('Funding recipe camera, dimensions and native hopper are serialized inputs; cover model is unchanged',()=>{
 const models=[...showcaseModels()],model=models.find(m=>m.key===source.key);
 assert.deepEqual(model.camera,[-.25,1,2]);assert.deepEqual(model.size,[1800,760]);
 assert.deepEqual(model.props,[{kind:'hopper',position:[9,0,8],scale:3}]);
 const digest=m=>createHash('sha256').update(JSON.stringify(m)).digest('hex');
 assert.notEqual(digest(model),digest({...model,camera:[1,1,1]}));
 assert.equal(digest(models.find(m=>m.key==='scene--village')),'acba1d97dbaecc11f37d59e4be403effafe9f19ae96eabcd7c0f586290efe07a');
 // Issue35 intentionally adds one upgrade barrel and the operational assembly.
 // Assert that exact delta, then retain the original whole-collection golden.
 const quarry=models.find(m=>m.key==='scene--quarry');
 assert.deepEqual(quarry.blocks.filter(b=>b[3]==='minecraft:barrel'),[[3,1,8,'minecraft:barrel',{}]]);
 assert.deepEqual(quarry.entities,[
  ...Array.from({length:5},(_,i)=>({kind:'quarry_beam',position:[5.5+i,2.25,5.5]})),
  ...Array.from({length:4},(_,i)=>({kind:'quarry_arm',position:[7.5,-2+i,5.5]})),
  {kind:'quarry_drill',position:[7.5,-2.5,5.5]},
  {kind:'quarry_load',position:[7.5,.25,5.5]},
  {kind:'resident',role:'quarry_operator',position:[12,1,5]}
 ]);
 const additions=new Set([source.key,'scene--explorer-trail','scene--builder-road']);
 const originalScenes=models.filter(m=>!additions.has(m.key)).map(m=>m===quarry?{...m,blocks:m.blocks.filter(b=>b[3]!=='minecraft:barrel'),entities:[m.entities.at(-1)]}:m);
 assert.equal(digest(originalScenes),'4270b1753dcc5a51231eea149be46998218030f30a0164d11f88f5f17f62c14b','Every original scene recipe, including the quarry terrain, frame, stores and operator, remains byte-identical after removing the explicitly asserted issue35 additions');
 for(const path of ['tools/guidebook/supply-flow.mjs','tools/guidebook/render_scene.py'])assert(renderSourcePaths().includes(path));
 const lock=JSON.parse(fs.readFileSync('tools/guidebook/render-assets.lock.json'));
 for(const alias of ['hopper_top','hopper_inside','hopper_outside']){
  assert(lock.terrain_aliases.includes(alias));
  const asset=lock.assets.find(a=>a.path===`resource_pack/textures/blocks/${alias}.png`);
  assert(asset,'Pin the native texture bytes, not just the atlas alias');
  assert.match(asset.blob,/^[a-f0-9]{40}$/);assert.match(asset.sha256,/^[a-f0-9]{64}$/);
 }
});
test('Commission page explains explicit delivery, carried shared credit and separate worker goods in selectable labels',()=>{
 const F=facts(),h=String,U=new Proxy({h,fig:illustrationHelpers(F,h).fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png'},{get:(t,k)=>t[k]??(()=> '')});
 const page=mechanics(F,U).find(p=>p.id==='builder');
 assert(page.body.includes('data-render-key="scene--supply-flow"'));
 for(const label of SUPPLY_FLOW.labels)assert(page.body.includes(`<b>${label}</b>`));
 for(const text of ['40% funded — illustrative','from your inventory','Everyone shares','unused credit carries','Deliveries stop at the current request','not automatic chest collection','not construction order','each requested material','goods physically made and carried','freely accessible'])assert(page.body.includes(text),text);
 const css=fs.readFileSync('guidebook/showcase.css','utf8');
 assert(css.includes('#builder .supply-flow'));assert(css.includes('font-size:12px'));assert(css.includes('print-color-adjust:exact'));
});
