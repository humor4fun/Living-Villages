// Native Bedrock development harness ONLY. Not imported by the behavior pack.
// Requires an explicitly admitted throwaway native world and an actual player
// holding the test tool. It records observations; it supplies no production adapter.
const point=p=>p&&['x','y','z'].every(k=>Number.isInteger(p[k]));
const stack=s=>s?{typeId:s.typeId,amount:s.amount,name:s.nameTag,lore:s.getLore(),
 damage:s.getComponent('minecraft:durability')?.damage,
 enchantments:s.getComponent('minecraft:enchantable')?.getEnchantments().map(e=>[e.type.id,e.level]),
 properties:s.getDynamicPropertyIds?.().map(k=>[k,s.getDynamicProperty(k)])}:null;
export function snapshot({dimension,player,source,collector}){
 const block=dimension.getBlock(source),inventory=player.getComponent('minecraft:inventory')?.container;
 return {source:{typeId:block.typeId,states:block.permutation.getAllStates()},tool:stack(inventory?.getItem(player.selectedSlotIndex)),
  collector:collector?Array.from({length:collector.size},(_,n)=>stack(collector.getItem(n))):null,
  nearbyItems:dimension.getEntities({type:'minecraft:item',location:source,maxDistance:8}).map(e=>({id:e.id,stack:stack(e.getComponent('minecraft:item')?.itemStack)}))};
}
export async function probe({dimension,player,system,source,collector,mode,emit}){
 if(!point(source)||!['loot-mine','setblock-destroy'].includes(mode)||typeof emit!=='function')throw Error('Explicit native probe coordinates, mode and evidence sink required');
 const api={dimension,player,source,collector};const record=(phase,extra={})=>emit({phase,mode,...extra,observed:snapshot(api),scope:'native semantics probe; no durability/provenance certification'});
 record('before');
 const xyz=`${source.x} ${source.y} ${source.z}`;
 // Actual player's held native tool supplies command context. No synthetic wear,
 // type/count loot reconstruction, copied item-entity collection or simulated player.
 const command=mode==='loot-mine'?`loot spawn ${xyz} mine ${xyz} mainhand`:`setblock ${xyz} air destroy`;
 let result;try{result=player.runCommand(command);}catch(error){record('command-error',{command,error:String(error)});return;}
 record('command-return',{command,result});
 for(const ticks of [1,20]){await new Promise(resolve=>system.runTimeout(resolve,ticks));record('after-'+ticks+'-ticks');}
 // A real hopper/player must collect through the engine. The harness never removes
 // an item entity or constructs a replacement stack to simulate collection.
}
