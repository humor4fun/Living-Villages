import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {reportStorage} from '../packs/living_villages_bp/scripts/clerk-reports.js';
import {sourceEvent} from '../packs/living_villages_bp/scripts/clerk-sources.js';
import {ledgerRows} from '../packs/living_villages_bp/scripts/clerk-ledger.js';
import {clerkOwnedInventory} from '../tools/bedrock/templates/clerk-probe-owner.js';
import {clerkProbeStages} from '../tools/bedrock/templates/clerk-probe-stage.js';
import {createEventCapture,bedrockEventStorage,prepareEvent,sealEvent,eventJournal,auditHash} from '../packs/living_villages_bp/scripts/clerk-events.js';
import {createHash} from 'node:crypto';
import test from 'node:test';
import assert from 'node:assert/strict';
import {validateLedger,ledgerPage} from '../packs/living_villages_bp/scripts/clerk-ledger.js';
import {copyPackage,prepareCopy,recoverCopy,clerkContext,CLERK_BATCH} from '../packs/living_villages_bp/scripts/clerk.js';
import {createClerk} from '../packs/living_villages_bp/scripts/clerk-runtime.js';
import {createServiceOrders} from '../packs/living_villages_bp/scripts/service-orders.js';
import {IngredientBundle} from './baker-bundle-fixtures.mjs';
import {SupplyItem,workerFixture} from './worker-fixtures.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
class RecordItem extends SupplyItem {
 constructor(type,amount=1){super(type,amount);this.props={};this.setLore=lines=>this.lore=[...lines];this.setDynamicProperty=(k,v)=>{throw Error("Dynamic properties unavailable on this writing item");};this.getDynamicProperty=k=>this.props[k];this.getDynamicPropertyIds=()=>Object.keys(this.props);this.clone=()=>{const s=new RecordItem(type,this.amount);s.props={...this.props};s.nameTag=this.nameTag;s.lore=[...this.lore];return s;};}
}
const order=(id='delivery:1',state='waiting')=>({id,village:'town',staff:'clerk',role:'clerk',service:'clerk_copy',definition:1,source:{x:0,y:64,z:0},destination:{x:4,y:64,z:0},slot:0,state,reason:'Supply paper',clerkText:'Ledger page\ndelivery:15:committed\nnative_delivery: Committed delivery'});
const blank=()=>({version:1,entries:[]});
function store(){const slots=new Map();return {size:27,getItem:n=>slots.get(n)?.clone(),setItem(n,item){if(item)slots.set(n,item.clone());else slots.delete(n);},moveItem(n,m,to){if(to.getItem(m))throw Error('Full output');to.setItem(m,this.getItem(n));this.setItem(n,undefined);}};}
const supplies=()=>new IngredientBundle([new RecordItem('minecraft:paper',2),new RecordItem('minecraft:book',2),new RecordItem('minecraft:ink_sac',2)]);
function counts(...inventories){const out={};function add(s){if(!s)return;const bag=s.getComponent('minecraft:inventory')?.container;if(bag){for(let n=0;n<bag.size;n++)add(bag.getItem(n));}else{const key=s.nameTag==='Town Clerk ledger copy'?'copy':s.typeId;out[key]=(out[key]??0)+s.amount;}}for(const inv of inventories)for(let n=0;n<inv.size;n++)add(inv.getItem(n));return out;}
test('Source receipts preserve a single pending or committed transaction identity',()=>{
 let ledger=blank(),source=order();let p=prepareEvent(ledger,source);source.clerkAudit=p.receipt;ledger=sealEvent(p.ledger,source.id,p.receipt);assert.match(ledgerPage(ledger),/Not a committed delivery/);
 source.state='completed';p=prepareEvent(ledger,source);source.clerkAudit=p.receipt;ledger=sealEvent(p.ledger,source.id,p.receipt);for(let n=0;n<10;n++)ledger=prepareEvent(ledger,source).ledger;
 assert.equal(ledger.entries.length,1);assert.equal(ledger.entries[0].event,'delivery:1:committed');assert.match(ledgerPage(ledger),/Committed delivery/);
 assert.throws(()=>validateLedger({...ledger,entries:[ledger.entries[0],ledger.entries[0]]}),/receipt|identity/);assert.throws(()=>validateLedger({...ledger,version:99}),/Unsupported/);
});
test('Paid native clone preserves outer metadata, untouched contents and original unpaid supplies',()=>{
 const original=supplies();original.nameTag='Family writing bag';original.setDynamicProperty('addon:unknown','keep');const before=counts({size:1,getItem:()=>original});const paid=copyPackage(order(),original,RecordItem);
 assert.deepEqual(counts({size:1,getItem:()=>original}),before);assert.equal(paid.nameTag,original.nameTag);assert.equal(paid.getDynamicProperty('addon:unknown'),'keep');assert.deepEqual(counts({size:1,getItem:()=>paid}),{'minecraft:paper':1,'minecraft:book':1,'minecraft:ink_sac':1,copy:1});
 const copy=paid.slots.find(s=>s?.nameTag==='Town Clerk ledger copy');assert(copy.getLore().join('\n').includes('delivery:15:committed'));
});
test('Craftable Tailor Carrier pays and recovers the original writing package without widening accepted item types',()=>{
 const wrap=item=>{item.typeId='living_villages:tailor_carrier';const clone=item.clone;item.clone=()=>wrap(clone());return item;};
 const original=wrap(supplies());original.nameTag='Family carrier';original.setDynamicProperty('addon:unknown','preserve');
 const from=store(),to=store(),o=order();from.setItem(0,original);
 prepareCopy({o,from,to,slot:0,ItemStack:RecordItem,ready(){}}).commit();
 const paid=to.getItem(0);assert.equal(paid.typeId,'living_villages:tailor_carrier');assert.equal(paid.nameTag,'Family carrier');assert.equal(paid.getDynamicProperty('addon:unknown'),'preserve');
 assert.deepEqual(counts(from,to),{'minecraft:paper':1,'minecraft:book':1,'minecraft:ink_sac':1,copy:1});
 for(let n=0;n<5;n++)assert.equal(recoverCopy(o,{from,to}).state,'completed');
 assert.equal(counts(from,to).copy,1);assert.equal(counts({size:1,getItem:()=>original}).copy,undefined);
 for(const type of ['other:fake_bundle','minecraft:chest','living_villages:fake_carrier']){const item=supplies();item.typeId=type;const clone=item.clone;item.clone=()=>{const c=clone();c.typeId=type;return c;};assert.throws(()=>copyPackage(o,item,RecordItem),/reusable bundle or Tailor Carrier/);}
});
test('Named lore book needs no item tag; outer native bundle alone authorizes exactly-once recovery',()=>{
 const original=supplies(),o=order();original.nameTag='Family writing bag';original.lore=['Keep this bag'];original.setDynamicProperty('addon:unknown','keep');
 const keepsake=new RecordItem('minecraft:book',1);keepsake.nameTag='Family history';keepsake.setLore(['Never consume']);original.slots.push(keepsake);
 const from=store(),to=store();from.setItem(0,original);
 const prepared=prepareCopy({o,from,to,slot:0,ItemStack:RecordItem,ready(){}});prepared.commit();
 const paid=to.getItem(0),copy=paid.slots.find(s=>s?.nameTag==='Town Clerk ledger copy');
 assert.equal(copy.typeId,'minecraft:book');assert.equal(copy.amount,1);assert.equal(copy.getLore()[0],o.id);assert(copy.getLore().join('\n').includes('delivery:15:committed'));assert.deepEqual(copy.getDynamicPropertyIds(),[]);
 assert.equal(paid.getDynamicProperty(CLERK_BATCH),o.id);assert.equal(paid.getDynamicProperty('addon:unknown'),'keep');assert.equal(paid.nameTag,original.nameTag);assert.deepEqual(paid.getLore(),original.getLore());
 assert.deepEqual(paid.slots.find(s=>s?.nameTag==='Family history').getLore(),['Never consume']);
 const before=counts(from,to);for(let n=0;n<5;n++)assert.equal(recoverCopy(o,{from,to}).state,'completed');assert.deepEqual(counts(from,to),before);
 assert.equal(before['minecraft:paper'],1);assert.equal(before['minecraft:ink_sac'],1);assert.equal(before['minecraft:book'],2);assert.equal(before.copy,1);
 to.setItem(0,undefined);assert.equal(recoverCopy(o,{from,to}).state,'cancelled');assert.deepEqual(counts(from,to),{});
});
test('Outer authority write errors fail before publishing or debiting the original supplies',()=>{
 const original=supplies(),clone=original.clone;original.clone=()=>{const item=clone();item.setDynamicProperty=()=>{throw Error('Native outer token rejected');};return item;};
 const before=counts({size:1,getItem:()=>original});assert.throws(()=>copyPackage(order(),original,RecordItem),/Native outer token rejected/);assert.deepEqual(counts({size:1,getItem:()=>original}),before);assert.equal(original.getDynamicProperty(CLERK_BATCH),undefined);
});
test('Missing, named writing supplies or no room leave original native package unchanged',()=>{
 for(const type of ['paper','book','ink_sac']){const native=supplies();const i=native.slots.findIndex(s=>s.typeId==='minecraft:'+type);native.slots[i].nameTag='Keep me';const before=native.clone();assert.throws(()=>copyPackage(order(),native,RecordItem),/Supply/);assert.deepEqual(native.slots.map(s=>[s.typeId,s.amount,s.nameTag]),before.slots.map(s=>[s.typeId,s.amount,s.nameTag]));}
});
for(const boundary of ['queued','working','prepared','completed'])for(const edge of ['before','after'])test(`Clerk saved order interruption ${boundary}/${edge} cannot debit or copy twice`,()=>{
 const from=store(),to=store();from.setItem(0,supplies());const disk=new Map(),records=new Map();let fired=false;
 const put=(o,id)=>{if(!fired&&o?.state===boundary&&edge==='before'){fired=true;throw Error('restart');}if(o){disk.set(o.id,structuredClone(o));records.set(o.id,o);}else{disk.delete(id);records.delete(id);}if(!fired&&o?.state===boundary&&edge==='after'){fired=true;throw Error('restart');}return o;};
 const adapter={prepare:o=>prepareCopy({o,from,to,slot:0,ItemStack:RecordItem,ready(){}}),recover:o=>recoverCopy(o,{from,to})};const engine=()=>createServiceOrders({records,put,adapter,ready(){}});const advance=s=>{for(let n=0;n<8;n++)s.step('delivery:1');};
 try{const s=engine();s.enqueue(order());advance(s);}catch{}assert(fired);records.clear();for(const [id,o]of disk)records.set(id,structuredClone(o));advance(engine());advance(engine());const actual=counts(from,to);assert([0,1].includes(actual.copy??0));assert.equal(actual['minecraft:paper']+(actual.copy??0),2);assert.equal(actual['minecraft:book']+(actual.copy??0),2);assert.equal(actual['minecraft:ink_sac']+(actual.copy??0),2);
});
test('Paid bundle recovery waits on output, collection and cancellation without replacing a collected copy',()=>{
 const from=store(),to=store(),o=order();from.setItem(0,copyPackage(o,supplies(),RecordItem));for(let n=0;n<27;n++)to.setItem(n,new RecordItem('minecraft:stone',64));assert.throws(()=>recoverCopy(o,{from,to}),/Clear one output/);assert.equal(counts(from).copy,1);
 to.setItem(0,undefined);assert.equal(recoverCopy(o,{from,to}).state,'completed');to.setItem(0,undefined);for(let n=0;n<5;n++)assert.equal(recoverCopy(o,{from,to}).state,'cancelled');assert.equal(counts(from,to).copy,undefined);
 from.setItem(0,copyPackage(o,supplies(),RecordItem));assert.equal(recoverCopy({...o,cancelRequested:true},{from,to}).state,'cancelled');assert.equal(counts(from).copy,1);
});
function civic(){
 const f=workerFixture(),b={id:'town_hall',variant:'council_hall',origin:{x:20,y:64,z:20}},house={id:'cottage',variant:'legacy',origin:{x:50,y:64,z:50}};
 const station=workplacesFor(b).find(s=>s.role==='clerk');assert(station);f.v.completed=[house,b];const home=housingSlots([house])[0];
 const r={id:f.actor.id,role:'clerk',home:{building:home.building,bed:home.bed},work:{building:'town_hall:council_hall',slot:String(station.slot)}};f.v.residents=[r];
 for(const z of [0,1])f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 const at={x:b.origin.x+station.station.x,y:b.origin.y+station.station.y,z:b.origin.z+station.station.z},stand={x:b.origin.x+station.x,y:b.origin.y+station.y,z:b.origin.z+station.z};
 f.read(at).setType('minecraft:lectern');f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');f.actor.location={x:stand.x+.5,y:stand.y,z:stand.z+.5};return {...f,r,at,stand};
}
test('Live housed Clerk must attend an intact accessible assigned civic lectern',()=>{
 const f=civic(),args={v:f.v,r:f.r,actor:f.actor,read:f.read};assert.deepEqual(clerkContext(args),f.at);
 f.read(f.at).setType('minecraft:air');assert.throws(()=>clerkContext(args),/lectern/);f.read(f.at).setType('minecraft:lectern');f.read(f.stand).setType('minecraft:stone');assert.throws(()=>clerkContext(args),/standing space/);f.read(f.stand).setType('minecraft:air');f.r.home=null;assert.throws(()=>clerkContext(args),/House/);
});
test('Persistent shortage records refresh from live supplies after duplicate recovery, even when ledger capacity is full',()=>{
 const f=civic(),records=new Map();let missing=true;const auditStorage=bedrockEventStorage(f.api.world,records),audit=createEventCapture({...auditStorage,readOrder:id=>records.get(id),writeOrder:o=>records.set(o.id,o)});const clerk=createClerk({...f.api,records,audit,auditStorage,enabled:()=>true,diagnose(){if(missing)throw Error('Supply one plain paper in the writing bundle');}});
 records.set('delivery:1',order());clerk.sync(f.v);clerk.sync(f.v);let report=clerk.report(f.v);assert.equal(report.ledger.entries.length,1);assert.equal(report.ledger.shortages.length,1);assert.match(report.text,/Supply one plain paper/);
 missing=false;report=clerk.report(f.v);assert.equal(report.ledger.shortages.length,0);assert(!report.text.includes('Supply one plain paper'));
 for(let n=2;n<=64;n++)records.set('delivery:'+n,order('delivery:'+n,'completed'));clerk.sync(f.v);records.set('delivery:65',order('delivery:65'));missing=true;report=clerk.report(f.v);assert.equal(report.ledger.entries.length,64);assert.equal(report.ledger.archive.count,1);assert.match(report.text,/0 live orders awaiting detailed capture/);assert.match(report.text,/delivery:65: Supply/);assert(records.has('delivery:65'));
 f.read(f.at).setType('minecraft:air');missing=false;report=clerk.report(f.v);assert.equal(report.available,false);assert.equal(report.ledger.entries.length,64);assert(!report.text.includes('Supply one plain paper'));assert(records.has('delivery:65'));
});

// The source receipt path intentionally has no staff, desk, chunk or paper dependency.

function auditSource(){
 const props=new Map(),records=new Map();let fault;const world={getDynamicProperty:k=>props.get(k),getDynamicPropertyIds:()=>[...props.keys()],setDynamicProperty(k,v){if(fault?.(k,v,'before'))throw Error('audit restart');if(v===undefined)props.delete(k);else props.set(k,v);if(fault?.(k,v,'after'))throw Error('audit restart');}};
 const storage=bedrockEventStorage(world,records);
 function raw(o){world.setDynamicProperty('source:'+o.id,JSON.stringify(o));records.set(o.id,o);}
 const capture=createEventCapture({...storage,readOrder:id=>records.get(id),writeOrder:raw});
 function put(o){const previous=records.get(o.id);if(!previous&&["completed","cancelled"].includes(o.state)&&!o.clerkAudit)throw Error("Finished order lacks original source receipt");raw({...o,...(previous?.clerkAudit?{clerkAudit:previous.clerkAudit}:{})});try{capture.capture(records.get(o.id));}catch{}return records.get(o.id);}
 function archive(id){capture.capture(records.get(id));world.setDynamicProperty('source:'+id,undefined);records.delete(id);}
 function reload(){records.clear();for(const [k,v]of props)if(k.startsWith('source:')){const o=JSON.parse(v);records.set(o.id,o);}}
 return {world,props,records,storage,capture,put,archive,reload,fault:f=>fault=f};
}
test('Committed work archived before any Clerk observation is durably captured exactly once',()=>{
 const f=auditSource();f.put(order('delivery:701','queued'));f.put(order('delivery:701','completed'));const receipt=structuredClone(f.records.get('delivery:701'));f.archive(receipt.id);f.reload();assert.equal(f.records.size,0);
 let ledger=f.storage.load('town');assert.equal(ledger.entries.length,1);assert.equal(ledger.entries[0].event,'delivery:701:committed');assert.equal(ledger.entries[0].sealed,true);
 // Duplicate terminal recovery before detail retirement updates the same row.
 f.put(receipt);f.archive(receipt.id);ledger=f.storage.load('town');assert.equal(ledger.entries.length,1);assert.equal(ledger.archive.count,0);
});
test('Unavailable Clerk and full ledger retain later deliveries with explicit bounded archive identities',()=>{
 const f=auditSource();let first;
 for(let n=1;n<=160;n++){f.put(order('delivery:'+n,'queued'));const o=f.put(order('delivery:'+n,n%3===0?'cancelled':'completed'));if(n===1)first=structuredClone(o);f.archive(o.id);}
 let ledger=f.storage.load('town');assert.equal(ledger.entries.length,64);assert.equal(ledger.archive.count,96);assert.equal(ledger.archive.committed+ledger.archive.cancelled+ledger.entries.length,160);assert.equal(ledger.entries.at(-1).id,'delivery:160');assert.equal(ledger.archive.digest.length,64);assert.equal(ledger.legacy.length,0);
 const before=structuredClone(ledger);f.put(first);f.archive(first.id);f.reload();ledger=f.storage.load('town');assert.deepEqual(ledger,before,'Source receipt suppresses replay after detailed row compaction');
 assert(f.props.size<20,'Bounded image and source records, not an unbounded queue');
 assert.throws(()=>f.put(order('delivery:1','completed')),/source receipt/);assert.throws(()=>f.capture.capture(order('delivery:1','completed')),/no longer registered/);assert.deepEqual(f.storage.load('town'),before,'A stale anonymous callback after archive cannot invent another delivery');
});
for(const boundary of ['chunk','manifest','source'])for(const edge of ['before','after'])test(`Commit plus archive interruption at ${boundary}/${edge} retains source or acknowledged event`,()=>{
 const f=auditSource();f.put(order('delivery:900','queued'));let fired=false;f.fault((k,v,e)=>{const match=boundary==='chunk'?k.startsWith('living_villages:clerk_data_')&&v!==undefined:boundary==='manifest'?k==='living_villages:clerk_town':k==='source:delivery:900'&&v?.includes('delivery:900:committed');if(!fired&&match&&e===edge){fired=true;return true;}return false;});
 f.put(order('delivery:900','completed'));assert(fired);f.reload();assert(f.records.has('delivery:900'),'Source remains until successful audit acknowledgement and archive');f.fault(null);f.archive('delivery:900');f.reload();const ledger=f.storage.load('town');assert.equal(ledger.entries.length,1);assert.equal(ledger.entries[0].event,'delivery:900:committed');assert.equal(ledger.entries[0].sealed,true);assert.equal(f.records.size,0);
});
test('Unacknowledged terminal rows cannot retire, and source shortages refresh without a Clerk',()=>{
 const f=auditSource();f.put(order('delivery:1','waiting'));assert.deepEqual(f.storage.load('town').shortages,[{id:'delivery:1',message:'Supply paper'}]);f.put({...order('delivery:1','working'),reason:'Preparing'});assert.equal(f.storage.load('town').shortages.length,0);
 f.put(order('delivery:1','completed'));f.archive('delivery:1');assert.equal(f.storage.load('town').shortages.length,0);
 let journal=eventJournal(blank());for(let n=1;n<=64;n++)journal=prepareEvent(journal,order('delivery:'+n,'completed')).ledger;
 assert.throws(()=>prepareEvent(journal,order('delivery:65','completed')),/recovery pending/);assert.equal(journal.entries.length,64);assert.equal(journal.archive.count,0);
});
test('Audit archive hash uses standard SHA-256 and legacy identities migrate without fabricated outcomes',()=>{
 for(const text of ['', 'abc', '0'.repeat(64)+'\n1\ndelivery:1\ndelivery:1:committed\nnative_delivery\ncompleted'])assert.equal(auditHash(text),createHash('sha256').update(text).digest('hex'));
 const legacy={version:1,entries:[{id:'legacy:1',service:'native_delivery',state:'completed',reason:'Delivered',event:'legacy:1:committed'},{id:'legacy:2',service:'native_delivery',state:'prepared',reason:'Inspect stores',event:'legacy:2:pending'}]};const journal=eventJournal(legacy);assert.deepEqual(journal.legacy,legacy.entries);assert.equal(journal.archive.count,0);assert.equal(journal.entries.length,0);
});

test('Native Clerk diagnostic retains the original getItem failure after the async fixture boundary',async()=>{
 const original=new Error("Failed to call function 'getItem'.");let calls=0,continued=false;
 await assert.rejects(clerkProbeStages(async at=>{
  at('production copyPackage on detached native bundle');await Promise.resolve();
  at('production recoverCopy native handoff');calls++;throw original;
 }).then(()=>{continued=true;}),error=>{
  assert.equal(error.cause,original);assert(String(error).includes('production recoverCopy native handoff'));assert(String(error).includes(String(original)));assert(String(error).includes(original.stack));return true;
 });assert.equal(calls,1);assert.equal(continued,false);
});
test('Native Clerk diagnostic cannot turn failed metadata or capacity assertions into observations',async()=>{
 for(const stage of ['checking unpaid and paid native contents','reading delivered bundle inventory and remaining metadata']){
  const failure=new assert.AssertionError({message:'Real input cost or metadata mismatch'});
  await assert.rejects(clerkProbeStages(at=>{at(stage);throw failure;}),error=>error.cause===failure&&String(error).includes(stage)&&String(error).includes(failure.message));
 }
 const result={realChecksCompleted:true};assert.equal(await clerkProbeStages(at=>{at('all native assertions completed');return result;}),result);
});

test('Delivered bundle inspection retains the exact native owner and component through all borrowed reads',async()=>{
 const original=supplies();original.nameTag='Family writing bag';original.setDynamicProperty('addon:unknown','keep');
 const view=original.getComponent('minecraft:inventory').container;view.isValid=true;const component={container:view};let gets=0;
 const nativeGet=original.getComponent;original.getComponent=id=>{if(id==='minecraft:inventory'){gets++;return component;}return nativeGet(id);};
 const held=clerkOwnedInventory(original);assert.equal(held.item,original);assert.equal(held.component,component);assert.equal(held.container,view);assert.equal(gets,1);
 await Promise.resolve();for(let n=0;n<3;n++)assert.equal(held.container.getItem(n).amount,2);
 assert.equal(held.item.getDynamicProperty('addon:unknown'),'keep');assert.equal(held.item.nameTag,'Family writing bag');
 // The retained graph owns the actual native objects, not JSON or reconstructed items.
 assert.equal(held.component.container,held.container);assert.equal(held.item,original);
});
test('Delivered bundle inspection fails on invalid/bounded views and preserves native read errors',()=>{
 for(const container of [{isValid:false,size:64},{isValid:true,size:3},{isValid:true,size:NaN}])assert.throws(()=>clerkOwnedInventory({getComponent:()=>({container})}),/unavailable or too small/);
 const error=new Error("Failed to call function 'getItem'."),container={isValid:true,size:64,getItem(){throw error;}};
 const held=clerkOwnedInventory({getComponent:()=>({container})});assert.throws(()=>held.container.getItem(3),actual=>actual===error);
 const invalid=new Error('Invalid native component');assert.throws(()=>clerkOwnedInventory({getComponent(){throw invalid;}}),actual=>actual===invalid);
});

test('Civic report controls persist priorities and reorder live shortages and copy choices without changing orders or supplies',()=>{
 const f=civic(),records=new Map(),auditStorage=bedrockEventStorage(f.api.world,records),audit=createEventCapture({...auditStorage,readOrder:id=>records.get(id),writeOrder:o=>records.set(o.id,o)}),workStorage=reportStorage(f.api.world);
 const clerk=createClerk({...f.api,records,audit,auditStorage,workStorage,enabled:()=>true,diagnose(){throw Error('Supply a writing bundle');}});
 records.set('delivery:1',order());clerk.sync(f.v);const e=sourceEvent('worker','crew','crew:1',1,'blocked','Field work','Supply real seeds in the field store');workStorage.capture(f.v.id,e);
 const original=structuredClone([...records.values()]);clerk.priority(f.v,e.id,'first');clerk.priority(f.v,'delivery:1','attention');const report=clerk.report(f.v);
 assert(report.text.indexOf('Supply real seeds')<report.text.indexOf('Supply a writing bundle'));assert.equal(ledgerRows(report.ledger)[0].id,e.id);assert(clerk.page(f.v,0).includes(e.id));assert.deepEqual([...records.values()],original);
 workStorage.capture(f.v.id,{...e,state:'committed',reason:'Real source completion'});assert.equal(ledgerRows(clerk.sync(f.v))[0].priority,'first');f.read(f.at).setType('minecraft:air');assert.throws(()=>clerk.priority(f.v,e.id,'normal'),/lectern/);workStorage.capture(f.v.id,sourceEvent('worker','crew','crew:2',2,'pending','Field work','Original field work pending'));assert.equal(clerk.report(f.v).available,false);assert.equal(workStorage.load(f.v.id).rows.length,2);
});
test('Actual worker save/recovery journals retain a committed handoff while reporting fails, and later capture without a Clerk',()=>{
 const f=workerFixture(),w=createWorkforce({...f.api,roads:{all:()=>[]},save(){}});w.init();f.v.residents=[];f.give('cobblestone',3);let job=w.api.put({...f.job,role:'miner'});const workStorage=reportStorage(f.api.world),original=f.api.world.setDynamicProperty;let failed=false;
 f.api.world.setDynamicProperty=(key,value)=>{if(key.startsWith('living_villages:work_report_')){failed=true;throw Error('Report storage unavailable');}return original(key,value);};
 try{const plan=w.stores.plan([f.bag],{'cobblestone':1},[{typeId:'minecraft:stone',amount:1}]);w.stores.commit(job,{slots:plan.slots,blocks:[],next:{}});}finally{f.api.world.setDynamicProperty=original;}
 assert(failed);job=w.records.get(job.id);assert.equal(job.pending,null);const receipt=job.clerkSource.receipts.pending;assert.equal(receipt.state,'committed');const quantities=w.stores.counts([f.bag]);assert.equal(quantities['minecraft:cobblestone'],2);assert.equal(quantities['minecraft:stone'],1);
 w.clerk.sync(f.v);w.clerk.sync(f.v);assert.equal(workStorage.load(f.v.id).rows.filter(r=>r.id===receipt.id).length,1);assert.equal(workStorage.load(f.v.id).rows.find(r=>r.id===receipt.id).state,'committed');assert.deepEqual(w.stores.counts([f.bag]),quantities);assert.equal(w.clerk.report(f.v).available,false);
});

test('Report projection cannot make a fitting worker journal exceed its original source budget',()=>{
 const f=workerFixture(),w=createWorkforce({...f.api,roads:{all:()=>[]},save(){}});w.init();let j=w.api.put({...f.job,task:{kind:'mine',site:{x:12,y:64,z:0},cursor:0,path:[],lit:-1}});const base={...j};delete base.clerkSource;delete base.clerkGeneration;const coreBytes=JSON.stringify(base).length;const next={...j,filler:'x'.repeat(29900-coreBytes),pending:{slots:[],blocks:[],next:{}}};assert(JSON.stringify(next).length>30000);const saved=w.api.put(next);assert(saved.pending);assert(JSON.stringify(saved).length<=30000);assert.equal(saved.filler,next.filler);assert(w.clerk.report(f.v).text.includes('unknown'));
});

test('Read-only service diagnosis rejects accidental custody checkpoints before persistence',()=>{
 const o={...order(),service:'baker_bread',role:'baker',version:1,definition:1,progress:0,state:'queued',reason:'Waiting'},records=new Map([[o.id,o]]);let writes=0;
 const s=createServiceOrders({records,put(){writes++;throw Error('Unexpected persistence');},ready(){},adapter:{prepare(actual,custody,mode){assert.equal(actual,o);assert.deepEqual(mode,{reportOnly:true});custody.write({phase:'paid',paid:1});}}});
 assert.throws(()=>s.diagnose(o.id),/Report diagnosis cannot write/);assert.equal(writes,0);assert.equal(records.get(o.id),o);assert.equal(o.bakeryLedger,undefined);
});
