import test from 'node:test';
import assert from 'node:assert/strict';
import {STREET_DESIGNS,streetDecoration} from '../packs/living_villages_bp/scripts/streetscape.js';
import {STREET,streetCandidates,createStreetscape} from '../packs/living_villages_bp/scripts/streetscape-runtime.js';
import {lightField,LIGHT_PAVER} from '../packs/living_villages_bp/scripts/lighting.js';
import {paletteForFaction,PILLAGER_STANDARD} from '../packs/living_villages_bp/scripts/pillager-style.js';
import {localPalette} from '../packs/living_villages_bp/scripts/local-materials.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {permutation} from './fixtures.mjs';
import {RENDER_THEMES,themePalette} from '../tools/guidebook/render-themes.mjs';
const key=p=>`${p.x},${p.y},${p.z}`;
const finish=g=>{let r;do{r=g.next();}while(!r.done);return r.value;};
function litSurfaces(p){
 const cells=new Map(p.blocks.map(b=>[key(b),b])),blocks=[];
 for(let x=0;x<7;x++)for(let y=0;y<9;y++)for(let z=0;z<7;z++)blocks.push(cells.get(`${x},${y},${z}`)??{x,y,z,type:y===0?'minecraft:stone':'minecraft:air',states:{}});
 const field=lightField({...p,height:9,blocks});
 for(const b of p.blocks){const a={...b,y:b.y+1};if(cells.has(key(a))||cells.has(key({...a,y:a.y+1})))continue;
  // Conservatively include every upper surface, including unknown full-block
  // shape fallbacks, rather than relying on a native no-spawn shape list.
  assert(field.at(a)>=8,`${p.id}:${key(a)} = ${field.at(a)}`);
 }
}
test('Streetscape geometry: twelve distinct furnishings keep their dimensions and night lighting across biomes, factions and rotations',()=>{
 assert.equal(STREET_DESIGNS.filter(d=>d.group==='lamp').length,6);assert.equal(STREET_DESIGNS.filter(d=>d.group==='decor').length,6);
 for(const t of RENDER_THEMES)for(const faction of ['friendly','pillager'])for(const d of STREET_DESIGNS)for(let rotation=0;rotation<4;rotation++){
  const p=streetDecoration(d.id,paletteForFaction(themePalette(t),faction),rotation);
  assert(p.blocks.length<=STREET.maxWrites);assert.equal(new Set(p.blocks.map(key)).size,p.blocks.length);
  for(const b of p.blocks)assert(b.x>=0&&b.x<7&&b.y>=0&&b.y<7&&b.z>=0&&b.z<7);
  assert(p.blocks.some(b=>b.type==='minecraft:lantern'));assert(p.blocks.some(b=>b.type===LIGHT_PAVER));litSurfaces(p);
  if(['desert','badlands'].includes(t.id))assert(!p.blocks.some(b=>b.type.endsWith('_log')||b.type.endsWith('_fence')));
  if(faction==='pillager'){assert(!p.blocks.some(b=>b.type.endsWith('_wool')&&!['minecraft:gray_wool','minecraft:black_wool'].includes(b.type)));if(['pennant','cairn'].includes(d.id))assert(p.blocks.some(b=>b.type===PILLAGER_STANDARD));}
 }
});
test('Streetscape materials: custom biome blocks keep declared identifiers and dry sources get no imported water or foliage',()=>{
 const palette=localPalette({...PALETTES.plains,id:'future:chalk',wall:'future:chalk',roof:'future:chalk',base:'future:chalk',stone:'future:chalk',frame:'future:timber',costs:{'future:chalk':{'minecraft:cobblestone':1},'future:timber':{logs:1}}},{biomeId:'future:lands',at:{x:0,y:0,z:0},registered:true,samples:[]});
 for(const d of STREET_DESIGNS){const p=streetDecoration(d.id,palette);litSurfaces(p);for(const b of p.blocks.filter(b=>b.type.startsWith('future:'))){assert(['future:chalk','future:timber'].includes(b.type));assert.deepEqual(b.states,{});}assert(!p.blocks.some(b=>b.type==='minecraft:water'||b.type.endsWith('_leaves')));}
});
function setup({unloaded=()=>false,reserved=()=>false,inventory=()=>false,actors=[],failAt=Infinity,surface='minecraft:grass_block',subsoil='minecraft:dirt',palette=themePalette(RENDER_THEMES[0])}={}){
 const blocks=new Map(),writes=[],jobs=[],v={id:'street_test',center:{x:0,y:64,z:0},completed:[],initialized:true,groundTypes:surface.startsWith('future:')?[surface]:[],palette};let attempts=0,allowed=true;
 const read=p=>{if(unloaded(p))return;const value=()=>blocks.get(key(p))??permutation(p.y===63?surface:p.y<63?subsoil:'minecraft:air');return {location:{...p},get typeId(){return value().typeId;},get isSolid(){return value().typeId!=='minecraft:air';},get permutation(){return value();},getTags(){return [];},getComponent(){return inventory(p)?{}:undefined;},setPermutation(next){if(++attempts===failAt)throw Error('Injected street write failure');writes.push({...p});blocks.set(key(p),next);}};};
 const dimension={id:'minecraft:overworld',getBlock:read,getEntities(){return actors;},getTopmostBlock(p){for(let y=72;y>=63;y--){const b=read({...p,y});if(!b||b.typeId!=='minecraft:air')return b;}}};
 const world={getDimension(){return dimension;},getAllPlayers(){return [{dimension,location:{x:0,y:64,z:0}}];}},system={runInterval(){},runJob(g){jobs.push(g);}};
 const streets=createStreetscape({world,system,BlockPermutation:{resolve:permutation},getVillages:()=>[v],sourcePalette(){return {palette};},reserved,canWork:()=>allowed});
 return {streets,v,world,system,dimension,blocks,writes,jobs,setAllowed(value){allowed=value;},candidate:{x:0,z:0,kind:'lamp'}};
}
test('Street placement: native blocks persist without new save fields and repeated work or reload does not grow duplicate posts',()=>{
 const r=setup();assert.equal(finish(r.streets.place(r.v,r.candidate)),true);const count=r.writes.length,state=JSON.stringify(r.v);assert.equal(finish(r.streets.place(r.v,r.candidate)),false);assert.equal(r.writes.length,count);
 const fresh=createStreetscape({world:r.world,system:r.system,BlockPermutation:{resolve:permutation},getVillages:()=>[r.v],sourcePalette:()=>({palette:r.v.palette})});assert.equal(finish(fresh.place(r.v,r.candidate)),false);assert.equal(r.writes.length,count);assert.equal(JSON.stringify(r.v),state);
});
test('Street placement: unloaded terrain, inventories, native paths, slopes, active actors and reserved land remain untouched',()=>{
 for(const options of [{unloaded:p=>p.x===1},{inventory:p=>p.x===1},{reserved:p=>p.z===2},{surface:'minecraft:grass_path'},{actors:[{isValid:true}]}]){const r=setup(options);assert.equal(finish(r.streets.place(r.v,r.candidate)),false);assert.equal(r.writes.length,0);}
 const r=setup();r.blocks.set('1,63,0',permutation('minecraft:air'));assert.equal(finish(r.streets.place(r.v,r.candidate)),false);assert.equal(r.writes.length,0);
});
test('Street placement: player edits during a yielded survey, paused work and prepared building sites are preserved',()=>{
 const r=setup(),g=r.streets.place(r.v,r.candidate);g.next();r.blocks.set('-3,65,-3',permutation('minecraft:diamond_block'));assert.equal(finish(g),false);assert.equal(r.writes.length,0);
 const paused=setup(),j=paused.streets.place(paused.v,paused.candidate);j.next();paused.setAllowed(false);assert.equal(finish(j),false);assert.equal(paused.writes.length,0);
 const prepared=setup();prepared.v.project={id:'cottage',variant:'parlor',decorVersion:3,site:{x:-3,y:63,z:-3}};assert.equal(finish(prepared.streets.place(prepared.v,prepared.candidate)),false);assert.equal(prepared.writes.length,0);
});
test('Street placement: thin player platforms are preserved and declared unknown surface/subsoil families remain usable',()=>{
 const thin=setup({subsoil:'minecraft:air'});assert.equal(finish(thin.streets.place(thin.v,thin.candidate)),false);assert.equal(thin.writes.length,0);
 const future=setup({surface:'future:meadow',subsoil:'future:loam'});assert.equal(finish(future.streets.place(future.v,future.candidate)),true);
});
test('Street placement: a failed native block batch rolls back its own edits without consuming inventories',()=>{
 const r=setup({failAt:5});assert.throws(()=>finish(r.streets.place(r.v,r.candidate)),/Injected/);
 for(const [id,b] of r.blocks)assert.equal(b.typeId,id.split(',')[1]==='63'?'minecraft:grass_block':'minecraft:air');
});
test('Street layout: bounded deterministic candidates leave the town center clear and path-only sites need a path',()=>{
 const r=setup(),a=streetCandidates(r.v);assert.deepEqual(a,streetCandidates(r.v));assert(a.length<=STREET.maxCandidates);assert.equal(new Set(a.map(p=>`${p.x},${p.z}`)).size,a.length);for(const p of a)assert(Math.hypot(p.x,p.z)>=8);
 assert.equal(finish(r.streets.place(r.v,{...r.candidate,nearPath:true})),false);assert.equal(r.writes.length,0);
 r.v.pending={};r.streets.tick();assert.equal(r.jobs.length,0);
});
