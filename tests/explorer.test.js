import test from 'node:test';
import assert from 'node:assert/strict';
import {workerFixture,SupplyItem,world} from './worker-fixtures.mjs';
import {nativeInventory} from './native-inventory-fixture.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {createWorkerExploration} from '../packs/living_villages_bp/scripts/worker-exploration.js';
import {observeExplorer,retainExplorerEvidence,explorerReports,validateExplorerSurvey} from '../packs/living_villages_bp/scripts/explorer-evidence.js';
const air={isAir:true,typeId:'minecraft:air'};
function expedition(){
 const s=workerFixture();nativeInventory(s.r,s.actor.inventory,'pack');
 const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);s.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at);if(type==='living_villages:farmer_custody')nativeInventory(s.r,e.inventory,'custody');return e;};
 const home={id:'house_garden',variant:'low',origin:{x:20,y:63,z:20}};s.v.completed=[home];const h=housingSlots([home])[0],bed={x:Math.floor(h.location.x),y:h.location.y,z:Math.floor(h.location.z)};
 s.read(bed).setType('minecraft:bed');s.read({...bed,z:bed.z+1}).setType('minecraft:bed');s.v.residents=[{id:s.job.id,kind:'custom',role:'explorer',home:{building:h.building,bed:h.bed}}];
 s.depot={x:-2,y:64,z:2};nativeInventory(s.r,s.chest(s.depot),'archive');
 const copyBook=(book)=>{const clone=book.clone.bind(book);book.properties={};book.getDynamicProperty=k=>book.properties[k];book.setDynamicProperty=(k,v)=>{book.properties[k]=v;};book.getDynamicPropertyIds=()=>Object.keys(book.properties);book.clone=()=>{const next=copyBook(clone());next.properties={...book.properties};next.nativePages=book.nativePages;return next;};return book;};
 const set=s.actor.inventory.setItem.bind(s.actor.inventory);s.actor.inventory.setItem=(slot,item)=>set(slot,item?.typeId==='minecraft:writable_book'&&!item.setDynamicProperty?copyBook(item):item);
 for(const [id,n] of Object.entries({iron_shovel:1,compass:1,writable_book:1,bread:9,torch:5,paper:1,ink_sac:1}))s.give(id,n);
 s.put({...s.job,role:'explorer',store:s.depot});s.exploration=createWorkerExploration({...s.api,roads:{all:()=>[]}});
 s.configure=()=>s.exploration.expeditions.configure(s.records.get(s.job.id),s.v,s.actor,'all',1);
 s.step=()=>s.exploration.expeditions.step(s.records.get(s.job.id),s.v,s.actor,100);
 s.trail=()=>s.exploration.getTrail(s.records.get(s.job.id).task.trail);s.configure();return s;
}
function drive(s,predicate,limit=600){for(let n=0;n<limit&&!predicate();n++)s.step();assert(predicate(),'bounded fixture failed to reach expected stage');}
const count=(s,id)=>{let n=0;for(let i=0;i<s.actor.inventory.size;i++){const item=s.actor.inventory.getItem(i);if(item?.typeId==='minecraft:'+id)n+=item.amount;}return n;};
test('Explorer rays inspect at most two exposed cells, stop at walls and never report buried or unloaded resources',()=>{
 const reads=[],read=p=>{reads.push({...p});if(p.x===1)return {isAir:false,typeId:'minecraft:stone'};if(p.x===2)return {isAir:false,typeId:'minecraft:diamond_ore'};if(p.z===1)return undefined;if(p.y===-1)return {isAir:false,typeId:'minecraft:deepslate_iron_ore'};return air;};
 const s=observeExplorer(read,{x:0,y:0,z:0});assert.equal(s.unknown,true);assert.equal(s.observations.length,1);assert.equal(s.observations[0].type,'minecraft:deepslate_iron_ore');assert(!reads.some(p=>p.x===2));assert(reads.length<=12);assert(s.reads<=24);
});
test('Explorer revisit/reload/multiple staff deduplicate facts while retaining each walked sample and expedition witness',()=>{
 const fact={key:'1,64,0:minecraft:iron_ore',at:{x:1,y:64,z:0},type:'minecraft:iron_ore',kind:'deposits'};
 let rows=retainExplorerEvidence([], [fact],0);rows=retainExplorerEvidence(JSON.parse(JSON.stringify(rows)),[fact],0);rows=retainExplorerEvidence(rows,[fact],1);assert.deepEqual(rows[0].samples,[0,1]);
 const trail=id=>({id,points:[[0,64,0],[1,64,0]],survey:{staff:id,stage:'delivered',observations:rows}}),reports=explorerReports([trail('one'),trail('two')],{delivered:true});assert.equal(reports.length,1);assert.equal(reports[0].evidence.length,2);assert.deepEqual(reports[0].evidence[0].samples[1].at,[1,64,0]);
});
test('Explorer only appends an adjacent planned step after the actor really arrives; a permissive navigation result is not evidence',()=>{
 const s=expedition();drive(s,()=>!!s.trail().survey.pending);const before=s.trail().points.length;
 const original=s.api.go;s.actor.location={x:.5,y:64,z:.5}; // planned endpoint has not been visited
 const fresh=createWorkerExploration({...s.api,go:()=>true,roads:{all:()=>[]}});fresh.init();fresh.expeditions.step(s.records.get(s.job.id),s.v,s.actor,100);
 assert.equal(fresh.getTrail(s.trail().id).points.length,before);assert(original);assert.equal(s.trail().complete,false);
});
test('Explorer full bounded trip spends actual travel/writing supplies, retraces the path and delivers one native notebook',()=>{
 const s=expedition();s.read({x:1,y:63,z:0}).setType('minecraft:iron_ore');
 drive(s,()=>s.trail().survey.stage==='delivered');assert.equal(s.trail().points.length,65);assert.equal(s.trail().complete,false);assert.equal(count(s,'bread'),0);assert.equal(count(s,'torch'),0);assert.equal(count(s,'paper'),0);assert.equal(count(s,'ink_sac'),0);assert.equal(count(s,'writable_book'),0);assert.equal(Array.from({length:s.stores.container(s.depot).size},(_,i)=>s.stores.container(s.depot).getItem(i)).filter(i=>i?.typeId==='minecraft:writable_book').length,1);assert.equal(s.actor.location.x,.5);
 const reports=s.exploration.expeditions.reports(s.exploration.trailsFor(s.v.id));assert.equal(reports.length,1);assert(reports[0].evidence[0].samples.length>0);assert.throws(s.step,/delivered/);
 const fresh=createWorkerExploration({...s.api,roads:{all:()=>[]}});fresh.init();assert.deepEqual(fresh.expeditions.reports(fresh.trailsFor(s.v.id)),reports);
});
test('Explorer blocked and unknown outward segments return retained reports; changed return paths retain pack and evidence',()=>{
 for(const mode of ['blocked','unknown']){const s=expedition();if(mode==='blocked')for(const y of [63,64,65,66])s.read({x:1,y,z:0}).setType('minecraft:stone');else s.r.unloaded=new Set(['1,64,0','1,65,0','1,63,0']);drive(s,()=>s.trail().survey.stage==='returning');assert.equal(s.trail().points.length,1);assert.equal(s.trail().survey.segments[0].state,mode);drive(s,()=>s.trail().survey.stage==='delivered');}
 const s=expedition();drive(s,()=>s.trail().points.length===3);const t=s.trail();s.exploration.getTrail(t.id).survey.stage='returning';s.exploration.getTrail(t.id).survey.cursor=1;s.read({x:1,y:64,z:0}).setType('minecraft:chest');const before=count(s,'bread');assert.throws(s.step,/Return segment.*blocked/);assert.equal(count(s,'bread'),before);assert.equal(count(s,'writable_book'),1);assert(s.trail().survey.segments.some(e=>e.state==='blocked'));
});
test('Explorer equipment/food/home/archive interference prevents spending or losing special native belongings',()=>{
 for(const mode of ['food','home','tool','book']){const s=expedition();const special=new SupplyItem('minecraft:diamond');special.nameTag='Retain native family heirloom';s.actor.inventory.setItem(12,special);
  if(mode==='home')s.v.residents[0].home=null;else s.actor.inventory.setItem(mode==='food'?3:mode==='tool'?0:2,undefined);
  assert.throws(s.step,/bread|home|tool|book/);assert.equal(count(s,'paper'),1);assert.equal(s.actor.inventory.getItem(12).nameTag,'Retain native family heirloom');
 }
 const s=expedition();drive(s,()=>s.trail().survey.stage==='delivery');const inv=s.stores.container(s.depot);for(let n=0;n<inv.size;n++)inv.setItem(n,new SupplyItem('minecraft:cobblestone',64));assert.throws(s.step,/full/);assert.equal(count(s,'writable_book'),1);assert.equal(s.trail().survey.stage,'delivery');
});
test('Explorer native before/after debit interruption and stale worker projection never repeat mapping charges',()=>{
 for(const after of [false,true]){const s=expedition();let fired=false;s.r.nativeHook=e=>{if(!fired&&e.name==='moveItem'&&e.after===after){fired=true;throw Error('Injected Explorer native interruption');}};try{s.step();}catch{}assert(fired);s.r.nativeHook=null;
  const current=JSON.parse(world.getDynamicProperty('test-worker:'+s.job.id));s.records.set(s.job.id,current);for(let n=0;n<12;n++){s.stores.reconcileFarmer();const j=s.records.get(s.job.id);if(j.pending)s.stores.recover(j);}
  const remaining=count(s,'paper');assert([0,1].includes(remaining));if(remaining===0){s.step();assert.equal(count(s,'paper'),0);assert.equal(s.trail().survey.stage,'outbound');}assert.equal(count(s,'writable_book'),1);assert.equal(count(s,'compass'),1);
 }
});
test('Explorer evidence validation rejects corrupt samples without editing original saved facts',()=>{
 const s=expedition(),t=s.trail();validateExplorerSurvey(t.survey,t.points);const raw=JSON.stringify(t);assert.throws(()=>validateExplorerSurvey({...t.survey,sampled:3},t.points));assert.equal(JSON.stringify(t),raw);
});
test('Explorer native book handoff failure before/after transfer resolves once after reload without losing page metadata',()=>{
 for(const after of [false,true]){const s=expedition();const original=s.actor.inventory.getItem(2);original.nameTag='Survey journal with personal pages';original.nativePages='native page payload';s.actor.inventory.setItem(2,original);
  drive(s,()=>s.trail().survey.stage==='delivery');let fired=false;s.r.nativeHook=e=>{if(!fired&&e.name==='moveItem'&&e.label==='pack'&&e.after===after){fired=true;throw Error('Interrupted native report handoff');}};assert.throws(s.step,/Interrupted/);assert(fired);s.r.nativeHook=null;
  const fresh=createWorkerExploration({...s.api,roads:{all:()=>[]}});fresh.init();s.records.set(s.job.id,JSON.parse(world.getDynamicProperty('test-worker:'+s.job.id)));fresh.expeditions.step(s.records.get(s.job.id),s.v,s.actor,100);
  const t=fresh.getTrail(s.trail().id);assert.equal(t.survey.stage,'delivered');const out=s.stores.container(s.depot),books=Array.from({length:out.size},(_,i)=>out.getItem(i)).filter(i=>i?.typeId==='minecraft:writable_book');assert.equal(books.length,1);assert.equal(books[0].nameTag,'Survey journal with personal pages');assert.equal(books[0].nativePages,'native page payload');assert.equal(count(s,'writable_book'),0);
 }
});
