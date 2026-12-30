import {insigniaExample} from '../guidebook/insignia.mjs';
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {inflateSync} from 'node:zlib';
import {INSIGNIA,BACK_PANEL} from '../tools/profession-insignia.mjs';
import {outfit} from '../tools/worker-outfits.mjs';
import {JOB_ORDER} from '../packs/living_villages_bp/scripts/jobs.js';
const read=p=>JSON.parse(fs.readFileSync(p));
function pixels(bytes){let idat=[];for(let o=8;o<bytes.length;){let n=bytes.readUInt32BE(o),t=bytes.toString('ascii',o+4,o+8);if(t==='IDAT')idat.push(bytes.subarray(o+8,o+8+n));o+=n+12;}const rows=inflateSync(Buffer.concat(idat));return (x,y)=>[...rows.subarray(y*257+1+x*4,y*257+5+x*4)];}
const root='packs/living_villages_rp/';
// Inspect the actual registered renderer pass, accepting ordinary Java formatting changes.
function javaClassBody(source,name){
 const match=new RegExp(String.raw`\bclass\s+${name}\b`).exec(source);assert(match,'Missing renderer class '+name);
 const start=source.indexOf('{',match.index);let depth=1,end=start+1;
 for(;depth&&end<source.length;end++){if(source[end]==='{')depth++;else if(source[end]==='}')depth--;}
 assert.equal(depth,0,'Unclosed renderer class '+name);return source.slice(start+1,end-1);
}
test('Back insignia: all 41 jobs, three standalone identities and five convoy positions have unique semantic silhouettes',()=>{
 assert.equal(Object.keys(INSIGNIA).length,49);
 assert.equal(new Set(Object.values(INSIGNIA).map(i=>i.rows.join(''))).size,49);
 for(const id of ['citizen',...JOB_ORDER,'builder','foreman','caravan_worker','caravan_trader','caravan_guard_crew','caravan_farmer','caravan_blacksmith']){
  const glyph=INSIGNIA[id];assert(glyph,id);assert.equal(glyph.rows.length,8);assert(glyph.rows.every(r=>/^[01]{6}$/.test(r)),id);
 }
});
test('Back insignia: actual PNG patch is confined to the outer robe south UV, never front, sides, head or limbs',()=>{
 // Mojang pinned models: outer robe origin [-4,6,-3], size [8,18,6], uv [0,38].
 const [u,v,w,h,d]=[0,38,8,18,6];const south={x:u+2*d+w,y:v+d,w,h};
 assert.deepEqual(south,{x:20,y:44,w:8,h:18});
 for(const [index,id] of ['citizen',...JOB_ORDER].entries())for(const rival of [false,true]){
  const actual=fs.readFileSync(root+'textures/entity/workers/'+(rival?'pillager_':'')+id+'.png');assert(actual.equals(outfit(index,rival)),id);
  const p=pixels(actual),glyph=INSIGNIA[id];
  for(let y=0;y<10;y++)for(let x=0;x<8;x++){
   const on=x>0&&x<7&&y>0&&y<9&&glyph.rows[y-1][x-1]==='1';
   assert.deepEqual(p(20+x,45+y),on?(rival?[226,235,240,255]:[255,235,151,255]):[18,22,29,255],id);
  }
  // Changing only the semantic glyph leaves every other texel untouched.
  const other=pixels(outfit(index,rival,id==='healer'?'baker':'healer'));
  for(let y=0;y<64;y++)for(let x=0;x<64;x++)if(x<20||x>=28||y<45||y>=55)assert.deepEqual(p(x,y),other(x,y),id);
 }
 assert(BACK_PANEL.y>=south.y&&BACK_PANEL.y+BACK_PANEL.height<=south.y+south.h);
});
test('Special identities and all caravan variant/cloak render paths select semantic textures without new numeric IDs',()=>{
 for(const [entity,mark] of [['builder','builder'],['pillager_builder','foreman']]){
  const d=read(root+'entity/'+entity+'.entity.json')['minecraft:client_entity'].description;
  assert.equal(d.textures.insignia,'textures/entity/workers/'+mark);assert(d.render_controllers.includes('controller.render.living_villages.special_insignia'));
 }
 const crew=read(root+'entity/caravan_crew.entity.json')['minecraft:client_entity'].description;
 const rc=read(root+'render_controllers/caravans.render_controllers.json').render_controllers;
 for(const [i,role] of ['worker','trader','guard','farmer','blacksmith'].entries()){
  const id='caravan_'+(role==='guard'?'guard_crew':role);assert.equal(crew.textures[role],'textures/entity/workers/'+id);
  assert.equal(crew.textures['raider_'+role],'textures/entity/workers/raider_'+id);
  assert.equal(rc['controller.render.living_villages.caravan_clothes'].arrays.textures['Array.raider_jobs'][i],'Texture.raider_'+role);
  const bare=pixels(fs.readFileSync(root+'textures/entity/workers/raider_'+id+'.png'));assert.equal(bare(20,45)[3],0,'No half-exposed duplicate under cloak');
  assert.equal(rc['controller.render.living_villages.caravan_cloak'].arrays.textures['Array.cloaks'][i],'Texture.cloak_'+role);
  const p=pixels(fs.readFileSync(root+'textures/entity/workers/cloak_'+id+'.png'));assert.deepEqual(p(20,45),[18,22,29,255]);
 }
 const cube=read(root+'models/entity/caravan_cloak.geo.json')['minecraft:geometry'][0].bones[0].cubes[0];
 assert.deepEqual(cube.uv.south,{uv:[20,44],uv_size:[8,12]});
 for(const face of ['north','east','west','up','down'])assert.deepEqual(cube.uv[face],{uv:[0,0],uv_size:[16,16]});
 const java=fs.readFileSync('java/src/main/java/com/humor4fun/livingvillages/client/VillageClient.java','utf8');
 assert(!/role\s*=\s*"carpenter"/.test(java));
 const passes=[
  ['WorkerOutfit',/renderModel\s*\(\s*getContextModel\s*\(\s*\)\s*,\s*outfitTexture\s*\(\s*role\s*,\s*hostile\s*\)\s*,\s*matrices\s*,\s*vertices\s*,\s*light\s*,\s*entity\s*,\s*-1\s*\)/],
  ['HostileWorkerOutfit',/renderModel\s*\(\s*getContextModel\s*\(\s*\)\s*,\s*outfitTexture\s*\(\s*entity\.role\s*\(\s*\)\s*,\s*true\s*\)\s*,\s*matrices\s*,\s*vertices\s*,\s*light\s*,\s*entity\s*,\s*-1\s*\)/],
  ['CompanyOutfit',/renderModel\s*\(\s*getContextModel\s*\(\s*\)\s*,\s*companyOutfitTexture\s*\(\s*crew\.role\s*\(\s*\)\s*,\s*crew\.pillagerCharter\s*\(\s*\)\s*\)\s*,\s*matrices\s*,\s*vertices\s*,\s*light\s*,\s*entity\s*,\s*-1\s*\)/]
 ];
 for(const [name,call]of passes){
  assert.match(java,new RegExp(String.raw`class\s+${name}\s+extends\s+FeatureRenderer`),'Typed outfit pass '+name);
  assert.match(javaClassBody(java,name),call,name+' must draw the actual context model with its semantic texture');
 }
 const company=javaClassBody(java,'CompanyRenderer').replace(/\s+/g,'');
 for(const pass of ['CompanyOutfit','CompanyCloak'])assert(company.includes('addFeature(new'+pass+'(this))'),'Register actual company '+pass);
 assert(!company.includes('getTexture(')||company.includes('returnsuper.getTexture(entity)'),'Retain native neutral base beneath transparent clothing');
 const cloak=javaClassBody(java,'CompanyCloak').replace(/\s+/g,'');
 assert(cloak.includes('!crew.pillagerCharter())return;'),'Cloak is restricted to charcoal charters');
 assert(cloak.includes('getContextModel().getPart().getChild("body").rotate(matrices)'),'Cloak follows the actual animated body');
 assert(cloak.includes('cloak.render(matrices,vertices.getBuffer(')&&cloak.includes('companyCloakTexture(crew.role())'),'Render semantic cloak texture as a real feature pass');
});

test('Guide source embeds actual front/back texture details for all identifiers',()=>{
 for(const id of Object.keys(INSIGNIA)){
  const html=insigniaExample(id);assert(html.includes('viewBox="6 44 8 18"'));assert(html.includes('viewBox="20 44 8 18"'));
  const bytes=fs.readFileSync(root+'textures/entity/workers/'+id+'.png').toString('base64');assert(html.includes(bytes));
 }
});

test('Native factions retain dedicated base skins and typed outfit passes with all hostile exports',()=>{
 const client=fs.readFileSync('java/src/main/java/com/humor4fun/livingvillages/client/VillageClient.java','utf8');
 for(const entity of ['PILLAGER_RESIDENT','PILLAGER_BUILDER'])assert(client.includes(`register(VillageEntities.${entity}, HostileWorkerRenderer::new)`));
 assert(client.includes('addFeature(new HostileWorkerOutfit(this))'));assert(client.includes('extends FeatureRenderer<WorkerEntity, HostileModel>'));
 assert(client.includes('outfitTexture(entity.role(), true)'));assert(client.includes('outfitTexture(role, hostile)'));assert(client.includes('return super.getTexture(entity)'));assert(client.includes('worker && worker.hostile()'));
 assert(client.includes('"textures/entity/illager/pillager.png"'));assert(client.includes('IllagerEntityModel.getTexturedModelData().createModel()'));
 assert(client.includes('role.equals("builder") ? "foreman" : "pillager_" + role'));
 const assets=fs.readFileSync('tools/java/assets.mjs','utf8');assert(!assets.includes("!f.startsWith('pillager_')"));
 for(const id of ['citizen',...JOB_ORDER]){
  const p=pixels(fs.readFileSync(root+'textures/entity/workers/pillager_'+id+'.png'));
  for(let y=8;y<20;y++)for(let x=8;x<16;x++)assert.equal(p(x,y)[3],0,id+' leaves native illager face exposed');
 }
});

test('Native asset export copies every actual friendly, hostile, special and caravan PNG byte-for-byte',async()=>{
 await import('../tools/java/assets.mjs?insignia-export');
 for(const file of fs.readdirSync(root+'textures/entity/workers').filter(f=>f.endsWith('.png'))){
  assert(fs.readFileSync(root+'textures/entity/workers/'+file).equals(fs.readFileSync('java/src/generated/resources/assets/living_villages/textures/entity/workers/'+file)),file);
 }
});
