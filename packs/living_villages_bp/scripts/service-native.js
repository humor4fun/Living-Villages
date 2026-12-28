import {CLERK_COPY,prepareCopy,recoverCopy} from './clerk.js';
import {requireTailorSeal,routeAuthority} from './tailor-delivery.js';
import {prepareTextile,recoverTextile,recoverTextileDelivery} from './tailor.js';
import {prepareHerbal,recoverHerbal,herbalService} from './herbalist.js';
import {bakeryBatch,bakerOrder} from './bakery-recipes.js';
import {prepareBakery,recoverBakery} from './bakery-custody.js';
import {PROCESSING,millingReady,processingStock} from './miller-plan.js';
import {workerItem} from './worker-stores.js';
const nativeRecipe=id=>!!PROCESSING[id]||bakerOrder(id)||herbalService(id)||id==='tailor_commission';

import {prepareBread,recoverBread} from "./baker-custody.js";
import {nativeCapacity} from "./storekeeper.js";
import {workerKey,workerDistance} from "./worker-catalog.js";
import {hasStandingSupport} from './block-support.js';
// Whole-stack native transfers support named/enchanted/custom items without
// decoding components. Unsupported native APIs fail before changing either slot.
export function createNativeServiceAdapter({stores,read,entity,locked=()=>false,ItemStack,clerkReady=()=>{throw Error("Town Clerk desk unavailable");},loot,tailorTarget=()=>{throw Error("Tailor destination resolver unavailable");},tailorTravel=()=>{throw Error("Tailor route unavailable");},tailorReady=()=>{throw Error("Tailor context unavailable");},herbalReady=()=>{throw Error("Herbalist context unavailable");},millerReady=()=>{throw Error("Miller context unavailable");},bakerReady=()=>{throw Error("Baker context unavailable");}}){
 const approvals=new Map();
 function approved(o){const approved=approvals.get(o.id),handle=approved?.handle;if(!handle||handle.isValid!==true||approved.authority!==routeAuthority(o)||read(o.destination)?.typeId!==approved.type||handle.size!==approved.size||stores.container(o.destination).size!==approved.size)throw Error('Reapprove the Tailor endpoint in Service orders after reload or container replacement');requireTailorSeal(handle,o.delivery);return handle;}
 function approve(o){if(!o.delivery)throw Error('Legacy local order has no certified destination');sites(o);tailorTarget(o);const handle=stores.container(o.destination);if(handle.isValid!==true)throw Error("Native endpoint handle identity unavailable; supplies untouched");requireTailorSeal(handle,o.delivery);approvals.set(o.id,{handle,authority:routeAuthority(o),type:read(o.destination).typeId,size:handle.size});}

 function sites(o){
  for(const at of [o.source,o.destination]){
   if(locked(at))throw Error("Store is recovering another operation");
   const block=read(at);if(!block)throw Error("Source or output store is unloaded");
   if(!["minecraft:chest","minecraft:trapped_chest","minecraft:barrel"].includes(block.typeId))throw Error("Storage equipment is missing or broken");
   const actor=entity(o.staff);if(!actor?.isValid||!nativeRecipe(o.service)&&workerDistance(actor.location,at)>8)throw Error("Assigned staff must be within eight blocks of both stores");
   const accessible=[[1,0],[-1,0],[0,1],[0,-1]].some(([x,z])=>{const p={x:at.x+x,y:at.y,z:at.z+z};return read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&hasStandingSupport(read({...p,y:p.y-1}));});
   if(!accessible)throw Error("Store needs a clear standing space");
  }
 }
 function prepare(o,custody,{reportOnly=false}={}){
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
  if(o.service===CLERK_COPY)return prepareCopy({o,from,to,slot,ItemStack,ready:()=>{sites(o);clerkReady(o);}});
  if(o.service==="tailor_commission"){
   if(o.delivery){tailorTarget(o);requireTailorSeal(to,o.delivery);const bag=stores.container({entity:o.staff});if(typeof bag.moveItem!=="function"||!Array.from({length:bag.size},(_,n)=>bag.getItem(n)).some(i=>!i))throw Error("Tailor needs an empty native inventory slot for the delivery carrier");}
   const attend=()=>{tailorReady(o,{reportOnly});if((o.delivery?[o.source]:[o.source,o.destination]).some(p=>workerDistance(entity(o.staff).location,p)>8))throw Error("Keep Tailor stores within eight blocks of the loom");};
   return {...prepareTextile({o,from,to,slot,ItemStack,loot,ready:attend}),attend};
  }
  if(herbalService(o.service))return prepareHerbal({o,from,to,slot,ItemStack,ready:()=>{sites(o);herbalReady(o,{reportOnly});}});
  if(nativeRecipe(o.service)){
   const attend=()=>{(o.service==='miller_flour'?millerReady:bakerReady)(o,{reportOnly});if(o.service==='miller_flour')millingReady(processingStock([from,to],ItemStack,workerItem),o);const actor=entity(o.staff);if([o.source,o.destination].some(p=>workerDistance(actor.location,p)>8))throw Error("Keep bakery stores within eight blocks of the Baker workstation");};
   return {...(bakeryBatch(o.service)?prepareBakery:prepareBread)({o,from,to,slot,ItemStack,ready:attend,custody}),attend};

  }
  if(typeof from.moveItem!=="function")throw Error("Native whole-stack custody unsupported; original item remains in source");
  return {reservation:{slot},commit(){
   // Synchronous engine call retains all native data, including unknown components.
   // Never replace this with typeId/count reconstruction or a replay on restart.
   if(to.getItem(slot)||!from.getItem(o.slot))throw Error("Reserved storage changed");
   from.moveItem(o.slot,slot,to);
  }};
 }
 return {prepare,inspect(o){sites(o);const to=stores.container(o.destination);if(o.service===CLERK_COPY){for(let n=0;n<to.size;n++)if(to.getItem(n)?.getDynamicProperty("living_villages:clerk_copy")===o.id)return;}for(let n=0;n<to.size;n++)if(!to.getItem(n))return;throw Error("Clear one slot in the linked output store");},approve,release:id=>approvals.delete(id),sameOutput(a,b){
  // Conservatively include restorable double-chest neighbours even while split,
  // destroyed or unloaded. The saved prepared intent survives native bundle moves/reload.
  return a.y===b.y&&Math.abs(a.x-b.x)+Math.abs(a.z-b.z)<=1;
 },recover(o,custody){
  if(o.service===CLERK_COPY&&o.bedrockCustody===2)return recoverCopy(o,{from:stores.container(o.source),to:stores.container(o.destination),validate:()=>{sites(o);clerkReady(o);}});
  if(herbalService(o.service)&&o.bedrockCustody===2)return recoverHerbal(o,{from:stores.container(o.source),to:stores.container(o.destination),validate:()=>{sites(o);herbalReady(o);}});
  if(!nativeRecipe(o.service)||o.bedrockCustody!==2)throw Error("Legacy handoff has no native bundle custody; preserve records and inspect stores");
  const from=stores.container(o.source),to=o.delivery&&!o.cancelRequested?approved(o):stores.container(o.destination);
  if(o.service==="tailor_commission"&&o.delivery)return recoverTextileDelivery(o,{from,to,carry:stores.container({entity:o.staff}),travel:at=>tailorTravel(o,at),validate:()=>{sites(o);tailorTarget(o);}});
  if(o.service==="tailor_commission")return recoverTextile(o,{from,to,validate:()=>{sites(o);tailorReady(o);if([o.source,o.destination].some(p=>workerDistance(entity(o.staff).location,p)>8))throw Error("Keep Tailor stores within eight blocks of the loom");}});
  return bakeryBatch(o.service)?recoverBakery(o,{from,to,ItemStack,custody,ready:()=>{sites(o);bakerReady(o);if([o.source,o.destination].some(p=>workerDistance(entity(o.staff).location,p)>8))throw Error("Keep bakery stores within eight blocks of attended Baker");}}):recoverBread(o,{from,to,validate:()=>{sites(o);(o.service==='miller_flour'?millerReady:bakerReady)(o);if([o.source,o.destination].some(p=>workerDistance(entity(o.staff).location,p)>8))throw Error('Keep stores within eight blocks of attended processing station');}});

 }};
}
