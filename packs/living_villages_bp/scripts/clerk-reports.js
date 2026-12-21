import {auditHash} from './clerk-events.js';
export const REPORT_PRIORITIES=['normal','attention','first'];
export const reportPriorityLabel=p=>({normal:'Normal',attention:'For attention',first:'Report first'}[p??'normal']);
export const reportRank=p=>REPORT_PRIORITIES.indexOf(p??'normal');
export function reportOrder(a,b){return reportRank(b.priority)-reportRank(a.priority)||(a.id<b.id?-1:a.id>b.id?1:0);}
export const reportId=(kind,key)=>'work-'+kind+':'+auditHash(String(key));
export const emptyReports=()=>({version:1,next:1,rows:[],streams:{},archive:{count:0,digest:'0'.repeat(64)},gap:''});
const states=['requested','pending','blocked','committed','cancelled','unknown'];
export function validateReports(v){
 if(!v||v.version!==1||!Number.isSafeInteger(v.next)||v.next<1||!Array.isArray(v.rows)||v.rows.length>64||!v.streams||Object.keys(v.streams).length>4096||!v.archive||!Number.isSafeInteger(v.archive.count)||v.archive.count<0||!/^[a-f0-9]{64}$/.test(v.archive.digest)||typeof v.gap!=='string'||v.gap.length>240)throw Error('Work report history needs inspection; native journals are unchanged');
 const seen=new Set();for(const r of v.rows){if(!r||r.owner!==undefined&&(typeof r.owner!=='string'||r.owner.length>100)||typeof r.id!=='string'||r.id.length>100||seen.has(r.id)||!states.includes(r.state)||!Number.isSafeInteger(r.ordinal)||r.ordinal<0||typeof r.stream!=='string'||r.stream.length>100||typeof r.reason!=='string'||r.reason.length>240||typeof r.label!=='string'||r.label.length>80||!REPORT_PRIORITIES.includes(r.priority??'normal')||r.event!==r.id+':'+r.state)throw Error('Unsupported work report; preserve history');seen.add(r.id);}
 for(const s of Object.values(v.streams))if(!s||!Number.isSafeInteger(s.ordinal)||s.ordinal<0||typeof s.id!=='string'||s.id.length>100||!states.includes(s.state)||!REPORT_PRIORITIES.includes(s.priority??'normal'))throw Error('Invalid source report cursor; preserve history');
 return v;
}
// An observation is never permission to perform work. Serial source streams own
// ordinals; retired detail cannot be re-admitted by a stale recovery callback.
export function observeReport(value,event){
 validateReports(value);if(!event||!states.includes(event.state)||!Number.isSafeInteger(event.ordinal)||event.ordinal<0||!/^[-\w:]{1,100}$/.test(event.id)||!/^[-\w:]{1,100}$/.test(event.stream))throw Error('Invalid authoritative work identity');
 const v=JSON.parse(JSON.stringify(value)),s=v.streams[event.stream],old=v.rows.find(r=>r.id===event.id);
 if(!old&&s&&(event.ordinal<s.ordinal||event.ordinal===s.ordinal&&(s.id!==event.id||s.state===event.state||['committed','cancelled'].includes(s.state))))return v;
 if(!s&&Object.keys(v.streams).length===4096){v.gap='Report source capacity reached. Other journal outcomes are unknown here; original work continues.';return v;}
 if(old&&(old.ordinal!==event.ordinal||old.stream!==event.stream))throw Error('Work source identity changed; preserve history');
 if(old&&['committed','cancelled'].includes(old.state))return v;
 if(!old&&s&&s.id!==event.id&&!['committed','cancelled','unknown'].includes(s.state)){
  const prior=v.rows.find(r=>r.id===s.id);if(prior){prior.state='unknown';prior.event=prior.id+':unknown';prior.reason='Source retired without a retained final receipt; outcome unknown';}
 }
 if(event.ordinal>(s?.ordinal??0)+1)v.gap='Earlier source outcomes without retained receipts are unknown; no historical goods or rewards inferred.';
 if(!old&&v.rows.length===64){const retired=v.rows.shift();v.archive.digest=auditHash(v.archive.digest+'\n'+retired.id+'\n'+retired.ordinal+'\n'+retired.event+'\n'+(retired.priority??'normal'));v.archive.count++;}
 if(v.next>=Number.MAX_SAFE_INTEGER||v.archive.count>=Number.MAX_SAFE_INTEGER)throw Error('Report identity capacity exhausted; preserve history');
 const row=old??{id:event.id,sequence:v.next++,priority:s?.id===event.id?s.priority??'normal':'normal'};
 Object.assign(row,{stream:event.stream,ordinal:event.ordinal,state:event.state,label:String(event.label).slice(0,80),reason:String(event.reason??'').slice(0,240),event:event.id+':'+event.state});if(event.owner!==undefined){if(typeof event.owner!=='string'||event.owner.length>100)throw Error('Invalid work owner');row.owner=event.owner;}if(!old)v.rows.push(row);
 if(!s||event.ordinal>=s.ordinal)v.streams[event.stream]={id:event.id,ordinal:event.ordinal,state:row.state,priority:row.priority};
 return validateReports(v);
}
export function prioritizeReports(value,id,priority){
 validateReports(value);if(!REPORT_PRIORITIES.includes(priority))throw Error('Choose Normal, For attention or Report first');const v=JSON.parse(JSON.stringify(value)),row=v.rows.find(r=>r.id===id);if(!row)throw Error('That report detail has archived; choose a retained record');row.priority=priority;if(v.streams[row.stream]?.id===id)v.streams[row.stream].priority=priority;return v;
}
export function reportStorage(world){
 const key=id=>'living_villages:work_report_'+encodeURIComponent(id),prefix=id=>key(id)+':';
 function load(id){const raw=world.getDynamicProperty(key(id));if(raw===undefined)return emptyReports();const m=JSON.parse(raw);if(m.version!==1||!Number.isInteger(m.chunks)||m.chunks<1||m.chunks>100||!Number.isInteger(m.length)||m.length<1||m.length>1600000||m.chunks!==Math.ceil(m.length/16000)||!/^[a-f0-9]{64}$/.test(m.hash))throw Error('Work report storage needs inspection; original journals unchanged');let text='';for(let n=0;n<m.chunks;n++){const s=world.getDynamicProperty(prefix(id)+m.hash+':'+n);if(typeof s!=='string')throw Error('Work report pages unavailable; preserve originals');text+=s;}if(text.length!==m.length||auditHash(text)!==m.hash)throw Error('Work report readback differs; preserve originals');return validateReports(JSON.parse(text));}
 function save(id,v){validateReports(v);const text=JSON.stringify(v).replace(/[\u007f-\uffff]/g,c=>'\\u'+c.charCodeAt(0).toString(16).padStart(4,'0'));if(text.length>1600000)throw Error('Work report budget reached; original journals unchanged');const hash=auditHash(text),chunks=Math.ceil(text.length/16000),old=JSON.parse(world.getDynamicProperty(key(id))??'null');for(const k of world.getDynamicPropertyIds().filter(k=>k.startsWith(prefix(id))&&!k.startsWith(prefix(id)+old?.hash+':')))world.setDynamicProperty(k,undefined);for(let n=0;n<chunks;n++){const k=prefix(id)+hash+':'+n,s=text.slice(n*16000,(n+1)*16000);world.setDynamicProperty(k,s);if(world.getDynamicProperty(k)!==s)throw Error('Work report page was not saved');}const m=JSON.stringify({version:1,hash,chunks,length:text.length});world.setDynamicProperty(key(id),m);if(world.getDynamicProperty(key(id))!==m)throw Error('Work report header was not saved');for(const k of world.getDynamicPropertyIds().filter(k=>k.startsWith(prefix(id))&&!k.startsWith(prefix(id)+hash+':')))world.setDynamicProperty(k,undefined);}
 return {load,save,capture(id,e){const before=load(id),after=observeReport(before,e);if(JSON.stringify(before)!==JSON.stringify(after))save(id,after);return after;}};
}
