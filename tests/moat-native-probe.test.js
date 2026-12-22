import test from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
const opaque=Symbol('actual mock-native vessel'),key='lv26:moat_custody_checkpoint';let sequence=0;
async function fixture(){
 const properties=new Map(),blocks=new Map();let buckets=0;
 function inventory(size){const items=[];return {size,isValid:true,getItem:n=>items[n],setItem(n,item){items[n]=item;},moveItem(from,to,target){assert.equal(target.getItem(to),undefined);target.setItem(to,items[from]);items[from]=undefined;}};}
 class Native {
  constructor(type,amount=1){this.typeId=type;this.amount=amount;this.maxAmount=type.endsWith('_bucket')?1:64;this.weight=64;this.nameTag='';this.props=new Map();this.lore=[];
   if(type.endsWith('_bucket')){buckets++;this[opaque]={original:buckets};}if(type==='minecraft:bundle')this.bag=inventory(64);
  }
  setLore(v){this.lore=[...v];}getLore(){return this.lore.slice();}setDynamicProperty(k,v){this.props.set(k,v);}getDynamicProperty(k){return this.props.get(k);}getDynamicPropertyIds(){return [...this.props.keys()];}
  getComponent(k){return k==='minecraft:inventory'&&this.bag?{container:this.bag}:undefined;}
 }
 function block(p){const k=JSON.stringify(p);if(!blocks.has(k))blocks.set(k,{typeId:'minecraft:air',permutation:{getAllStates:()=>({})},setPermutation(s){this.typeId=s.type;if(s.type==='minecraft:barrel')this.inv=inventory(27);},getComponent(k){return k==='minecraft:inventory'?{container:this.inv}:undefined;}});return blocks.get(k);}
 const world={getDimension:()=>({getBlock:block}),getDynamicProperty:k=>properties.get(k),setDynamicProperty:(k,v)=>properties.set(k,v)};
 const identity={probe_uuid:'mock-'+(++sequence),stage:'restart'};
 globalThis.__lv26_native_probe={world,system:{runTimeout:f=>f()},ItemStack:Native,BlockPermutation:{resolve:type=>({type})},CONFIG:{identity},loadFixtureArea:async()=>({definition:{probe:identity.probe_uuid}})};
 let source=await readFile(new URL('../tools/bedrock/templates/moat-custody.js',import.meta.url),'utf8');
 source=source.replace("import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';","const {world,system,ItemStack,BlockPermutation}=globalThis.__lv26_native_probe;")
  .replace("import {CONFIG} from './run-config.js';","const {CONFIG}=globalThis.__lv26_native_probe;")
  .replace("import {loadFixtureArea} from './fixture-area.js';","const {loadFixtureArea}=globalThis.__lv26_native_probe;")
  .replace("'./moat-native-custody.js'",JSON.stringify(new URL('../packs/living_villages_bp/scripts/moat-native-custody.js',import.meta.url).href))
  .replace("'./moat-capacity-fixture.js'",JSON.stringify(new URL('./bedrock/moat-capacity-fixture.js',import.meta.url).href));
 const module=await import('data:text/javascript;base64,'+Buffer.from(source+'\n// '+sequence).toString('base64'));delete globalThis.__lv26_native_probe;
 const run=async phase=>{const rows=[];await module.run({phase,case:async(name,fn)=>rows.push({name,result:await fn()})});return rows;};
 return {run,properties,block,get buckets(){return buckets;},source:()=>block({x:8,y:84,z:48}).inv,escrow:()=>block({x:40,y:84,z:48}).inv,collector:()=>block({x:8,y:84,z:8}).inv};
}
test('Generic shared-harness custody probe retains14 native originals across ordinary mock restart and extracts without reconstruction',async()=>{
 const f=await fixture(),before=await f.run('initial');assert.equal(before[0].name,'native_custody_checkpoint');assert.equal(f.buckets,14);
 const originals=Array.from({length:14},(_,i)=>f.escrow().getItem(i).bag.getItem(0));assert.ok(originals.every(x=>x[opaque]));
 const after=await f.run('restart');assert.equal(after[0].name,'native_custody_reload');assert.equal(after[0].result.repeatRejected,true);assert.equal(f.buckets,14);
 for(let i=0;i<14;i++){assert.equal(f.collector().getItem(i),originals[i]);assert.equal(f.source().getItem(i),undefined);assert.equal(f.escrow().getItem(i).bag.getItem(0),undefined);}
 await assert.rejects(f.run('restart'),/empty physical/);assert.equal(f.buckets,14);
});
for(const change of ['world','missing-original','foreign-collector','extra-nested-item'])test(`Probe refuses ${change} without minting or overwriting native items`,async()=>{
 const f=await fixture();await f.run('initial');
 if(change==='world'){const r=JSON.parse(f.properties.get(key));r.probe='foreign';f.properties.set(key,JSON.stringify(r));}
 if(change==='missing-original')f.escrow().getItem(0).bag.setItem(0,undefined);
 const foreign={typeId:'minecraft:diamond',amount:1};
 if(change==='foreign-collector')f.collector().setItem(0,foreign);
 if(change==='extra-nested-item')f.escrow().getItem(0).bag.setItem(1,foreign);
 await assert.rejects(f.run('restart'));assert.equal(f.buckets,14);
 if(change==='foreign-collector')assert.equal(f.collector().getItem(0),foreign);
 for(let i=1;i<14;i++)assert.ok(f.escrow().getItem(i).bag.getItem(0)[opaque]);
});
