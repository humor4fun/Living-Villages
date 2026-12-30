// Closed, disposable ordinary-stop custody probe. Never production harvest authority.
import {world,system,ItemStack,EnchantmentTypes} from '@minecraft/server';
import {waitForBlocks} from './fixture-blocks.js';
const KEY='lv_probe:clearing_loot_custody';
const SOURCE={x:8,y:300,z:8},COLLECTOR={x:9,y:300,z:8};
const require=(ok,message)=>{if(!ok)throw Error(message);};
const equal=(a,b,message)=>require(JSON.stringify(a)===JSON.stringify(b),message);
const observe=item=>item?{
 type:item.typeId,amount:item.amount,maxAmount:item.maxAmount,name:item.nameTag??null,lore:item.getLore(),
 damage:item.getComponent('minecraft:durability')?.damage??null,
 enchantments:(item.getComponent('minecraft:enchantable')?.getEnchantments()??[]).map(e=>[e.type.id,e.level]).sort((a,b)=>a[0].localeCompare(b[0])),
 properties:item.maxAmount===1?item.getDynamicPropertyIds().sort().map(k=>[k,item.getDynamicProperty(k)]):null
}:null;
const blockImage=block=>({type:block.typeId,states:Object.fromEntries(Object.entries(block.permutation.getAllStates()).sort(([a],[b])=>a.localeCompare(b)))});
const inventory=container=>Array.from({length:container.size},(_,slot)=>observe(container.getItem(slot)));
const parse=raw=>{require(typeof raw==='string','Original custody checkpoint absent');const saved=JSON.parse(raw);require(saved?.version===1,'Unsupported custody checkpoint');return saved;};
function physical(dimension){
 const source=dimension.getBlock(SOURCE),collector=dimension.getBlock(COLLECTOR);
 require(source&&collector,'Original source/collector not loaded');
 require(source.typeId==='minecraft:diamond_ore','Original source replaced');
 require(collector.typeId==='minecraft:barrel','Original collector replaced');
 const container=collector.getComponent('minecraft:inventory')?.container;
 require(container&&container.size===27,'Original native barrel inventory unavailable');
 return {source,collector,container};
}
function verify(dimension,saved,identity){
 equal(saved.identity,identity,'Foreign source/runtime/probe identity');
 equal(saved.locations,{source:SOURCE,collector:COLLECTOR},'Foreign participant coordinates');
 require(saved.generationCalls===1&&saved.deposits===1,'Invalid once-only native generation/deposit checkpoint');
 const {source,collector,container}=physical(dimension);
 equal(blockImage(source),saved.source,'Original source changed; no repair or removal allowed');
 equal(blockImage(collector),saved.collector,'Original collector permutation changed');
 const actual=inventory(container);
 equal(actual,saved.inventory,'Original native loot/tool inventory changed, missing or foreign');
 const tool=container.getItem(0);
 require(tool?.typeId==='minecraft:diamond_pickaxe'&&tool.amount===1,'Original native tool absent');
 require(tool.getDynamicProperty('lv_probe:clearing_tool')===identity.probe_uuid,'Original named tool identity differs');
 require(tool.nameTag==='Original clearing custody tool'&&tool.getComponent('minecraft:durability')?.damage===7,'Original tool name or initial wear differs');
 equal(tool.getLore(),[identity.probe_uuid],'Original tool lore differs');
 equal(observe(tool).enchantments,[[EnchantmentTypes.get('silk_touch').id,1]],'Original native Silk Touch differs');
 equal(tool.getDynamicPropertyIds().sort(),['lv_probe:clearing_tool'],'Foreign native tool properties');
 require(actual[1]?.type==='minecraft:diamond_ore'&&actual[1].amount===1&&actual.slice(2).every(x=>x===null),'Native Silk Touch loot conservation differs');
 return actual;
}
export async function run(probe){
 require(['initial','restart'].includes(probe.phase),'Unsupported closed probe phase');
 const dimension=world.getDimension('overworld'),wait=()=>new Promise(r=>system.runTimeout(r,10));
 if(probe.phase==='initial')await probe.case('clearing_loot_custody_checkpoint',async()=>{
  require(world.getDynamicProperty(KEY)===undefined,'Refusing previous or foreign custody checkpoint');
  dimension.runCommand('tickingarea add circle 8 300 8 1 lv_clearing_custody true');
  await waitForBlocks(dimension,[SOURCE,COLLECTOR],wait);
  const source=dimension.getBlock(SOURCE),collector=dimension.getBlock(COLLECTOR);
  require(source.typeId==='minecraft:air'&&collector.typeId==='minecraft:air','Refusing nonempty fixture coordinates');
  source.setType('minecraft:diamond_ore');collector.setType('minecraft:barrel');
  const container=collector.getComponent('minecraft:inventory')?.container;
  require(container&&container.size===27&&inventory(container).every(x=>x===null),'Refusing occupied native collector');
  const tool=new ItemStack('minecraft:diamond_pickaxe',1);
  tool.nameTag='Original clearing custody tool';tool.setLore([probe.identity.probe_uuid]);tool.setDynamicProperty('lv_probe:clearing_tool',probe.identity.probe_uuid);
  const durability=tool.getComponent('minecraft:durability');require(durability,'Native tool durability unavailable');
  durability.damage=7; // Fixture initial wear, never a simulated mining debit.
  tool.getComponent('minecraft:enchantable').addEnchantment({type:EnchantmentTypes.get('silk_touch'),level:1});
  container.setItem(0,tool);
  const originalTool=observe(container.getItem(0)),originalSource=blockImage(source);
  const manager=world.getLootTableManager();require(typeof manager.generateLootFromBlock==='function','Stable native block-loot API unavailable');
  // Exactly one native evaluation, and only in the initial process. Retain its
  // actual returned stack; no item table, command loot or JSON reconstruction.
  const loot=manager.generateLootFromBlock(source,container.getItem(0));
  require(Array.isArray(loot)&&loot.length===1&&loot[0].typeId==='minecraft:diamond_ore'&&loot[0].amount===1,'Native Silk Touch result differs');
  equal(observe(container.getItem(0)),originalTool,'Native loot evaluation changed original stored tool');
  equal(blockImage(source),originalSource,'Native loot evaluation changed source');
  equal(inventory(container).slice(1),Array(26).fill(null),'Unexpected automatic collector credit');
  container.setItem(1,loot[0]); // Deposit the detached native result once, not a reconstructed copy.
  equal(observe(container.getItem(1)),observe(loot[0]),'Native result deposit changed exposed metadata');
  const saved={version:1,identity:probe.identity,locations:{source:SOURCE,collector:COLLECTOR},generationCalls:1,deposits:1,source:originalSource,collector:blockImage(collector),inventory:inventory(container)};
  verify(dimension,saved,probe.identity);
  const raw=JSON.stringify(saved);world.setDynamicProperty(KEY,raw);require(world.getDynamicProperty(KEY)===raw,'Checkpoint readback differs');
  return {...saved,sourceRemoved:false,nativeWearApplied:false,scope:'Actual native loot deposited in private barrel; ordinary whole-world stop/restart still required, no harvest or flush acknowledgement'};
 });
 else await probe.case('clearing_loot_custody_reload',async()=>{
  // Read only. No ItemStack construction, generation, writes, cleanup or replay.
  const raw=world.getDynamicProperty(KEY),saved=parse(raw);
  equal(saved.identity,probe.identity,'Foreign checkpoint identity before reload');
  await waitForBlocks(dimension,[SOURCE,COLLECTOR],wait);
  const actual=verify(dimension,saved,probe.identity);
  require(world.getDynamicProperty(KEY)===raw,'Checkpoint changed during read-only verification');
  return {identity:probe.identity,locations:saved.locations,before:saved.inventory,after:actual,generationCalls:0,deposits:0,sourceRemoved:false,nativeWearApplied:false,scope:'Same original native collector/tool after supervised clean stop and second boot; exposed metadata/conservation only, not interrupted production custody or complete opaque-item provenance'};
 });
 // Leave all owned physical participants and checkpoint for supervisor evidence.
}
