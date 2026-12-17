// Synthetic API doubles test probe assertions only. No BDS/runtime is loaded.
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import vm from 'node:vm';
const directory=new URL('../../tools/bedrock/templates/',import.meta.url);
const PAPER_ERROR='UnsupportedFunctionalityError: Unsupported functionality: Cannot set dynamic properties on stackable items.';
const token='synthetic-owned-probe';
const plain=value=>JSON.parse(JSON.stringify(value));
function fixture(options={}) {
 const state={items:new Map(),properties:new Map(),constructors:0,forbidConstruction:false,yields:0,queries:[],writes:[],spawns:[],center:undefined};
 const copy=item=>Object.assign(Object.create(Object.getPrototypeOf(item)),item,{lore:[...item.lore],properties:new Map(item.properties)});
 class ItemStack {
  constructor(typeId,amount) {
   if(state.forbidConstruction)throw Error('probe reconstructed an ItemStack during reload');
   state.constructors++;
   if(!['minecraft:paper','minecraft:iron_pickaxe'].includes(typeId))throw Error('unmodelled synthetic item');
   Object.assign(this,{typeId,amount,maxAmount:typeId==='minecraft:paper'?64:1,nameTag:undefined,lore:[],properties:new Map()});
   if(options.toolStackable&&typeId==='minecraft:iron_pickaxe')this.maxAmount=64;
  }
  setLore(lore){this.lore=[...lore];}
  getLore(){return [...this.lore];}
  setDynamicProperty(key,value) {
   if(this.typeId==='minecraft:paper') {
    if(options.paperSetter==='success'){this.properties.set(key,value);return;}
    if(options.paperError)throw options.paperError;
    const error=new Error('Unsupported functionality: Cannot set dynamic properties on stackable items.');
    error.name='UnsupportedFunctionalityError';throw error;
   }
   if(options.toolError)throw options.toolError;
   if(!options.dropToolProperty)this.properties.set(key,value);
  }
  getDynamicProperty(key) {
   if(this.typeId==='minecraft:paper')throw Error('paper property getter is outside this tested contract');
   return this.properties.get(key);
  }
  clone() {
   const cloned=copy(this);
   if(options.cloneType===this.typeId)corrupt(cloned,options.cloneField);
   return cloned;
  }
 }
 const container={size:27,setItem(slot,item){state.items.set(slot,copy(item));},getItem(slot){const item=state.items.get(slot);return item&&copy(item);}};
 const entity={id:'synthetic-native-entity',getComponent(name){assert.equal(name,'minecraft:inventory');return {container};}};
 const dimension={
  runCommand(command){
   const match=/^tickingarea add circle (-?\d+) 80 (-?\d+) 1 lv_probe_fixture true$/.exec(command);
   assert.ok(match,'finite fixture ticking area command');state.center={x:Number(match[1]),y:80,z:Number(match[2])};
  },
  getBlock(position){
   if(options.blockError)throw options.blockError;
   state.queries.push({...position,round:state.yields});
   if(options.available&&!options.available(position,state))return undefined;
   return {setType(type){
    assert.equal(type,'minecraft:stone');
    if(options.onMutation)options.onMutation(position,state);
    state.writes.push({...position,round:state.yields});
   }};
  },
  spawnEntity(type,position){assert.equal(type,'minecraft:chest_minecart');state.spawns.push({...position});return entity;}
 };
 const world={getDynamicProperty:key=>state.properties.get(key),setDynamicProperty:(key,value)=>state.properties.set(key,value),getDimension(name){assert.equal(name,'overworld');return dimension;},getEntity(id){return id===entity.id?entity:undefined;}};
 return {state,api:{ItemStack,world,system:{runTimeout(callback,ticks){assert.equal(ticks,10);state.yields++;queueMicrotask(callback);}}}};
}
function corrupt(item,field) {
 if(field==='token')item.properties.set('lv_probe:token','wrong');
 else if(field==='lore')item.lore.push('changed');
 else if(field==='amount')item.amount=2;
 else if(field==='typeId')item.typeId='minecraft:stone';
 else if(field==='name')item.nameTag='changed';
 else throw Error('unknown synthetic corruption');
}
async function load(name,fixture) {
 const context=vm.createContext({});const modules=new Map();
 const api=new vm.SyntheticModule(Object.keys(fixture.api),function(){for(const [key,value] of Object.entries(fixture.api))this.setExport(key,value);},{context});
 function module(name) {
  if(!['smoke.js','restart.js','item-metadata.js','fixture-blocks.js'].includes(name))throw Error('undeclared synthetic module');
  if(!modules.has(name))modules.set(name,new vm.SourceTextModule(readFileSync(new URL(name,directory),'utf8'),{context,identifier:name}));
  return modules.get(name);
 }
 const entry=module(name);
 await entry.link(specifier=>specifier==='@minecraft/server'?api:module(specifier.replace(/^\.\//,'')));
 await entry.evaluate();return entry.namespace;
}
function probe(phase='initial') {
 const observations={};const cases=[];
 return {phase,identity:{probe_uuid:token},cases,observations,async case(name,fn){cases.push(name);observations[name]=await fn();}};
}
test('smoke explicitly observes paper clone, exact rejection, and nonstackable property clone',async()=>{
 const f=fixture(),p=probe();await (await load('smoke.js',f)).run(p);
 assert.deepEqual(p.cases,['stable_import','stackable_property_rejection','nonstackable_property_clone']);
 for(const name of ['stable_import','nonstackable_property_clone'])assert.deepEqual(plain(p.observations[name].original),plain(p.observations[name].clone));
 assert.equal(p.observations.stable_import.clone.typeId,'minecraft:paper');
 assert.equal(p.observations.stackable_property_rejection.rejection,PAPER_ERROR);
 assert.equal(p.observations.nonstackable_property_clone.clone.typeId,'minecraft:iron_pickaxe');
 assert.equal(p.observations.nonstackable_property_clone.clone.token,token);
});
test('negative control fails if paper setter unexpectedly succeeds',async()=>{
 const f=fixture({paperSetter:'success'});
 await assert.rejects((await load('smoke.js',f)).run(probe()),/expected paper dynamic-property setter rejection was absent/);
});
for(const error of [new TypeError('unrelated setter failure'),new Error('Unsupported functionality: Cannot set dynamic properties on stackable items.'),Object.assign(new Error('different unsupported functionality'),{name:'UnsupportedFunctionalityError'})])test('negative control rethrows unexpected error: '+String(error),async()=>{
 const f=fixture({paperError:error});await assert.rejects((await load('smoke.js',f)).run(probe()),caught=>caught===error);
});
test('nonstackable setter failures propagate rather than becoming negative-control success',async()=>{
 const error=new RangeError('tool setter failed'),f=fixture({toolError:error});
 await assert.rejects((await load('smoke.js',f)).run(probe()),caught=>caught===error);
});
test('positive property probe rejects an item reported as stackable',async()=>{
 const f=fixture({toolStackable:true});await assert.rejects((await load('smoke.js',f)).run(probe()),/unexpected native stackability/);
});
test('restart fixture propagates unrelated block API errors',async()=>{
 const error=new TypeError('fixture block API failed'),f=fixture({blockError:error});
 await assert.rejects((await load('restart.js',f)).run(probe()),caught=>caught===error);
 assert.equal(f.state.properties.has('lv_probe:checkpoint'),false);
});
test('nonstackable setter must actually retain the property',async()=>{
 const f=fixture({dropToolProperty:true});await assert.rejects((await load('smoke.js',f)).run(probe()),/metadata mismatch/);
});
for(const type of ['minecraft:paper','minecraft:iron_pickaxe'])for(const field of ['typeId','amount','name','lore',...(type==='minecraft:iron_pickaxe'?['token']:[])])test(`smoke rejects clone corruption: ${type} ${field}`,async()=>{
 const f=fixture({cloneType:type,cloneField:field});await assert.rejects((await load('smoke.js',f)).run(probe()),/metadata mismatch/);
});
test('restart waits for initially absent neighbors before any floor mutation or entity creation',async()=>{
 const f=fixture({
  available(position,state){
   if(position.x===state.center.x&&position.z===state.center.z)return true;
   // Two different neighbor readiness times; a center-only or one-retry gate
   // cannot satisfy this fixture. No mutation is allowed during partial scans.
   return state.yields>=(position.x>state.center.x?4:2);
  },
  onMutation(position,state){
   assert.ok(state.yields>=4,'must retry/yield until the slowest neighbor is ready');
   assert.equal(state.queries.filter(p=>p.round===state.yields).length,9,'complete same-pass query before mutation');
  }
 });
 await (await load('restart.js',f)).run(probe());
 assert.equal(f.state.yields,4);assert.equal(f.state.writes.length,9);assert.equal(f.state.spawns.length,1);
 assert.equal(new Set(f.state.writes.map(p=>`${p.x},${p.y},${p.z}`)).size,9);
 for(const position of f.state.writes){
  assert.equal(Math.floor(position.x/16),Math.floor(f.state.center.x/16));
  assert.equal(Math.floor(position.z/16),Math.floor(f.state.center.z/16));
 }
 assert.equal(f.state.items.size,2,'metadata checkpoint must still contain both actual items');
});
test('restart fixture timeout reports unavailable coordinates and performs no partial mutation',async()=>{
 const f=fixture({available(position,state){return position.x!==state.center.x+1||position.z!==state.center.z;}});
 await assert.rejects((await load('restart.js',f)).run(probe()),error=>{
  assert.match(error.message,/fixture blocks unavailable after 80 attempts/);
  assert.ok(error.message.includes(`(${f.state.center.x+1},79,${f.state.center.z})`));return true;
 });
 assert.equal(f.state.yields,80);assert.equal(f.state.writes.length,0);assert.equal(f.state.spawns.length,0);
 assert.equal(f.state.items.size,0);assert.equal(f.state.properties.has('lv_probe:checkpoint'),false);
});
test('block waiter rechecks previously available coordinates rather than caching stale handles',async()=>{
 const coordinates=[{x:32,y:5,z:48},{x:33,y:5,z:48},{x:34,y:5,z:48}];
 let round=0;const queried=[];
 const dimension={getBlock(position){
  queried.push({x:position.x,round});
  // Readiness swaps between passes; the union of cached blocks would be a
  // false pass at round2, while all three are present together only at round3.
  return round===1&&position.x!==34||round===2&&position.x!==32||round===3?{round}:undefined;
 }};
 const module=await load('fixture-blocks.js',fixture());
 const result=await module.waitForBlocks(dimension,coordinates,async()=>{round++;});
 assert.equal(round,3);assert.equal(queried.length,9);assert.equal(result.length,3);
 assert.ok(result.every(row=>row.block.round===3));
});
test('restart retrieves both inventory items in a fresh script context without constructing replacements',async()=>{
 const f=fixture(),initial=probe();await (await load('restart.js',f)).run(initial);
 assert.equal(f.state.items.size,2);assert.equal(f.state.constructors,2);
 f.state.forbidConstruction=true;
 const resumed=probe('restart');await (await load('restart.js',f)).run(resumed);
 assert.deepEqual(resumed.cases,['metadata_reload']);
 const result=plain(resumed.observations.metadata_reload);
 assert.deepEqual(result.before,result.after);assert.equal(result.after.length,2);
 assert.equal(result.after[0].metadata.typeId,'minecraft:paper');assert.equal(result.after[1].metadata.token,token);
 assert.equal(f.state.constructors,2);
});
for(const slot of [0,1])for(const field of ['typeId','amount','name','lore',...(slot===1?['token']:[])])test(`restart rejects reloaded metadata corruption: slot ${slot} ${field}`,async()=>{
 const f=fixture();await (await load('restart.js',f)).run(probe());
 corrupt(f.state.items.get(slot),field);f.state.forbidConstruction=true;
 await assert.rejects((await load('restart.js',f)).run(probe('restart')),/metadata mismatch/);
});
for(const slot of [0,1])test('restart fails when actual inventory slot is absent: '+slot,async()=>{
 const f=fixture();await (await load('restart.js',f)).run(probe());f.state.items.delete(slot);
 await assert.rejects((await load('restart.js',f)).run(probe('restart')),/native item missing/);
});
test('restart rejects a changed checkpoint instead of trusting saved JSON as item evidence',async()=>{
 const f=fixture();await (await load('restart.js',f)).run(probe());
 const checkpoint=JSON.parse(f.state.properties.get('lv_probe:checkpoint'));checkpoint.saved[0].metadata.name='wrong';
 f.state.properties.set('lv_probe:checkpoint',JSON.stringify(checkpoint));
 await assert.rejects((await load('restart.js',f)).run(probe('restart')),/wrong persisted probe checkpoint/);
});
test('manifests pin the complete repaired closure and exact cases/API',()=>{
 for(const name of ['smoke','restart']) {
  const spec=JSON.parse(readFileSync(new URL(`../../tools/bedrock/${name}.json`,import.meta.url),'utf8'));
  assert.equal(spec.api,'2.9.0');assert.deepEqual(spec.min_engine,[1,26,40]);
  assert.deepEqual(spec.files.map(row=>row.target),[`${name}.js`,'item-metadata.js',...(name==='restart'?['fixture-blocks.js']:[])]);
  for(const row of spec.files) {
   const bytes=readFileSync(new URL('../../'+row.path,import.meta.url));
   assert.equal(createHash('sha256').update(bytes).digest('hex'),row.sha256);
  }
  if(name==='smoke')assert.deepEqual(spec.cases,['stable_import','stackable_property_rejection','nonstackable_property_clone']);
  else {assert.deepEqual(spec.cases,['metadata_checkpoint']);assert.deepEqual(spec.restart_cases,['metadata_reload']);}
 }
});
