import {REPORT_PRIORITIES,reportOrder,reportPriorityLabel} from './clerk-reports.js';
// Audit identity is retained, never an inventory or an authority to replay work.
export const CLERK_LIMIT=64;
export function validateLedger(value){
 if(!value||![1,2].includes(value.version)||!Array.isArray(value.entries)||value.entries.length>CLERK_LIMIT)throw Error('Unsupported Town Clerk ledger; preserve saved records');
 if(value.shortages!==undefined&&(!Array.isArray(value.shortages)||value.shortages.length>32||value.shortages.some(s=>!s||typeof s.id!=="string"||typeof s.message!=="string"||s.message.length>240)))throw Error("Invalid saved Clerk shortage records; preserve ledger");
 if(value.version===2){
  if(!Number.isSafeInteger(value.next)||value.next<1||!Number.isSafeInteger(value.through)||value.through<0||value.through>=value.next||!Array.isArray(value.legacy)||value.legacy.length>64)throw Error('Invalid audit retention boundary; preserve ledger');
  validateLedger({version:1,entries:value.legacy,shortages:value.legacyShortages??[]});const a=value.archive;
  if(!a||!['count','committed','cancelled'].every(k=>Number.isSafeInteger(a[k])&&a[k]>=0)||a.count!==a.committed+a.cancelled||a.count>=value.next||(a.count===0)!==(value.through===0)||!/^([0-9a-f]{64})$/.test(a.digest))throw Error('Invalid compacted audit identity; preserve ledger');
  const sequences=new Set();for(const e of value.entries){if(!Number.isSafeInteger(e.sequence)||e.sequence<1||e.sequence>=value.next||sequences.has(e.sequence)||typeof e.sealed!=='boolean'||e.sealed&&!['completed','cancelled'].includes(e.state))throw Error('Invalid retained audit receipt');sequences.add(e.sequence);}
 }
 const seen=new Set();
 for(const e of value.entries){if(e.priority!==undefined&&!REPORT_PRIORITIES.includes(e.priority))throw Error('Invalid saved report priority; preserve record');if(!e||typeof e.id!=='string'||!/^[-\w:]{1,100}$/.test(e.id)||seen.has(e.id)||typeof e.service!=='string'||!['queued','waiting','working','prepared','paused','completed','cancelled'].includes(e.state)||typeof e.reason!=='string'||e.reason.length>240||e.event!==e.id+':'+(e.state==='completed'?'committed':e.state==='cancelled'?'cancelled':'pending'))throw Error('Invalid Town Clerk audit identity; preserve ledger');seen.add(e.id);}
 return value;
}
export const ledgerRows=ledger=>{const rows=new Map();for(const r of [...ledger.entries,...(ledger.legacy??[]),...(ledger.workEntries??[])]){const old=rows.get(r.id);if(!old||!['completed','committed','cancelled'].includes(old.state)&&['completed','committed','cancelled'].includes(r.state))rows.set(r.id,r);}return [...rows.values()].sort(reportOrder);};
export function ledgerPage(ledger,page=0){
 const rows=ledgerRows(ledger);
 validateLedger(ledger);if(!Number.isInteger(page)||page<0||page>=Math.max(1,rows.length))throw Error('Choose an existing ledger page');
 return ['Town Clerk · page '+(page+1),'A copy of recorded status; no payment promise.',...rows.slice(page,page+1).flatMap(e=>[
  e.event,'Report priority: '+reportPriorityLabel(e.priority)+' (reports only)',
  (e.label??({native_delivery:'Depot delivery',baker_bread:'Bread order',storekeeper_sort:'Store sorting',clerk_copy:'Ledger copy'}[e.service]??'Service order'))+': '+(['completed','committed'].includes(e.state)?(e.label?'Committed work; no goods or reward balance':'Committed delivery'):e.state==='cancelled'?'Cancelled, no delivery promised':'Not a committed delivery: '+({queued:'Requested',requested:'Requested',waiting:'Waiting for supplies or staff',working:'In progress',pending:'Pending source confirmation',prepared:'Awaiting delivery confirmation',paused:'Needs inspection',blocked:'Blocked',unknown:'Unknown outcome'}[e.state]??e.state)),
  ...(e.label?[e.reason]:[]),...(ledger.shortages??[]).filter(s=>s.id===e.id).map(s=>'Needs attention: '+s.message),...((ledger.legacy??[]).some(old=>old.id===e.id)?ledger.legacyShortages??[]:[]).filter(s=>s.id===e.id).map(s=>'Previous shortage observation: '+s.message)])].join('\n');
}
