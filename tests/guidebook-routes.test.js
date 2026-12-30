import test from 'node:test';
import fs from 'node:fs';
import assert from 'node:assert/strict';
import {showcaseModels} from '../tools/guidebook/render-scenes.mjs';
import {facts} from '../tools/guidebook/data.mjs';
import {illustrationHelpers} from '../tools/guidebook/illustrations.mjs';
import {mechanics} from '../guidebook/content.mjs';

test('Survey and paving scenes keep comparable framing, native workers and clear lanes',()=>{
 const scenes=new Map([...showcaseModels()].map(m=>[m.key,m]));
 const trail=scenes.get('scene--explorer-trail'),road=scenes.get('scene--builder-road');
 const skins=JSON.parse(fs.readFileSync('packs/living_villages_rp/entity/resident.entity.json'))['minecraft:client_entity'].description.textures;
 assert.deepEqual(trail.camera,road.camera);
 assert.deepEqual(trail.render,road.render);
 assert.equal(trail.render.crop,false);
 for(const [model,role,lanes,type] of [[trail,'explorer',[3],'minecraft:grass_path'],[road,'road_builder',[2,3,4],'minecraft:cobblestone']]){
  assert(fs.existsSync('packs/living_villages_rp/'+skins[role]+'.png'));
  assert.equal(model.biome,'minecraft:plains');
  assert.deepEqual(model.entities,[{kind:'resident',role,biome:'plains',position:[1.5,1,3.5]}]);
  for(let z=0;z<7;z++){
   const row=model.blocks.filter(b=>b[1]===0&&b[2]===z);
   assert.deepEqual(row.map(b=>b[3]),Array.from({length:7},(_,x)=>lanes.includes(x)?type:'minecraft:grass_block'));
  }
 }
 assert.deepEqual(trail.blocks.filter(b=>b[1]>0),[]);
 assert.deepEqual(road.blocks.filter(b=>b[1]>0),[[5,1,4,'minecraft:cobblestone',{}],[5,1,5,'minecraft:oak_log',{}]]);
});

test('Explorer instructions pair both widths with the right duties, editions and biome',()=>{
 const F=facts(),h=String;
 const U=new Proxy({h,fig:illustrationHelpers(F,h).fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png'},
  {get:(target,key)=>target[key]??(()=> '')});
 const page=mechanics(F,U).find(p=>p.id==='explorers-and-crews');
 assert.match(page.subtitle,/Bedrock and Java/);
 const figures=[...page.body.matchAll(/<figure.*?<\/figure>/gs)].map(match=>match[0]);
 assert.equal(figures.length,2);
 for(const figure of figures)assert.match(figure,/data-source-biome="minecraft:plains".*biome-badge">Plains</s);
 assert.match(figures[0],/scene--explorer-trail.png.*Explorer · one-block footpath.*existing path/s);
 assert.match(figures[1],/scene--builder-road.png.*Road Builder · three-block road.*cobblestone.*local logs in Bedrock.*oak logs in Java/s);
});
