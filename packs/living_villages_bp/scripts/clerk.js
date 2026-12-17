import {farmerHoused} from './farmer-plan.js';
import {workplacesFor} from './jobs.js';
import {workerDistance} from './worker-catalog.js';
import {workerItem} from './worker-stores.js';
export const CLERK_COPY='clerk_copy',CLERK_BATCH='living_villages:clerk_copy';
export function clerkContext({v,r,actor,read}){
 if(r?.role!=='clerk'||!actor?.isValid||(actor.getComponent('minecraft:health')?.currentValue??1)<=0||!farmerHoused(v,r.id,read)||!r.work)throw Error('House a living Town Clerk and restore the assigned home bed');
 const b=v.completed.find(b=>b.id==='town_hall'&&`${b.id}:${b.variant}`===r.work.building);
 const s=b&&workplacesFor(b).find(s=>s.role==='clerk'&&String(s.slot)===String(r.work.slot));
 if(!s?.station)throw Error('Assign the Town Clerk to a completed town hall desk');
 const at={x:b.origin.x+s.station.x,y:b.origin.y+s.station.y,z:b.origin.z+s.station.z},stand={x:b.origin.x+s.x,y:b.origin.y+s.y,z:b.origin.z+s.z};
 if(read(at)?.typeId!=='minecraft:lectern')throw Error('Restore/load the Town Clerk lectern');
 if(!read(stand)?.isAir||!read({...stand,y:stand.y+1})?.isAir||!read({...stand,y:stand.y-1})?.isSolid)throw Error('Clear the Town Clerk desk standing space');
 if(actor.dimension?.id!=='minecraft:overworld'||workerDistance(actor.location,stand)>3)throw Error('Bring the Town Clerk within three blocks of the civic desk');
 return at;
}
function contents(item){const inv=item&&(item.typeId==='minecraft:bundle'||item.typeId.endsWith('_bundle'))&&item.amount===1&&item.getComponent('minecraft:inventory')?.container;if(!inv)throw Error('Put paper, a book and an ink sac inside one real reusable bundle');return inv;}
export function copyPackage(o,original,ItemStack){
 if(typeof o.clerkText!=='string'||!o.clerkText.length||o.clerkText.length>768)throw Error('Choose a valid ledger page before requesting a copy');
 const paid=original.clone(),inv=contents(paid);
 for(const type of ['paper','book','ink_sac']){
  let slot=-1;for(let n=0;n<inv.size;n++){const item=inv.getItem(n);try{if(item?.typeId==='minecraft:'+type&&workerItem(item,ItemStack).amount>=1){slot=n;break;}}catch{}}
  if(slot<0)throw Error('Supply one plain '+type.replaceAll('_',' ')+' inside the writing bundle');
  const item=inv.getItem(slot);if(item.amount===1)inv.setItem(slot,undefined);else{item.amount--;inv.setItem(slot,item);}
 }
 const copy=new ItemStack('minecraft:book',1);copy.nameTag='Town Clerk ledger copy';
 const text=o.id+'\n'+o.clerkText,lines=[];for(const line of text.split('\n'))for(let i=0;i<line.length;i+=48)lines.push(line.slice(i,i+48));
 if(lines.length>20)throw Error('This ledger page is too long for a physical copy');
 copy.setLore(lines);copy.setDynamicProperty(CLERK_BATCH,o.id);
 if(inv.addItem(copy))throw Error('Writing bundle needs room for its ledger copy');
 paid.setDynamicProperty(CLERK_BATCH,o.id);return paid;
}
const token=(item,id)=>item?.getDynamicProperty(CLERK_BATCH)===id;
export function recoverCopy(o,{from,to,validate=()=>{}}){
 for(let n=0;n<to.size;n++)if(token(to.getItem(n),o.id))return {state:'completed',reason:'Writing supplies paid; ledger copy bundle delivered'};
 let input=-1;for(let n=0;n<from.size;n++)if(token(from.getItem(n),o.id)){input=n;break;}
 if(input<0)return {state:'cancelled',reason:'Writing bundle unspent or paid copy collected; no replacement or second debit'};
 if(o.cancelRequested)return {state:'cancelled',reason:'Paid copy remains in its input bundle; collect it there. No refund or replay'};
 validate();let slot=-1;for(let n=0;n<to.size;n++)if(!to.getItem(n)){slot=n;break;}
 if(slot<0)throw Error('Clear one output slot; the paid copy remains in its writing bundle');
 from.moveItem(input,slot,to);return {state:'completed',reason:'Writing supplies paid; ledger copy bundle delivered'};
}
export function prepareCopy({o,from,to,slot,ItemStack,ready}){
 copyPackage(o,from.getItem(o.slot),ItemStack);
 if(typeof from.moveItem!=='function')throw Error('Native bundle delivery unavailable; writing supplies untouched');
 return {reservation:{slot},commit(){ready();if(to.getItem(slot))throw Error('Clear one output slot before copying');from.setItem(o.slot,copyPackage(o,from.getItem(o.slot),ItemStack));recoverCopy(o,{from,to,validate:ready});}};
}
