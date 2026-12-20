import {explorerArrived,explorerFeet,explorerTraversal,explorerOccupies} from './explorer-motion.js';
import {EXPLORER_BOOK_ID,EXPLORER_PAYLOAD,physicalReport,encodePhysicalReport,writeItemReport,itemReport,prepareItemReport} from './explorer-report.js';
import {EXPLORER_OBJECTIVES,EXPLORER_LIMITS,observeExplorer,retainExplorerEvidence,explorerReports} from './explorer-evidence.js';
import {workerDistance} from './worker-catalog.js';
import {farmerHoused} from './farmer-plan.js';
const BOOK_KEY=EXPLORER_BOOK_ID;
const directions=[[0,-1],[1,0],[0,1],[-1,0]],point=a=>({x:a[0],y:a[1],z:a[2]}),coords=p=>[p.x,p.y,p.z];

export function createExplorerExpeditions(api){
 const {read,stores,put,go,getJob}=api;
 const halt=(job,actor)=>{api.stopTravel?.(job.id);actor?.triggerEvent?.('living_villages:worker_stop');};
 const safe=(p,job)=>explorerTraversal(read,p,api.protectedAt,job.id),arrived=(actor,p)=>explorerArrived(actor,p,read,api.protectedAt,actor.id);
 function configure(job,v,actor,objective,direction,budget=64){
  if(job.role!=='explorer'||job.pending||job.surveyUpdate||job.task)throw Error('Choose an idle Explorer; finish its retained expedition first');
  if(![64,256,1000].includes(budget)||!EXPLORER_OBJECTIVES.includes(objective)||!Number.isInteger(direction)||direction<0||direction>3)throw Error('Choose a survey objective and cardinal direction');
  if(!actor?.isValid)throw Error('Explorer is absent or unloaded');
  if(!job.store||workerDistance(actor.location,job.store)>8)throw Error('Link an accessible archive chest/barrel and bring the Explorer within eight blocks before departure');
  stores.container(job.store);const start=explorerFeet(actor,read);
  if(!explorerOccupies(actor,start,read,api.protectedAt,job.id))throw Error('Explorer needs a safe loaded departure point');
  const retained=api.trailsFor(v.id).find(t=>t.survey?.staff===job.id&&t.survey.stage!=='delivered');if(retained)return put({...job,surveyActive:true,task:{kind:'explore',trail:retained.id}});
  const n=job.expeditions??0,id=job.id+'_'+n;if(api.getTrail(id))throw Error('Explorer identity already exists; preserve retained evidence');
  const [dx,dz]=directions[direction];
  api.saveTrail({version:1,id,from:v.id,to:null,direction,goal:[start.x+dx*budget,start.y,start.z+dz*budget],points:[coords(start)],complete:false,road:null,survey:{version:1,staff:job.id,objective,budget,archive:{...job.store},revision:0,stage:'preparing',cursor:0,sampled:-1,observations:[],segments:[],pending:null}});
  return put({...job,surveyActive:true,task:{kind:'explore',trail:id},expeditions:n+1});
 }
 function publish(job,t,s,points=t.points){
  const next={...t,points,survey:{...s,reportRevision:(t.survey.reportRevision??0)+1}},raw=encodePhysicalReport(physicalReport(next));
  let inventory=stores.container({entity:job.id}),slots=books(inventory,t.id);
  if(!slots.length&&s.stage==='delivered'&&job.surveyDelivery){inventory=stores.container(s.archive);slots=books(inventory,t.id);}
  if(slots.length!==1)throw Error('Restore exactly one original report book to its native owner before writing');
  writeItemReport(inventory,slots[0],raw);return api.saveTrail(next);
 }
 function books(inv,id){const found=[];for(let i=0;i<inv.size;i++){const item=inv.getItem(i);if(item?.typeId==='minecraft:writable_book'&&item.getDynamicProperty?.(BOOK_KEY)===id)found.push(i);}return found;}
 function finishDelivery(job,t){
  const s=t.survey,from=stores.container({entity:job.id}),to=stores.container(s.archive),carried=books(from,t.id),delivered=books(to,t.id);
  if(carried.length+delivered.length!==1)throw Error('Locate exactly one original Explorer report book in pack/archive; no book is recreated');
  if(delivered.length){publish(job,t,{...s,stage:'delivered'});return put({...job,surveyDelivery:null});}
  if(!arrived(api.entity(job.id),point(t.points[0]))||workerDistance(api.entity(job.id).location,s.archive)>8)throw Error('Return physically to the archive before native report delivery');
  let slot=-1;for(let i=0;i<to.size;i++)if(!to.getItem(i)){slot=i;break;}if(slot<0)throw Error('Archive is full; original report book stays in its native pack');
  if(typeof from.moveItem!=='function')throw Error('Native whole-stack report transfer unavailable; original book retained');
  job=put({...job,surveyDelivery:{trail:t.id}});from.moveItem(carried[0],slot,to);
  // An exception after move is recovered by the unique native book identity.
  return finishDelivery(job,t);
 }
 function recover(job){if(job.surveyDelivery){const t=api.getTrail(job.surveyDelivery.trail);if(!t?.survey)throw Error('Preserve report receipt: original expedition missing');return finishDelivery(job,t);}const update=job.surveyUpdate;if(!update)return job;const t=api.getTrail(update.trail);
  if(!t?.survey)throw Error('Retain Explorer journal: original expedition is missing');
  if(t.survey.revision<update.survey.revision){if(t.survey.revision+1!==update.survey.revision)throw Error('Explorer revision gap; retain native custody');publish(job,t,update.survey);}
  return put({...job,surveyUpdate:null});
 }
 function spend(job,t,cost,next){
  const raw=encodePhysicalReport(physicalReport({...t,survey:{...next,reportRevision:(t.survey.reportRevision??0)+1}})),inventory=stores.container({entity:job.id}),slots=books(inventory,t.id);if(slots.length!==1)throw Error('Restore original report before supply debit');prepareItemReport(inventory.getItem(slots[0]),raw);
  const plan=stores.plan([{entity:job.id}],cost);
  return stores.commit(job,{...plan,blocks:[],conservative:true,next:{surveyUpdate:{trail:t.id,survey:{...next,revision:t.survey.revision+1}}}});
 }
 function step(job,v,actor,now){
  if(job.surveyUpdate||job.surveyDelivery){recover(job);return;}
  const t=api.getTrail(job.task?.trail);if(!t?.survey)throw Error('Choose an Explorer expedition objective in worker controls');
  let s=t.survey;if(s.staff!==job.id)throw Error('Explorer ownership changed; retained evidence is preserved');
  if(s.stage==='delivered')throw Error('Explorer report delivered; read archive findings before clearing the expedition');
  if(!farmerHoused(v,job.id,read))throw Error('Explorer needs an intact assigned home bed');
  const bag={entity:job.id},counts=stores.counts([bag]);
  // Check ordinary equipment without committing the speculative wear plan.
  stores.plan([bag],{},[],i=>i.typeId.endsWith('_shovel'));
  if(!counts['minecraft:compass'])throw Error('Carry a real compass for mapping');
  if(s.stage==='preparing'&&!arrived(actor,point(t.points[0]))){if(!explorerOccupies(actor,point(t.points[0]),read,api.protectedAt,job.id))throw Error('Explorer displaced from safe departure cell');go(job,actor,point(t.points[0]),now);return;}
  const inv=stores.container(bag);let carried=books(inv,t.id);
  if(s.stage==='preparing'&&!carried.length){let slot=-1;for(let i=0;i<inv.size;i++){const book=inv.getItem(i);if(book?.typeId==='minecraft:writable_book'&&book.getDynamicProperty?.(BOOK_KEY)===undefined&&book.getDynamicProperty?.(EXPLORER_PAYLOAD)===undefined){slot=i;break;}}
   if(slot<0)throw Error('Carry an unassigned native writable book for the report');writeItemReport(inv,slot,encodePhysicalReport(physicalReport(t)),true);carried=books(inv,t.id);
  }
  if(carried.length!==1)throw Error('Restore the original native report book in the carried pack');
  if(inv.getItem(carried[0]).getDynamicProperty(EXPLORER_PAYLOAD)===undefined)writeItemReport(inv,carried[0],encodePhysicalReport(physicalReport(t)));
  prepareItemReport(inv.getItem(carried[0]),itemReport(inv.getItem(carried[0])));
  if(s.stage==='preparing'){
   for(const [id,n] of Object.entries({bread:1+2*Math.floor((s.budget??64)/16),torch:1+Math.floor((s.budget??64)/16),paper:1,ink_sac:1}))if((counts['minecraft:'+id]??0)<n)throw Error('Expedition departure needs '+n+' '+id+' in the carried pack');
   spend(job,t,{paper:1,ink_sac:1},{...s,stage:'outbound'});return;
  }
  const path=t.points,current=point(path.at(-1));
  if(s.stage==='outbound'){
   if(s.pending){const target=point(s.pending),state=safe(target,job);
    if(state!=='walkable'){halt(job,actor);publish(job,t,{...s,pending:null,stage:'returning',cursor:path.length-1,segments:[...s.segments,{from:path.at(-1),to:s.pending,state}]});return;}
    if(!arrived(actor,target)){go(job,actor,target,now);return;}
    halt(job,actor);
    // Appending requires an actual adjacent arrival, never navigation acceptance.
    publish(job,t,{...s,pending:null},[...path,s.pending]);return;
   }
   if(!arrived(actor,current)){if(explorerOccupies(actor,current,read,api.protectedAt,job.id)){go(job,actor,current,now);return;}halt(job,actor);throw Error('Explorer displaced from recorded trail; bring it back to the last walked point');}
   const index=path.length-1;
   if(s.sampled!==index){
    const sample=observeExplorer(read,current,s.objective);
    let observations;try{observations=retainExplorerEvidence(s.observations,sample.observations,index);prepareItemReport(inv.getItem(carried[0]),encodePhysicalReport(physicalReport({...t,survey:{...s,observations,reportRevision:(s.reportRevision??0)+1}})));}catch{publish(job,t,{...s,stage:'returning',cursor:index,reason:'Observation budget reached; retained evidence is full'});return;}
    const next={...s,sampled:index,observations,...(sample.unknown?{incompleteSurvey:true}:{})};
    if(index%16===0){spend(job,t,{bread:1,torch:1},next);return;}
    publish(job,t,next);return;
   }
   const destination=api.getVillages().find(other=>other.id!==v.id&&workerDistance(other.center,current)<24)??api.discover?.(current,v);
   if(destination&&destination.id!==v.id){publish(job,{...t,to:destination.id,complete:true},{...s,stage:'returning',cursor:index,reason:'Physically reached a loaded settlement connection'});return;}
   if(index&&index%48===0)api.considerSite?.(job,v,current,t.id);
   if(index>=(s.budget??64)){publish(job,t,{...s,stage:'returning',cursor:index,reason:'Bounded objective completed; terrain beyond endpoint unknown'});return;}
   const [dx,dz]=directions[t.direction];let target=null,unknown=false;
   for(const dy of [0,1,-1]){const p={x:current.x+dx,y:current.y+dy,z:current.z+dz},state=safe(p,job);unknown||=state==='unknown';if(state==='walkable'){target=p;break;}}
   if(!target){publish(job,t,{...s,stage:'returning',cursor:index,segments:[...s.segments,{from:path.at(-1),to:coords({...current,x:current.x+dx,z:current.z+dz}),state:unknown?'unknown':'blocked'}]});return;}
   publish(job,t,{...s,pending:coords(target)});return;
  }
  if(s.stage==='returning'){
   const target=point(path[s.cursor]),state=safe(target,job);if(state!=='walkable'){halt(job,actor);const seg={from:path[Math.min(path.length-1,s.cursor+1)],to:path[s.cursor],state};if(!s.segments.some(e=>JSON.stringify(e)===JSON.stringify(seg)))publish(job,t,{...s,segments:[...s.segments,seg]});throw Error('Return segment '+s.cursor+' '+state+'; repair/load the original walking route; pack and findings retained');}
   if(!arrived(actor,target)){go(job,actor,target,now);return;}
   halt(job,actor);
   if(s.cursor>0){const next={...s,cursor:s.cursor-1};if(s.cursor%16===0)spend(job,t,{bread:1},next);else publish(job,t,next);return;}
   publish(job,t,{...s,stage:'delivery'});return;
  }
  if(!arrived(actor,point(path[0]))||workerDistance(actor.location,s.archive)>8)throw Error('Return physically to the archive departure point before delivery');
  finishDelivery(job,t);
 }
 function readiness(job,v,actor){try{
  const t=api.getTrail(job?.task?.trail),s=t?.survey;if(!actor?.isValid||!s||s.stage==='delivered')throw Error('Choose an expedition for a loaded Explorer');
  if(job.pending||job.surveyUpdate||job.surveyDelivery)throw Error('Native expedition operation is recovering');
  if(!farmerHoused(v,job.id,read))throw Error('Restore Explorer home bed');stores.plan([{entity:job.id}],{},[],i=>i.typeId.endsWith('_shovel'));
  const inv=stores.container({entity:job.id}),counts=stores.counts([{entity:job.id}]);if(!counts['minecraft:compass'])throw Error('Carry a compass');
  if(s.stage==='preparing'){if(!Array.from({length:inv.size},(_,i)=>inv.getItem(i)).some(i=>i?.typeId==='minecraft:writable_book'&&[undefined,t.id].includes(i.getDynamicProperty?.(BOOK_KEY))))throw Error('Supply an unassigned report book');for(const [id,n] of Object.entries({bread:1+2*Math.floor((s.budget??64)/16),torch:1+Math.floor((s.budget??64)/16),paper:1,ink_sac:1}))if((counts['minecraft:'+id]??0)<n)throw Error('Supply '+n+' '+id);}
  else if(books(inv,t.id).length!==1)throw Error('Restore original report book');
  if(s.stage==='returning'&&safe(point(t.points[s.cursor]),job)!=='walkable')throw Error('Load/repair original return segment');
  return null;
 }catch(e){return String(e.message??e);}}
 return {configure,step,recover,readiness,reports:trails=>explorerReports(trails,{delivered:true})};
}
