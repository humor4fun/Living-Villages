import {world,system,ItemStack} from '@minecraft/server';
export async function run(probe) {
 const wait=()=>new Promise(resolve=>system.runTimeout(resolve,10));
 const key='lv_probe:checkpoint',token=probe.identity.probe_uuid;
 const snapshot=item=>({typeId:item.typeId,amount:item.amount,name:item.nameTag,lore:item.getLore(),token:item.getDynamicProperty('lv_probe:token')});
 if(probe.phase==='initial')await probe.case('metadata_checkpoint',async()=>{
  if(world.getDynamicProperty(key)!==undefined)throw Error('world already has checkpoint');
  const item=new ItemStack('minecraft:paper',1);item.nameTag=token;item.setLore(['restart metadata',token]);item.setDynamicProperty('lv_probe:token',token);
  const saved=snapshot(item);
  // Entity inventory persists the actual native ItemStack, not a JSON reconstruction.
  const dimension=world.getDimension('overworld');
  dimension.runCommand('tickingarea add circle 0 80 0 1 lv_probe_fixture true');
  let floor;
  for(let i=0;i<80&&!floor;i++){await wait();try{floor=dimension.getBlock({x:0,y:79,z:0});}catch{}}
  if(!floor)throw Error('required private fixture chunk did not load');
  for(let x=-1;x<=1;x++)for(let z=-1;z<=1;z++)dimension.getBlock({x,y:79,z}).setType('minecraft:stone');
  const entity=dimension.spawnEntity('minecraft:chest_minecart',{x:0.5,y:80,z:0.5});
  const container=entity.getComponent('minecraft:inventory')?.container;
  if(!container)throw Error('required native entity container unavailable');
  container.setItem(0,item);
  world.setDynamicProperty(key,JSON.stringify({token,entity:entity.id,saved}));
  return {entity:entity.id,saved};
 });
 else await probe.case('metadata_reload',async()=>{
  const checkpoint=JSON.parse(world.getDynamicProperty(key));
  if(checkpoint.token!==token)throw Error('wrong persisted probe token');
  let entity;
  for(let i=0;i<80&&!entity;i++){await wait();entity=world.getEntity(checkpoint.entity);}
  const item=entity?.getComponent('minecraft:inventory')?.container?.getItem(0);
  if(!item||JSON.stringify(snapshot(item))!==JSON.stringify(checkpoint.saved))throw Error('persisted native metadata differs');
  return {entity:entity.id,before:checkpoint.saved,after:snapshot(item)};
 });
}
