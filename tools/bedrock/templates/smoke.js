import {itemSpecs,createItem,assertItem,rejectPaperProperty} from './item-metadata.js';
export async function run(probe) {
 const token=probe.identity.probe_uuid,[paperSpec,toolSpec]=itemSpecs(token);
 await probe.case('stable_import',()=>{
  const item=createItem(paperSpec),original=assertItem(item,paperSpec);
  return {original,clone:assertItem(item.clone(),paperSpec),scope:'minecraft:paper type/amount/name/lore clone only'};
 });
 await probe.case('stackable_property_rejection',()=>rejectPaperProperty(createItem(paperSpec),paperSpec,token));
 await probe.case('nonstackable_property_clone',()=>{
  const item=createItem(toolSpec),original=assertItem(item,toolSpec);
  return {original,clone:assertItem(item.clone(),toolSpec),scope:'minecraft:iron_pickaxe type/amount/name/lore/dynamic-property clone only'};
 });
}
