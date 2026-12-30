import {inspectReservedFace} from './miner.js';
// Native inventory owns every stack. JSON contains intent/receipts, never an
// item codec or permission to recreate a missing/previously delivered payload.
const TYPE='living_villages:farmer_custody',KEY='living_villages:farmer_batch',OWNER='living_villages:farmer_staff',INDEX='living_villages:farmer_owner_',OFFSET=27;
const same=(a,b)=>JSON.stringify(a??null)===JSON.stringify(b??null);
export function createFarmerCustody({world,read,entity,put,getJob,container,describe,BlockPermutation,mineAllowed,observe=()=>{}}){
 let reservationClock=-1,reservedCells=new Set();
 const cell=p=>`${p.x},${p.y},${p.z}`;
 const dimension=()=>world.getDimension('overworld');
 const inventory=e=>{const inv=e?.isValid&&e.getComponent('minecraft:inventory')?.container;if(!inv||inv.size!==54)throw Error('Load the original native Farmer custody carrier');return inv;};
 const ledger=e=>{const r=JSON.parse(e.getDynamicProperty(KEY)??'null');if(!r||r.version!==1||!['preparing','reserved','world','spending','credit','aborting','done'].includes(r.phase)||!Array.isArray(r.slots)||r.slots.length>27||!Number.isSafeInteger(r.sequence))throw Error('Unsupported native Farmer receipt; preserve carrier');return r;};
 const save=(e,r)=>{
  const raw=JSON.stringify(r);try{e.setDynamicProperty(KEY,raw);}catch(error){
   if(e.getDynamicProperty(KEY)!==raw)e.setDynamicProperty(KEY,raw);
  }
  reservationClock=-1;const actual=ledger(e);if(!same(actual,r))throw Error('Native Farmer receipt write did not commit');try{observe(actual,e.id);}catch{/* Reporting has no custody authority. */}return actual;
 };
 function find(job){
  const id=job.farmOwner??world.getDynamicProperty(INDEX+job.id);
  if(id){const e=entity(id);if(!e?.isValid)throw Error('Load the original Farmer custody carrier; its real stacks remain there');return e;}
  return dimension().getEntities({type:TYPE}).find(e=>e.getDynamicProperty(OWNER)===job.id);
 }
 function owner(job){
  let e=find(job);
  if(!e){e=dimension().spawnEntity(TYPE,job.task?.site??entity(job.id)?.location);e.setDynamicProperty(OWNER,job.id);}
  inventory(e);world.setDynamicProperty(INDEX+job.id,e.id);return e;
 }
 function move(from,slot,to){
  if(!from.getItem(slot))return true;
  let target=-1;for(let n=0;n<to.size;n++)if(!to.getItem(n)){target=n;break;}
  if(target<0)throw Error('Farmer output is full; native custody retains the batch');
  if(typeof from.moveItem!=='function')throw Error('Native whole-stack move API is required; original native owner retained');
  // One engine ownership transfer, including unknown native components. A
  // throw AFTER transfer is resolved solely by the private source being empty.
  from.moveItem(slot,target,to);
  return !from.getItem(slot);
 }
 function participant(address){
  const inv=container(address);if(address.entity)return inv;
  const accessible=[[1,0],[-1,0],[0,1],[0,-1]].some(([x,z])=>{const p={x:address.x+x,y:address.y,z:address.z+z};return read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&read({...p,y:p.y-1})?.isSolid;});
  if(!accessible)throw Error('Farmer recovery store needs a clear standing space; native batch retained');return inv;
 }
 function destination(r,address){
  if(!address.entity)return participant(address);
  const actor=entity(address.entity);return actor?.isValid?participant(address):participant(r.fallback);
 }
 function finish(e,r,job,aborted){
  const projection={...job,...(aborted?{}:r.next),pending:null,farmOwner:e.id,farmReceipt:r.sequence};delete projection.clerkSource;delete projection.clerkOutcome;delete projection.clerkCancelWork;
  r=save(e,{...r,phase:'done',reportOutcome:aborted?'cancelled':'committed',projection});
  return put(projection);
 }
 function recoverEntity(e,job){
  let r=ledger(e);const inv=inventory(e);
  job=job??getJob?.(r.staff)??r.job;
  if(r.staff!==job.id)throw Error('Native Farmer owner mismatch');
  if(r.phase==='done'){
   // Repeated/stale worker JSON cannot authorize another delivery. The native
   // carrier keeps the latest completed metadata projection after it is empty.
   return (job.farmReceipt??0)<r.sequence||job.pending?.nativeFarmer?put(r.projection):job;
  }
  if(job.pending?.nativeFarmer?.sequence!==r.sequence)job=put({...r.job,farmOwner:e.id,pending:r.pending});
  if(r.phase==='preparing')r=save(e,{...r,phase:'aborting'}); // Provisional loot was never paid/issued.
  if(r.phase==='reserved'){
   // Revalidate before EVERY original-slot extraction. An occupied private
   // before-slot is proof that moveItem already transferred that whole stack.
   try{
    for(let n=0;n<r.slots.length;n++){
     const c=r.slots[n];if(!c.before||inv.getItem(n))continue;
     const from=participant(c.at),current=from.getItem(c.slot);
     if(!same(describe(current),c.before))throw Error('Farmer input changed before native debit');
     if(typeof from.moveItem!=='function')throw Error('Native input transfer unavailable');
     from.moveItem(c.slot,n,inv);
    }
   }catch(error){
    // Native transfer failures can happen before OR after ownership moved. Do
    // not issue candidates on a failed input preparation; return real originals.
    r=save(e,{...r,phase:'aborting'});throw error;
   }
   for(let n=0;n<r.slots.length;n++)if(r.slots[n].before&&!inv.getItem(n))throw Error('Original Farmer input custody is missing');
   // While reserved, production protects this work face against player break,
   // placement and explosions. Unexpected terrain changes abort without edits.
   for(const b of r.blocks){const current=read(b.at);if(!current||!current.permutation.matches(b.before.type,b.before.states)){r=save(e,{...r,phase:'aborting'});return recoverEntity(e,job);}}
   if(r.job.role==='miner')inspectReservedFace(r,entity,read,mineAllowed);
   r=save(e,{...r,phase:'world'});
  }
  if(r.phase==='world'){
   if(r.job.role==='miner')inspectReservedFace(r,entity,read,mineAllowed);
   for(const b of r.blocks){
    const current=read(b.at);if(!current)throw Error('Load the reserved Farmer work face');
    if(current.typeId===b.after.type)continue; // Native growth/moisture may advance after a successful write.
    if(!current.permutation.matches(b.before.type,b.before.states))throw Error('Reserved field changed; native batch retained without overwriting player edits');
    try{
     current.setPermutation(BlockPermutation.resolve(b.after.type,b.after.states));
     if(r.job.role==='miner'&&read(b.at)?.typeId!==b.after.type)throw Error('Native mine edit resisted the authorized write');
    }
    catch(error){
     // Native write may throw after the block changed. Retain native payload
     // and inspect the actual engine result; never discard a paid harvest.
     if(read(b.at)?.typeId!==b.after.type){
      // A partially cut crown already owns its native output. Keep its
      // batch staged and retry the unchanged remaining faces on recovery.
      if(r.job.role!=='lumberjack'&&read(b.at)?.permutation.matches(b.before.type,b.before.states))save(e,{...r,phase:'aborting'});
      throw error;
     }
    }
   }
   r=save(e,{...r,phase:'spending'});
  }
  if(r.phase==='spending'){
   // The changed world owns the declared seed/tool costs. Exact native after
   // stacks are already escrowed. No original can be returned after this phase.
   for(let n=0;n<r.slots.length;n++)if(inv.getItem(n))inv.setItem(n,undefined);
   r=save(e,{...r,phase:'credit'});
  }
  if(r.phase==='credit'){
   for(let n=0;n<r.slots.length;n++)if(inv.getItem(OFFSET+n))move(inv,OFFSET+n,destination(r,r.slots[n].at));
   return finish(e,r,job,false);
  }
  if(r.phase==='aborting'){
   // Delete only unissued candidates. The crop is still the harvest owner;
   // every debited original is moved back natively, never reconstructed.
   for(let n=0;n<r.slots.length;n++)if(inv.getItem(OFFSET+n))inv.setItem(OFFSET+n,undefined);
   for(let n=0;n<r.slots.length;n++)if(inv.getItem(n))move(inv,n,destination(r,r.slots[n].at));
   return finish(e,r,job,true);
  }
  return job;
 }
 function begin(job,{slots,blocks,next,candidates}){
  if(!world||!candidates||candidates.length!==slots.length||slots.length>27)throw Error('Native Farmer staging requires exact live native candidates');
  // A surviving public depot is needed if carried staff die or unload. It is
  // kept freely accessible and is never overwritten to complete a credit.
  const fallback=job.store;if(!fallback)throw Error('Link a '+(job.role==='miner'?'Miner':'Farmer')+' chest/barrel for native recovery before working');participant(fallback);
  const e=owner(job),inv=inventory(e);if(typeof inv.moveItem!=='function')throw Error('Native Farmer custody requires whole-stack inventory moves before work can debit');let previous;
  if(e.getDynamicProperty(KEY)!==undefined){previous=ledger(e);if(previous.phase!=='done')return recoverEntity(e,job);if((job.farmReceipt??0)<previous.sequence)return put(previous.projection);}
  for(let n=0;n<inv.size;n++)if(inv.getItem(n))throw Error('Unclaimed native Farmer custody; preserve carrier');
  const sequence=(previous?.sequence??0)+1;
  const pending={slots,blocks,next,nativeFarmer:{owner:e.id,sequence}};
  const sourceJob={...job,farmOwner:e.id};delete sourceJob.clerkSource;delete sourceJob.clerkOutcome;delete sourceJob.clerkCancelWork;
  const record={version:1,staff:job.id,sequence,phase:'preparing',slots,blocks,next,fallback,job:sourceJob,pending};
  if(job.role==="lumberjack"&&JSON.stringify(record).length>30000)throw Error("Tree and native equipment exceed the saved batch budget");
  save(e,record);job=put({...job,farmOwner:e.id,pending});
  try{
   for(let n=0;n<candidates.length;n++)if(candidates[n])inv.setItem(OFFSET+n,candidates[n]);
   save(e,{...record,phase:'reserved'});
  }catch(error){
   // Before staging completed there has been no public input/crop debit. A
   // failure after the phase write instead adopts the complete native batch.
   if(ledger(e).phase==='preparing')save(e,{...record,phase:'aborting'});
   throw error;
  }
  return recoverEntity(e,job);
 }
 function recover(job){const e=entity(job.pending?.nativeFarmer?.owner??job.farmOwner);if(!e?.isValid)throw Error('Load the native Farmer custody carrier');return recoverEntity(e,job);}
 let cursor=0;
 function reconcile(){
  const list=dimension().getEntities({type:TYPE}).filter(e=>{if(e.getDynamicProperty(KEY)===undefined)return false;const r=ledger(e),job=getJob?.(r.staff);try{observe(r,e.id);}catch{}return r.phase!=='done'||!!job?.pending?.nativeFarmer||(job?.farmReceipt??0)<r.sequence;});if(!list.length)return;
  const e=list[cursor++%list.length];try{recoverEntity(e);}catch{/* Real native custody stays loaded/unloaded until space or terrain permits recovery. */}
 }
 function reservedAt(at){
  const clock=world.getAbsoluteTime();if(clock!==reservationClock){
   reservedCells=new Set();for(const e of dimension().getEntities({type:TYPE})){
    if(e.getDynamicProperty(KEY)===undefined)continue;const r=ledger(e);
    if(['reserved','world'].includes(r.phase))for(const block of r.blocks)reservedCells.add(cell(block.at));
   }reservationClock=clock;
  }
  return reservedCells.has(cell(at));
 }
 return {begin,recover,reconcile,reservedAt};
}
