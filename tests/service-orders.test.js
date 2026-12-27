import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {commandPages,JAVA_COMMANDS,BEDROCK_EVENTS} from '../guidebook/java.mjs';
import {verifyCommandReference} from '../tools/guidebook/commands.mjs';
import {createServiceOrders,validateServiceOrder,SERVICE_DEFINITIONS} from '../packs/living_villages_bp/scripts/service-orders.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {workerFixture} from './worker-fixtures.mjs';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';

function fixture(){
 const records=new Map(),persisted=new Map(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0};
 // Deliberately opaque identity: custody must not consult a JSON item codec.
 const item={name:'Heirloom',damage:37,enchantments:{unbreaking:3},components:new Map([['addon:unknown',{payload:'retained'}]])};
 const slots=[new Map([[0,item]]),new Map()],stores={container:p=>p.x===0?from:to};
 const inv=map=>({size:27,getItem:i=>map.get(i),moveItem(i,j,target){const v=map.get(i);if(target.getItem(j))throw Error('occupied');map.delete(i);target.map.set(j,v);},map});
 const from=inv(slots[0]),to=inv(slots[1]);let shortage=null,moves=0;
 const read=p=>({typeId:p.y===64&&p.z===0&&[0,4].includes(p.x)?'minecraft:chest':'minecraft:air',isAir:!(p.y===64&&p.z===0&&[0,4].includes(p.x)),isSolid:p.y===63});
 const native=createNativeServiceAdapter({stores,read,entity:()=>({isValid:true,location:{x:2,y:64,z:0}})});
 let fault;
 const put=(o,id)=>{if(!o){persisted.delete(id);records.delete(id);return;}if(fault?.(o,'before'))throw Error('power loss');persisted.set(o.id,JSON.parse(JSON.stringify(o)));records.set(o.id,o);if(fault?.(o,'after'))throw Error('power loss');return o;};
 const engine=()=>createServiceOrders({records,put,ready(){if(shortage)throw Error(shortage);},adapter:{prepare(o){const p=native.prepare(o);return {...p,commit(){p.commit();moves++;}};}}});
 const request={id:'delivery:1',village:'town',staff:'worker',role:'storekeeper',source,destination,slot:0,service:'native_delivery',definition:1};
 const reload=()=>{records.clear();for(const [id,o]of persisted)records.set(id,JSON.parse(JSON.stringify(o)));return engine();};
 return {records,persisted,request,item,slots,from,to,native,read,put,engine,reload,setFault:f=>{fault=f;},shortage:s=>{shortage=s;},get moves(){return moves;}};
}
test('Services register only implemented real input/output work; future recipes cannot run',()=>{
 assert.deepEqual(Object.keys(SERVICE_DEFINITIONS),['clerk_copy','tailor_commission','herbal_honey','herbal_stew','bakery_bread','bakery_cookies','bakery_pie','bakery_cake','miller_flour','baker_flour','household_pantry','baker_bread','storekeeper_sort','native_delivery']);const f=fixture();assert.throws(()=>f.engine().enqueue({...f.request,service:'baking'}),/not registered/);assert.throws(()=>f.engine().enqueue({...f.request,service:'household_pantry'}),/pantry controls/);assert.equal(f.slots[0].get(0),f.item);


});
test('Bedrock journal fixtures reject fractional/coerced numeric fields and preserve unsupported records',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);const valid=f.records.get(f.request.id);
 for(const field of ['version','slot','progress','definition'])for(const value of [0.5,1.5,'1',true,null,[],{},NaN,Infinity]){
  const malformed={...valid,[field]:value},before={...malformed};assert.throws(()=>validateServiceOrder(malformed));assert.deepEqual(malformed,before);
 }
 for(const value of [0.5,'0',null,Infinity,Number.MAX_SAFE_INTEGER+1]){
  const malformed={...valid,source:{...valid.source,x:value}};assert.throws(()=>validateServiceOrder(malformed));assert.equal(f.slots[0].get(0),f.item);assert.equal(f.slots[1].size,0);
 }
 assert.throws(()=>validateServiceOrder({...valid,reservation:{slot:0.5}}));
 assert.throws(()=>validateServiceOrder({...valid,definition:Number.MAX_SAFE_INTEGER+1}));
});
test('Native whole-stack handoff preserves name, durability, enchantments and unknown components by identity',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);for(let n=0;n<12;n++)s.step(f.request.id);
 assert.equal(f.moves,1);assert.equal(f.slots[0].size,0);assert.equal(f.slots[1].get(0),f.item);assert.equal(f.records.get(f.request.id).state,'completed');
 assert(!JSON.stringify([...f.persisted.values()]).includes('Heirloom'));f.reload().step(f.request.id);assert.equal(f.moves,1);
});
for(const state of ['queued','working:1','working:2','prepared','completed'])for(const edge of ['before','after'])test(`Durable boundary ${state} ${edge}: restart preserves one native owner and never repeats a charge`,()=>{
 const f=fixture();let fired=false;
 f.setFault((o,e)=>{if(fired||e!==edge||`${o.state}${o.state==='working'?':'+o.progress:''}`!==state)return false;fired=true;return true;});
 let s=f.engine();try{s.enqueue(f.request);for(let n=0;n<4;n++)s.step(f.request.id);}catch(e){assert.match(e.message,/power loss/);}
 assert(fired);f.setFault(null);s=f.reload();if(!f.records.has(f.request.id))s.enqueue(f.request);
 for(let n=0;n<12;n++)s.step(f.request.id);
 assert.equal([...f.slots[0].values(),...f.slots[1].values()].filter(i=>i===f.item).length,1);assert(f.moves<=1);
 assert(['completed','paused'].includes(f.records.get(f.request.id).state));
});
for(const reason of ['Assigned staff absent/dead/unloaded','Assigned staff changed profession','Storage equipment broken','Source unloaded','Missing input','Store inaccessible'])test(`Shortage: ${reason} never consumes`,()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);f.shortage(reason);for(let n=0;n<4;n++)s.step(f.request.id);assert.equal(f.moves,0);assert.equal(f.slots[0].get(0),f.item);assert.equal(f.records.get(f.request.id).reason,reason);
 f.shortage(null);for(let n=0;n<4;n++)s.step(f.request.id);assert.equal(f.moves,1);
});
test('Full output is checked before progress or custody; fresh capacity is checked again after player interference',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);s.step(f.request.id);s.step(f.request.id);for(let n=0;n<27;n++)f.slots[1].set(n,{player:n});s.step(f.request.id);
 assert.equal(f.moves,0);assert.equal(f.slots[0].get(0),f.item);assert.match(f.records.get(f.request.id).reason,/full/);
 f.slots[1].delete(3);s.step(f.request.id);assert.equal(f.slots[1].get(3),f.item);assert.equal(f.slots[1].get(0).player,0);
});
test('Players freely remove or replace selected supplies: absence waits and replacement moves intact',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);s.step(f.request.id);f.slots[0].delete(0);s.step(f.request.id);assert.match(f.records.get(f.request.id).reason,/Missing input/);
 const player={opaque:'new native item'};f.slots[0].set(0,player);for(let n=0;n<4;n++)s.step(f.request.id);assert.equal(f.slots[1].get(0),player);
});
test('Cancellation before handoff is idempotent; ambiguous cancellation preserves both stores',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);s.step(f.request.id);s.cancel(f.request.id);s.cancel(f.request.id);s.step(f.request.id);assert.equal(f.moves,0);assert.equal(f.slots[0].get(0),f.item);s.archive(f.request.id);assert.equal(f.records.size,0);
 s.enqueue(f.request);f.put({...f.records.get(f.request.id),state:'prepared'});s.cancel(f.request.id);assert.equal(f.records.get(f.request.id).state,'paused');assert.throws(()=>s.archive(f.request.id));assert.equal(f.moves,0);
});
for(const after of [false,true])test(`Native adapter exception ${after?'after':'before'} handoff pauses without reconstructing originals`,()=>{
 const f=fixture(),s=f.engine(),move=f.from.moveItem.bind(f.from);f.from.moveItem=(...a)=>{if(after)move(...a);throw Error('native boundary');};
 s.enqueue(f.request);for(let n=0;n<10;n++)s.step(f.request.id);
 assert.equal(f.records.get(f.request.id).state,'paused');assert.equal((after?f.slots[1]:f.slots[0]).get(0),f.item);
 const player=(after?f.slots[1]:f.slots[0]).get(0);f.slots[0].clear();f.slots[1].clear();
 for(let n=0;n<4;n++)f.reload().step(f.request.id);assert.equal(player,f.item);assert.equal(f.slots[0].size+f.slots[1].size,0);
});
test('Unsupported adapter, aliases, unknown definitions and newer save schema preserve original custody',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);f.from.moveItem=undefined;s.step(f.request.id);assert.match(f.records.get(f.request.id).reason,/unsupported/);assert.equal(f.slots[0].get(0),f.item);
 assert.throws(()=>f.native.prepare({...f.request,destination:f.request.source}),/separate/);
 f.put({...f.records.get(f.request.id),definition:2});s.step(f.request.id);assert.equal(f.records.get(f.request.id).state,'paused');assert.throws(()=>validateServiceOrder({...f.records.get(f.request.id),version:2}));
});
test('Order budget, one active assignment and stale repeated ticks remain bounded',()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);assert.throws(()=>s.enqueue({...f.request,id:'second'}),/already/);s.cancel(f.request.id);
 for(let n=1;n<32;n++){s.enqueue({...f.request,id:'extra:'+n,staff:'worker:'+n});s.cancel('extra:'+n);}assert.throws(()=>s.enqueue({...f.request,id:'overflow',staff:'other'}),/history/);
});
for(const mode of ['unloaded','broken','blocked','distant','journal'])test(`Native equipment adapter actually rejects ${mode} stores`,()=>{
 const f=fixture(),adapter=createNativeServiceAdapter({stores:{container:p=>p.x===0?f.from:f.to},
  read:p=>mode==='unloaded'?undefined:mode==='broken'?{typeId:'minecraft:air'}:mode==='blocked'?{typeId:'minecraft:chest',isAir:false}:f.read(p),
  entity:()=>({isValid:true,location:{x:mode==='distant'?100:2,y:64,z:0}}),locked:()=>mode==='journal'});
 assert.throws(()=>adapter.prepare(f.request));assert.equal(f.slots[0].get(0),f.item);assert.equal(f.slots[1].size,0);
});
test('Workforce lifecycle checks death, reassignment, unload and old journals using actual resident records',()=>{
 const f=workerFixture(),r={id:f.actor.id,role:'storekeeper',kind:'custom',home:null,work:null};f.v.residents=[r];
 const source={x:0,y:64,z:0},destination={x:4,y:64,z:0};f.chest(source,[['coal',4]]);f.chest(destination);
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[destination]});
 const request={id:'lifecycle',village:f.v.id,staff:r.id,role:r.role,service:'native_delivery',definition:1,source,destination,slot:0};w.services.enqueue(request);
 f.actor.isValid=false;w.tick();assert.match(w.services.records.get('lifecycle').reason,/absent|unloaded/);
 f.actor.isValid=true;r.role='farmer';w.tick();assert.match(w.services.records.get('lifecycle').reason,/profession/);
 r.role='storekeeper';const job=w.getJob(f.v,r);w.api.put({...job,pending:{slots:[],blocks:[],next:{}}});
 w.tick();assert.match(w.services.records.get('lifecycle').reason,/recovering/);
 // Explicitly model an older engine without native moveItem; other fixtures now
 // support the packet transport API. Existing recovery still owns its journal.
 delete f.stores.container(source).moveItem;
 assert.equal(w.records.get(r.id).pending,null);w.tick();assert.match(w.services.records.get('lifecycle').reason,/unsupported/);
 assert.equal(f.stores.container(source).getItem(0).amount,4);assert.equal(f.stores.container(destination).getItem(0),undefined);
 w.services.cancel('lifecycle');w.tick();assert.equal(w.services.records.get('lifecycle').state,'cancelled');
});
test('Service command instructions cover literal action-list registrations and reject undocumented/dynamic actions',()=>{
 const root=fs.mkdtempSync(path.join(os.tmpdir(),'living-villages-service-commands-'));
 const file=path.join(root,'java/src/main/java/com/humor4fun/livingvillages/VillageCommands.java');
 const java=fs.readFileSync('java/src/main/java/com/humor4fun/livingvillages/VillageCommands.java','utf8');
 const h=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const html=commandPages({}, {h,fig:(file,alt,cls,after)=>`<figure><img src="assets/${h(file)}" alt="${h(alt)}">${after}</figure>`,callout:(title,body)=>`<aside><b>${h(title)}</b>${h(body)}</aside>`}).map(p=>p.body).join('\n');
 try{
  fs.mkdirSync(path.dirname(file),{recursive:true});fs.writeFileSync(file,java);
  fs.copyFileSync('java/src/main/java/com/humor4fun/livingvillages/PublicSpaceCommands.java',path.join(path.dirname(file),'PublicSpaceCommands.java'));
  fs.cpSync('packs/living_villages_bp/scripts',path.join(root,'packs/living_villages_bp/scripts'),{recursive:true});
  assert.deepEqual(verifyCommandReference(root,html),{java:JAVA_COMMANDS.length,bedrock:BEDROCK_EVENTS.length});
  for(const id of ['services','serviceorder','servicecancel','servicearchive'])assert(html.includes(`data-guide-command="java:${id}"`));
  fs.writeFileSync(file,java.replace('"servicecancel"','"undocumentedservice"'));
  assert.throws(()=>verifyCommandReference(root,html),/Document every public Java command/);
  for(const id of ['bakerybread','bakerycookies','bakerypie','bakerycake']){
   assert(html.includes(`data-guide-command="java:${id}"`));
   fs.writeFileSync(file,java.replace('"'+id+'"','"undocumentedbakery"'));
   assert.throws(()=>verifyCommandReference(root,html),/Document every public Java command/);
  }
  fs.writeFileSync(file,java.replace('List.of("bakerybread", "bakerycookies", "bakerypie", "bakerycake")','List.of("bakerybread", bakeryActionName)'));
  assert.throws(()=>verifyCommandReference(root,html),/action lists must contain literal names/);
  fs.writeFileSync(file,java.replace('List.of("servicecancel", "servicearchive")','List.of("servicecancel", serviceActionName)'));
  assert.throws(()=>verifyCommandReference(root,html),/action lists must contain literal names/);
 }finally{fs.rmSync(root,{recursive:true,force:true});}
});

test('Full roster: service staff at resident 128 stays reserved through bounded workforce visits',()=>{
 const f=workerFixture(),staff={id:f.actor.id,role:'storekeeper',kind:'custom',home:null,work:null};
 f.v.residents=Array.from({length:127},(_,n)=>({id:'unloaded:'+n,role:'farmer',kind:'custom',home:null,work:null}));f.v.residents.push(staff);
 const source={x:0,y:64,z:0},destination={x:4,y:64,z:0};f.chest(source,[['coal',4]]);f.chest(destination);
 // Keep this order pending to exercise reservation across the bounded roster.
 delete f.stores.container(source).moveItem;
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[destination]});
 w.services.enqueue({id:'last-resident',village:f.v.id,staff:staff.id,role:staff.role,service:'native_delivery',definition:1,source,destination,slot:0});
 for(let n=0;n<16;n++)w.tick();
 assert.match(w.statuses.get(staff.id),/Assigned to a service order/);
 assert.equal(w.services.records.get('last-resident').staff,staff.id);
 assert.equal(f.stores.container(source).getItem(0).amount,4);
 assert.equal(f.stores.container(destination).getItem(0),undefined);
 assert.equal(f.v.residents.length,128);
});
