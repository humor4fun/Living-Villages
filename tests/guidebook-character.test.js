import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {facts,buildingIllustrationModel,renderSourceBytes,sha} from '../tools/guidebook/data.mjs';
import {buildingIllustrations,sourceTheme} from '../tools/guidebook/render-catalog.mjs';
import {verifyArchitectureComparison,verifyIllustrationBadges} from '../tools/guidebook/illustrations.mjs';
import {themePalette} from '../tools/guidebook/render-themes.mjs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
const F=facts(),sources=buildingIllustrations(F),views=sources.filter(s=>s.key.startsWith('character--'));
test('Character plates export complete real designs and independent cameras without changing atlas views',()=>{
 assert.deepEqual(views.map(s=>s.family),['house_timber','house_modern']);
 for(const source of views){
  const model=buildingIllustrationModel(source),native=blueprint(source.family,'low',themePalette(sourceTheme(source.theme)),0,3);
  assert.deepEqual(model.blocks,native.blocks.filter(b=>b.type!=='minecraft:air').map(b=>[b.x,b.y,b.z,b.type,b.states??{}]));
  assert.deepEqual(model.camera,source.camera);assert.equal(model.biome,'minecraft:'+sourceTheme(source.theme).biome);
  const atlas=buildingIllustrationModel(sources.find(s=>s.key===source.family+'--low'));
  assert.equal(atlas.camera,undefined);assert.deepEqual(atlas.blocks,model.blocks);
 }
 const timber=buildingIllustrationModel(views[0]),modern=buildingIllustrationModel(views[1]);
 assert.deepEqual(timber.camera,[0,0,-1]); // normal to front facade; no elevation or yaw
 assert(modern.camera.every(n=>n!==0));assert(modern.width>timber.width);
 const cells=new Map(timber.blocks.map(b=>[b.slice(0,3).join(','),b[3]]));
 const palette=themePalette(sourceTheme(views[0].theme));
 for(let y=1;y<=3;y++)assert.equal(cells.get(`7,${y},4`),palette.local.timber);
 for(const y of [2,3,6,7])for(const x of [8,9])assert.match(modern.blocks.find(b=>b[0]===x&&b[1]===y&&b[2]===4)?.[3]??'',/^minecraft:glass(?:_pane)?$/);
 assert.notEqual(sha(JSON.stringify(timber.blocks)),sha(JSON.stringify(modern.blocks)));
});
test('Camera input participates in the authoritative serialized-model render fingerprint',()=>{
 const model=buildingIllustrationModel(views[0]),renderer=renderSourceBytes();
 const digest=m=>sha(Buffer.concat([renderer,Buffer.from(JSON.stringify(m)+'\n')]));
 assert.notEqual(digest(model),digest({...model,camera:[1,0,0]}));
 assert.equal(digest(model),digest(buildingIllustrationModel(views[0])));
 for(const camera of [[0,0,0],[0,1,0],[1,NaN,0],[1,0],[1,0,Infinity],'front'])assert.throws(()=>buildingIllustrationModel({...views[0],camera}),/Invalid illustration camera/);
});
test('Authored character page keeps both captions, saved biome badges and perpendicular view binding',()=>{
 const {html,manifest}=JSON.parse(execFileSync(process.execPath,['--input-type=module','-e',`process.argv=[process.execPath,'tools/guidebook/generate.mjs','--source-only'];console.log=()=>{};const {html,manifest}=await import('./tools/guidebook/generate.mjs');process.stdout.write(JSON.stringify({html,manifest}));`],{encoding:'utf8',maxBuffer:20*1024*1024}));
 verifyArchitectureComparison(F,html);verifyIllustrationBadges(F,html,manifest.illustrations);
 assert.throws(()=>verifyArchitectureComparison(F,html.replace('character--house_timber.png','house_timber--low.png')),/dedicated/);
 assert.throws(()=>verifyArchitectureComparison(F,html.replace('Perpendicular front elevation:','Front:')),/Describe both camera views/);
});
