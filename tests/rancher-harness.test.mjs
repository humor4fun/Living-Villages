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
 for(const name of ['shear','milk','feed','custody','shear-diagnostic']){const spec=JSON.parse(read('tools/rancher/harness/'+name+'.json'));assert.deepEqual(Object.keys(spec).sort(),['schema','stage','api','min_engine','entry','files','cases','restart_cases','max_ticks'].sort());assert.equal(spec.api,'2.9.0');assert.deepEqual(spec.min_engine,[1,26,40]);assert(spec.max_ticks<=1200);for(const file of spec.files)assert.equal(createHash('sha256').update(read(file.path)).digest('hex'),file.sha256);assert.equal(spec.stage==='restart',spec.restart_cases.length>0);}
});
test('Rancher shear assertion requires real fleece, source items, durability and metadata together',async()=>{
 const {assertShear}=await actions(),good={sheared:true,wool:2,damage:18,metadata:true,proven:true};assertShear(good);
 for(const patch of [{sheared:false},{wool:0},{wool:4},{wool:NaN},{wool:undefined},{damage:17},{metadata:false},{proven:false}])assert.throws(()=>assertShear({...good,...patch}),/proof failed/);
});
test('Rancher milk assertion refuses ejected bucket, no milk or duplicated native output',async()=>{
 const {assertCow}=await actions(),good={milk:1,unspent:0,children:[]};assertCow(good,false);for(const patch of [{milk:0},{milk:2},{unspent:1}])assert.throws(()=>assertCow({...good,...patch},false),/hypothesis failed/);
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
