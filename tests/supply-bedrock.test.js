import test from 'node:test';
import assert from 'node:assert/strict';
import {resetRuntime,world,stack} from './fixtures.mjs';
import {SupplyItem,workerFixture} from './worker-fixtures.mjs';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {observeBedrockSupply} from '../packs/living_villages_bp/scripts/supply-bedrock.js';
import {settlementSupply} from '../packs/living_villages_bp/scripts/supply-status.js';
import {createSupplyUI} from '../packs/living_villages_bp/scripts/supply-ui.js';
function fixture(){
 const r=resetRuntime(),b={id:'doctor',variant:'clinic',layoutSeed:0,decorVersion:3,origin:{x:0,y:63,z:0}},slot=workplacesFor(b).find(s=>s.role==='healer'),at={x:slot.station.x,y:63+slot.station.y,z:slot.station.z};r.dimension.getBlock(at).setType(slot.stationType);
 const healer=r.dimension.spawnEntity('living_villages:resident',{...at,x:at.x+1}),other=r.dimension.spawnEntity('living_villages:resident',{...at,x:at.x+2});healer.dimension=r.dimension;other.dimension=r.dimension;
 const slots=new Map([[0,new SupplyItem('minecraft:wheat',5)],[1,new SupplyItem('minecraft:diamond',1)]]);slots.get(1).nameTag='Family keepsake';let writes=0;const inv={size:8,getItem:i=>slots.get(i)?.clone(),setItem(){writes++;throw Error('Read-only observer must not write');}};healer.getComponent=name=>name==='minecraft:inventory'?{container:inv}:undefined;
 const a={id:'a',name:'Alpha',initialized:true,completed:[b],residents:[{id:healer.id,role:'healer'}],pending:{id:'bakery',phase:'walking'}},bTown={id:'b',name:'Beta',initialized:true,completed:[],residents:[{id:other.id,role:'baker'}]};
 const workforce={records:new Map(),statuses:new Map(),publicStores:()=>[],config:()=>({enabled:true})};const observe=v=>observeBedrockSupply(v,{world,read:p=>r.dimension.getBlock(p),workforce,ItemStack:SupplyItem,caravans:{records:()=>[]}});
 return {r,a,bTown,healer,at,slot,slots,observe,writes:()=>writes};
}
test('Bedrock supply observer uses only the selected town, verifies intact attended clinics and never moves personal items',()=>{
 const f=fixture(),before=JSON.stringify(f.a),a=settlementSupply(f.observe(f.a)),b=settlementSupply(f.observe(f.bTown));assert.equal(a.states['role:healer'].count,1);assert.equal(b.states['role:healer'].count,0);assert.equal(b.states['role:baker'].count,1);assert.equal(a.states['building:bakery'].count,0);assert.equal(a.states['service:clinic'].operational,1);assert.equal(a.states['resource:minecraft:wheat'].count,5);assert.equal(f.writes(),0);assert.equal(f.slots.get(1).nameTag,'Family keepsake');assert.equal(JSON.stringify(f.a),before);
 f.r.dimension.getBlock(f.at).setType('minecraft:air');assert.equal(settlementSupply(f.observe(f.a)).states['service:clinic'].operational,0);
 f.r.dimension.getBlock(f.at).setType(f.slot.stationType);f.r.unloadedEntities=new Set([f.healer.id]);const unloaded=settlementSupply(f.observe(f.a));assert.equal(unloaded.states['role:healer'].count,1);assert.equal(unloaded.states['role:healer'].loaded,0);assert.equal(unloaded.states['service:clinic'].operational,0);
});
test('Bedrock supply graph paginates and browses links with fresh observations without assigning jobs or starting projects',async()=>{
 const f=fixture(),responses=[0,0,0,{canceled:true}],forms=[];class Form{title(v){this.heading=v;return this;}body(v){this.description=v;return this;}button(){return this;}async show(){forms.push(this);const x=responses.shift();return typeof x==='number'?{selection:x,canceled:false}:x;}}
 let observed=0;const player={isValid:true},ui=createSupplyUI({ActionFormData:Form,getVillage:id=>id===f.a.id?f.a:undefined,observe:v=>{observed++;return f.observe(v);}}),before=JSON.stringify(f.a);await ui(player,f.a.id);assert(observed>=3);assert(forms.some(f=>f.description.includes('No construction unlocks')||f.description.includes('Read only.')));assert.equal(JSON.stringify(f.a),before);assert.equal(f.writes(),0);
});
test('Bedrock special role counts keep foremen and origin-owned convoy membership separate from resident professions',()=>{
 const f=fixture();const foreman=f.r.dimension.spawnEntity('living_villages:pillager_builder',{x:0,y:64,z:0}),crew=f.r.dimension.spawnEntity('living_villages:caravan_crew',{x:2,y:64,z:0}),foreign=f.r.dimension.spawnEntity('living_villages:caravan_crew',{x:3,y:64,z:0});f.a.builderId=foreman.id;f.a.faction='pillager';
 const observe=v=>observeBedrockSupply(v,{world,read:p=>f.r.dimension.getBlock(p),ItemStack:SupplyItem,caravans:{records:()=>[{origin:'a',cleaned:false,members:[{role:'farmer',entity:crew.id},{role:'pack',entity:'llama'}]},{origin:'b',cleaned:false,members:[{role:'farmer',entity:foreign.id}]}]}});
 const report=settlementSupply(observe(f.a));assert.equal(report.states['role:foreman'].count,1);assert.equal(report.states['role:builder'].count,0);assert.equal(report.states['role:caravan_crew'].count,1);assert.equal(report.states['role:farmer'].count,0);assert.equal(report.states['service:clinic'].operational,0);
});
test('Bedrock supply observations conservatively deduplicate linked double chest aliases',()=>{
 const f=fixture(),a={x:20,y:64,z:0},b={x:21,y:64,z:0};for(const at of [a,b])f.r.dimension.getBlock(at).setType('minecraft:chest');const inv={size:54,getItem:i=>i===0?new SupplyItem('minecraft:wheat',10):undefined};f.r.inventories.set('20,64,0',inv);f.r.inventories.set('21,64,0',inv);
 const snapshot=observeBedrockSupply(f.a,{world,read:p=>f.r.dimension.getBlock(p),ItemStack:SupplyItem,workforce:{records:new Map(),publicStores:()=>[a,b,a]}});assert.equal(snapshot.resources['minecraft:wheat'],15);assert(snapshot.resourceSurveyLimited);assert.equal(f.writes(),0);
});

test('Bedrock inspection excludes newly reserved field duty before the next workforce tick without rewriting journals',()=>{
 const f=workerFixture(),r={id:f.actor.id,role:'farmer',kind:'custom',home:null,work:null};f.v.residents=[r];
 const rawKey='living_villages:service_future',raw=JSON.stringify({version:99,staff:r.id,state:'queued',opaque:{retain:['unknown','journal']}});world.setDynamicProperty(rawKey,raw);
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[]});
 const job={...w.getJob(f.v,r),task:{kind:'farm',site:{x:2,y:64,z:2}},pending:null};w.records.set(r.id,job);w.statuses.set(r.id,'Working');f.give('iron_hoe');f.give('wheat',7);
 const observe=()=>settlementSupply(observeBedrockSupply(f.v,{world,read:f.read,workforce:w,ItemStack:SupplyItem}));
 assert.equal(observe().states['service:work:farmer'].operational,1,'Unsupported raw records are preserved, not interpreted as reservations');
 w.services.enqueue({id:'before-next-tick',village:f.v.id,staff:r.id,role:r.role,service:'native_delivery',definition:1,source:{x:4,y:64,z:0},destination:{x:6,y:64,z:0},slot:0});
 const before=JSON.stringify({v:f.v,job,orders:[...w.services.records],properties:world.getDynamicPropertyIds().map(k=>[k,world.getDynamicProperty(k)])}),writes=f.r.containerWrites;
 const report=observe();assert.equal(w.statuses.get(r.id),'Working','No bounded tick has refreshed the cached status');assert.equal(report.states['role:farmer'].count,1);assert.equal(report.states['role:farmer'].loaded,1);assert.equal(report.states['service:work:farmer'].operational,0);assert.match(report.states['service:work:farmer'].shortages.join(' '),/depot delivery/);assert.equal(report.states['resource:minecraft:wheat'].count,7);
 assert.equal(JSON.stringify({v:f.v,job,orders:[...w.services.records],properties:world.getDynamicPropertyIds().map(k=>[k,world.getDynamicProperty(k)])}),before);assert.equal(f.r.containerWrites,writes);assert.equal(world.getDynamicProperty(rawKey),raw);
 for(const state of ['waiting','working','prepared','completed','cancelled','paused']){const order={...w.services.records.get('before-next-tick'),state};w.services.records.set(order.id,order);const saved=JSON.stringify(order);assert.equal(observe().states['service:work:farmer'].operational,['completed','cancelled','paused'].includes(state)?1:0,state);assert.equal(JSON.stringify(order),saved);}
});
test('Bedrock unloaded owned pack alone makes stock totals incomplete without loading or inventing items',()=>{
 const f=fixture();f.a.completed=[];delete f.a.pending;f.r.unloadedEntities=new Set([f.healer.id]);const before=JSON.stringify(f.a),snapshot=f.observe(f.a),report=settlementSupply(snapshot);
 assert.equal(report.states['role:healer'].count,1);assert.equal(report.states['role:healer'].loaded,0);assert.equal(report.states['resource:minecraft:wheat'].count,0);assert.equal(snapshot.resourceSurveyLimited,true);assert.match(report.states['resource:minecraft:wheat'].shortages.join(' '),/lower bounds/);assert.equal(JSON.stringify(f.a),before);assert.equal(f.writes(),0);assert(f.r.unloadedEntities.has(f.healer.id));
});
