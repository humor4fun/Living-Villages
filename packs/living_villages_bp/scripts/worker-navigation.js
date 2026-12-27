import {explorerArrived,explorerCenter,explorerTraversal,surveyNavigationEvent} from './explorer-motion.js';
import {WORKER,workerDistance,workerKey} from "./worker-catalog.js";
import {hasStandingSupport} from './block-support.js';
export const WORKER_GUIDE="living_villages:worker_guide";
export const guideFamily=n=>"living_villages_worker_guide_"+n;
const supported=b=>!!b&&(hasStandingSupport(b)||b.typeId==="minecraft:grass_path");
const center=p=>({x:p.x+.5,y:p.y,z:p.z+.5});
export function createWorkerNavigation({world,put,read,protectedAt}){
 const guides=new Map();let requested=null;
 function release(id){const g=guides.get(id);if(g?.entity?.isValid)g.entity.remove();guides.delete(id);if(g){let actor;try{actor=world.getEntity(id);}catch{}if(actor?.isValid)actor.triggerEvent("living_villages:worker_stop");}}
 function go(job,actor,target,now,followers=[]){
  if(!actor?.isValid)throw Error("Worker unloaded");
  let waypoint=target;const distance=workerDistance(actor.location,center(target));
  if(distance>32){const ratio=24/distance,p={x:Math.floor(actor.location.x+(target.x-actor.location.x)*ratio),y:Math.floor(actor.location.y+(target.y-actor.location.y)*ratio),z:Math.floor(actor.location.z+(target.z-actor.location.z)*ratio)};let found=false;for(const dy of [0,1,-1,2,-2]){const at={...p,y:p.y+dy};if(read(at)?.isAir&&read({...at,y:at.y+1})?.isAir&&supported(read({...at,y:at.y-1}))){waypoint=at;found=true;break;}}if(!found)throw Error("Travel needs a safe loaded waypoint ahead");}
  if(!read(waypoint)){if(job.surveyActive)release(job.id);throw Error("Worker destination unloaded");}
  if(job.surveyActive&&explorerTraversal(read,target,protectedAt,job.id)!=='walkable'){release(job.id);throw Error('Explorer target blocked or unloaded; preserve walked evidence');}
  if((job.surveyActive?explorerArrived(actor,target,read,protectedAt,job.id):workerDistance(actor.location,center(target))<=WORKER.arrival)&&followers.every(e=>e?.isValid&&workerDistance(e.location,center(target))<6)){release(job.id);actor.triggerEvent("living_villages:worker_stop");return true;}
  let current=guides.get(job.id);
  if(!current?.entity?.isValid){
   // A newly scheduled owner can reclaim an old guide not used this tick. Never
   // evict a current request or exceed the existing native guide budget.
   if(requested&&guides.size>=WORKER.active){const stale=[...guides.keys()].reverse().find(id=>!requested.has(id));if(stale!==undefined)release(stale);}
   const used=new Set([...guides.values()].map(g=>g.slot)),slot=Array.from({length:WORKER.active},(_,i)=>i).find(i=>!used.has(i));if(slot===undefined)throw Error("Other workers are using the active travel budget");const e=world.getDimension("overworld").spawnEntity(WORKER_GUIDE,center(waypoint));e.addTag("lv_worker_guide");e.triggerEvent("living_villages:guide_"+slot);current={entity:e,slot,following:new Map()};guides.set(job.id,current);}
  const destination=job.surveyActive?explorerCenter(read,waypoint):center(waypoint);
  if(workerDistance(current.entity.location,destination)>.001)current.entity.teleport(destination);
  // Readding the same group removes the native follow goal and its path. Keep
  // that goal alive across script ticks, including when its guide moves ahead.
  const follow=(entity,event)=>{if(current.following.get(entity.id)!==event){entity.triggerEvent(event);current.following.set(entity.id,event);}};
  follow(actor,job.surveyActive?surveyNavigationEvent(current.slot):"living_villages:worker_nav_"+current.slot);
  for(const follower of followers)if(follower?.isValid)follow(follower,"living_villages:worker_nav_"+current.slot);
  requested?.add(job.id);
  const moved=!job.nav || workerDistance(actor.location,job.nav.at)>1;
  if(moved||job.nav.target!==workerKey(target))put({...job,nav:{at:{...actor.location},target:workerKey(target),since:now}});
  else if(now-job.nav.since>WORKER.stuckTicks){if(job.surveyActive)release(job.id);throw Error("Worker cannot reach this site; clear a walking route");}
  return false;
 }
 function clean(active){for(const [id,g] of guides)if(!active.has(id)||!g.entity.isValid)release(id);}
 function beginTick(){requested=new Set();for(const [id,g]of guides)if(!g.entity.isValid)release(id);}
 function endTick(pending=new Set()){if(requested){clean(new Set([...requested,...pending]));requested=null;}}
 function init(){for(const e of world.getDimension("overworld").getEntities({type:WORKER_GUIDE}))e.remove();}
 return {go,release,clean,beginTick,endTick,init};
}
