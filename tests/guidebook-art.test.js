import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {pathToFileURL} from 'node:url';
import {RENDER_THEMES,themeFor,themePalette} from '../tools/guidebook/render-themes.mjs';
import {CATALOG_VARIANTS,blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {facts,renderSourcePaths} from '../tools/guidebook/data.mjs';
import {showcaseModels} from '../tools/guidebook/render-scenes.mjs';
import {STREET_DESIGNS,streetDecoration} from '../packs/living_villages_bp/scripts/streetscape.js';
import {postBlocks} from '../packs/living_villages_bp/scripts/infrastructure.js';
import {authoredIllustrations,illustrationHelpers,verifyIllustrationBadges} from '../tools/guidebook/illustrations.mjs';
import {illustrationSources} from '../tools/guidebook/render-catalog.mjs';
import {mechanics} from '../guidebook/content.mjs';
import {ROOM_TYPES} from '../packs/living_villages_bp/scripts/room-catalog.js';
import {ROOM_SHOWCASE,roomDescription} from '../guidebook/rooms.mjs';
let millerGuide;
function millerGuideFixture(){
 if(!millerGuide){
  const F=facts(),art=illustrationHelpers(F,String),U=new Proxy({h:String,fig:art.fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png',steps:rows=>JSON.stringify(rows)},{get:(target,key)=>target[key]??(()=>'')});
  millerGuide={F,art,page:mechanics(F,U).find(p=>p.id==='miller-flour'),sources:illustrationSources(F)};
 }return millerGuide;
}
test('Miller schematic is registered, source-bound and used by the authored mechanics page',()=>{
 const entries=authoredIllustrations.filter(s=>s.key==='miller-flow');assert.equal(entries.length,1);
 assert.deepEqual(entries[0],{key:'miller-flow',file:'miller-flow.svg',source:'guidebook/assets/miller-flow.svg',kind:'schematic'});
 const paths=renderSourcePaths();assert.equal(paths.filter(p=>p===entries[0].source).length,1);
 const svg=fs.readFileSync(entries[0].source,'utf8');assert.match(svg,/^<svg/);for(const label of ['3 wheat','3 flour','1 bread','emergency wheat'])assert(svg.includes(label),label);
 const {F,page,sources}=millerGuideFixture();assert(page);assert.match(page.body,/data-diagram-key="miller-flow"/);assert.match(page.body,/Retain seeds and emergency wheat/);
 verifyIllustrationBadges(F,page.body,sources);
});
test('Miller schematic rejects missing registration, wrong suffix and missing source binding',async()=>{
 const {F,art,page,sources}=millerGuideFixture();
 assert.throws(()=>art.fig('miller-flow.png','Wrong file'),/registered authored illustration file/);
 assert.throws(()=>verifyIllustrationBadges(F,page.body.replace('data-diagram-key="miller-flow"',''),sources),/Missing authored illustration source binding/);
 // Mutate an isolated copy of the real registry module, retaining its actual
 // catalog dependency. The live checkout and registry remain unchanged.
 const source=fs.readFileSync(new URL('../tools/guidebook/illustrations.mjs',import.meta.url),'utf8');
 const missing=source.split('\n').filter(line=>!line.includes("key:'miller-flow'")).join('\n').replace("'./render-catalog.mjs'",JSON.stringify(new URL('../tools/guidebook/render-catalog.mjs',import.meta.url).href));
 assert.notEqual(missing,source);assert(!missing.includes("key:'miller-flow'"));
 const root=fs.mkdtempSync(path.join(os.tmpdir(),'living-villages-illustration-registry-'));
 try{
  const fixture=path.join(root,'illustrations.mjs');fs.writeFileSync(fixture,missing);
  const withoutMiller=await import(pathToFileURL(fixture).href);
  assert.deepEqual(withoutMiller.authoredIllustrations,authoredIllustrations.filter(s=>s.key!=='miller-flow'));
  assert.throws(()=>withoutMiller.verifyIllustrationBadges(F,page.body,sources),/Register guide illustration source miller-flow/);
 }finally{fs.rmSync(root,{recursive:true,force:true});}
 assert(!fs.existsSync(root));
 assert.throws(()=>art.fig('unregistered-miller.svg','Unknown'),/Register guide illustration source/);
});
test('Guidebook rooms: one page of four examples is pictured, with useful descriptions for every room',()=>{
 assert.equal(ROOM_SHOWCASE.length,Math.min(4,Object.keys(ROOM_TYPES).length));assert.equal(new Set(ROOM_SHOWCASE).size,ROOM_SHOWCASE.length);
 for(const id of ROOM_SHOWCASE)assert(ROOM_TYPES[id]);
 for(const r of Object.values(ROOM_TYPES)){assert(roomDescription(r)?.length>15);assert.notEqual(roomDescription(r),'Established room function');}
});
test('Street portraits retain every native furnishing block and state without a surrounding lawn',()=>{
 const models=new Map();for(const model of showcaseModels()){if(model.key==='streetscape--pillager')break;if(model.key.startsWith('streetscape--'))models.set(model.key,model);}
 assert.equal(models.size,STREET_DESIGNS.length);
 for(const [i,d] of STREET_DESIGNS.entries()){
  const theme=RENDER_THEMES[i%RENDER_THEMES.length],palette=themePalette(theme),model=models.get('streetscape--'+d.id);
  const blocks=d.group==='lamp'?postBlocks({design:d.id,palette,origin:{x:0,y:0,z:0},rotation:0,level:2}).map(b=>({...b.at,type:b.type,states:b.states})):streetDecoration(d.id,palette).blocks;
  assert.equal(model.theme,theme.id);
  assert.deepEqual(model.blocks,blocks.map(b=>[b.x,b.y,b.z,b.type,b.states??{}]),d.id+': preserve complete native geometry, with no presentation ground');
 }
});
test('Street cards show all designs once, with matching biome badges, Title Case names and shared instructions',()=>{
 const F=facts(),h=s=>String(s),U=new Proxy({h,fig:illustrationHelpers(F,h).fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png',callout:(title,text)=>`<aside><h3>${title}</h3><p>${text}</p></aside>`},{get:(target,key)=>target[key]??(()=>'')});
 const pages=mechanics(F,U).filter(p=>['streetlights','street-decorations'].includes(p.id)),html=pages.map(p=>p.body).join('');
 for(const [i,d] of STREET_DESIGNS.entries()){
  const theme=RENDER_THEMES[i%RENDER_THEMES.length],title=d.name.replace(/(^|\s)[a-z]/g,c=>c.toUpperCase());
  const cards=[...html.matchAll(new RegExp(`<section data-street-design="${d.id}"[^>]*>[\\s\\S]*?</section>`,'g'))];assert.equal(cards.length,1,d.id);
  assert(cards[0][0].includes(`data-biome="${theme.id}"`));assert(cards[0][0].includes(`<span class="biome-badge">${theme.name}</span>`));assert(cards[0][0].includes(`<h3>${title}</h3>`));assert(!cards[0][0].includes('<p>'));
 }
 assert(html.includes('they do not add jobs, storage, quests or a sitting mechanic'));
 assert(html.includes('Workers spend stocked materials on lantern posts and light pavers; free basic torches fill dark gaps'));
 assert(html.includes('They leave the center, paths, prepared plots, storage, crops and protected work areas clear'));
});
test('Textured guide: twelve distinct source-biome palettes are used throughout the atlas',()=>{
 assert.equal(RENDER_THEMES.length,12);const ids=Object.keys(CATALOG_VARIANTS),used=new Set(ids.map((id,i)=>themeFor(id,i).id));assert.equal(used.size,12);
 for(const t of RENDER_THEMES){const p=themePalette(t);assert.equal(p.source.biomeId,'minecraft:'+t.biome);assert(p.local.timber);const cottage=blueprint('cottage','parlor',p,0,2);assert(cottage.blocks.some(b=>b.type===p.wall));assert(cottage.blocks.some(b=>b.type===p.local.ground));}
});
test('Textured guide: every custom block refers to a real pinned native atlas alias',()=>{
 const lock=JSON.parse(fs.readFileSync('tools/guidebook/render-assets.lock.json')),aliases=new Set(lock.terrain_aliases);assert.match(lock.commit,/^[a-f0-9]{40}$/);const seen=new Set();for(const a of lock.assets){assert(!a.path.includes('..'));assert.match(a.blob,/^[a-f0-9]{40}$/);assert.match(a.sha256,/^[a-f0-9]{64}$/);assert(!seen.has(a.path));seen.add(a.path);}
 for(const file of fs.readdirSync('packs/living_villages_bp/blocks')){const c=JSON.parse(fs.readFileSync('packs/living_villages_bp/blocks/'+file))['minecraft:block'].components;for(const m of Object.values(c['minecraft:material_instances']??{}))assert(aliases.has(m.texture),`${file}: missing native alias ${m.texture}`);}
});
test('Textured guide: render freshness includes native UVs, custom textures, model definitions and the pinned asset lock',()=>{
 const files=new Set(renderSourcePaths());for(const file of ['tools/guidebook/render-assets.lock.json','tools/guidebook/render_raster.py','tools/guidebook/render_geometry.py','packs/living_villages_rp/models/blocks/stump.geo.json','packs/living_villages_rp/entity/resident.entity.json','packs/living_villages_rp/textures/entity/workers/explorer.png','packs/living_villages_bp/blocks/quarry.json'])assert(files.has(file),file);
});
test('Villager visuals: custom residents, builders and convoy crew use the native folded-arm idle pose',()=>{
 for(const kind of ['resident','builder','merchant','caravan_crew']){const d=JSON.parse(fs.readFileSync('packs/living_villages_rp/entity/'+kind+'.entity.json'))['minecraft:client_entity'].description;assert.equal(d.animations.general,'animation.villager.general');assert(d.scripts.animate.includes('general'));}
});
