import {world,system} from '@minecraft/server';
import {itemSpecs,createItem,assertInventory} from './item-metadata.js';
import {waitForBlocks} from './fixture-blocks.js';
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
  // Keep the complete floor inside chunk (0,0), and still validate every
  // needed block: even the center being available is not a readiness proof.
  dimension.runCommand('tickingarea add circle 8 80 8 1 lv_probe_fixture true');
  const positions=[];
  for(let x=7;x<=9;x++)for(let z=7;z<=9;z++)positions.push({x,y:79,z});
  const floor=await waitForBlocks(dimension,positions,wait);
  for(const {block} of floor)block.setType('minecraft:stone');
  const entity=dimension.spawnEntity('minecraft:chest_minecart',{x:8.5,y:80,z:8.5});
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
