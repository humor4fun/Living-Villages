import {WORKER,workerDistance} from "./worker-catalog.js";
import {hostile,residentType} from "./factions.js";
export const COLONY_SUPPLIES={...WORKER.colonyCost,chest:1,iron_pickaxe:1,iron_axe:1,iron_shovel:1,iron_hoe:1,torch:16,wheat_seeds:16,oak_sapling:8,water_bucket:2};
export function createWorkerColonies(api){
 const {world,put,stores,production,supplyAddresses,exploration,navigation,read}=api;
 function send(job,v,site){
  if(exploration.sites){site=exploration.sites().find(current=>current.id===site.id);if(!site)throw Error("Settlement marker no longer exists");}
  if(!site.marked||site.claimed)throw Error("Choose an unclaimed, marked settlement site");
  if(job.role!=="pioneer"||job.pending||job.colony)throw Error("Choose an idle Pioneer");
  if(!site.trail||!exploration.trailsFor(v.id).some(t=>t.id===site.trail))throw Error("No surveyed walking trail to that site");
  if([...api.records.values()].filter(r=>r.colony&&!r.colony.done).length>=2)throw Error("Two settlement teams are already travelling");
  const cost={...COLONY_SUPPLIES},wood=v.palette?.wood??"oak";delete cost.oak_log;cost[wood+"_log"]=64;
  const outputs=Object.entries(cost).map(([typeId,amount])=>({typeId:"minecraft:"+typeId,amount})),plan=stores.plan(api.sourceAddresses(job),cost,outputs);
  stores.commit(job,{slots:plan.slots,next:{colony:{site:site.id,stage:"forming",cursor:0,members:[],token:job.id+":"+world.getAbsoluteTime(),wood}}});
  exploration.saveSite({...site,claimed:job.id});
 }
 function step(job,v,actor,now){
  const t=job.colony;if(!t)return;const site=exploration.sites().find(s=>s.id===t.site);if(!site)throw Error("Settlement site record unavailable");
  if(!site.claimed)exploration.saveSite({...site,claimed:job.id});else if(site.claimed!==job.id)throw Error("Another team has claimed this site");
  const dim=world.getDimension("overworld"),roles=["farmer","lumberjack","miner","arborist"];
  if(t.stage==="forming"){
   const slot=t.members.length;
   if(slot>=roles.length){put({...job,colony:{...t,stage:"travelling"}});return;}
   const tag="lv_colony:"+t.token+":"+slot,existing=dim.getEntities({type:residentType(v),tags:[tag]})[0];
   if(t.spawning&&!existing)throw Error("Interrupted team recruitment needs review; duplicate settlers will not be spawned");
   let member=existing;
   if(!member){
    if(dim.getEntities({type:"living_villages:resident"}).length+dim.getEntities({type:"living_villages:pillager_resident"}).length>=128)throw Error("Loaded resident budget reached");
    const p=api.surface({...actor.location,x:actor.location.x+slot%2+2,z:actor.location.z+Math.floor(slot/2)+2},2);if(!p)throw Error("Team needs a safe assembly area");
    put({...job,colony:{...t,spawning:true}});member=dim.spawnEntity(residentType(v),{x:p.x+.5,y:p.y,z:p.z+.5});member.addTag(tag);member.triggerEvent("living_villages:job_"+roles[slot]);member.nameTag="Settler "+(slot+1)+" the "+roles[slot];
   }
   put({...job,colony:{...t,members:[...t.members,member.id],spawning:false}});return;
  }
  const members=t.members.map(id=>world.getEntity(id)).filter(e=>e?.isValid);if(members.length!==t.members.length)throw Error("A settlement teammate is unloaded or missing; the team waits with its real supplies");if(members.length<3)throw Error("Settlement team has disbanded; surviving supplies stay in the Pioneer’s pack");
  const trail=exploration.getTrail(site.trail);if(!trail)throw Error("Settlement trail unavailable");
  if(t.stage==="travelling"){
   const route=trail.points,p=exploration.toPoint(route[Math.min(t.cursor,route.length-1)]);
   if(!navigation.go(job,actor,p,now,members))return;
   if(workerDistance(p,exploration.toPoint(site.at))<8){put({...job,colony:{...t,stage:"founding"}});return;}
   if(t.cursor>=route.length-1)throw Error("The surveyed trail does not reach the selected site");
   put({...job,colony:{...t,cursor:t.cursor+1}});return;
  }
  const at=exploration.toPoint(site.at),depot={x:at.x-3,y:at.y,z:at.z};
  if(!t.depot){if(!read(depot)?.isAir||!read({...depot,y:depot.y-1})?.isSolid)throw Error("Starter depot needs a clear supported position");production.act(job,{chest:1},[],[production.edit(depot,"chest",{"minecraft:cardinal_direction":"north"})],{colony:{...t,depot}});return;}
  if(!t.funded){production.act(job,{[t.wood+"_log"]:64,cobblestone:128,white_wool:24,bread:16},[],[],{colony:{...t,funded:true}});return;}
  const camp=api.foundSettlement(v,site,[actor,...members],t.token);if(!camp)throw Error("Settlement limit or site conflict prevents founding");
  api.configure(camp,{enabled:true,public:[t.depot]});
  // Remaining real tools, seeds and food are unloaded into the starter depot.
  const bag=stores.container({entity:job.id});for(let slot=0;slot<bag.size;slot++)if(bag.getItem(slot)){stores.moveSlot(job,{entity:job.id},t.depot,slot,bag.getItem(slot).amount);return;}
  exploration.saveSite({...site,settlement:camp.id});put({...job,village:camp.id,colony:null,task:null});
 }
 function cancel(job,v){if(job.pending||!job.colony||job.colony.funded||job.colony.spawning)throw Error("Finish pending founding work before cancelling");const site=exploration.sites().find(s=>s.id===job.colony.site);if(site?.claimed===job.id)exploration.saveSite({...site,claimed:null});navigation.release(job.id);for(const id of job.colony.members){const e=world.getEntity(id);if(e?.isValid){e.triggerEvent("living_villages:worker_stop");e.addTag("lv_home:"+v.id);e.setDynamicProperty("living_villages:home","null");e.setDynamicProperty("living_villages:work","null");}}return put({...job,colony:null,task:null});}
 return {send,step,cancel};
}
