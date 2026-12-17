// One synchronous native move, never JSON reconstruction or clone+delete.
// Private custody primitive ONLY: callers must own both inventories exclusively.
// Success is live movement, NOT checked persistence/payment/refund authority.
// A native exception may follow a completed move. Never retry blindly or roll
// back over a foreign item; retain the inventories for journal reconciliation.
const busy=new WeakSet();
function slot(container,index){
 if(!container||container.isValid===false||!Number.isSafeInteger(container.size)||container.size<1||container.size>256||
  !Number.isSafeInteger(index)||index<0||index>=container.size||typeof container.getItem!=='function')
  throw Error('Private native custody inventory unavailable or slot invalid');
}
export function movePrivateMoatVessel(source,from,target,to,mode){
 if(!['water','lava'].includes(mode))throw Error('Filled water/lava vessel required');
 slot(source,from);slot(target,to);
 if(source===target)throw Error('Distinct private native inventories required');
 if(busy.has(source)||busy.has(target))throw Error('Private native custody already moving');
 if(typeof source.moveItem!=='function')throw Error('Native Container.moveItem required');
 busy.add(source);busy.add(target);
 try{
  const item=source.getItem(from);
  if(item?.typeId!==`minecraft:${mode}_bucket`||item.amount!==1||item.maxAmount!==1)
   throw Error('Private custody source is not one original filled vessel');
  if(target.getItem(to))throw Error('Private custody destination occupied; preserve foreign item');
  // Native move owns item components, including components we cannot enumerate.
  // No empty bucket is issued and nothing is recreated from the readback.
  source.moveItem(from,to,target);
  const remaining=source.getItem(from),retained=target.getItem(to);
  if(remaining||retained?.typeId!==item.typeId||retained.amount!==1||retained.maxAmount!==1)
   throw Error('Native custody move uncertain; reconcile source and destination before any further action');
  return {sourceSlot:from,targetSlot:to,mode,status:'native-live-moved-uncommitted'};
 }finally{busy.delete(source);busy.delete(target);}
}
