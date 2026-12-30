// Disposable headless capability fixture, never production harvesting authority.
import {world,system,ItemStack,EnchantmentTypes} from '@minecraft/server';
import {waitForBlocks} from './fixture-blocks.js';
const require=(ok,message)=>{if(!ok)throw Error(message);};
const observe=item=>item?{type:item.typeId,amount:item.amount,name:item.nameTag,lore:item.getLore(),damage:item.getComponent('minecraft:durability')?.damage,enchantments:item.getComponent('minecraft:enchantable')?.getEnchantments().map(e=>[e.type.id,e.level]),properties:item.maxAmount===1?item.getDynamicPropertyIds().sort().map(k=>[k,item.getDynamicProperty(k)]):undefined}:null;
export async function run(probe){
 const dimension=world.getDimension('overworld'),at={x:8,y:80,z:8},storeAt={x:9,y:80,z:8};
 dimension.runCommand('tickingarea add circle 8 80 8 1 lv_clearing_loot true');
 await waitForBlocks(dimension,[at,storeAt],()=>new Promise(r=>system.runTimeout(r,10)));
 try{
  for(const mode of ['block','permutation'])for(const kind of ['stone','silk','insufficient']){
   await probe.case('clearing_loot_'+mode+'_'+kind,()=>{
    const block=dimension.getBlock(at),storeBlock=dimension.getBlock(storeAt);
    block.setType(kind==='stone'?'minecraft:stone':'minecraft:diamond_ore');storeBlock.setType('minecraft:barrel');
    const store=storeBlock.getComponent('minecraft:inventory')?.container;require(store,'Native collector absent');
    for(let n=0;n<store.size;n++)store.setItem(n,undefined);
    const tool=new ItemStack(kind==='insufficient'?'minecraft:wooden_pickaxe':'minecraft:diamond_pickaxe',1);
    const identity=probe.identity.probe_uuid+':'+mode+':'+kind;
    tool.nameTag='Owned clearing capability tool';tool.setLore([identity]);tool.setDynamicProperty('lv_probe:clearing_tool',identity);
    const durability=tool.getComponent('minecraft:durability');require(durability,'Native durability component absent');
    durability.damage=7; // Fixture initial wear only; no synthetic post-mine wear.
    if(kind==='silk')tool.getComponent('minecraft:enchantable').addEnchantment({type:EnchantmentTypes.get('silk_touch'),level:1});
    store.setItem(0,tool);
    const retained=store.getItem(0),before=observe(retained),source={type:block.typeId,states:block.permutation.getAllStates()};
    const manager=world.getLootTableManager();
    require(typeof manager.generateLootFromBlock==='function'&&typeof manager.generateLootFromBlockPermutation==='function','Required stable loot APIs unavailable');
    // Evaluate once. Returned native stacks stay detached and are NEVER credited,
    // spawned or replayed from a JSON description by this capability fixture.
    const loot=mode==='block'?manager.generateLootFromBlock(block,retained):manager.generateLootFromBlockPermutation(block.permutation,retained);
    if(kind==='insufficient')require(loot===undefined,'Insufficient real native tool must reject ore loot');
    else{
     require(Array.isArray(loot)&&loot.length>0,'Native loot unavailable for sufficient tool');
     require(loot.every(s=>s.amount>0),'Invalid native result stack');
     if(kind==='silk')require(loot.length===1&&loot[0].typeId===source.type,'Native Silk Touch did not retain ore');
    }
    require(JSON.stringify(observe(retained))===JSON.stringify(before),'Loot evaluation unexpectedly mutated detached native tool');
    require(JSON.stringify(observe(store.getItem(0)))===JSON.stringify(before),'Loot evaluation changed original stored native tool');
    require(block.typeId===source.type&&JSON.stringify(block.permutation.getAllStates())===JSON.stringify(source.states),'Loot evaluation mutated source');
    for(let n=1;n<store.size;n++)require(!store.getItem(n),'Loot evaluation unexpectedly credited collector');
    return {source,tool:before,toolAfter:observe(store.getItem(0)),result:loot===undefined?'insufficient':loot.map(observe),operation:identity,sourceRemoved:false,collectorCredited:false,physicalReceipt:false,restartQualified:false,scope:'Actual native loot API evaluation only; fixture labels and JSON are not physical provenance or a production journal'};
   });
  }
 }finally{
  // Only the two explicitly owned disposable fixture coordinates are cleaned.
  dimension.getBlock(at)?.setType('minecraft:air');dimension.getBlock(storeAt)?.setType('minecraft:air');
  dimension.runCommand('tickingarea remove lv_clearing_loot');
 }
}
