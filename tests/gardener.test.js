import {SUPPLY_HOSTS} from '../packs/living_villages_bp/scripts/supply-plans.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {workerFixture,SupplyItem,BlockPermutation,world} from './worker-fixtures.mjs';
import {nativeInventory} from './native-inventory-fixture.mjs';
import {createWorkerStores} from '../packs/living_villages_bp/scripts/worker-stores.js';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {createGardener,gardenReserves,validateGarden,gardenDelivery,gardenStation} from '../packs/living_villages_bp/scripts/gardener.js';
import {SUPPLY_GRAPH} from '../packs/living_villages_bp/scripts/supply-graph.js';

function garden(plant='berries'){
 const s=workerFixture();nativeInventory(s.r,s.actor.inventory,'pack');
 const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);s.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at);if(type==='living_villages:farmer_custody')nativeInventory(s.r,e.inventory,'custody');return e;};
 const home={id:'house_garden',variant:'low',origin:{x:0,y:63,z:0}},work={id:'greenhouse',variant:'glasshouse',origin:{x:0,y:63,z:0}};
 s.v.completed=[home,work];const h=housingSlots([home])[0],bed={x:Math.floor(h.location.x),y:h.location.y,z:Math.floor(h.location.z)};
 s.read(bed).setType('minecraft:bed');s.read({...bed,z:bed.z+1}).setType('minecraft:bed');
 const slot=workplacesFor(work).find(s=>s.role==='gardener');s.read({x:slot.station.x,y:63+slot.station.y,z:slot.station.z}).setType(slot.stationType);
 s.v.residents=[{id:s.job.id,kind:'custom',role:'gardener',home:{building:h.building,bed:h.bed},work:{building:'greenhouse:glasshouse',slot:slot.slot}}];
 s.site={x:13,y:64,z:10};s.depot={x:16,y:64,z:10};nativeInventory(s.r,s.chest(s.depot),'depot');
 for(let x=12;x<=16;x++)for(let z=9;z<=13;z++){s.read({x,y:63,z}).setType(plant==='wheat'?'minecraft:farmland':'minecraft:dirt');s.read({x,y:64,z}).setType('minecraft:air');}
 s.read(s.depot).setType('minecraft:chest');
 s.r.dimension.getBlock=(original=>p=>{const b=original(p);Object.defineProperty(b.permutation,'getState',{value:k=>b.permutation.getAllStates()[k],configurable:true});return b;})(s.r.dimension.getBlock);
 s.give('iron_hoe');s.give(plant==='berries'?'sweet_berries':plant==='wheat'?'wheat_seeds':plant==='oak'?'oak_sapling':plant,16);
 s.put({...s.job,role:'gardener',store:s.depot});s.gardener=createGardener(s.api);s.register=()=>s.gardener.register(s.records.get(s.job.id),s.v,s.site,plant,8);s.register();
 s.step=()=>s.gardener.step(s.records.get(s.job.id),s.v,s.actor,100,s.production);
 s.cursor=n=>{const j=s.records.get(s.job.id);s.put({...j,garden:{...j.garden,cursor:n}});};
 s.grow=(growth=3)=>s.read(s.site).setPermutation(BlockPermutation.resolve(plant==='berries'?'minecraft:sweet_berry_bush':plant==='wheat'?'minecraft:wheat':'minecraft:'+plant,{growth}));
 s.r.loot=()=>[new SupplyItem('minecraft:sweet_berries',3)];return s;
}
const count=(s,type)=>{let n=0;for(let i=0;i<s.actor.inventory.size;i++){const it=s.actor.inventory.getItem(i);if(it?.typeId==='minecraft:'+type)n+=it.amount;}return n;};
test('Gardener plants only four explicitly registered corners from real native stock, keeps paths and waits for growth',()=>{
 const s=garden();assert.equal(s.records.get(s.job.id).garden.cells.length,4);s.step();assert.equal(count(s,'sweet_berries'),15);assert.equal(s.read(s.site).typeId,'minecraft:sweet_berry_bush');
 assert.equal(s.read({...s.site,x:14,z:11}).typeId,'minecraft:air');s.cursor(0);s.step();assert.equal(count(s,'sweet_berries'),15);
 s.grow();s.cursor(0);s.step();assert.equal(count(s,'sweet_berries'),18);assert.equal(s.read(s.site).typeId,'minecraft:air');s.cursor(0);s.step();assert.equal(count(s,'sweet_berries'),17);assert.equal(s.read(s.site).permutation.getState('growth'),0);
});
test('Gardener refuses occupied registration and protects edits, missing stock/tool/home/station/soil, unripe plants and native metadata',()=>{
 for(const mode of ['tool','home','station','soil','stock','edit']){
  const s=garden();s.step();s.grow();s.cursor(0);
  const special=new SupplyItem('minecraft:diamond',1);special.nameTag='Keep me';s.actor.inventory.setItem(8,special);
  if(mode==='tool')s.actor.inventory.setItem(0,undefined);
  if(mode==='home')s.v.residents[0].home=null;
  if(mode==='station')s.read({x:11,y:64,z:9}).setType('minecraft:air');
  if(mode==='soil')s.read({...s.site,y:63}).setType('minecraft:stone');
  if(mode==='stock')s.actor.inventory.setItem(1,undefined);
  if(mode==='edit'){s.read(s.site).setType('minecraft:chest');s.gardener.edited(s.site);}
  assert.throws(s.step,/hoe|tool|home|station|soil|stock|retired|edited/);assert.equal(s.actor.inventory.getItem(8).nameTag,'Keep me');assert.equal(s.read(s.site).typeId,mode==='edit'?'minecraft:chest':'minecraft:sweet_berry_bush');
 }
 const s=garden();const j=s.records.get(s.job.id);s.put({...j,garden:undefined});s.read(s.site).setType('minecraft:poppy');assert.throws(s.register,/empty/);assert.equal(s.read(s.site).typeId,'minecraft:poppy');
});
test('Gardener nursery never fells a grown tree; flowers use native loot and actual replacement stock',()=>{
 const s=garden('oak');s.step();s.read(s.site).setType('minecraft:oak_log');s.cursor(0);assert.throws(s.step,/changed/);assert.equal(count(s,'oak_sapling'),15);assert.equal(s.read(s.site).typeId,'minecraft:oak_log');
 const f=garden('poppy');f.r.loot=()=>[new SupplyItem('minecraft:poppy',1)];f.step();f.cursor(0);f.step();f.cursor(0);f.step();assert.equal(count(f,'poppy'),15,'flowers cannot manufacture a surplus from a one-flower drop');
});
test('Gardener bounded saved plan and supply registration preserve every existing service',()=>{
 const s=garden(),g=s.records.get(s.job.id).garden;assert.deepEqual(gardenReserves({garden:g}),{sweet_berries:8});
 for(const patch of [{reserve:0},{cursor:9},{cells:[...g.cells,g.cells[0]]},{cells:[{...g.cells[0],plant:'invented_herb'}]}])assert.throws(()=>validateGarden({...g,...patch}));
 assert(SUPPLY_GRAPH.nodes.some(n=>n.id==='service:gardener_orders'&&!n.planned));assert(SUPPLY_GRAPH.nodes.some(n=>n.id==='service:farmer_orders'));assert(SUPPLY_GRAPH.nodes.some(n=>n.id==='service:clinic'));
 const source=fs.readFileSync('java/src/main/java/com/humor4fun/livingvillages/GardenerOrders.java','utf8');assert(source.includes('Block.getDroppedStacks'));assert(source.includes('FarmerFieldCustody.operation'));
});
function restart(s,job){
 const remake=(inv,label)=>{const slots=new Map();for(let n=0;n<inv.size;n++)if(inv.getItem(n))slots.set(n,inv.getItem(n));return nativeInventory(s.r,{size:inv.size,getItem:n=>slots.get(n)?.clone(),setItem(n,item){if(item)slots.set(n,item.clone());else slots.delete(n);}},label);};
 s.actor.inventory=remake(s.actor.inventory,'pack');for(const e of [...s.r.entities])if(e.typeId==='living_villages:farmer_custody'&&e.isValid){const fresh={...e,props:structuredClone(e.props),inventory:remake(e.inventory,'custody')};fresh.getComponent=k=>k==='minecraft:inventory'?{container:fresh.inventory}:undefined;e.isValid=false;fresh.isValid=true;s.r.entities.push(fresh);}
 const stores=createWorkerStores({...s.api,getJob:id=>s.records.get(id),ItemStack:class{constructor(){throw Error('Recovery must never reconstruct native items');}}});
 s.records.set(s.job.id,structuredClone(job));return stores;
}
test('Gardener every native inventory before/after failure retains exactly one harvest across reload and stale claims',()=>{
 const baseline=garden();baseline.step();baseline.grow();baseline.cursor(0);let calls=0;baseline.r.nativeHook=e=>{if(!e.after)calls++;};baseline.step();assert(calls>0);
 for(let n=1;n<=calls;n++)for(const after of [false,true]){
  const s=garden();s.step();s.grow();s.cursor(0);const saved=structuredClone(s.records.get(s.job.id));let k=0,fired=false;
  s.r.nativeHook=e=>{if(!e.after)k++;if(!fired&&k===n&&e.after===after){fired=true;throw Error('Injected native boundary');}};
  try{s.step();}catch{}s.r.nativeHook=null;const stores=restart(s,saved);stores.reconcileFarmer();for(let i=0;i<8;i++){const j=s.records.get(s.job.id);if(j.pending)stores.recover(j);else stores.reconcileFarmer();}
  const final=s.records.get(s.job.id),harvested=s.read(s.site).isAir;assert.equal(count(s,'sweet_berries'),harvested?18:15);
  // A stale receipt after a real native pickup is never an item authorization.
  for(let i=0;i<s.actor.inventory.size;i++)if(s.actor.inventory.getItem(i)?.typeId==='minecraft:sweet_berries')s.actor.inventory.setItem(i,undefined);
  s.records.set(s.job.id,saved);stores.reconcileFarmer();assert.equal(count(s,'sweet_berries'),0);assert(final.garden);
 }
});
test('Gardener concurrent stale production cannot harvest twice; full storage preserves the mature plant',()=>{
 const s=garden();s.step();s.grow();s.cursor(0);const stale=structuredClone(s.records.get(s.job.id));s.step();assert.throws(()=>s.gardener.step(stale,s.v,s.actor,100,s.production),/claim changed/);assert.equal(count(s,'sweet_berries'),18);
 const f=garden();f.step();f.grow();f.cursor(0);for(let i=1;i<16;i++)f.give('sweet_berries',64,i);assert.throws(f.step,/full/);assert.equal(f.read(f.site).typeId,'minecraft:sweet_berry_bush');
});
test('Gardener service exports revalidate planting reserve at real native handoff',()=>{
 const s=garden(),destination={x:18,y:64,z:10};s.chest(destination);s.chest(s.depot,[['sweet_berries',8]]);
 const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.api.put(s.records.get(s.job.id));w.configure(s.v,{enabled:true,automatic:false,upgrades:false,public:[destination]});
 const o={id:'garden-decoration',village:s.v.id,staff:s.job.id,role:'gardener',service:'native_delivery',definition:1,source:s.depot,destination,slot:0};w.services.enqueue(o);w.services.step(o.id);assert.match(w.services.records.get(o.id).reason,/Keep 8 planting items/);assert.equal(w.stores.container(s.depot).getItem(0).amount,8);
});

test('Gardener ingredient and decoration demand chooses only requested whole surplus stacks and respects live maxima',()=>{
 const s=garden(),destination={x:18,y:64,z:10};s.chest(s.depot,[['sweet_berries',8],['sweet_berries',3]]);s.chest(destination);
 const source={at:s.depot,public:false,inv:s.stores.container(s.depot),counts:{'minecraft:sweet_berries':11},rule:{category:'all',targets:[]}},dest={at:destination,public:true,inv:s.stores.container(destination),counts:{},rule:{category:'food',targets:[{item:'minecraft:sweet_berries',min:4,max:8}]}};
 assert.equal(gardenDelivery(s.records.get(s.job.id),[source,dest],s.stores.aliases).slot,1);
 dest.counts['minecraft:sweet_berries']=4;assert.equal(gardenDelivery(s.records.get(s.job.id),[source,dest],s.stores.aliases),undefined);
 dest.counts={};dest.rule.targets[0].max=2;assert.equal(gardenDelivery(s.records.get(s.job.id),[source,dest],s.stores.aliases),undefined);
 dest.rule.targets[0].max=8;source.counts['minecraft:sweet_berries']=8;assert.equal(gardenDelivery(s.records.get(s.job.id),[source,dest],s.stores.aliases),undefined);
});
test('Gardener interrupted initial planting consumes one real seed at most across fresh native custody reload',()=>{
 const baseline=garden();let calls=0;baseline.r.nativeHook=e=>{if(!e.after)calls++;};baseline.step();assert(calls>=4);
 for(let target=1;target<=calls;target++)for(const after of [false,true]){
  const s=garden(),saved=structuredClone(s.records.get(s.job.id));let n=0,fired=false;
  s.r.nativeHook=e=>{if(!e.after)n++;if(!fired&&n===target&&e.after===after){fired=true;throw Error('Planting fault');}};
  try{s.step();}catch{}s.r.nativeHook=null;const stores=restart(s,saved);
  for(let k=0;k<8;k++){stores.reconcileFarmer();const j=s.records.get(s.job.id);if(j.pending)stores.recover(j);}
  const planted=s.read(s.site).typeId==='minecraft:sweet_berry_bush';assert.equal(count(s,'sweet_berries'),planted?15:16);
  stores.reconcileFarmer();assert.equal(count(s,'sweet_berries'),planted?15:16);
 }
});
test('Gardener automatic demand pauses when the requested target changes before native handoff',()=>{
 const s=garden(),destination={x:18,y:64,z:10};s.chest(s.depot,[['sweet_berries',8],['sweet_berries',3]]);s.chest(destination);
 const w=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{}});w.init();w.api.put(s.records.get(s.job.id));w.configure(s.v,{enabled:true,automatic:false,upgrades:false,public:[destination],stockRules:[{store:'18,64,10',category:'food',targets:[{item:'minecraft:sweet_berries',min:4,max:8}]}]});
 assert(w.api.queueGardenDelivery(s.records.get(s.job.id),s.v));const o=[...w.services.records.values()][0];assert(o.gardenDemand);assert.equal(o.slot,1);
 w.configure(s.v,{stockRules:[]});w.services.step(o.id);assert.match(w.services.records.get(o.id).reason,/target or surplus changed/);assert.equal(w.stores.container(s.depot).getItem(1).amount,3);assert.equal(w.stores.container(destination).getItem(0),undefined);
});

test('Gardener supply hosts retain usable garden-house stations separately from implemented Herbalist clinic recipes',()=>{
 const s=garden(),house=s.v.completed.find(b=>b.id==='house_garden'),slot=workplacesFor(house).find(w=>w.role==='gardener');
 assert(slot?.station&&slot.stationType,'Garden-house Gardener needs a real station and standing slot');
 const at={x:house.origin.x+slot.station.x,y:house.origin.y+slot.station.y,z:house.origin.z+slot.station.z};
 s.read(at).setType(slot.stationType);s.v.residents[0].work={building:'house_garden:low',slot:slot.slot};
 assert.deepEqual(gardenStation(s.v,s.records.get(s.job.id),s.read),at,'Runtime accepts this exact assigned intact station');
 assert(SUPPLY_HOSTS.house_garden.includes('gardener'),'Supply graph must expose the implemented garden-house workplace');
 assert(SUPPLY_HOSTS.greenhouse.includes('gardener'),'Retain existing greenhouse Gardener host');
 assert(SUPPLY_GRAPH.nodes.some(n=>n.id==='service:herbalist_orders'&&n.owner==='role:herbalist'&&!n.planned),'Herbalist profile describes its implemented clinic recipe scope');
 assert(SUPPLY_GRAPH.nodes.some(n=>n.id==='service:planned:profession:healer'&&n.planned),'Expanded Healer care stays planned; Gardener does not provide treatment');
});
