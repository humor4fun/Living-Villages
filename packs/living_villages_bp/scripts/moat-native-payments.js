import {moatCost} from './moat-claims.js';

// Concrete native container half of the paid adapter. Whole original packages,
// never enumerated/reconstructed ItemStacks, move between physical inventories.
// There is deliberately no item payload in the saved intent. A checked source /
// escrow / collector barrier and world authority must precede PUBLIC paid fill.
// These native calls/readbacks alone are not that barrier (nor a replay permit).
// The checked caller must pin actual store incarnations/topology, not coordinates
// or JS handle inequality alone; no universal native ABA hook is asserted here.
export const MOAT_VESSEL_RECEIPT='living_villages:moat_vessel';
const busy=new WeakSet(),staged=new WeakMap();
function inventory(inv){
 if(!inv||inv.isValid!==true||!Number.isSafeInteger(inv.size)||inv.size<1||inv.size>256||
  typeof inv.getItem!=='function'||typeof inv.moveItem!=='function')throw Error('Load all original native moat inventories');
 return inv;
}
function slot(inv,n){inventory(inv);if(!Number.isSafeInteger(n)||n<0||n>=inv.size)throw Error('Invalid original vessel slot');}
function packageInventory(item,mode){
 if(!item||item.amount!==1||!(item.typeId==='minecraft:bundle'||item.typeId.endsWith('_bundle')))
  throw Error('Each filled vessel needs its own reusable native bundle');
 const inv=item.getComponent('minecraft:inventory')?.container;
 if(!inv||inv.isValid!==true||!Number.isSafeInteger(inv.size)||inv.size<1||inv.size>256)throw Error('Native vessel bundle inventory unavailable');
 let found;
 for(let n=0;n<inv.size;n++){
  const vessel=inv.getItem(n);if(!vessel)continue;
  if(found||vessel.typeId!==`minecraft:${mode}_bucket`||vessel.amount!==1||vessel.maxAmount!==1)
   throw Error('Each reusable bundle must contain exactly one original filled '+mode+' bucket and nothing else');
  found={slot:n,item:vessel};
 }
 if(!found)throw Error('Original filled vessel missing; no refund can be made from a receipt');
 return {inv,...found};
}
export function validateMoatPayment(i){
 if(!i||i.version!==1||typeof i.id!=='string'||!/^[-\w:]{1,120}$/.test(i.id)||!['water','lava'].includes(i.mode)||
  i.cost!==moatCost(i.mode,i.cells)||!Array.isArray(i.slots)||i.slots.length!==i.cost||i.slots.some(s=>!s||typeof s!=='object')||
  !['source','escrow','collector'].every(k=>typeof i[k]==='string'&&/^[-\w:,]{1,160}$/.test(i[k]))||
  new Set([i.source,i.escrow,i.collector]).size!==3||
  !['source','escrow','collector'].every(k=>new Set(i.slots.map(s=>s[k])).size===i.cost)||
  i.slots.some(s=>!['source','escrow','collector'].every(k=>Number.isSafeInteger(s[k])&&s[k]>=0&&s[k]<256)))
  throw Error('Unsupported native moat payment intent; preserve original packages');
 return i;
}
function participants(intent,resolve){
 validateMoatPayment(intent);
 const p=Object.fromEntries(['source','escrow','collector'].map(k=>[k,inventory(resolve(intent[k]))]));
 if(new Set(Object.values(p)).size!==3)throw Error('Moat stores need distinct native handles; verify double-chest topology before payment');
 for(const row of intent.slots)for(const name of Object.keys(p))slot(p[name],row[name]);
 return p;
}
function serial(p,fn){
 if(Object.values(p).some(inv=>busy.has(inv)))throw Error('Another moat request is using an original inventory; retry after it finishes');
 for(const inv of Object.values(p))busy.add(inv);
 try{return fn();}finally{for(const inv of Object.values(p))busy.delete(inv);}
}
// Location receipts bind ALL participant identities/slots and exact operation.
// Native bucket contents/components are intentionally absent from this string.
function receipt(i,n,phase){return JSON.stringify({version:1,id:i.id,part:n,mode:i.mode,cells:i.cells,
 source:i.source,escrow:i.escrow,collector:i.collector,slots:i.slots[n],phase});}
function readReceipt(item){
 const raw=item?.getDynamicProperty?.(MOAT_VESSEL_RECEIPT);if(raw===undefined)return undefined;
 if(typeof raw!=='string'||raw.length>2048)throw Error('Unknown native moat vessel receipt; preserve item');
 let r;try{r=JSON.parse(raw);}catch{throw Error('Malformed native moat vessel receipt; preserve item');}
 if(!r||r.version!==1||typeof r.id!=='string'||!Number.isSafeInteger(r.part)||!['escrow','refund'].includes(r.phase))throw Error('Unsupported native moat vessel receipt; preserve item');
 return {...r,raw};
}
function observe(i,p){
 const found=Array.from({length:i.cost},()=>[]);
 for(const [side,inv] of Object.entries(p))for(let n=0;n<inv.size;n++){
  const item=inv.getItem(n),r=readReceipt(item);
  if(!r||r.id!==i.id)continue;
  if(r.part<0||r.part>=i.cost||r.raw!==receipt(i,r.part,r.phase))throw Error('Native receipt belongs to changed moat intent; no movement');
  packageInventory(item,i.mode);
  found[r.part].push({side,slot:n,item,phase:r.phase});
 }
 for(const rows of found)if(rows.length>1)throw Error('Duplicate native vessel receipt; preserve every participant and reconcile, never replay');
 return found.map(rows=>rows[0]??null);
}
function tagged(item,i,n,phase){
 const copy=item.clone();packageInventory(copy,i.mode);copy.setDynamicProperty(MOAT_VESSEL_RECEIPT,receipt(i,n,phase));return copy;
}
/** Pure preflight; retained detached native objects never become saved refund payloads. */
export function prepareMoatNativePayment(intent,resolve){
 const p=participants(intent,resolve);
 return serial(p,()=>{
  if(observe(intent,p).some(Boolean))throw Error('Payment already has native receipts; reconcile original intent');
  intent=Object.freeze({...intent,slots:Object.freeze(intent.slots.map(s=>Object.freeze({...s})))});
  intent.slots.forEach((s,n)=>{
   const original=p.source.getItem(s.source);packageInventory(original,intent.mode);
   if(readReceipt(original))throw Error('Filled vessel already belongs to another moat; use uncommitted originals');
   if(p.escrow.getItem(s.escrow)||p.collector.getItem(s.collector))throw Error('Keep the reserved escrow and refund slots empty');
   // Native clone is for admission into the SAME source slot only. It is never
   // a second live refund, persisted JSON payload or retained recovery credit.
   tagged(original,intent,n,'escrow');
  });
  const permit=Object.freeze({intent});staged.set(permit,{p});return permit;
 });
}
/** Called once under the checked journal's source preparation stage, before world fill. */
export function stageMoatNativePayment(permit){
 const stage=staged.get(permit);if(!stage)throw Error('Native source preparation consumed or absent; reconcile original participants');
 staged.delete(permit);const i=permit.intent,{p}=stage;
 return serial(p,()=>{
  // Re-read before changing ANY source. Reentrant/native callback changes are
  // handled by the caller's checked source incarnation, not type/count equality.
  const prepared=[];
  for(const [n,s] of i.slots.entries()){
   packageInventory(p.source.getItem(s.source),i.mode);
   if(readReceipt(p.source.getItem(s.source))||p.escrow.getItem(s.escrow)||p.collector.getItem(s.collector))throw Error('Source or reserved slot changed; prepare again without overwriting');
   if(typeof p.source.setItem!=='function')throw Error('Native source package replacement unavailable');
   prepared.push(tagged(p.source.getItem(s.source),i,n,'escrow'));
  }
  // Nothing copies between independent inventories. Source marker and original
  // vessel persist together as one native item. Failures leave actual packages
  // for reconciliation; there is no catch that resets items from prepared clones.
  for(const [n,s] of i.slots.entries())p.source.setItem(s.source,prepared[n]);
  return {state:'native-staged-uncommitted',parts:i.cost};
 });
}
/** Actual native source→escrow movement. Return value is live custody, NOT durable debit proof. */
export function retainMoatNativePayment(intent,resolve){
 const p=participants(intent,resolve);return serial(p,()=>{
  const rows=observe(intent,p);
  if(rows.some(r=>!r))throw Error('Missing staged original; reconcile cancellation without filling');
  // Validate every part before the first move. Never reacquire a loose/source
  // item merely because it has the same type/count as a missing original.
  for(const [n,r] of rows.entries())if(r.phase!=='escrow'||r.side==='collector'||
   r.slot!==intent.slots[n][r.side]||r.side==='source'&&p.escrow.getItem(intent.slots[n].escrow))throw Error('Original escrow package moved or destination occupied; restore it before payment');
  for(const [n,r] of rows.entries())if(r.side==='source')p.source.moveItem(r.slot,intent.slots[n].escrow,p.escrow);
  const after=observe(intent,p);
  if(after.some((r,n)=>!r||r.side!=='escrow'||r.slot!==intent.slots[n].escrow||r.phase!=='escrow'))throw Error('Native escrow movement uncertain; do not publish fluid');
  return {state:'native-retained-uncommitted',parts:intent.cost};
 });
}
/** Native refund after checked owned-only drain, or cancellation before ANY fill.
 * The checked caller supplies the per-part terminal publication receipts from
 * the destination serialization unit. They authorize absence/collection only,
 * never a recreated item. No missing package is reconstructed from intent.
 */
export function returnMoatNativePayment(intent,resolve,{cancel=false,published=[]}={}){
 if(!Array.isArray(published)||published.length!==intent.cost||published.some(x=>typeof x!=='boolean'))throw Error('Checked per-vessel destination receipts required before native return');
 const p=participants(intent,resolve);return serial(p,()=>{
  const rows=observe(intent,p),target=cancel?'source':'collector';
  for(const [n,r] of rows.entries()){
   if(published[n]){if(r&&(r.phase!=='refund'||r.side!==target))throw Error('Older native escrow conflicts with checked refund receipt; preserve it, no replay');continue;}
   if(!r)throw Error('Original vessel missing with no checked destination receipt; no guessed refund');
   if(r.phase==='refund'&&r.side===target)continue;
   if(r.slot!==intent.slots[n][r.side]||!['source','escrow'].includes(r.side)||r.side==='source'&&!cancel)throw Error('Restore original retained package before refund');
   const dest=p[target].getItem(intent.slots[n][target]);
   if(dest&&!(r.side===target&&r.slot===intent.slots[n][target]))throw Error('Refund slot occupied by player item; clear it, original remains retained');
  }
  for(const [n,r] of rows.entries()){
   if(published[n]||r.phase==='refund'&&r.side===target)continue;
   if(typeof p[r.side].setItem!=='function')throw Error('Native receipt replacement unavailable; retain original');
   if(r.phase!=='refund')p[r.side].setItem(r.slot,tagged(r.item,intent,n,'refund'));
   if(r.side!==target)p[r.side].moveItem(r.slot,intent.slots[n][target],p[target]);
  }
  return {state:'native-return-uncommitted',parts:intent.cost,target};
 });
}
export function inspectMoatNativePayment(intent,resolve){
 const p=participants(intent,resolve);return serial(p,()=>observe(intent,p).map(r=>r?{side:r.side,slot:r.slot,phase:r.phase}:null));
}

/** Pre-fill cancellation only. Return surviving originals, never fill a missing
 * part from an older prepared clone. The caller must establish that no world
 * admission happened. Missing parts are reported UNKNOWN, never refunded.
 * This also handles an exception halfway through native source tagging.
 */
export function cancelMoatNativePreparation(intent,resolve){
 const p=participants(intent,resolve);return serial(p,()=>{
  const rows=observe(intent,p);
  for(const [n,r] of rows.entries()){
   if(!r)continue;
   if(r.side==='collector'||r.phase!=='escrow'||r.slot!==intent.slots[n][r.side])throw Error('Native publication or changed package location requires checked refund reconciliation');
   if(r.side==='escrow'&&p.source.getItem(intent.slots[n].source))throw Error('Original source slot occupied; clear it without replacing the retained vessel');
  }
  for(const [n,r] of rows.entries()){
   if(!r)continue;
   if(r.side==='escrow')p.escrow.moveItem(r.slot,intent.slots[n].source,p.source);
   // Remove only our marker AFTER the original package is back at source. A
   // failed native write is reconciled from actual packages on the next call.
   const original=p.source.getItem(intent.slots[n].source),mark=readReceipt(original);
   if(mark?.raw!==receipt(intent,n,'escrow'))throw Error('Original cancellation package changed; preserve it');
   const restored=original.clone();restored.setDynamicProperty(MOAT_VESSEL_RECEIPT,undefined);p.source.setItem(intent.slots[n].source,restored);
  }
  return {state:'native-cancel-uncommitted',returnedParts:rows.filter(Boolean).length,unknownParts:rows.flatMap((r,n)=>r?[]:[n])};
 });
}

/** Bounded native marker retirement AFTER checked terminal destination receipts.
 * Collected/missing packages are not recreated or searched in unrelated stores.
 * This frees a returned reusable bundle without deleting other item metadata.
 */
export function retireMoatNativeReceipts(intent,resolve,{cancel=false,published=[]}={}){
 if(!Array.isArray(published)||published.length!==intent.cost||published.some(x=>x!==true))throw Error('All checked terminal destination receipts required before native marker retirement');
 const p=participants(intent,resolve);return serial(p,()=>{
  const rows=observe(intent,p),target=cancel?'source':'collector';
  for(const r of rows)if(r&&(r.phase!=='refund'||r.side!==target))throw Error('Unretired original escrow conflicts with terminal destination; preserve it');
  let retired=0;
  for(const r of rows){
   if(!r)continue;
   const copy=r.item.clone();copy.setDynamicProperty(MOAT_VESSEL_RECEIPT,undefined);p[target].setItem(r.slot,copy);retired++;
  }
  return {state:'native-marker-retirement-uncommitted',retiredParts:retired};
 });
}

/** Read-only native package survey for public controls. No item payload, receipt
 * write, clone or movement; the actual player inventory remains authoritative.
 */
export function surveyMoatNativePackages(source,mode,cells){
 const cost=moatCost(mode,cells);
 if(mode==='dry')return {cost:0,available:0,shortage:0,slots:[],reserved:0};
 inventory(source);const slots=[];let reserved=0;
 for(let n=0;n<source.size;n++){
  const item=source.getItem(n);if(!item)continue;
  try{packageInventory(item,mode);}catch{continue;}
  // A native package from any unfinished/unknown receipt remains reserved for
  // its original operation; normal access to every inventory slot stays free.
  if(item.getDynamicProperty?.(MOAT_VESSEL_RECEIPT)!==undefined){reserved++;continue;}
  slots.push(n);
 }
 return {cost,available:slots.length,shortage:Math.max(0,cost-slots.length),slots:slots.slice(0,cost),reserved};
}
