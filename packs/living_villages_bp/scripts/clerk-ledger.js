// Audit identity is retained, never an inventory or an authority to replay work.
export const CLERK_LIMIT=64;
export function validateLedger(value){
 if(!value||value.version!==1||!Array.isArray(value.entries)||value.entries.length>CLERK_LIMIT)throw Error('Unsupported Town Clerk ledger; preserve saved records');
 if(value.shortages!==undefined&&(!Array.isArray(value.shortages)||value.shortages.length>32||value.shortages.some(s=>!s||typeof s.id!=="string"||typeof s.message!=="string"||s.message.length>240)))throw Error("Invalid saved Clerk shortage records; preserve ledger");
 const seen=new Set();
 for(const e of value.entries){if(!e||typeof e.id!=='string'||!/^[-\w:]{1,100}$/.test(e.id)||seen.has(e.id)||typeof e.service!=='string'||!['queued','waiting','working','prepared','paused','completed','cancelled'].includes(e.state)||typeof e.reason!=='string'||e.reason.length>240||e.event!==e.id+':'+(e.state==='completed'?'committed':e.state==='cancelled'?'cancelled':'pending'))throw Error('Invalid Town Clerk audit identity; preserve ledger');seen.add(e.id);}
 return value;
}
export function updateLedger(value,orders){
 const next=JSON.parse(JSON.stringify(validateLedger(value)));
 for(const o of orders){
  const index=next.entries.findIndex(e=>e.id===o.id);
  if(index<0&&next.entries.length===CLERK_LIMIT)continue;
  if(index>=0&&["completed","cancelled"].includes(next.entries[index].state))continue;
  // One transaction row; recovery observations replace it, never append a delivery.
  const e={id:o.id,service:o.service,state:o.state,reason:o.reason.slice(0,240),event:o.id+':'+(o.state==='completed'?'committed':o.state==='cancelled'?'cancelled':'pending')};
  if(index<0)next.entries.push(e);else next.entries[index]=e;
 }
 return validateLedger(next);
}
export function ledgerPage(ledger,page=0){
 validateLedger(ledger);if(!Number.isInteger(page)||page<0||page>=Math.max(1,ledger.entries.length))throw Error('Choose an existing ledger page');
 return ['Town Clerk · page '+(page+1),'A copy of recorded status; no payment promise.',...ledger.entries.slice(page,page+1).flatMap(e=>[e.event,({native_delivery:'Depot delivery',baker_bread:'Bread order',storekeeper_sort:'Store sorting',clerk_copy:'Ledger copy'}[e.service]??'Service order')+': '+(e.state==='completed'?'Committed delivery':e.state==='cancelled'?'Cancelled, no delivery promised':'Not a committed delivery: '+({queued:'Requested',waiting:'Waiting for supplies or staff',working:'In progress',prepared:'Awaiting delivery confirmation',paused:'Needs inspection'}[e.state]??e.state)),...(ledger.shortages??[]).filter(s=>s.id===e.id).map(s=>'Needs attention: '+s.message)])].join('\n');
}
