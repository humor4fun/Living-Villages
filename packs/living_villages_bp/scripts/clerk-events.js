// Durable source receipts, independent of Clerk presence. Only acknowledged terminal
// rows may compact. The source receipt survives detail retirement and prevents recount.
import {validateLedger} from './clerk-ledger.js';
export const EVENT_LIMIT=64;
const terminal=o=>['completed','cancelled'].includes(o.state);
export const auditEvent=o=>o.id+':'+(o.state==='completed'?'committed':o.state==='cancelled'?'cancelled':'pending');
// SHA-256 over ASCII canonical audit fields (not native item data).
export function auditHash(text){
 const k=[0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2];
 if(!/^[\x00-\x7f]*$/.test(text))throw Error('Unsupported audit digest text');
 const bytes=Array.from(text,c=>c.charCodeAt(0)),bits=bytes.length*8;bytes.push(128);while(bytes.length%64!==56)bytes.push(0);for(let i=7;i>=0;i--)bytes.push(i>=4?0:(bits>>>i*8)&255);
 let h=[0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19];const rot=(x,n)=>(x>>>n)|(x<<(32-n));
 for(let at=0;at<bytes.length;at+=64){const w=[];for(let i=0;i<16;i++)w[i]=(bytes[at+i*4]<<24)|(bytes[at+i*4+1]<<16)|(bytes[at+i*4+2]<<8)|bytes[at+i*4+3];for(let i=16;i<64;i++){const a=w[i-15],b=w[i-2];w[i]=(w[i-16]+(rot(a,7)^rot(a,18)^(a>>>3))+w[i-7]+(rot(b,17)^rot(b,19)^(b>>>10)))|0;}
 let [a,b,c,d,e,f,g,j]=h;for(let i=0;i<64;i++){const t=(j+(rot(e,6)^rot(e,11)^rot(e,25))+((e&f)^(~e&g))+k[i]+w[i])|0,u=((rot(a,2)^rot(a,13)^rot(a,22))+((a&b)^(a&c)^(b&c)))|0;j=g;g=f;f=e;e=(d+t)|0;d=c;c=b;b=a;a=(t+u)|0;}h=h.map((x,i)=>(x+[a,b,c,d,e,f,g,j][i])|0);}
 return h.map(x=>(x>>>0).toString(16).padStart(8,'0')).join('');
}
export function eventJournal(value){
 validateLedger(value);if(value.version===2)return JSON.parse(JSON.stringify(value));
 return {version:2,next:1,through:0,archive:{count:0,committed:0,cancelled:0,digest:'0'.repeat(64)},entries:[],legacy:value.entries,legacyShortages:value.shortages??[],shortages:[]};
}
export function prepareEvent(value,order){
 if(typeof order.service!=='string'||!/^[_a-z][_a-z0-9]{0,63}$/.test(order.service))throw Error('Unsupported audit service identity; preserve original order');
 const next=eventJournal(value),event=auditEvent(order),ack=order.clerkAudit;
 if(ack&&(ack.version!==1||ack.village!==order.village||!Number.isSafeInteger(ack.sequence)||ack.sequence<1||ack.sequence>=next.next||!['pending','committed','cancelled'].some(k=>ack.event===order.id+':'+k)))throw Error('Unsupported source audit receipt; preserve order and ledger');
 const shortageIndex=(next.shortages??[]).findIndex(s=>s.id===order.id);next.shortages=(next.shortages??[]).filter(s=>s.id!==order.id);
 let row=next.entries.find(e=>e.id===order.id);
 if(!row&&ack){
  if(ack.version!==1||ack.village!==order.village||!Number.isSafeInteger(ack.sequence)||ack.sequence<1||ack.sequence>=next.next||typeof ack.event!=='string')throw Error('Saved audit receipt needs repair; keep the original order');
  if(ack.sequence<=next.through&&ack.event===event&&terminal(order))return {ledger:next,receipt:ack,retired:true};
  throw Error('Missing retained audit row; keep the original order and ledger');
 }
 if(row&&ack&&ack.sequence!==row.sequence)throw Error('Audit receipt identity changed; preserve saved records');
 if(!row){
  if(next.entries.length===EVENT_LIMIT){
   const candidates=next.entries.filter(e=>e.sealed&&terminal(e)).sort((a,b)=>a.sequence-b.sequence);const old=candidates[0];if(!old)throw Error('Audit recovery pending; keep finished orders until their receipts are saved');
   const a=next.archive;if(a.count>=Number.MAX_SAFE_INTEGER)throw Error('Audit archive counter exhausted; preserve ledger');
   a.digest=auditHash(a.digest+'\n'+old.sequence+'\n'+old.id+'\n'+old.event+'\n'+old.service+'\n'+old.state+((old.priority??'normal')==='normal'?'':'\npriority:'+old.priority));a.count++;a[old.state==='completed'?'committed':'cancelled']++;next.through=Math.max(next.through,old.sequence);next.entries.splice(next.entries.indexOf(old),1);
  }
  if(next.next>=Number.MAX_SAFE_INTEGER)throw Error('Audit identity counter exhausted; preserve orders');
  row={id:order.id,sequence:next.next++};next.entries.push(row);next.legacy=next.legacy.filter(e=>e.id!==order.id);
 }
 if(!terminal(row)){Object.assign(row,{service:order.service,state:order.state,reason:order.reason.slice(0,240),event,sealed:false});}
 if(row.state==='waiting')next.shortages.splice(shortageIndex<0?next.shortages.length:shortageIndex,0,{id:row.id,message:row.reason});
 else if(['prepared','paused'].includes(row.state))next.shortages.splice(shortageIndex<0?next.shortages.length:shortageIndex,0,{id:row.id,message:'Inspect both linked stores; delivery is awaiting recovery or inspection'});
 return {ledger:next,receipt:{version:1,village:order.village,sequence:row.sequence,event:row.event},retired:false};
}
export function sealEvent(value,id,receipt){
 const next=eventJournal(value),row=next.entries.find(e=>e.id===id);
 if(!row||row.sequence!==receipt.sequence||row.event!==receipt.event)throw Error('Audit receipt does not match retained event');
 row.sealed=terminal(row);return next;
}
export function createEventCapture({load,save,readOrder,writeOrder}){
 function capture(order){
  const current=readOrder(order.id);if(!current)throw Error('Original source order is no longer registered; do not recreate a finished event');
  const before=load(current.village),prepared=prepareEvent(before,current);
  if(JSON.stringify(before)!==JSON.stringify(prepared.ledger))save(current.village,prepared.ledger);if(prepared.retired)return;
  const acknowledged={...current,clerkAudit:prepared.receipt};if(JSON.stringify(current.clerkAudit)!==JSON.stringify(prepared.receipt))writeOrder(acknowledged);
  const sealed=sealEvent(prepared.ledger,current.id,prepared.receipt);if(JSON.stringify(sealed)!==JSON.stringify(prepared.ledger))save(current.village,sealed);
 }
 return {capture};
}

// Content-addressed bounded chunks publish before one root pointer. Cleanup runs
// before staging another image, so interruption cannot grow an orphan queue.
export function bedrockEventStorage(world,records){
 const root=id=>'living_villages:clerk_'+id,prefix=id=>'living_villages:clerk_data_'+encodeURIComponent(id)+':';
 function load(id){
  const raw=world.getDynamicProperty(root(id));
  if(raw===undefined){if([...records.values()].some(o=>o.village===id&&o.clerkAudit))throw Error('Saved audit ledger is missing; preserve original orders');return {version:1,entries:[]};}
  let value=JSON.parse(raw);if(value.journal){const r=value.journal;if(!/^[0-9a-f]{64}$/.test(r.hash)||!Number.isInteger(r.chunks)||r.chunks<1||r.chunks>8||!Number.isInteger(r.length)||r.length<1||r.length>128000||r.chunks!==Math.ceil(r.length/16000))throw Error('Invalid saved audit manifest');let text='';for(let n=0;n<r.chunks;n++){const chunk=world.getDynamicProperty(prefix(id)+r.hash+':'+n);if(typeof chunk!=='string'||chunk.length>16000)throw Error('Missing saved audit chunk; preserve original orders');text+=chunk;}if(text.length!==r.length||auditHash(text)!==r.hash)throw Error('Saved audit digest mismatch; preserve original orders');value=JSON.parse(text);}
  return validateLedger(value);
 }
 function save(id,value){
  validateLedger(value);const text=JSON.stringify(value).replace(/[\u007f-\uffff]/g,c=>'\\u'+c.charCodeAt(0).toString(16).padStart(4,'0'));if(text.length>128000)throw Error('Bounded audit image exceeds storage budget; preserve original orders');
  const current=JSON.parse(world.getDynamicProperty(root(id))??'null'),active=current?.journal?.hash;
  for(const key of world.getDynamicPropertyIds().filter(k=>k.startsWith(prefix(id))&&!k.startsWith(prefix(id)+active+':')))world.setDynamicProperty(key,undefined);
  const hash=auditHash(text),chunks=Math.ceil(text.length/16000);
  for(let n=0;n<chunks;n++){const key=prefix(id)+hash+':'+n,part=text.slice(n*16000,(n+1)*16000);world.setDynamicProperty(key,part);if(world.getDynamicProperty(key)!==part)throw Error('Audit chunk write did not commit');}
  const manifest=JSON.stringify({journal:{hash,chunks,length:text.length}});world.setDynamicProperty(root(id),manifest);if(world.getDynamicProperty(root(id))!==manifest)throw Error('Audit manifest write did not commit');
  for(const key of world.getDynamicPropertyIds().filter(k=>k.startsWith(prefix(id))&&!k.startsWith(prefix(id)+hash+':')))world.setDynamicProperty(key,undefined);
 }
 return {load,save};
}
