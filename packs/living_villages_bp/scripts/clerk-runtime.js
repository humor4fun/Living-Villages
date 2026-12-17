import {clerkContext} from './clerk.js';
import {validateLedger,updateLedger,ledgerPage} from './clerk-ledger.js';
export function createClerk({world,getVillages,entity,read,records,diagnose,inspect,enabled}){
 let cursor=0;
 const key=v=>'living_villages:clerk_'+v.id;
 function load(v){return validateLedger(JSON.parse(world.getDynamicProperty(key(v))??'{"version":1,"entries":[]}'));}
 function ready(v){
  if(!enabled(v)||v.defeated)throw Error('Enable settlement work before staffing the civic desk');
  let reason='House and assign a Town Clerk to a town hall lectern';
  for(const r of v.residents.filter(r=>r.role==='clerk'))try{clerkContext({v,r,actor:entity(r.id),read});return r;}catch(e){reason=e.message;}
  throw Error(reason);
 }
 function sync(v){
  ready(v);const previous=load(v),next=updateLedger(previous,[...records.values()].filter(o=>o.village===v.id));
  next.shortages=[];for(const o of [...records.values()].filter(o=>o.village===v.id&&!['completed','cancelled'].includes(o.state))){try{if(['prepared','paused'].includes(o.state)){inspect?.(o);throw Error('Inspect both linked stores; delivery is awaiting recovery or inspection');}diagnose(o);}catch(e){next.shortages.push({id:o.id,message:String(e.message??e).slice(0,240)});}}
  const text=JSON.stringify(validateLedger(next));if(text.length>30000)throw Error('Town Clerk ledger storage is full; original orders remain available');
  if(text!==JSON.stringify(previous))world.setDynamicProperty(key(v),text);return next;
 }
 function report(v){
  let available=true,reason='',ledger;
  try{ledger=sync(v);}catch(e){available=false;reason=e.message;ledger=load(v);}
  const orders=[...records.values()].filter(o=>o.village===v.id),shortages=available?(ledger.shortages??[]).map(s=>s.id+': '+s.message):[];
  for(const o of (available?[]:orders).filter(o=>!['completed','cancelled'].includes(o.state))){let why;try{if(['prepared','paused'].includes(o.state)){inspect?.(o);throw Error('Inspect both linked stores; delivery is awaiting recovery or inspection');}diagnose(o);}catch(e){why=e.message;}if(why)shortages.push(o.id+': '+why);}
  const missing=orders.filter(o=>!ledger.entries.some(e=>e.id===o.id)).length;
  return {ledger,available,text:[available?'Town Clerk at the civic desk':reason,`${ledger.entries.length}/64 retained transactions. ${missing} live orders not recorded.`,ledger.entries.length===64?'Ledger full: retained identities stay safe. Use Service orders for newer work.':'Records retain their identity after finished orders are archived.',...shortages,'Requests and pending deliveries are never counted as received goods or paid rewards.'].join('\n')};
 }
 return {ready,sync,report,page:(v,page)=>ledgerPage(sync(v),page),tick(){const villages=getVillages()??[];if(!villages.length)return;const v=villages[cursor++%villages.length];try{sync(v);}catch{/* Audit never blocks work or discards orders. */}}};
}
