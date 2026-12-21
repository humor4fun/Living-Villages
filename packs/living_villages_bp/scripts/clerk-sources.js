import {reportId} from './clerk-reports.js';
const text=x=>String(x??'');
export const sourceEvent=(kind,stream,key,ordinal,state,label,reason='')=>({id:reportId(kind,key),stream:reportId(kind,stream),ordinal,state,label,reason});
// These are source-side counters/identities, not item codecs. Do not infer a
// successful native handoff just because a pending field disappeared.
export function workerSources(previous,job){
 const meta=JSON.parse(JSON.stringify(previous?.clerkSource??job.clerkSource??{version:1,next:1,active:{}}));if(meta.version!==1||!Number.isSafeInteger(meta.next)||meta.next<1||!meta.active||Object.keys(meta.active).length>12)throw Error('Worker report source unavailable');
 meta.receipts??={};meta.counters??={};if(Object.keys(meta.receipts).length>10||Object.keys(meta.counters).length>10||Object.values(meta.counters).some(n=>!Number.isSafeInteger(n)||n<0||n>=Number.MAX_SAFE_INTEGER))throw Error('Worker report identity needs inspection');
 const root=job.id+':'+(job.clerkGeneration??'legacy');
 const events=[],fields=['task','cropPlan','garden','pending','birth','colony','infraReceipt','trailAppend','signPending','upgradePlan'];
 for(const field of fields){
  const value=job[field],prior=meta.active[field];
  if(field==='pending'&&value?.nativeFarmer){if(prior){meta.receipts[field]={...prior,state:'unknown',reason:'Native carrier now owns this work; earlier projection outcome unknown'};delete meta.active[field];}continue;} // Native carrier is the authority, not its projection.
  let identity;if(value){identity=field==='task'?text(value.kind)+':'+text(value.trail??JSON.stringify(value.site??null)):field==='birth'?text(value.token):field==='pending'?prior?.key??'active':field==='cropPlan'?'configured-field':field==='garden'?JSON.stringify(value.origin??value.site??null):text(value.id??value.token??'active');}
  if(prior&&(!value||identity!==prior.key)){
   const result=job.clerkOutcome?.[field],state=result===prior.id?'committed':job.clerkCancelWork===field?'cancelled':'unknown';
   meta.receipts[field]={...prior,state,reason:state==='unknown'?'Work ended without confirmed completion; inspect the original work area and stores':state==='cancelled'?'Player cancelled this work request':'Confirmed work after physical handoff'};delete meta.active[field];
  }
  if(value){let current=meta.active[field];if(!current){if(meta.next>=Number.MAX_SAFE_INTEGER)throw Error('Worker report sequence exhausted');meta.next++;const ordinal=(meta.counters[field]??0)+1;meta.counters[field]=ordinal;current={...sourceEvent('worker',root+':'+field,root+':'+field+':'+ordinal,ordinal,'requested',({task:'Worker work request',cropPlan:'Field tending request',garden:'Garden tending request',pending:'Worker supply handoff',birth:'Livestock care order',colony:'Settlement founding request',infraReceipt:'Public works confirmation',trailAppend:'Trail work',signPending:'Sign work',upgradePlan:'Public works upgrade request'}[field])),key:identity,owner:job.id};meta.active[field]=current;}
   const state=field==='task'||field==='cropPlan'||field==='garden'?'requested':'pending';events.push({...current,state,reason:state==='requested'?'Saved work request; no delivered output promised':'Load the worker, work area and original linked stores; clear output room'});
  }
 }
 const next={...job,clerkSource:meta};delete next.clerkOutcome;delete next.clerkCancelWork;return {job:next,events:[...Object.values(meta.receipts),...events]};
}
export function farmerSource(r,carrier){return sourceEvent('field',r.staff,carrier+':'+r.sequence,r.sequence,r.phase==='done'?(r.reportOutcome==='committed'?'committed':r.reportOutcome==='cancelled'?'cancelled':'unknown'):'pending','Field custody transaction',r.phase==='done'?(r.reportOutcome==='committed'?'Confirmed field handoff; no future harvest promised':r.reportOutcome==='cancelled'?'Field action cancelled; inspect the original pack and store':'Old field record does not prove its final outcome'):'Load the original field and store; field work awaits confirmation');}
export function constructionRequest(v){
 const current=v.pending??v.project;if(!current)return null;const key=text(current.id)+':'+text(current.variant);
 let s=v.clerkConstruction;if(!s||s.closed||s.key!==key){const ordinal=Math.max(v.clerkConstructionNext??1,(v.completed?.length??0)+1);if(!Number.isSafeInteger(ordinal)||ordinal>=Number.MAX_SAFE_INTEGER)throw Error('Construction report sequence unavailable');s={key,ordinal,id:reportId('construction',v.id+':'+ordinal)};v.clerkConstruction=s;v.clerkConstructionNext=ordinal+1;}
 return {id:s.id,stream:reportId('construction',v.id),ordinal:s.ordinal,state:v.blocked?'blocked':v.pending?'pending':'requested',label:'Construction work order',reason:v.blocked?'Clear a suitable plot and check the required building materials':v.pending?'Saved construction journal awaits its next stage':'Selected construction request; not a completed building'};
}
export function constructionSources(v){
 const result=v.clerkConstructionLast?[v.clerkConstructionLast]:[],current=v.pending??v.project,s=v.clerkConstruction,request=current&&s?{id:s.id,stream:reportId('construction',v.id),ordinal:s.ordinal,state:v.blocked?'blocked':v.pending?'pending':'requested',label:'Construction work order',reason:v.blocked?'Clear a suitable plot and check materials':v.pending?'Saved construction journal':'Selected construction request'}:null;if(request)result.push(request);
 for(const b of v.completed??[])if(b.clerkConstruction)result.push({id:b.clerkConstruction.id,stream:reportId('construction',v.id),ordinal:b.clerkConstruction.ordinal,state:'committed',label:'Construction work order',reason:'Authoritative completed-building record; no item quantities or rewards inferred'});
 if((v.completed??[]).some(b=>!b.clerkConstruction))result.push(sourceEvent('legacy',v.id,v.id,0,'unknown','Earlier construction history','Legacy building records lack transaction receipts; earlier work outcomes are unknown'));
 return result.sort((a,b)=>a.ordinal-b.ordinal);
}
export function machineSources(previous,next){
 const pending=next.pending??next.packet,oldPending=previous?.pending??previous?.packet;
 const old={id:'machine:'+next.kind+':'+JSON.stringify(next.at)+':'+(next.clerkGeneration??'legacy'),village:next.clerkVillage,role:'machine',pending:oldPending,clerkSource:previous?.clerkSource};
 const outcome=typeof next.clerkMachineOutcome?.id==='string'&&next.clerkMachineOutcome.id===old.clerkSource?.active?.pending?.id?next.clerkMachineOutcome.state:null;
 const job={...old,pending,clerkSource:next.clerkSource,clerkOutcome:oldPending&&!pending&&outcome==='committed'?{pending:old.clerkSource?.active?.pending?.id}:undefined,clerkCancelWork:oldPending&&!pending&&outcome==='cancelled'?'pending':undefined};
 const result=workerSources(old,job);return {meta:result.job.clerkSource,events:result.events.map(e=>({...e,label:next.kind==='quarry'?'Quarry custody transaction':'Pump shipment custody'}))};
}
export function caravanSource(r){return sourceEvent('caravan',r.origin+':'+r.legs[0],r.id,r.sequence,r.phase==='delivered'&&r.bags.every(b=>b.removed)?'committed':['wreck','lost'].includes(r.phase)?'unknown':r.phase==='forming'?'requested':'pending','Caravan shipment',r.phase==='delivered'?'Destination saved its incoming cargo receipt and carrier cleanup; no player inventory quantities counted':r.phase==='lost'||r.phase==='wreck'?'Cargo source lost or wrecked; delivery outcome unknown':'Load the original caravan and unload its cargo at the destination');}
