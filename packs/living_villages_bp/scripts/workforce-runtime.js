import {workerSources,farmerSource,constructionSources,sourceEvent,caravanSource} from './clerk-sources.js';
import {reportStorage} from './clerk-reports.js';
import {gardenReserves,gardenStation,gardenDelivery} from './gardener.js';
import {createEventCapture,bedrockEventStorage} from './clerk-events.js';
import {clerkContext} from './clerk.js';
import {createClerk} from './clerk-runtime.js';
import {farmerReserves,farmerHoused} from './farmer-plan.js';
import {observeStock,nextStockMove,storekeeperStation} from "./storekeeper.js";
import {createRosterScheduler} from "./roster-scheduler.js";
import {validateWorker,validateWorkforce} from "./worker-validation.js";
import {WORKER,WORKER_JOBS,WORKER_ORDER,COMBAT,CROP,toolTier,workerDistance,workerKey} from "./worker-catalog.js";
import {JOBS,roleLabel,residentPhase} from "./jobs.js";
import {createWorkerStores,workerItem} from "./worker-stores.js";
import {createWorkerNavigation} from "./worker-navigation.js";
import {createWorkerProduction} from "./worker-production.js";
import {createWorkerExploration} from "./worker-exploration.js";
import {createWorkerQuarries} from "./worker-quarries.js";
import {designMetadata} from "./design-metadata.js";
import {hostile} from "./factions.js";
import {createWorkerUpgrades} from './worker-upgrades.js';
import {roadPoints} from './roads.js';
import {createServiceOrders,validateServiceOrder} from './service-orders.js';
import {bakerContext} from './baker.js';
import {createNativeServiceAdapter} from './service-native.js';
const SERVICE="living_villages:service_";
const JOB="living_villages:worker_",SETTINGS="living_villages:workforce_";
const key=b=>`${b.id}:${b.variant}`,floor=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
const plants=new Set(["minecraft:air","minecraft:short_grass","minecraft:tall_grass","minecraft:fern","minecraft:snow_layer","minecraft:poppy","minecraft:dandelion"]);
export function createWorkforce(options){
 const {world,system,ItemStack,BlockPermutation,getVillages,save,roads,machinery,SignSide}=options;
 const records=new Map(),settings=new Map(),statuses=new Map();let disabled=false,initialized=false,reads=0,operations=0;const schedule=createRosterScheduler();
 const entity=id=>{try{return world.getEntity(id);}catch{return undefined;}};
 const read=p=>{if(!p||p.entity||++reads>WORKER.reads)return;try{return world.getDimension("overworld").getBlock(p);}catch{return undefined;}};
 const workStorage=reportStorage(world),workErrors=new Map();
 function workCapture(village,event){try{workStorage.capture(village,event);}catch{workErrors.set(village,'Some work history is unavailable. Original source journals still govern; no goods or rewards inferred.');}}
 const put=job=>{validateWorker(job);let text=JSON.stringify(job);if(text.length>30000){const core={...job};delete core.clerkSource;delete core.clerkGeneration;delete core.clerkOutcome;delete core.clerkCancelWork;text=JSON.stringify(core);if(text.length>30000)throw Error("Worker record too large");job=core;workErrors.set(job.village,'Some report detail did not fit. Original worker work continues; affected history is unknown.');workCapture(job.village,sourceEvent('worker-gap',job.id,job.id,0,'unknown','Worker report capacity','Some source detail did not fit; original work continues, affected outcomes unknown'));}let events=[];
  try{let input=job;if(!job.clerkGeneration){const n=world.getDynamicProperty('living_villages:clerkWorkerSequence')??0;if(!Number.isSafeInteger(n)||n<0||n>=Number.MAX_SAFE_INTEGER)throw Error('Worker report identity unavailable');world.setDynamicProperty('living_villages:clerkWorkerSequence',n+1);input={...job,clerkGeneration:n+1};}const projected=workerSources(records.get(job.id),input),raw=JSON.stringify(projected.job);if(raw.length<=30000){job=projected.job;text=raw;events=projected.events;}else workErrors.set(job.village,'Worker report detail exceeds its budget; outcomes without retained receipts are unknown.');}catch{workErrors.set(job.village,'Saved worker report identity needs inspection; original work continues.');}
  world.setDynamicProperty(JOB+job.id,text);records.set(job.id,job);for(const event of events)workCapture(job.village,event);return job;};
 function observeConstruction(selected){for(const v of selected?[selected]:getVillages()??[])try{if(v.clerkReportGap)workCapture(v.id,sourceEvent('storage-gap',v.id,v.id,0,'unknown','Work history capacity','Some source report detail did not fit. Original construction is retained; earlier outcomes unknown'));for(const e of constructionSources(v))workCapture(v.id,e);for(const job of records.values())if(job.village===v.id)for(const e of Object.values(job.clerkSource?.receipts??{}))workCapture(v.id,e);for(const row of workStorage.load(v.id).rows)if(row.owner&&(!v.residents.some(r=>r.id===row.owner)||!entity(row.owner)?.isValid))workCapture(v.id,{...row,state:'unknown',reason:'Worker retired, absent or unloaded; inspect the original work area and stores. Outcome unknown.'});}catch{workErrors.set(v.id,'Construction report unavailable; inspect the original building journal.');}}
 function replayWorkerReports(){for(const job of records.values()){
  if(job.clerkSource)try{for(const e of workerSources(job,job).events)workCapture(job.village,e);}catch{workErrors.set(job.village,'Saved worker reports are unavailable; outcomes unknown.');}
  else if(job.task||job.pending||job.birth||job.colony)workCapture(job.village,sourceEvent('legacy-worker',job.id,job.id,0,'unknown','Legacy worker journal','Saved work has no issued report identity or final receipt; outcome unknown'));
  const p=job.pending?.nativeFarmer;if(p&&!entity(p.owner)?.isValid)workCapture(job.village,sourceEvent('field',job.id,p.owner+':'+p.sequence,p.sequence,'unknown','Field custody transaction','Load the original field custody carrier; final outcome unknown'));
 }}
 function observeMachine(m,events){const job=[...records.values()].find(j=>j.task?.kind==='quarry'&&['x','y','z'].every(k=>j.task.site?.[k]===m.at[k])),village=m.clerkVillage??job?.village;if(!events.length&&(m.pending||m.packet))workCapture(village??'unattributed',sourceEvent('legacy-machine',JSON.stringify(m.at),JSON.stringify(m.at),0,'unknown','Earlier machine work','Saved machine work lacks an issued report identity; inspect original controller and stores'));for(const e of events)workCapture(village??'unattributed',e);}
 function observeCaravan(r){for(const village of new Set([r.origin,r.target].filter(Boolean)))workCapture(village,caravanSource(r));}
 function observeFarmer(r,carrier){const village=r.job?.village??records.get(r.staff)?.village;if(village)workCapture(village,farmerSource(r,carrier));}

 const config=v=>settings.get(v.id)??{version:1,village:v.id,enabled:v.workforceEnabled===true||v.completed.some(b=>b.id==="town_hall"),automatic:true,upgrades:true,public:[],quarryLicense:false};
 const configure=(v,patch)=>{const s=validateWorkforce({...config(v),...patch});if(!Array.isArray(s.public)||s.public.length>8)throw Error("At most eight communal stores");world.setDynamicProperty(SETTINGS+v.id,JSON.stringify(s));settings.set(v.id,s);return s;};
 const nativeStore=p=>{const b=read(p);return b&&["minecraft:chest","minecraft:barrel","minecraft:trapped_chest"].includes(b.typeId);};
 function publicStores(v){const s=config(v);if(s.public.length)return s.public;const buildings=v.completed.filter(b=>["town_hall","granary","market"].includes(b.id));return buildings.flatMap(b=>designMetadata(b.id,b.variant,null,b.layoutSeed??0,b.decorVersion??0).containers.slice(0,1).map(c=>({x:b.origin.x+c.x,y:b.origin.y+c.y,z:b.origin.z+c.z}))).slice(0,8);}
 function personalStore(v,r){const building=v.completed.find(b=>key(b)===(r.work?.building??r.home?.building));if(!building)return;const used=new Set([...records.values()].filter(j=>j.id!==r.id&&j.store).map(j=>workerKey(j.store))),shared=new Set(publicStores(v).map(workerKey));return designMetadata(building.id,building.variant,null,building.layoutSeed??0,building.decorVersion??0).containers.map(c=>({x:building.origin.x+c.x,y:building.origin.y+c.y,z:building.origin.z+c.z})).find(p=>!used.has(workerKey(p))&&!shared.has(workerKey(p)));}
 const supplyAddresses=job=>{const v=getVillages()?.find(v=>v.id===job.village);return [{entity:job.id},job.store,...(v?publicStores(v):[])].filter(Boolean);};
 const stepBudget=()=>{if(++operations>WORKER.operations)throw Error("Waiting for the shared worker action budget");};
 function protectedAt(p,except,{machinery:machine=false}={}){
  for(const j of records.values())if(j.id!==except&&j.garden?.cells.some(c=>p.x===c.at.x&&p.z===c.at.z&&Math.abs(p.y-c.at.y)<=1))return true;
  for(const j of records.values())if(j.id!==except&&j.pending?.blocks.some(e=>p.x===e.at.x&&p.z===e.at.z&&Math.abs(p.y-e.at.y)<=1))return true;
  for(const j of records.values())if(j.id!==except&&j.task?.site&&!(machine&&j.task.kind==="quarry")){const s=j.task.site,t=j.task.kind,w=t==="farm"?5:t==="quarry"?9:3;if(p.x>=s.x-2&&p.x<s.x+w&&p.z>=s.z-1&&p.z<s.z+w&&p.y>=s.y-(t==="quarry"?9:12)&&p.y<s.y+4)return true;}
  return false;
 }
 const protect=(p,except)=>options.protectedAt(p)||protectedAt(p,except)||exploration.trailAt(p);
 function surface(preferred,height=4,{logs=false}={}){
  const q=floor(preferred);for(let dy=height;dy>=-height;dy--){const p={...q,y:q.y+dy},b=read(p),below=read({...p,y:p.y-1}),head=read({...p,y:p.y+1});if(!b||!below||!head)continue;if(logs&&b.typeId.endsWith("_log")&&below.isSolid&&!below.typeId.endsWith("_log"))return p;if(plants.has(b.typeId)&&head.isAir&&(below.isSolid||below.typeId==="minecraft:grass_path")&&!below.isWaterlogged&&!/magma|cactus|campfire/.test(below.typeId))return p;}return undefined;
 }
 const stores=createWorkerStores({world,read,entity,ItemStack,BlockPermutation,put,observeFarmer,getJob:id=>records.get(id),locked:at=>[...records.values()].some(j=>j.pending?.slots?.some(c=>workerKey(c.at)===workerKey(at)))||[...(machinery?.records?.values()??[])].some(m=>m.pending&&[m.fuel,m.output].some(p=>p&&!at.entity&&Math.abs(p.x-at.x)+Math.abs(p.y-at.y)+Math.abs(p.z-at.z)<=1))});
 // Journal replay owns its already-reserved slots; preparation by other jobs
 // waits. All writes remain idempotent and retain native special items.
 const navigation=createWorkerNavigation({world,put,read});
 const api={...options,read,entity,put,stores,protect,protectedAt,surface,sourceAddresses:supplyAddresses,supplyAddresses:job=>[{entity:job.id}],stepBudget,getJob:id=>records.get(id),go:navigation.go,placedAt:p=>options.placedAt?.(p)??false,reservedAnimal:id=>[...records.values()].some(j=>j.birth?.parents.includes(id))};
 const production=createWorkerProduction(api),exploration=createWorkerExploration({...api,production}),quarries=createWorkerQuarries({...api,production}),upgrades=createWorkerUpgrades(api);
 const serviceRecords=new Map(),serviceErrors=[];
 const adapter=createNativeServiceAdapter({stores,read,entity,ItemStack,clerkReady:o=>{const v=getVillages()?.find(v=>v.id===o.village),r=v?.residents.find(r=>r.id===o.staff);clerkContext({v,r,actor:entity(o.staff),read});},bakerReady:o=>{const v=getVillages()?.find(v=>v.id===o.village),r=v?.residents.find(r=>r.id===o.staff);bakerContext({v,r,actor:entity(o.staff),read,job:records.get(o.staff),go:navigation.go,now:world.getAbsoluteTime()});},locked:at=>[...records.values()].some(j=>j.pending?.slots.some(c=>!c.at.entity&&Math.abs(c.at.x-at.x)+Math.abs(c.at.y-at.y)+Math.abs(c.at.z-at.z)<=1))||[...(machinery?.records?.values()??[])].some(m=>m.pending&&[m.fuel,m.output].some(p=>p&&Math.abs(p.x-at.x)+Math.abs(p.y-at.y)+Math.abs(p.z-at.z)<=1))});
 const auditStorage=bedrockEventStorage(world,serviceRecords);
 function rawServicePut(o,id){
  if(!o){world.setDynamicProperty(SERVICE+id,undefined);serviceRecords.delete(id);return;}
  const text=JSON.stringify(o);if(text.length>2048)throw Error("Service record budget exceeded");
  world.setDynamicProperty(SERVICE+o.id,text);if(world.getDynamicProperty(SERVICE+o.id)!==text)throw Error('Service record write did not commit');serviceRecords.set(o.id,o);return o;
 }
 const audit=createEventCapture({...auditStorage,readOrder:id=>serviceRecords.get(id),writeOrder:rawServicePut});
 const services=createServiceOrders({records:serviceRecords,put:(o,id)=>{
  if(!o){const original=serviceRecords.get(id);if(original)audit.capture(original);return rawServicePut(null,id);}
  const original=serviceRecords.get(o.id);if(!original&&["completed","cancelled"].includes(o.state)&&!o.clerkAudit)throw Error("Finished order lacks its original source receipt; do not recreate archived work");
  const receipt=original?.clerkAudit;
  const saved=rawServicePut({...o,...(receipt?{clerkAudit:receipt}:{})});
  try{audit.capture(saved);}catch(error){console.warn('[Living Villages] Order retained for audit recovery: '+String(error.message??error));}
  return serviceRecords.get(o.id);
 },adapter,ready:serviceReady});
 function serviceReady(o){
  const v=getVillages()?.find(v=>v.id===o.village),r=v?.residents.find(r=>r.id===o.staff),a=entity(o.staff);
  const job=records.get(o.staff);
  if(job?.role==='farmer'&&job.cropPlan||job?.role==='gardener'&&job.garden){
   const inv=stores.container(o.source),item=inv.getItem(o.slot),keep=job.role==='gardener'?gardenReserves(job):farmerReserves(job);
   if(item){const reserve=keep[item.typeId.replace('minecraft:','')]??0,counts=stores.counts([o.source]);if((counts[item.typeId]??0)-item.amount<reserve)throw Error('Keep '+reserve+' planting items before depot export');}
  }
  if(job?.garden)gardenStation(v,job,read);
  if(o.gardenDemand){const candidate=job?.garden&&gardenDelivery(job,stock(v,r),stores.aliases);if(!candidate||workerKey(candidate.source)!==workerKey(o.source)||workerKey(candidate.destination)!==workerKey(o.destination)||candidate.slot!==o.slot)throw Error('Garden ingredient/decoration target or surplus changed; cancel and replan');}
  if(!r||!a?.isValid||(a.getComponent("minecraft:health")?.currentValue??1)<=0)throw Error("Assigned staff is absent, dead or unloaded");
  if(job?.cropPlan&&!farmerHoused(v,r.id,read))throw Error("Farmer needs an assigned home");
  if(r.role!==o.role||r.role==="citizen")throw Error("Assigned staff changed profession; cancel and create a new order");
  if(!config(v).enabled||v.pending||v.defeated)throw Error("Settlement work is paused");
  if(o.service==='clerk_copy')clerkContext({v,r,actor:a,read});
  if(o.service==='storekeeper_sort'){
   stockReady(v,r,a);
   const candidate=nextStockMove(stock(v,r),stores.aliases);
   if(!candidate||workerKey(candidate.source)!==workerKey(o.source)||workerKey(candidate.destination)!==workerKey(o.destination)||candidate.slot!==o.slot)throw Error('Stock/category/target changed; cancel this order and let Storekeeper replan');
  }
  const j=records.get(o.staff);if(j?.pending||j?.infraReceipt||j?.birth||j?.colony)throw Error("Assigned staff is recovering another operation");
 }
 const clerk=createClerk({world,getVillages,workStorage,workErrors,observeConstruction,audit,auditStorage,entity,read,records:serviceRecords,inspect:adapter.inspect,diagnose:o=>{serviceReady(o);adapter.prepare(o);},enabled:v=>config(v).enabled});
 function stock(v,r){const links=config(v).public;const report=observeStock([...(r?[records.get(r.id)?.store].filter(Boolean):[]),...links],stores,config(v).stockRules??[]);for(const row of report)row.public=links.some(at=>stores.aliases(at,row.at));return report;}
 function stockReady(v,r,a){
  storekeeperStation(v,r,read,a);
  for(const row of stock(v,r)){
   if(row.error)throw Error(row.error);if(workerDistance(a.location,row.at)>8)throw Error('Storekeeper must be within eight blocks of linked stores');
   if(![[1,0],[-1,0],[0,1],[0,-1]].some(([x,z])=>{const p={x:row.at.x+x,y:row.at.y,z:row.at.z+z};return read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&read({...p,y:p.y-1})?.isSolid;}))throw Error('Linked Storekeeper store needs a clear standing space');
  }
 }
 function sortStore(job,v,r,actor,now){
  if([...serviceRecords.values()].some(o=>o.staff===r.id&&o.service==='storekeeper_sort'&&o.state==='paused'))throw Error('Inspect uncertain Storekeeper handoff and acknowledge it in Service orders before sorting resumes');
  const station=storekeeperStation(v,r,read,actor,false);
  if(workerDistance(actor.location,station)>6){navigation.go(job,actor,approach(station),now);statuses.set(r.id,'Walking to assigned Storekeeper station');return;}
  stockReady(v,r,actor);
  if(!config(v).public.length)throw Error('Explicitly link public stores in Mayor controls first');
  const move=nextStockMove(stock(v,r),stores.aliases);
  if(!move){statuses.set(r.id,'Stock surveyed: no whole stack fits category/target rules; see Storekeeper stock orders');return;}
  const sequenceKey='living_villages:serviceSequence';let sequence=world.getDynamicProperty(sequenceKey)??0,id;
  do{if(!Number.isSafeInteger(sequence)||sequence>=Number.MAX_SAFE_INTEGER)throw Error('Service identity counter unavailable');id='sort:'+(++sequence);}while(world.getDynamicProperty(SERVICE+id)!==undefined);
  world.setDynamicProperty(sequenceKey,sequence);
  services.enqueue({id,village:v.id,staff:r.id,role:'storekeeper',service:'storekeeper_sort',definition:1,...move});
  statuses.set(r.id,'Storekeeper native sorting order queued; see Service orders');
 }
 function getJob(v,r){let job=records.get(r.id);if(!job)job=put({version:1,id:r.id,village:v.id,role:r.role,...(v.founding&&r.role==="farmer"?{crop:"wheat"}:{}),index:v.residents.findIndex(t=>t.id===r.id),store:personalStore(v,r)??null,task:null,pending:null});
  if(job.role!==r.role&&!job.pending&&!job.infraReceipt&&!job.birth&&!job.colony)job=put({...job,role:r.role,task:null,nav:null,roadCredit:null,upgradePlan:null});
  if(job.village!==v.id)job=put({...job,village:v.id});return job;
 }
 const serviceAssigned=id=>[...serviceRecords.values()].some(o=>o.staff===id&&!["completed","cancelled","paused"].includes(o.state));
 function assign(v,r,role){
  r=v.residents.find(current=>current.id===r.id);if(!r)throw Error("Worker no longer belongs to this settlement");
  if(r.kind!=="custom"||role!=="citizen"&&!Object.hasOwn(JOBS,role))throw Error("Only managed custom workers can be reassigned");
  if(serviceAssigned(r.id))throw Error("Cancel or finish this worker’s service order before changing jobs");
  const old=records.get(r.id);if(old?.garden)throw Error('Registered gardens retain their owner and journal; use another resident for a different profession');if(old?.pending||old?.infraReceipt||old?.birth||old?.colony)throw Error("Finish this worker’s pending operation before changing jobs");
  if(role==="quarry_operator"&&!config(v).quarryLicense)throw Error("Unlock the Quarry Operator license first");
  const previous={...r};r.role=role;r.work=null;r.manualRole=true;r.name=String(r.name??"Resident").replace(/ the .+$/,"")+" the "+roleLabel(role);
  try{save();}catch(e){for(const k of Object.keys(r))if(!Object.hasOwn(previous,k))delete r[k];Object.assign(r,previous);throw e;}if(old){if(role==="citizen"){world.setDynamicProperty(JOB+r.id,undefined);records.delete(r.id);}else put({...old,role,task:null,nav:null,roadCredit:null,upgradePlan:null});}
  navigation.release(r.id);const actor=entity(r.id);if(actor?.isValid){actor.triggerEvent("living_villages:worker_stop");actor.triggerEvent("living_villages:job_"+role);actor.setDynamicProperty("living_villages:role",role);const generated=actor.getDynamicProperty("living_villages:generated_name");if(!actor.nameTag||actor.nameTag===generated){actor.nameTag=r.name;actor.setDynamicProperty("living_villages:generated_name",r.name);}}return r;
 }
 function administration(v,now){const s=config(v);if(!s.enabled||v.defeated)return;
  if(!v.residents.some(r=>r.role==="mayor")){const citizen=v.residents.find(r=>!serviceAssigned(r.id)&&r.kind==="custom"&&r.home&&r.role==="citizen")??v.residents.find(r=>!serviceAssigned(r.id)&&r.kind==="custom"&&r.home&&(!r.manualRole||v.founding&&r.role==="pioneer"&&!records.get(r.id)?.colony)&&!records.get(r.id)?.pending);if(citizen)assign(v,citizen,"mayor");}
  if(!s.automatic||now<(s.nextAssignment??0)||!v.residents.some(r=>r.role==="mayor"))return;
  const roles=["explorer","road_builder","farmer","lumberjack","arborist","rancher","miner","town_guard","caravan_guard",...(hostile(v)?["raider"]:[])],role=roles.find(role=>!v.residents.some(r=>r.role===role)),citizen=v.residents.find(r=>!serviceAssigned(r.id)&&r.kind==="custom"&&r.home&&r.role==="citizen");
  if(role&&citizen){assign(v,citizen,role);configure(v,{nextAssignment:now+1200});}
 }
 function keepFor(job,v){const keep={...(WORKER_JOBS[job.role]?.keep??{})},wood=v.palette?.wood??"oak";
  if(job.role==="farmer"){const crop=job.task?.crop??job.crop??Object.keys(CROP)[(job.index??0)%4];Object.assign(keep,farmerReserves(job),{water_bucket:1});}
  if(job.role==="farmer"&&job.task?.irrigated)keep.water_bucket=0;
  if(job.role==='gardener')Object.assign(keep,gardenReserves(job));
  if(job.role==="miner")keep.torch=24;
  if(["explorer","road_builder","pioneer"].includes(job.role))keep[wood+"_log"]=16;
  if(job.role==="arborist")keep[wood==="mangrove"?"mangrove_propagule":wood+"_sapling"]=24;
  if(job.role==="quarry_operator"){const cursor=job.task?.cursor??0,built=job.task?.built;keep["living_villages:quarry"]=built||cursor>0?0:1;keep["living_villages:quarry_frame"]=built?0:Math.max(0,24-Math.max(1,cursor));keep.chest=built?0:Math.max(0,2-Math.max(0,cursor-24));}
  if(job.role==='road_builder'){
   for(const [id,n] of Object.entries(job.upgradePlan?.inputs??{}))keep[id.replace('minecraft:','')]=Math.max(keep[id.replace('minecraft:','')]??0,n);
   for(const r of roads.all().filter(r=>(r.crewVillage??r.from)===v.id&&r.dirty&&r.started)){const points=[...roadPoints(r)],p=points[r.audit%points.length];for(const [id,n] of Object.entries(roads.workCost?.(r,p,read)??{}))keep[id.replace('minecraft:','')]=Math.max(keep[id.replace('minecraft:','')]??0,n);}
  }
  if(job.role==="ranger")keep.arrow=32;return keep;
 }
 const needsTool=(job,item)=>job.role==="miner"?/_pickaxe$|_shovel$/.test(item.typeId):["farmer","gardener"].includes(job.role)?item.typeId.endsWith("_hoe"):job.role==="lumberjack"?item.typeId.endsWith("_axe"):false;
 function approach(p){if(p.entity)return floor(entity(p.entity).location);for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]]){const at={x:p.x+x,y:p.y,z:p.z+z};if(plants.has(read(at)?.typeId)&&read({...at,y:at.y+1})?.isAir&&read({...at,y:at.y-1})?.isSolid)return at;}throw Error("Supply store needs an accessible side");}
 function logistics(job,v,actor,now){
  const bag={entity:job.id},inv=stores.container(bag),keep=keepFor(job,v),bagCounts=stores.counts([bag]),shared=publicStores(v),sources=[job.store,...shared].filter(Boolean);
  if(job.haul){const reserved=["farmer","gardener"].includes(job.role)?(keep[job.haul.type.replace("minecraft:","")]??0):0;const surplus=Math.max(0,(bagCounts[job.haul.type]??0)-reserved);if(!surplus){put({...job,haul:null});return true;}const destination=shared[0];if(!destination)throw Error("A communal store is needed to finish this delivery");if(!navigation.go(job,actor,approach(destination),now))return true;
   for(let slot=0;slot<inv.size;slot++)if(inv.getItem(slot)?.typeId===job.haul.type){stepBudget();stores.moveSlot(job,bag,destination,slot,Math.min(job.haul.amount,inv.getItem(slot).amount,surplus));break;}
   put({...records.get(job.id),haul:null});return true;
  }
  // First fill a real carried pack. Native inventories travel with actors and
  // naturally drop on death; there is no duplicated virtual cargo inventory.
  for(const source of sources){let c;try{c=stores.container(source);}catch{continue;}
   for(let slot=0;slot<c.size;slot++){let item;try{item=workerItem(c.getItem(slot),ItemStack);}catch{continue;}if(!item)continue;
    const bare=item.typeId.replace("minecraft:",""),need=keep[bare]??0,count=bagCounts[item.typeId]??0,planned=job.upgradePlan?.inputs[item.typeId]??0,missing=planned>count?planned-count:count<=Math.floor(need/4)?Math.max(0,need-count):0,tool=needsTool(job,item)&&!Object.keys(bagCounts).some(id=>id.endsWith("_"+item.typeId.split("_").at(-1))&&toolTier(id)>=toolTier(item.typeId)&&bagCounts[id]>0);
    if(!missing&&!tool)continue;if(!navigation.go(job,actor,approach(source),now))return true;stepBudget();stores.moveSlot(job,source,bag,slot,tool?1:Math.min(missing,item.amount));return true;
   }
  }
  const destination=job.store??shared[0],occupied=Array.from({length:inv.size},(_,i)=>inv.getItem(i)).filter(Boolean).length;
  for(let slot=0;slot<inv.size;slot++){let item;try{item=workerItem(inv.getItem(slot),ItemStack);}catch{continue;}if(!item)continue;const tool=needsTool(job,item);if(tool&&!Object.keys(bagCounts).some(id=>id.endsWith("_"+item.typeId.split("_").at(-1))&&toolTier(id)>toolTier(item.typeId)))continue;const minimum=keep[item.typeId.replace("minecraft:","")]??0,excess=(bagCounts[item.typeId]??0)-minimum;
   if(excess<=0||!destination||!tool&&excess<16&&occupied<12)continue;if(!navigation.go(job,actor,approach(destination),now))return true;stepBudget();stores.moveSlot(job,bag,destination,slot,Math.min(item.amount,excess));return true;
  }
  // Surplus in a workshop/home is shared rather than locked to its owner.
  if(job.role!=="gardener"&&job.store&&shared[0]&&workerKey(job.store)!==workerKey(shared[0])){
   let c;try{c=stores.container(job.store);}catch{return false;}const totals=stores.counts([job.store]);
   for(let slot=0;slot<c.size;slot++){let item;try{item=workerItem(c.getItem(slot),ItemStack);}catch{continue;}if(!item||needsTool(job,item))continue;const extra=(totals[item.typeId]??0)-(keep[item.typeId.replace("minecraft:","")]??0);if(extra<=0)continue;
    if(!navigation.go(job,actor,approach(job.store),now))return true;stepBudget();const amount=Math.min(extra,item.amount,8);stores.moveSlot(job,job.store,bag,slot,amount);put({...records.get(job.id),haul:{type:item.typeId,amount}});return true;
   }
  }
  return false;
 }
 function military(job,v,actor,now){
  if(job.role==="ranger"&&!stores.counts([{entity:job.id}])["minecraft:arrow"])throw Error("Ranger needs arrows in a personal or communal store");
  if(job.role==="caravan_guard"){const crews=world.getDimension("overworld").getEntities({type:"living_villages:caravan_crew",location:v.center,maxDistance:96}).filter(e=>e.isValid);const target=crews[(job.index??0)%Math.max(1,crews.length)];if(target)navigation.go(job,actor,floor(target.location),now);return;}
  if(job.role==="raider"){
   const target=getVillages().find(t=>t.id===job.attackTarget)??(hostile(v)?getVillages().filter(t=>!hostile(t)&&!t.defeated).sort((a,b)=>workerDistance(a.center,v.center)-workerDistance(b.center,v.center))[0]:null);
   if(!target||hostile(target)===hostile(v))throw Error("Mayor must select an enemy settlement for this attack");const trail=exploration.trailsFor(v.id).find(t=>t.to===target.id&&t.complete);if(!trail)throw Error("An explorer must survey a walking connection before this attack");
   if(workerDistance(actor.location,target.center)<24){navigation.release(job.id);actor.triggerEvent("living_villages:worker_stop");return;}
   const cursor=Math.min(job.attackCursor??0,trail.points.length-1),point=exploration.toPoint(trail.points[cursor]);if(navigation.go(job,actor,point,now))put({...job,attackCursor:cursor+1});return;
  }
  const phase=Math.floor(now/200)%8,angle=(phase+(job.index??0))*Math.PI/4,p=surface({x:v.center.x+Math.round(Math.cos(angle)*24),y:v.center.y,z:v.center.z+Math.round(Math.sin(angle)*24)},4);if(p)navigation.go(job,actor,p,now);
 }
 function crewAt(r,p){if(!r.crewVillage)return true;return [...records.values()].some(j=>j.village===r.crewVillage&&j.role==="road_builder"&&entity(j.id)?.isValid&&workerDistance(entity(j.id).location,p)<6&&(r.ready&&!r.dirty||j.roadCredit?.stamp===roads.workStamp(r)));}
 function tick(){if(disabled||!initialized||!getVillages()||options.paused?.())return;reads=0;operations=0;const now=world.getAbsoluteTime(),villages=getVillages();
  try{
   stores.reconcileFarmer();
   const orders=[...serviceRecords.values()].filter(o=>!["completed","cancelled","paused"].includes(o.state));
   if(orders.length){stepBudget();services.step(orders[Math.floor(now/WORKER.interval)%orders.length].id);}
   observeConstruction();clerk.tick();
   const eligible=villages.filter(v=>!v.pending&&!v.defeated&&config(v).enabled);
   for(const v of villages)if(!v.pending&&!v.defeated)administration(v,now);
   // Prior guides have had a full interval to move their actors. Release their
   // bounded slots before the next batch so later crews can acquire them fairly.
   navigation.clean(new Set());
   const selected=new Set();for(const {v,r} of schedule(eligible,WORKER.active)){
    if(r.kind!=="custom"||r.role==="citizen")continue;
    const actor=entity(r.id);if(!actor?.isValid){for(const e of Object.values(records.get(r.id)?.clerkSource?.active??{}))workCapture(v.id,{...e,state:'unknown',reason:'Worker unavailable or unloaded; outcome unknown. Load the original worker and work area.'});continue;}selected.add(r.id);let job;
    try{
     job=getJob(v,r);try{for(const e of workerSources(job,job).events)workCapture(v.id,e);}catch{}if(job.pending){stepBudget();stores.recover(job);continue;}
     if([...serviceRecords.values()].some(o=>o.staff===r.id&&!((job.role==="farmer"&&job.cropPlan||job.role==="gardener"&&job.garden)?["completed","cancelled"]:["completed","cancelled","paused"]).includes(o.state))){statuses.set(r.id,"Assigned to a service order; see Service orders");continue;}
     if(job.role==="farmer"&&job.cropPlan&&!farmerHoused(v,r.id,read))throw Error("Farmer needs an assigned home");
     if(job.infraReceipt){stepBudget();upgrades.finish(job);continue;}
     if(job.licensePending){configure(v,{quarryLicense:true});put({...job,licensePending:false});continue;}
     if(job.birth){production.birth(job,now);continue;}
     if(job.trailAppend){exploration.recoverAppend(job);continue;}
     if(residentPhase(world.getTimeOfDay())==="home"&&!COMBAT.has(job.role)){navigation.release(job.id);actor.triggerEvent("living_villages:home");continue;}
     if(job.role==='storekeeper'){sortStore(job,v,r,actor,now);continue;}
     if(job.role==='gardener'&&job.garden)gardenStation(v,job,read);
     if(job.haul&&logistics(job,v,actor,now))continue;
     job=upgrades.prepare(job,v,now);
     if(!job.colony&&logistics(job,v,actor,now))continue;
     job=records.get(job.id);
     if(job.cropPlan&&job.role==="farmer"&&!r.home)throw Error("Farmer needs an assigned home");
     if(job.upgradePlan)upgrades.step(job,v,actor,now);
     else if(job.role==="gardener")production.garden(job,v,actor,now);
     else if(job.role==="farmer")production.farm(job,v,actor,now);
     else if(job.role==="miner")production.mine(job,v,actor,now);
     else if(job.role==="arborist")production.forest(job,v,actor,now);
     else if(job.role==="lumberjack")production.lumber(job,v,actor,now);
     else if(job.role==="rancher")production.animals(job,v,actor,now);
     else if(job.role==="explorer"){if(!exploration.mark(job,v,actor,now))exploration.trail(job,v,actor,now);}
     else if(job.role==="road_builder"){if(!exploration.mark(job,v,actor,now))exploration.roadCrew(job,v,actor,now);}
     else if(job.role==="quarry_operator")quarries.step(job,v,actor,now,config(v));
     else if(COMBAT.has(job.role))military(job,v,actor,now);
     else if(job.role==="pioneer"&&api.colonies)api.colonies.step(job,v,actor,now);
     statuses.set(r.id,"Working");
    }catch(error){const reason=String(error.message??error);statuses.set(r.id,reason);const job=records.get(r.id);for(const e of Object.values(job?.clerkSource?.active??{}))workCapture(v.id,{...e,state:'blocked',reason:/budget|schema|protocol|manifest|receipt|unsupported|readback/i.test(reason)?'Inspect the original work area, equipment and linked stores; recovery needs review':reason.slice(0,240)});}
    if(reads>=WORKER.reads)break;
   }navigation.clean(selected);
  }catch(error){console.warn("[Living Villages] Workforce: "+error);}
 }
 function init(){try{
  for(const key of world.getDynamicPropertyIds())if(key.startsWith(JOB)){const r=JSON.parse(world.getDynamicProperty(key));validateWorker(r);if(key!==JOB+r.id)throw Error("Invalid worker save");records.set(r.id,r);}else if(key.startsWith(SETTINGS)){const s=JSON.parse(world.getDynamicProperty(key));validateWorkforce(s);if(key!==SETTINGS+s.village)throw Error("Invalid workforce settings key");settings.set(s.village,s);}
  for(const key of world.getDynamicPropertyIds())if(key.startsWith(SERVICE)){try{const o=validateServiceOrder(JSON.parse(world.getDynamicProperty(key)));if(key!==SERVICE+o.id)throw Error("Invalid service key");serviceRecords.set(o.id,o);}catch{serviceErrors.push(key);console.warn("[Living Villages] Unsupported service record preserved: "+key);}}
  exploration.init();navigation.init();upgrades.init();initialized=true;replayWorkerReports();observeConstruction();
 }catch(error){disabled=true;console.error("[Living Villages] Workforce paused; saved records preserved: "+error);}}
 system.run(init);system.runInterval(tick,WORKER.interval);
 world.afterEvents.entitySpawn?.subscribe(event=>{system.run(()=>{const projectile=event.entity;if(!projectile?.isValid||projectile.typeId!=="minecraft:arrow")return;let owner;try{owner=projectile.getComponent("minecraft:projectile")?.owner;}catch{return;}const job=owner&&records.get(owner.id);if(job?.role!=="ranger")return;try{if(job.pending)throw Error("Busy");const slots=stores.plan([{entity:job.id}],{arrow:1}).slots;stores.commit(job,{slots});}catch{projectile.remove();}});});
 for(const name of ['playerBreakBlock','playerPlaceBlock','playerInteractWithBlock'])world.afterEvents[name]?.subscribe(e=>production.gardenEdited(e.block.location));
 function queueGardenDelivery(job,v){
  const r=v.residents.find(r=>r.id===job.id),move=gardenDelivery(job,stock(v,r),stores.aliases);if(!move)return false;
  if([...serviceRecords.values()].some(o=>o.staff===job.id&&!['completed','cancelled'].includes(o.state)))throw Error('Inspect existing garden Service orders before another delivery');
  const sequenceKey='living_villages:serviceSequence';let sequence=world.getDynamicProperty(sequenceKey)??0,id;
  do{if(!Number.isSafeInteger(sequence)||sequence>=Number.MAX_SAFE_INTEGER)throw Error('Service identity counter unavailable');id='garden:'+(++sequence);}while(world.getDynamicProperty(SERVICE+id)!==undefined);
  world.setDynamicProperty(sequenceKey,sequence);services.enqueue({id,village:v.id,staff:job.id,role:'gardener',service:'native_delivery',definition:1,gardenDemand:true,...move});return true;
 }
 Object.assign(api,{queueGardenDelivery,records,configure,config,exploration,navigation,upgrades});
 services.errors=serviceErrors;
 return {tick,init,records,services,clerk,observeConstruction,observeMachine,observeCaravan,workCapture,stock,stockReady,statuses,config,configure,assign,getJob,publicStores,stores,production,navigation,exploration,upgrades,api,read,surface,inventoryLocked:at=>[...records.values()].some(j=>j.pending?.slots.some(c=>!c.at.entity&&Math.abs(c.at.x-at.x)+Math.abs(c.at.y-at.y)+Math.abs(c.at.z-at.z)<=1)),protectedAt,collides:(o,p)=>[...records.values()].some(j=>j.task?.site&&protectedAt(j.task.site)&&j.task.site.x>=o.x-10&&j.task.site.x<o.x+p.width+10&&j.task.site.z>=o.z-10&&j.task.site.z<o.z+p.depth+10),crewAt,refreshBudget:()=>{reads=0;operations=0;},roadIds:()=>roads.all().filter(r=>r.crewVillage).map(r=>r.id),isDisabled:()=>disabled};
}
