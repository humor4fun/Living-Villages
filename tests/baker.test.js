import test from 'node:test';
import assert from 'node:assert/strict';
import {createServiceOrders} from '../packs/living_villages_bp/scripts/service-orders.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {bakerContext} from '../packs/living_villages_bp/scripts/baker.js';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';

function bakery(){
 const f=workerFixture(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0};
 const from=f.chest(source,[['wheat',12]]),to=f.chest(destination);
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
test('Exact three-wheat batch empties only its ingredient slot',()=>{const f=bakery();f.from.setItem(0,new SupplyItem('minecraft:wheat',3));const s=f.engine();s.enqueue(f.request);f.run(s);assert.equal(f.from.getItem(0),undefined);assert.equal(f.to.getItem(0).amount,1);});
test('Bread order uses native Container calls, debits only three wheat and delivers one selected food receipt',()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);f.run(s);
 assert.equal(f.from.getItem(0).amount,9);assert.equal(f.to.getItem(0).typeId,'minecraft:bread');assert.equal(f.to.getItem(0).amount,1);
 assert.equal(f.records.get('bread:1').state,'completed');assert.match(f.records.get('bread:1').reason,/3 wheat paid/);f.run(f.reload());assert.equal(f.from.getItem(0).amount,9);
});
for(const why of ['Baker dead','Workstation broken','Worker unloaded','Settlement paused'])test(`Bread waits safely for ${why}`,()=>{
 const f=bakery(),s=f.engine();s.enqueue(f.request);f.block(why);f.run(s);assert.equal(f.from.getItem(0).amount,12);assert.equal(f.to.getItem(0),undefined);assert.equal(f.records.get('bread:1').reason,why);f.block('');f.run(s);assert.equal(f.from.getItem(0).amount,9);
});
test('Missing, special or wrong ingredients and output interference never create food',()=>{
 for(const kind of ['missing','wrong','named','full']){
  const f=bakery(),s=f.engine();s.enqueue(f.request);
  if(kind==='missing')f.from.setItem(0,new SupplyItem('minecraft:wheat',2));
  if(kind==='wrong')f.from.setItem(0,new SupplyItem('minecraft:sugar',12));
  if(kind==='named'){const item=new SupplyItem('minecraft:wheat',12);item.nameTag='Player seed';f.from.setItem(0,item);}
  if(kind==='full')for(let i=0;i<27;i++)f.to.setItem(i,new SupplyItem('minecraft:stone',64));
  f.run(s);assert.equal(f.records.get('bread:1').state,'waiting');assert.notEqual(f.to.getItem(0)?.typeId,'minecraft:bread');
 }
 const f=bakery(),plan=f.adapter.prepare({...f.request,version:1});f.from.setItem(0,new SupplyItem('minecraft:carrot',3));assert.throws(()=>plan.commit(),/3 plain wheat/);assert.equal(f.to.getItem(0),undefined);
});
for(const boundary of ['queued','working','prepared','completed'])for(const edge of ['before','after'])test(`Bread no-replay intent restart ${boundary}/${edge}`,()=>{
 const f=bakery();let fired=false;f.fault((o,e)=>{if(fired||o.state!==boundary||e!==edge)return false;fired=true;return true;});
 try{const s=f.engine();s.enqueue(f.request);f.run(s);}catch{}
 assert(fired);f.fault(null);const s=f.reload();if(f.records.has('bread:1'))f.run(s);
 const bread=f.to.getItem(0)?.amount??0,wheat=f.from.getItem(0)?.amount??0;
 assert(bread===0||bread===1);assert(wheat===12||wheat===9);assert(!bread||wheat===9);f.run(f.reload());assert.equal(f.to.getItem(0)?.amount??0,bread);
});
test('Bread native write interruption never refunds or replays a possibly public batch',()=>{
 for(const afterWrite of [false,true]){
  const f=bakery(),s=f.engine();s.enqueue(f.request);const set=f.to.setItem.bind(f.to);f.to.setItem=(slot,item)=>{if(afterWrite)set(slot,item);throw Error('interrupted credit');};
  f.run(s);assert.equal(f.from.getItem(0).amount,9);assert.equal(f.records.get('bread:1').state,'paused');f.to.setItem=set;f.run(f.reload());assert.equal(f.to.getItem(0)?.amount??0,afterWrite?1:0);assert.equal(f.from.getItem(0).amount,9);
 }
});
test('Baker site adapter resolves a real legacy layout, home, assigned station and navigation',()=>{
 const f=workerFixture(),b={id:'bakery',variant:'bakers_home',origin:{x:30,y:64,z:30}},station=workplacesFor(b).find(s=>s.role==='baker');assert(station);
 const r={role:'baker',home:{building:'bakery:bakers_home',bed:0},work:{building:'bakery:bakers_home',slot:String(station.slot)}};f.v.completed=[b];
 const home=housingSlots([b])[0];for(const z of [0,1])f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 const at={x:b.origin.x+station.station.x,y:b.origin.y+station.station.y,z:b.origin.z+station.station.z},stand={x:b.origin.x+station.x,y:b.origin.y+station.y,z:b.origin.z+station.z};
 f.read(at).setType(station.stationType);f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 const args={v:f.v,r,actor:f.actor,read:f.read,job:f.job,go:f.api.go,now:0};
 assert.throws(()=>bakerContext(args),/walking/);assert.deepEqual(bakerContext(args),at);r.home=null;assert.throws(()=>bakerContext(args),/housed/);r.home={building:'bakery:bakers_home',bed:0};f.read(at).setType('minecraft:air');assert.throws(()=>bakerContext(args),/Restore/);
});

test('Registered workforce tick runs a housed Baker food order and preserves the native carried pack',async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 const f=workerFixture(),b={id:'bakery',variant:'bakers_home',origin:{x:20,y:64,z:20}},site=workplacesFor(b).find(s=>s.role==='baker');f.v.completed=[b];
 const stand={x:b.origin.x+site.x,y:b.origin.y+site.y,z:b.origin.z+site.z},at={x:b.origin.x+site.station.x,y:b.origin.y+site.station.y,z:b.origin.z+site.station.z};
 const home=housingSlots([b])[0];for(const z of [0,1])f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 f.read(at).setType(site.stationType);f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 f.actor.location={x:stand.x+.5,y:stand.y,z:stand.z+.5};
 const resident={id:f.actor.id,kind:'custom',role:'baker',home:{building:home.building,bed:home.bed},work:{building:'bakery:bakers_home',slot:String(site.slot)}};f.v.residents=[resident];
 const source={...stand,x:stand.x-2},destination={...stand,x:stand.x+2};f.chest(source,[['wheat',12]]);f.chest(destination);
 for(const p of [source,destination]){f.read({...p,z:p.z-1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y+1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y-1}).setType('minecraft:stone');}
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[destination]});
 const job=w.getJob(f.v,resident);w.api.put({...job,store:source});
 w.services.enqueue({id:'runtime-bread',village:f.v.id,staff:resident.id,role:'baker',service:'baker_bread',definition:1,source,destination,slot:0});
 for(let n=0;n<3;n++)w.tick();
 assert.equal(w.services.records.get('runtime-bread').state,'completed',JSON.stringify(w.services.records.get('runtime-bread')));
 assert.equal(f.stores.container(destination).getItem(0).typeId,'minecraft:bread');
 assert.equal(w.stores.counts([source,destination,{entity:f.actor.id}])['minecraft:wheat'],9);
});
