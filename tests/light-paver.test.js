import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {installLightPaver,PAVER_FACE} from '../packs/living_villages_bp/scripts/light-paver.js';
import {LIGHT_PAVER} from '../packs/living_villages_bp/scripts/lighting.js';
import {createBlockResolver} from '../packs/living_villages_bp/scripts/block-states.js';
import {snapshot,expandSnapshot} from '../packs/living_villages_bp/scripts/journal.js';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {javaBlock} from '../tools/java/block-map.mjs';

const definition=JSON.parse(fs.readFileSync('packs/living_villages_bp/blocks/light_paver.json'))['minecraft:block'];
const faces=['up','down','north','south','west','east'];
function permutation(type=LIGHT_PAVER,states={}){
 const all=type===LIGHT_PAVER?{[PAVER_FACE]:definition.description.states[PAVER_FACE][0],...states}:{...states};
 return {type:{id:type},getAllStates:()=>all,withState:(key,value)=>{assert(faces.includes(value));return permutation(type,{...all,[key]:value});},matches:(id,wanted)=>id===type&&JSON.stringify(all)===JSON.stringify(wanted)};
}
function fixture(){
 let startup,interact,component;const deferred=[];
 installLightPaver({system:{beforeEvents:{startup:{subscribe:fn=>startup=fn}},run:fn=>deferred.push(fn)},world:{beforeEvents:{playerInteractWithBlock:{subscribe:fn=>interact=fn}}}});
 startup({blockComponentRegistry:{registerCustomComponent(id,value){assert.equal(id,'living_villages:orient_light_paver');component=value;}}});
 return {component,interact,flush(){deferred.splice(0).forEach(fn=>fn());}};
}
test('Paver placement: native pre-place hook selects each clicked face without item/world mutations',()=>{
 const f=fixture();assert.deepEqual(definition.components['living_villages:orient_light_paver'],{});
 for(const face of faces){
  const item={amount:7},event={face:face[0].toUpperCase()+face.slice(1),permutationToPlace:permutation(),cancel:false,itemStack:item};
  f.component.beforeOnPlayerPlace(event);
  assert.equal(event.permutationToPlace.getAllStates()[PAVER_FACE],face);assert.equal(event.cancel,false);assert.equal(item.amount,7);
 }
});
test('Paver reorientation: select all faces, ignore held items/repeat/cancel, preserve intervening edits',()=>{
 const f=fixture(),block={typeId:LIGHT_PAVER,permutation:permutation(),setPermutation(next){this.permutation=next;}};
 const event=()=>({block,player:{isSneaking:true},blockFace:'North',isFirstEvent:true,cancel:false});
 for(const face of faces){const e={...event(),blockFace:face};f.interact(e);assert.equal(e.cancel,true);f.flush();assert.equal(block.permutation.getAllStates()[PAVER_FACE],face);}
 for(const extra of [{itemStack:{typeId:LIGHT_PAVER}},{player:{isSneaking:false}},{cancel:true},{isFirstEvent:false}]){const before=block.permutation;f.interact({...event(),...extra});f.flush();assert.equal(block.permutation,before);}
 f.interact(event());block.permutation=permutation('minecraft:diamond_block');f.flush();assert.equal(block.permutation.type.id,'minecraft:diamond_block');
 block.permutation=permutation();f.interact(event());block.permutation=permutation(LIGHT_PAVER,{[PAVER_FACE]:'south'});f.flush();assert.equal(block.permutation.getAllStates()[PAVER_FACE],'south');
});
test('Paver recovery: construction before-images retain six faces through JSON save/reload and resolver',()=>{
 const before=faces.map(face=>permutation(LIGHT_PAVER,{[PAVER_FACE]:face}));
 const saved=JSON.parse(JSON.stringify(snapshot(before))),resolve=createBlockResolver({resolve:permutation});
 assert.deepEqual(expandSnapshot(saved,6).map(([id,states])=>resolve(id,states).getAllStates()[PAVER_FACE]),faces);
 assert.equal(resolve(LIGHT_PAVER,{}).getAllStates()[PAVER_FACE],'up');
});
test('Paver construction/export: old and generated floors stay up; explicit six-face states reach Java',()=>{
 assert.deepEqual(definition.description.states[PAVER_FACE],faces);
 assert.equal(javaBlock(LIGHT_PAVER),LIGHT_PAVER+'[facing=up]');
 for(const face of faces)assert.equal(javaBlock(LIGHT_PAVER,{[PAVER_FACE]:face}),`${LIGHT_PAVER}[facing=${face}]`);
 for(const version of [0,2,3]){
  const pavers=blueprint('cottage','parlor',null,0,version).blocks.filter(b=>b.type===LIGHT_PAVER);
  if(version===3)assert(pavers.length>0);
  for(const b of pavers){assert.equal(permutation(b.type,b.states).getAllStates()[PAVER_FACE],'up');assert.equal(javaBlock(b.type,b.states),LIGHT_PAVER+'[facing=up]');}
 }
});
test('Paver transforms: the actual light cuboid reaches the named face in Bedrock and Java',()=>{
 const geometry=JSON.parse(fs.readFileSync('packs/living_villages_rp/models/blocks/light_paver.geo.json'))['minecraft:geometry'][0];
 const light=geometry.bones.flatMap(b=>b.cubes).find(c=>c.uv.up.material_instance==='light');
 assert.deepEqual(light.origin,[-6,15,-6]);assert.deepEqual(light.size,[12,1,12]);
 const normals={up:[0,1,0],down:[0,-1,0],north:[0,0,-1],south:[0,0,1],west:[-1,0,0],east:[1,0,0]};
 for(const face of faces){
  const p=definition.permutations.find(p=>p.condition===`q.block_state('${PAVER_FACE}') == '${face}'`);assert(p);
  const [x,y,z]=p.components['minecraft:transformation'].rotation.map(n=>-n*Math.PI/180);assert(Math.abs(z)<1e-9);
  const normal=[Math.sin(x)*Math.sin(y),Math.cos(x),Math.sin(x)*Math.cos(y)];
  normal.forEach((n,i)=>assert(Math.abs(n-normals[face][i])<1e-9,face));
 }
});
