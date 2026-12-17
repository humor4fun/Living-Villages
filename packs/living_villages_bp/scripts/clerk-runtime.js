import {auditEvent} from './clerk-events.js';
import {clerkContext} from './clerk.js';
import {validateLedger,ledgerPage} from './clerk-ledger.js';
export function createClerk({world,getVillages,entity,read,records,diagnose,inspect,enabled,audit,auditStorage}){
 let cursor=0;
 const load=v=>auditStorage.load(v.id);
 function ready(v){
  if(!enabled(v)||v.defeated)throw Error('Enable settlement work before staffing the civic desk');
  let reason='House and assign a Town Clerk to a town hall lectern';
  for(const r of v.residents.filter(r=>r.role==='clerk'))try{clerkContext({v,r,actor:entity(r.id),read});return r;}catch(e){reason=e.message;}
  throw Error(reason);
 }
 function sync(v){
  for(const o of [...records.values()].filter(o=>o.village===v.id))audit.capture(o);
  const previous=load(v),next=JSON.parse(JSON.stringify(previous));
  next.shortages=[];for(const o of [...records.values()].filter(o=>o.village===v.id&&!['completed','cancelled'].includes(o.state))){try{if(['prepared','paused'].includes(o.state)){inspect?.(o);throw Error('Inspect both linked stores; delivery is awaiting recovery or inspection');}diagnose(o);}catch(e){next.shortages.push({id:o.id,message:String(e.message??e).slice(0,240)});}}
  validateLedger(next);if(JSON.stringify(next)!==JSON.stringify(previous))auditStorage.save(v.id,next);return next;
 }
 function report(v){
  let available=true,reason='',ledger;
  try{ready(v);}catch(e){available=false;reason=e.message;}
  try{ledger=sync(v);}catch(e){available=false;reason+=(reason?"\n":"")+"Order records await recovery: "+e.message;ledger=load(v);}
  const orders=[...records.values()].filter(o=>o.village===v.id),shortages=available?(ledger.shortages??[]).map(s=>s.id+': '+s.message):[];
  for(const o of (available?[]:orders).filter(o=>!['completed','cancelled'].includes(o.state))){let why;try{if(['prepared','paused'].includes(o.state)){inspect?.(o);throw Error('Inspect both linked stores; delivery is awaiting recovery or inspection');}diagnose(o);}catch(e){why=e.message;}if(why)shortages.push(o.id+': '+why);}
  const missing=orders.filter(o=>!ledger.entries.some(e=>e.id===o.id)&&!(o.clerkAudit&&o.clerkAudit.sequence<=ledger.through&&['completed','cancelled'].includes(o.state)&&o.clerkAudit.event===auditEvent(o))).length;
  return {ledger,available,text:[available?'Town Clerk at the civic desk':reason,`${ledger.entries.length}/64 detailed receipts. ${missing} live orders awaiting detailed capture.`,ledger.archive?`${ledger.archive.count} older acknowledged outcomes archived (${ledger.archive.committed} committed, ${ledger.archive.cancelled} cancelled). Archive identity: ${ledger.archive.digest}`:'Earlier ledger records retained for migration.',...shortages,'Requests and pending deliveries are never counted as received goods or paid rewards.'].join('\n')};
 }
 return {ready,sync,report,page:(v,page)=>{ready(v);return ledgerPage(sync(v),page);},tick(){const villages=getVillages()??[];if(!villages.length)return;const v=villages[cursor++%villages.length];try{sync(v);}catch{/* Audit never blocks work or discards orders. */}}};
}
