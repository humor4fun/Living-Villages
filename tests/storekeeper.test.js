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
test('Supply graph marks Storekeeper, Farmer and bread orders implemented while Miller stays planned',()=>{
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:storekeeping').planned,false);
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:farmer_orders').planned,false);
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:baker_bread').planned,false);
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:miller_flour').planned,false);
});

// Shared server-ui adapter is also used by both actual main.js loaders.
import {ActionFormData,ModalFormData} from './fixtures.mjs';
function dialogFixture(){
 const f=runtimeFixture(),mock=f.r,player=f.r.player('storekeeper-manager');
 const ui=createWorkforceUI({world:f.api.world,system:f.api.system,ActionFormData,ModalFormData,workforce:f.w,getVillages:()=>[f.v]});
 const open=async response=>{mock.formResponses.push({canceled:false,selection:10},{canceled:false,selection:0},response);await ui.menu(player,f.v);};
 const snapshot=()=>JSON.stringify({config:f.w.config(f.v),properties:[...f.r.props],a:f.a.getItem(0),b:f.b.getItem(0)});
 return {...f,mock,player,open,snapshot};
}
test('Mayor stock dialog records pinned API controls and applies queued targets without moving stock',async()=>{
 const f=dialogFixture();await f.open({canceled:false,formValues:[1,'minecraft:wheat','32','80']});
 assert.deepEqual(f.w.config(f.v).stockRules[0].targets,[{item:'minecraft:wheat',min:32,max:80}]);
 const form=f.mock.forms.at(-1);assert.equal(form.title,'Storekeeper public stock');assert.equal(form.playerId,f.player.id);
 assert.deepEqual(form.fields.map(x=>x.type),['dropdown','textField','textField','textField']);
 assert.equal(form.fields[0].options.defaultValueIndex,1);assert.deepEqual(form.fields[0].items,['all','food','wood','stone','metal','equipment','other']);
 assert.equal(form.fields[1].placeholderText,'minecraft:wheat');assert.equal(form.fields[2].options.defaultValue,'16');assert.equal(form.fields[3].options.defaultValue,'64');
 assert.equal(f.a.getItem(0).amount,8);assert.equal(f.b.getItem(0).amount,40);assert.equal(f.mock.formResponses.length,0);
});
for(const [name,response] of [
 ['cancel',{canceled:true,cancelationReason:'UserClosed'}],
 ['non numeric',{canceled:false,formValues:[1,'minecraft:wheat','bad','80']}],
 ['negative',{canceled:false,formValues:[1,'minecraft:wheat','-1','80']}],
 ['fractional',{canceled:false,formValues:[1,'minecraft:wheat','1.5','80']}],
 ['reversed',{canceled:false,formValues:[1,'minecraft:wheat','81','80']}],
 ['non finite',{canceled:false,formValues:[1,'minecraft:wheat','0','Infinity']}],
 ['invalid removal',{canceled:false,formValues:[1,'minecraft:wheat','1','0']}],
 ['invalid category',{canceled:false,formValues:[99,'minecraft:wheat','1','80']}]
])test('Mayor stock dialog '+name+' leaves saved rules and native inventories unchanged',async()=>{
 const f=dialogFixture(),before=f.snapshot();await f.open(response);assert.equal(f.snapshot(),before);
 if(!response.canceled)assert.match(f.r.messages.at(-1),/Invalid (public stock rule|stock target)|Minimum must/);
 // A cancelled/failed dialog releases the per-player menu guard.
 await f.open({canceled:false,formValues:[1,'minecraft:wheat','0','0']});assert.deepEqual(f.w.config(f.v).stockRules[0].targets,[]);
});
test('Blank native item changes category only and preserves targets',async()=>{
 const f=dialogFixture(),targets=structuredClone(f.w.config(f.v).stockRules[0].targets);
 await f.open({canceled:false,formValues:[2,'','0','0']});assert.equal(f.w.config(f.v).stockRules[0].category,'wood');assert.deepEqual(f.w.config(f.v).stockRules[0].targets,targets);
});

import fs from 'node:fs';
import * as engine from './fixtures.mjs';
import {createMoatNativeFixture,bindMoatNativeImports} from './bedrock/moat-native-fixture.js';
test('Every direct Minecraft loader maps main native imports to real fixture exports',()=>{
 const loaders=fs.readdirSync(new URL('.',import.meta.url)).filter(n=>/\.(js|mjs)$/.test(n)).filter(n=>fs.readFileSync(new URL(n,import.meta.url),'utf8').includes('data:text/'+'javascript;base64'));
 assert.deepEqual(loaders.sort(),['moat-native-probe.test.js','runtime.test.js','survey-preview.test.js']);
 const main=fs.readFileSync(new URL('../packs/living_villages_bp/scripts/main.js',import.meta.url),'utf8');
 for(const match of main.matchAll(/import\s*\{([^}]+)\}\s*from\s*["']@minecraft\/server(?:-ui)?["']/g))for(const name of match[1].split(',').map(x=>x.trim()))assert.equal(typeof engine[name],name==='world'||name==='system'||name==='BlockPermutation'||name==='SignSide'||name==='InputButton'||name==='ButtonState'?'object':'function',name);
 const probe=fs.readFileSync(new URL('../tools/bedrock/templates/moat-custody.js',import.meta.url),'utf8'),native=createMoatNativeFixture().native;
 const bound=bindMoatNativeImports(probe,native);assert(!bound.includes("from '@minecraft/server'"));
 for(const match of probe.matchAll(/import\s*\{([^}]+)\}\s*from\s*["']@minecraft\/server["']/g))for(const name of match[1].split(',').map(x=>x.trim()))assert.equal(typeof native[name],name==='ItemStack'?'function':'object',name);
});
