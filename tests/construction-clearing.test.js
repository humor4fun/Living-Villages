import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {newClearing,approveClearing,cancelClearing,clearingStep,clearingBlocksConstruction,canonical,sha256,clearingBinding,validateClearing} from '../packs/living_villages_bp/scripts/construction-clearing.js';
import {surveyClearing,terrainTool,createClearingControls} from '../packs/living_villages_bp/scripts/construction-clearing-runtime.js';

const id='00000000-0000-4000-8000-000000000024',at={x:2,y:10,z:3};
const cell={at,before:'native:stone',kind:'terrain',tool:'pickaxe'};
const order=()=>newClearing({id,village:'town',binding:'frozen',origin:{x:0,y:9,z:0},cells:[cell]});
test('Portable frozen-survey SHA-256 matches standard vectors, padding boundaries and Unicode',()=>{
 for(const text of ['', 'abc','Ω 🪓','\ud800','a\udfff', ...[55,56,63,64,65,1000].map(n=>'x'.repeat(n))])assert.equal(sha256(text),createHash('sha256').update(text).digest('hex'));
});
function fixture(o=approveClearing(order(),'miner-uuid','miner')){
 let saved=structuredClone(o),begins=0,settles=0,capacity=true,verified=true,available=true,binding='frozen',physical=null;
 const api={binding,clear:()=>true,put:n=>{saved=structuredClone(n);},ready(){if(!capacity)throw Error('Output full');if(!available)throw Error('Assigned worker dead or unloaded');},
  backend:{get verified(){return verified;},find:()=>physical,begin(o){begins++;physical={id:'native:1'};return physical;},settle(){settles++;physical=null;return {settled:true,id:'native:1',cursor:0,sourceReceipt:true,toolReceipt:true,outputReceipt:true};}}};
 return {step(){api.binding=binding;return clearingStep(structuredClone(saved),api);},get saved(){return saved;},get begins(){return begins;},get settles(){return settles;},setCapacity:v=>capacity=v,setVerified:v=>verified=v,setAvailable:v=>available=v,setBinding:v=>binding=v,replace:o=>saved=structuredClone(o),api};
}
test('Frozen order deep-copies cells and binds full design, palette, seed and origin deterministically',()=>{
 const o=order();assert.notEqual(o.cells[0].at,at);o.cells[0].at.x=99;assert.equal(at.x,2);
 const p={id:'cottage',layoutSeed:37,palette:{wood:'oak'}},plan={blocks:[{x:0,y:1,z:0,type:'air'}],width:1,height:2,depth:1};
 const a=clearingBinding(p,plan,at);assert.equal(a,clearingBinding({...p,palette:{wood:'oak'}},plan,{...at}));
 assert.notEqual(a,clearingBinding({...p,layoutSeed:38},plan,at));assert.notEqual(a,clearingBinding(p,{...plan,blocks:[{x:0,y:1,z:0,type:'stone'}]},at));
 assert.equal(canonical({z:undefined,a:1}),'{"a":1}');
});
test('One native operation settles all physical obligations before cursor advance or construction resume',()=>{
 const f=fixture();f.step();assert.equal(f.saved.cursor,0);assert.equal(f.saved.state,'working');assert(clearingBlocksConstruction(f.saved));
 f.step();assert.equal(f.saved.cursor,1);assert.equal(f.settles,1);assert.equal(f.begins,1);f.step();assert.equal(f.saved.state,'clear');assert(!clearingBlocksConstruction(f.saved));
});
test('Missing source/tool/output proofs never advance the order',()=>{
 for(const field of ['sourceReceipt','toolReceipt','outputReceipt']){
  const f=fixture();f.step();f.api.backend.settle=()=>({settled:true,id:'native:1',cursor:0,sourceReceipt:true,toolReceipt:true,outputReceipt:true,[field]:false});
  assert.throws(()=>f.step(),/physical harvest obligations/);assert.equal(f.saved.cursor,0);
 }
});
test('Native operation survives old order save; lookup adopts authority instead of issuing a second debit',()=>{
 const f=fixture(),old=f.saved;f.step();f.replace(old);f.step();assert.equal(f.begins,1);assert.equal(f.saved.operation.id,'native:1');f.step();assert.equal(f.saved.cursor,1);
});
test('Full output, unverified backend and dead/unloaded worker leave cursor and native issuance untouched',()=>{
 for(const set of ['setCapacity','setVerified','setAvailable']){const f=fixture();f[set](false);f.step();assert.equal(f.saved.state,'pending');assert.equal(f.saved.cursor,0);assert.equal(f.begins,0);assert(f.saved.reason);}
});
test('Cancellation before debit releases construction; cancellation after acceptance settles once without changing design',()=>{
 const before=cancelClearing(approveClearing(order(),'miner','miner'));assert.equal(before.state,'cancelled');assert.equal(before.binding,'frozen');assert(!clearingBlocksConstruction(before));
 const f=fixture();f.step();f.replace(cancelClearing(f.saved));f.step();assert.equal(f.saved.state,'cancelled');assert.equal(f.saved.cursor,1);assert.equal(f.begins,1);assert.equal(f.saved.binding,'frozen');
});
test('Foreign design edits prevent new debits, while retained native custody still settles',()=>{
 const f=fixture();f.setBinding('foreign');f.step();assert.equal(f.begins,0);assert.match(f.saved.reason,/design or survey changed/);
 const g=fixture();g.step();g.setBinding('foreign');g.step();assert.equal(g.saved.cursor,1);assert.equal(g.begins,1);assert.equal(g.saved.binding,'frozen');
});
test('Clearing approval supports both crews and refuses reassignment during native settlement',()=>{
 let o=approveClearing(order(),'miner','miner');o=approveClearing(o,'woodcutter','lumberjack');assert.deepEqual(o.crew,{miner:'miner',lumberjack:'woodcutter'});
 const f=fixture(o);f.step();assert.throws(()=>approveClearing(f.saved,'other','miner'),/idle order/);
});
test('Unsupported schemas and malformed native projections preserve the input record',()=>{
 for(const patch of [{schema:2},{cursor:.5},{cursor:'0'},{cursor:2},{operation:{id:'native',cursor:1}},{state:'clear'}]){
  const bad={...order(),...patch},before=structuredClone(bad);assert.throws(()=>validateClearing(bad));assert.deepEqual(bad,before);
 }
});
test('Bounded clearing survey includes natural stone/ore but rejects inventories, wet cells, player edits and unknown builds',()=>{
 const plan={blocks:[{x:0,y:0,z:0},{x:0,y:1,z:0},{x:1,y:1,z:0}]},origin={x:0,y:0,z:0};
 const finish=iterator=>{let r;do{r=iterator.next();}while(!r.done);return r.value;};
 const api={plan,origin,read:p=>({typeId:p.x?'minecraft:diamond_ore':'minecraft:stone',states:{}}),protectedAt:()=>false,placedAt:()=>false};
 assert.deepEqual(finish(surveyClearing(api)).map(c=>c.tool),['pickaxe','pickaxe']);
 for(const patch of [{protectedAt:()=>true},{placedAt:()=>true},{read:()=>({typeId:'minecraft:stone',hasInventory:true})},{read:()=>({typeId:'minecraft:stone',waterlogged:true})},{read:()=>({typeId:'minecraft:chest'})},{read:()=>undefined}])assert.throws(()=>finish(surveyClearing({...api,...patch})));
 assert.equal(terrainTool('minecraft:deepslate_emerald_ore'),'pickaxe');assert.equal(terrainTool('minecraft:dirt'),'shovel');assert.equal(terrainTool('addon:diamond_ore'),null);
});
test('Placement provenance survives fresh controller instances and corrupt provenance protects the face',()=>{
 const data=new Map(),v={id:'town',residents:[]},api={world:{getDynamicProperty:k=>data.get(k),setDynamicProperty:(k,x)=>data.set(k,x)},save(){},read(){},protectedAt:()=>false,placedAt:()=>false,entity(){}};
 const c=createClearingControls(api);const p={x:-1,y:-63,z:16};assert(!c.placed(p));c.recordPlacement(p);assert(createClearingControls(api).placed(p));assert(!c.placed({...p,x:-2}));
 data.set([...data.keys()][0],'corrupt');assert(c.placed(p));assert.deepEqual(v.residents,[]);
});
test('Tree survey handles foliage before trunk and retains native cocoa, canopy and complete logs in approval',()=>{
 const blocks=new Map(),k=p=>`${p.x},${p.y},${p.z}`,set=(x,y,z,typeId,states={})=>blocks.set(`${x},${y},${z}`,{typeId,states});
 set(0,64,0,'minecraft:dirt');for(let y=65;y<=68;y++)set(0,y,0,'minecraft:jungle_log');
 for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]])set(x,68,z,'minecraft:jungle_leaves',{persistent_bit:false});
 set(1,67,0,'minecraft:cocoa',{age:2});
 const api={plan:{blocks:[{x:1,y:4,z:0},{x:0,y:1,z:0}]},origin:{x:0,y:64,z:0},read:p=>blocks.get(k(p))??{typeId:'minecraft:air',states:{}},protectedAt:()=>false,placedAt:()=>false};
 const finish=()=>{const it=surveyClearing(api);let result;do{result=it.next();}while(!result.done);return result.value;};
 const cells=finish();assert.equal(cells.length,9);assert(cells.every(c=>c.kind==='tree'&&c.tool==='axe'));assert(cells.some(c=>c.before.includes('cocoa')&&c.before.includes('"age":2')));
 api.placedAt=p=>p.x===0&&p.y===66&&p.z===0;assert.throws(finish,/tree|Protected/);
 api.placedAt=()=>false;set(1,66,0,'minecraft:bee_nest');assert.throws(finish,/tree/);
});

test('Actual control readiness reports full real storage then the gated backend, preserving native tools and old construction',()=>{
 const tool={typeId:'minecraft:iron_pickaxe',getComponent:()=>({damage:12,maxDurability:250})};let full=true;
 const actor={isValid:true,dimension:{id:'minecraft:overworld'},location:{x:1,y:10,z:3},getComponent:()=>({container:{size:1,getItem:()=>tool}})};
 const source={x:2,y:10,z:3},project={id:'fixture',site:{x:0,y:9,z:0}},plan={width:3,height:2,depth:4,blocks:[{x:2,y:1,z:3,type:'minecraft:air'}]};
 let o=newClearing({id,village:'town',binding:clearingBinding(project,plan,project.site),origin:project.site,cells:[{...cell,at:source,before:canonical({typeId:'minecraft:stone',states:{}})}]});
 const v={id:'town',residents:[{id:'miner',role:'miner'}],pending:null,clearing:approveClearing(o,'miner','miner')};
 const api={world:{},save(){},entity:()=>actor,getStores:()=>[{x:4,y:10,z:3}],isClear:()=>false,protectedAt:()=>false,placedAt:()=>false,
  read:p=>p.x===2&&p.y===10?{typeId:'minecraft:stone',states:{}}:p.x===4&&p.y===10?{typeId:'minecraft:barrel',container:{size:1,getItem:()=>full?{typeId:'minecraft:cobblestone'}:undefined}}:{isSolid:p.y===9,isAir:p.y>=10,typeId:p.y===9?'minecraft:stone':'minecraft:air'}};
 const controls=createClearingControls(api);controls.step(v,project,plan);assert.match(v.clearing.reason,/capacity/);assert.equal(v.clearing.cursor,0);
 full=false;controls.step(v,project,plan);assert.match(v.clearing.reason,/verification pending/);assert.equal(v.clearing.cursor,0);assert.equal(actor.getComponent().container.getItem(0),tool);
 v.pending={phase:'building',foreign:'preserve'};const old=structuredClone(v.pending);assert.throws(()=>controls.review(v,project,plan).next());assert.deepEqual(v.pending,old);
});
