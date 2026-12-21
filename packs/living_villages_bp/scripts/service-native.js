import {requireTailorSeal,routeAuthority} from './tailor-delivery.js';
import {prepareTextile,recoverTextile,recoverTextileDelivery} from './tailor.js';
import {prepareBread,recoverBread} from "./baker-custody.js";
import {nativeCapacity} from "./storekeeper.js";
import {workerKey,workerDistance} from "./worker-catalog.js";
// Whole-stack native transfers support named/enchanted/custom items without
// decoding components. Unsupported native APIs fail before changing either slot.
export function createNativeServiceAdapter({stores,read,entity,locked=()=>false,ItemStack,loot,tailorTarget=()=>{throw Error("Tailor destination resolver unavailable");},tailorTravel=()=>{throw Error("Tailor route unavailable");},tailorReady=()=>{throw Error("Tailor context unavailable");},bakerReady=()=>{throw Error("Baker context unavailable");}}){
 const approvals=new Map();
 function approved(o){const approved=approvals.get(o.id),handle=approved?.handle;if(!handle||handle.isValid!==true||approved.authority!==routeAuthority(o)||read(o.destination)?.typeId!==approved.type||handle.size!==approved.size||stores.container(o.destination).size!==approved.size)throw Error('Reapprove the Tailor endpoint in Service orders after reload or container replacement');requireTailorSeal(handle,o.delivery);return handle;}
 function approve(o){if(!o.delivery)throw Error('Legacy local order has no certified destination');sites(o);tailorTarget(o);const handle=stores.container(o.destination);if(handle.isValid!==true)throw Error("Native endpoint handle identity unavailable; supplies untouched");requireTailorSeal(handle,o.delivery);approvals.set(o.id,{handle,authority:routeAuthority(o),type:read(o.destination).typeId,size:handle.size});}
 function sites(o){
  for(const at of [o.source,o.destination]){
   if(locked(at))throw Error("Store is recovering another operation");
   const block=read(at);if(!block)throw Error("Source or output store is unloaded");
   if(!["minecraft:chest","minecraft:trapped_chest","minecraft:barrel"].includes(block.typeId))throw Error("Storage equipment is missing or broken");
   const actor=entity(o.staff);if(!actor?.isValid||!["baker_bread","tailor_commission"].includes(o.service)&&workerDistance(actor.location,at)>8)throw Error("Assigned staff must be within eight blocks of both stores");
   const accessible=[[1,0],[-1,0],[0,1],[0,-1]].some(([x,z])=>{const p={x:at.x+x,y:at.y,z:at.z+z};return read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&read({...p,y:p.y-1})?.isSolid;});
   if(!accessible)throw Error("Store needs a clear standing space");
  }
 }
 function prepare(o){
  sites(o);
  const from=stores.container(o.source),to=o.delivery&&!o.cancelRequested?approved(o):stores.container(o.destination);
  if(workerKey(o.source)===workerKey(o.destination)||from===to||
   from.size>27&&Math.abs(o.source.x-o.destination.x)+Math.abs(o.source.y-o.destination.y)+Math.abs(o.source.z-o.destination.z)===1)throw Error("Choose separate stores; double-chest halves share one inventory");
  if(o.slot>=from.size||!from.getItem(o.slot))throw Error("Missing input: selected source slot is empty");
  if(o.service==='storekeeper_sort'){
   const item=from.getItem(o.slot);
   if(typeof from.transferItem!=='function'||nativeCapacity(to,item)<item.amount)throw Error('Full output or native merging unavailable; supplies remain in source');
   return {reservation:{slot:0},commit(){
    const current=from.getItem(o.slot);
    if(!current||current.typeId!==item.typeId||current.amount!==item.amount||nativeCapacity(to,current)<current.amount)throw Error('Stock changed before native handoff');
    const remainder=from.transferItem(o.slot,to);if(remainder||from.getItem(o.slot))throw Error('Native handoff incomplete; inspect real stores before replanning');
   }};
  }
  let slot=-1;for(let n=0;n<to.size;n++)if(!to.getItem(n)){slot=n;break;}
  if(slot<0)throw Error("Output storage is full; needs an empty slot");
  if(o.service==="tailor_commission"){
   if(o.delivery){tailorTarget(o);requireTailorSeal(to,o.delivery);const bag=stores.container({entity:o.staff});if(typeof bag.moveItem!=="function"||!Array.from({length:bag.size},(_,n)=>bag.getItem(n)).some(i=>!i))throw Error("Tailor needs an empty native inventory slot for the delivery carrier");}
   const attend=()=>{tailorReady(o);if((o.delivery?[o.source]:[o.source,o.destination]).some(p=>workerDistance(entity(o.staff).location,p)>8))throw Error("Keep Tailor stores within eight blocks of the loom");};
   return {...prepareTextile({o,from,to,slot,ItemStack,loot,ready:attend}),attend};
  }
  if(o.service==="baker_bread"){
   const attend=()=>{bakerReady(o);const actor=entity(o.staff);if([o.source,o.destination].some(p=>workerDistance(actor.location,p)>8))throw Error("Keep bakery stores within eight blocks of the Baker workstation");};
   return {...prepareBread({o,from,to,slot,ItemStack,ready:attend}),attend};
  }
  if(typeof from.moveItem!=="function")throw Error("Native whole-stack custody unsupported; original item remains in source");
  return {reservation:{slot},commit(){
   // Synchronous engine call retains all native data, including unknown components.
   // Never replace this with typeId/count reconstruction or a replay on restart.
   if(to.getItem(slot)||!from.getItem(o.slot))throw Error("Reserved storage changed");
   from.moveItem(o.slot,slot,to);
  }};
 }
 return {prepare,approve,release:id=>approvals.delete(id),recover(o){
  if(!["baker_bread","tailor_commission"].includes(o.service)||o.bedrockCustody!==2)throw Error("Legacy handoff has no native bundle custody; preserve records and inspect stores");
  const from=stores.container(o.source),to=o.delivery&&!o.cancelRequested?approved(o):stores.container(o.destination);
  if(o.service==="tailor_commission"&&o.delivery)return recoverTextileDelivery(o,{from,to,carry:stores.container({entity:o.staff}),travel:at=>tailorTravel(o,at),validate:()=>{sites(o);tailorTarget(o);}});
  if(o.service==="tailor_commission")return recoverTextile(o,{from,to,validate:()=>{sites(o);tailorReady(o);if([o.source,o.destination].some(p=>workerDistance(entity(o.staff).location,p)>8))throw Error("Keep Tailor stores within eight blocks of the loom");}});
  return recoverBread(o,{from,to,validate:()=>{sites(o);bakerReady(o);}});
 }};
}
