import test from 'node:test';
import assert from 'node:assert/strict';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {createHouseholdPantries,PANTRY_FOOD,pantryHome,pantryTarget} from '../packs/living_villages_bp/scripts/household-pantry.js';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {createWorkforceUI} from '../packs/living_villages_bp/scripts/workforce-ui.js';
import {ActionFormData,ModalFormData} from './fixtures.mjs';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {designMetadata} from '../packs/living_villages_bp/scripts/design-metadata.js';
const bread='minecraft:bread';
function fixture(){
 const f=workerFixture(),home={id:'cottage',variant:'parlor',origin:{x:20,y:64,z:20}},other={id:'cottage',variant:'gable',origin:{x:40,y:64,z:20}},building={id:'granary',variant:'raised_granary',origin:{x:0,y:64,z:0}};
 f.v.completed=[home,other,building];
 for(const h of [home,other]){const bed=designMetadata(h.id,h.variant).beds[0];for(const dz of [0,1])f.read({x:h.origin.x+bed.x,y:h.origin.y+bed.y,z:h.origin.z+bed.z+dz}).setType('minecraft:bed');}
 const station=workplacesFor(building).find(s=>s.role==='storekeeper'),at={x:station.station.x,y:64+station.station.y,z:station.station.z};f.read(at).setType(station.stationType);
 const staff={id:f.actor.id,kind:'custom',manualRole:true,role:'storekeeper',home:{building:'cottage:parlor',bed:0},work:{building:'granary:raised_granary',slot:station.slot}},second={id:'household-2',kind:'custom',role:'citizen',home:{building:'cottage:gable',bed:0},work:null};f.v.residents=[staff,second];
 const source={x:2,y:64,z:2},destination={x:23,y:64,z:19},destination2={x:43,y:64,z:19},a=f.chest(source,[['bread',8]]),b=f.chest(destination),c=f.chest(destination2),settings={enabled:true,automatic:false,public:[source],stockRules:[]};
 // The fixture's existing staff pack lacks moveItem; implement a native-move mock
 // without rebuilding type/count. This verifies orchestration, not native API semantics.
 f.actor.inventory.moveItem=(slot,out,to)=>{if(to.getItem(out))throw Error('occupied');const i=f.actor.inventory.getItem(slot);to.setItem(out,i);f.actor.inventory.setItem(slot,undefined);};
 const statuses=new Map();let walking=false;
 const make=()=>{const p=createHouseholdPantries({...f.api,config:()=>settings,publicStores:()=>settings.public,getJob:()=>undefined,statuses,go:(_j,_a,at)=>{walking=true;return false;},getVillages:()=>[f.v]});p.init();return p;};
 let p=make();const first=p.assign(f.v,staff,destination,'player-approval'),two=p.assign(f.v,second,destination2,'player-approval');p.target(first.id,bread,8);p.target(two.id,bread,8);
 const row=id=>p.records.get(id),moveTo=at=>{f.actor.location={x:at.x+1.5,y:at.y,z:at.z+.5};},step=()=>p.step(f.v,staff,f.actor,f.job,100);
 const reload=()=>{p=make();for(const row of p.records.values())if(!row.broken)p.confirm(row.id,row.at,'explicit-player-reapproval');return p;};
 return {...f,staff,second,source,destination,destination2,a,b,c,settings,first,two,statuses,make,row,step,moveTo,reload,get p(){return p;},get walking(){return walking;}};
}
test('Pantry targets are bounded actual food; assignment needs explicit housed approval, separate compatible container and stable home',()=>{
 const f=fixture();assert.equal(pantryHome(f.v,f.staff),'cottage:parlor@20,64,20');assert.throws(()=>f.p.assign(f.v,f.staff,{x:24,y:64,z:19},''),/approval|assignment/);
 for(const n of [-1,.5,3457,NaN])assert.throws(()=>pantryTarget(bread,n));for(const id of ['minecraft:wheat_seeds','minecraft:iron_sword','minecraft:bread_fake'])assert.throws(()=>pantryTarget(id,8));assert(PANTRY_FOOD.includes(bread));assert.throws(()=>f.p.assign(f.v,f.staff,f.source,'player'),/communal/);
});
test('Two households share one real source: reservations survive reload, walking precedes pickup and native pack precedes delivery',()=>{
 const f=fixture();f.moveTo({x:0,y:64,z:0});f.step();assert(f.walking);assert.equal(f.a.getItem(0).amount,8);assert.equal(f.row(f.first.id).flight.phase,'reserved');assert.equal(f.row(f.two.id).flight,null);assert.equal(f.p.stock(f.v)[0].orders[0].reserved,8);
 f.reload();f.moveTo(f.source);f.step();assert.equal(f.a.getItem(0),undefined);assert.equal(f.actor.inventory.getItem(0).amount,8);assert.equal(f.b.getItem(0),undefined);
 f.moveTo(f.destination);f.step();assert.equal(f.b.getItem(0).amount,8);assert.equal(f.actor.inventory.getItem(0),undefined);f.reload();for(let n=0;n<4;n++)f.step();assert.equal(f.b.getItem(0).amount,8);assert.equal(f.c.getItem(0),undefined);assert.match(f.row(f.two.id).reason,/Shortage/);
});
test('Lowered targets and rehousing return paid cargo; indivisible surplus retains approved stock',()=>{
 const f=fixture();f.moveTo(f.source);f.step();assert.equal(f.actor.inventory.getItem(0).amount,8);f.p.target(f.first.id,bread,0);f.moveTo(f.source);f.step();assert.equal(f.a.getItem(0).amount,8);assert.equal(f.b.getItem(0),undefined);
 f.p.target(f.first.id,bread,8);f.step();f.staff.home={building:'cottage:gable',bed:0};f.moveTo(f.source);f.step();assert.equal(f.row(f.first.id).retired,true);assert.deepEqual(f.row(f.first.id).targets,[]);assert.equal(f.a.getItem(0).amount,8);
 const g=fixture();g.moveTo(g.source);g.step();g.moveTo(g.destination);g.step();g.p.target(g.first.id,bread,3);g.moveTo(g.destination);g.step();g.moveTo(g.source);g.step();assert.equal(g.a.getItem(0),undefined);assert.equal(g.b.getItem(0).amount,8);assert.equal(g.row(g.first.id).flight,null);assert.match(g.row(g.first.id).reason,/Surplus retained/);
});
test('Full/unloaded/blocked pantry pauses with real carried food; destroyed pantry returns it without claiming replacement',()=>{
 const f=fixture();f.moveTo(f.source);f.step();for(let n=0;n<27;n++)f.b.setItem(n,new SupplyItem('minecraft:stone',64));f.moveTo(f.destination);f.step();assert.equal(f.actor.inventory.getItem(0).amount,8);assert.match(f.row(f.first.id).reason,/full/i);
 f.r.unloaded=new Set([`${f.destination.x},64,${f.destination.z}`]);f.step();assert.match(f.row(f.first.id).reason,/unloaded/);assert.equal(f.actor.inventory.getItem(0).amount,8);f.r.unloaded.clear();f.b.setItem(0,undefined);
 for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]])f.read({x:f.destination.x+x,y:64,z:f.destination.z+z}).setType('minecraft:stone');f.step();assert.match(f.row(f.first.id).reason,/Blocked/);assert.equal(f.actor.inventory.getItem(0).amount,8);
 f.p.invalidate(f.destination);f.read(f.destination).setType('minecraft:air');f.moveTo(f.source);f.step();assert.equal(f.a.getItem(0).amount,8);assert.equal(f.row(f.first.id).flight,null);assert.equal(f.row(f.first.id).targets.length,0);
});
test('Source/player edits clear unpaid reservations, public reserve is respected and target capacity never overfills',()=>{
 const f=fixture();f.moveTo({x:0,y:64,z:0});f.step();f.a.setItem(0,new SupplyItem(bread,9));f.moveTo(f.source);f.step();assert.equal(f.row(f.first.id).flight,null);assert.equal(f.a.getItem(0).amount,9);
 f.settings.stockRules=[{store:'2,64,2',category:'food',targets:[{item:bread,min:4,max:8}]}];f.step();assert.match(f.row(f.first.id).reason,/Shortage/);assert.equal(f.a.getItem(0).amount,9);
});
test('Pickup throw/reload adopts only actual carried food and never debits the original slot twice',()=>{
 const f=fixture(),move=f.a.moveItem.bind(f.a);let calls=0;f.a.moveItem=(...args)=>{calls++;move(...args);throw Error('after native debit');};f.moveTo(f.source);f.step();assert.equal(f.row(f.first.id).flight.phase,'pickup');assert.equal(f.actor.inventory.getItem(0).amount,8);f.reload();f.moveTo(f.destination);f.step();assert.equal(calls,1);assert.equal(f.b.getItem(0).amount,8);assert.equal(f.actor.inventory.getItem(0),undefined);f.reload();f.step();assert.equal(calls,1);
});
test('Delivery throw/reload, multiple recoveries, player collection and staff loss never refund or duplicate food',()=>{
 const f=fixture();f.moveTo(f.source);f.step();const move=f.actor.inventory.moveItem;f.actor.inventory.moveItem=(...args)=>{move(...args);throw Error('after real admission');};f.moveTo(f.destination);f.step();assert.equal(f.row(f.first.id).flight.phase,'delivery');f.reload();for(let n=0;n<3;n++)f.step();assert.equal(f.b.getItem(0).amount,8);assert.equal(f.a.getItem(0),undefined);
 const g=fixture();g.moveTo(g.source);g.step();g.actor.inventory.setItem(0,undefined);g.reload();g.moveTo(g.destination);g.step();assert.equal(g.b.getItem(0),undefined);assert.equal(g.row(g.first.id).flight,null);assert.equal(g.a.getItem(0),undefined);
 const h=fixture();h.moveTo(h.source);h.step();h.actor.isValid=false;h.reload();assert.equal(h.row(h.first.id).flight.phase,'carried');assert.equal(h.a.getItem(0),undefined);assert.equal(h.b.getItem(0),undefined);
});
test('Edited carried slot is preserved through reload and requires explicit inspection, never reconstructing opaque items',()=>{
 const f=fixture();f.moveTo(f.source);f.step();const edited=new SupplyItem('minecraft:carrot',5);edited.nameTag='Keepsake';edited.lore=['Player edit'];f.actor.inventory.setItem(0,edited);f.reload();f.step();assert.equal(f.row(f.first.id).flight.phase,'uncertain');assert.throws(()=>f.p.inspect(f.first.id),/Remove edited/);assert.equal(f.actor.inventory.getItem(0).nameTag,'Keepsake');f.actor.inventory.setItem(0,undefined);f.p.inspect(f.first.id);assert.equal(f.row(f.first.id).flight,null);assert.equal(f.a.getItem(0),undefined);
});
test('Real workforce tick and Mayor pantry form expose and apply food targets without synthesizing food',async()=>{
 const f=fixture();for(const p of f.p.records.values())f.r.props.delete('living_villages:pantry_'+p.id);
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[f.source]});
 const pantry=w.pantries.assign(f.v,f.staff,f.destination,'player');w.pantries.target(pantry.id,bread,8);f.moveTo(f.source);w.tick();assert.equal(f.a.getItem(0),undefined);assert.equal(f.actor.inventory.getItem(0).amount,8);f.moveTo(f.destination);w.tick();assert.equal(f.b.getItem(0).amount,8);
 const ui=createWorkforceUI({world:f.api.world,system:f.api.system,ActionFormData,ModalFormData,workforce:w,getVillages:()=>[f.v]});const player=f.r.player('mayor');
 f.r.formResponses.push({canceled:false,selection:11},{canceled:false,selection:1},{canceled:false,selection:0},{canceled:false,selection:PANTRY_FOOD.indexOf(bread)},{canceled:false,formValues:['4']});await ui.menu(player,f.v);assert.equal(w.pantries.records.get(pantry.id).targets[0].count,4);assert.equal(f.b.getItem(0).amount,8);assert.equal(f.r.formResponses.length,0);
});

test('Bedrock reload never silently adopts a replacement player chest at an old pantry coordinate',()=>{
 const f=fixture();const saved=f.make();assert.equal(saved.confirmed(f.first.id),false);f.moveTo(f.source);saved.step(f.v,f.staff,f.actor,f.job,100);assert.equal(f.a.getItem(0).amount,8);assert.match(saved.records.get(f.first.id).reason,/reapproval/);assert.throws(()=>saved.confirm(f.first.id,f.destination2,'player'),/exact location/);saved.confirm(f.first.id,f.destination,'player');saved.step(f.v,f.staff,f.actor,f.job,100);assert.equal(f.a.getItem(0),undefined);assert.equal(f.actor.inventory.getItem(0).amount,8);
});

test('Bedrock unknown/unloaded staff retain custody; confirmed native death clears obsolete reservations without refunding food',()=>{
 const f=fixture();f.moveTo({x:0,y:64,z:0});f.step();assert.equal(f.row(f.first.id).flight.phase,'reserved');f.actor.isValid=false;f.reload();assert.equal(f.row(f.first.id).flight.phase,'reserved');
 f.p.staffDied(f.actor.id);assert.equal(f.row(f.first.id).flight,null);assert.equal(f.a.getItem(0).amount,8);assert.equal(f.b.getItem(0),undefined);
 const g=fixture();g.moveTo(g.source);g.step();const actualDrop=g.actor.inventory.getItem(0);g.actor.inventory.setItem(0,undefined);g.actor.isValid=false;g.p.staffDied(g.actor.id);assert.match(g.row(g.first.id).reason,/death confirmed/);g.reload();assert.equal(g.row(g.first.id).flight,null);assert.equal(g.a.getItem(0),undefined);assert.equal(g.b.getItem(0),undefined);assert.equal(actualDrop.amount,8);
});

test('Bedrock permanent-removal uncertainty can release only a retired explicitly inspected intent, never native food',()=>{
 const f=fixture();f.moveTo(f.source);f.step();f.actor.isValid=false;f.reload();assert.throws(()=>f.p.inspect(f.first.id,'player'),/not proven dead/);assert.equal(f.actor.inventory.getItem(0).amount,8);f.p.retire(f.first.id);assert.throws(()=>f.p.inspect(f.first.id),/not proven dead/);f.p.inspect(f.first.id,'player');assert.equal(f.row(f.first.id).flight,null);assert.equal(f.actor.inventory.getItem(0).amount,8);assert.equal(f.a.getItem(0),undefined);assert.equal(f.b.getItem(0),undefined);f.reload();assert.equal(f.row(f.first.id).flight,null);
});

function surplusFixture(reverse=false){
 const f=fixture();f.a.setItem(0,undefined);f.p.target(f.two.id,bread,0);f.p.target(f.first.id,bread,64);
 const small=new SupplyItem(bread,6);small.nameTag='Original six';small.lore=['Do not reconstruct'];small.damage=7;
 f.b.setItem(reverse?1:0,new SupplyItem(bread,64));f.b.setItem(reverse?0:1,small);return f;
}
test('Surplus chooses the existing six-stack in either slot order, preserves metadata and supports another household once physically returned',()=>{
 for(const reverse of [false,true]){
  const f=surplusFixture(reverse);f.moveTo(f.destination);f.step();assert.equal(f.actor.inventory.getItem(0).amount,6);assert.equal(f.b.getItem(reverse?1:0).amount,64);assert.equal(f.b.getItem(reverse?0:1),undefined);
  assert.equal(f.actor.inventory.getItem(0).nameTag,'Original six');assert.deepEqual(f.actor.inventory.getItem(0).lore,['Do not reconstruct']);assert.equal(f.actor.inventory.getItem(0).damage,7);
  f.moveTo(f.source);f.step();assert.equal(f.a.getItem(0).amount,6);assert.equal(f.row(f.first.id).flight,null);f.reload();
  f.p.target(f.two.id,bread,6);f.step();assert.equal(f.actor.inventory.getItem(0).amount,6);assert.equal(f.a.getItem(0),undefined);assert.equal(f.b.getItem(reverse?1:0).amount,64);
  f.moveTo(f.destination2);f.step();f.reload();for(let n=0;n<3;n++)f.step();assert.equal(f.c.getItem(0).amount,6);assert.equal(f.c.getItem(0).nameTag,'Original six');assert.deepEqual(f.c.getItem(0).lore,['Do not reconstruct']);assert.equal(f.b.getItem(reverse?1:0).amount,64);assert.equal(f.actor.inventory.getItem(0),undefined);assert.equal(f.a.getItem(0),undefined);
 }
});
test('No whole stack fits excess: pantry never falls below target, then retired zero drains originals without duplication',()=>{
 const f=surplusFixture();f.p.target(f.first.id,bread,68);f.moveTo(f.destination);f.step();assert.equal(f.row(f.first.id).flight,null);assert.match(f.row(f.first.id).reason,/Surplus retained/);assert.equal(f.b.getItem(0).amount,64);assert.equal(f.b.getItem(1).amount,6);assert.equal(f.a.getItem(0),undefined);
 f.p.retire(f.first.id);f.step();f.moveTo(f.source);f.step();f.moveTo(f.destination);f.step();f.moveTo(f.source);f.step();f.reload();for(let n=0;n<3;n++)f.step();assert.equal(f.b.getItem(0),undefined);assert.equal(f.b.getItem(1),undefined);assert.equal(f.a.getItem(0).amount+f.a.getItem(1).amount,70);assert.equal(f.actor.inventory.getItem(0),undefined);assert.equal(f.row(f.first.id).flight,null);
});
test('Surplus reservation rechecks raised target and player changes to other source stacks before pickup',()=>{
 for(const edit of ['target','stock']){
  const f=surplusFixture();f.moveTo({x:0,y:64,z:0});f.step();assert.equal(f.row(f.first.id).flight.slot,1);assert.equal(f.row(f.first.id).flight.count,6);assert(f.p.reserved(f.destination,1));
  if(edit==='target')f.p.target(f.first.id,bread,70);else f.b.setItem(0,new SupplyItem(bread,60));
  f.moveTo(f.destination);f.step();assert.equal(f.row(f.first.id).flight,null);assert.equal(f.p.reserved(f.destination,1),false);assert.equal(f.b.getItem(1).amount,6);assert.equal(f.b.getItem(0).amount,edit==='target'?64:60);assert.equal(f.actor.inventory.getItem(0),undefined);assert.equal(f.a.getItem(0),undefined);assert.match(f.row(f.first.id).reason,/Target\/stock changed/);
 }
});
test('New target increases obey combined native slot budget, while legacy oversized saves and pending food can be reduced unchanged',()=>{
 const f=fixture();f.p.target(f.first.id,bread,1728);assert.throws(()=>f.p.target(f.first.id,'minecraft:apple',1),/28 native stack slots/);assert.deepEqual(f.row(f.first.id).targets,[{item:bread,count:1728}]);f.p.target(f.first.id,bread,1664);f.p.target(f.first.id,'minecraft:apple',64);assert.throws(()=>f.p.target(f.first.id,'minecraft:apple',65),/28 native stack slots/);
 const g=fixture();g.moveTo(g.source);g.step();const flight={...g.row(g.first.id).flight};const legacy={...g.row(g.first.id),targets:[{item:bread,count:3456},{item:'minecraft:apple',count:3456}]};g.api.world.setDynamicProperty('living_villages:pantry_'+g.first.id,JSON.stringify(legacy));g.reload();assert.equal(g.row(g.first.id).targets[0].count,3456);assert.deepEqual(g.row(g.first.id).flight,flight);g.p.target(g.first.id,bread,3000);assert.throws(()=>g.p.target(g.first.id,bread,3100),/native stack slots/);g.p.target(g.first.id,'minecraft:apple',0);g.p.target(g.first.id,bread,1728);assert.equal(g.row(g.first.id).id,g.first.id);assert.deepEqual(g.row(g.first.id).flight,flight);assert.equal(g.actor.inventory.getItem(0).amount,8);assert.equal(g.a.getItem(0),undefined);
});
