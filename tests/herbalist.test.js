import test from 'node:test';
import assert from 'node:assert/strict';
import {HERBAL_RECIPES,HERBAL_BATCH,herbalPackage,recoverHerbal,herbalContext,herbalSiteFacts,herbalStation,clinicDestination} from '../packs/living_villages_bp/scripts/herbalist.js';
import {createServiceOrders} from '../packs/living_villages_bp/scripts/service-orders.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {IngredientBundle} from './baker-bundle-fixtures.mjs';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';

// Real bundle weight matters: a nonstackable stew fills the entire bundle.
class RecipeBundle extends IngredientBundle {
 constructor(items,metadata={}){
  super(items,metadata);const component=this.getComponent;
  this.getComponent=id=>{const c=component(id);if(id==='minecraft:inventory')c.container.addItem=item=>{
   const weight=s=>s.amount*(s.typeId==='minecraft:mushroom_stew'?64:s.typeId==='minecraft:honey_bottle'?4:1);
   if(this.slots.filter(Boolean).reduce((n,s)=>n+weight(s),0)+weight(item)>64)throw Error('Native bundle capacity exceeded');
   const n=Array.from({length:64},(_,n)=>n).find(n=>!this.slots[n]);if(n===undefined)return item.clone();this.slots[n]=item.clone();
  };return c;};
  this.clone=()=>{const copy=new RecipeBundle(this.slots,this.props);copy.nameTag=this.nameTag;return copy;};
 }
}
const inputs=recipe=>Object.entries(HERBAL_RECIPES[recipe].inputs).map(([id,n])=>new SupplyItem('minecraft:'+id,n));
function totals(...inventories){const out={};const item=s=>{if(!s)return;const inv=s.getComponent('minecraft:inventory')?.container;if(inv){for(let n=0;n<inv.size;n++)item(inv.getItem(n));}else out[s.typeId]=(out[s.typeId]??0)+s.amount;};for(const inv of inventories)for(let n=0;n<inv.size;n++)item(inv.getItem(n));return out;}
function fixture(service='herbal_honey'){
 const f=workerFixture(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0};const from=f.chest(source),to=f.chest(destination);
 from.setItem(0,new RecipeBundle(inputs(service)));for(const p of [source,destination]){f.read({...p,z:p.z+1}).setType('minecraft:air');f.read({...p,z:p.z+1,y:63}).setType('minecraft:stone');}
 const records=new Map(),disk=new Map();let why='',fault;
 const put=(o,id)=>{if(fault?.(o,'before'))throw Error('restart');if(o){disk.set(o.id,structuredClone(o));records.set(o.id,o);}else{records.delete(id);disk.delete(id);}if(fault?.(o,'after'))throw Error('restart');return o;};
 const ready=()=>{if(why)throw Error(why);};const adapter=createNativeServiceAdapter({stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:SupplyItem,herbalReady:ready});
 const engine=()=>createServiceOrders({records,put,adapter,ready}),request={id:'herbal:1',village:'town',staff:f.actor.id,role:'herbalist',service,definition:1,source,destination,slot:0};
 const run=s=>{for(let n=0;n<6;n++)s.step(request.id);};
 const reload=()=>{records.clear();for(const [id,o]of disk)records.set(id,structuredClone(o));return engine();};
 return {...f,source,destination,from,to,records,request,engine,run,reload,adapter,block:s=>why=s,fault:f=>fault=f};
}
for(const recipe of Object.keys(HERBAL_RECIPES)){
 test(`${recipe}: complete real recipe pays exactly once through native custody and reload`,()=>{
  const f=fixture(recipe),s=f.engine();s.enqueue(f.request);f.run(s);assert.equal(f.records.get(f.request.id).state,'completed');assert.equal(f.from.getItem(0),undefined);
  assert.deepEqual(totals(f.to),{['minecraft:'+HERBAL_RECIPES[recipe].output]:HERBAL_RECIPES[recipe].amount});f.run(f.reload());assert.deepEqual(totals(f.to),{['minecraft:'+HERBAL_RECIPES[recipe].output]:HERBAL_RECIPES[recipe].amount});
 });
 for(const ingredient of Object.keys(HERBAL_RECIPES[recipe].inputs))test(`${recipe}: missing or named ${ingredient} cannot be charged`,()=>{
  for(const named of [false,true]){const f=fixture(recipe),items=inputs(recipe),n=items.findIndex(s=>s.typeId==='minecraft:'+ingredient);if(named)items[n].nameTag='Keep this';else items.splice(n,1);f.from.setItem(0,new RecipeBundle(items));const before=totals(f.from);const s=f.engine();s.enqueue(f.request);f.run(s);assert.equal(f.records.get(f.request.id).state,'waiting');assert.deepEqual(totals(f.from),before);assert.deepEqual(totals(f.to),{});}
 });
 for(const boundary of ['queued','working','prepared','completed'])for(const edge of ['before','after'])test(`${recipe}: order interruption ${boundary}/${edge}`,()=>{
  const f=fixture(recipe);let fired=false;f.fault((o,e)=>{if(!fired&&o?.state===boundary&&e===edge){fired=true;return true;}return false;});try{const s=f.engine();s.enqueue(f.request);f.run(s);}catch{}
  assert(fired);f.fault(null);f.run(f.reload());const actual=totals(f.from,f.to),unpaid=Object.fromEntries(inputs(recipe).map(s=>[s.typeId,s.amount])),paid={['minecraft:'+HERBAL_RECIPES[recipe].output]:HERBAL_RECIPES[recipe].amount};assert([JSON.stringify(unpaid),JSON.stringify(paid)].includes(JSON.stringify(actual)),JSON.stringify(actual));f.run(f.reload());assert.deepEqual(totals(f.from,f.to),actual);
 });
}
test('Native bundle replacement and transfer failures before/after write retain one exact paid or unpaid batch',()=>{
 for(const method of ['setItem','moveItem'])for(const after of [false,true]){
  const f=fixture(),s=f.engine();s.enqueue(f.request);const original=f.from[method].bind(f.from);f.from[method]=(...args)=>{if(after)original(...args);throw Error('native interruption');};f.run(s);f.from[method]=original;f.run(f.reload());const actual=totals(f.from,f.to);assert(actual['minecraft:honey_bottle']===4||actual['minecraft:honey_block']===1);const snapshot={...actual};f.run(f.reload());assert.deepEqual(totals(f.from,f.to),snapshot);
 }
});
test('Clinic recipes reject another profession before recording an order or touching supplies',()=>{
 const f=fixture(),before=totals(f.from,f.to);
 assert.throws(()=>f.engine().enqueue({...f.request,role:'baker'}),/assigned Herbalist/);
 assert.equal(f.records.size,0);assert.deepEqual(totals(f.from,f.to),before);
});
test('Full output, removed worker/station/home and paused clinic are actionable unpaid waits',()=>{
 for(const why of ['Herbalist dead','Restore herb room','Home bed missing','Clinic Healer absent','Settlement paused']){const f=fixture(),s=f.engine();s.enqueue(f.request);f.block(why);f.run(s);assert.equal(f.records.get(f.request.id).reason,why);assert.equal(totals(f.from)['minecraft:honey_block'],1);assert.deepEqual(totals(f.to),{});}
 const f=fixture(),s=f.engine();for(let n=0;n<27;n++)f.to.setItem(n,new SupplyItem('minecraft:stone',64));s.enqueue(f.request);f.run(s);assert.equal(totals(f.from)['minecraft:honey_block'],1);assert.match(f.records.get(f.request.id).reason,/full/);
});
test('Outer named container, foreign components and unconsumed native contents survive',()=>{
 const f=fixture(),extra=new SupplyItem('minecraft:diamond',2);extra.nameTag='Family';const bundle=new RecipeBundle([...inputs('herbal_honey'),extra],{'foreign:opaque':'retained'});bundle.nameTag='Clinic kit';f.from.setItem(0,bundle);const s=f.engine();s.enqueue(f.request);f.run(s);const output=f.to.getItem(0);assert.equal(output.nameTag,'Clinic kit');assert.equal(output.getDynamicProperty('foreign:opaque'),'retained');const inv=output.getComponent('minecraft:inventory').container;assert(Array.from({length:inv.size},(_,n)=>inv.getItem(n)).some(s=>s?.nameTag==='Family'));assert.equal(totals(f.to)['minecraft:diamond'],2);
});
test('Stew native bundle weight rejects surplus before debit',()=>{
 const original=new RecipeBundle([...inputs('herbal_stew'),new SupplyItem('minecraft:diamond',1)]);assert.throws(()=>herbalPackage({id:'x',service:'herbal_stew'},original,SupplyItem),/capacity|fit/);assert.equal(totals({size:1,getItem:()=>original})['minecraft:bowl'],1);
});
test('Duplicate native batch identities pause recovery without selecting or moving any kit',()=>{
 for(const placement of ['input','output','both'])for(const cancelRequested of [false,true]){
  const f=fixture(),paid=herbalPackage(f.request,f.from.getItem(0),SupplyItem);
  f.from.setItem(0,undefined);
  const first=placement==='output'?f.to:f.from,second=placement==='input'?f.from:f.to;
  first.setItem(0,paid);second.setItem(1,paid);
  const before=totals(f.from,f.to);
  assert.throws(()=>recoverHerbal({...f.request,cancelRequested},{from:f.from,to:f.to}),/Ambiguous duplicate/);
  assert.deepEqual(totals(f.from,f.to),before);
  assert.equal(first.getItem(0).getDynamicProperty(HERBAL_BATCH),f.request.id);
  assert.equal(second.getItem(1).getDynamicProperty(HERBAL_BATCH),f.request.id);
 }
});
test('Paid batch survives output interference/death and cancellation; public collection never replays',()=>{
 for(const collect of [false,true]){const f=fixture(),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);let held;
  f.from.moveItem=(...args)=>{if(collect){move(...args);held=f.to.getItem(0);f.to.setItem(0,undefined);}throw Error('unloaded');};f.run(s);f.from.moveItem=move;f.block('Herbalist dead');f.run(f.reload());f.reload().cancel(f.request.id);f.run(f.reload());assert.equal(f.records.get(f.request.id).state,'cancelled');assert.equal(totals(f.from,...(held?[{size:1,getItem:()=>held}]:[]))['minecraft:honey_bottle'],4);assert.deepEqual(totals(f.to),{});
 }
});
test('Unsupported bundle API and bare ingredients refuse before writes; stale output reservation cannot overwrite',()=>{
 for(const item of [new SupplyItem('minecraft:bundle',1),new SupplyItem('minecraft:honey_block',1)]){const f=fixture();f.from.setItem(0,item);const s=f.engine();s.enqueue(f.request);f.run(s);assert.equal(f.records.get(f.request.id).state,'waiting');assert.equal(f.from.getItem(0).typeId,item.typeId);}
 const f=fixture(),plan=f.adapter.prepare(f.request);f.to.setItem(0,new SupplyItem('minecraft:diamond',1));assert.throws(()=>plan.commit(),/output changed/);assert.equal(totals(f.from)['minecraft:honey_block'],1);
});
function roomFixture(options={}){
 const f=workerFixture(),b={id:'doctor',variant:'herb_clinic',origin:{x:0,y:63,z:0},...options};f.v.completed=[b];
 const plan=blueprint(b.id,b.variant,b.palette,b.layoutSeed??0,b.decorVersion??0);for(const p of plan.blocks)f.read({x:p.x,y:p.y+63,z:p.z}).setType(p.type);
 const h=housingSlots([b])[0],slot=workplacesFor(b).find(s=>s.role==='herbalist'),healer=workplacesFor(b).find(s=>s.role==='healer');
 const r={id:f.job.id,kind:'custom',role:'herbalist',home:{building:h.building,bed:h.bed},work:{building:'doctor:herb_clinic',slot:slot.slot}};f.v.residents=[r,{id:'healer',role:'healer'}];f.put({...f.job,role:'herbalist'});
 const at={x:slot.station.x,y:slot.station.y+63,z:slot.station.z},stand={x:slot.x,y:slot.y+63,z:slot.z},clinic={x:healer.station.x,y:healer.station.y+63,z:healer.station.z};
 f.actor.location={...stand};const component=f.actor.getComponent;f.actor.getComponent=id=>id==='minecraft:health'?{currentValue:20}:component(id);const doctor={isValid:true,location:clinic,getComponent:()=>({currentValue:20})};const destination={x:Math.floor((clinic.x+stand.x)/2),y:stand.y,z:Math.floor((clinic.z+stand.z)/2)};return {...f,b,resident:r,at,stand,clinic,destination,doctor};
}
test('Real herb-room geometry, housing, access, living staff and clinic destination are revalidated',()=>{
 const f=roomFixture();assert.equal(herbalSiteFacts(f.b).length,1);assert.deepEqual(herbalStation(f.v,f.records.get(f.job.id),f.read).at,f.at);
 assert.throws(()=>herbalStation(f.v,undefined,f.read),/assigned Herbalist work record/);
 const o={source:f.stand,destination:f.destination},args={v:f.v,job:f.records.get(f.job.id),actor:f.actor,read:f.read,go:f.api.go,now:0,o,entity:id=>id==='healer'?f.doctor:f.actor};
 assert.deepEqual(herbalContext(args),f.at);f.doctor.isValid=false;assert.throws(()=>herbalContext(args),/Healer/);f.doctor.isValid=true;
 f.read(f.at).setType('minecraft:air');assert.throws(()=>herbalContext(args),/fixture/);f.read(f.at).setType(workplacesFor(f.b).find(s=>s.role==='herbalist').stationType);
 const shell=herbalSiteFacts(f.b)[0].shell[0],cell={x:shell.x,y:shell.y+63,z:shell.z};f.read(cell).setType('minecraft:air');assert.throws(()=>herbalContext(args),/floor, walls/);
 assert.throws(()=>clinicDestination(f.v,{x:100,y:64,z:100},f.read,args.entity),/clinic chest/);
});
test('Herb-room checks retain saved layout/palette and reject solid or fluid wall substitution',()=>{
 for(const options of [{},{layoutSeed:47,decorVersion:3,palette:PALETTES.desert},{layoutSeed:91,decorVersion:3,palette:PALETTES.taiga}]){
  const f=roomFixture(options),job=f.records.get(f.job.id);
  assert.deepEqual(herbalStation(f.v,job,f.read).at,f.at);
  const shell=herbalSiteFacts(f.b)[0].shell[0],p={x:shell.x,y:shell.y+63,z:shell.z},before=f.read(p).typeId;
  for(const type of ['minecraft:water','minecraft:diamond_block']){f.read(p).setType(type);assert.throws(()=>herbalStation(f.v,job,f.read),/floor, walls and ceiling/);}
  f.read(p).setType(before);assert.deepEqual(herbalStation(f.v,job,f.read).at,f.at);
 }
});
test('Registered workforce runs actual Herbalist clinic orders and checks public links again',async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 const f=roomFixture(),plan=blueprint(f.b.id,f.b.variant),key=p=>`${p.x},${p.y},${p.z}`;
 const shell=new Set(herbalSiteFacts(f.b)[0].shell.map(p=>key({x:p.x,y:p.y+63,z:p.z})));
 const distance=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y,a.z-b.z),free=p=>f.read(p).isAir&&f.read({...p,y:p.y+1}).isAir&&f.read({...p,y:p.y-1}).isSolid;
 const access=(p,occupied)=>[[1,0],[-1,0],[0,1],[0,-1]].some(([x,z])=>{const at={...p,x:p.x+x,z:p.z+z};return !occupied.has(key(at))&&free(at);});
 // Use spare original blueprint floor, leaving the shell and staff standing cell intact.
 const candidates=[];for(let x=0;x<plan.width;x++)for(let z=0;z<plan.depth;z++){const p={x,y:f.stand.y,z};if(!shell.has(key(p))&&key(p)!==key(f.stand)&&free(p)&&distance(p,f.stand)<=8)candidates.push(p);}
 candidates.sort((a,b)=>distance(a,f.stand)-distance(b,f.stand)||a.x-b.x||a.z-b.z);
 const source=candidates.find(p=>access(p,new Set([key(p)])));assert(source,'Original blueprint has an accessible input-store cell');
 const destination=candidates.find(p=>Math.abs(p.x-source.x)+Math.abs(p.z-source.z)>1&&distance(p,f.clinic)<=8&&access(p,new Set([key(source),key(p)]))&&access(source,new Set([key(source),key(p)])));
 assert(destination,'Original blueprint has a separate accessible clinic-store cell');
 f.chest(source).setItem(0,new RecipeBundle(inputs('herbal_honey')));f.chest(destination);
 assert.equal(f.read({x:14,y:63,z:9}).typeId,'minecraft:oak_planks','Retain original blueprint support at the herb-room shell');
 assert.deepEqual(herbalStation(f.v,f.records.get(f.job.id),f.read).at,f.at,'Store access must leave a valid original worksite');
 const get=f.api.world.getEntity;f.api.world.getEntity=id=>id==='healer'?f.doctor:get(id);
 const w=createWorkforce({...f.api,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,upgrades:false,public:[]});w.api.put({...w.getJob(f.v,f.resident),store:source});
 const request={id:'runtime-herbal',village:f.v.id,staff:f.resident.id,role:'herbalist',service:'herbal_honey',definition:1,source,destination,slot:0};w.services.enqueue(request);
 w.tick();assert.match(w.services.records.get(request.id).reason,/public clinic/);assert.equal(totals(f.stores.container(source))['minecraft:honey_block'],1);
 w.configure(f.v,{public:[destination]});w.api.put({...w.getJob(f.v,f.resident),store:{...source,x:source.x-4}});w.tick();
 assert.match(w.services.records.get(request.id).reason,/original linked Herbalist ingredient store/);assert.equal(totals(f.stores.container(source))['minecraft:honey_block'],1);
 w.api.put({...w.getJob(f.v,f.resident),store:source});for(let n=0;n<5;n++)w.tick();
 assert.equal(w.services.records.get(request.id).state,'completed',JSON.stringify(w.services.records.get(request.id)));assert.deepEqual(totals(f.stores.container(destination)),{'minecraft:honey_bottle':4});f.api.world.getEntity=get;
});
test('Herbalist shares native attended flower custody, reserve and player-edit recovery with Gardener',async()=>{
 const {nativeInventory}=await import('./native-inventory-fixture.mjs');const {createGardener}=await import('../packs/living_villages_bp/scripts/gardener.js');
 const f=roomFixture();nativeInventory(f.r,f.actor.inventory,'herb-pack');const spawn=f.r.dimension.spawnEntity.bind(f.r.dimension);f.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at);if(type==='living_villages:farmer_custody')nativeInventory(f.r,e.inventory,'herb-custody');return e;};
 const site={x:20,y:64,z:8},store={x:24,y:64,z:8};nativeInventory(f.r,f.chest(store),'herb-store');
 for(let x=19;x<24;x++)for(let z=7;z<12;z++){f.read({x,y:63,z}).setType('minecraft:dirt');f.read({x,y:64,z}).setType('minecraft:air');f.read({x,y:65,z}).setType('minecraft:air');}
 f.give('iron_hoe');f.give('dandelion',8);f.put({...f.records.get(f.job.id),store});const gardener=createGardener(f.api);gardener.register(f.records.get(f.job.id),f.v,site,'dandelion',8);
 gardener.step(f.records.get(f.job.id),f.v,f.actor,100,f.production);assert.equal(f.read(site).typeId,'minecraft:dandelion');assert.equal(totals(f.actor.inventory)['minecraft:dandelion'],7);
 f.r.loot=()=>[new SupplyItem('minecraft:dandelion',1)];let j=f.records.get(f.job.id);f.put({...j,garden:{...j.garden,cursor:0}});gardener.step(f.records.get(f.job.id),f.v,f.actor,100,f.production);
 assert.equal(f.read(site).typeId,'minecraft:air');assert.equal(totals(f.actor.inventory)['minecraft:dandelion'],8);gardener.edited(site);assert.equal(f.records.get(f.job.id).garden.cells[0].phase,'retired');
});
