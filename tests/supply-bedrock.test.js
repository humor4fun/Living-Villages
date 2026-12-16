import test from 'node:test';
import assert from 'node:assert/strict';
import {resetRuntime,world,stack} from './fixtures.mjs';
import {SupplyItem} from './worker-fixtures.mjs';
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
