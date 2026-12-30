import test from 'node:test';
import assert from 'node:assert/strict';
import {workerFixture,SupplyItem,world,BlockPermutation} from './worker-fixtures.mjs';
import {createWorkerExploration} from '../packs/living_villages_bp/scripts/worker-exploration.js';
import {repairOrder} from '../packs/living_villages_bp/scripts/road-inspection.js';
import {createWorkerUpgrades} from '../packs/living_villages_bp/scripts/worker-upgrades.js';
import {UPGRADE,PAVER,postBlocks,postSupplies,infrastructureId,validatePost} from '../packs/living_villages_bp/scripts/infrastructure.js';
import {pavingMaterials,pavingMaterial} from '../packs/living_villages_bp/scripts/road-materials.js';
import {createRoads} from '../packs/living_villages_bp/scripts/roads-runtime.js';
import {roadPoints,validateRoad} from '../packs/living_villages_bp/scripts/roads.js';
import {validateWorker} from '../packs/living_villages_bp/scripts/worker-validation.js';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {createSettlementLighting} from '../packs/living_villages_bp/scripts/settlement-lighting.js';
import {lightField} from '../packs/living_villages_bp/scripts/lighting.js';
import {RENDER_THEMES,themePalette} from '../tools/guidebook/render-themes.mjs';
import {paletteForFaction} from '../packs/living_villages_bp/scripts/pillager-style.js';
const finish=g=>{let r;do{r=g.next();}while(!r.done);return r.value;},key=p=>`${p.x},${p.y},${p.z}`;
function setup(){
 const s=workerFixture();s.v.palette=themePalette(RENDER_THEMES[0]);s.v.initialized=true;s.v.groundTypes=[];
 s.job=s.put({...s.job,role:'road_builder'});s.api.sourcePalette=p=>({palette:{...s.v.palette,source:{...s.v.palette.source,at:{...p}}}});
 const routes=[];s.api.roads={all:()=>routes,bridges:()=>[],isReserved:()=>false,get:id=>routes.find(r=>r.id===id),recordSurface(){}};
 s.upgrades=createWorkerUpgrades(s.api);s.upgrades.init();s.routes=routes;
 s.current=()=>s.records.get(s.job.id);s.plan=p=>s.put({...s.current(),upgradePlan:p});s.count=id=>s.stores.counts([s.bag])[id.includes(':')?id:'minecraft:'+id]??0;
 return s;
}
function actualRoad(s){
 const roads=createRoads({world,BlockPermutation,reserved:()=>false,sourcePalette:p=>({palette:{...s.v.palette,source:{...s.v.palette.source,at:{...p}}}}),surfaceLocked:id=>s.upgrades.surfaceLocked(id)});roads.init();const r=roads.ensure(s.v,{id:'neighbor',center:{x:20,y:64,z:0}},0);
 for(let now=100;now<10000&&!roads.get(r.id).ready;now+=100)finish(roads.work(now,[r.id]));assert(roads.get(r.id).ready);
 s.api.roads=roads;s.upgrades=createWorkerUpgrades(s.api);s.upgrades.init();return {roads,r:()=>roads.get(r.id)};
}
test('Road progression: source-biome families are explicit and unknown materials never acquire guessed bricks',()=>{
 const plain=themePalette(RENDER_THEMES[0]);assert.deepEqual(pavingMaterials(plain),['minecraft:grass_path','minecraft:cobblestone','minecraft:smooth_stone','minecraft:stone_bricks']);
 const desert=themePalette(RENDER_THEMES[2]);desert.base='minecraft:sandstone';assert.deepEqual(pavingMaterials(desert),['minecraft:sand','minecraft:sandstone','minecraft:smooth_sandstone','minecraft:cut_sandstone']);
 assert.deepEqual(pavingMaterials({...plain,base:'future:chalk',local:{...plain.local,ground:'future:meadow'}}),['future:meadow','future:chalk']);
});
test('Worker lightposts: six compact styles and enhanced versions retain local/faction materials, night lighting and transaction bounds',()=>{
 for(const t of RENDER_THEMES)for(const faction of ['friendly','pillager'])for(const design of UPGRADE.postStyles)for(const level of [1,2]){
  const palette=paletteForFaction(themePalette(t),faction),origin={x:-3,y:0,z:-3},r={version:1,id:infrastructureId('town',origin),village:'town',origin,design,palette,rotation:0,level};const blocks=postBlocks(r);if(level===1)assert(blocks.length<=16,design);
  assert.equal(new Set(blocks.map(b=>key(b.at))).size,blocks.length);const map=new Map(blocks.map(b=>[`${b.at.x+3},${b.at.y},${b.at.z+3}`,b])),model=[];
  for(let x=0;x<7;x++)for(let y=0;y<9;y++)for(let z=0;z<7;z++){const b=map.get(`${x},${y},${z}`);model.push({x,y,z,type:b?.type??(y===0?'minecraft:stone':'minecraft:air'),states:b?.states??{}});}
  const f=lightField({width:7,depth:7,height:9,blocks:model});for(const [id,b] of map){const [x,y,z]=id.split(',').map(Number);if(!map.has(`${x},${y+1},${z}`)&&!map.has(`${x},${y+2},${z}`))assert(f.at({x,y:y+1,z})>=8,design+':'+t.id+':'+level+':'+id);}
 }
});
test('On-site carpentry: whole native batches return real offcuts and accept coal or charcoal',()=>{
 const p=postBlocks({design:'crook',palette:themePalette(RENDER_THEMES[0]),origin:{x:0,y:63,z:0},rotation:0,level:1}),cost=postSupplies(p,{'minecraft:charcoal':1});assert.equal(cost.inputs['minecraft:charcoal'],1);assert.equal(cost.inputs['minecraft:coal'],undefined);assert.equal(cost.inputs['minecraft:iron_ingot'],1);assert(cost.inputs['minecraft:oak_log']>=5);assert(cost.outputs.some(i=>i.typeId==='minecraft:oak_fence'&&i.amount===2));
});
test('New roads begin as earthwork and paid resurfacing survives reload and graded repairs',()=>{
 const s=setup(),{roads,r}=actualRoad(s),p=[...roadPoints(r())][1];assert(r().paving);assert.equal(s.read({...p,y:63}).typeId,'minecraft:grass_path');
 s.give('stone_bricks',3);const plan=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));assert(plan);assert.equal(plan.material,'minecraft:stone_bricks');s.plan(plan);s.upgrades.step(s.current(),s.v,s.actor,1000);assert.equal(s.count('stone_bricks'),0);assert(s.upgrades.surfaceLocked(r().id));
 s.upgrades.finish(s.current());assert(!s.upgrades.surfaceLocked(r().id));assert.equal(pavingMaterial(r(),plan.index),'minecraft:stone_bricks');assert.equal(r().crewVillage,s.v.id);
 const damaged=plan.blocks[0].at;s.read(damaged).setType('minecraft:air');roads.invalidate(damaged);for(let now=11000;now<16000&&!r().ready;now+=100)finish(roads.work(now,[r().id]));assert.equal(s.read(damaged).typeId,'minecraft:stone_bricks');assert(r().ready);validateRoad(r());
 const clone=createRoads({world,BlockPermutation,reserved:()=>false,sourcePalette:()=>({palette:s.v.palette})});clone.init();assert(!clone.isDisabled());assert.equal(pavingMaterial(clone.get(r().id),plan.index),'minecraft:stone_bricks');
});
test('Paving workers do not downgrade, touch inventories or overwrite light pavers',()=>{
 const s=setup(),{r}=actualRoad(s);s.give('smooth_stone',3);let p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));assert(p);s.plan(p);s.upgrades.step(s.current(),s.v,s.actor,1000);s.upgrades.finish(s.current());
 s.give('cobblestone',64);const already=p.blocks.map(b=>key(b.at));p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));if(p)assert(p.blocks.every(b=>!already.includes(key(b.at))));
 s.give('stone_bricks',3);const point=[...roadPoints(r())][0],lit={...point,z:point.z+1,y:63};s.read(lit).setType(PAVER);p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));if(p)assert(!p.blocks.some(b=>key(b.at)===key(lit)));
});
test('Floor torches upgrade to luminous pavers without reducing their source light, and the old torch is recovered once',()=>{
 const s=setup(),bounds={x0:-32,z0:-32,x1:32,z1:32},at={x:bounds.x0,y:64,z:bounds.z0};s.read(at).setPermutation(BlockPermutation.resolve('minecraft:torch',{torch_facing_direction:'top'}));s.give(PAVER,1);
 const p=s.upgrades.paver(s.current(),s.v,s.stores.counts([s.bag]));assert(p);s.plan(p);s.upgrades.step(s.current(),s.v,s.actor,1000);assert.equal(s.read(at).typeId,'minecraft:air');assert.equal(s.read({...at,y:63}).typeId,PAVER);assert.equal(s.count(PAVER),0);assert.equal(s.count('torch'),1);
 const plan={width:3,depth:3,height:4,blocks:[]};for(let x=0;x<3;x++)for(let y=0;y<4;y++)for(let z=0;z<3;z++)plan.blocks.push({x,y,z,type:y===0?'minecraft:stone':'minecraft:air'});plan.blocks.find(b=>b.x===1&&b.y===0&&b.z===1).type=PAVER;assert.equal(lightField(plan).at({x:1,y:1,z:1}),14);
 s.stores.recover(s.current());assert.equal(s.count('torch'),1);assert.equal(s.upgrades.paver(s.current(),s.v,s.stores.counts([s.bag])),null);
});
test('Resource-backed lightposts consume carried stock only at the work face, then upgrade their caps',()=>{
 const s=setup();s.give('oak_log',64);s.give('coal',8);s.give('iron_ingot',8);s.give('cobblestone',16);
 let p=s.upgrades.post(s.current(),s.v,s.stores.counts([s.bag]));assert(p);s.plan(p);const before=s.count('oak_log'),go=s.api.go;s.api.go=()=>false;
 // Factory captures the native navigation function, so use a second planner
 // with a blocked approach to verify there is no remote construction.
 const waiting=createWorkerUpgrades({...s.api,go:()=>false});waiting.step(s.current(),s.v,s.actor,1000);assert.equal(s.count('oak_log'),before);s.api.go=go;
 s.upgrades.step(s.current(),s.v,s.actor,1000);assert(s.count('oak_log')<before);assert.equal(s.upgrades.posts.size,0);s.upgrades.finish(s.current());assert.equal(s.upgrades.posts.size,1);
 const record=[...s.upgrades.posts.values()][0];validatePost(record);for(const e of postBlocks(record))assert(s.read(e.at).permutation.matches(e.type,e.states));
 s.give(PAVER,4);p=s.upgrades.postLight(s.current(),s.v,s.stores.counts([s.bag]));assert(p);s.plan(p);s.upgrades.step(s.current(),s.v,s.actor,1200);s.upgrades.finish(s.current());assert.equal(s.upgrades.posts.get(record.id).level,2);assert.equal(s.count(PAVER),4-p.inputs[PAVER]);
});
test('Interrupted inventory transfers and completion receipts recover without duplicate paving, crafting outputs or payments',()=>{
 const s=setup(),{r}=actualRoad(s);s.give('smooth_stone',3);const p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));s.plan(p);s.r.failContainerAt=s.r.containerWrites+1;
 assert.throws(()=>s.upgrades.step(s.current(),s.v,s.actor,1000),/inventory/);assert(s.current().pending);assert(s.upgrades.surfaceLocked(r().id));s.r.failContainerAt=-1;s.stores.recover(s.current());assert.equal(s.count('smooth_stone'),0);
 const save=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(id,value)=>{if(fail&&id.startsWith('living_villages:road_')){fail=false;throw Error('Ledger save failed');}return save(id,value);};
 try{assert.throws(()=>s.upgrades.finish(s.current()),/Ledger/);}finally{world.setDynamicProperty=save;}assert(s.current().infraReceipt);s.upgrades.finish(s.current());s.upgrades.finish(s.current());assert.equal(s.count('smooth_stone'),0);assert.equal(pavingMaterial(r(),p.index),'minecraft:smooth_stone');
});
test('Changed or unloaded upgrade sites and named supplies remain untouched',()=>{
 const s=setup();s.give('oak_log',64);s.give('coal',8);s.give('iron_ingot',8);s.give('cobblestone',16);const p=s.upgrades.post(s.current(),s.v,s.stores.counts([s.bag]));assert(p);s.plan(p);const foreign=p.blocks[0].at;s.read(foreign).setType('minecraft:chest');const before=s.count('oak_log');s.upgrades.step(s.current(),s.v,s.actor,1000);assert.equal(s.count('oak_log'),before);assert.equal(s.read(foreign).typeId,'minecraft:chest');assert.equal(s.current().upgradePlan,null);
 const precious=new SupplyItem('minecraft:stone_bricks',64);precious.nameTag='Keep this';s.actor.inventory.setItem(0,precious);assert.equal(s.stores.counts([s.bag])['minecraft:stone_bricks']??0,0);
});
test('Worker validation and Mayor configuration preserve old saves and reject malformed upgrade journals',()=>{
 const s=setup();validateWorker(s.current());assert.throws(()=>validateWorker({...s.current(),upgradePlan:{kind:'road'}}));
 const w=createWorkforce({...s.api,save:()=>{}});w.init();assert.equal(w.config(s.v).upgrades,true);w.configure(s.v,{upgrades:false});assert.equal(w.config(s.v).upgrades,false);assert.throws(()=>w.configure(s.v,{upgrades:'yes'}));
});
test('Basic public lighting uses torches until worker-supplied enhanced fixtures are available',()=>{
 const s=setup();s.r.dimension.getTopmostBlock=p=>s.read({...p,y:63});const lighting=createSettlementLighting({world,system:s.api.system,BlockPermutation,getVillages:()=>[s.v],basicTorches:true});finish(lighting.patch(s.v,-6,-6,{x0:-6,z0:-6,x1:5,z1:5},8));
 assert([...s.r.blocks.values()].some(b=>b.typeId==='minecraft:torch'));assert(![...s.r.blocks.values()].some(b=>b.typeId===PAVER));
});
test('Upgrade logistics fetches an exact missing quantity from a communal chest before paying at the work face',()=>{
 const s=setup(),{roads,r}=actualRoad(s),at={x:2,y:64,z:2};s.give('smooth_stone',2);s.chest(at,[['smooth_stone',1]]);s.v.workforceEnabled=true;s.v.residents=[{id:s.actor.id,kind:'custom',role:'road_builder',home:null,work:null}];
 const w=createWorkforce({...s.api,roads,save:()=>{}});w.init();w.configure(s.v,{automatic:false,public:[at]});w.navigation.go=(j,a,p)=>{a.location={x:p.x+.5,y:p.y,z:p.z+.5};return true;};
 for(let n=0;n<8;n++){const job=w.records.get(s.actor.id);if(job?.upgradePlan&&w.stores.counts([s.bag])['minecraft:smooth_stone']===3)s.actor.location={x:job.upgradePlan.stand.x+.5,y:job.upgradePlan.stand.y,z:job.upgradePlan.stand.z+.5};w.tick();}
 assert.equal(w.stores.counts([at])['minecraft:smooth_stone']??0,0);assert.equal(w.stores.counts([s.bag])['minecraft:smooth_stone']??0,0);assert(r().paving.levels.includes('2'));
});
test('Automatic upgrades can be paused without consuming the planned materials',()=>{
 const s=setup(),{roads}=actualRoad(s);s.give('stone_bricks',3);const p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));s.plan(p);const paused=createWorkerUpgrades({...s.api,roads,config:()=>({upgrades:false})});paused.step(s.current(),s.v,s.actor,1000);assert.equal(s.count('stone_bricks'),3);assert.equal(s.current().upgradePlan,null);
});

test('Supplies removed before payment cancel the unpaid plan for a later affordable choice',()=>{
 const s=setup();actualRoad(s);s.give('stone_bricks',3);const p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));s.plan(p);for(let i=0;i<s.actor.inventory.size;i++)s.actor.inventory.setItem(i,undefined);
 s.upgrades.prepare(s.current(),s.v,1000);assert.equal(s.current().upgradePlan,null);assert.equal(s.current().pending,null);
});
test('Repeated repairs at the same graded work face require distinct work credits and finished supplies',()=>{
 const s=setup(),{roads,r}=actualRoad(s);s.give('stone_bricks',3);const p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));s.plan(p);s.upgrades.step(s.current(),s.v,s.actor,1000);s.upgrades.finish(s.current());
 const at=p.blocks[0].at,point={...at,y:at.y+1};let stamp;for(let round=0;round<2;round++){s.read(at).setType('minecraft:air');roads.invalidate(at);assert.deepEqual(roads.workCost(r(),point,s.read),{'minecraft:stone_bricks':1});const current=roads.workStamp(r());if(stamp)assert.notEqual(current,stamp);stamp=current;for(let now=11000+round*5000;now<16000+round*5000&&!r().ready;now+=100)finish(roads.work(now,[r().id]));assert(r().ready);assert.equal(s.read(at).typeId,'minecraft:stone_bricks');}
 assert.equal(r().repairSerial,2);
});

test('Legacy road work credits retain their original stamp before the first recorded repair',()=>{
 const s=setup(),{roads,r}=actualRoad(s),route=r();assert.equal(roads.workStamp(route),`${route.id}:${route.path.length}:build:road`);
});

test('A crossing strip completes its lower cells without charging again for existing high-grade paving',()=>{
 const s=setup();actualRoad(s);s.give('stone_bricks',3);let p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));s.read(p.blocks[1].at).setType('minecraft:stone_bricks');p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));assert(p);assert.equal(p.material,'minecraft:stone_bricks');assert.equal(p.blocks.length,2);assert.equal(p.inputs['minecraft:stone_bricks'],2);
});
test('An unloaded upgrade cell postpones work without payment or overwriting neighboring blocks',()=>{
 const s=setup();actualRoad(s);s.give('stone_bricks',3);const p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));s.plan(p);s.r.unloaded=new Set([key(p.blocks[0].at)]);s.upgrades.step(s.current(),s.v,s.actor,1000);assert.equal(s.count('stone_bricks'),3);assert.equal(s.current().pending,null);assert.equal(s.current().upgradePlan,null);
});

test('New road damage takes priority over an unpaid infrastructure improvement',()=>{
 const s=setup(),{roads}=actualRoad(s);s.give('stone_bricks',3);const p=s.upgrades.road(s.current(),s.v,s.stores.counts([s.bag]));s.plan(p);roads.invalidate(p.blocks[0].at);s.upgrades.prepare(s.current(),s.v,1000);assert.equal(s.current().upgradePlan,null);assert.equal(s.count('stone_bricks'),3);
});

function patrol(){
 const s=setup(),built=actualRoad(s),id=built.r().id;
 const roads=createRoads({world,BlockPermutation,reserved:()=>false,crewAt:()=>true,sourcePalette:s.api.sourcePalette});
 roads.init();roads.assignCrew(id,s.v.id,null);s.api.roads=roads;
 const route=()=>roads.get(id),points=[...roadPoints(route())],at={...points[2],y:points[2].y-1};
 const crew=createWorkerExploration(s.api);
 const work=()=>crew.roadCrew(s.current(),s.v,s.actor,12000);
 const damage=()=>{s.read(at).setType('minecraft:air');roads.invalidate(at);finish(roads.work(11400,[id]));};
 return {...s,roads,route,points,at,work,damage};
}
test('Road inspections count loaded movement, retain demand and give quiet routes a turn',()=>{
 const s=patrol(),{roads,points,route}=s;
 roads.observe('worker',points[0]);roads.observe('worker',points[0]);
 assert.equal(route().traffic,undefined);
 roads.observe('worker',points[1]);roads.observe('worker',points[2]);
 assert.equal(route().traffic,2);
 const reload=createRoads({world,BlockPermutation,reserved:()=>false,crewAt:()=>true,sourcePalette:s.api.sourcePalette});
 reload.init();assert.equal(reload.get(route().id).traffic,2);
 const quiet={...route(),id:'other',traffic:0,dirty:true},busy={...route(),dirty:true};
 assert.equal(repairOrder([quiet,busy],0),busy);
 assert.equal(repairOrder([quiet,busy],3),quiet);
 assert.equal(repairOrder([quiet,busy],0,false),quiet);
 assert.equal(repairOrder([quiet,busy],1,false),busy);
 assert.equal(repairOrder([quiet,route()],0),quiet);
});
test('Staffed repair waits for a shovel and real stock, then debits once at the saved strip',()=>{
 const s=patrol();s.damage();
 assert.equal(s.route().audit,2);assert(s.read(s.at).isAir);
 assert.throws(s.work,/dirt/);assert(s.read(s.at).isAir);
 s.give('dirt',2);assert.throws(s.work,/tool/);assert.equal(s.count('dirt'),2);
 s.give('iron_shovel');s.work();assert.equal(s.count('dirt'),1);
 assert.equal(s.read(s.at).typeId,'minecraft:grass_path');
 assert.equal(s.actor.inventory.getItem(1).damage,1);
 s.work();assert.equal(s.count('dirt'),1);
 assert.equal(s.route().repairSerial,1);
});
test('Blocked shoulders, natural-looking replacements and unloaded support preserve the paid strip',()=>{
 const s=patrol();s.give('iron_shovel');s.give('dirt',3);
 s.damage();
 const side={...s.at,z:s.at.z+1},key=at=>[at.x,at.y,at.z].join(',');
 const original=s.read(side).typeId;
 for(const type of ['chest','dirt','diamond_block']){
  s.read(side).setType('minecraft:'+type);
  assert.throws(s.work,/preserved|restore|Inspect/);
  assert.equal(s.read(side).typeId,'minecraft:'+type);assert(s.read(s.at).isAir);
 }
 s.read(side).setType(original);
 s.r.unloaded=new Set([key({...s.at,y:s.at.y-1})]);
 assert.throws(s.work,/support|unloaded/);assert.equal(s.count('dirt'),3);
 s.r.unloaded.clear();s.work();assert.equal(s.count('dirt'),2);
});
test('A second Road Builder defers to the interrupted strip and replay completes one payment',()=>{
 const s=patrol();s.give('iron_shovel');s.give('dirt',3);s.damage();
 s.r.failContainerAt=s.r.containerWrites+1;
 assert.throws(s.work,/inventory failure/);
 const pending=JSON.parse(JSON.stringify(s.current()));assert(pending.pending);
 validateWorker(pending);s.r.failContainerAt=-1;
 s.read(s.at).setType('minecraft:air');
 const other=s.put({...s.job,id:'other'});
 const crew=createWorkerExploration(s.api);
 assert.throws(()=>crew.roadCrew(other,s.v,s.actor,12400),/pending|inspect/i);
 s.read(s.at).setType('minecraft:chest');assert.throws(()=>s.stores.recover(pending),/container|changed/);
 s.read(s.at).setType('minecraft:air');
 s.r.unloaded=new Set([key(s.at)]);
 assert.throws(()=>s.stores.recover(pending),/unloaded/);assert.equal(s.count('dirt'),3);
 s.r.unloaded.clear();s.stores.recover(pending);
 assert.equal(s.count('dirt'),2);assert.equal(s.read(s.at).typeId,'minecraft:grass_path');
 s.stores.recover(s.current());assert.equal(s.count('dirt'),2);
});

test('The scheduler sends a real crew to the busy damaged connection and rotates to the quiet order',()=>{
 const s=patrol(),busy=s.route(),quiet=s.roads.ensure(s.v,{id:'quiet',center:{x:0,y:64,z:24}},9000);
 s.roads.assignCrew(quiet.id,s.v.id,null);
 for(let now=9100;now<15000&&!s.roads.get(quiet.id).ready;now+=100)finish(s.roads.work(now,[quiet.id]));
 assert(s.roads.get(quiet.id).ready);
 const quietPoint=[...roadPoints(s.roads.get(quiet.id))][4],hole={...quietPoint,y:quietPoint.y-1};
 s.roads.observe('head',s.points[1]);s.roads.observe('head',s.points[2]);s.roads.observe('head',s.points[3]);
 s.read(hole).setType('minecraft:air');s.roads.invalidate(hole);s.damage();
 finish(s.roads.work(15300,[quiet.id,busy.id]));
 assert(s.route().dirty&&s.roads.get(quiet.id).dirty);
 s.give('stone_shovel');s.give('dirt',2);
 s.work();assert(!s.read(s.at).isAir);assert(s.read(hole).isAir);
 s.put({...s.current(),roadTurn:7});s.work();
 assert(!s.read(hole).isAir);assert.equal(s.count('dirt'),0);
});
test('A saved inspection footprint cannot expand to an unrecorded shoulder on reload',()=>{
 const s=patrol(),r=s.route(),p=s.points[1],gap={...p,y:p.y-1,z:p.z+1};
 const raw=JSON.parse(JSON.stringify(r));raw.lanes=raw.lanes[0]+'1'+raw.lanes.slice(2);
 validateRoad(raw);assert.throws(()=>validateRoad({...raw,lanes:raw.lanes+'7'}),/footprint/);
 const key=world.getDynamicPropertyIds().find(k=>k.endsWith(r.id));
 world.setDynamicProperty(key,JSON.stringify(raw));
 const roads=createRoads({world,BlockPermutation,reserved:()=>false,sourcePalette:s.api.sourcePalette,crewAt:()=>true});
 roads.init();s.read(gap).setType('minecraft:air');roads.invalidate(gap);
 finish(roads.work(17600,[r.id]));assert(s.read(gap).isAir);
 assert(roads.get(r.id).ready);
});
