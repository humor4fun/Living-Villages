import {ItemStack} from '@minecraft/server';
export const PROPERTY='lv_probe:token';
// Exact String(error) captured on BDS1.26.71.1 / declared stable server API2.9.
// A different error or an unexpectedly successful setter must fail this control.
export const PAPER_SETTER_ERROR='UnsupportedFunctionalityError: Unsupported functionality: Cannot set dynamic properties on stackable items.';
export function itemSpecs(token) {
 return [
  {slot:0,property:false,metadata:{typeId:'minecraft:paper',amount:1,name:'LV267 paper '+token,lore:['owned stackable metadata',token]}},
  {slot:1,property:true,metadata:{typeId:'minecraft:iron_pickaxe',amount:1,name:'LV267 tool '+token,lore:['owned nonstackable metadata',token],token}}
 ];
}
export function snapshot(item,property) {
 const result={typeId:item.typeId,amount:item.amount,name:item.nameTag,lore:item.getLore()};
 // Paper's tested contract is name/lore only; never invoke a property getter to
 // manufacture an assertion about unsupported stackable property storage.
 if(property)result.token=item.getDynamicProperty(PROPERTY);
 return result;
}
export function assertItem(item,spec) {
 if(!item)throw Error('required native item missing from slot '+spec.slot);
 if(spec.property?item.maxAmount!==1:!(item.maxAmount>1))throw Error('unexpected native stackability in slot '+spec.slot);
 const actual=snapshot(item,spec.property);
 if(JSON.stringify(actual)!==JSON.stringify(spec.metadata))throw Error('native item metadata mismatch in slot '+spec.slot);
 return actual;
}
export function createItem(spec) {
 const item=new ItemStack(spec.metadata.typeId,spec.metadata.amount);
 item.nameTag=spec.metadata.name;item.setLore(spec.metadata.lore);
 if(spec.property)item.setDynamicProperty(PROPERTY,spec.metadata.token);
 assertItem(item,spec);
 return item;
}
export function rejectPaperProperty(item,spec,token) {
 const before=assertItem(item,spec);
 let rejection;
 try {item.setDynamicProperty(PROPERTY,token);}
 catch(error) {
  if(String(error)!==PAPER_SETTER_ERROR)throw error;
  rejection=String(error);
 }
 if(!rejection)throw Error('expected paper dynamic-property setter rejection was absent');
 return {before,after:assertItem(item,spec),rejection,scope:'paper setter rejection only; no universal item capability claim'};
}
export function assertInventory(container,specs) {
 if(!container||!Number.isInteger(container.size)||container.size<2)throw Error('required two-slot native inventory unavailable');
 return specs.map(spec=>({slot:spec.slot,metadata:assertItem(container.getItem(spec.slot),spec)}));
}
