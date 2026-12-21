import {farmerHoused} from './farmer-plan.js';
import {workerKey,workerDistance} from './worker-catalog.js';
import {storekeeperStation} from './storekeeper.js';

// Deliberately food, not the broader Storekeeper category (seeds/tools are not meals).
export const PANTRY_FOOD=Object.freeze(['apple','bread','carrot','potato','baked_potato','beetroot','melon_slice','sweet_berries','glow_berries','cooked_beef','cooked_porkchop','cooked_chicken','cooked_mutton','cooked_rabbit','cooked_cod','cooked_salmon','dried_kelp','cookie','pumpkin_pie'].map(s=>'minecraft:'+s));
export const PANTRY_PREFIX='living_villages:pantry_';
const same=(a,b)=>workerKey(a)===workerKey(b);
const point=p=>p&&[p.x,p.y,p.z].every(Number.isSafeInteger);
export function pantryTarget(item,count){
 if(!PANTRY_FOOD.includes(item)||!Number.isInteger(count)||count<0||count>3456)throw Error('Choose supported food and a whole target of 0–3456');
 return {item,count};
}
export function pantryHome(v,r){
 const b=r?.home&&v.completed.find(b=>b.id+':'+b.variant===r.home.building);
 return b?`${b.id}:${b.variant}@${workerKey(b.origin)}`:null;
}
export function validatePantry(p){
 if(!p||p.version!==1||typeof p.id!=='string'||typeof p.village!=='string'||typeof p.home!=='string'||!point(p.at)||!Array.isArray(p.occupants)||!p.occupants.length||p.occupants.some(id=>typeof id!=='string')||!Array.isArray(p.targets)||p.targets.length>16||new Set(p.targets.map(t=>t.item)).size!==p.targets.length)throw Error('Unsupported pantry record; preserve saved contents');
 p.targets.forEach(t=>pantryTarget(t.item,t.count));
 if(p.flight&&(!point(p.flight.source)||!point(p.flight.destination)||typeof p.flight.staff!=='string'||!Number.isInteger(p.flight.slot)||!Number.isInteger(p.flight.packSlot)||!['reserved','pickup','carried','delivery','uncertain'].includes(p.flight.phase)||!PANTRY_FOOD.includes(p.flight.item)||!Number.isInteger(p.flight.count)||p.flight.count<1||p.flight.count>64))throw Error('Unsupported pantry custody; preserve real pack');
 return p;
}
export function createHouseholdPantries({world,ItemStack,read,entity,stores,getVillages,publicStores,config,getJob,go,stepBudget,statuses,busy=()=>false}){
 const records=new Map(),errors=[],approved=new Set(),nativeBindings=new Map();let initialized=false;
 const put=p=>{validatePantry(p);const raw=JSON.stringify(p);if(raw.length>16000)throw Error('Pantry record budget exceeded');world.setDynamicProperty(PANTRY_PREFIX+p.id,raw);records.set(p.id,p);return p;};
 const list=v=>[...records.values()].filter(p=>p.village===v.id);
 const keep=(p,item)=>p.retired?0:p.targets.find(t=>t.item===item)?.count??0;
 const wholeSurplus=(have,target,amount)=>amount>0&&have>target&&amount<=have-target;
 const targetSlots=targets=>targets.reduce((n,t)=>{const max=Math.min(64,new ItemStack(t.item,1).maxAmount);if(!Number.isInteger(max)||max<1)throw Error('Native food stack limit unavailable');return n+Math.ceil(t.count/max);},0);
 const inv=p=>{const b=read(p);if(!b)throw Error('Load pantry/source chunk; stock is unknown');if(!['minecraft:chest','minecraft:barrel'].includes(b.typeId))throw Error('Pantry/source destroyed: preserve dropped food; explicitly assign a replacement');const c=stores.container(p);if(c.size!==27)throw Error('Use a single chest or barrel; separate double-chest halves');return c;};
 const counts=c=>{const result={};for(let n=0;n<c.size;n++){const i=c.getItem(n);if(i)result[i.typeId]=(result[i.typeId]??0)+i.amount;}return result;};
 function household(v,p){return !p.retired&&v.residents.some(r=>p.occupants.includes(r.id)&&pantryHome(v,r)===p.home);}
 function reconcile(v){for(let p of list(v)){const block=read(p.at);if(!p.broken&&(nativeBindings.get(p.id)?.isValid===false||block&&!['minecraft:chest','minecraft:barrel'].includes(block.typeId))){invalidate(p.at);continue;}if(!p.retired&&!household(v,p))put({...p,retired:true,targets:[],reason:'Occupants moved: obsolete food requests cleared; return real surplus'});}}
 function assign(v,r,at,authorizedBy){
 if(errors.length)throw Error("Unsupported saved pantry custody; preserve records and repair before new assignments");
 if(!authorizedBy||!pantryHome(v,r))throw Error('Explicit player assignment and a housed resident required');inv(at);
 const home=pantryHome(v,r);const b=v.completed.find(b=>b.id+':'+b.variant===r.home.building);
 if(workerDistance(at,b.origin)>32)throw Error('Choose a pantry within 32 blocks of the household building');
 if([...records.values()].some(p=>stores.aliases(p.at,at)))throw Error('Pantry already assigned (including retired pantry); drain/release it first');
 if(getVillages().some(t=>t.residents.some(r=>{const job=getJob(t,r);return job?.store&&stores.aliases(job.store,at);})))throw Error('Pantry is already a personal work store; choose separate storage');
 if(getVillages().some(t=>publicStores(t).some(s=>stores.aliases(s,at))))throw Error('Pantry must be separate from communal stores');
 if(list(v).some(p=>p.home===home&&!p.retired))throw Error('Household already has a pantry; retire/drain it first');
 if(records.size>=128)throw Error('Pantry history full (128); drain/release retired pantries');
 let sequence=world.getDynamicProperty('living_villages:pantrySequence')??0;
 if(!Number.isSafeInteger(sequence)||sequence>=Number.MAX_SAFE_INTEGER)throw Error('Pantry identity counter unavailable');
 let id;do{if(sequence>=Number.MAX_SAFE_INTEGER)throw Error('Pantry identity counter exhausted');id='pantry:'+(++sequence);}while(world.getDynamicProperty(PANTRY_PREFIX+id)!==undefined);
 world.setDynamicProperty('living_villages:pantrySequence',sequence);
 const result=put({version:1,id,village:v.id,home,at:{...at},occupants:v.residents.filter(t=>pantryHome(v,t)===home).map(t=>t.id),authorizedBy,targets:[],reason:'Assigned by player; set food targets to authorize replenishment',retired:false,flight:null});approved.add(result.id);nativeBindings.set(result.id,inv(at));return result;
 }
 // Bedrock exposes no persisted block-entity UUID in this API. After script/world
 // reload, a coordinate alone cannot prove the old chest survived. Explicitly
 // reapprove the saved binding; never silently adopt a replacement player chest.
 function confirm(id,at,authorizedBy){const p=records.get(id);if(!p||p.broken||!same(p.at,at)||!authorizedBy)throw Error('Reapprove the saved original pantry container at its exact location');const c=inv(at);approved.add(id);nativeBindings.set(id,c);return put({...p,authorizedBy,reason:'Saved pantry container explicitly reapproved; household identity and targets retained'});}
 function target(id,item,count){const p=records.get(id);if(!p||p.retired)throw Error('Choose an active assigned pantry');pantryTarget(item,count);const targets=p.targets.filter(t=>t.item!==item);if(count)targets.push({item,count});if(targets.length>16)throw Error('At most sixteen food targets');if(count>keep(p,item)&&targetSlots(targets)>27)throw Error(`Target increase needs ${targetSlots(targets)} native stack slots; this pantry has 27. Lower targets; existing food and saved targets are unchanged`);return put({...p,targets,reason:'Food targets saved; existing native cargo will deliver or return after revalidation'});}
 function retire(id){const p=records.get(id);if(!p)throw Error('Unknown pantry');return put({...p,retired:true,targets:[],reason:'Retired: returning real food, never deleting contents'});}
 function release(id){const p=records.get(id);if(!p?.retired||p.flight)throw Error('Retire and finish retained custody first');if(p.broken){if(!read(p.at))throw Error('Load original pantry chunk before release');world.setDynamicProperty(PANTRY_PREFIX+p.id,undefined);records.delete(p.id);return;}const c=inv(p.at);if(Object.entries(counts(c)).some(([id,n])=>n&&PANTRY_FOOD.includes(id)))throw Error('Return/remove remaining food before releasing pantry');world.setDynamicProperty(PANTRY_PREFIX+p.id,undefined);records.delete(p.id);}
 function invalidate(at){for(const p of records.values())if(same(p.at,at)){approved.delete(p.id);put({...p,retired:true,broken:true,targets:[],reason:'Assigned pantry destroyed: requests cleared. Native dropped food stays in world; carried food returns to communal storage'});}}
 function stock(v){reconcile(v);return list(v).map(p=>{let observed,error;try{observed=counts(inv(p.at));}catch(e){error=e.message;}return {...p,confirmed:approved.has(p.id),reason:!approved.has(p.id)&&!p.broken?'Explicitly reapprove saved pantry container after reload (targets and native cargo retained)':p.flight&&!entity(p.flight.staff)?.isValid?'Load original Storekeeper; real native pack or death drops are never refunded':p.reason,error,orders:p.targets.map(t=>({...t,observed:error?null:observed[t.item]??0,shortage:error?null:Math.max(0,t.count-(observed[t.item]??0)),reserved:[...records.values()].filter(q=>q.id===p.id&&q.flight&&!q.flight.returning).reduce((n,q)=>n+q.flight.count,0)}))};});}
 function approach(at){inv(at);if(read(at)?.typeId==='minecraft:chest'&&read({...at,y:at.y+1})?.isSolid)throw Error('Blocked chest lid: clear the block above pantry/source');for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]]){const p={x:at.x+x,y:at.y,z:at.z+z};if(read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&read({...p,y:p.y-1})?.isSolid)return p;}throw Error('Blocked store: clear a loaded standing space and walking route');}
 function reserved(at,slot,except){return [...records.values()].some(p=>p.id!==except&&p.flight&&['reserved','pickup','uncertain'].includes(p.flight.phase)&&same(p.flight.source,at)&&p.flight.slot===slot);}
 function isPantry(at){return [...records.values()].some(p=>stores.aliases(at,p.at));}
 function homeReady(v,p){if(household(v,p)&&!v.residents.some(r=>p.occupants.includes(r.id)&&pantryHome(v,r)===p.home&&farmerHoused(v,r.id,read)))throw Error('Load/restore a household assigned bed before food delivery');}
 function next(v,p){
 if(!approved.has(p.id))throw Error('Saved pantry needs explicit container reapproval after reload; use pantry controls then sneak/interact with original chest/barrel');
 if(!p.retired)homeReady(v,p);
 const dest=inv(p.at),have=counts(dest),shared=config(v).public.filter(a=>!isPantry(a));
 // Only return whole original stacks within the actual excess; never borrow approved stock.
 let retainedSurplus=false;
 for(let n=0;n<dest.size;n++){const i=dest.getItem(n);if(!i||!PANTRY_FOOD.includes(i.typeId)||have[i.typeId]<=keep(p,i.typeId)||reserved(p.at,n,p.id))continue;
  if(!wholeSurplus(have[i.typeId],keep(p,i.typeId),i.amount)){retainedSurplus=true;continue;}
  for(const out of shared){let c;try{c=inv(out);}catch{continue;}if(empty(c)>=0)return {source:p.at,destination:out,slot:n,item:i.typeId,count:i.amount,returning:true};}
  throw Error('Surplus return waits: load communal storage and clear one empty slot');
 }
 if(!household(v,p)||p.broken)return null;
 for(const t of p.targets){const missing=t.count-(have[t.item]??0);if(missing<=0)continue;if(empty(dest)<0)throw Error('Pantry full: clear one empty slot for a whole native stack');
  for(const at of shared){let source;try{source=inv(at);}catch{continue;}const own=config(v).stockRules?.find(r=>r.store===workerKey(at))?.targets.find(r=>r.item===t.item),stock=counts(source)[t.item]??0;
   for(let slot=0;slot<source.size;slot++){const i=source.getItem(slot);if(i?.typeId===t.item&&i.amount<=missing&&!reserved(at,slot,p.id)&&(!own||stock-i.amount>=own.max))return {source:at,destination:p.at,slot,item:t.item,count:i.amount,returning:false};}
  }
  throw Error(`Shortage: ${missing} ${t.item}; supply loaded communal stores, respect public reserves, split stacks to fit target (${missing} or fewer)`);
 }
 if(retainedSurplus)throw Error('Surplus retained: no whole native stack fits the excess without taking approved pantry stock; no food moved');
 return null;
 }
 const empty=c=>{for(let n=0;n<c.size;n++)if(!c.getItem(n))return n;return -1;};
 function walk(job,a,at,now){const stand=approach(at);if(workerDistance(a.location,{x:stand.x+.5,y:stand.y,z:stand.z+.5})>1.8){go(job,a,stand,now);return false;}return true;}
 function step(v,r,a,job,now){
 if(errors.length){statuses.set(r.id,"Unsupported saved pantry custody: preserve records; planning paused");return true;}
 if(!a?.isValid||(a.getComponent("minecraft:health")?.currentValue??1)<=0||r.role!=="storekeeper")return true;
 reconcile(v);let p=list(v).find(p=>p.flight?.staff===r.id);
 if(!p){if(busy(r.id))return false;
  storekeeperStation(v,r,read,a,false);
  for(const row of list(v).filter(p=>!p.flight&&!p.broken))try{const move=next(v,row);if(!move)continue;const pack=stores.container({entity:r.id}),packSlot=empty(pack);if(packSlot<0)throw Error('Storekeeper carried pack is full');p=put({...row,flight:{...move,source:{...move.source},destination:{...move.destination},staff:r.id,packSlot,phase:'reserved'},reason:'Food reserved; Storekeeper walking to source'});break;}catch(e){put({...row,reason:String(e.message??e)});}
  if(!p)return false;
 }
 let f=p.flight;const status=reason=>{statuses.set(r.id,reason);p=put({...p,reason});};
 try{
  storekeeperStation(v,r,read,a,false);const pack=stores.container({entity:r.id});
  if(f.phase==='uncertain'){status('Pantry native handoff uncertain: inspect source and carried pack; no replay. Use pantry inspection control');return true;}
  if(f.phase==='pickup'){
   // Never replay an extraction intent. A surviving native carried stack is the only cargo.
   const cargo=pack.getItem(f.packSlot);
   if(!cargo){put({...p,flight:null,reason:'Interrupted pickup: no carried food; source untouched or food collected. No replay'});return true;}
   if(cargo.typeId!==f.item||cargo.amount!==f.count){put({...p,flight:{...f,phase:'uncertain'},reason:'Carried slot changed during pickup; preserve player edits and inspect'});return true;}
   p=put({...p,flight:{...f,phase:'carried'}});f=p.flight;
  }
  if(f.phase==='delivery'){
   if(!pack.getItem(f.packSlot)){put({...p,flight:null,reason:'Native carried slot emptied: delivered or collected; never refund/replay'});return true;}
   // A delivery intent may have thrown before moving. Preserve the original live pack,
   // but require explicit inspection rather than assuming identical-looking player edits.
   put({...p,flight:{...f,phase:'uncertain'},reason:'Interrupted delivery: inspect native pack and output before resuming'});return true;
  }
  if(f.phase==='reserved'){
   if(p.broken){put({...p,flight:null,reason:'Destroyed pantry: unpaid reservation cleared; no food debited'});return true;}
   if(f.returning&&!wholeSurplus(counts(inv(p.at))[f.item]??0,keep(p,f.item),f.count)){put({...p,flight:null,reason:'Target/stock changed before surplus pickup: approved pantry stock retained'});return true;}
   if(!f.returning&&(!household(v,p)||(p.targets.find(t=>t.item===f.item)?.count??0)-(counts(inv(p.at))[f.item]??0)<f.count)){put({...p,flight:null,reason:'Target/home changed before pickup: obsolete reservation cleared'});return true;}
   if(!approved.has(p.id))throw Error('Reapprove saved pantry container in Mayor controls before new pickup');
   if(pack.getItem(f.packSlot))throw Error('Reserved carried slot was filled by player; clear it');
   if(!walk(job,a,f.source,now)){status('Walking to food source; clear route if blocked');return true;}
   const from=inv(f.source),item=from.getItem(f.slot);
   if(item?.typeId!==f.item||item.amount!==f.count){put({...p,flight:null,reason:'Source edited: reservation cleared, real food preserved'});return true;}
   // Final live planner check includes targets, public reserve, other reservations and capacity.
   const candidate=next(v,p);if(!candidate||!same(candidate.source,f.source)||candidate.slot!==f.slot||candidate.item!==f.item||candidate.count!==f.count||candidate.returning!==f.returning||!same(candidate.destination,f.destination)){put({...p,flight:null,reason:'Food order changed before debit; replanning'});return true;}
   if(typeof from.moveItem!=='function')throw Error('Native whole-stack move unavailable; source untouched');
   stepBudget();p=put({...p,flight:{...f,phase:'pickup'},reason:'Native pickup intent; never re-extract on recovery'});
   from.moveItem(f.slot,f.packSlot,pack);
   p=put({...p,flight:{...f,phase:'carried'},reason:'Real food in Storekeeper carried pack'});return true;
  }
  const cargo=pack.getItem(f.packSlot);
  if(!approved.has(p.id)&&!p.retired&&!p.broken)throw Error('Paid food retained: explicitly reapprove saved pantry container after reload');
  if(!cargo){put({...p,flight:null,reason:'Player collected carried food; no replacement or refund'});return true;}
  if(cargo.typeId!==f.item||cargo.amount!==f.count){put({...p,flight:{...f,phase:'uncertain'},reason:'Player edited carried slot: preserve contents and inspect before routing'});return true;}
  let destination=f.destination;
  if(f.returning){destination=config(v).public.find(at=>!isPantry(at)&&(()=>{try{return empty(inv(at))>=0;}catch{return false;}})());if(!destination)throw Error('Surplus return waits: clear a loaded approved communal slot');}
  if(!f.returning){let accepts=false;try{homeReady(v,p);accepts=household(v,p)&&!p.broken&&(p.targets.find(t=>t.item===f.item)?.count??0)-(counts(inv(p.at))[f.item]??0)>=cargo.amount;}catch{/* Destroyed/unloaded pantry retains cargo and explicit reason below. */}
   if(!accepts){
    // Unloaded is unknown, not target zero. Keep paid cargo until it can be observed.
    if(!p.retired&&!p.broken){homeReady(v,p);}if(!p.retired&&!p.broken&&!read(p.at))throw Error('Pantry unloaded: real food retained in carried pack');
    destination=config(v).public.find(at=>!isPantry(at)&&(()=>{try{return empty(inv(at))>=0;}catch{return false;}})());
    if(!destination)throw Error('Changed target/home: retained food needs a loaded communal return slot');
    p=put({...p,flight:{...f,destination:{...destination},returning:true}});f=p.flight;
   }
  }
  if(!walk(job,a,destination,now)){status('Carrying real food: walking to '+(f.returning?'communal return':'household pantry'));return true;}
  const to=inv(destination),slot=empty(to);if(slot<0)throw Error('Delivery full: clear one empty slot; real cargo remains carried');
  if(typeof pack.moveItem!=='function')throw Error('Native carried transfer unavailable; original food retained');
  stepBudget();put({...p,flight:{...f,phase:'delivery'},reason:'Native delivery intent; no replay after emptied carried slot'});
  pack.moveItem(f.packSlot,slot,to);put({...p,flight:null,reason:f.returning?'Real surplus returned':'Real food delivered; no food consumed'});return true;
 }catch(e){const current=records.get(p.id);statuses.set(r.id,String(e.message??e));put({...current,reason:String(e.message??e)});return true;}
 }
 function inspect(id,authorizedBy){const p=records.get(id);if(!p?.flight)throw Error('Choose a pantry with retained custody after inspecting native stores/pack');const f=p.flight,a=entity(f.staff);if(!a?.isValid){if(!p.retired||!authorizedBy)throw Error('Unavailable is not proven dead: load original staff, or retire and explicitly inspect/clear only this intent without refund');return put({...p,flight:null,reason:'Player inspected retired unavailable-staff request and released only its intent. Native source/pack/drops/recipient remain untouched; no death claim, refund or replay'});}if(f.phase!=='uncertain')throw Error('Choose an uncertain pantry after inspecting its stores and pack');const cargo=stores.container({entity:f.staff}).getItem(f.packSlot);if(cargo&&(cargo.typeId!==f.item||cargo.amount!==f.count))throw Error('Remove edited carried slot contents yourself; no overwrite or refund');return put({...p,flight:cargo?{...f,phase:'carried'}:null,reason:'Player inspected native custody; no extraction replay or replacement'});}
 // This edition never serializes paid item payloads into its request JSON:
 // the actual engine source/pack/recipient remains the only item owner. An
 // entityDie event is positive death evidence. An invalid lookup or a generic
 // entityRemove event can also be chunk unload, so those NEVER clear custody.
 function staffDied(id){for(const p of records.values())if(p.flight?.staff===id)put({...p,flight:null,reason:'Storekeeper death confirmed: obsolete haul cleared. Real source, carried death drops or recipient keep the food; no refund, replay or replacement actor'});}
 function init(){if(initialized)return;initialized=true;for(const key of world.getDynamicPropertyIds())if(key.startsWith(PANTRY_PREFIX))try{const p=validatePantry(JSON.parse(world.getDynamicProperty(key)));if(key!==PANTRY_PREFIX+p.id)throw Error('Invalid pantry key');records.set(p.id,p);}catch{errors.push(key);}
  world.afterEvents?.entityDie?.subscribe(e=>staffDied(e.deadEntity.id));
  world.afterEvents?.playerBreakBlock?.subscribe(e=>invalidate(e.block.location));world.afterEvents?.blockExplode?.subscribe(e=>invalidate(e.block.location));
 }
 return {init,records,errors,assign,confirm,confirmed:id=>approved.has(id),target,retire,release,inspect,stock,step,invalidate,staffDied,isPantry,busy:id=>[...records.values()].some(p=>p.flight?.staff===id),reserved};
}
