import test from 'node:test';
import assert from 'node:assert/strict';
import {blueprint,CATALOG_VARIANTS} from '../packs/living_villages_bp/scripts/blueprints.js';
import {designMetadata} from '../packs/living_villages_bp/scripts/design-metadata.js';
import {PALETTES,validatePalette} from '../packs/living_villages_bp/scripts/palettes.js';
import {localPalette} from '../packs/living_villages_bp/scripts/local-materials.js';
import {paletteForFaction} from '../packs/living_villages_bp/scripts/pillager-style.js';
import {billOfMaterials} from '../packs/living_villages_bp/scripts/economy.js';
import {createVillage,chooseProject,nextProject,parseState,SCHEMA} from '../packs/living_villages_bp/scripts/domain.js';
import {navigate} from './navigation.mjs';
const key=p=>`${p.x},${p.y},${p.z}`;
function sameBill(a,b){const left=billOfMaterials(a),right=billOfMaterials(b);assert.deepEqual(Object.keys(left).sort(),Object.keys(right).sort());for(const id in left)assert(Math.abs(left[id]-right[id])<1e-7,id);}
for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants)test(`Architectural details ${id}:${variant}: circulation, fixtures and surveyed bounds remain usable`,()=>{
 const p=blueprint(id,variant,null,0,3),old=blueprint(id,variant,null,0,2),n=navigate(p),oldCells=new Map(old.blocks.map(b=>[key(b),b]));
 assert.equal(p.decorVersion,3);assert.equal(p.exteriorRevision,1);assert.equal(p.blocks.length,old.blocks.length);assert.deepEqual([p.width,p.height,p.depth],[old.width,old.height,old.depth]);assert.deepEqual(p.beds,old.beds);assert.deepEqual(p.containers,old.containers);assert.deepEqual(p.workplaces,old.workplaces);assert.deepEqual(p.exits,old.exits);
 assert(p.lighting.minimum>=8);assert(p.lighting.surfaces>0);
 for(const q of [...(p.rooms??[]).map(r=>r.point),...p.workplaces,...p.exits,...(p.viewpoints??[]),...(p.stairs??[]).flatMap(s=>s.steps)])assert(n.visited.has(key(q)),JSON.stringify(q));
 for(const c of p.containers){assert.equal(n.get(c.x,c.y,c.z).type,'minecraft:chest');assert.equal(n.get(c.x,c.y+1,c.z).type,'minecraft:air');assert([[1,0],[-1,0],[0,1],[0,-1]].some(([dx,dz])=>n.visited.has(`${c.x+dx},${c.y},${c.z+dz}`)));}
 for(const g of [...p.guardrails,...p.safetyGates])assert.deepEqual(n.get(g.x,g.y,g.z),oldCells.get(key(g)));
 sameBill(p,designMetadata(id,variant,null,0,3));
});
test('Architecture: homes have shaped roofs, supporting porch posts, directional beams, masonry and generous windows',()=>{
 const p=blueprint('cottage','parlor',null,0,3),old=blueprint('cottage','parlor',null,0,2);
 for(const type of ['spruce_stairs','spruce_slab','glass_pane','stone_brick_slab','oak_log','stripped_oak_log'])assert(p.blocks.some(b=>b.type==='minecraft:'+type),type);
 assert(p.architecturalDetails.porchPosts>=6);assert(p.blocks.some(b=>b.type.endsWith('_log')&&['x','z'].includes(b.states.pillar_axis)));
 assert(p.blocks.filter(b=>['minecraft:glass','minecraft:glass_pane'].includes(b.type)).length>old.blocks.filter(b=>b.type==='minecraft:glass').length);
 const panes=p.blocks.filter(b=>b.type==='minecraft:glass_pane');assert(panes.some(b=>panes.some(c=>c.x===b.x&&c.z===b.z&&c.y===b.y+1)));
});
test('Architecture: early enclosed shops and inns receive facade details without new rooms or moved supply caches',()=>{
 for(const [id,v] of [['inn','legacy'],['blacksmith','forge'],['trader','store'],['armory','storehouse']]){const p=blueprint(id,v,null,0,3),old=blueprint(id,v,null,0,2);assert.equal(p.rooms,undefined);assert.deepEqual(p.containers,old.containers);assert(p.architecturalDetails.frames>0);assert(p.architecturalDetails.windows>0);assert(p.blocks.some(b=>b.type==='minecraft:glass_pane'));}
});
test('Architecture materials: source stone is dressed into distinct masonry, with no imported arid timber',()=>{
 for(const name of ['plains','taiga','desert','badlands']){
  const t=name==='desert'?'sand':name==='badlands'?'red_sand':'grass_block',palette=localPalette(PALETTES[name],{biomeId:'minecraft:'+name,at:{x:0,y:0,z:0},samples:[{typeId:'minecraft:'+t,surface:true,isSolid:true}]});
  for(const faction of ['friendly','pillager'])for(const [id,v] of [['cottage','parlor'],['castle','spiral_keep'],['mansion','grand_estate'],['mega_empire','mega_empire_heritage']])for(const seed of [0,917]){
   const style=paletteForFaction(palette,faction),p=blueprint(id,v,style,seed,3);sameBill(p,designMetadata(id,v,style,seed,3));
   if(['desert','badlands'].includes(name)){assert(!p.blocks.some(b=>b.type.endsWith('_log')||b.type.endsWith('_stairs')&&/oak|spruce|acacia/.test(b.type)));assert(p.blocks.some(b=>b.type==='minecraft:'+ (name==='desert'?'sandstone':'red_sandstone')));}
   if(faction==='pillager'){assert(p.barredWindows>0);assert(p.standards.length>0);}
  }
 }
 const p=blueprint('cottage','parlor',PALETTES.plains,0,3);assert(p.blocks.some(b=>b.type==='minecraft:stone_bricks'));assert(p.blocks.some(b=>b.type==='minecraft:smooth_stone'));
});
test('Architecture materials: unknown registered blocks fall back safely without guessing custom shapes or block states',()=>{
 const palette=localPalette({...PALETTES.plains,id:'future:chalk',wall:'future:chalk',roof:'future:chalk',base:'future:chalk',stone:'future:chalk',frame:'future:timber',costs:{'future:chalk':{'minecraft:cobblestone':2},'future:timber':{logs:1}}},{biomeId:'future:chalk_land',at:{x:0,y:0,z:0},registered:true,samples:[]});validatePalette(palette);
 const p=blueprint('cottage','parlor',palette,917,3);sameBill(p,designMetadata('cottage','parlor',palette,917,3));
 for(const b of p.blocks.filter(b=>b.type.startsWith('future:'))){assert(['future:chalk','future:timber'].includes(b.type));assert.deepEqual(b.states,{});}
});
test('Architecture persistence: new commissions use revision 3; older saved buildings and requests retain their exact revision',()=>{
 const v=createVillage({x:0,y:64,z:0});assert(chooseProject(v,'cottage','parlor'));assert.equal(nextProject(v).decorVersion,3);const seed=v.project.layoutSeed;assert(chooseProject(v,'cottage','parlor'));assert.equal(v.project.layoutSeed,seed);
 for(const version of [0,1,2,3]){v.project.decorVersion=version;const copy=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];assert.equal(nextProject(copy).decorVersion,version);assert.equal(copy.project.layoutSeed,seed);}
});
