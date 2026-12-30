import test from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {MOAT_NATIVE_ORIGINAL as opaque,createMoatNativeFixture,bindMoatNativeImports} from './bedrock/moat-native-fixture.js';
const key='lv26:moat_custody_checkpoint';let sequence=0;
async function fixture(){
 const f=createMoatNativeFixture();
 const identity={probe_uuid:'mock-'+(++sequence),stage:'restart'};
 globalThis.__lv26_native_probe={...f.native,CONFIG:{identity},loadFixtureArea:async()=>({definition:{probe:identity.probe_uuid}})};
 let source=await readFile(new URL('../tools/bedrock/templates/moat-custody.js',import.meta.url),'utf8');
 source=bindMoatNativeImports(source,f.native)
  .replace("import {CONFIG} from './run-config.js';","const {CONFIG}=globalThis.__lv26_native_probe;")
  .replace("import {loadFixtureArea} from './fixture-area.js';","const {loadFixtureArea}=globalThis.__lv26_native_probe;")
  .replace("'./moat-native-custody.js'",JSON.stringify(new URL('../packs/living_villages_bp/scripts/moat-native-custody.js',import.meta.url).href))
  .replace("'./moat-capacity-fixture.js'",JSON.stringify(new URL('./bedrock/moat-capacity-fixture.js',import.meta.url).href));
 const module=await import('data:text/javascript;base64,'+Buffer.from(source+'\nexport {sole as inspectOwnedShell};\n// '+sequence).toString('base64'));delete globalThis.__lv26_native_probe;
 const run=async phase=>{const rows=[];await module.run({phase,case:async(name,fn)=>rows.push({name,result:await fn()})});return rows;};
 f.run=run;f.inspectOwnedShell=module.inspectOwnedShell;return f;
}
test('Generic shared-harness custody probe retains14 native originals across ordinary mock restart and extracts without reconstruction',async()=>{
 const f=await fixture(),before=await f.run('initial');assert.equal(before[0].name,'native_custody_checkpoint');assert.equal(f.buckets,14);
 const originals=Array.from({length:14},(_,i)=>f.escrow().getItem(i).bag.getItem(0));assert.ok(originals.every(x=>x[opaque]));
 // Exercise the real helper with a container whose lease ends with its owners.
 // Passing this owning item to the former sole(container) helper fails on size.
 const item=f.escrow().getItem(0),bag=item.bag;let live=true,componentReads=0,componentChecks=0;
 const leased=new Proxy(bag,{get(target,prop){assert(live,'Nested handle used after owner lease ended');return Reflect.get(target,prop);}});
 const component={get container(){assert(live);componentReads++;return leased;},get typeId(){assert(live);componentChecks++;return 'minecraft:inventory';}};
 const owner={typeId:'minecraft:bundle',amount:1,getComponent:()=>component,
  get size(){throw Error('Owning stack is not a naked nested container');}};
 const observed=f.inspectOwnedShell(owner,'limited owner lease');
 assert.equal(componentReads,1,'Never reread container for wrapper identity');
 assert(componentChecks>0,'Owning component remains live after nested access');
 live=false;assert.throws(()=>leased.size,/lease ended/);
 assert.equal(observed.typeId,'minecraft:water_bucket','Only detached observation crosses owner boundary');
 assert.throws(()=>f.inspectOwnedShell(undefined,'missing owner'),/missing owner/);
 for(const size of [NaN,Infinity,0,257,1.5]){const old=bag.size;bag.size=size;try{assert.throws(()=>f.inspectOwnedShell(item,'invalid size'),/invalid native nested size/);}finally{bag.size=old;}}
 bag.isValid=false;try{assert.throws(()=>f.inspectOwnedShell(item,'expired nested'),/native nested inventory invalid|ownership\/handle changed/);}finally{bag.isValid=true;}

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

test('Probe loader binds the actual native template imports and refuses missing, mistyped or unused fixture exports',async()=>{
 const source=await readFile(new URL('../tools/bedrock/templates/moat-custody.js',import.meta.url),'utf8'),f=createMoatNativeFixture();
 assert(bindMoatNativeImports(source,f.native).includes('const {world,system,ItemStack,BlockPermutation}=globalThis.__lv26_native_probe;'));
 const {ItemStack,...missing}=f.native;assert.throws(()=>bindMoatNativeImports(source,missing),/real fixture export/);
 assert.throws(()=>bindMoatNativeImports(source,{...f.native,ItemStack:{}}),/ItemStack/);
 assert.throws(()=>bindMoatNativeImports(source,{...f.native,unused:()=>{}}),/real fixture export/);
 assert.throws(()=>bindMoatNativeImports(source.replace('world,system,ItemStack,BlockPermutation','world,system,ItemStack,BlockPermutation,Entity'),f.native),/real fixture export/);
 assert.throws(()=>bindMoatNativeImports(source.replace("from '@minecraft/server'","from '@minecraft/server-ui'"),f.native),/Unsupported native fixture module/);
 assert.throws(()=>bindMoatNativeImports(source+"\nimport * as extra from '@minecraft/server';",f.native),/Unmapped native fixture import/);
 assert.equal(f.buckets,0,'Import validation must not manufacture an original vessel');assert.equal(typeof ItemStack,'function');
});

test('Shared native fixture uses the same real metadata and original-item move implementations as the probe',()=>{
 const f=createMoatNativeFixture(),item=new f.native.ItemStack('minecraft:water_bucket',1),shell=new f.native.ItemStack('minecraft:bundle',1);
 item.nameTag='Original';item.setLore(['Keep me']);item.setDynamicProperty('lv26:original','fixture:one');
 const nested=shell.getComponent('minecraft:inventory').container;assert.equal(item.maxAmount,1);assert.equal(item.weight,64);
 const source=f.block({x:8,y:84,z:48});source.setPermutation(f.native.BlockPermutation.resolve('minecraft:barrel'));
 source.inv.setItem(0,item);source.inv.moveItem(0,0,nested);
 assert.equal(source.inv.getItem(0),undefined);assert.equal(nested.getItem(0),item);assert(item[opaque]);assert.equal(f.buckets,1);
 assert.equal(item.nameTag,'Original');assert.deepEqual(item.getLore(),['Keep me']);assert.equal(item.getDynamicProperty('lv26:original'),'fixture:one');
});
