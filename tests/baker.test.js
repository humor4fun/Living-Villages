import test from 'node:test';
import assert from 'node:assert/strict';
import {createServiceOrders} from '../packs/living_villages_bp/scripts/service-orders.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {bakerContext} from '../packs/living_villages_bp/scripts/baker.js';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {IngredientBundle,nativeTotals} from './baker-bundle-fixtures.mjs';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';

function bakery(){
 const f=workerFixture(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0};
 const from=f.chest(source),to=f.chest(destination);from.setItem(0,new IngredientBundle());
 for(const p of [source,destination]){f.read({...p,x:p.x+1}).setType('minecraft:air');f.read({...p,x:p.x+1,y:63}).setType('minecraft:stone');}
 const records=new Map(),disk=new Map();let reason='',fault;
 const put=(o,id)=>{if(fault?.(o,'before'))throw Error('restart');if(o){disk.set(o.id,structuredClone(o));records.set(o.id,o);}else{disk.delete(id);records.delete(id);}if(fault?.(o,'after'))throw Error('restart');return o;};
 const adapter=createNativeServiceAdapter({stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:SupplyItem,bakerReady:()=>{if(reason)throw Error(reason);}});
 const engine=()=>createServiceOrders({records,put,adapter,ready(){if(reason)throw Error(reason);}});
 const request={id:'bread:1',village:'town',staff:f.actor.id,role:'baker',service:'baker_bread',definition:1,source,destination,slot:0};
 const run=s=>{for(let i=0;i<6;i++)s.step(request.id);};
 const reload=()=>{records.clear();for(const [id,o]of disk)records.set(id,structuredClone(o));return engine();};
 return {...f,source,destination,from,to,records,disk,adapter,request,engine,run,reload,block:s=>reason=s,fault:f=>fault=f};
}
test('Exact three-wheat batch returns the real ingredient bundle with one bread',()=>{const f=bakery();f.from.setItem(0,new IngredientBundle([new SupplyItem('minecraft:wheat',3)]));const s=f.engine();s.enqueue(f.request);f.run(s);assert.equal(f.from.getItem(0),undefined);assert.deepEqual(nativeTotals(f.to),{wheat:0,bread:1});});
test('Bread order uses native Container calls, debits only three wheat and delivers one selected food receipt',()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);f.run(s);
 assert.equal(f.from.getItem(0),undefined);assert.equal(f.to.getItem(0).typeId,'minecraft:bundle');assert.deepEqual(nativeTotals(f.to),{wheat:9,bread:1});
 assert.equal(f.records.get('bread:1').state,'completed');assert.match(f.records.get('bread:1').reason,/3 wheat paid/);f.run(f.reload());assert.deepEqual(nativeTotals(f.from,f.to),{wheat:9,bread:1});
});
for(const why of ['Baker dead','Workstation broken','Worker unloaded','Settlement paused'])test(`Bread waits safely for ${why}`,()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);f.block(why);f.run(s);assert.deepEqual(nativeTotals(f.from,f.to),{wheat:12,bread:0});assert.equal(f.to.getItem(0),undefined);assert.equal(f.records.get('bread:1').reason,why);f.block('');f.run(s);assert.deepEqual(nativeTotals(f.from,f.to),{wheat:9,bread:1});
});
test('Missing, special or wrong ingredients and output interference never create food',()=>{
 for(const kind of ['missing','wrong','named','full']){
  const f=bakery(),s=f.engine();s.enqueue(f.request);
  if(kind==='missing')f.from.setItem(0,new IngredientBundle([new SupplyItem('minecraft:wheat',2)]));
  if(kind==='wrong')f.from.setItem(0,new IngredientBundle([new SupplyItem('minecraft:sugar',12)]));
  if(kind==='named'){const item=new SupplyItem('minecraft:wheat',12);item.nameTag='Player seed';f.from.setItem(0,new IngredientBundle([item]));}
  if(kind==='full')for(let i=0;i<27;i++)f.to.setItem(i,new SupplyItem('minecraft:stone',64));
  f.run(s);assert.equal(f.records.get('bread:1').state,'waiting');assert.notEqual(f.to.getItem(0)?.typeId,'minecraft:bread');
 }
 const f=bakery(),plan=f.adapter.prepare({...f.request,version:1});f.from.setItem(0,new IngredientBundle([new SupplyItem('minecraft:carrot',3)]));assert.throws(()=>plan.commit(),/3 plain wheat/);assert.equal(f.to.getItem(0),undefined);
});
for(const boundary of ['queued','working','prepared','completed'])for(const edge of ['before','after'])test(`Bread no-replay intent restart ${boundary}/${edge}`,()=>{
 const f=bakery();let fired=false;f.fault((o,e)=>{if(fired||o.state!==boundary||e!==edge)return false;fired=true;return true;});
 try{const s=f.engine();s.enqueue(f.request);f.run(s);}catch{}
 assert(fired);f.fault(null);const s=f.reload();if(f.records.has('bread:1'))f.run(s);
 const totals=nativeTotals(f.from,f.to);assert(totals.wheat===12&&totals.bread===0||totals.wheat===9&&totals.bread===1);f.run(f.reload());assert.deepEqual(nativeTotals(f.from,f.to),totals);
});
test('Bread native output failure retains a whole real package and reload delivers without losing or repaying wheat',()=>{
 for(const afterWrite of [false,true]){
  const f=bakery(),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);
  f.from.moveItem=(...args)=>{if(afterWrite)move(...args);throw Error('interrupted native delivery');};
  f.run(s);assert.deepEqual(nativeTotals(f.from,f.to),{wheat:9,bread:1});
  f.from.moveItem=move;f.run(f.reload());assert.deepEqual(nativeTotals(f.from,f.to),{wheat:9,bread:1});assert.deepEqual(nativeTotals(f.to),{wheat:9,bread:1});
 }
});
for(const afterWrite of [false,true])test(`Outer native package replacement failure ${afterWrite?'after':'before'} cannot lose a batch`,()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);const set=f.from.setItem.bind(f.from);
 f.from.setItem=(...args)=>{if(afterWrite)set(...args);throw Error('outer native write failure');};f.run(s);
 f.from.setItem=set;f.run(f.reload());assert.deepEqual(nativeTotals(f.from,f.to),afterWrite?{wheat:9,bread:1}:{wheat:12,bread:0});
});
test('Paid native package survives death/unload, output edits and cancellation without guessed refunds',()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);f.from.moveItem=()=>{throw Error('unloaded output');};f.run(s);
 f.from.moveItem=move;f.block('Baker dead');f.run(f.reload());assert.deepEqual(nativeTotals(f.from),{wheat:9,bread:1});
 f.block('');for(let n=0;n<27;n++)f.to.setItem(n,new SupplyItem('minecraft:stone',64));f.run(f.reload());assert.deepEqual(nativeTotals(f.from),{wheat:9,bread:1});
 f.reload().cancel('bread:1');f.run(f.reload());assert.equal(f.records.get('bread:1').state,'cancelled');assert.deepEqual(nativeTotals(f.from),{wheat:9,bread:1});
});
test('Player can collect the paid package after a throwing delivery; native ownership prevents replay',()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);let collected;const move=f.from.moveItem.bind(f.from);
 f.from.moveItem=(...args)=>{move(...args);collected=f.to.getItem(0);f.to.setItem(0,undefined);throw Error('interruption after collection');};
 f.run(s);f.from.moveItem=move;f.run(f.reload());assert.deepEqual(nativeTotals(f.from,f.to),{wheat:0,bread:0});assert.deepEqual(nativeTotals({size:1,getItem:()=>collected}),{wheat:9,bread:1});
});
test('Exact native bundle metadata and unrelated contents survive detached recipe replacement',()=>{
 const f=bakery(),s=f.engine(),other=new SupplyItem('minecraft:diamond',2);other.nameTag='Family';
 const original=new IngredientBundle([new SupplyItem('minecraft:wheat',12),other],{'foreign:opaque':'retained'});original.nameTag='Our pantry';f.from.setItem(0,original);s.enqueue(f.request);f.run(s);
 const result=f.to.getItem(0);assert.equal(result.nameTag,'Our pantry');assert.equal(result.getDynamicProperty('foreign:opaque'),'retained');assert.equal(result.getComponent('minecraft:inventory').container.getItem(1).nameTag,'Family');assert.deepEqual(nativeTotals(f.to),{wheat:9,bread:1});
});
test('Baker site adapter resolves a real legacy layout, home, assigned station and navigation',()=>{
 const f=workerFixture(),b={id:'bakery',variant:'bakers_home',origin:{x:30,y:64,z:30}},station=workplacesFor(b).find(s=>s.role==='baker');assert(station);
 const r={role:'baker',home:{building:'bakery:bakers_home',bed:0},work:{building:'bakery:bakers_home',slot:String(station.slot)}};f.v.completed=[b];
 const home=housingSlots([b])[0];for(const z of [0,1])f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 const at={x:b.origin.x+station.station.x,y:b.origin.y+station.station.y,z:b.origin.z+station.station.z},stand={x:b.origin.x+station.x,y:b.origin.y+station.y,z:b.origin.z+station.z};
 f.read(at).setType(station.stationType);f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 const args={v:f.v,r,actor:f.actor,read:f.read,job:f.job,go:f.api.go,now:0};
 assert.throws(()=>bakerContext(args),/walking/);assert.deepEqual(bakerContext(args),at);assert.throws(()=>bakerContext({...args,heat:true}),/smoker/);f.read({...at,y:at.y+2}).setType('minecraft:smoker');assert.deepEqual(bakerContext({...args,heat:true}),at);r.home=null;assert.throws(()=>bakerContext(args),/housed/);r.home={building:'bakery:bakers_home',bed:0};f.read(at).setType('minecraft:air');assert.throws(()=>bakerContext(args),/Restore/);
});

for(const service of ['baker_bread','bakery_cake'])test(`Registered workforce tick runs housed Baker ${service} and preserves the native carried pack`,async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 const f=workerFixture(),b={id:'bakery',variant:'bakers_home',origin:{x:20,y:64,z:20}},site=workplacesFor(b).find(s=>s.role==='baker');f.v.completed=[b];
 const stand={x:b.origin.x+site.x,y:b.origin.y+site.y,z:b.origin.z+site.z},at={x:b.origin.x+site.station.x,y:b.origin.y+site.station.y,z:b.origin.z+site.station.z};
 const home=housingSlots([b])[0];for(const z of [0,1])f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 f.read(at).setType(site.stationType);f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 f.actor.location={x:stand.x+.5,y:stand.y,z:stand.z+.5};
 const resident={id:f.actor.id,kind:'custom',role:'baker',home:{building:home.building,bed:home.bed},work:{building:'bakery:bakers_home',slot:String(site.slot)}};f.v.residents=[resident];
 const source={...stand,x:stand.x-2},destination={...stand,x:stand.x+2};f.chest(source).setItem(0,new IngredientBundle());f.chest(destination);
 if(service==='bakery_cake'){
  f.chest(source).setItem(0,new IngredientBundle([new SupplyItem('minecraft:wheat',3),new SupplyItem('minecraft:sugar',2),new SupplyItem('minecraft:egg',1),new SupplyItem('minecraft:coal',1)]));
  for(let slot=1;slot<=3;slot++)f.chest(source).setItem(slot,new IngredientBundle([new SupplyItem('minecraft:milk_bucket',1)]));
  // Last search cell exercises the full oven region within the real shared read budget.
  f.read({x:at.x+4,y:at.y+2,z:at.z+4}).setType('minecraft:smoker');
 }
 for(const p of [source,destination]){f.read({...p,z:p.z-1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y+1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y-1}).setType('minecraft:stone');}
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[destination]});
 const job=w.getJob(f.v,resident);w.api.put({...job,store:source});
 w.services.enqueue({id:'runtime-bread',village:f.v.id,staff:resident.id,role:'baker',service,definition:1,source,destination,slot:0});
 // Exercise the actual registered Clerk -> service -> native adapter path,
 // rather than a diagnostic stub. Reports neither advance work nor navigate.
 const sourceImage=()=>JSON.stringify(Array.from({length:27},(_,n)=>{const item=f.stores.container(source).getItem(n);return item&&{type:item.typeId,slots:item.slots,props:item.props};}));
 const before=sourceImage(),orderBefore=JSON.stringify(w.services.records.get('runtime-bread')),jobsBefore=JSON.stringify([...w.records]);
 const go=w.navigation.go;let moves=0;w.navigation.go=(...args)=>{moves++;return go(...args);};
 f.actor.location={...stand,x:stand.x+5.5};
 const away=w.clerk.report(f.v);assert.match(away.text,/Baker must reach/);assert.doesNotMatch(away.text,/Durable bakery progress unavailable/);
 assert.equal(moves,0);assert.equal(sourceImage(),before);assert.equal(JSON.stringify(w.services.records.get('runtime-bread')),orderBefore);assert.equal(JSON.stringify([...w.records]),jobsBefore);
 f.actor.location={x:stand.x+.5,y:stand.y,z:stand.z+.5};
 const ready=w.clerk.report(f.v);assert.deepEqual(ready.ledger.shortages,[],'A supplied native bakery order has no fabricated persistence shortage');
 assert.equal(sourceImage(),before);assert.equal(JSON.stringify(w.services.records.get('runtime-bread')),orderBefore);
 const held=f.stores.container(source).getItem(0);f.stores.container(source).setItem(0,undefined);
 assert.match(w.clerk.report(f.v).text,/selected source slot is empty/);f.stores.container(source).setItem(0,held);
 for(let n=0;n<3;n++)w.tick();
 assert.equal(w.services.records.get('runtime-bread').state,'completed',JSON.stringify(w.services.records.get('runtime-bread')));
 assert.equal(f.stores.container(destination).getItem(0).typeId,'minecraft:bundle');
 if(service==='baker_bread')assert.deepEqual(nativeTotals(f.stores.container(source),f.stores.container(destination),f.actor.inventory),{wheat:9,bread:1});
 else {
  assert.equal(f.stores.container(destination).getItem(0).getComponent('minecraft:inventory').container.getItem(0).typeId,'minecraft:cake');
  for(let slot=1;slot<=3;slot++)assert.equal(f.stores.container(destination).getItem(slot).getComponent('minecraft:inventory').container.getItem(0).typeId,'minecraft:bucket');
 }
});

test('Missing native storage-item capability or a bare wheat stack refuses before live inventory mutation',()=>{
 for(const value of [new SupplyItem('minecraft:wheat',12),new SupplyItem('minecraft:bundle',1)]){
  const f=bakery(),s=f.engine();f.from.setItem(0,value);s.enqueue(f.request);f.run(s);
  assert.equal(f.records.get('bread:1').state,'waiting');assert.equal(f.from.getItem(0).typeId,value.typeId);assert.equal(f.from.getItem(0).amount,value.amount);assert.equal(f.to.getItem(0),undefined);
 }
});
test('A reloaded native custody order never overwrites a player replacement in the input slot',()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);f.from.moveItem=()=>{throw Error('delivery unavailable');};f.run(s);
 const realPackage=f.from.getItem(0);f.from.setItem(0,new SupplyItem('minecraft:diamond',4));f.from.moveItem=move;f.run(f.reload());
 assert.equal(f.from.getItem(0).typeId,'minecraft:diamond');assert.equal(f.from.getItem(0).amount,4);assert.equal(f.to.getItem(0),undefined);
 assert.deepEqual(nativeTotals({size:1,getItem:()=>realPackage}),{wheat:9,bread:1});assert.equal(f.records.get('bread:1').state,'cancelled');
});

for(const role of ['baker','miller','farmer'])test(`Generic field duty stays Farmer-only after Bakery/Gardener integration: ${role}`,async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 const f=workerFixture(),resident={id:f.actor.id,kind:'custom',role,home:null,work:null};f.v.residents=[resident];
 const workforce=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});workforce.init();
 workforce.configure(f.v,{enabled:true,automatic:false,upgrades:false,public:[]});
 let fields=0;workforce.production.farm=()=>{fields++;};
 workforce.tick();
 assert.equal(fields,role==='farmer'?1:0,'Baker/Miller shop roles cannot acquire generic crop work');
 assert.equal(workforce.statuses.get(resident.id),role==='miller'?'Queue milling in Service orders; grain and seed reserves remain in linked stores':'Working','Reach role-specific duty dispatch rather than an unrelated guard');
 assert.equal(workforce.records.get(resident.id).task,null,'The fence preserves existing work/inventory state');
});
