// Same-world move interruption primitive using actual native inventory owners.
// Not a private-carrier pickup or production Rancher qualification.
import {world,system,ItemStack} from '@minecraft/server';
import {waitForBlocks} from './fixture-blocks.js';
const key='lv_probe:rancher_custody',property='lv_probe:tool';
const wait=()=>new Promise(resolve=>system.runTimeout(resolve,10));
export function verifyTool(item,token) {
 if(!item||item.typeId!=='minecraft:shears'||item.amount!==1||item.nameTag!=='Rancher '+token||JSON.stringify(item.getLore())!==JSON.stringify(['original supplied native tool',token])||item.getDynamicProperty(property)!==token||item.getComponent('minecraft:durability')?.damage!==17)throw Error('actual native tool metadata/durability mismatch');
 return {type:item.typeId,amount:item.amount,name:item.nameTag,lore:item.getLore(),property:item.getDynamicProperty(property),damage:item.getComponent('minecraft:durability').damage};
}
function inv(entity){const c=entity?.getComponent('minecraft:inventory')?.container;if(!c||c.size<2)throw Error('original native inventory owner unavailable');return c;}
export async function run(probe){
 const token=probe.identity.probe_uuid;
 if(probe.phase==='initial')await probe.case('rancher_move_checkpoint',async()=>{
  if(world.getDynamicProperty(key)!==undefined)throw Error('existing custody checkpoint');
  const d=world.getDimension('overworld');d.runCommand('tickingarea add circle 8 80 8 1 lv_probe_fixture true');
  const floor=await waitForBlocks(d,[{x:8,y:79,z:8},{x:9,y:79,z:8}],wait);for(const row of floor)row.block.setType('minecraft:stone');
  const source=d.spawnEntity('minecraft:chest_minecart',{x:8.5,y:80,z:8.5}),recipient=d.spawnEntity('minecraft:chest_minecart',{x:9.5,y:80,z:8.5}),a=inv(source),b=inv(recipient);
  const item=new ItemStack('minecraft:shears');item.nameTag='Rancher '+token;item.setLore(['original supplied native tool',token]);item.setDynamicProperty(property,token);item.getComponent('minecraft:durability').damage=17;a.setItem(0,item);
  for(let slot=0;slot<b.size;slot++)b.setItem(slot,new ItemStack('minecraft:stone',64));
  verifyTool(a.getItem(0),token);b.setItem(0,undefined);
  // Persist an intent BEFORE move; deliberately leave it unsettled on clean stop.
  world.setDynamicProperty(key,JSON.stringify({schema:1,token,source:source.id,recipient:recipient.id,phase:'moving'}));
  a.moveItem(0,0,b);if(a.getItem(0))throw Error('native move retained source copy');
  return {source:source.id,recipient:recipient.id,actual:verifyTool(b.getItem(0),token),phase:'moving'};
 });
 else await probe.case('rancher_move_reload',async()=>{
  const row=JSON.parse(world.getDynamicProperty(key));if(row?.schema!==1||row.token!==token||row.phase!=='moving')throw Error('wrong original intent');
  let source,recipient;for(let n=0;n<80&&(!source||!recipient);n++){await wait();source=world.getEntity(row.source);recipient=world.getEntity(row.recipient);}
  const a=inv(source),b=inv(recipient);if(a.getItem(0))throw Error('source duplicate after restart');const actual=verifyTool(b.getItem(0),token);
  for(let slot=1;slot<b.size;slot++){const s=b.getItem(slot);if(s?.typeId!=='minecraft:stone'||s.amount!==64)throw Error('recipient capacity sentinel changed');}
  // Recovery recognizes actual recipient ownership, never reconstructs or repeats.
  world.setDynamicProperty(key,JSON.stringify({...row,phase:'delivered'}));
  if(a.getItem(0))throw Error('settling intent copied source');verifyTool(b.getItem(0),token);
  return {source:source.id,recipient:recipient.id,actual,phase:'delivered',scope:'clean same-world native move/journal primitive only; no crash-atomicity/private-pickup proof'};
 });
}
