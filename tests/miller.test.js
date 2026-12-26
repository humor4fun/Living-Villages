import test from 'node:test';
import assert from 'node:assert/strict';
import {createServiceOrders} from '../packs/living_villages_bp/scripts/service-orders.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {FLOUR,PROCESSING,millingReady,millerPolicy,processingStock} from '../packs/living_villages_bp/scripts/miller-plan.js';
import {millerContext} from '../packs/living_villages_bp/scripts/miller.js';
import {millingSignature} from '../packs/living_villages_bp/scripts/miller-signature.js';
import {blueprint,CATALOG_VARIANTS} from '../packs/living_villages_bp/scripts/blueprints.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {IngredientBundle} from './baker-bundle-fixtures.mjs';
import {workerItem} from '../packs/living_villages_bp/scripts/worker-stores.js';
import {stockCategory} from '../packs/living_villages_bp/scripts/storekeeper.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';

function fixture(){
 const f=workerFixture(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0},from=f.chest(source),to=f.chest(destination);
 from.setItem(0,new IngredientBundle([new SupplyItem('minecraft:wheat',24)]));from.setItem(1,new SupplyItem('minecraft:wheat_seeds',16));
 for(const p of [source,destination]){f.read({...p,z:p.z-1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y-1}).setType('minecraft:stone');}
 const records=new Map(),disk=new Map();let blocked='',fault;
 const adapter=createNativeServiceAdapter({stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:SupplyItem,millerReady:()=>{if(blocked)throw Error(blocked);},bakerReady:()=>{if(blocked)throw Error(blocked);}});
 const put=o=>{if(fault?.(o,false))throw Error('before save');disk.set(o.id,structuredClone(o));records.set(o.id,o);if(fault?.(o,true))throw Error('after save');return o;};
 const engine=()=>createServiceOrders({records,put,adapter,ready(){if(blocked)throw Error(blocked);}});
 const request={id:'mill:1',village:'town',staff:f.actor.id,role:'miller',service:'miller_flour',definition:1,source,destination,slot:0,seedReserve:16,grainReserve:16,flourTarget:64};
 const run=s=>{for(let i=0;i<7;i++)s.step(request.id);};
 const reload=()=>{records.clear();for(const [id,o]of disk)records.set(id,structuredClone(o));return engine();};
 const counts=()=>processingStock([from,to],SupplyItem,workerItem);
 return {...f,source,destination,from,to,records,disk,adapter,request,engine,run,reload,counts,block:s=>blocked=s,fault:f=>fault=f};
}
test('Miller pays exactly three wheat for three flour, preserving whole-batch surplus and native metadata',()=>{
 const f=fixture(),s=f.engine();f.from.getItem(0);s.enqueue(f.request);f.run(s);
 assert.equal(f.counts()['minecraft:wheat'],21);assert.equal(f.counts()[FLOUR],3);assert.equal(f.counts()['minecraft:wheat_seeds'],16);assert.equal(f.to.getItem(0).typeId,'minecraft:bundle');
 f.run(f.reload());assert.equal(f.counts()[FLOUR],3);assert.equal(stockCategory(FLOUR),'food');
});
test('Flour is consumed by the existing paid Baker contract without changing wheat bread',()=>{
 const f=fixture();f.request.service='baker_flour';f.request.role='baker';f.from.setItem(0,new IngredientBundle([new SupplyItem(FLOUR,12)]));const s=f.engine();s.enqueue(f.request);f.run(s);assert.equal(f.counts()[FLOUR],9);assert.equal(f.counts()['minecraft:bread'],1);assert.deepEqual(PROCESSING.baker_bread,{input:'minecraft:wheat',count:3,output:'minecraft:bread',yield:1,role:'baker'});
});
for(const why of ['seed','emergency','target','whole batch','full','fixture','staff'])test(`Miller refuses ${why} pressure without any debit`,()=>{
 const f=fixture();
 if(why==='seed')f.from.setItem(1,new SupplyItem('minecraft:wheat_seeds',15));
 if(why==='emergency')f.request.grainReserve=22;
 if(why==='target')f.request.flourTarget=0;
 if(why==='whole batch')f.request.flourTarget=2;
 if(why==='full')for(let i=0;i<27;i++)f.to.setItem(i,new SupplyItem('minecraft:stone',64));
 if(why==='fixture'||why==='staff')f.block(why+' missing');
 const before=f.counts(),s=f.engine();s.enqueue(f.request);f.run(s);assert.deepEqual(f.counts(),before);assert.equal(f.records.get('mill:1').state,'waiting');
});
test('Reserve/target configuration fails closed, independent of unlimited downstream bread demand',()=>{
 for(const value of [-1,3457,1.5,'16',NaN])assert.throws(()=>millerPolicy({seedReserve:value}));
 for(let demand=1;demand<200;demand++){
  assert.throws(()=>millingReady({'minecraft:wheat':18,'minecraft:wheat_seeds':16},{}),/Grain shortage/);
  assert.throws(()=>millingReady({'minecraft:wheat':3456,'minecraft:wheat_seeds':15},{}),/Seed shortage/);
 }
 assert.doesNotThrow(()=>millingReady({'minecraft:wheat':19,'minecraft:wheat_seeds':16,[FLOUR]:61},{}));
 assert.throws(()=>millingReady({'minecraft:wheat':19,'minecraft:wheat_seeds':16,[FLOUR]:62},{}),/whole batch/);
});
for(const phase of ['queued','working','prepared','completed'])for(const after of [false,true])test(`Miller no-replay reload at ${phase}/${after}`,()=>{
 const f=fixture();let fired=false;f.fault((o,edge)=>!fired&&o.state===phase&&edge===after&&(fired=true));
 try{const s=f.engine();s.enqueue(f.request);f.run(s);}catch{}
 assert(fired);f.fault(null);if(f.disk.has('mill:1'))f.run(f.reload());const counts=f.counts();assert(counts[FLOUR]===3&&counts['minecraft:wheat']===21||!counts[FLOUR]&&counts['minecraft:wheat']===24);if(f.disk.has('mill:1'))f.run(f.reload());assert.deepEqual(f.counts(),counts);
});
for(const after of [false,true])test(`Miller native transfer interference ${after} retains one paid package`,()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);f.from.moveItem=(...args)=>{if(after)move(...args);throw Error('native interruption');};f.run(s);
 assert.equal(f.counts()[FLOUR],3);f.block('windmill lost');f.run(f.reload());assert.equal(f.counts()[FLOUR],3);f.block('');f.from.moveItem=move;f.run(f.reload());assert.equal(f.counts()[FLOUR],3);assert.equal(f.counts()['minecraft:wheat'],21);
});
test('Player/hopper collection of paid package, cancellation and source replacement never replay',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);let picked;const move=f.from.moveItem.bind(f.from);f.from.moveItem=(...args)=>{move(...args);picked=f.to.getItem(0);f.to.setItem(0,undefined);throw Error('collected');};f.run(s);f.from.moveItem=move;f.from.setItem(0,new SupplyItem('minecraft:diamond',1));f.reload().cancel('mill:1');f.run(f.reload());assert.equal(f.from.getItem(0).typeId,'minecraft:diamond');assert.equal(processingStock([{size:1,getItem:()=>picked}],SupplyItem,workerItem)[FLOUR],3);assert.equal(f.counts()[FLOUR],undefined);
});
test('Reserve edits and output edits between attendance and commit are rechecked',()=>{
 const f=fixture(),plan=f.adapter.prepare(f.request);f.from.setItem(1,undefined);assert.throws(()=>plan.commit(),/Seed shortage/);assert.equal(f.counts()['minecraft:wheat'],24);f.from.setItem(1,new SupplyItem('minecraft:wheat_seeds',16));f.to.setItem(0,new SupplyItem('minecraft:stone',64));assert.throws(()=>plan.commit(),/changed/);assert.equal(f.counts()[FLOUR],undefined);
});
test('Actual windmill families have structural/sail signatures and grinding equipment',()=>{
 for(const variant of CATALOG_VARIANTS.windmill)for(const palette of [PALETTES.plains,PALETTES.desert]){
  const plan=blueprint('windmill',variant,palette,77,3),signature=millingSignature(plan.blocks);assert(signature.some(c=>c.type==='minecraft:grindstone'),variant);assert(signature.length>20&&signature.length<512,variant);assert(signature.some(c=>c.y>8),variant);
 }
});
test('Miller uses real saved layout/palette, home and slot; isolated grindstone and wrong site/role fail',()=>{
 const f=workerFixture(),b={id:'windmill',variant:'post_mill',palette:PALETTES.desert,layoutSeed:18,decorVersion:3,origin:{x:30,y:64,z:30}},plan=blueprint(b.id,b.variant,b.palette,b.layoutSeed,b.decorVersion),slot=workplacesFor(b).find(s=>s.role==='miller');f.v.completed=[b];
 const r={role:'miller',home:{building:'windmill:post_mill',bed:0},work:{building:'windmill:post_mill',slot:String(slot.slot)}};
 // Windmill homes may be external: resolve a real registered cottage bed.
 const home={id:'cottage',variant:'legacy',origin:{x:0,y:64,z:0}};f.v.completed.push(home);const bed=housingSlots([home])[0];r.home={building:bed.building,bed:bed.bed};for(const z of [0,1])f.read({x:Math.floor(bed.location.x),y:bed.location.y,z:Math.floor(bed.location.z)+z}).setType('minecraft:bed');
 const stand={x:b.origin.x+slot.x,y:b.origin.y+slot.y,z:b.origin.z+slot.z};f.actor.location={...stand};
 const station={x:b.origin.x+slot.station.x,y:b.origin.y+slot.station.y,z:b.origin.z+slot.station.z};f.read(station).setType(slot.stationType);f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 const args={v:f.v,r,actor:f.actor,read:f.read,job:f.job,go:f.api.go,now:0};assert.throws(()=>millerContext(args),/windmill structure/);
 for(const c of millingSignature(plan.blocks))f.read({x:b.origin.x+c.x,y:b.origin.y+c.y,z:b.origin.z+c.z}).setType(c.type);
 assert.deepEqual(millerContext(args),station);r.role='baker';assert.throws(()=>millerContext(args),/Miller/);r.role='miller';r.work.building='bakery:bakers_home';assert.throws(()=>millerContext(args),/windmill workstation/);
});
test('Wrong service role cannot enqueue a milling debit and store aliasing cannot double-count reserves',()=>{
 const f=fixture();assert.throws(()=>f.engine().enqueue({...f.request,role:'baker'}),/assigned staff/);assert.throws(()=>f.adapter.prepare({...f.request,destination:f.source}),/separate stores/);assert.equal(f.counts()['minecraft:wheat'],24);
});
test('Milling stock survey is bounded and refuses partial target accounting',()=>{
 const huge={size:4097,getItem:()=>undefined};assert.throws(()=>processingStock([huge],SupplyItem,workerItem),/budget exceeded/);
});
test('Registered workforce scheduler mills at the saved real windmill and leaves idle reserves in place',async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 const f=workerFixture(),b={id:'windmill',variant:'post_mill',palette:PALETTES.plains,layoutSeed:0,decorVersion:3,origin:{x:20,y:64,z:20}},home={id:'cottage',variant:'legacy',origin:{x:0,y:64,z:0}};f.v.completed=[b,home];
 const slot=workplacesFor(b).find(s=>s.role==='miller'),stand={x:b.origin.x+slot.x,y:b.origin.y+slot.y,z:b.origin.z+slot.z},station={x:b.origin.x+slot.station.x,y:b.origin.y+slot.station.y,z:b.origin.z+slot.station.z};
 const plan=blueprint(b.id,b.variant,b.palette,b.layoutSeed,b.decorVersion);for(const c of millingSignature(plan.blocks))f.read({x:b.origin.x+c.x,y:b.origin.y+c.y,z:b.origin.z+c.z}).setType(c.type);
 f.read(station).setType(slot.stationType);for(const dy of [0,1])f.read({...stand,y:stand.y+dy}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 const bed=housingSlots([home])[0];for(const dz of [0,1])f.read({x:Math.floor(bed.location.x),y:bed.location.y,z:Math.floor(bed.location.z)+dz}).setType('minecraft:bed');
 const r={id:f.actor.id,kind:'custom',role:'miller',manualRole:true,home:{building:bed.building,bed:bed.bed},work:{building:'windmill:post_mill',slot:String(slot.slot)}};f.v.residents=[r];f.actor.location={...stand};
 const source={...stand,x:stand.x-2},destination={...stand,x:stand.x+2};const from=f.chest(source),to=f.chest(destination);from.setItem(0,new IngredientBundle([new SupplyItem('minecraft:wheat',24)]));from.setItem(1,new SupplyItem('minecraft:wheat_seeds',16));for(const p of [source,destination]){f.read({...p,z:p.z-1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y+1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y-1}).setType('minecraft:stone');}
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[destination]});const job=w.getJob(f.v,r);w.api.put({...job,store:source});
 w.services.enqueue({id:'scheduled-mill',village:f.v.id,staff:r.id,role:'miller',service:'miller_flour',definition:1,source,destination,slot:0});
 const observation=w.processingObservation(f.v,r,'miller_flour');assert.equal(observation.ready,true,observation.reason);assert.equal(observation.counts['minecraft:wheat'],24);assert.equal(from.getItem(0).getComponent('minecraft:inventory').container.getItem(0).amount,24);
 for(let n=0;n<3;n++)w.tick();assert.equal(w.services.records.get('scheduled-mill').state,'completed');const stock=processingStock([from,to],SupplyItem,workerItem);assert.equal(stock[FLOUR],3);assert.equal(stock['minecraft:wheat'],21);assert.equal(stock['minecraft:wheat_seeds'],16);
 for(let n=0;n<5;n++)w.tick();assert.deepEqual(processingStock([from,to],SupplyItem,workerItem),stock);
});
for(const alias of [false,true])for(const hold of ['native-transfer','station-loss'])test(`Two Millers serialize retained output across reload (${hold}, alias=${alias})`,()=>{
 const f=fixture(),sourceB={x:2,y:64,z:0},b=f.chest(sourceB),destinationB=alias?{...f.destination,z:f.destination.z+1}:f.destination;
 b.setItem(0,new IngredientBundle([new SupplyItem('minecraft:wheat',24)]));b.setItem(1,new SupplyItem('minecraft:wheat_seeds',16));
 f.to.setItem(0,new SupplyItem(FLOUR,61));
 if(alias)f.read(destinationB).setType('minecraft:chest');
 for(const p of [sourceB,destinationB]){const side={...p,x:p.x+1};f.read(side).setType('minecraft:air');f.read({...side,y:p.y+1}).setType('minecraft:air');f.read({...side,y:p.y-1}).setType('minecraft:stone');}
 // Both halves expose the same native inventory in this MOCK; real halves are
 // covered by the headless source regression. No JSON inventory proves native IO.
 const container=p=>alias&&p.x===destinationB.x&&p.z===destinationB.z?f.to:f.stores.container(p);
 const stores={...f.stores,container};let lost=false;
 const adapter=createNativeServiceAdapter({stores,read:f.read,entity:()=>f.actor,ItemStack:SupplyItem,millerReady:o=>{if(lost&&o.staff===f.request.staff)throw Error('Miller A station missing');}});
 const put=o=>{f.disk.set(o.id,structuredClone(o));f.records.set(o.id,o);return o;};
 const engine=()=>createServiceOrders({records:f.records,put,adapter,ready(){}});
 const reload=()=>{f.records.clear();for(const [id,o]of f.disk)f.records.set(id,structuredClone(o));return engine();};
 const requestB={...f.request,id:'mill:2',staff:'miller-b',source:sourceB,destination:destinationB};
 let s=engine();s.enqueue(f.request);s.enqueue(requestB);
 const move=f.from.moveItem.bind(f.from);f.from.moveItem=()=>{lost=hold==='station-loss';throw Error('Native transfer retained at source');};
 for(let n=0;n<3;n++)s.step('mill:1');
 assert.equal(f.records.get('mill:1').state,'prepared');assert.equal(processingStock([f.from],SupplyItem,workerItem)[FLOUR],3);assert.equal(f.to.getItem(0).amount,61);
 for(let restart=0;restart<3;restart++){
  s=reload();for(let n=0;n<6;n++)s.step('mill:2');
  assert.equal(f.records.get('mill:2').state,'waiting');assert.match(f.records.get('mill:2').reason,/retained milling batch/);
  assert.equal(processingStock([b],SupplyItem,workerItem)['minecraft:wheat'],24);assert.equal(f.to.getItem(0).amount,61);
 }
 // Splitting/destroying an alias must not erase its restorable target domain.
 if(alias)f.read(destinationB).setType('minecraft:barrel');
 s.step('mill:2');assert.equal(processingStock([b],SupplyItem,workerItem)['minecraft:wheat'],24);
 lost=false;f.from.moveItem=move;s=reload();s.step('mill:1');assert.equal(f.records.get('mill:1').state,'completed');
 for(let n=0;n<6;n++)s.step('mill:2');
 const counts=processingStock([f.to],SupplyItem,workerItem);assert.equal(counts[FLOUR],64);assert.equal(processingStock([b],SupplyItem,workerItem)['minecraft:wheat'],24);assert.match(f.records.get('mill:2').reason,/Flour target/);
});
