import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {resetRuntime,world,system,ActionFormData,ItemStack,permutation} from './fixtures.mjs';
import {createBathhouse,BATH,safeBath} from '../packs/living_villages_bp/scripts/bathhouse.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {nativeInventory} from './native-inventory-fixture.mjs';
import {observeBedrockSupply} from '../packs/living_villages_bp/scripts/supply-bedrock.js';
import {SUPPLY_GRAPH,supplyNode,supplyNeighbours} from '../packs/living_villages_bp/scripts/supply-graph.js';
import {SUPPLY_PLANS} from '../packs/living_villages_bp/scripts/supply-plans.js';
import {supplyProfile,supplyAnchor} from '../guidebook/supply.mjs';
import {settlementSupply} from '../packs/living_villages_bp/scripts/supply-status.js';
import {BUILDING_NOTES} from '../guidebook/reference.mjs';

function fixture(){
 const r=resetRuntime(),b={id:'bathhouse',variant:'village_baths',decorVersion:3,origin:{x:0,y:64,z:0}},home={id:'cottage',variant:'legacy',origin:{x:40,y:64,z:0}};
 const slot=workplacesFor(b).find(s=>s.role==='bath_attendant');assert(slot,'Existing bathhouse has assigned attendant station');
 const absolute=p=>({x:b.origin.x+p.x,y:b.origin.y+p.y,z:b.origin.z+p.z}),station=absolute(slot.station),changing=absolute(slot);
 const bath=[{x:1,z:0},{x:-1,z:0},{x:0,z:1},{x:0,z:-1}].map(d=>({...changing,x:changing.x+d.x,y:changing.y-1,z:changing.z+d.z})).find(p=>p.x!==station.x||p.z!==station.z);
 for(let x=-2;x<=2;x++)for(let z=-2;z<=2;z++)for(let y=-1;y<=2;y++)r.dimension.getBlock({x:bath.x+x,y:bath.y+y,z:bath.z+z}).setType(y===-1?'minecraft:stone':'minecraft:air');
 for(const d of [{x:1,z:0},{x:-1,z:0},{x:0,z:1},{x:0,z:-1}])r.dimension.getBlock({...bath,x:bath.x+d.x,z:bath.z+d.z}).setType('minecraft:stone');
 r.dimension.getBlock(bath).setPermutation(permutation('minecraft:water',{liquid_depth:0}));r.dimension.getBlock(station).setType(slot.stationType);
 const bed=housingSlots([home])[0];r.dimension.getBlock({x:Math.floor(bed.location.x),y:bed.location.y,z:Math.floor(bed.location.z)}).setType('minecraft:bed');
 r.dimension.getBlock({x:Math.floor(bed.location.x),y:bed.location.y,z:Math.floor(bed.location.z)+1}).setType('minecraft:bed');
 const staff=r.dimension.spawnEntity('living_villages:resident',{...changing,x:changing.x+.5,z:changing.z+.5});staff.getComponent=()=>({currentValue:20});
 const v={id:'baths',completed:[b,home],residents:[{id:staff.id,role:'bath_attendant',home:{building:bed.building,bed:bed.bed},work:{building:'bathhouse:village_baths',slot:slot.slot}}]};
 const create=()=>createBathhouse({world,system,ActionFormData,ItemStack,getVillages:()=>[v],read:p=>r.dimension.getBlock(p)});
 const service=create();
 function patient(id='guest'){
  const p=r.player(id,[['minecraft:water_bucket',1],['minecraft:white_wool',1],['minecraft:diamond',3,'Heirloom']]);p.location={...bath,x:bath.x+.5,z:bath.z+.5};
  p.health={currentValue:10,effectiveMax:20,setCurrentValue(value){this.currentValue=value;return true;}};
  p.getComponent=name=>name==='minecraft:health'?p.health:{container:p.inventory};nativeInventory(r,p.inventory,id);return p;
 }
 function step(n=1){for(let i=0;i<n;i++){r.absoluteTime=world.getAbsoluteTime()+1;service.tick();}}
 return {r,b,v,staff,station,changing,bath,service,create,patient,step};
}
test('Bathhouse: actual attended session spends one water, retains native towel/keepsake, heals once and records cooldown',()=>{
 const f=fixture(),p=f.patient();const original=p.inventory.getItem(2);f.service.request(p,f.staff.id);f.step(BATH.duration-1);
 assert.equal(p.health.currentValue,10);assert.equal(p.inventory.getItem(0).typeId,'minecraft:water_bucket');
 f.step();assert.equal(p.health.currentValue,14);assert.equal(p.inventory.getItem(0).typeId,'minecraft:bucket');assert.equal(p.inventory.getItem(0).amount,1);assert.equal(p.inventory.getItem(1).amount,1);assert(p.inventory.getItem(2).isStackableWith(original));assert.equal(p.inventory.getItem(2).amount,original.amount);
 assert.equal(JSON.parse(p.getDynamicProperty('living_villages:bath_receipt')).state,'completed');assert.equal(f.service.sessions.size,0);
 f.step(20);assert.equal(p.health.currentValue,14);assert.throws(()=>f.service.request(p,f.staff.id),/cooldown/);
 p.inventory.setItem(0,new ItemStack('minecraft:water_bucket'));f.r.absoluteTime+=BATH.cooldown;f.service.request(p,f.staff.id);p.health.currentValue=19;f.step(BATH.duration);assert.equal(p.health.currentValue,20);
});
test('Bathhouse: concurrent guest, attendant, physical bath and changing place are reserved',()=>{
 const f=fixture(),a=f.patient('a'),b=f.patient('b');f.service.request(a,f.staff.id);assert.throws(()=>f.service.request(a,f.staff.id),/reserved/);assert.throws(()=>f.service.request(b,f.staff.id),/reserved/);
 assert.equal(b.inventory.getItem(0).typeId,'minecraft:water_bucket');f.service.stop(a.id);f.service.request(b,f.staff.id);f.step(BATH.duration);assert.equal(b.health.currentValue,14);assert.equal(a.health.currentValue,10);
});
test('Bathhouse: physical bath and changing reservations also reject a different guest with different staff',()=>{
 const f=fixture(),a=f.patient('a'),b=f.patient('b');
 const other=f.r.dimension.spawnEntity('living_villages:resident',{...f.staff.location});other.getComponent=f.staff.getComponent;
 f.v.residents.push({...f.v.residents[0],id:other.id});
 // Duplicate physical station claims can arise from old overlapping snapshots;
 // logical resident identities must not permit a second physical allocation.
 f.service.context(b,other.id);f.service.request(a,f.staff.id);assert.throws(()=>f.service.request(b,other.id),/reserved/);
 const another=[{x:1,z:0},{x:-1,z:0},{x:0,z:1},{x:0,z:-1}].map(d=>({...f.changing,x:f.changing.x+d.x,y:f.changing.y-1,z:f.changing.z+d.z})).find(p=>(p.x!==f.station.x||p.z!==f.station.z)&&(p.x!==f.bath.x||p.z!==f.bath.z));
 f.r.dimension.getBlock(another).setPermutation(permutation('minecraft:water',{liquid_depth:0}));b.location={...another,x:another.x+.5,z:another.z+.5};f.service.context(b,other.id);
 assert.throws(()=>f.service.request(b,other.id),/reserved/);assert.equal(b.inventory.getItem(0).typeId,'minecraft:water_bucket');
});
test('Bathhouse: every unsafe or interrupted session stops before debit with native unused supplies intact',()=>{
 for(const change of [
  f=>f.r.dimension.getBlock(f.bath).setType('minecraft:lava'),
  f=>f.r.dimension.getBlock(f.station).setPermutation(permutation(f.r.dimension.getBlock(f.station).typeId,{cauldron_liquid:'lava'})),
  f=>f.r.dimension.getBlock({...f.bath,x:f.bath.x+1}).setType('minecraft:magma'),
  f=>f.r.dimension.getBlock(f.bath).setPermutation(permutation('minecraft:water',{liquid_depth:2})),
  f=>f.r.dimension.getBlock({...f.bath,y:f.bath.y+1}).setType('minecraft:stone'),
  f=>f.r.dimension.getBlock({...f.bath,y:f.bath.y-1}).setType('minecraft:air'),
  f=>f.r.dimension.getBlock(f.changing).setType('minecraft:stone'),
  f=>f.r.dimension.getBlock({...f.changing,y:f.changing.y-1}).setType('minecraft:air'),
  f=>f.r.dimension.getBlock(f.station).setType('minecraft:air'),
  f=>f.r.unloaded=new Set([`${f.bath.x},${f.bath.y},${f.bath.z}`]),
  f=>f.r.unloadedEntities=new Set([f.staff.id]),
  f=>f.staff.getComponent=()=>({currentValue:0}),
  f=>f.staff.location={x:500,y:60,z:500},
  f=>f.p.location.x+=1,
  f=>f.v.faction='pillager',
  f=>f.v.workersPaused=true,
  f=>f.v.residents[0].home=null,
  f=>f.p.health.currentValue=0,
  f=>f.r.absoluteTime=world.getAbsoluteTime()+1000
 ]){
  const f=fixture();f.p=f.patient();f.service.request(f.p,f.staff.id);f.step(50);change(f);const before=f.p.health.currentValue;f.step(BATH.duration);
  assert.equal(f.service.sessions.size,0);assert.equal(f.p.health.currentValue,before);assert.equal(f.p.inventory.getItem(0).typeId,'minecraft:water_bucket');assert.equal(f.p.inventory.getItem(1).amount,1);assert.equal(f.p.getDynamicProperty('living_villages:bath_until'),undefined);
 }
});
test('Bathhouse: missing, moved and personal supplies never create phantom goods or charge substitute items',()=>{
 for(const kind of ['water','towel','named']){const f=fixture(),p=f.patient();if(kind==='water')p.inventory.setItem(0,undefined);if(kind==='towel')p.inventory.setItem(1,undefined);if(kind==='named')p.inventory.setItem(0,new ItemStack('minecraft:water_bucket'));if(kind==='named'){const water=p.inventory.getItem(0);water.nameTag='Reserved';p.inventory.setItem(0,water);}assert.throws(()=>f.service.request(p,f.staff.id),/request/);assert.equal(p.health.currentValue,10);}
 const f=fixture(),p=f.patient();f.service.request(p,f.staff.id);p.inventory.setItem(0,new ItemStack('minecraft:diamond'));f.step(BATH.duration);assert.equal(p.health.currentValue,10);assert.equal(p.inventory.getItem(0).typeId,'minecraft:diamond');
});
test('Bathhouse: restart forgets active reservations; completion fence forbids interrupted commit replay',()=>{
 const f=fixture(),p=f.patient();f.service.request(p,f.staff.id);f.step(99);const restarted=f.create();f.r.absoluteTime+=500;restarted.tick();assert.equal(p.health.currentValue,10);assert.equal(p.inventory.getItem(0).typeId,'minecraft:water_bucket');
 // Simulate process restart by abandoning the old instance, then request anew.
 restarted.request(p,f.staff.id);f.r.nativeHook=({name,after})=>{if(name==='setItem'&&after)throw Error('Process stopped after native water debit');};
 for(let n=0;n<BATH.duration;n++){f.r.absoluteTime++;restarted.tick();}
 assert.equal(p.health.currentValue,10);assert.equal(p.inventory.getItem(0).typeId,'minecraft:bucket');assert.equal(p.inventory.getItem(1).amount,1);assert.equal(restarted.sessions.size,0);
 const again=f.create();assert.throws(()=>again.request(p,f.staff.id),/cooldown/);again.tick();assert.equal(p.health.currentValue,10);
});
test('Bathhouse: failed completion fence/native writes and refused health writes never replay benefit',()=>{
 for(const boundary of ['fence','before-water','health']){
  const f=fixture(),p=f.patient();f.service.request(p,f.staff.id);
  if(boundary==='fence')p.setDynamicProperty=()=>{throw Error('Fence unavailable');};
  if(boundary==='before-water')f.r.nativeHook=({after})=>{if(!after)throw Error('Native write refused');};
  if(boundary==='health')p.health.setCurrentValue=()=>false;
  f.step(BATH.duration+1);assert.equal(p.health.currentValue,10);assert.equal(f.service.sessions.size,0);assert.equal(p.inventory.getItem(0).typeId,boundary==='health'?'minecraft:bucket':'minecraft:water_bucket');assert.equal(p.inventory.getItem(1).amount,1);
 }
});
test('Bathhouse: death and leave hooks release guest/attendant reservations without consumption',()=>{
 const f=fixture(),p=f.patient();f.service.request(p,f.staff.id);f.service.stop(f.staff.id);f.step(BATH.duration);assert.equal(p.health.currentValue,10);assert.equal(p.inventory.getItem(0).typeId,'minecraft:water_bucket');
});
test('Bathhouse: open request form revalidates changed native site and normal trades remain available',async()=>{
 const f=fixture(),p=f.patient();f.r.formResponses.push({canceled:false,selection:0});assert(f.service.entityInteraction({player:p,target:f.staff}));f.r.dimension.getBlock(f.bath).setType('minecraft:lava');await f.r.flush();assert.equal(f.service.sessions.size,0);assert.equal(p.health.currentValue,10);p.isSneaking=false;assert.equal(f.service.entityInteraction({player:p,target:f.staff}),false);
});
test('Bathhouse: real supply observation requires a currently supplied safe session and keeps Tailor service separate',()=>{
 const f=fixture(),p=f.patient(),report=()=>settlementSupply(observeBedrockSupply(f.v,{world,read:p=>f.r.dimension.getBlock(p),ItemStack,bathhouse:f.service}));
 const node=SUPPLY_GRAPH.nodes.find(n=>n.id==='service:bath_recovery');assert.equal(node.planned,false);assert(!SUPPLY_GRAPH.nodes.some(n=>n.id==='service:planned:profession:bath_attendant'));
 const tailor=SUPPLY_GRAPH.nodes.find(n=>n.id==='service:tailor_commission');assert(tailor);assert.equal(tailor.planned,false);assert.equal(tailor.owner,'role:tailor');assert.notEqual(tailor.id,node.id);
 assert(!SUPPLY_GRAPH.nodes.some(n=>n.id==='service:planned:profession:tailor'));
 assert.equal(report().states[node.id].operational,0);f.service.request(p,f.staff.id);assert.equal(report().states[node.id].operational,1);
 f.r.dimension.getBlock(f.bath).setType('minecraft:lava');assert.equal(report().states[node.id].operational,0);
 assert.match(BUILDING_NOTES.bathhouse.rule,/two hearts/);
});
test('Bathhouse: production building and attendant guide profiles show one real hosted recovery, retaining future expansion limits',()=>{
 const before=JSON.stringify(SUPPLY_GRAPH),service=supplyNode('service:bath_recovery'),building=supplyNode('building:bathhouse'),role=supplyNode('role:bath_attendant');
 assert.equal(service.owner,role.id);assert.deepEqual(service.staff,[role.id]);assert.equal(service.building,'bathhouse');assert.equal(service.planned,false);
 assert.equal(SUPPLY_GRAPH.nodes.filter(n=>n.id===service.id).length,1);
 assert.equal(SUPPLY_GRAPH.nodes.filter(n=>n.kind==='service'&&n.owner===building.id).length,0,'Building hosts the canonical service without an ownership clone');
 assert.deepEqual(building.services,[service.id]);assert(role.services.includes(service.id));
 assert(SUPPLY_GRAPH.edges.some(e=>e.from===building.id&&e.to===service.id&&e.kind==='hosts'&&e.status==='implemented'));
 assert(SUPPLY_GRAPH.edges.some(e=>e.from===role.id&&e.to===service.id&&e.kind==='staff'&&e.status==='implemented'));
 assert(SUPPLY_GRAPH.edges.some(e=>e.from===building.id&&e.to===role.id&&e.kind==='layout-dependent workplace'));
 assert(!supplyNode('service:planned:building:bathhouse'));assert(!supplyNode('service:planned:profession:bath_attendant'));
 assert(SUPPLY_PLANS.some(p=>p.key==='building:bathhouse'&&p.issue===135),'Broader building issue remains tracked');
 for(const html of [supplyProfile('building','bathhouse',{}),supplyProfile('role','bath_attendant',{}),supplyProfile('profession','bath_attendant',{})]){
  assert(html.includes('data-supply-service="service:bath_recovery"'));assert(html.includes('data-supply-status="implemented"'));assert(html.includes('Requested attended recovery'));
  for(const text of ['10 seconds','water bucket','reusable towel','free basic clinic care remains available','Broader Bathhouse site expansion (#135) remains planned and unverified'])assert(html.includes(text),text);
  assert(!html.includes('data-supply-service="service:planned:building:bathhouse"'));
 }
 assert.match(BUILDING_NOTES.bathhouse.rule,/#135.*remains planned/);assert.match(BUILDING_NOTES.bathhouse.rule,/automatic water refilling and separate laundry processing are not provided/);
 assert.equal(supplyNode('service:miller_flour').planned,false,'Miller has its implemented native flour service');
 assert.equal(supplyNode('service:tailor_commission').planned,false,'Tailor now has its separately implemented supplied service');
 assert.equal(supplyNode('service:tailor_commission').owner,'role:tailor');
 assert(!supplyNode('service:planned:profession:tailor'));
 assert.equal(supplyNode('service:planned:profession:healer').planned,true,'Healer expansion remains planned');
 assert.equal(JSON.stringify(SUPPLY_GRAPH),before,'Guide rendering does not mutate graph ownership or planned services');
});
test('Bathhouse: actual guide mapper rejects missing and ambiguous physical service host authority',()=>{
 const source=fs.readFileSync(new URL('../guidebook/supply.mjs',import.meta.url),'utf8');
 const body=source.slice(source.indexOf('export function supplyProfile('),source.indexOf('export function supplyPages(')).replace('export function','function');
 for(const mutate of [
  g=>g.nodes.find(n=>n.id==='building:bathhouse').services=[],
  g=>g.edges=g.edges.filter(e=>!(e.from==='building:bathhouse'&&e.to==='service:bath_recovery'&&e.kind==='hosts')),
  g=>g.edges.find(e=>e.from==='building:bathhouse'&&e.to==='service:bath_recovery'&&e.kind==='hosts').status='planned',
  g=>g.nodes.find(n=>n.id==='service:bath_recovery').staff=[],
  g=>g.nodes.find(n=>n.id==='service:bath_recovery').building='doctor',
  g=>g.nodes.find(n=>n.id==='service:bath_recovery').owner='role:miller',
  g=>{g.nodes.push({...g.nodes.find(n=>n.id==='service:bath_recovery'),id:'service:duplicate_bath'});g.nodes.find(n=>n.id==='building:bathhouse').services.push('service:duplicate_bath');g.edges.push({from:'building:bathhouse',to:'service:duplicate_bath',kind:'hosts',status:'implemented'});}
 ]){
  const graph=structuredClone(SUPPLY_GRAPH);mutate(graph);
  const render=vm.runInNewContext(body+'\nsupplyProfile',{SUPPLY_GRAPH:graph,SUPPLY_GROUPS:graph.groups,supplyNode:id=>graph.nodes.find(n=>n.id===id),supplyNeighbours,supplyAnchor});
  assert.throws(()=>render('building','bathhouse',{}),/Expected exactly one owned economic service or explicit building-host reference/);
 }
});

test('Bathhouse: level changing cells are refused and raised native support retains a dry exit',()=>{
 const f=fixture(),p=f.patient(),read=at=>f.r.dimension.getBlock(at);
 assert.equal(f.changing.y,f.bath.y+1);assert.equal(read(f.changing).typeId,'minecraft:air');
 assert.equal(read({...f.changing,y:f.changing.y-1}).typeId,'minecraft:stone');
 safeBath(read,f.bath,f.changing);
 const flat={...f.changing,y:f.bath.y};read(flat).setType('minecraft:air');
 assert.throws(()=>safeBath(read,f.bath,flat),/one block above/);
 assert.equal(p.inventory.getItem(0).typeId,'minecraft:water_bucket');assert.equal(p.health.currentValue,10);
});
