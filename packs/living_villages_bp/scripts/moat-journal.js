import {validateMoatClaim,moatCost} from './moat-claims.js';

// Protocol only. No JSON ItemStack payloads, native setItem credits, block-type
// equality recovery or fallback adapter. Runtime admission requires a separately
// verified adapter for all three independent serialization participants.
const phases=new Set(['debit','fill','paid','drain','refund','done','aborted']);
export function validateMoatOperation(o){
 if(!o||o.version!==1||typeof o.id!=='string'||!o.id||typeof o.claim!=='string'||!o.claim||
  !Number.isSafeInteger(o.revision)||o.revision<0||!['water','lava'].includes(o.mode)||
  !Number.isSafeInteger(o.cells)||o.cells<1||o.cells>16384||o.cost!==moatCost(o.mode,o.cells)||
  !phases.has(o.phase)||typeof o.source!=='string'||!o.source||typeof o.collector!=='string'||!o.collector)
  throw Error('Unsupported moat operation; preserve journal');
 return o;
}
// Required checked adapter operations:
// reserve: persist exact native bucket components, source incarnation and prior
// block states privately; no physical debit/credit yet. Return opaque reference.
// debit: source removal+receipt in ONE serialization unit, checked saved before
// any public fluid. false means the original source still owns all buckets.
// fill: sources+ownership+prior states and receipts in checked world participants;
// never expose fluid before debit proof, constrain native flow to claimed cells.
// drain: checked removal of owned source/flow cells only, revision-aware even ABA;
// wait for unloaded cells, preserve edits/foreign fluid and exterior cells.
// refund: original native filled buckets+receipt, private checked save BEFORE
// exposing items to players/hoppers; repeat calls reconcile receipts, never replay.
// No empty buckets are issued: the entire filled vessel remains in private native
// custody until refund. The original stack, including unknown components, returns.
// Each call must be idempotent after independent participant/WAL reloads. A false
// result means wait/reconcile, NEVER advance based on live equality alone.
export function createMoatJournal({records,write,issue,adapter}){
 const busy=new Set();
 let failed=false;
 for(const method of ['inspect','reserve','debit','fill','drain','refund'])if(typeof adapter?.[method]!=='function')throw Error(`Missing checked moat adapter: ${method}`);
 const save=o=>{validateMoatOperation(o);write(Object.freeze(o));return o;};
 function serial(key,fn){if(busy.has(key))throw Error('Moat request already in progress; refresh controls');busy.add(key);try{return fn();}finally{busy.delete(key);}}
 function mutation(fn){if(failed)throw Error('Moat persistence uncertain; reload and reconcile original participants');try{return fn();}catch(e){failed=true;throw e;}}
 function begin(claim,mode,source,collector){
  validateMoatClaim(claim);
  if(mode==='dry')throw Error('Dry mode drains an existing paid operation; it never charges buckets');
  return serial(claim.id,()=>{
   if([...records.values()].some(o=>o.claim===claim.id&&!['done','aborted'].includes(o.phase)))throw Error('Finish the existing moat operation first');
   adapter.inspect(claim,mode,source,collector); // all cells, containment, capacity, native support
   return mutation(()=>{
    const id=issue(); // checked monotonic issuance, never a restored JSON UUID
    const o=validateMoatOperation({version:1,id,claim:claim.id,revision:claim.revision,mode,
     cells:claim.fillableCount,cost:moatCost(mode,claim.fillableCount),source,collector,phase:'debit'});
    adapter.reserve(o,claim);
    return save(o);
   });
  });
 }
 function step(id){
  const o=records.get(id);if(!o)return undefined;validateMoatOperation(o);
  return serial(o.claim,()=>mutation(()=>{
   if(o.phase==='debit'){
    const result=adapter.debit(o);
    return result==='absent'?save({...o,phase:'aborted'}):result===true?save({...o,phase:'fill'}):o;
   }
   if(o.phase==='fill')return adapter.fill(o)===true?save({...o,phase:'paid'}):o;
   if(o.phase==='drain')return adapter.drain(o)===true?save({...o,phase:'refund'}):o;
   if(o.phase==='refund')return adapter.refund(o)===true?save({...o,phase:'done'}):o;
   return o;
  }));
 }
 function dry(id){
  const o=records.get(id);if(!o)return undefined;validateMoatOperation(o);
  return serial(o.claim,()=>{
   if(['done','aborted','drain','refund'].includes(o.phase))return o;
   if(o.phase!=='paid')throw Error('Reconcile the pending fill before changing mode');
   return mutation(()=>save({...o,phase:'drain'}));
  });
 }
 return {begin,step,dry};
}
