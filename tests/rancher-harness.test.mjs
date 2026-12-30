// Assertion/adapter tests only: synthetic APIs do not qualify BDS behavior.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
const read=path=>readFileSync(new URL('../'+path,import.meta.url),'utf8');
async function moduleAt(name,exports){const context=vm.createContext({});const native=new vm.SyntheticModule(Object.keys(exports),function(){for(const [key,value] of Object.entries(exports))this.setExport(key,value);},{context});const fixture=new vm.SyntheticModule(['waitForBlocks'],function(){this.setExport('waitForBlocks',async()=>[]);},{context});const mod=new vm.SourceTextModule(read('tools/rancher/harness/'+name+'.js'),{context});await mod.link(spec=>spec==='@minecraft/server'?native:fixture);await mod.evaluate();return mod.namespace;}
const actions=()=>moduleAt('actions',{world:{},system:{},ItemStack:class{},BlockPermutation:{},EntityInitializationCause:{}});
test('Rancher harness manifests seal exact current closure and finite existing interface',()=>{
 for(const name of ['shear','milk','feed','custody','shear-diagnostic','natural-egg']){const spec=JSON.parse(read('tools/rancher/harness/'+name+'.json'));assert.deepEqual(Object.keys(spec).sort(),['schema','stage','api','min_engine','entry','files','cases','restart_cases','max_ticks'].sort());assert.equal(spec.api,'2.9.0');assert.deepEqual(spec.min_engine,[1,26,40]);if(name==='natural-egg'){assert.equal(spec.stage,'natural-egg');assert.equal(spec.max_ticks,12400);assert.deepEqual(spec.cases,['native_natural_egg_source']);}else assert(spec.max_ticks<=1200);for(const file of spec.files)assert.equal(createHash('sha256').update(read(file.path)).digest('hex'),file.sha256);assert.equal(spec.stage==='restart',spec.restart_cases.length>0);}
});
test('Rancher shear assertion requires real fleece, source items, durability and metadata together',async()=>{
 const {assertShear}=await actions(),good={sheared:true,wool:2,damage:18,metadata:true,proven:true};assertShear(good);
 for(const patch of [{sheared:false},{wool:0},{wool:4},{wool:NaN},{wool:undefined},{damage:17},{metadata:false},{proven:false}])assert.throws(()=>assertShear({...good,...patch}),/proof failed/);
});
test('Rancher milk assertion refuses ejected bucket, no milk or duplicated native output',async()=>{
 const {assertCow}=await actions(),good={milk:1,looseMilk:0,unspent:0,children:[]};assertCow(good,false);for(const patch of [{milk:0,looseMilk:1},{milk:2},{unspent:1},{looseMilk:1},{looseMilk:undefined},{looseMilk:NaN},{looseMilk:-1}])assert.throws(()=>assertCow({...good,...patch},false),/hypothesis failed/);
});
test('Rancher feed assertion requires exactly one observed native child and consumed real input',async()=>{
 const {assertCow}=await actions(),good={children:['native-child'],unspent:0,milk:0};assertCow(good,true);for(const patch of [{children:[]},{children:['one','two']},{children:['']},{children:['parent'],parents:['parent']},{unspent:1},{unspent:NaN}])assert.throws(()=>assertCow({...good,...patch},true),/hypothesis failed/);
});
function reloadFixture({duplicate=false,missing=false,corrupt=false,sentinel=false}={}){
 const token='owned-token',row={schema:1,token,source:'original-source',recipient:'original-recipient',phase:'moving'},properties=new Map([['lv_probe:rancher_custody',JSON.stringify(row)]]);let constructions=0,moves=0;
 const tool={typeId:'minecraft:shears',amount:1,nameTag:'Rancher '+token,getLore:()=>['original supplied native tool',token],getDynamicProperty:()=>corrupt?'wrong':token,getComponent:()=>({damage:17})};
 const a={size:27,getItem:()=>duplicate?tool:undefined,moveItem:()=>{moves++;}},b={size:27,getItem:slot=>slot===0?tool:{typeId:'minecraft:stone',amount:sentinel?63:64}};
 const entities=new Map([['original-source',{id:'original-source',getComponent:()=>({container:a})}],['original-recipient',{id:'original-recipient',getComponent:()=>({container:b})}]]);
 const world={getDynamicProperty:key=>properties.get(key),setDynamicProperty:(key,value)=>properties.set(key,value),getEntity:id=>missing?undefined:entities.get(id)};
 return {token,row,properties,exports:{world,system:{runTimeout:fn=>fn()},ItemStack:class{constructor(){constructions++;throw Error('reload reconstruction forbidden');}}},counts:()=>({constructions,moves})};
}
test('Rancher same-world reload settles original physical recipient without constructor or repeat move',async()=>{
 const f=reloadFixture(),mod=await moduleAt('custody',f.exports);let cases=0;await mod.run({phase:'restart',identity:{probe_uuid:f.token},case:async(id,fn)=>{assert.equal(id,'rancher_move_reload');cases++;return fn();}});assert.equal(cases,1);assert.deepEqual(f.counts(),{constructions:0,moves:0});assert.equal(JSON.parse(f.properties.get('lv_probe:rancher_custody')).phase,'delivered');
});
for(const failure of ['duplicate','missing','corrupt','sentinel'])test('Rancher same-world reload holds '+failure+' without settling or recreation',async()=>{
 const f=reloadFixture({[failure]:true}),mod=await moduleAt('custody',f.exports);await assert.rejects(()=>mod.run({phase:'restart',identity:{probe_uuid:f.token},case:async(id,fn)=>fn()}));assert.equal(JSON.parse(f.properties.get('lv_probe:rancher_custody')).phase,'moving');assert.deepEqual(f.counts(),{constructions:0,moves:0});
});

test('Rancher diagnostic refuses contamination/incomplete custody and never upgrades causal facts to producer authority',async()=>{
 const mod=await moduleAt('shear-diagnostic',{world:{},system:{},ItemStack:class{},BlockPermutation:{}});const good={sourceOnlyTool:true,baselineItems:0,baselineCargo:0,baselineDamage:17,sheared:true,damage:18,metadata:true,interference:false,foreignItems:0,looseItems:0,hopperItems:0,receivedWool:2};
 const result=mod.assessDiagnostic(good);assert.equal(result.productionMayAdopt,false);assert.equal(result.credited,0);assert.equal(result.status,'HELD_UNPROVEN_DIAGNOSTIC_ONLY');
 for(const patch of [{sourceOnlyTool:false},{baselineItems:1},{baselineCargo:1},{baselineDamage:18},{sheared:false},{damage:17},{metadata:false},{interference:true},{foreignItems:1},{looseItems:1},{hopperItems:1},{receivedWool:0},{receivedWool:4},{receivedWool:NaN}])assert.throws(()=>mod.assessDiagnostic({...good,...patch}));
});

// These ports emulate candidate native outcomes solely to test observation and
// rejection. They do not establish whether a real dispenser can milk a cow.
async function milkFixture(outcome){
 const slots=new Map(),drops=[],constructed=[],subscriptions=new Set();let pulsed=0,scanned=0;
 const container={size:9,setItem:(slot,item)=>slots.set(slot,item),getItem:slot=>slots.get(slot)};
 const signal={subscribe:fn=>subscriptions.add(fn),unsubscribe:fn=>subscriptions.delete(fn)};
 const blocks=new Map();
 const dimension={runCommand:()=>{},getBlock(p){const key=JSON.stringify(p);if(!blocks.has(key))blocks.set(key,{setPermutation(){},getComponent:()=>({container}),setType(type){if(type!=='minecraft:redstone_block')return;pulsed++;slots.clear();
   const nativeMilk={typeId:'minecraft:milk_bucket',amount:1},bucket={typeId:'minecraft:bucket',amount:1};
   if(outcome==='retained')slots.set(0,nativeMilk);
   if(outcome==='secondary')slots.set(7,nativeMilk);
   if(outcome==='loose')drops.push(nativeMilk);
   if(outcome==='duplicate'){slots.set(0,nativeMilk);drops.push(nativeMilk);}
   if(outcome==='hidden-bucket'){slots.set(0,nativeMilk);slots.set(7,bucket);}
   if(outcome==='ejected-bucket')drops.push(bucket);
  }});return blocks.get(key);},spawnEntity(type){assert.equal(type,'minecraft:cow');return {id:'native-adult-cow',triggerEvent:event=>assert.equal(event,'minecraft:spawn_adult'),hasComponent:()=>false};},getEntities(query){assert.equal(query.type,'minecraft:item');assert.equal(query.location,undefined,'loose milk outside the former radius must be inspected');scanned++;return drops.map((stack,i)=>({id:'native-drop-'+i,getComponent:()=>({itemStack:stack})}));}};
 const mod=await moduleAt('actions',{world:{getDimension:()=>dimension,afterEvents:{entityItemDrop:signal,entitySpawn:signal}},system:{runTimeout:resolve=>resolve()},ItemStack:class{constructor(type){constructed.push(type);assert.equal(type,'minecraft:bucket','candidate must never construct harvested output');this.typeId=type;this.amount=1;}},BlockPermutation:{resolve:()=>({})},EntityInitializationCause:{Born:'Born'}});
 const run=()=>mod.action({identity:{probe_uuid:'mock-owned'},case:async(name,fn)=>{assert.equal(name,'native_dispenser_milk');return fn();}},'milk');
 return {run,check(){assert.equal(pulsed,1);assert.equal(scanned,1);assert.deepEqual(constructed,['minecraft:bucket']);assert.equal(subscriptions.size,0);}};
}
for(const outcome of ['retained','secondary','loose','duplicate','hidden-bucket','ejected-bucket','missing'])test('Rancher milk candidate observes all native container slots and refuses loose/input output: '+outcome,async()=>{
 const fixture=await milkFixture(outcome);
 if(['retained','secondary'].includes(outcome))await fixture.run();else await assert.rejects(fixture.run,/milk\/bucket conservation/);
 fixture.check();
});


test('Rancher diagnostic reads the retained original tool once and returns scalar evidence',async()=>{
 const {observeTool}=await moduleAt('shear-diagnostic',{world:{},system:{},ItemStack:class{},BlockPermutation:{}});
 let reads=0,components=0;const original={typeId:'minecraft:shears',amount:1,nameTag:'original',getLore:()=>['protected'],getComponent(name){assert.equal(this,original);assert.equal(name,'minecraft:durability');components++;return {get damage(){assert.equal(reads,1);return 17;}};}};
 const facts=observeTool({getItem(slot){assert.equal(slot,0);reads++;return original;}},'empty-control');
 assert.equal(reads,1);assert.equal(components,1);assert.equal(facts.damage,17);assert.equal(facts.name,'original');assert.deepEqual(Array.from(facts.lore),['protected']);
});
test('Rancher diagnostic fails closed on missing invalid or throwing native tool observations',async()=>{
 const {observeTool}=await moduleAt('shear-diagnostic',{world:{},system:{},ItemStack:class{},BlockPermutation:{}});
 const tool={typeId:'minecraft:shears',amount:1,nameTag:'original',getLore:()=>[],getComponent:()=>({damage:17})};
 for(const item of [undefined,{...tool,typeId:'minecraft:stone'},{...tool,amount:2},{...tool,getComponent:()=>undefined},{...tool,getComponent:()=>({damage:NaN})},{...tool,getComponent:()=>({get damage(){throw Error("Failed to get property 'damage'.");}})}])assert.throws(()=>observeTool({getItem:()=>item},'empty-control'),/empty-control:/);
});


test('Rancher diagnostic custody failure retains bounded actual predicates and original entity evidence',async()=>{
 const {assessDiagnostic}=await moduleAt('shear-diagnostic',{world:{},system:{},ItemStack:class{},BlockPermutation:{}});
 const facts={sourceOnlyTool:true,baselineItems:0,baselineCargo:0,baselineDamage:17,sheared:true,damage:18,metadata:true,interference:true,foreignItems:0,looseItems:0,hopperItems:0,receivedWool:2,animal:'original-sheep',nativeSpawnTrace:Array.from({length:64},(_,i)=>({id:'spawn-'+i})),nativeDropTrace:Array.from({length:64},(_,i)=>({source:'source-'+i,items:Array.from({length:64},(_,j)=>({id:'item-'+j}))}))};
 assert.throws(()=>assessDiagnostic(facts),error=>{const detail=JSON.parse(error.message.slice(error.message.indexOf('{')));assert.equal(detail.interference,true);assert.equal(detail.receivedWool,2);assert.equal(detail.animal,'original-sheep');assert.equal(detail.spawnCount,64);assert.equal(detail.spawns.length,8);assert.equal(detail.spawns[0].id,'spawn-0');assert.equal(detail.dropCount,64);assert.equal(detail.drops.length,8);assert.equal(detail.drops[0].itemCount,64);assert.equal(detail.drops[0].items.length,8);return true;});
});


test('Rancher diagnostic exempts only one original fixture sheep spawn and retains foreign interference',async()=>{
 const {classifySpawn}=await moduleAt('shear-diagnostic',{world:{},system:{},ItemStack:class{},BlockPermutation:{}});
 const own={id:'original-sheep',type:'minecraft:sheep',cause:'Spawned'};
 assert.equal(classifySpawn(own,'original-sheep',false),'fixture');
 assert.equal(classifySpawn(own,'original-sheep',true),'foreign');
 assert.equal(classifySpawn(own,undefined,false),'foreign');
 for(const patch of [{id:'foreign-sheep'},{type:'minecraft:cow'},{cause:'Loaded'},{cause:'Born'},{cause:undefined}])assert.equal(classifySpawn({...own,...patch},'original-sheep',false),'foreign');
 assert.equal(classifySpawn({id:'native-wool',type:'minecraft:item',cause:'Spawned'},'original-sheep',true),'item');
});


const naturalFacts=type=>({chickenId:'original-chicken',itemId:'native-egg',type,amount:1,elapsedTicks:6020,originalAdultPresent:true,shellIntact:true,itemCount:1,errors:[],sourceProof:{sourceId:'original-chicken',itemId:'native-egg',type,amount:1}});
test('Natural egg assertion preserves every native egg variant and requires exact source/item evidence',async()=>{
 const {assertNaturalEgg}=await moduleAt('natural-egg',{world:{},system:{}});
 for(const type of ['minecraft:egg','minecraft:brown_egg','minecraft:blue_egg']){const result=assertNaturalEgg(naturalFacts(type));assert.equal(result.type,type);assert.equal(result.productionMayAdopt,false);assert.equal(result.credited,0);}
});
test('Natural egg assertion rejects short timers, ambiguous source, altered items and lost originals',async()=>{
 const {assertNaturalEgg}=await moduleAt('natural-egg',{world:{},system:{}}),good=naturalFacts('minecraft:egg');
 for(const patch of [{elapsedTicks:5999},{elapsedTicks:12041},{elapsedTicks:NaN},{type:'minecraft:stone'},{amount:2},{originalAdultPresent:false},{shellIntact:false},{itemCount:2},{errors:['lost observation']},{errors:undefined},{sourceProof:undefined},{sourceProof:{...good.sourceProof,sourceId:'foreign'}},{sourceProof:{...good.sourceProof,itemId:'other'}},{sourceProof:{...good.sourceProof,type:'minecraft:brown_egg'}}])assert.throws(()=>assertNaturalEgg({...good,...patch}),/native natural egg\/source proof failed/);
});
async function naturalFixture(mode){
 let tick=0,bird,egg,eggTick,dropSent=false,constructions=0;const blocks=new Map(),spawned=[],events=new Map([['spawn',new Set()],['drop',new Set()]]);
 const signal=name=>({subscribe:fn=>events.get(name).add(fn),unsubscribe:fn=>events.get(name).delete(fn)});
 const dimension={runCommand:c=>assert.equal(c,'tickingarea add circle 9 80 9 1 lv_probe_fixture true'),getBlock(p){const key=JSON.stringify(p);if(!blocks.has(key))blocks.set(key,{typeId:'minecraft:air',setType(type){this.typeId=type;}});return blocks.get(key);},spawnEntity(type,location){assert.equal(type,'minecraft:chicken','Only the original fixture animal may be created');spawned.push(type);bird={id:'original-chicken',typeId:type,location,hasComponent:()=>false,triggerEvent:event=>assert.equal(event,'minecraft:ageable_grow_up')};return bird;},getEntities(query){assert.equal(query.type,'minecraft:item');return egg?[egg]:[];},spawnItem(){assert.fail('Native harvested output must never be constructed');}};
 const world={getDimension:()=>dimension,getEntity:id=>id===bird?.id&&!(mode==='lost'&&tick>=100)?bird:undefined,afterEvents:{entitySpawn:signal('spawn'),entityItemDrop:signal('drop')}};
 const system={get currentTick(){return tick;},runTimeout(fn,n){tick+=n;if(mode!=='timeout'&&tick>=6000&&!egg){eggTick=tick;egg={id:'native-egg',typeId:'minecraft:item',getComponent:name=>name==='minecraft:item'?{itemStack:{typeId:'minecraft:brown_egg',amount:1}}:undefined};for(const listener of events.get('spawn'))listener({entity:egg,cause:'Spawned'});}if(egg&&!dropSent&&tick>=eggTick+20&&mode!=='missing'){dropSent=true;for(const listener of events.get('drop'))listener({entity:mode==='mismatch'?{id:'foreign',typeId:'minecraft:chicken'}:bird,items:mode==='indexed'?{0:egg,length:1}:mode==='hole'?{length:1}:[egg]});}fn();}};
 const mod=await moduleAt('natural-egg',{world,system,ItemStack:class{constructor(){constructions++;throw Error('harvest constructor forbidden');}}});
 return {run:()=>mod.run({case:async(name,fn)=>{assert.equal(name,'native_natural_egg_source');return fn();}}),check(){assert.deepEqual(spawned,['minecraft:chicken']);assert.equal(constructions,0);assert.equal(events.get('spawn').size,0);assert.equal(events.get('drop').size,0);assert(tick<=12400);},get tick(){return tick;}};
}
test('Natural egg script waits the full modeled interval and accepts only a deferred native source event',async()=>{
 for(const mode of ['valid','indexed']){
  const f=await naturalFixture(mode);await f.run();f.check();assert.equal(f.tick,6020);
 }
});
test('Natural egg script rejects spawn-only evidence, wrong source, lost chicken and timeout without creating output',async()=>{
 for(const mode of ['missing','mismatch','lost','timeout','hole']){const f=await naturalFixture(mode);await assert.rejects(f.run);f.check();}
});
