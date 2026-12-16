import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {createHash} from 'node:crypto';
import {blueprint,constructionOrder,CATALOG_VARIANTS,VARIANTS,DEFAULT_VARIANT} from '../packs/living_villages_bp/scripts/blueprints.js';
import {megaBlueprint} from '../packs/living_villages_bp/scripts/mega-structures.js';
import {HISTORICAL_MEGA_VARIANTS} from '../packs/living_villages_bp/scripts/mega-catalog.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {paletteForFaction} from '../packs/living_villages_bp/scripts/pillager-style.js';
import {createVillage,parseState,SCHEMA,nextProject,availableProjects} from '../packs/living_villages_bp/scripts/domain.js';
import {designMetadata} from '../packs/living_villages_bp/scripts/design-metadata.js';
import {javaBlock} from '../tools/java/block-map.mjs';
import {exportLayout} from '../tools/java/layout.mjs';
import {navigate} from './navigation.mjs';
const ID='mega_neuschwanstein',old=HISTORICAL_MEGA_VARIANTS[ID],current=CATALOG_VARIANTS[ID];
const baseline=JSON.parse(fs.readFileSync(new URL('./fairytale-roof-legacy.json',import.meta.url)));
const hash=v=>createHash('sha256').update(JSON.stringify(v)).digest('hex');
const key=(x,y,z)=>`${x},${y},${z}`;

test('Fairytale roof revision: published plans, faction details and placement order remain exact',()=>{
 assert.equal(baseline.commit,'7e752e18f6906f602632488d56475c01358e3a1a');
 assert.equal(Object.keys(baseline.plans).length,48);
 for(const [binding,expected] of Object.entries(baseline.plans)){
  const [variant,decor,seed,faction]=binding.split(':'),palette=faction==='pillager'?paletteForFaction(PALETTES.plains,'pillager'):null;
  const p=blueprint(ID,variant,palette,Number(seed),Number(decor));
  assert.equal(hash(p),expected.sha256,binding);assert.equal(hash(constructionOrder(p.blocks)),expected.orderSha256,binding);
 }
 assert.equal(DEFAULT_VARIANT[ID],old[0]);
 for(const decor of [0,1,2,3])assert.deepEqual(blueprint(ID,undefined,null,17,decor),blueprint(ID,old[0],null,17,decor),'Absent variant keeps old geometry');
 assert.deepEqual(blueprint(ID,'legacy'),blueprint(ID,old[0]));
 assert(old.every(v=>VARIANTS[ID].includes(v)));assert.equal(current.length,3);assert(current.every(v=>v.endsWith('_roof2')&&!old.includes(v)));
 const v=createVillage({x:0,y:64,z:0});v.initialized=true;
 assert.deepEqual(availableProjects(v).filter(p=>p.id===ID).map(p=>p.variant),current);
});

test('Fairytale roof revision: continuous rectangular ridge and three separated spires',()=>{
 for(const variant of current){
  const p=megaBlueprint(ID,variant),at=new Map(p.blocks.map(b=>[key(b.x,b.y,b.z),b]));
  // Check the entire roof profile, not a single example camera angle.
  const heights=new Map();for(const b of p.blocks)if(b.type==='minecraft:spruce_planks'&&b.y>=24)heights.set(`${b.x},${b.z}`,Math.max(b.y,heights.get(`${b.x},${b.z}`)??-1));
  for(let x=11;x<=34;x++)for(let z=9;z<=40;z++)assert.equal(heights.get(`${x},${z}`),24+Math.min(x-11,34-x,11),`${variant} roof ${x},${z}`);
  for(const x of [10,35])for(let y=24;y<p.height;y++)for(let z=9;z<=40;z++)assert.equal(at.get(key(x,y,z)).type,'minecraft:air','Keep one open column between eaves and spires');
  for(const [x,y,z] of [[5,37,12],[38,39,38],[6,35,39]])assert.equal(at.get(key(x,y,z)).type,'minecraft:spruce_planks','Every separate spire has its full tip');
 }
});

test('Fairytale roof revision: furnished access and native stair/slab states agree across seeds and faction materials',()=>{
 for(const variant of current)for(const seed of [0,17])for(const palette of [null,paletteForFaction(PALETTES.cherry,'pillager')]){
  const p=blueprint(ID,variant,palette,seed,3),n=navigate(p);let stairs=0,slabs=0;
  for(const q of [...p.rooms.map(r=>r.point),...p.viewpoints,...p.exits])assert(n.visited.has(key(q.x,q.y,q.z)),variant+' accessible '+JSON.stringify(q));
  for(const c of p.containers){assert.equal(n.get(c.x,c.y+1,c.z).type,'minecraft:air');assert([[1,0],[-1,0],[0,1],[0,-1]].some(([dx,dz])=>n.visited.has(key(c.x+dx,c.y,c.z+dz))));}
  for(const b of p.blocks){
   if(b.type.endsWith('_stairs')){stairs++;assert([0,1,2,3].includes(b.states.weirdo_direction));assert.equal(typeof b.states.upside_down_bit,'boolean');const mapped=javaBlock(b.type,b.states);assert(mapped.includes('facing='+['east','west','south','north'][b.states.weirdo_direction]));assert(mapped.includes('half='+(b.states.upside_down_bit?'top':'bottom')));}
   if(b.type.endsWith('_slab')){slabs++;assert(['top','bottom'].includes(b.states['minecraft:vertical_half']));assert(javaBlock(b.type,b.states).includes('type='+b.states['minecraft:vertical_half']));}
  }
  assert(stairs>0);assert(slabs>0,'Shaped masonry uses valid native slabs');
 }
});

test('Fairytale roof revision: old native filenames retain their complete original payload and cursor order',()=>{
 for(const variant of old){const native=exportLayout(ID,variant),expected=baseline.native[native.file];assert(expected);assert.equal(native.row.hash,expected.sha256,native.file);assert.equal(native.entry.blocks.length,expected.cells);assert(native.entry.palette.includes("living_villages:light_paver"),"Preserve the pre-facing paver spelling in old payloads");}
 for(const variant of current){
  const native=exportLayout(ID,variant),plan=blueprint(ID,variant,PALETTES.plains,0,3),ordered=constructionOrder(plan.blocks);
  assert.equal(native.entry.blocks.length,ordered.length);
  assert(native.entry.palette.includes("living_villages:light_paver[facing=up]"),"New templates keep the current paver mapping");
  for(let i=0;i<ordered.length;i++){const b=ordered[i],cell=native.entry.blocks[i];assert.deepEqual(cell.slice(0,3),[b.x,b.y,b.z]);assert.equal(native.entry.palette[cell[3]],javaBlock(b.type,b.states));}
 }
});

test('Fairytale roof revision: old selected/pending and omitted completed variant fields survive reload',()=>{
 for(const variant of old)for(const absent of [false,true]){
  const v=createVillage({x:0,y:64,z:0});v.initialized=true;v.donations={logs:19,'minecraft:cobblestone':27};
  v.project={id:ID,variant,layoutSeed:17,decorVersion:3};
  const p=blueprint(ID,variant,null,17,3);
  v.pending={id:ID,...(!absent?{variant}:{}),phase:'building',origin:{x:64,y:64,z:64},marker:{x:64,y:64,z:63},markerBefore:['minecraft:air',{}],layoutSeed:17,decorVersion:3,terrain:{palette:[['minecraft:air',{}]],runs:[[0,p.blocks.length]]}};
  // Only the original default can omit its variant without ambiguity.
  if(absent&&variant!==old[0])continue;
  const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];
  assert.deepEqual(restored,v);assert.equal(nextProject(restored).variant,variant);
  assert.equal(hash(blueprint(ID,restored.pending.variant,null,17,3)),hash(p));
 }
 const v=createVillage({x:0,y:64,z:0});v.initialized=true;
 const oldPlan=blueprint(ID,old[0],null,17,3),chest=oldPlan.containers[0];
 v.completed=[{id:ID,origin:{x:64,y:64,z:64},layoutSeed:17,decorVersion:3,stocked:[`${chest.x}_${chest.y}_${chest.z}`],reinforcement:{level:1,durability:24,donations:{logs:3}}}];
 const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];assert.deepEqual(restored.completed,v.completed);
 assert.equal(designMetadata(ID,restored.completed[0].variant,null,17,3).cellCount,oldPlan.blocks.length);
});
