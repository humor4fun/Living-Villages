import {housingSlots} from './housing.js';
import {workplacesFor} from './jobs.js';
import {workerItem} from './worker-stores.js';
import {workerDistance} from './worker-catalog.js';

// A direct crafting recipe: no fuel, flour, eggs or milk are accepted/substituted.
// Native copies preserve the unconsumed remainder; no personal item is reconstructed.
export function prepareBread({o,from,to,slot,ItemStack,ready}){
 const input=()=>{
  const item=from.getItem(o.slot),plain=workerItem(item,ItemStack);
  if(!plain||plain.typeId!=='minecraft:wheat'||plain.amount<3)throw Error('Bread needs 3 plain wheat in the selected ingredient slot');
  return item;
 };
 input();
 return {reservation:{slot},commit(){
  ready();const item=input();if(to.getItem(slot))throw Error('Bread output slot changed; clear an empty slot');
  const remainder=item.amount>3?item.clone():undefined;if(remainder)remainder.amount=item.amount-3;
  // Prepared intent is persisted by ServiceOrders BEFORE these synchronous calls.
  // Debit first; any exception/uncertain restart pauses forever, never recreates food.
  from.setItem(o.slot,remainder);
  to.setItem(slot,new ItemStack('minecraft:bread',1));
 }};
}

export function bakerContext({v,r,actor,read,job,go,now}){
 if(r?.role!=='baker'||!r.home||!r.work)throw Error('Assign a housed Baker to a bakery workplace');
 const home=housingSlots(v.completed).find(h=>h.building===r.home.building&&String(h.bed)===String(r.home.bed));
 const bed=home&&{x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};
 if(!bed||read(bed)?.typeId!=='minecraft:bed'||read({...bed,z:bed.z+1})?.typeId!=='minecraft:bed')throw Error('Restore/load the Baker home bed');
 const b=v.completed.find(b=>b.id==='bakery'&&`${b.id}:${b.variant}`===r.work.building);
 const station=b&&workplacesFor(b).find(s=>s.role==='baker'&&String(s.slot)===String(r.work.slot));
 if(!station)throw Error('Assign the Baker to a completed bakery workstation');
 const at={x:b.origin.x+station.station.x,y:b.origin.y+station.station.y,z:b.origin.z+station.station.z};
 if(read(at)?.typeId!==station.stationType)throw Error('Restore/load the assigned bakery workstation');
 const stand={x:b.origin.x+station.x,y:b.origin.y+station.y,z:b.origin.z+station.z};
 if(!read(stand)?.isAir||!read({...stand,y:stand.y+1})?.isAir||!read({...stand,y:stand.y-1})?.isSolid)throw Error('Clear the bakery workstation standing space');
 // Readiness first checks ingredients and output in the adapter. Only then walk.
 if(workerDistance(actor.location,stand)>3){go(job,actor,stand,now);throw Error('Baker walking to the reserved bread workstation');}
 return at;
}
