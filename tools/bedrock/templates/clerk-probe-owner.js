// A storage-item container is a borrowed native view. Keep the detached native
// ItemStack and its component together with it for the entire inspection.
// Never reconstruct contents or turn an invalid view/read into an empty slot.
export function clerkOwnedInventory(item){
 const component=item?.getComponent('minecraft:inventory'),container=component?.container;
 if(!item||!container||container.isValid!==true||!Number.isInteger(container.size)||container.size<4)throw Error('Delivered native bundle inventory is unavailable or too small');
 return {item,component,container};
}
