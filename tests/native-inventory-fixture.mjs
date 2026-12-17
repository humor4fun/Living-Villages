// An engine-port fixture: setItem and moveItem each expose before/after native
// boundaries. moveItem moves the actual native stack as ONE ownership action,
// rather than emulating it as two independently failing script setItem calls.
export function nativeInventory(r,inv,label){
 if(inv.nativePort)return inv;
 const get=inv.getItem.bind(inv),write=inv.setItem.bind(inv);
 function raw(slot,item){const fail=r.failContainerAt;r.failContainerAt=-1;try{write(slot,item);}finally{r.failContainerAt=fail;}}
 function boundary(name,after){r.nativeHook?.({name,label,after,inventory:inv});}
 Object.assign(inv,{nativePort:true,nativeWrite:raw,setItem(slot,item){boundary('setItem',false);raw(slot,item);boundary('setItem',true);},moveItem(slot,targetSlot,to){
  boundary('moveItem',false);const item=get(slot);if(!item)return;
  if(to.getItem(targetSlot))throw Error('Occupied native destination');
  if(!to.nativeWrite)throw Error('Fixture destination must expose native engine storage');
  to.nativeWrite(targetSlot,item);raw(slot,undefined);boundary('moveItem',true);
 }});
 return inv;
}
