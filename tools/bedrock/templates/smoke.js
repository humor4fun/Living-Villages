import {ItemStack} from '@minecraft/server';
export async function run(probe) {
 await probe.case('stable_import',()=>{
  const item=new ItemStack('minecraft:paper',1);
  item.nameTag=probe.identity.probe_uuid;item.setLore(['owned native smoke']);
  item.setDynamicProperty('lv_probe:token',probe.identity.probe_uuid);
  const clone=item.clone();
  if(clone.nameTag!==item.nameTag||clone.getLore()[0]!==item.getLore()[0]||clone.getDynamicProperty('lv_probe:token')!==probe.identity.probe_uuid)throw Error('native clone metadata mismatch');
  return {typeId:clone.typeId,name:clone.nameTag,lore:clone.getLore(),token:clone.getDynamicProperty('lv_probe:token')};
 });
}
