import test from 'node:test';
import assert from 'node:assert/strict';
import {createBuildingLighting,buildingLightingBounds} from '../packs/living_villages_bp/scripts/building-lighting.js';
import {lightField,spawnSurfaces} from '../packs/living_villages_bp/scripts/lighting.js';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {permutation} from './fixtures.mjs';
const key=p=>`${p.x},${p.y},${p.z}`,finish=g=>{let r;do{r=g.next();}while(!r.done);return r.value;};
const inventories=new Set(['minecraft:chest','minecraft:barrel','minecraft:hopper','minecraft:smoker','minecraft:furnace','minecraft:blast_furnace','minecraft:dispenser']);
function setup({unloaded=()=>false,reserved=()=>false,failAt=Infinity}={}){
 const blocks=new Map(),tops=new Map(),writes=[],jobs=[],v={id:'old_town',center:{x:4,y:64,z:4},initialized:true,completed:[],groundTypes:[],palette:PALETTES.plains};let allowed=true,attempts=0;
 const put=(p,id,states={})=>{blocks.set(key(p),permutation(id,states));if(id!=='minecraft:air')tops.set(`${p.x},${p.z}`,Math.max(tops.get(`${p.x},${p.z}`)??63,p.y));};
 const value=p=>blocks.get(key(p))??permutation(p.y<=63?'minecraft:grass_block':'minecraft:air');
 const get=p=>{if(unloaded(p))return;return {location:{...p},get typeId(){return value(p).typeId;},get permutation(){return value(p);},getTags(){return [];},getComponent(name){return name==='minecraft:inventory'&&inventories.has(value(p).typeId)?{container:{items:['precious saved supplies']}}:undefined;},setPermutation(next){if(++attempts===failAt)throw Error('Injected torch write failure');assert.equal(value(p).typeId,'minecraft:air','Retrofits must never replace an existing block');assert.equal(next.typeId,'minecraft:torch');put(p,next.typeId,next.getAllStates());writes.push({...p,states:next.getAllStates()});}};};
 const dimension={id:'minecraft:overworld',heightRange:{min:-64,max:320},getBlock:get,getTopmostBlock(p){return get({...p,y:tops.get(`${p.x},${p.z}`)??63});},getLightLevel(){return 15;}};
 const world={getDimension(){return dimension;},getAllPlayers(){return [{dimension,location:{x:4,y:64,z:4}}];}},system={runInterval(){},runJob(g){jobs.push(g);}};
 const options={world,system,BlockPermutation:{resolve:permutation},getVillages:()=>[v],canWork:()=>allowed,reserved},lighting=createBuildingLighting(options);
 const run=(tx=0,tz=0,bounds={x0:0,z0:0,x1:11,z1:11})=>{for(let n=0;n<50;n++)if(!finish(lighting.patch(v,tx,tz,bounds,8)).retry)return;throw Error('Audit did not finish its height bands');};
 return {blocks,writes,jobs,v,put,get,lighting,run,options,setAllowed(x){allowed=x;}};
}
function nativeHouse(r){
 for(let x=0;x<7;x++)for(let z=0;z<7;z++){
  for(const y of [63,67,71])r.put({x,y,z},'minecraft:oak_planks');
  for(const y of [64,65,66,68,69,70])r.put({x,y,z},x===0||x===6||z===0||z===6?'minecraft:cobblestone':'minecraft:air');
 }
}
function field(r,{x0=-7,z0=-7,y0=48,width=26,depth=26,height=40}={}){
 const blocks=[];for(let x=0;x<width;x++)for(let y=0;y<height;y++)for(let z=0;z<depth;z++){const b=r.get({x:x+x0,y:y+y0,z:z+z0});blocks.push({x,y,z,type:b.typeId,states:b.permutation.getAllStates()});}
 const f=lightField({width,depth,height,blocks});return p=>f.at({x:p.x-x0,y:p.y-y0,z:p.z-z0});
}
test('Existing native buildings: both enclosed floors and a flat roof reach block light 8 without replacing any old block',()=>{
 const r=setup();nativeHouse(r);r.put({x:1,y:64,z:1},'minecraft:chest');r.put({x:5,y:64,z:5},'minecraft:wooden_door',{upper_block_bit:false});r.put({x:5,y:65,z:5},'minecraft:wooden_door',{upper_block_bit:true});
 const original=new Map(r.blocks),saved=JSON.stringify(r.v);r.run();assert(r.writes.length>0);const level=field(r);
 for(const y of [64,68])for(let x=1;x<=5;x++)for(let z=1;z<=5;z++)if(!inventories.has(r.get({x,y,z}).typeId)&&r.get({x,y,z}).typeId!=='minecraft:wooden_door')assert(level({x,y,z})>=8,`${x},${y},${z}`);
 for(let x=0;x<7;x++)for(let z=0;z<7;z++)assert(level({x,y:72,z})>=8,`Roof ${x},${z}`);
 for(const [id,p] of original)if(p.typeId!=='minecraft:air')assert.deepEqual(r.blocks.get(id),p,id);
 assert.equal(JSON.stringify(r.v),saved);assert.equal(r.get({x:1,y:65,z:1}).typeId,'minecraft:air','Chest lid remains clear');assert(r.writes.some(p=>p.states.torch_facing_direction!=='top'),'Interior wall mounts are preferred');
 const count=r.writes.length;r.run();assert.equal(r.writes.length,count);const reloaded=createBuildingLighting(r.options);for(let n=0;n<10;n++)if(!finish(reloaded.patch(r.v,0,0,{x0:0,z0:0,x1:11,z1:11},8)).retry)break;assert.equal(r.writes.length,count);
 const removed=r.writes[0];r.put(removed,'minecraft:air');r.run();assert(r.writes.length>count,'A removed fixture can be repaired');
});
test('Older add-on revisions: layouts, containers, records and authored fixtures survive additive lighting',()=>{
 for(const version of [0,1,2]){
  const r=setup(),p=blueprint('cottage','parlor',null,0,version),origin={x:0,y:63,z:0};
  r.v.completed.push({id:'cottage',variant:'parlor',decorVersion:version,origin,palette:null,stocked:['saved_claim']});
  for(const b of p.blocks)r.put({x:b.x,y:b.y+63,z:b.z},b.type,b.states);const original=new Map(r.blocks),saved=JSON.stringify(r.v);
  for(let x=0;x<p.width;x+=12)for(let z=0;z<p.depth;z+=12)r.run(x,z,{x0:0,z0:0,x1:p.width-1,z1:p.depth-1});
  const level=field(r,{x0:-7,z0:-7,y0:55,width:p.width+14,depth:p.depth+14,height:p.height+16});
  for(const at of spawnSurfaces(p))assert(level({...at,y:at.y+63})>=8,`Revision ${version}: ${key(at)}`);
  for(const [id,b] of original)if(b.typeId!=='minecraft:air')assert.deepEqual(r.blocks.get(id),b,id);
  assert.equal(JSON.stringify(r.v),saved);assert(r.writes.length>0,`Revision ${version}`);
 }
});
test('Known buried rooms: the saved building extent includes levels below the native depth window',()=>{
 const r=setup(),origin={x:0,y:0,z:0};r.v.completed.push({id:'bunker',variant:'buried_shelter',origin,decorVersion:2});
 // Use a low test origin: these rooms are over 32 blocks below the outdoor surface.
 for(let x=0;x<9;x++)for(let z=0;z<9;z++)for(let y=0;y<=7;y++)r.put({x,y,z},y===0||y===7||x===0||x===8||z===0||z===8?'minecraft:stone_bricks':'minecraft:air');
 r.run();assert(r.writes.some(p=>p.y<8));const level=field(r,{x0:-7,z0:-7,y0:0,height:32});for(let x=1;x<8;x++)for(let z=1;z<8;z++)assert(level({x,y:1,z})>=8,`${x},1,${z}`);
});
test('Retrofits: carpeted floors get wall lights while carpets, chests and equipment stay untouched',()=>{
 const r=setup();nativeHouse(r);for(let x=1;x<6;x++)for(let z=1;z<6;z++)r.put({x,y:64,z},'minecraft:red_carpet');r.put({x:3,y:64,z:3},'minecraft:barrel');r.run();const level=field(r);
 for(let x=1;x<6;x++)for(let z=1;z<6;z++)if(x!==3||z!==3){assert.equal(r.get({x,y:64,z}).typeId,'minecraft:red_carpet');assert(level({x,y:64,z})>=8);}
 assert.equal(r.get({x:3,y:65,z:3}).typeId,'minecraft:air');assert(r.writes.some(p=>p.y===65||p.y===66));
});
test('Retrofits: loaded terrain, active construction and live edits are required before writing',()=>{
 for(const options of [{unloaded:p=>p.x===-3},{reserved:()=>true}]){const r=setup(options);nativeHouse(r);r.run();assert.equal(r.writes.length,0);}
 const pending=setup();nativeHouse(pending);pending.v.project={id:'cottage',variant:'parlor',decorVersion:2,site:{x:0,y:63,z:0}};pending.run();assert.equal(pending.writes.length,0);
 const paused=setup();nativeHouse(paused);const g=paused.lighting.patch(paused.v,0,0,{x0:0,z0:0,x1:11,z1:11},8);g.next();paused.setAllowed(false);finish(g);assert.equal(paused.writes.length,0);
 const changed=setup();nativeHouse(changed);const j=changed.lighting.patch(changed.v,0,0,{x0:0,z0:0,x1:11,z1:11},8);for(let n=0;n<10;n++)j.next();changed.put({x:0,y:72,z:0},'minecraft:diamond_block');finish(j);assert.equal(changed.get({x:0,y:72,z:0}).typeId,'minecraft:diamond_block');
});
test('Retrofits: a native write failure retries without losing inventory or replacing existing blocks',()=>{
 const r=setup({failAt:1});nativeHouse(r);r.put({x:1,y:64,z:1},'minecraft:chest');assert.throws(()=>r.run(),/Injected torch/);assert.equal(r.get({x:1,y:64,z:1}).typeId,'minecraft:chest');r.run();assert(r.writes.length>0);
});
test('Retrofits: registered unknown building materials are supported without inventing new block identifiers',()=>{
 const r=setup();nativeHouse(r);r.v.palette={...PALETTES.plains,wall:'future:chalk',roof:'future:chalk',base:'future:chalk',stone:'future:chalk'};
 r.v.completed.push({id:'cottage',variant:'parlor',decorVersion:2,origin:{x:0,y:63,z:0},palette:r.v.palette});
 for(const [id,b] of r.blocks)if(b.typeId==='minecraft:oak_planks'||b.typeId==='minecraft:cobblestone')r.blocks.set(id,permutation('future:chalk'));
 r.run();assert(r.writes.length>0);for(const p of r.writes)assert.equal(r.get(p).typeId,'minecraft:torch');
});
test('Fixture reach prediction respects opaque walls and leaves the measured field unchanged',()=>{
 const blocks=[];for(let x=0;x<9;x++)for(let y=0;y<9;y++)for(let z=0;z<9;z++)blocks.push({x,y,z,type:x===4?'minecraft:stone':'minecraft:air'});
 const f=lightField({width:9,depth:9,height:9,blocks}),p={x:2,y:2,z:2},q={x:6,y:2,z:2};assert(f.reaches(p,{x:3,y:2,z:2},'minecraft:torch'));assert.equal(f.reaches(p,q,'minecraft:torch'),false);assert.equal(f.at(p),0);assert.equal(f.at(q),0);
});
test('Existing native village buildings have a wider survey radius than the original public-ground core',()=>{
 const r=setup(),b=buildingLightingBounds(r.v);assert.equal(b.x0,r.v.center.x-64);assert.equal(b.z1,r.v.center.z+64);
});
