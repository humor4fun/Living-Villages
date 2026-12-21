import {REPORT_PRIORITIES,prioritizeReports,reportOrder,reportPriorityLabel} from './clerk-reports.js';
import {auditEvent} from './clerk-events.js';
import {clerkContext} from './clerk.js';
import {validateLedger,ledgerPage,ledgerRows} from './clerk-ledger.js';
export function createClerk({world,getVillages,entity,read,records,diagnose,inspect,enabled,audit,auditStorage,workStorage,workErrors,observeConstruction=()=>{}}){
 let cursor=0;
 const load=v=>auditStorage.load(v.id);
 function ready(v){
  if(!enabled(v)||v.defeated)throw Error('Enable settlement work before staffing the civic desk');
  let reason='House and assign a Town Clerk to a town hall lectern';
  for(const r of v.residents.filter(r=>r.role==='clerk'))try{clerkContext({v,r,actor:entity(r.id),read});return r;}catch(e){reason=e.message;}
  throw Error(reason);
 }
 function sync(v){
  observeConstruction(v);
  for(const o of [...records.values()].filter(o=>o.village===v.id))audit.capture(o);
  const previous=load(v),next=JSON.parse(JSON.stringify(previous));
  next.shortages=[];for(const o of [...records.values()].filter(o=>o.village===v.id&&!['completed','cancelled'].includes(o.state))){try{if(['prepared','paused'].includes(o.state)){inspect?.(o);throw Error('Inspect both linked stores; delivery is awaiting recovery or inspection');}diagnose(o);}catch(e){next.shortages.push({id:o.id,message:String(e.message??e).slice(0,240)});}}
  validateLedger(next);if(JSON.stringify(next)!==JSON.stringify(previous))auditStorage.save(v.id,next);if(workStorage){try{const work=workStorage.load(v.id),other=workStorage.load('unattributed');next.workEntries=[...work.rows,...other.rows.map(r=>({...r,label:('Unattributed '+r.label).slice(0,80)}))];next.workArchive=work.archive;next.unattributedArchive=other.archive;next.workGap=work.gap||other.gap;}catch{next.workGap='Work history is unavailable; original journals remain authoritative.';}}return next;
 }
 function report(v){
  let available=true,reason='',ledger;
  try{ready(v);}catch(e){available=false;reason=e.message;}
  try{ledger=sync(v);}catch(e){available=false;reason+=(reason?"\n":"")+"Order records await recovery: "+e.message;ledger=load(v);}
  const orders=[...records.values()].filter(o=>o.village===v.id).sort((a,b)=>reportOrder(ledgerRows(ledger).find(r=>r.id===a.id)??a,ledgerRows(ledger).find(r=>r.id===b.id)??b)),shortages=available?(ledger.shortages??[]).slice().sort((a,b)=>reportOrder(ledgerRows(ledger).find(r=>r.id===a.id)??a,ledgerRows(ledger).find(r=>r.id===b.id)??b)).map(s=>s.id+': '+s.message):[];
  for(const o of (available?[]:orders).filter(o=>!['completed','cancelled'].includes(o.state))){let why;try{if(['prepared','paused'].includes(o.state)){inspect?.(o);throw Error('Inspect both linked stores; delivery is awaiting recovery or inspection');}diagnose(o);}catch(e){why=e.message;}if(why)shortages.push(o.id+': '+why);}
  const missing=orders.filter(o=>!ledger.entries.some(e=>e.id===o.id)&&!(o.clerkAudit&&o.clerkAudit.sequence<=ledger.through&&['completed','cancelled'].includes(o.state)&&o.clerkAudit.event===auditEvent(o))).length;
  const workLines=ledgerRows(ledger).filter(r=>r.label&&['requested','blocked','pending','unknown'].includes(r.state));
  const attention=[...workLines.map(r=>({...r,message:r.reason})),...(ledger.shortages??[]).map(s=>({...ledgerRows(ledger).find(r=>r.id===s.id),id:s.id,label:'Service order',message:s.message}))].sort(reportOrder).map(r=>reportPriorityLabel(r.priority)+' · '+r.label+' · '+r.id+': '+r.message);
  return {ledger,available,text:[available?'Town Clerk at the civic desk':reason,`${ledger.entries.length}/64 detailed receipts. ${missing} live orders awaiting detailed capture.`,ledger.archive?`${ledger.archive.count} older acknowledged outcomes archived (${ledger.archive.committed} committed, ${ledger.archive.cancelled} cancelled). Archive identity: ${ledger.archive.digest}`:'Earlier ledger records retained for migration.',...attention,...(ledger.workArchive?[ledger.workArchive.count+' older work observations archived with identity '+ledger.workArchive.digest]:[]),ledger.workGap??'',workErrors?.get(v.id)??'','Report priorities order these reports and copy choices; they do not change worker dispatch.','Requests and pending deliveries are never counted as received goods or paid rewards.'].join('\n')};
 }
 function priority(v,id,value){ready(v);if(!REPORT_PRIORITIES.includes(value))throw Error('Choose a report priority');const service=load(v),row=[...service.entries,...(service.legacy??[])].find(r=>r.id===id);if(row){row.priority=value;validateLedger(service);auditStorage.save(v.id,service);}else if(workStorage){const key=workStorage.load(v.id).rows.some(r=>r.id===id)?v.id:'unattributed';workStorage.save(key,prioritizeReports(workStorage.load(key),id,value));}else throw Error('Choose a retained record');}
 return {ready,sync,report,priority,page:(v,page)=>{ready(v);return ledgerPage(sync(v),page);},tick(){const villages=getVillages()??[];if(!villages.length)return;const v=villages[cursor++%villages.length];try{sync(v);}catch{/* Audit never blocks work or discards orders. */}}};
}
