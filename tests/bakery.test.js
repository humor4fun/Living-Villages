import test from 'node:test';
import assert from 'node:assert/strict';
import {prepareBakery,recoverBakery} from '../packs/living_villages_bp/scripts/bakery-custody.js';
import {BAKERY_RECIPES} from '../packs/living_villages_bp/scripts/bakery-recipes.js';
import {createServiceOrders,validateServiceOrder} from '../packs/living_villages_bp/scripts/service-orders.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {IngredientBundle} from './baker-bundle-fixtures.mjs';
const item=(id,n=1)=>new SupplyItem('minecraft:'+id,n);
function fixture(service='bakery_cake'){
 const f=workerFixture(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0},from=f.chest(source),to=f.chest(destination);
 const r=BAKERY_RECIPES[service];from.setItem(0,new IngredientBundle([...r.inputs,['coal',1]].map(([id,n])=>item(id,n)),{'foreign:opaque':'retain'}));
 for(let n=1;n<=r.milk;n++)from.setItem(n,new IngredientBundle([item('milk_bucket')]));
 for(const p of [source,destination]){f.read({...p,x:p.x+1}).setType('minecraft:air');f.read({...p,x:p.x+1,y:63}).setType('minecraft:stone');}
 const o={id:'bakery:1',village:'town',staff:f.actor.id,role:'baker',service,definition:1,source,destination,slot:0,customer:'Alex'};
 const ready=()=>{},custody={read:()=>o.bakeryLedger,write:j=>{o.bakeryLedger=structuredClone(j);}},args={o,from,to,ItemStack:SupplyItem,ready,custody};
 return {...f,o,from,to,args,plan:()=>prepareBakery(args),recover:()=>recoverBakery(o,args)};
}
function totals(...inventories){const out={};for(const inv of inventories)for(let n=0;n<inv.size;n++){
 const outer=inv.getItem(n);if(!outer)continue;const inside=outer.getComponent('minecraft:inventory')?.container;
 if(inside)for(let s=0;s<inside.size;s++){const v=inside.getItem(s);if(v)out[v.typeId]=(out[v.typeId]??0)+v.amount;}
 }return out;}
for(const service of Object.keys(BAKERY_RECIPES))test(`Fueled ${service} delivers actual ingredients as one bounded batch`,()=>{
 const f=fixture(service),r=BAKERY_RECIPES[service];f.plan().commit();
 assert.deepEqual(totals(f.to),{['minecraft:'+r.output[0]]:r.output[1],...(r.milk?{'minecraft:bucket':3}:{})});
 assert.equal(f.to.getItem(0).getDynamicProperty('foreign:opaque'),'retain');
 for(let n=0;n<4;n++)f.recover();assert.deepEqual(totals(f.to),{['minecraft:'+r.output[0]]:r.output[1],...(r.milk?{'minecraft:bucket':3}:{})});
});
for(const problem of ['wheat','sugar','egg','coal','milk','full-output','no-cake-capacity'])test(`Unstarted cake refuses ${problem} without consuming ANY ingredient`,()=>{
 const f=fixture();
 if(['wheat','sugar','egg','coal'].includes(problem))f.from.setItem(0,new IngredientBundle([...BAKERY_RECIPES.bakery_cake.inputs,['coal',1]].filter(([id])=>id!==problem).map(([id,n])=>item(id,n))));
 if(problem==='milk')f.from.setItem(2,new IngredientBundle([item('bucket')]));
 if(problem==='full-output')for(let n=3;n<27;n++)f.to.setItem(n,item('stone',64));
 if(problem==='no-cake-capacity')f.from.setItem(0,new IngredientBundle([...BAKERY_RECIPES.bakery_cake.inputs,['coal',1],['diamond',1]].map(([id,n])=>item(id,n))));
 const before=totals(f.from,f.to);assert.throws(()=>f.plan());assert.deepEqual(totals(f.from,f.to),before);
});
for(let call=1;call<=8;call++)for(const after of [false,true])test(`Cake native outer write ${call} ${after?'after':'before'} reload never duplicates food or returned buckets`,()=>{
 const f=fixture(),plan=f.plan(),set=f.from.setItem.bind(f.from);let n=0,fired=false;
 f.from.setItem=(...args)=>{n++;if(n===call){fired=true;if(after)set(...args);throw Error('native interruption');}return set(...args);};
 assert.throws(()=>plan.commit());assert(fired);f.from.setItem=set;
 for(let retry=0;retry<4;retry++)f.recover();const count=totals(f.from,f.to);
 assert((count['minecraft:cake']??0)<=1);assert((count['minecraft:bucket']??0)<=3);
 assert.equal((count['minecraft:bucket']??0)+(count['minecraft:milk_bucket']??0),3);
 if(call>4){assert.equal(count['minecraft:cake'],1);assert.equal(count['minecraft:bucket'],3);assert(!count['minecraft:milk_bucket']);}
 else {assert(!count['minecraft:cake']);assert.equal(f.recover().state,'cancelled');assert.deepEqual(count,{'minecraft:wheat':3,'minecraft:sugar':2,'minecraft:egg':1,'minecraft:coal':1,'minecraft:milk_bucket':3});}
 const stable=totals(f.from,f.to);f.recover();assert.deepEqual(totals(f.from,f.to),stable);
});
for(let call=1;call<=4;call++)for(const after of [false,true])test(`Cake delivery ${call}/${after} preserves paid food and exact returns`,()=>{
 const f=fixture(),move=f.from.moveItem.bind(f.from);let n=0;
 f.from.moveItem=(...args)=>{if(++n===call){if(after)move(...args);throw Error('delivery interruption');}return move(...args);};
 assert.throws(()=>f.plan().commit());f.from.moveItem=move;f.recover();f.recover();assert.deepEqual(totals(f.from,f.to),{'minecraft:cake':1,'minecraft:bucket':3});
});
test('Collected food after throwing delivery is never recreated; undispatched buckets remain accessible',()=>{
 const f=fixture(),move=f.from.moveItem.bind(f.from);let collected;
 f.from.moveItem=(...args)=>{move(...args);collected=f.to.getItem(0);f.to.setItem(0,undefined);throw Error('player collected');};
 assert.throws(()=>f.plan().commit());f.from.moveItem=move;assert.equal(f.recover().state,'completed');f.recover();
 assert.deepEqual(totals(f.from,f.to,{size:1,getItem:()=>collected}),{'minecraft:cake':1,'minecraft:bucket':3});
});
test('Player replacement, missing staff, full output and cancellation never mint guessed items',()=>{
 const f=fixture(),set=f.from.setItem.bind(f.from);let n=0;
 f.from.setItem=(...args)=>{set(...args);if(++n===5)throw Error('first milk paid');};assert.throws(()=>f.plan().commit());f.from.setItem=set;
 const before=totals(f.from,f.to);assert.throws(()=>recoverBakery(f.o,{...f.args,ready:()=>{throw Error('Baker dead');}}));assert.deepEqual(totals(f.from,f.to),before);
 const held=f.from.getItem(0);f.from.setItem(0,item('diamond',2));assert.throws(()=>f.recover(),/return all marked/);assert.equal(f.from.getItem(0).typeId,'minecraft:diamond');
 f.from.setItem(0,held);for(let n=0;n<27;n++)f.to.setItem(n,item('stone',64));assert.throws(()=>f.recover(),/empty package slots/);
 f.o.cancelRequested=true;assert.throws(()=>f.recover(),/empty package slots/);assert.deepEqual(totals(f.from),before);
 for(let slot=0;slot<27;slot++)f.to.setItem(slot,undefined);assert.equal(f.recover().state,'completed');assert.deepEqual(totals(f.to),{'minecraft:cake':1,'minecraft:bucket':3});
});
test('Production service adapter and persistent prepared-order recovery execute fueled cake once',()=>{
 for(const afterMove of [false,true]){
  const f=fixture(),records=new Map(),put=o=>{records.set(o.id,structuredClone(o));return o;};
  const adapter=createNativeServiceAdapter({...f.api,stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:SupplyItem,bakerReady:()=>{}});
  const engine=()=>createServiceOrders({records,put,adapter,ready:()=>{}}),s=engine();s.enqueue(f.o);
  const move=f.from.moveItem.bind(f.from);let fired=false;
  f.from.moveItem=(...args)=>{if(!fired){fired=true;if(afterMove)move(...args);throw Error('interrupted native package delivery');}return move(...args);};
  for(let n=0;n<3;n++)s.step(f.o.id);
  assert(fired);assert.equal(records.get(f.o.id).state,'prepared');
  assert.deepEqual(totals(f.from,f.to),{'minecraft:cake':1,'minecraft:bucket':3});
  // Reopen only the persisted intent. Native package ownership, not JSON credits,
  // decides what can be retried after a before/after native delivery interruption.
  const disk=JSON.stringify([...records]);records.clear();for(const [id,o] of JSON.parse(disk))records.set(id,o);
  f.from.moveItem=move;const recovered=engine();recovered.step(f.o.id);
  assert.equal(records.get(f.o.id).state,'completed');assert.deepEqual(records.get(f.o.id).bakeryLedger,{phase:'paid',paid:15});assert.deepEqual(totals(f.to),{'minecraft:cake':1,'minecraft:bucket':3});
  for(let n=0;n<5;n++)engine().step(f.o.id);assert.deepEqual(totals(f.to),{'minecraft:cake':1,'minecraft:bucket':3});
 }
});

test('Collected paid cake plus an independently older staged source never authorizes another conversion',()=>{
 const f=fixture(),set=f.from.setItem.bind(f.from);let n=0,snapshot;
 f.from.setItem=(...args)=>{set(...args);if(++n===4)snapshot=Array.from({length:4},(_,slot)=>f.from.getItem(slot));};
 f.plan().commit();f.from.setItem=set;const paid=totals(f.to);assert.deepEqual(paid,{'minecraft:cake':1,'minecraft:bucket':3});
 for(let slot=0;slot<27;slot++)f.to.setItem(slot,undefined);
 for(let slot=0;slot<4;slot++)f.from.setItem(slot,snapshot[slot]);const before=totals(f.from);
 assert.throws(()=>f.recover(),/Older staged package/);assert.deepEqual(totals(f.from),before);assert.deepEqual(totals(f.to),{});
});
test('A named native non-stackable milk bucket is never treated as plain milk',()=>{
 const f=fixture(),milk=item('milk_bucket');assert.equal(milk.maxAmount,1);milk.nameTag='Keep this milk';f.from.setItem(2,new IngredientBundle([milk]));
 const before=totals(f.from);assert.throws(()=>f.plan(),/plain milk_bucket/);assert.deepEqual(totals(f.from),before);
});

test('Cake reservations contain exactly four distinct available outer slots, preserving strict validation',()=>{
 const f=fixture(),plan=f.plan();assert.deepEqual(plan.reservation,{slot:0,slots:[0,1,2,3]});
 const records=new Map(),put=o=>{records.set(o.id,o);return o;},engine=createServiceOrders({records,put,adapter:{prepare:()=>plan},ready:()=>{}});
 engine.enqueue(f.o);engine.step(f.o.id);assert.deepEqual(records.get(f.o.id).reservation,plan.reservation);
 // One remaining empty slot beyond the selected four is not a reservation.
 for(const bad of [[0,1,2,3,4],[0,1,1,3],[1,2,3,4]]){
  assert.throws(()=>validateServiceOrder({...records.get(f.o.id),reservation:{slot:0,slots:bad}}),/Invalid native batch reservation/);
 }
});

for(let boundary=1;boundary<=7;boundary++)for(const after of [false,true])test(`Durable cake receipt ${boundary}/${after}: reload conserves complete recipe or untouched inputs`,()=>{
 const f=fixture(),write=f.args.custody.write;let calls=0;
 f.args.custody.write=j=>{if(++calls===boundary){if(after)write(j);throw Error('receipt IO interruption');}write(j);};
 assert.throws(()=>f.plan().commit());f.args.custody.write=write;
 // Reload the persisted progress data, not a retained JavaScript object.
 if(f.o.bakeryLedger)f.o.bakeryLedger=JSON.parse(JSON.stringify(f.o.bakeryLedger));
 if(!f.o.bakeryLedger){assert.throws(()=>f.recover(),/Legacy incomplete/);}
 else for(let n=0;n<4;n++)f.recover();
 const actual=totals(f.from,f.to);
 if(boundary<=2&&!(boundary===2&&after))assert.deepEqual(actual,{'minecraft:wheat':3,'minecraft:sugar':2,'minecraft:egg':1,'minecraft:coal':1,'minecraft:milk_bucket':3});
 else assert.deepEqual(actual,{'minecraft:cake':1,'minecraft:bucket':3});
});
for(const missingPart of [0,1,2,3])test(`Missing partial cake participant ${missingPart} holds durable recovery until native package restored`,()=>{
 const f=fixture(),set=f.from.setItem.bind(f.from);let calls=0;
 f.from.setItem=(...args)=>{set(...args);if(++calls===5)throw Error('one milk spent');};assert.throws(()=>f.plan().commit());f.from.setItem=set;
 const removed=f.from.getItem(missingPart);f.from.setItem(missingPart,undefined);const before=totals(f.from,f.to);
 f.o.cancelRequested=true;for(let n=0;n<3;n++)assert.throws(()=>f.recover(),/return all marked/);
 assert.deepEqual(totals(f.from,f.to),before);f.from.setItem(missingPart,removed);
 assert.equal(f.recover().state,'completed');assert.deepEqual(totals(f.to),{'minecraft:cake':1,'minecraft:bucket':3});
});
test('Persistent service cancel after partial cake payment completes the original batch, never archives custody early',()=>{
 const f=fixture(),records=new Map(),put=o=>{records.set(o.id,structuredClone(o));return o;};
 const adapter=createNativeServiceAdapter({...f.api,stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:SupplyItem,bakerReady:()=>{}});
 const engine=()=>createServiceOrders({records,put,adapter,ready:()=>{}}),s=engine();s.enqueue(f.o);
 const set=f.from.setItem.bind(f.from);let calls=0;f.from.setItem=(...args)=>{set(...args);if(++calls===5)throw Error('one milk spent');};
 for(let n=0;n<3;n++)s.step(f.o.id);f.from.setItem=set;s.cancel(f.o.id);assert.throws(()=>s.archive(f.o.id));
 const disk=JSON.stringify([...records]);records.clear();for(const [id,o] of JSON.parse(disk))records.set(id,o);
 engine().step(f.o.id);assert.equal(records.get(f.o.id).state,'completed');
 for(let n=0;n<3;n++)engine().step(f.o.id);assert.deepEqual(totals(f.to),{'minecraft:cake':1,'minecraft:bucket':3});
});
test('Invalid bakery progress cannot become debit authority',()=>{
 const f=fixture(),records=new Map(),put=o=>{records.set(o.id,o);return o;};
 const e=createServiceOrders({records,put,adapter:{prepare:()=>f.plan()},ready:()=>{}});e.enqueue(f.o);
 for(const bakeryLedger of [{phase:'paid',paid:1},{phase:'staging',paid:1},{phase:'converting',paid:16},{phase:'converting',paid:1,items:[]}])assert.throws(()=>validateServiceOrder({...records.get(f.o.id),bakeryLedger}),/custody progress/);
});

for(let boundary=1;boundary<=8;boundary++)for(const after of [false,true])test(`Production receipt IO ${boundary}/${after} never overwrites uncertain durable progress`,()=>{
 const f=fixture(),records=new Map(),disk=new Map();let receiptWrites=0,failed=false,enabled=true;
 const put=o=>{
  assert(!failed,'No stale fallback write after uncertain persistence');
  if(enabled&&o.state==='prepared'&&o.bakeryLedger&&++receiptWrites===boundary){
   if(after)disk.set(o.id,structuredClone(o));failed=true;throw Error('before/after durable receipt write');
  }
  disk.set(o.id,structuredClone(o));records.set(o.id,structuredClone(o));return o;
 };
 const adapter=createNativeServiceAdapter({...f.api,stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:SupplyItem,bakerReady:()=>{}});
 const engine=()=>createServiceOrders({records,put,adapter,ready:()=>{}}),s=engine();s.enqueue(f.o);try{for(let n=0;n<3;n++)s.step(f.o.id);}catch(error){assert.equal(boundary,1);assert.match(error.message,/durable receipt write/);}assert(failed);
 enabled=false;failed=false;records.clear();for(const [id,o] of disk)records.set(id,JSON.parse(JSON.stringify(o)));
 if(boundary===1&&!after)engine().cancel(f.o.id);
 for(let n=0;n<4;n++)engine().step(f.o.id);
 const o=records.get(f.o.id);if(boundary<=3&&!(boundary===3&&after)){
  assert.equal(o.state,'cancelled');assert.deepEqual(totals(f.from,f.to),{'minecraft:wheat':3,'minecraft:sugar':2,'minecraft:egg':1,'minecraft:coal':1,'minecraft:milk_bucket':3});
 }else{assert.equal(o.state,'completed');assert.deepEqual(o.bakeryLedger,{phase:'paid',paid:15});assert.deepEqual(totals(f.to),{'minecraft:cake':1,'minecraft:bucket':3});}
});

test('Unstarted converting receipt rechecks every ingredient and output after reload before any debit',()=>{
 const f=fixture(),write=f.args.custody.write;let calls=0;
 f.args.custody.write=j=>{write(j);if(++calls===2)throw Error('receipt saved before first debit');};assert.throws(()=>f.plan().commit());f.args.custody.write=write;
 const main=f.from.getItem(0),inv=main.getComponent('minecraft:inventory').container;inv.setItem(0,undefined);f.from.setItem(0,main);
 const before=totals(f.from,f.to);assert.throws(()=>f.recover(),/plain wheat/);assert.deepEqual(totals(f.from,f.to),before);
 inv.setItem(0,item('wheat',3));f.from.setItem(0,main);for(let n=3;n<27;n++)f.to.setItem(n,item('stone',64));
 const restored=totals(f.from,f.to);assert.throws(()=>f.recover(),/empty package slots/);assert.deepEqual(totals(f.from,f.to),restored);
 for(let n=0;n<27;n++)f.to.setItem(n,undefined);assert.equal(f.recover().state,'completed');assert.deepEqual(totals(f.to),{'minecraft:cake':1,'minecraft:bucket':3});
});

test('Legacy paid native batches deliver unchanged; incomplete pre-receipt custody remains prepared even on cancel',()=>{
 const paid=fixture();paid.plan().commit();delete paid.o.bakeryLedger;
 assert.equal(paid.recover().state,'completed');assert.deepEqual(totals(paid.to),{'minecraft:cake':1,'minecraft:bucket':3});
 const f=fixture(),set=f.from.setItem.bind(f.from);let calls=0;
 f.from.setItem=(...args)=>{set(...args);if(++calls===5)throw Error('legacy one milk spent');};assert.throws(()=>f.plan().commit());f.from.setItem=set;delete f.o.bakeryLedger;
 const before=totals(f.from,f.to);f.o.cancelRequested=true;assert.throws(()=>f.recover(),/Legacy incomplete/);assert.deepEqual(totals(f.from,f.to),before);
});
