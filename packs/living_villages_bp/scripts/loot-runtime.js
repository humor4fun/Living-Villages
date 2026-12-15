import {designMetadata} from "./design-metadata.js";
import {roomLoot} from "./room-loot.js";
export function* stockBuilding({village,building,dimension,ItemStack,save}) {
  if(![1,2,3].includes(building.decorVersion))return;
  const plan=designMetadata(building.id,building.variant,building.palette,building.layoutSeed ?? 0,building.decorVersion);
  building.stocked ??= [];
  for(const chest of plan.containers) {
    if(building.stocked.includes(chest.key))continue;
    const location={x:building.origin.x+chest.x,y:building.origin.y+chest.y,z:building.origin.z+chest.z};
    let block;try {block=dimension.getBlock(location);}catch {continue;}
    if(!block)continue;
    // Claim before writing items. Reloads never refill a looted or broken chest.
    const inventory=block.typeId==="minecraft:chest" ? block.getComponent("minecraft:inventory")?.container : undefined;
    if(block.typeId==="minecraft:chest" && !inventory)continue;
    const occupied=inventory && Array.from({length:inventory.size},(_,i)=>inventory.getItem(i)).some(Boolean);
    const previous=building.stocked;building.stocked=[...previous,chest.key];
    try {save();}catch(error){building.stocked=previous;throw error;}
    if(!inventory || occupied){yield;continue;} // Preserve all player-stored items.
    const items=roomLoot(building,chest,village.id);
    try {items.forEach((item,i)=>inventory.setItem(i,new ItemStack(item.typeId,item.amount)));}
    catch(error) {
      // No player input interleaves this synchronous container operation.
      for(let i=0;i<items.length;i++)inventory.setItem(i,undefined);
      building.stocked=previous;save();throw error;
    }
    yield;
  }
}
