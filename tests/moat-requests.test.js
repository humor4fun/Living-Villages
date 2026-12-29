import test from 'node:test';
import assert from 'node:assert/strict';
import {createMoatRequests,parseMoatCommand,BEDROCK_MOAT_PENDING} from '../packs/living_villages_bp/scripts/moat-requests.js';
import {MOAT_VESSEL_RECEIPT,surveyMoatNativePackages} from '../packs/living_villages_bp/scripts/moat-native-payments.js';
// Read-only native doubles: any cloning, serialization, mutation or movement
// would fail this public-boundary suite. This is not native durability evidence.
const forbidden=()=>assert.fail('No native item/world mutation before proven world authority');
function inventory(size=27){return {isValid:true,size,items:[],getItem(n){return this.items[n];},moveItem:forbidden,setItem:forbidden};}
function vessel(mode,receipt){
 const bucket={typeId:`minecraft:${mode}_bucket`,amount:1,maxAmount:1,nameTag:'original name',getLore:()=>['original lore'],clone:forbidden,toJSON:forbidden};
 const bag=inventory(64);bag.items[0]=bucket;
 return {typeId:'minecraft:bundle',amount:1,getComponent:()=>({container:bag}),getDynamicProperty:k=>k===MOAT_VESSEL_RECEIPT?receipt:undefined,clone:forbidden,toJSON:forbidden};
}
function fixture(cells=40){
 const source=inventory(),collector=inventory(),at={x:0,y:80,z:2};
 source.items=[vessel('water'),vessel('water'),vessel('lava'),vessel('lava')];
 const player={id:'actual-player',typeId:'minecraft:player',isValid:true,dimension:{id:'minecraft:overworld'},location:{x:0,y:81,z:0},getComponent:()=>({container:source})};
 const builder={id:'assigned-builder',typeId:'living_villages:builder',isValid:true,dimension:player.dimension,location:{...player.location}};
 const building={name:'Old layout',id:'moated_fortress',variant:0,origin:{x:0,y:80,z:0},moatClaim:{version:1,id:'moat:original',origin:{x:0,y:80,z:0},cells:Array.from({length:cells},(_,x)=>({x:x+10,y:81,z:0})),fillableCount:cells,migration:'legacy-uncredited',revision:0}};
 const village={id:'original-village',builderId:builder.id,completed:[building]};
 const actors=new Map([[player.id,player],[builder.id,builder]]),overrides=new Map();let tick=10,paused=false;
 const block={typeId:'minecraft:chest',getComponent:()=>({container:collector})};
 const read=p=>{const key=`${p.x},${p.y},${p.z}`;if(overrides.has(key))return overrides.get(key);if(key==='0,80,2')return block;return p.y===79?{typeId:'minecraft:stone',isSolid:true}:{typeId:'minecraft:air',isAir:true};};
 const options={getVillages:()=>[village],read,entity:id=>actors.get(id),now:()=>tick,paused:()=>paused};
 const requests=createMoatRequests(options);
 return {source,collector,at,player,builder,building,village,actors,overrides,block,options,requests,setTick:n=>tick=n,setPaused:p=>paused=p,
  approve(){return requests.approveCollector(player,village.id,building,at);},request(mode='water'){return requests.request(player,village.id,building,mode);}};
}
for(const mode of ['water','lava'])for(const cells of [1,20,21,40])test(`Public ${mode}/${cells} prices actual original packages but refuses before all payment/world writes`,()=>{
 const f=fixture(cells),before=[...f.source.items];f.approve();const r=f.request(mode);
 assert.equal(r.cost,mode==='water'?2:Math.ceil(cells/20));assert.equal(r.charged,0);assert.equal(r.refund,0);assert.equal(r.state,'refused-before-payment');
 assert.deepEqual(r.pendingRequirements,BEDROCK_MOAT_PENDING);assert.deepEqual(f.source.items,before);assert.deepEqual(f.collector.items,[]);
 assert.throws(()=>f.request(mode),/Approve/); // Consent consumed once; not a paid operation or durable lock.
 f.approve();assert.equal(f.request(mode).charged,0);
});
test('Read-only package survey excludes loose buckets, extra contents, reserved or unknown receipts without guessing metadata',()=>{
 const f=fixture();f.source.items.push({typeId:'minecraft:water_bucket',amount:1,maxAmount:1});
 f.source.items.push(vessel('water','unknown unfinished receipt'));const extra=vessel('water');extra.getComponent().container.items[1]={typeId:'minecraft:stone',amount:1};f.source.items.push(extra);
 const s=surveyMoatNativePackages(f.source,'water',40);assert.deepEqual(s,{cost:2,available:2,shortage:0,slots:[0,1],reserved:1});
 assert.deepEqual(surveyMoatNativePackages(undefined,'dry',40),{cost:0,available:0,shortage:0,slots:[],reserved:0});
});
test('No command payload, copy of a player, console actor or wrong live entity can borrow requester authority',()=>{
 const f=fixture();for(const actor of [undefined,{...f.player},null,{...f.player,typeId:'minecraft:armor_stand'}])assert.throws(()=>f.requests.request(actor,f.village.id,f.building,'water'),/current player/);
 f.actors.delete(f.player.id);assert.throws(()=>f.request('dry'),/current player/);
});
test('Paused, hostile, distant, unloaded and stale original building requests preserve all state',()=>{
 const changes=[f=>f.setPaused(true),f=>f.village.faction='pillager',f=>f.village.defeated=true,f=>f.player.location.x=200,
  f=>f.player.dimension={id:'minecraft:nether'},f=>f.player.isValid=false,f=>f.village.completed=[{...f.building}],f=>f.building.moatClaim.origin.x++];
 for(const change of changes){const f=fixture();change(f);assert.throws(()=>f.request('dry'));assert.equal(f.source.items.length,4);assert.deepEqual(f.collector.items,[]);}
});
test('Collector consent belongs to actual player, one saved basin and live endpoint; never exclusive chest property rights',()=>{
 const f=fixture();f.approve();const second={...f.player,id:'other-player'};f.actors.set(second.id,second);
 assert.throws(()=>f.requests.request(second,f.village.id,f.building,'water'),/Approve/);
 assert.equal(f.request().charged,0);
 f.approve();f.building.moatClaim.revision++;assert.throws(()=>f.request(),/Approve/);
});
test('Expiry, backwards clock, new controller after reload, native container replacement or unload invalidate consent',()=>{
 for(const change of [f=>f.setTick(1211),f=>f.setTick(9),f=>f.collector.isValid=false,
  f=>f.block.getComponent=()=>({container:inventory()}),f=>f.block.typeId='minecraft:barrel']){
  const f=fixture();f.approve();change(f);assert.throws(()=>f.request());assert.equal(f.source.items.length,4);
 }
 const f=fixture();f.approve();const reload=createMoatRequests(f.options);assert.throws(()=>reload.request(f.player,f.village.id,f.building,'water'),/Approve/);
});
test('Approval rejects double chests, aliased source, unloaded targets, bad coordinates and inaccessible standing space',()=>{
 for(const change of [f=>f.collector.size=54,f=>f.block.getComponent=()=>({container:f.source}),f=>f.block.typeId='minecraft:hopper',
  f=>f.overrides.set('0,80,2',undefined),f=>{for(const [x,z] of [[1,2],[-1,2],[0,3],[0,1]])f.overrides.set(`${x},80,${z}`,{typeId:'minecraft:stone'});}]){
  const f=fixture();change(f);assert.throws(()=>f.approve());
 }
 const f=fixture();for(const at of [{x:.5,y:80,z:2},{x:20,y:80,z:2},{x:0,y:NaN,z:2}])assert.throws(()=>f.requests.approveCollector(f.player,f.village.id,f.building,at));
});
test('Blocked, foreign-fluid and unloaded cells appear at exact coordinates and refuse before payment',()=>{
 const f=fixture();f.approve();f.overrides.set('10,81,0',undefined);f.overrides.set('11,81,0',{typeId:'minecraft:water'});f.overrides.set('12,81,0',{typeId:'minecraft:diamond_block'});
 const r=f.requests.inspect(f.player,f.village.id,f.building);assert.equal(r.paidAvailable,false);for(const x of [10,11,12])assert.ok(r.problems.some(p=>p.startsWith(`${x}, 81, 0:`)));
 assert.throws(()=>f.request(),/Load this basin cell/);assert.equal(f.source.items.length,4);
});
test('Insufficient original packages, occupied refund slots and missing assigned staff report problems without charging',()=>{
 const f=fixture();f.approve();f.source.items[1]=undefined;assert.throws(()=>f.request(),/found 1/);
 f.source.items[1]=vessel('water');f.collector.items=Array(27).fill({typeId:'minecraft:diamond'});assert.throws(()=>f.request(),/2 empty package slots/);
 f.collector.items=[];f.builder.isValid=false;assert.throws(()=>f.request(),/assigned village builder/);assert.equal(f.source.items.filter(Boolean).length,4);
});
test('Dry is free and preserves legacy/outside/player fluid and blocks even with no staff or endpoint',()=>{
 const f=fixture();f.actors.delete(f.builder.id);f.overrides.set('10,81,0',{typeId:'minecraft:water'});f.overrides.set('9,81,0',{typeId:'minecraft:lava'});
 const before=JSON.stringify(f.building);assert.equal(f.request('dry').state,'unpaid-dry-noop');assert.equal(f.request('dry').refund,0);assert.equal(JSON.stringify(f.building),before);
 assert.equal(f.options.read({x:10,y:81,z:0}).typeId,'minecraft:water');assert.equal(f.options.read({x:9,y:81,z:0}).typeId,'minecraft:lava');
});
test('Unknown/newer paid records cannot be reinterpreted as unpaid dry, legacy credit or refund permission',()=>{
 for(const change of [f=>f.building.moatPaid={},f=>f.building.moatPayment={},f=>f.building.moatOperation={},f=>f.village.moatOperations=[],f=>f.building.moatClaim.paid=true]){
  const f=fixture();change(f);assert.throws(()=>f.request('dry'),/original checked recovery adapter/);assert.throws(()=>f.approve(),/recovery/);assert.equal(f.source.items.length,4);
 }
});
test('Reentrant requests serialize by actual requester/basin and release guards after failure, without permanent locks',()=>{
 const f=fixture();const original=f.options.read;let nested=false;
 // Coordinator closes over the function; its test adapter delegates to a mutable read hook.
 const options={...f.options,read:p=>{if(!nested){nested=true;assert.throws(()=>requests.request(f.player,f.village.id,f.building,'dry'),/Another moat request/);}return original(p);}};
 const requests=createMoatRequests(options);requests.approveCollector(f.player,f.village.id,f.building,f.at);
 assert.equal(requests.request(f.player,f.village.id,f.building,'dry').cost,0);
 assert.equal(requests.forgetCollector(f.player,f.village.id,f.building).state,'approval-forgotten');
});
test('Moat commands accept explicit actions/integers only, never caller costs, owners or publication booleans',()=>{
 assert.deepEqual(parseMoatCommand(''),{action:'list'});assert.deepEqual(parseMoatCommand('lava 2'),{action:'lava',index:2});
 assert.deepEqual(parseMoatCommand('collector 1 -10 80 2'),{action:'collector',index:1,at:{x:-10,y:80,z:2}});
 for(const raw of ['water 1 0','dry 0','dry -1','water 1 {"published":true}','collector 1 0 1','collector 1 0 80.5 2','collector 1 0 Infinity 2','{"owner":"actual-player"}','preview 9007199254740992','water 1\u0000'])assert.throws(()=>parseMoatCommand(raw));
});

test('Explicit list payload supports native command syntax while preserving internal empty-message compatibility',()=>{
 for(const raw of ['list','  list  ','','   '])assert.deepEqual(parseMoatCommand(raw),{action:'list'});
 for(const raw of ['list 1','list {"owner":"actual-player"}','list\u0000','LIST'])assert.throws(()=>parseMoatCommand(raw));
});
