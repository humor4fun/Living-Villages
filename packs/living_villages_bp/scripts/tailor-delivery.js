import {designMetadata} from './design-metadata.js';
import {workerDistance,workerKey} from './worker-catalog.js';
import {hasStandingSupport} from './block-support.js';
export const TAILOR_SEAL='living_villages:tailor_destination';
export const TAILOR_ROUTE='living_villages:tailor_route';
const buildingKey=b=>`${b.id}:${b.variant}@${b.origin.x},${b.origin.y},${b.origin.z}`;
// Destinations are real catalogued containers, not inferred future consumers.
export function tailorDestinations(v,links=[]){
 if(!v?.completed)throw Error('Original delivery settlement is unavailable');
 return v.completed.flatMap(b=>{
  const m=designMetadata(b.id,b.variant,b.palette,b.layoutSeed??0,b.decorVersion??0);
  const kinds=['commission',...(m.beds.length?['housing']:[]),...(b.id==='doctor'?['clinic']:[])];
  const points=m.containers.map(c=>({x:b.origin.x+c.x,y:b.origin.y+c.y,z:b.origin.z+c.z}));
  for(const at of [...links].sort((a,b)=>workerKey(a).localeCompare(workerKey(b))))if(at.x>=b.origin.x&&at.x<b.origin.x+m.width&&at.z>=b.origin.z&&at.z<b.origin.z+m.depth&&at.y>=b.origin.y&&at.y<b.origin.y+m.height&&!points.some(p=>workerKey(p)===workerKey(at)))points.push({...at});
  return points.flatMap((at,index)=>kinds.map(kind=>({kind,building:buildingKey(b),index,at})));
 });
}
export function validateTailorDelivery(d){
 if(!d||!['housing','clinic','commission'].includes(d.kind)||typeof d.building!=='string'||d.building.length>160||!Number.isInteger(d.index)||d.index<0||!d.at||![d.at.x,d.at.y,d.at.z].every(Number.isSafeInteger)||typeof d.seal!=='string'||!/^[-\w:]{1,100}$/.test(d.seal))throw Error('Invalid Tailor delivery destination; preserve order and native carrier');
 return d;
}
export const routeAuthority=o=>JSON.stringify({staff:o.staff,source:o.source,destination:validateTailorDelivery(o.delivery)});
export function resolveTailorDelivery(v,o,links=[]){
 const d=validateTailorDelivery(o.delivery);
 if(workerKey(d.at)!==workerKey(o.destination)||!tailorDestinations(v,links).some(t=>t.kind===d.kind&&t.building===d.building&&t.index===d.index&&workerKey(t.at)===workerKey(d.at)))throw Error('Original Tailor destination changed; restore the selected completed building and container');
 return d;
}
export function sealTailorDestination(inv,slot,token){
 const item=inv.getItem(slot),storage=item?.getComponent('minecraft:inventory')?.container;
 if(item?.typeId!=='living_villages:tailor_carrier'||item.amount!==1||!storage||Array.from({length:storage.size},(_,n)=>storage.getItem(n)).some(Boolean)||item.getDynamicProperty('living_villages:tailor_batch'))throw Error('Put a separate empty crafted Tailor Carrier in the destination as its reusable seal');
 const existing=item.getDynamicProperty(TAILOR_SEAL);if(existing!==undefined){if(typeof existing!=='string'||!/^[-\w:]{1,100}$/.test(existing))throw Error('Unsupported native endpoint seal; preserve the original item');return existing;}
 const seal=item.clone();seal.setDynamicProperty(TAILOR_SEAL,token);inv.setItem(slot,seal);return token;
}
export function requireTailorSeal(inv,d){
 let found=0;for(let n=0;n<inv.size;n++)if(inv.getItem(n)?.getDynamicProperty(TAILOR_SEAL)===d.seal)found++;
 if(found!==1)throw Error('Original destination seal missing or ambiguous; paid carrier retained');
}
export function tailorTravel({actor,at,read,go}){
 if(!actor?.isValid)throw Error('Tailor absent or unloaded; native carrier retained');
 const approaches=[];
 for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]]){
  const p={x:at.x+x,y:at.y,z:at.z+z};
  if(read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&hasStandingSupport(read({...p,y:p.y-1}))){
   approaches.push({point:p,distance:workerDistance(actor.location,{x:p.x+.5,y:p.y,z:p.z+.5})});
  }
 }
 if(!approaches.length)throw Error('Delivery store needs a loaded clear standing space');
 approaches.sort((a,b)=>a.distance-b.distance);
 if(approaches[0].distance<=2)return;
 go(approaches[0].point);throw Error('Tailor carrying the native batch to '+workerKey(at));
}
