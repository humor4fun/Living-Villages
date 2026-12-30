// Offline closed-probe contracts and synthetic API behavior, NEVER BDS restart evidence.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
import {waitForBlocks} from '../tools/bedrock/templates/fixture-blocks.js';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const source=read('tools/bedrock/templates/clearing-loot-restart.js');
const identity={probe_uuid:'00000000-0000-4000-8000-000000000024',source_head:'1'.repeat(40),source_tree:'2'.repeat(40),runtime_sha256:'3'.repeat(64),declared_module:'2.9.0',stage:'restart',probe_sha256:'4'.repeat(64)};
const KEY='lv_probe:clearing_loot_custody';
function harness(){
 const state={slots:Array(27),properties:new Map(),types:new Map([['8,300,8','minecraft:air'],['9,300,8','minecraft:air']]),writes:0,generations:0,constructors:0,forbid:false,cases:[]};
 function copy(item){if(!item)return undefined;const n=Object.assign(Object.create(NativeStack.prototype),item);n.lore=[...item.lore];n.properties=new Map(item.properties);n.enchantments=item.enchantments.map(e=>({type:{...e.type},level:e.level}));return n;}
 class NativeStack{
  constructor(typeId,amount=1){assert(!state.forbid,'No item reconstruction after restart');state.constructors++;Object.assign(this,{typeId,amount,maxAmount:typeId.endsWith('pickaxe')?1:64,lore:[],properties:new Map(),damage:0,enchantments:[]});}
  setLore(value){this.lore=[...value];}getLore(){return [...this.lore];}
  setDynamicProperty(key,value){this.properties.set(key,value);}
  getDynamicProperty(key){assert.equal(this.maxAmount,1,'Never query unsupported stackable properties');return this.properties.get(key);}
  getDynamicPropertyIds(){assert.equal(this.maxAmount,1);return [...this.properties.keys()];}
  getComponent(key){
   if(key==='minecraft:durability'&&this.maxAmount===1){const item=this;return {get damage(){return item.damage;},set damage(n){assert(!state.forbid);item.damage=n;}};}
   if(key==='minecraft:enchantable'&&this.maxAmount===1)return {addEnchantment:e=>{assert(!state.forbid);this.enchantments.push(e);},getEnchantments:()=>this.enchantments};
  }
 }
 const container={size:27,getItem:n=>copy(state.slots[n]),setItem(n,item){assert(!state.forbid,'Resume must not overwrite collector');state.writes++;state.slots[n]=copy(item);}};
 const dimension={runCommand(command){assert(!state.forbid,'Resume must not execute commands');assert.equal(command,'tickingarea add circle 8 300 8 1 lv_clearing_custody true');},getBlock(at){const key=[at.x,at.y,at.z].join(',');assert(state.types.has(key));return {get typeId(){return state.types.get(key);},permutation:{getAllStates:()=>({})},setType(type){assert(!state.forbid);state.writes++;state.types.set(key,type);},getComponent(name){assert.equal(name,'minecraft:inventory');return {container};}};}};
 const world={getDimension:name=>{assert.equal(name,'overworld');return dimension;},getDynamicProperty:key=>state.properties.get(key),setDynamicProperty(key,value){assert(!state.forbid,'Resume must not rewrite checkpoint');state.writes++;state.properties.set(key,value);},getLootTableManager(){assert(!state.forbid,'Resume must never regenerate loot');return {generateLootFromBlock(block,tool){state.generations++;assert.equal(block.typeId,'minecraft:diamond_ore');assert.equal(tool.enchantments[0].type.id,'silk_touch');return [new NativeStack('minecraft:diamond_ore',1)];}};}};
 const body=source.replace(/^import .*;\n/gm,'').replace('export async function run','async function run');
 const boot=()=>new Function('world','system','ItemStack','EnchantmentTypes','waitForBlocks',body+'\nreturn run;')(world,{runTimeout:f=>f()},NativeStack,{get:id=>({id})},waitForBlocks);
 const phase=async name=>boot()({phase:name,identity,case:async(id,fn)=>{state.cases.push(id);return fn();}});
 return {state,phase};
}
test('Clearing custody probe has an exact closed stable restart manifest',()=>{
 const spec=JSON.parse(read('tools/bedrock/clearing-loot-restart.json'));
 assert.deepEqual(Object.keys(spec).sort(),['schema','stage','api','min_engine','entry','files','cases','restart_cases','max_ticks'].sort());
 assert.equal(spec.schema,1);assert.equal(spec.stage,'restart');assert.equal(spec.api,'2.9.0');assert.deepEqual(spec.min_engine,[1,26,71]);
 assert.deepEqual(spec.cases,['clearing_loot_custody_checkpoint']);assert.deepEqual(spec.restart_cases,['clearing_loot_custody_reload']);assert.equal(spec.max_ticks,1200);
 assert.deepEqual(spec.files.map(r=>r.target),['clearing-loot-restart.js','fixture-blocks.js']);
 assert.deepEqual(spec.files.map(r=>r.path),['tools/bedrock/templates/clearing-loot-restart.js','tools/bedrock/templates/fixture-blocks.js']);
 assert.deepEqual([...source.matchAll(/^import .* from '([^']+)';$/gm)].map(m=>m[1]),['@minecraft/server','./fixture-blocks.js']);
 assert.equal(spec.entry,'clearing-loot-restart.js');
 for(const row of spec.files)assert.equal(createHash('sha256').update(read(row.path)).digest('hex'),row.sha256);
 assert.equal((source.match(/manager.generateLootFromBlock\(/g)||[]).length,1);
 const resume=source.split("else await probe.case('clearing_loot_custody_reload'")[1];
 for(const forbidden of ['new ItemStack','generateLoot','setItem(','setType(','setDynamicProperty(','runCommand('])assert(!resume.includes(forbidden),forbidden);
});
test('Synthetic initial deposit occurs once and restart only rereads original physical participants',async()=>{
 const {state,phase}=harness();await phase('initial');assert.equal(state.generations,1);assert.equal(state.slots[0].damage,7);assert.equal(state.slots[1].typeId,'minecraft:diamond_ore');
 const before={writes:state.writes,constructors:state.constructors,raw:state.properties.get(KEY)};state.forbid=true;await phase('restart');
 assert.deepEqual(state.cases,['clearing_loot_custody_checkpoint','clearing_loot_custody_reload']);assert.equal(state.generations,1);assert.equal(state.writes,before.writes);assert.equal(state.constructors,before.constructors);assert.equal(state.properties.get(KEY),before.raw);
});
test('Synthetic foreign or partial initial worlds are refused without replacement',async()=>{
 for(const corrupt of [s=>s.properties.set(KEY,'foreign'),s=>s.types.set('8,300,8','minecraft:stone'),s=>s.types.set('9,300,8','minecraft:barrel')]){
  const {state,phase}=harness();corrupt(state);await assert.rejects(phase('initial'));assert.equal(state.writes,0);assert.equal(state.generations,0);
 }
});
test('Synthetic restart refuses lost, duplicated, foreign or modified native results without replay',async()=>{
 const changes=[s=>s.slots[1]=undefined,s=>s.slots[2]=s.slots[1],s=>s.slots[1].amount=2,s=>s.slots[0].nameTag='foreign',s=>s.slots[0].damage=8,s=>s.slots[0].properties.set('foreign:property','x'),s=>s.slots[0].enchantments[0].level=2,s=>s.types.set('8,300,8','minecraft:air'),s=>s.types.set('9,300,8','minecraft:stone'),s=>s.properties.delete(KEY),s=>{const n=JSON.parse(s.properties.get(KEY));n.identity={...n.identity,probe_uuid:'foreign'};s.properties.set(KEY,JSON.stringify(n));}];
 for(const corrupt of changes){const {state,phase}=harness();await phase('initial');corrupt(state);const writes=state.writes;state.forbid=true;await assert.rejects(phase('restart'));assert.equal(state.generations,1);assert.equal(state.writes,writes);}
});
