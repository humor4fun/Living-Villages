import test from 'node:test';
import assert from 'node:assert/strict';
import {CLERK_LIMIT,validateLedger,updateLedger,ledgerPage} from '../packs/living_villages_bp/scripts/clerk-ledger.js';
import {copyPackage,prepareCopy,recoverCopy,clerkContext} from '../packs/living_villages_bp/scripts/clerk.js';
import {createClerk} from '../packs/living_villages_bp/scripts/clerk-runtime.js';
import {createServiceOrders} from '../packs/living_villages_bp/scripts/service-orders.js';
import {IngredientBundle} from './baker-bundle-fixtures.mjs';
import {SupplyItem,workerFixture} from './worker-fixtures.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
class RecordItem extends SupplyItem {
 constructor(type,amount=1){super(type,amount);this.props={};this.setLore=lines=>this.lore=[...lines];this.setDynamicProperty=(k,v)=>this.props[k]=v;this.getDynamicProperty=k=>this.props[k];this.getDynamicPropertyIds=()=>Object.keys(this.props);this.clone=()=>{const s=new RecordItem(type,this.amount);s.props={...this.props};s.nameTag=this.nameTag;s.lore=[...this.lore];return s;};}
}
const order=(id='delivery:1',state='waiting')=>({id,village:'town',staff:'clerk',role:'clerk',service:'clerk_copy',definition:1,source:{x:0,y:64,z:0},destination:{x:4,y:64,z:0},slot:0,state,reason:'Supply paper',clerkText:'Ledger page\ndelivery:15:committed\nnative_delivery: Committed delivery'});
const blank=()=>({version:1,entries:[]});
function store(){const slots=new Map();return {size:27,getItem:n=>slots.get(n)?.clone(),setItem(n,item){if(item)slots.set(n,item.clone());else slots.delete(n);},moveItem(n,m,to){if(to.getItem(m))throw Error('Full output');to.setItem(m,this.getItem(n));this.setItem(n,undefined);}};}
const supplies=()=>new IngredientBundle([new RecordItem('minecraft:paper',2),new RecordItem('minecraft:book',2),new RecordItem('minecraft:ink_sac',2)]);
function counts(...inventories){const out={};function add(s){if(!s)return;const bag=s.getComponent('minecraft:inventory')?.container;if(bag){for(let n=0;n<bag.size;n++)add(bag.getItem(n));}else{const key=s.nameTag==='Town Clerk ledger copy'?'copy':s.typeId;out[key]=(out[key]??0)+s.amount;}}for(const inv of inventories)for(let n=0;n<inv.size;n++)add(inv.getItem(n));return out;}
test('One transaction identity survives repeated recovery and pending records never become committed deliveries',()=>{
 let ledger=updateLedger(blank(),[order(),order()]);assert.equal(ledger.entries.length,1);assert.match(ledgerPage(ledger),/Not a committed delivery/);assert.equal(ledger.entries[0].event,'delivery:1:pending');
 ledger=updateLedger(ledger,[order('delivery:1','completed')]);for(let n=0;n<10;n++)ledger=updateLedger(ledger,[order('delivery:1','completed'),order()]);assert.equal(ledger.entries.length,1);assert.equal(ledger.entries[0].event,'delivery:1:committed');assert.match(ledgerPage(ledger),/Committed delivery/);
});
test('Capacity never evicts audit identities, destroys source orders or prevents existing rows finishing',()=>{
 const orders=Array.from({length:CLERK_LIMIT+1},(_,n)=>order('delivery:'+n));const original=structuredClone(orders);let ledger=updateLedger(blank(),orders);assert.equal(ledger.entries.length,64);assert.deepEqual(orders,original);
 ledger=updateLedger(ledger,[order('delivery:0','completed'),order('delivery:64','completed')]);assert.equal(ledger.entries[0].state,'completed');assert(!ledger.entries.some(e=>e.id==='delivery:64'));assert(ledger.entries.some(e=>e.id==='delivery:63'));
 assert.throws(()=>validateLedger({...ledger,entries:[ledger.entries[0],ledger.entries[0]]}),/identity/);assert.throws(()=>validateLedger({...ledger,version:99}),/Unsupported/);
});
test('Paid native clone preserves outer metadata, untouched contents and original unpaid supplies',()=>{
 const original=supplies();original.nameTag='Family writing bag';original.setDynamicProperty('addon:unknown','keep');const before=counts({size:1,getItem:()=>original});const paid=copyPackage(order(),original,RecordItem);
 assert.deepEqual(counts({size:1,getItem:()=>original}),before);assert.equal(paid.nameTag,original.nameTag);assert.equal(paid.getDynamicProperty('addon:unknown'),'keep');assert.deepEqual(counts({size:1,getItem:()=>paid}),{'minecraft:paper':1,'minecraft:book':1,'minecraft:ink_sac':1,copy:1});
 const copy=paid.slots.find(s=>s?.nameTag==='Town Clerk ledger copy');assert(copy.getLore().join('\n').includes('delivery:15:committed'));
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
 const f=civic(),records=new Map();let missing=true;const clerk=createClerk({...f.api,records,enabled:()=>true,diagnose(){if(missing)throw Error('Supply one plain paper in the writing bundle');}});
 records.set('delivery:1',order());clerk.sync(f.v);clerk.sync(f.v);let report=clerk.report(f.v);assert.equal(report.ledger.entries.length,1);assert.equal(report.ledger.shortages.length,1);assert.match(report.text,/Supply one plain paper/);
 missing=false;report=clerk.report(f.v);assert.equal(report.ledger.shortages.length,0);assert(!report.text.includes('Supply one plain paper'));
 for(let n=2;n<=64;n++)records.set('delivery:'+n,order('delivery:'+n,'completed'));clerk.sync(f.v);records.set('delivery:65',order('delivery:65'));missing=true;report=clerk.report(f.v);assert.equal(report.ledger.entries.length,64);assert.match(report.text,/1 live orders not recorded/);assert.match(report.text,/delivery:65: Supply/);assert(records.has('delivery:65'));
 f.read(f.at).setType('minecraft:air');missing=false;report=clerk.report(f.v);assert.equal(report.available,false);assert.equal(report.ledger.entries.length,64);assert(!report.text.includes('Supply one plain paper'));assert(records.has('delivery:65'));
});
