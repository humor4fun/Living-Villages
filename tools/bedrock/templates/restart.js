import {world,system} from '@minecraft/server';
import {itemSpecs,createItem,assertInventory} from './item-metadata.js';
export async function run(probe) {
 const wait=()=>new Promise(resolve=>system.runTimeout(resolve,10));
 const key='lv_probe:checkpoint',token=probe.identity.probe_uuid,specs=itemSpecs(token);
 const expected=specs.map(spec=>({slot:spec.slot,metadata:spec.metadata}));
 if(probe.phase==='initial')await probe.case('metadata_checkpoint',async()=>{
  if(world.getDynamicProperty(key)!==undefined)throw Error('world already has checkpoint');
  const items=specs.map(createItem);
  // Persist both actual native ItemStacks. JSON records expectations and the
  // native entity identity only; reload never constructs replacement items.
  const dimension=world.getDimension('overworld');
  dimension.runCommand('tickingarea add circle 0 80 0 1 lv_probe_fixture true');
  let floor;
  for(let i=0;i<80&&!floor;i++){await wait();floor=dimension.getBlock({x:0,y:79,z:0});}
  if(!floor)throw Error('required private fixture chunk did not load');
  for(let x=-1;x<=1;x++)for(let z=-1;z<=1;z++)dimension.getBlock({x,y:79,z}).setType('minecraft:stone');
  const entity=dimension.spawnEntity('minecraft:chest_minecart',{x:0.5,y:80,z:0.5});
  const container=entity.getComponent('minecraft:inventory')?.container;
  if(!container||!Number.isInteger(container.size)||container.size<2)throw Error('required two-slot native inventory unavailable');
  specs.forEach((spec,index)=>container.setItem(spec.slot,items[index]));
  const saved=assertInventory(container,specs);
  world.setDynamicProperty(key,JSON.stringify({schema:2,token,entity:entity.id,saved}));
  return {entity:entity.id,saved,scope:'paper name/lore and iron_pickaxe name/lore/property in actual entity inventory'};
 });
 else await probe.case('metadata_reload',async()=>{
  const checkpoint=JSON.parse(world.getDynamicProperty(key));
  if(checkpoint?.schema!==2||checkpoint.token!==token||typeof checkpoint.entity!=='string'||!checkpoint.entity||JSON.stringify(checkpoint.saved)!==JSON.stringify(expected))throw Error('wrong persisted probe checkpoint');
  let entity;
  for(let i=0;i<80&&!entity;i++){await wait();entity=world.getEntity(checkpoint.entity);}
  const container=entity?.getComponent('minecraft:inventory')?.container;
  const after=assertInventory(container,specs);
  if(JSON.stringify(after)!==JSON.stringify(checkpoint.saved))throw Error('persisted native metadata differs');
  return {entity:entity.id,before:checkpoint.saved,after,scope:'same-world actual paper and iron_pickaxe reload only'};
 });
}
