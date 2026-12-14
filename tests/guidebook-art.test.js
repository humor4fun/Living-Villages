import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {RENDER_THEMES,themeFor,themePalette} from '../tools/guidebook/render-themes.mjs';
import {CATALOG_VARIANTS,blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {renderSourcePaths} from '../tools/guidebook/data.mjs';
import {ROOM_TYPES} from '../packs/living_villages_bp/scripts/room-catalog.js';
import {ROOM_SHOWCASE,roomDescription} from '../guidebook/rooms.mjs';
test('Guidebook rooms: one page of four examples is pictured, with useful descriptions for every room',()=>{
 assert.equal(ROOM_SHOWCASE.length,Math.min(4,Object.keys(ROOM_TYPES).length));assert.equal(new Set(ROOM_SHOWCASE).size,ROOM_SHOWCASE.length);
 for(const id of ROOM_SHOWCASE)assert(ROOM_TYPES[id]);
 for(const r of Object.values(ROOM_TYPES)){assert(roomDescription(r)?.length>15);assert.notEqual(roomDescription(r),'Established room function');}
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
