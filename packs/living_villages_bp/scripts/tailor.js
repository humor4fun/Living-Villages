import {TAILOR_ROUTE,routeAuthority,requireTailorSeal} from './tailor-delivery.js';
import {workerItem} from './worker-stores.js';
import {housingSlots} from './housing.js';
import {workplacesFor} from './jobs.js';
import {workerDistance} from './worker-catalog.js';
import {hasStandingSupport} from './block-support.js';
export const TAILOR_CARRIER='living_villages:tailor_carrier';
export const TAILOR_BATCH='living_villages:tailor_batch';
export const TEXTILE_COLORS=Object.freeze('white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split(' '));
export const TEXTILE_PATTERNS=Object.freeze(['plain','white_cross','black_border']);
export function commission(c){
 if(!c||!['textile','bed','banner','bandage'].includes(c.kind)||!TEXTILE_COLORS.includes(c.color)||!TEXTILE_PATTERNS.includes(c.pattern)||c.kind!=='banner'&&c.pattern!=='plain'||c.kind==='bandage'&&c.color!=='white')throw Error('Choose a listed textile design; bandages use white wool only');
 return {kind:c.kind,color:c.color,pattern:c.pattern};
}
export function textileRecipe(raw){
 const c=commission(raw),wool='minecraft:'+c.color+'_wool';
 const inputs=c.kind==='textile'?{'minecraft:string':4,...(c.color==='white'?{}:{['minecraft:'+c.color+'_dye']:1})}:c.kind==='bed'?{[wool]:3,'minecraft:oak_planks':3}:c.kind==='bandage'?{'minecraft:white_wool':1,'minecraft:string':2}:{[wool]:6,'minecraft:stick':1,...(c.pattern==='plain'?{}:{['minecraft:'+(c.pattern==='white_cross'?'white':'black')+'_dye']:1})};
 return {inputs,count:c.kind==='bandage'?2:1,output:c.kind==='bandage'?'living_villages:bandage':c.kind==='textile'?wool:c.kind==='bed'?'minecraft:bed':'minecraft:banner',table:'tailor/'+c.kind+'/'+c.color+'/'+c.pattern};
}
export function textileOutput(c,{ItemStack,loot}){
 const r=textileRecipe(c);
 if(c.kind==='textile'||c.kind==='bandage')return new ItemStack(r.output,r.count);
 const table=loot?.getLootTable(r.table),items=table&&loot.generateLootFromTable(table);
 if(!Array.isArray(items)||items.length!==1||items[0].typeId!==r.output||items[0].amount!==1)throw Error('Native textile design unavailable; supplies untouched');
 return items[0]; // Native set_banner_details/set_data, never lore or JSON item reconstruction.
}
function inventory(item){
 if(!item||item.amount!==1||!(item.typeId===TAILOR_CARRIER||item.typeId==='minecraft:bundle'||item.typeId.endsWith('_bundle')))throw Error('Select one supplied Tailor Carrier or vanilla ingredient bundle');
 const inv=item.getComponent('minecraft:inventory')?.container;if(!inv)throw Error('Native ingredient carrier API unavailable; supplies untouched');return inv;
}
export function textilePackage(o,original,api){
 const c=commission(o.commission),r=textileRecipe(c),paid=original?.clone(),inv=inventory(paid);
 // Exact native comparison excludes opaque/custom inputs. Only eligible plain stacks are consumed.
 for(const [id,count] of Object.entries(r.inputs)){
  let left=count;
  for(let n=0;n<inv.size&&left;n++){
   const item=inv.getItem(n);if(item?.typeId!==id)continue;
   try{workerItem(item,api.ItemStack);}catch{continue;}
   const take=Math.min(left,item.amount);left-=take;if(take===item.amount)inv.setItem(n,undefined);else{item.amount-=take;inv.setItem(n,item);}
  }
  if(left)throw Error('Tailor needs '+count+' plain '+id.replace('minecraft:','').replaceAll('_',' ')+' in the bundle');
 }
 if(inv.addItem(textileOutput(c,api)))throw Error('Ingredient bundle needs capacity for the finished textile; remove extra contents');
 paid.setDynamicProperty(TAILOR_BATCH,o.id);if(o.delivery)paid.setDynamicProperty(TAILOR_ROUTE,routeAuthority(o));return paid;
}
const marked=(item,id)=>item?.getDynamicProperty?.(TAILOR_BATCH)===id;
export const textileReceipt=o=>{const c=commission(o.commission);return `Tailor receipt: ${c.kind}, ${c.color}, ${c.pattern}; real inputs paid, native output in supplied carrier${c.kind==='bandage'?'; material only, no healing effect':''}`;};
export function recoverTextile(o,{from,to,validate=()=>{}}){
 for(let n=0;n<to.size;n++)if(marked(to.getItem(n),o.id))return {state:'completed',reason:textileReceipt(o)};
 let input=-1;for(let n=0;n<from.size;n++)if(marked(from.getItem(n),o.id)){input=n;break;}
 if(input<0)return {state:'cancelled',reason:'Carrier unspent or collected; no second debit or replacement'};
 if(o.cancelRequested)return {state:'cancelled',reason:'Paid native textile retained in input bundle; no refund or replay'};
 validate();let slot=-1;for(let n=0;n<to.size;n++)if(!to.getItem(n)){slot=n;break;}
 if(slot<0)throw Error('Paid textile bundle retained at input; clear an output slot');
 from.moveItem(input,slot,to);return {state:'completed',reason:textileReceipt(o)};
}
// Route orders keep the only paid native carrier in source, staff inventory or target.
// A failed native move is discovered by its retained marker, never repeated from JSON.
export function recoverTextileDelivery(o,{from,to,carry,travel,validate}){
 const authority=routeAuthority(o),find=inv=>{let slot=-1;for(let n=0;n<inv.size;n++)if(marked(inv.getItem(n),o.id)){if(slot>=0)throw Error('Ambiguous native batch; preserve inventories');slot=n;}return slot;};
 const slots=[from,carry,to].map(find);if(slots.filter(n=>n>=0).length>1)throw Error('Ambiguous native batch; preserve inventories');
 for(let n=0;n<3;n++)if(slots[n]>=0&&[from,carry,to][n].getItem(slots[n]).getDynamicProperty(TAILOR_ROUTE)!==authority)throw Error('Native delivery authority changed; carrier retained');
 if(slots[2]>=0)return {state:'completed',reason:textileReceipt(o)+'; selected '+o.delivery.kind+' destination admitted'};
 if(slots.every(n=>n<0))return {state:'cancelled',reason:'Native carrier collected or moved; no second debit or replacement'};
 const move=(a,slot,b)=>{let free=-1;for(let n=0;n<b.size;n++)if(!b.getItem(n)){free=n;break;}if(free<0)throw Error('Delivery inventory full; original native carrier retained');a.moveItem(slot,free,b);};
 if(o.cancelRequested){
  if(slots[0]>=0)return {state:'cancelled',reason:'Paid carrier retained in original input; no refund or replay'};
  travel(o.source);move(carry,slots[1],from);return {state:'cancelled',reason:'Paid carrier physically returned to input; no refund or replay'};
 }
 validate();requireTailorSeal(to,o.delivery);
 if(slots[0]>=0){travel(o.source);move(from,slots[0],carry);return {state:'prepared',reason:'Paid native carrier picked up; travelling to selected destination'};}
 travel(o.destination);validate();requireTailorSeal(to,o.delivery);move(carry,slots[1],to);
 return {state:'completed',reason:textileReceipt(o)+'; selected '+o.delivery.kind+' destination admitted'};
}
export function prepareTextile({o,from,to,slot,ready,...api}){
 textilePackage(o,from.getItem(o.slot),api);
 if(typeof from.moveItem!=='function')throw Error('Native bundle movement unavailable; supplies untouched');
 return {reservation:{slot},commit(){ready();if(to.getItem(slot))throw Error('Output slot changed; supplies untouched');const paid=textilePackage(o,from.getItem(o.slot),api);from.setItem(o.slot,paid);if(o.delivery)return {state:'prepared',reason:'Paid native carrier awaits pickup'};return recoverTextile(o,{from,to,validate:ready});}};
}
export function tailorContext({v,r,actor,read,job,go,now,reportOnly=false}){
 if(r?.role!=='tailor'||!r.home||!r.work)throw Error('Assign a living housed Tailor to a loom');
 const home=housingSlots(v.completed).find(h=>h.building===r.home.building&&String(h.bed)===String(r.home.bed));
 const bed=home&&{x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};
 if(!bed||[0,1].some(z=>read({...bed,z:bed.z+z})?.typeId!=='minecraft:bed'))throw Error('Restore/load the Tailor home bed');
 const b=v.completed.find(b=>b.id==='tailor'&&`${b.id}:${b.variant}`===r.work.building),s=b&&workplacesFor(b).find(s=>s.role==='tailor'&&String(s.slot)===String(r.work.slot));
 if(!s)throw Error('Assign the Tailor to a completed loom workplace');
 const at={x:b.origin.x+s.station.x,y:b.origin.y+s.station.y,z:b.origin.z+s.station.z},stand={x:b.origin.x+s.x,y:b.origin.y+s.y,z:b.origin.z+s.z};
 if(read(at)?.typeId!=='minecraft:loom')throw Error('Restore/load the assigned loom');
 if(!read(stand)?.isAir||!read({...stand,y:stand.y+1})?.isAir||!hasStandingSupport(read({...stand,y:stand.y-1})))throw Error('Clear the loom standing space');
 if(workerDistance(actor.location,stand)>3){if(!reportOnly)go(job,actor,stand,now);throw Error(reportOnly?'Tailor must reach the loom':'Tailor walking to the loom');}return at;
}
