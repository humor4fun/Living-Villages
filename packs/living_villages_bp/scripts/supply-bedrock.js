import {gardenStation,GARDEN_PLANTS} from './gardener.js';
import {clerkContext} from './clerk.js';
import {processingStock} from './miller-plan.js';
import {storekeeperStation} from './storekeeper.js';
import {pantryHome} from './household-pantry.js';


import {farmerHoused} from './farmer-plan.js';
import {CROP} from './worker-catalog.js';
import {workplacesFor} from './jobs.js';
import {workerItem} from './worker-stores.js';
import {hostile} from './factions.js';
const distance=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y,a.z-b.z);
const key=b=>b.id+':'+b.variant;
const tools={farmer:'hoe',miner:'pickaxe',lumberjack:'axe'};
const combat=new Set(['town_guard','caravan_guard','raider','ranger']);
export function observeBedrockSupply(v,{world,read,workforce,caravans,ItemStack,bathhouse}){
 const snapshot={explorerReports:workforce?.exploration?.expeditions?.reports(workforce.exploration.trailsFor(v.id))??[],id:v.id,name:v.name,edition:'bedrock',completed:[],unfinished:[],roster:[],resources:{},equipment:{},services:{}};
 const entity=id=>{try{return id&&world.getEntity(id);}catch{return undefined;}};
 const living=e=>e?.isValid&&e.getComponent?.('minecraft:health')?.currentValue!==0;
 const service=(id,ready,reason,member,building)=>{const s=snapshot.services[id]??={operational:0,shortages:[],members:[],buildings:[]};if(ready&&member){if(!s.members.includes(member))s.members.push(member);if(building&&!s.buildings.includes(building))s.buildings.push(building);s.operational=s.members.length;}else if(reason&&!s.shortages.includes(reason))s.shortages.push(reason);};
 const inventories=[],addresses=[],seenActors=new Set(),slotsByBuilding=new Map(),equipmentMembers=new Map();
 const addInventory=(inv,address,type)=>{
  if(!inv)return;if(inventories.length>=96){snapshot.resourceSurveyLimited=true;return;}
  if(addresses.some(p=>p.key===address.key))return;
  if(addresses.some(p=>type?.includes('chest')&&inv.size>27&&p.type?.includes('chest')&&p.size>27&&Math.abs(p.x-address.x)+Math.abs(p.y-address.y)+Math.abs(p.z-address.z)===1)){snapshot.resourceSurveyLimited=true;return;}
  addresses.push({...address,type,size:inv.size});inventories.push(inv);
 };
 const addStore=at=>{try{const b=read(at);if(!b||!['minecraft:chest','minecraft:trapped_chest','minecraft:barrel'].includes(b.typeId)){snapshot.resourceSurveyLimited=true;return;}addInventory(b.getComponent('minecraft:inventory')?.container,{...at,key:at.x+','+at.y+','+at.z},b.typeId);}catch{snapshot.resourceSurveyLimited=true;}};
 for(const b of v.completed??[])snapshot.completed.push({id:b.id,variant:b.variant,key:key(b)+':'+b.origin.x+','+b.origin.y+','+b.origin.z,settlement:v.id});
 if(v.pending||v.project){const p=v.project??v.pending;snapshot.unfinished.push({id:p.id??v.pending?.id});}
 const equipment=(id,key)=>{if(!equipmentMembers.has(id))equipmentMembers.set(id,new Set());equipmentMembers.get(id).add(key);snapshot.equipment[id]=equipmentMembers.get(id).size;};
 function slots(b){const id=key(b)+':'+(b.layoutSeed??0)+':'+(b.decorVersion??0);if(!slotsByBuilding.has(id))slotsByBuilding.set(id,workplacesFor(b));return slotsByBuilding.get(id);}
 for(const b of v.completed.filter(b=>b.id==='doctor'))for(const slot of slots(b).filter(s=>s.role==='healer')){const at={x:b.origin.x+slot.station.x,y:b.origin.y+slot.station.y,z:b.origin.z+slot.station.z};if(read(at)?.typeId===slot.stationType)equipment('equipment:clinic_station',at.x+','+at.y+','+at.z);}
 for(const r of v.residents??[]){if(r.id===v.builderId||seenActors.has(r.id))continue;seenActors.add(r.id);const e=entity(r.id),alive=living(e),row={id:r.id,role:r.role==='resident'?'citizen':r.role,settlement:v.id,loaded:!!alive,dead:e?.isValid&&e.getComponent?.('minecraft:health')?.currentValue===0};snapshot.roster.push(row);
  if(!alive){if(!row.dead)snapshot.resourceSurveyLimited=true;continue;}if(e.dimension.id!=='minecraft:overworld'){snapshot.resourceSurveyLimited=true;continue;}
  addInventory(e.getComponent?.('minecraft:inventory')?.container,{key:'entity:'+r.id});
  const job=workforce?.records.get(r.id);if(job?.village===v.id&&job.store)addStore(job.store);
  let stationReady=false;
  if(r.work){const b=v.completed.find(b=>key(b)===r.work.building);if(b){const slot=slots(b).find(s=>String(s.slot)===String(r.work.slot)&&s.role===r.role);if(slot?.station){const at={x:b.origin.x+slot.station.x,y:b.origin.y+slot.station.y,z:b.origin.z+slot.station.z};stationReady=!!slot.stationType&&read(at)?.typeId===slot.stationType;if(stationReady)equipment('equipment:workstation:'+r.role,at.x+','+at.y+','+at.z);}}}
  if(r.role==='gardener'){
   let reason='Register a public garden at the Mayor first';
   try{if(!job?.garden)throw Error(reason);gardenStation(v,job,read);const counts=workforce.stores.counts([{entity:r.id}]);
    if(job.pending)throw Error('Native garden custody is recovering; load original carrier/store');
    if(!job.garden.cells.some(c=>c.phase!=='retired'))throw Error('All cells retired after player edits; choose a new Gardener/plot');
    if(!Object.keys(counts).some(k=>k.endsWith('_hoe')))throw Error('Supply an ordinary usable hoe');
    for(const c of job.garden.cells)if(c.phase!=='retired'&&!counts['minecraft:'+GARDEN_PLANTS[c.plant].item])throw Error('Supply '+GARDEN_PLANTS[c.plant].item+' replanting stock');
    if(!workforce.config(v).enabled||v.pending||v.defeated||world.getTimeOfDay()>=12000)throw Error('Garden work is paused or resting overnight');
    if(workforce.statuses.get(r.id)!=='Working')throw Error(workforce.statuses.get(r.id)??'Awaiting verified loaded garden work');
    reason=null;
   }catch(e){reason=e.message;}
   service('service:gardener_orders',!reason,reason,r.id);
  }
  if(r.role==='clerk'){let ready=false,reason;try{if(!workforce.config(v).enabled)throw Error('Enable settlement work at the Mayor');clerkContext({v,r,actor:e,read});ready=true;}catch(error){reason=String(error.message??error);}service('service:clerk_records',ready,reason,r.id);}
  if(r.role==='miller'||r.role==='baker')for(const recipe of r.role==='miller'?['miller_flour']:['baker_bread','baker_flour']){const observed=workforce.processingObservation?.(v,r,recipe)??{ready:false,reason:'No processing observation'};const site=v.completed.find(b=>key(b)===r.work?.building),building=site?key(site)+':'+site.origin.x+','+site.origin.y+','+site.origin.z:undefined;service('service:'+recipe,observed.ready,observed.reason,r.id,building);if(recipe==='miller_flour')service('service:windmill_flour',observed.ready,observed.reason,r.id,building);if(recipe==='baker_bread')service('service:bakery_bread',observed.ready,observed.reason,r.id,building);}

  if(r.role==='storekeeper'){
   let ready=false,reason='Needs housed staff at an intact assigned station and explicit public links';
   try{workforce.stockReady(v,r,e);ready=workforce.config(v).public.length>0;}catch(error){reason=String(error.message??error);}
   service('service:storekeeping',ready,ready?null:reason,r.id);if(ready)for(let i=0;i<3;i++)equipment('equipment:profession:storekeeper:'+i,r.id);
   let pantryReady=false,pantryReason='Explicitly assign a household pantry and food targets in Mayor controls';
   try{
    storekeeperStation(v,r,read,e,false);
    for(const p of workforce.pantries?.records.values()??[]){if(p.village!==v.id||p.retired||p.broken||!workforce.pantries.confirmed(p.id)||!p.targets.length||!v.residents.some(t=>p.occupants.includes(t.id)&&pantryHome(v,t)===p.home))continue;
     const inv=workforce.stores.container(p.at),counts={};for(let n=0;n<inv.size;n++){const item=inv.getItem(n);if(item)counts[item.typeId]=(counts[item.typeId]??0)+item.amount;}
     const shortage=p.targets.find(t=>(counts[t.item]??0)<t.count);
     if(shortage){pantryReason=`Pantry shortage: ${shortage.count-(counts[shortage.item]??0)} ${shortage.item}; see household food orders`;continue;}
     pantryReady=true;service('service:household_pantry',true,null,r.id,p.home.replace('@',':'));
    }
   }catch(error){pantryReason=String(error.message??error);}
   if(!pantryReady)service('service:household_pantry',false,pantryReason,r.id);

  }
  if(r.role==='bath_attendant'){const ready=bathhouse?.observed(r.id)??false;const b=r.work&&v.completed.find(b=>key(b)===r.work.building);service('service:bath_recovery',ready,ready?null:'Request a supplied bath: carry plain white wool and water bucket; enter shallow water beside the attended dry changing fixture.',r.id,b?key(b)+':'+b.origin.x+','+b.origin.y+','+b.origin.z:null);}
  if(r.role==='healer'&&!hostile(v)&&!v.defeated){let attended=false;for(const b of v.completed.filter(b=>b.id==='doctor'))for(const slot of slots(b).filter(slot=>slot.role==='healer')){const at={x:b.origin.x+slot.station.x,y:b.origin.y+slot.station.y,z:b.origin.z+slot.station.z};if(read(at)?.typeId===slot.stationType&&distance(e.location,at)<=8){attended=true;service('service:clinic',true,null,r.id,key(b)+':'+b.origin.x+','+b.origin.y+','+b.origin.z);}}if(!attended)service('service:clinic',false,'Healer must attend an intact completed clinic station. Basic care stays free.');}
  service('service:trade:'+r.role,false,stationReady?'Native shop stock/payment must be checked in the trade screen; stock is not linked-store production.':'Needs a loaded assigned worker at an intact matching workstation.');
  if(job?.village===v.id&&job.role===r.role){const bag=e.getComponent?.('minecraft:inventory')?.container,items=[];let empty=false;for(let i=0;i<(bag?.size??0);i++){const raw=bag.getItem(i);if(!raw){empty=true;continue;}try{const item=workerItem(raw,ItemStack),d=raw.getComponent?.('minecraft:durability');if(!d||d.damage<d.maxDurability)items.push(item.typeId);}catch{}}
   const status=workforce.statuses.get(r.id),config=workforce.config(v),tool=tools[r.role],hasTool=!tool||items.some(id=>tool==='bow'?id==='minecraft:bow':id.endsWith('_'+tool)||r.role==='miner'&&id.endsWith('_shovel'));
   const needsOutput=['farmer','miner','lumberjack'].includes(r.role),outputReady=!needsOutput||empty;
   let gearReady=true;if(combat.has(r.role)){try{const held=e.getComponent('minecraft:equippable')?.getEquipment('Mainhand');gearReady=r.role==='ranger'?held?.typeId==='minecraft:bow'&&items.includes('minecraft:arrow'):held?.typeId?.endsWith('_sword');}catch{gearReady=false;}}
   const observedTool=r.role==='miner'?'mining_tool':tools[r.role]??(combat.has(r.role)?r.role==='ranger'?'bow':'sword':null);if(observedTool&&(combat.has(r.role)?gearReady:hasTool))equipment('equipment:tool:'+observedTool,r.id);

   const taskReady=combat.has(r.role)||!!job.task||['explorer','road_builder','pioneer'].includes(r.role);
   // Match the workforce reservation guard without stepping or rewriting journals.
   const reserved=[...(workforce.services?.records?.values()??[])].some(o=>o.staff===r.id&&!['completed','cancelled','paused'].includes(o.state));
   const ready=!reserved&&status==='Working'&&config.enabled&&!v.defeated&&!v.pending&&!job.pending&&!job.birth&&hasTool&&gearReady&&outputReady&&(combat.has(r.role)||world.getTimeOfDay()<12000)&&taskReady&&!!read(job.task?.site??job.task?.root??v.center);
   const reason=reserved?'Assigned to a depot delivery; see Service orders.':v.pending?'Construction/recovery currently pauses settlement workers.':!config.enabled?'Enable working professions at the Mayor.':!hasTool?'Supply a usable '+tool+' in this worker’s pack.':!gearReady?'Equip the guard with its native weapon; Rangers also need carried arrows.':!outputReady?'Free output capacity in the worker pack.':job.pending?'Worker is recovering an operation.':status&&status!=='Working'?status:'Awaiting a verified loaded work site and working observation; real supplies and native safety checks still apply.';
   if(r.role==='explorer'){const why=workforce.exploration?.expeditions?.readiness(job,v,e)??null;service('service:explorer_surveys',!reserved&&config.enabled&&!v.pending&&!v.defeated&&status==='Working'&&!why,why||reason,r.id);}
   service('service:work:'+r.role,ready,reason,r.id);
   if(r.role==='farmer'){
    const housed=farmerHoused(v,r.id,read),plan=job.cropPlan,counts=workforce.stores.counts([{entity:r.id}]),seed=CROP[job.task?.crop??'wheat'].seed;
    const why=!plan?'Configure Farmer crop orders at the Mayor.':plan.done?'Crop orders completed.':!housed?'Farmer needs an intact assigned home bed.':!counts['minecraft:'+seed]?'Supply '+seed+' in the carried pack.':reason;
    service('service:farmer_orders',ready&&!!plan&&!plan.done&&housed&&!!counts['minecraft:'+seed],why,r.id);
   }
  }
 }
 for(const at of workforce?.publicStores(v)??[])addStore(at);
 const builder=entity(v.builderId),builderRole=hostile(v)?'foreman':'builder',liveBuilder=living(builder)&&builder.typeId===(hostile(v)?'living_villages:pillager_builder':'living_villages:builder');if(v.builderId){snapshot.roster.push({id:v.builderId,role:builderRole,settlement:v.id,loaded:!!liveBuilder});service('service:construction:'+builderRole,liveBuilder&&v.initialized&&!v.defeated,'Builder/foreman is unloaded, defeated or awaiting settlement survey.',v.builderId);}
 for(const c of caravans?.records?.()??[])if(c.origin===v.id&&!c.cleaned)for(const m of c.members??[])if(m.role!=='pack'&&m.entity&&!m.dead){const e=entity(m.entity);snapshot.roster.push({id:m.entity,role:'caravan_crew',settlement:v.id,loaded:!!living(e)&&e.typeId==='living_villages:caravan_crew'});}
 let reads=0;for(const inv of inventories)for(let i=0;i<inv.size;i++){if(++reads>4096){snapshot.resourceSurveyLimited=true;break;}try{const raw=inv.getItem(i);if(!raw)continue;const d=raw.getComponent?.('minecraft:durability');if(d&&d.damage>=d.maxDurability)continue;const p=workerItem(raw,ItemStack);snapshot.resources[p.typeId]=(snapshot.resources[p.typeId]??0)+p.amount;}catch{/* Personal and enchanted keepsakes are not usable service inputs. */}}
 try{snapshot.resources=processingStock(inventories,ItemStack,workerItem);}catch{snapshot.resourceSurveyLimited=true;}
 return snapshot;
}
