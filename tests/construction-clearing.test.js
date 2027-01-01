import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {newClearing,approveClearing,cancelClearing,clearingStep,clearingBlocksConstruction,canonical,sha256,clearingBinding,validateClearing} from '../packs/living_villages_bp/scripts/construction-clearing.js';
import {surveyClearing,terrainTool,createClearingControls,clearingApproach,clearingWorkerIdle} from '../packs/living_villages_bp/scripts/construction-clearing-runtime.js';

const id='00000000-0000-4000-8000-000000000024',at={x:2,y:10,z:3};
const cell={at,before:'native:stone',kind:'terrain',tool:'pickaxe'};
function nativeMockWorld(){
 const properties=new Map(),reads=[];
 return {properties,reads,getDynamicProperty(key){reads.push(key);return properties.get(key);},setDynamicProperty(key,value){if(value===undefined)properties.delete(key);else properties.set(key,value);}};
}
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
 const cells=finish();assert.equal(cells.length,9);assert(cells.every(c=>c.kind==='tree'&&c.tool==='axe'));assert(cells.some(c=>c.before.includes('cocoa')&&c.before.includes('"age":2')));assert(cells[0].before.includes('cocoa'),'Attachments settle before all supporting logs, including higher ones');
 api.placedAt=p=>p.x===0&&p.y===66&&p.z===0;assert.throws(finish,/tree|Protected/);
 api.placedAt=()=>false;set(1,66,0,'minecraft:bee_nest');assert.throws(finish,/tree/);
});

test('Actual control readiness requires natural confirmation, capacity and real native staff, preserving native tools and old construction',()=>{
 const tool={typeId:'minecraft:iron_pickaxe',getComponent:()=>({damage:12,maxDurability:250})};let full=true;
 const actor={isValid:true,dimension:{id:'minecraft:overworld'},location:{x:1,y:10,z:3},getComponent:()=>({container:{size:1,getItem:()=>tool}})};
 const source={x:2,y:10,z:3},project={id:'fixture',site:{x:0,y:9,z:0}},plan={width:3,height:2,depth:4,blocks:[{x:2,y:1,z:3,type:'minecraft:air'}]};
 let o=newClearing({id,village:'town',binding:clearingBinding(project,plan,project.site),origin:project.site,cells:[{...cell,at:source,before:canonical({typeId:'minecraft:stone',states:{}})}]});
 const v={id:'town',residents:[{id:'miner',role:'miner'}],pending:null,clearing:approveClearing(o,'miner','miner')};
 const api={world:nativeMockWorld(),save(){},entity:()=>actor,getStores:()=>[{x:4,y:10,z:3}],isClear:()=>false,protectedAt:()=>false,placedAt:()=>false,
  read:p=>p.x===2&&p.y===10?{typeId:'minecraft:stone',states:{}}:p.x===4&&p.y===10?{typeId:'minecraft:barrel',container:{size:1,getItem:()=>full?{typeId:'minecraft:cobblestone'}:undefined}}:{isSolid:p.y===9,isAir:p.y>=10,typeId:p.y===9?'minecraft:stone':'minecraft:air'}};
 const player={id:'player',typeId:'minecraft:player',isValid:true,location:{x:2,y:10,z:4},dimension:{id:'minecraft:overworld',getEntities:()=>[]}};api.world.getAllPlayers=()=>[player];
 const controls=createClearingControls(api);controls.step(v,project,plan);assert.match(v.clearing.reason,/separately confirm/);controls.attest(v,project,plan,player,v.clearing.cells[0]);controls.step(v,project,plan);assert.match(v.clearing.reason,/capacity/);assert.equal(v.clearing.cursor,0);
 full=false;controls.step(v,project,plan);assert.match(v.clearing.reason,/Living native staff missing/);assert.equal(v.clearing.cursor,0);assert.equal(actor.getComponent().container.getItem(0),tool);assert.deepEqual(api.world.reads,Array(3).fill('living_villages:clearing_native_'+id+'_0_0'));assert.equal(api.world.properties.size,0);
 v.pending={phase:'building',foreign:'preserve'};const old=structuredClone(v.pending);assert.throws(()=>controls.review(v,project,plan).next());assert.deepEqual(v.pending,old);
});

test('Cancelled unharvested issuance settles the original tool without claiming a cleared cell',()=>{
 const f=fixture();f.step();f.replace(cancelClearing(f.saved));
 f.api.backend.settle=()=>({settled:true,id:'native:1',cursor:0,harvested:false,sourceReceipt:true,toolReceipt:true,outputReceipt:true});
 f.step();assert.equal(f.saved.cursor,0);assert.equal(f.saved.state,'cancelled');assert.equal(f.saved.cells[0].before,'native:stone');
});

test('Shared lifecycle waits for tool proof across worker death/unload and collected output before cursor commit',()=>{
 // This is a scheduler contract model. Native receipts/provenance are tested by server fixtures.
 for(const status of ['issue-before-proof','issue-after-proof','dead','removed','unloaded','collected-before-cursor']){
  const f=fixture();f.step();let terminal=false;
  f.api.backend.settle=()=>terminal?{settled:true,id:'native:1',cursor:0,sourceReceipt:true,toolReceipt:true,outputReceipt:true}:{settled:false,reason:status};
  f.step();assert.equal(f.saved.cursor,0);assert.equal(f.saved.reason,status);assert.equal(f.begins,1);
  terminal=true;f.step();assert.equal(f.saved.cursor,1);assert.equal(f.begins,1);
 }
});

test('More than 4096 frozen cells continue in checked batches under the unchanged commissioned design',()=>{
 const cells=Array.from({length:4098},(_,x)=>({...cell,at:{x,y:10,z:3}}));
 const o=approveClearing(newClearing({id,village:'town',binding:'frozen',origin:{x:0,y:9,z:0},cells}),'miner','miner');
 assert.equal(o.cells.length,4096);assert.equal(o.batches[0].length,2);
 const f=fixture({...o,cursor:4096});f.step();assert.equal(f.saved.batch,0);assert.equal(f.saved.state,'settling');
 f.api.backend.nextBatch=()=>({settled:true,batch:1,binding:'foreign'});assert.throws(()=>f.step(),/frozen continuation/);
 f.api.backend.nextBatch=()=>({settled:true,batch:1,binding:'frozen'});f.step();assert.equal(f.saved.cursor,0);assert.equal(f.saved.batch,1);assert.equal(f.saved.cells[0].at.x,4096);assert.equal(f.saved.binding,'frozen');
 assert.equal(f.saved.batches.length,0);assert(clearingBlocksConstruction(f.saved));
});

test('Two-cell tool reuse and break shortages never skip a cell or switch its required crew',()=>{
 let o=approveClearing(newClearing({id,village:'town',binding:'frozen',origin:{x:0,y:9,z:0},cells:[cell,{...cell,at:{...at,x:3},kind:'tree',tool:'axe'}]}),'miner','miner');
 o=approveClearing(o,'woodcutter','lumberjack');let saved=o,toolUses=0,hasTool=true;
 const api={binding:'frozen',clear:()=>true,put:v=>saved=v,ready(order,c){assert.equal(order.crew[c.kind==='tree'?'lumberjack':'miner'],c.kind==='tree'?'woodcutter':'miner');if(!hasTool)throw Error('Real tool broke; equip a replacement');},backend:{verified:true,begin:()=>({id:'op:'+saved.cursor}),settle(order){toolUses++;hasTool=false;return {id:order.operation.id,cursor:order.cursor,settled:true,sourceReceipt:true,toolReceipt:true,outputReceipt:true};}}};
 clearingStep(saved,api);clearingStep(saved,api);assert.equal(saved.cursor,1);clearingStep(saved,api);assert.equal(saved.state,'pending');assert.match(saved.reason,/broke/);assert.equal(toolUses,1);
 hasTool=true;clearingStep(saved,api);clearingStep(saved,api);assert.equal(saved.cursor,2);clearingStep(saved,api);assert.equal(saved.state,'clear');assert.equal(toolUses,2);
});

test('Clearing survey yields through empty and supporting cells across the entire frozen design',()=>{
 const plan={blocks:Array.from({length:257},(_,x)=>({x,y:x%2,z:0}))};let reads=0;
 const iterator=surveyClearing({plan,origin:{x:0,y:64,z:0},read:()=>{reads++;return {typeId:'minecraft:air'};},protectedAt:()=>false,placedAt:()=>false});
 let result,last=0,turns=0;do{result=iterator.next();assert(reads-last<=32);last=reads;turns++;}while(!result.done);
 assert(turns>8);assert.deepEqual(result.value,[]);
});

test('Shared final inspection resumes bounded work and invalidates already checked foreign edits',()=>{
 const project={id:'fixture',site:{x:0,y:9,z:0}},plan={blocks:[],width:96,height:2,depth:1};
 let reads=0,foreign=false;
 const api={world:nativeMockWorld(),save(){},read(){},protectedAt:()=>false,placedAt:()=>false,entity(){},
  isClear:function*(v,plan,site,checked){for(let x=0;x<96;x++){checked({x,y:10,z:0});reads++;if(x===0&&foreign)return false;if((x+1)%32===0)yield;}return true;}};
 const controls=createClearingControls(api),v={id:'town',residents:[],pending:null};
 v.clearing=approveClearing(newClearing({id,village:'town',binding:clearingBinding(project,plan,project.site),origin:project.site,cells:[]}),'miner','miner');
 controls.step(v,project,plan);assert.equal(reads,32);assert.equal(v.clearing.state,'settling');
 foreign=true;controls.invalidate({x:0,y:10,z:0});controls.step(v,project,plan);assert.equal(v.clearing.state,'pending');assert.equal(v.clearing.cursor,0);
 foreign=false;controls.invalidate({x:0,y:10,z:0});let count=0;
 while(v.clearing.state!=='clear'){const before=reads;controls.step(v,project,plan);assert(reads-before<=32);assert(++count<6);}
 assert.equal(v.clearing.binding,clearingBinding(project,plan,project.site));assert.equal(v.pending,null);assert(api.world.reads.length>=4);assert(api.world.reads.every(k=>k==='living_villages:clearing_native_'+id+'_0_0'));assert.equal(api.world.properties.size,0);
});


test('Yielding review cannot bind earlier preimages to a changed design or overwrite another approval',()=>{
 for(const change of ['plan','site','project','pending','other-order']){
  const project={id:'frozen',site:{x:0,y:64,z:0}},plan={blocks:Array.from({length:65},(_,x)=>({x,y:1,z:0}))};
  let saves=0;const reads=[],v={id:'town',residents:[]};
  const controls=createClearingControls({world:{},save(){saves++;},read(p){reads.push({...p});return {typeId:'minecraft:stone'};},protectedAt:()=>false,placedAt:()=>false,entity(){}});
  const review=controls.review(v,project,plan);assert.equal(review.next().done,false);
  if(change==='plan')plan.blocks[40].x=900;
  if(change==='site')project.site.x=700;
  if(change==='project')project.id='different commission';
  if(change==='pending')v.pending={cursor:17,original:'untouched'};
  if(change==='other-order')v.clearing=approveClearing(order(),'other-worker','miner');
  const concurrent=v.clearing,pending=v.pending;
  assert.throws(()=>{let r;do{r=review.next();}while(!r.done);},/changed during review/);
  assert.equal(saves,0);assert.equal(v.clearing,concurrent);assert.equal(v.pending,pending);
  assert(reads.every(p=>p.x<65),'Reads use the original immutable design and origin');
 }
});

test('Unchanged multi-turn review publishes the exact original frozen binding once',()=>{
 const project={id:'original',site:{x:-20,y:64,z:3}},plan={width:70,height:2,depth:1,blocks:Array.from({length:70},(_,x)=>({x,y:1,z:0}))};
 let saves=0;const v={id:'town',residents:[]},binding=clearingBinding(project,plan,project.site);
 const controls=createClearingControls({world:{},save(){saves++;},read:()=>({typeId:'minecraft:stone'}),protectedAt:()=>false,placedAt:()=>false,entity(){}});
 const it=controls.review(v,project,plan);let r,turns=0;do{r=it.next();turns++;}while(!r.done);
 assert(turns>2);assert.equal(saves,1);assert.equal(r.value,v.clearing);assert.equal(v.clearing.binding,binding);
 assert.equal(v.clearing.cells.length,70);assert.deepEqual(v.clearing.cells[69].at,{x:49,y:65,z:3});
});

test('Control mismatch diagnostics retain exact reviewed states and refuse native work',()=>{
 const project={id:'fixture',site:{x:0,y:9,z:0}},plan={blocks:[{x:2,y:1,z:3}]};
 const before=canonical({typeId:'minecraft:stone',states:{update_bit:false}});
 const actor={id:'miner',isValid:true,dimension:{id:'minecraft:overworld'},location:{x:1.5,y:10,z:3.5}};
 const v={id:'town',residents:[{id:'miner',role:'miner'}],clearing:approveClearing(newClearing({id,village:'town',binding:clearingBinding(project,plan,project.site),origin:project.site,cells:[{...cell,before}]}),'miner','miner')};
 const world=nativeMockWorld(),controls=createClearingControls({world,save(){},entity:()=>actor,read:p=>p.x===2&&p.y===10?{typeId:'minecraft:stone',states:{update_bit:true}}:{typeId:p.y===9?'minecraft:stone':'minecraft:air'},protectedAt:()=>false,placedAt:()=>false});
 controls.step(v,project,plan);assert.equal(v.clearing.state,'pending');assert.equal(v.clearing.cursor,0);assert.equal(v.clearing.cells[0].before,before);
 const diagnostic=JSON.parse(v.clearing.reason.slice(v.clearing.reason.indexOf('{')));
 assert.equal(diagnostic.cursor,0);assert.deepEqual(diagnostic.at,at);assert.equal(diagnostic.expected,before);assert.equal(JSON.parse(diagnostic.observed).states.update_bit,true);assert.equal(world.properties.size,0);
});

test('Bounded clearing approach selects supported visible faces without teleport or unsafe support',()=>{
 const face={x:0,y:12,z:0},actor={location:{x:5.5,y:10,z:.5},getHeadLocation:()=>({x:5.5,y:11.6,z:.5}),dimension:{getBlockFromRay:()=>({block:{location:face}})}};
 let reads=0;const read=p=>{reads++;return {typeId:p.y===9?'minecraft:stone':'minecraft:air'};};
 const result=clearingApproach(actor,{at:face},read,()=>false);assert(result);assert.equal(result.y,10);assert(Math.hypot(result.x+.5-face.x,result.y-face.y,result.z+.5-face.z)<=3.2);assert(reads<=300);
 assert.equal(clearingApproach(actor,{at:face},read,()=>true),null);
 actor.dimension.getBlockFromRay=()=>undefined;assert.equal(clearingApproach(actor,{at:face},read,()=>false),null);
 assert.equal(clearingWorkerIdle({}),true);for(const job of [{pending:{}},{task:{excavation:{}}},{timberDelivery:{}},{renewRoot:{}},{task:{assigned:true}}])assert.equal(clearingWorkerIdle(job),false);
});

test('Unknown-history ore needs separate authenticated exact-source attestation and rejects edits',()=>{
 const project={id:'fixture',site:{x:0,y:9,z:0}},plan={blocks:[{x:2,y:1,z:3}]},source={typeId:'minecraft:diamond_ore',states:{}};
 const player={id:'real-player',typeId:'minecraft:player',isValid:true,location:{x:2,y:10,z:4},dimension:{id:'minecraft:overworld',getEntities:()=>[]}},world=nativeMockWorld();world.getAllPlayers=()=>[player];
 let placed=false,protectedFace=false;const controls=createClearingControls({world,save(){},read:()=>source,protectedAt:()=>protectedFace,placedAt:()=>placed,entity(){}}),v={id:'town',residents:[]};
 const review=controls.review(v,project,plan);let r;do{r=review.next();}while(!r.done);const cell=v.clearing.cells[0];assert.equal(v.clearing.naturalConfirmations,undefined);
 assert.throws(()=>controls.attest(v,project,plan,{id:'console'},cell),/confirming player/);
 placed=true;assert.throws(()=>controls.attest(v,project,plan,player,cell),/protected|cannot be confirmed/);placed=false;
 protectedFace=true;assert.throws(()=>controls.attest(v,project,plan,player,cell),/protected|cannot be confirmed/);protectedFace=false;
 source.states={changed:true};assert.throws(()=>controls.attest(v,project,plan,player,cell),/protected|cannot be confirmed/);source.states={};
 controls.attest(v,project,plan,player,cell);const proof=v.clearing.naturalConfirmations['2,10,3'];assert.equal(proof.player,player.id);assert.equal(proof.before,cell.before);assert.equal(proof.binding,v.clearing.binding);
 project.id='foreign';assert.throws(()=>controls.attest(v,project,plan,player,cell),/unchanged exact source/);
});
