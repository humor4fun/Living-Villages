import {createWorkforceUI} from '../packs/living_villages_bp/scripts/workforce-ui.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {observeStock,nextStockMove,validateStockRules,nativeCapacity,stockCategory} from '../packs/living_villages_bp/scripts/storekeeper.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {designMetadata} from '../packs/living_villages_bp/scripts/design-metadata.js';
import {workerKey} from '../packs/living_villages_bp/scripts/worker-catalog.js';
import {SUPPLY_GRAPH} from '../packs/living_villages_bp/scripts/supply-graph.js';

function fixture(){
 const f=workerFixture(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0};
 const a=f.chest(source,[['wheat',8]]),b=f.chest(destination,[['wheat',40]]);
 const rules=[{store:workerKey(destination),category:'food',targets:[{item:'minecraft:wheat',min:48,max:64}]}];
 const report=()=>observeStock([source,destination],f.stores,rules).map(s=>({...s,public:workerKey(s.at)===workerKey(destination)}));
 const order={staff:f.actor.id,source,destination,slot:0,service:'storekeeper_sort'};
 return {...f,source,destination,a,b,rules,report,order,native:createNativeServiceAdapter({stores:f.stores,read:f.read,entity:()=>f.actor})};
}
test('Storekeeper observes real slots, separates targets from shop credits and replans player/hopper edits',()=>{
 const f=fixture();f.v.stock=99999;let report=f.report();assert.equal(report[1].orders[0].shortage,8);assert.equal(nextStockMove(report,f.stores.aliases).slot,0);
 f.a.setItem(0,new SupplyItem('minecraft:wheat',25));assert.equal(nextStockMove(f.report(),f.stores.aliases),null);
 f.a.setItem(0,new SupplyItem('minecraft:wheat',8));f.b.setItem(0,new SupplyItem('minecraft:wheat',64));assert.equal(nextStockMove(f.report(),f.stores.aliases),null);assert.equal(f.report()[1].orders[0].shortage,0);
 f.b.setItem(0,new SupplyItem('minecraft:wheat',12));assert.equal(f.report()[1].orders[0].shortage,36);
});
test('Native transferItem merges before empty slots; full or changed output never starts a transfer',()=>{
 const f=fixture();let calls=0;const transfer=f.a.transferItem.bind(f.a);f.a.transferItem=(...args)=>{calls++;return transfer(...args);};
 const plan=f.native.prepare(f.order);f.b.setItem(0,new SupplyItem('minecraft:wheat',64));for(let n=1;n<27;n++)f.b.setItem(n,new SupplyItem('minecraft:stone',64));
 assert.throws(()=>plan.commit(),/changed/);assert.equal(calls,0);assert.equal(f.a.getItem(0).amount,8);
 f.b.setItem(0,new SupplyItem('minecraft:wheat',40));f.native.prepare(f.order).commit();assert.equal(calls,1);assert.equal(f.a.getItem(0),undefined);assert.equal(f.b.getItem(0).amount,48);assert.equal(f.b.getItem(1).typeId,'minecraft:stone');
});
test('Metadata-incompatible native stacks are never counted as merge capacity',()=>{
 const f=fixture();for(let n=0;n<27;n++)f.b.setItem(n,new SupplyItem('minecraft:wheat',64));
 for(const property of ['nameTag','damage','lore']){
  const item=new SupplyItem('minecraft:wheat',40);if(property==='nameTag')item.nameTag='Private seed';if(property==='damage')item.damage=3;if(property==='lore')item.lore=['Owner'];f.b.setItem(0,item);
  assert.equal(nativeCapacity(f.b,f.a.getItem(0)),0);assert.throws(()=>f.native.prepare(f.order),/Full output/);assert.equal(f.a.getItem(0).amount,8);
 }
});
test('Explicit links only, double chest alias counts once, source reserve and category routing prevent oscillation',()=>{
 const f=fixture();f.chest({x:7,y:64,z:0},[['wheat',64]]);assert.equal(f.report().length,2);
 const duplicate=observeStock([f.source,f.source],f.stores);assert.equal(duplicate.length,1);assert.equal(duplicate[0].counts['minecraft:wheat'],8);
 f.rules.push({store:workerKey(f.source),category:'all',targets:[{item:'minecraft:wheat',min:4,max:8}]});assert.equal(nextStockMove(f.report(),f.stores.aliases),null);
 assert.equal(stockCategory('minecraft:iron_pickaxe'),'equipment');assert.throws(()=>validateStockRules([{store:'x',category:'all',targets:[{item:'minecraft:wheat',min:2,max:1}]}]),/Invalid stock/);
});
function runtimeFixture(){
 const f=workerFixture(),home={id:'cottage',variant:'parlor',origin:{x:20,y:64,z:20}},building={id:'granary',variant:'raised_granary',origin:{x:0,y:64,z:0}};
 f.v.completed=[home,building];const bed=designMetadata(home.id,home.variant).beds[0];f.read({x:home.origin.x+bed.x,y:home.origin.y+bed.y,z:home.origin.z+bed.z}).setType('minecraft:bed');f.read({x:home.origin.x+bed.x,y:home.origin.y+bed.y,z:home.origin.z+bed.z+1}).setType('minecraft:bed');
 const station=workplacesFor(building).find(s=>s.role==='storekeeper');assert(station);
 const at={x:station.station.x,y:64+station.station.y,z:station.station.z};f.read(at).setType(station.stationType);f.actor.location={x:at.x+.5,y:at.y,z:at.z+.5};
 const source={x:at.x+2,y:at.y,z:at.z},destination={x:at.x+5,y:at.y,z:at.z};
 for(const p of [source,destination]){f.read({...p,y:p.y-1}).setType('minecraft:stone');f.read({...p,z:p.z+1}).setType('minecraft:air');f.read({...p,y:p.y+1,z:p.z+1}).setType('minecraft:air');f.read({...p,y:p.y-1,z:p.z+1}).setType('minecraft:stone');}
 const a=f.chest(source,[['wheat',8]]),b=f.chest(destination,[['wheat',40]]);
 const r={id:f.actor.id,role:'storekeeper',kind:'custom',manualRole:true,home:{building:'cottage:parlor',bed:0},work:{building:'granary:raised_granary',slot:station.slot}};f.v.residents=[r];
 const create=()=>{const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();return w;};
 const w=create();w.configure(f.v,{enabled:true,automatic:false,public:[destination],stockRules:[{store:workerKey(destination),category:'food',targets:[{item:'minecraft:wheat',min:48,max:64}]}]});w.api.put({...w.getJob(f.v,r),store:source});
 return {...f,w,create,resident:r,a,b,source,destination,at};
}
test('Real workforce tick runs housed Storekeeper orders through native engine calls and restarts without replay',()=>{
 const f=runtimeFixture();let nativeCalls=0;const transfer=f.a.transferItem.bind(f.a);f.a.transferItem=(...args)=>{nativeCalls++;return transfer(...args);};
 for(let n=0;n<8;n++)f.w.tick();assert.equal(nativeCalls,1,JSON.stringify([...f.w.statuses])+JSON.stringify([...f.w.services.records.values()]));assert.equal(f.b.getItem(0).amount,48);assert.equal(f.a.getItem(0),undefined);
 const reloaded=f.create();for(let n=0;n<8;n++)reloaded.tick();assert.equal(nativeCalls,1);assert.equal(f.b.getItem(0).amount,48);
});
test('Workforce revalidates targets, living staff and station before transfer; interference does not become credit',()=>{
 const f=runtimeFixture();f.w.tick();assert.equal(f.w.services.records.size,1,JSON.stringify([...f.w.statuses]));
 f.b.setItem(0,new SupplyItem('minecraft:wheat',64));for(let n=0;n<4;n++)f.w.tick();assert.equal(f.a.getItem(0).amount,8);assert.match([...f.w.services.records.values()][0].reason,/changed/);
 f.b.setItem(0,new SupplyItem('minecraft:wheat',40));f.read(f.at).setType('minecraft:air');f.w.tick();assert.match([...f.w.services.records.values()][0].reason,/workstation/);assert.equal(f.a.getItem(0).amount,8);
 f.actor.isValid=false;f.w.tick();assert.match([...f.w.services.records.values()][0].reason,/absent|unloaded/);
});
test('Bedrock prepared intent after uncertain native call never replays on reload or creates replacement items',()=>{
 const f=runtimeFixture();f.w.tick();f.r.failTransfer=true;for(let n=0;n<4;n++)f.w.tick();assert.equal([...f.w.services.records.values()][0].state,'paused');
 // The paused native intent itself blocks all automatic replanning until acknowledgment.
 f.r.failTransfer=false;const reload=f.create();for(let n=0;n<8;n++)reload.tick();assert.equal(reload.services.records.size,1);assert.equal(f.a.getItem(0).amount,8);assert.equal(f.b.getItem(0).amount,40);
});
test('Supply graph marks only Storekeeper service implemented; other profession expansions remain planned',()=>{
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:storekeeping').planned,false);
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:planned:profession:baker').planned,true);
});

test('Mayor native UI exposes category and numeric stock targets using server-ui 2.0 options',async()=>{
 const f=runtimeFixture(),player=f.r.player('storekeeper-manager'),choices=[10,0],fields=[];
 class Action {title(){return this;}body(){return this;}button(){return this;}async show(){return {selection:choices.shift()};}}
 class Modal {title(){return this;}dropdown(label,items,options){assert.equal(options.defaultValueIndex,1);return this;}textField(label,placeholder,options){fields.push({label,options});return this;}async show(){return {formValues:[1,'minecraft:wheat','32','80']};}}
 const ui=createWorkforceUI({world:f.api.world,system:f.api.system,ActionFormData:Action,ModalFormData:Modal,workforce:f.w,getVillages:()=>[f.v]});
 await ui.menu(player,f.v);const rule=f.w.config(f.v).stockRules[0];assert.equal(rule.category,'food');assert.deepEqual(rule.targets,[{item:'minecraft:wheat',min:32,max:80}]);assert.equal(fields[1].options.defaultValue,'16');
 assert.equal(f.a.getItem(0).amount,8);assert.equal(f.b.getItem(0).amount,40,'Configuration never materializes or purchases stock');
});
