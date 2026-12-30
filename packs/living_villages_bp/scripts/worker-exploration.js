import {createExplorerExpeditions} from './explorer-expedition.js';
import {validateTrail,validateFoundingSite} from "./worker-validation.js";
import {WORKER,workerKey,workerDistance} from "./worker-catalog.js";
import {hash} from "./domain.js";
import {repairOrder,repairStrip} from './road-inspection.js';
import {roadEnd,roadPoints} from "./roads.js";
const PREFIX="living_villages:trail_",CANDIDATE="living_villages:founding_site_";
const cardinal=[[0,-1],[1,0],[0,1],[-1,0]];
export function createWorkerExploration(api){
 const {world,read,put,go,production,protect,surface,getVillages,roads,stores,supplyAddresses,SignSide}=api,trails=new Map(),sites=new Map();
 const saveTrail=t=>{validateTrail(t);if(t.points.length>WORKER.trailLength)throw Error("Trail survey budget reached");const raw=JSON.stringify(t);if(raw.length>30000)throw Error("Trail record full");world.setDynamicProperty(PREFIX+t.id,raw);trails.set(t.id,t);return t;};
 const expeditions=createExplorerExpeditions({...api,saveTrail,considerSite:(...args)=>considerSite(...args),trailsFor:id=>[...trails.values()].filter(t=>t.from===id),getTrail:id=>trails.get(id)});
 const saveSite=s=>{validateFoundingSite(s);world.setDynamicProperty(CANDIDATE+s.id,JSON.stringify(s));sites.set(s.id,s);return s;};
 function init(){for(const key of world.getDynamicPropertyIds())if(key.startsWith(PREFIX)||key.startsWith(CANDIDATE)){
  const raw=JSON.parse(world.getDynamicProperty(key));if(raw.version!==1||typeof raw.id!=="string")throw Error("Unsupported exploration record; preserving data");
  if(key.startsWith(PREFIX)){if(!Array.isArray(raw.points)||raw.points.length>WORKER.trailLength||raw.points.some(p=>!Array.isArray(p)||p.length!==3||!p.every(Number.isInteger)))throw Error("Invalid trail coordinates");validateTrail(raw);if(key!==PREFIX+raw.id)throw Error("Trail key mismatch");trails.set(raw.id,raw);}else{validateFoundingSite(raw);if(key!==CANDIDATE+raw.id)throw Error("Site key mismatch");sites.set(raw.id,raw);}
 }if(trails.size>WORKER.trails||sites.size>WORKER.candidates)throw Error("Exploration record count exceeded");}
 const toPoint=p=>({x:p[0],y:p[1],z:p[2]}),coords=p=>[p.x,p.y,p.z];
 function trail(job,v,actor,now){
  let t=job.task?.kind==="explore"&&trails.get(job.task.trail);
  if(!t){
   if(trails.size>=WORKER.trails)throw Error("World trail limit reached");
   const attempts=job.expeditions??0,direction=(hash(v.id+":"+job.id)+attempts)%4,known=getVillages().filter(other=>other.id!==v.id&&!other.defeated&&!trailsFor(v.id).some(t=>t.to===other.id)).sort((a,b)=>workerDistance(a.center,v.center)-workerDistance(b.center,v.center))[0];
   const start=surface(actor.location,4);if(!start)throw Error("Explorer needs a safe starting point");
   const [dx,dz]=cardinal[direction],id=(hash(job.id+":"+attempts)>>>0).toString(36)+"_"+v.id;
   t=saveTrail({version:1,id,from:v.id,to:null,direction,goal:known?coords(known.center):coords({x:v.center.x+dx*512,y:v.center.y,z:v.center.z+dz*512}),points:[coords(start)],complete:false,road:null});
   put({...job,task:{kind:"explore",trail:id},expeditions:attempts+1});return;
  }
  if(t.complete){put({...job,task:null});return;}
  const current=toPoint(t.points.at(-1));if(!go(job,actor,current,now))return;
  // Discovery follows loaded actors/settlement records; no unloaded village is
  // invented from a world seed or a guessed biome.
  let destination=getVillages().find(other=>other.id!==v.id&&workerDistance(other.center,current)<24);
  if(!destination&&api.discover)destination=api.discover(current,v);
  if(destination){saveTrail({...t,to:destination.id,complete:true});put({...job,task:null});return;}
  if(t.points.length>=WORKER.trailLength)throw Error("Trail survey reached its length budget");
  if(t.points.length%48===0)considerSite(job,v,current,t.id);
  const used=new Set(t.points.map(p=>p[0]+","+p[2])),goal=toPoint(t.goal),options=[];
  for(const [dx,dz] of cardinal)for(const dy of [0,1,-1]){
   const p={x:current.x+dx,y:current.y+dy,z:current.z+dz};if(used.has(p.x+","+p.z)||api.trailBlocked?.(p)||api.protectedAt(p,job.id))continue;
   const foot=read(p),head=read({...p,y:p.y+1}),floor=read({...p,y:p.y-1});
   if(!foot||!head||!floor||!floor.isSolid||floor.isWaterlogged||floor.getComponent?.("minecraft:inventory"))continue;
   if(!["minecraft:air","minecraft:short_grass","minecraft:tall_grass","minecraft:fern","minecraft:snow_layer"].includes(foot.typeId)||!head.isAir)continue;
   if(!["minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol","minecraft:stone","minecraft:sand","minecraft:grass_path"].includes(floor.typeId))continue;
   const score=Math.abs(p.x-goal.x)+Math.abs(p.z-goal.z)+Math.abs(dy)*.5;options.push({p,score});
  }
  options.sort((a,b)=>a.score-b.score||workerKey(a.p).localeCompare(workerKey(b.p)));const p=options[0]?.p;
  if(!p)throw Error("Trail blocked by water, a cliff or protected terrain; explorers never bridge gaps");
  const floor={...p,y:p.y-1},soil=read(floor);const blocks=[];
  if(!read(p).isAir)blocks.push(production.edit(p,"air"));
  if(["minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol"].includes(soil.typeId))blocks.push(production.edit(floor,"grass_path"));
  const next={...t,points:[...t.points,coords(p)]};
  if(blocks.length)production.act(job,{},[],blocks,{trailAppend:{id:t.id,point:coords(p)}});
  else put({...job,trailAppend:{id:t.id,point:coords(p)}});
  // Publish the route after the edit journal, with a replay-safe append token.
  saveTrail(next);put({...api.getJob(job.id),trailAppend:null});
 }
 function recoverAppend(job){if(!job.trailAppend)return job;const a=job.trailAppend,t=trails.get(a.id);if(!t)throw Error("Missing pending trail");if(workerKey(toPoint(t.points.at(-1)))!==workerKey(toPoint(a.point)))saveTrail({...t,points:[...t.points,a.point]});return put({...job,trailAppend:null});}
 function considerSite(job,v,p,trailId){
  if(sites.size>=WORKER.candidates||[...sites.values()].some(s=>workerDistance(toPoint(s.at),p)<96)||getVillages().some(other=>workerDistance(other.center,p)<160))return;
  for(const x of [-12,0,12])for(const z of [-12,0,12]){const at=surface({...p,x:p.x+x,z:p.z+z},1);if(!at||Math.abs(at.y-p.y)>1||protect(at,job.id))return;const b=read({...at,y:at.y-1});if(!b?.isSolid||b.getComponent?.("minecraft:inventory"))return;}
  const source=api.sourcePalette(p).palette,id=hash(workerKey(p)).toString(36);saveSite({version:1,id,from:v.id,at:coords(p),trail:trailId,palette:source,marked:false,claimed:null});
 }
 function writeSign(at,lines){const b=read(at),sign=b?.getComponent("minecraft:sign");if(!sign)throw Error("Native sign component unavailable");sign.setText(lines.join("\n"));sign.setText(lines.join("\n"),SignSide.Back);sign.setWaxed(true);}
 function mark(job,v,actor,now){if(job.signPending?.kind==="intersection"){writeSign(job.signPending.at,job.signPending.lines);put({...job,signPending:null,signs:[...(job.signs??[]),workerKey(job.signPending.at)].slice(-128)});return true;}const site=job.signPending?.site?sites.get(job.signPending.site):[...sites.values()].find(s=>s.from===v.id&&!s.marked);if(!site)return false;
  const p=toPoint(site.at),at={...p,x:p.x+2};if(!go(job,actor,p,now))return true;
  if(job.signPending){writeSign(job.signPending.at,job.signPending.lines);saveSite({...site,marked:true,marker:job.signPending.at});put({...job,signPending:null});return true;}
  if(!read(at)?.isAir||protect(at,job.id))throw Error("Founding marker location was changed");
  const wood=site.palette.wood??"oak",type=wood==="oak"?"standing_sign":wood+"_standing_sign",lines=["New settlement",site.id,"Surveyed site",v.name.slice(0,24)];
  production.act(job,{[wood+"_log"]:1},[],[production.edit(at,type,{ground_sign_direction:0})],{signPending:{at,lines,kind:"site",site:site.id}});return true;
 }
 function roadsFor(v){return roads.all().filter(r=>r.crewVillage===v.id||!r.crewVillage&&[r.from,r.to].includes(v.id)&&r.dirty);}
 function roadCrew(job,v,actor,now){
  const candidate=trailsFor(v.id).find(t=>t.complete&&t.to&&!t.road);
  if(candidate){const dest=getVillages().find(t=>t.id===candidate.to);if(dest){const r=roads.ensure(v,dest,now);if(r){roads.assignCrew(r.id,v.id,candidate.id);saveTrail({...candidate,road:r.id});}}}
  const list=roadsFor(v);if(!list.length)throw Error("Waiting for an explorer’s settlement connection or a damaged road");
  const funded=list.find(r=>job.roadCredit?.route===r.id&&roads.workStamp(r)===job.roadCredit.stamp);
  const first=funded??repairOrder(list,job.roadTurn??0,api.config?.(v)?.busyRoads!==false);
  if(!first.crewVillage)roads.assignCrew(first.id,v.id,null);
  const r=roads.get?.(first.id)??first;
  if(r.crewVillage&&r.crewVillage!==v.id)return;
  const points=[...roadPoints(r)],intersection=r.ready&&!r.dirty?intersections(r).find(p=>!(job.signs??[]).includes(workerKey({...p,x:p.x+2,z:p.z+2}))&&read({...p,x:p.x+2,z:p.z+2})?.isAir):null,target=intersection??(r.dirty||r.ready?points[r.audit%Math.max(1,points.length)]:(r.started?roadEnd(r):r.start??surface(r.origin,3)));if(!target)throw Error("Road entrance unavailable");
  const advance=()=>put({...job,roadTurn:((job.roadTurn??0)+1)%2147483647});
  try{
   if(!go(job,actor,target,now))return;
  }catch(error){
   advance();
   throw error;
  }
  if(r.ready&&!r.dirty){
   const next=advance();roads.visit?.(r.id);
   if(intersection)signpost(next,v,r,target);
   return;
  }
  if(r.dirty&&!r.pending&&!r.activeBridge){
   const next=advance();
   roads.visit(r.id);
   if(roads.surfaceLocked(r.id)||roads.isDisabled())throw Error('Road repair waits for surface work or recovery');
   const span=roads.bridgeAt?.(r.id,r.audit),blocked=p=>api.protectedAt?.(p,job.id);
   const plan=span?roads.bridgePlan(span,r.audit,read,blocked,production.edit)
    :repairStrip(r,points,read,p=>roads.isReserved(p)||blocked(p),production.edit);
   if(!plan.blocks.length)return;
   if(api.config?.(v)?.enabled===false)throw Error('Settlement work is paused');
   if(!r.dirty||roads.get(r.id).audit!==r.audit||roads.get(r.id).pending)throw Error('Road inspection changed; survey again');
   const face=new Set(plan.blocks.map(e=>workerKey(e.at)));
   for(const other of api.records?.values()??[]){
    if(other.pending?.blocks.some(e=>face.has(workerKey(e.at))))
     throw Error('Road repair waits for a pending crew payment');
   }
   production.act(next,plan.inputs,[],plan.blocks,{roadCredit:null},item=>item.typeId.endsWith('_shovel'));
   roads.repaired(r.id);
   return;
  }
  const stamp=roads.workStamp(r);
  for(const other of api.records?.values()??[]){
   if(other.id!==job.id&&(other.pending?.next?.roadCredit?.stamp===stamp||other.roadCredit?.stamp===stamp))
    throw Error('Another supplied crew holds this road order');
  }
  if(job.roadCredit?.stamp!==stamp){
   const inputs=r.activeBridge?{cobblestone:8,[(v.palette?.wood??"oak")+"_log"]:2}
    :roads.workCost?.(r,target,read)??{cobblestone:3};
   production.act(job,inputs,[],[],{roadCredit:{route:r.id,stamp}});
  }
 }
 let junctionSignature="",junctions=new Map();
 function intersections(route){const ready=roads.all().filter(r=>r.ready),signature=ready.map(r=>r.id+":"+r.path.length+":"+JSON.stringify(r.start)).join("|");if(signature!==junctionSignature){const cells=new Map();junctions=new Map();for(const r of ready){const points=[...roadPoints(r)];for(let i=0;i<points.length;i++){const p=points[i],k=p.x+","+p.z,c=cells.get(k)??{p,routes:new Set(),directions:new Set()};c.routes.add(r.id);for(const next of [points[i-1],points[i+1]].filter(Boolean))c.directions.add(Math.sign(next.x-p.x)+","+Math.sign(next.z-p.z));cells.set(k,c);}}for(const c of cells.values())if(c.routes.size>1&&c.directions.size>=3)for(const id of c.routes){const list=junctions.get(id)??[];list.push(c.p);junctions.set(id,list);}junctionSignature=signature;}return junctions.get(route.id)??[];}

 function signpost(job,v,route,p){
  if(job.signPending){writeSign(job.signPending.at,job.signPending.lines);put({...job,signPending:null,signs:[...(job.signs??[]),workerKey(job.signPending.at)].slice(-128)});return;}
  const connected=roads.all().filter(r=>r.ready&&[...roadPoints(r)].some(q=>q.x===p.x&&q.z===p.z));if(connected.length<2)return;
  const directions=new Set();for(const r of connected){const points=[...roadPoints(r)],i=points.findIndex(q=>q.x===p.x&&q.z===p.z);for(const next of [points[i-1],points[i+1]].filter(Boolean))directions.add(Math.sign(next.x-p.x)+","+Math.sign(next.z-p.z));}if(directions.size<3)return;
  const at={...p,x:p.x+2,z:p.z+2};if((job.signs??[]).includes(workerKey(at)))return;if(!read(at)?.isAir||!read({...at,y:at.y-1})?.isSolid||protect(at,job.id))return;
  const lines=["Trade routes"];
  for(const r of connected.slice(0,3)){const name=getVillages().find(v=>v.id===r.to)?.name??r.to,goal=r.goal,dx=goal.x-p.x,dz=goal.z-p.z,dir=Math.abs(dx)>Math.abs(dz)?dx>0?"E":"W":dz>0?"S":"N",points=[...roadPoints(r)],i=points.findIndex(q=>q.x===p.x&&q.z===p.z);lines.push(`${dir} ${name.slice(0,12)} ${points.length-1-i}b`);}
  const wood=v.palette?.wood??"oak",type=wood==="oak"?"standing_sign":wood+"_standing_sign";
  production.act(job,{[wood+"_log"]:1},[],[production.edit(at,type,{ground_sign_direction:0})],{signPending:{at,lines,kind:"intersection"}});
 }
 const trailsFor=id=>[...trails.values()].filter(t=>t.from===id);
 function waypoints(r){const t=trails.get(r.trail);if(!t)return;return t.points.map(toPoint);}
 function goal(r){const points=waypoints(r);if(!points?.length||!r.started)return r.goal;const end=roadEnd(r);let index=0,best=Infinity;for(let i=0;i<points.length;i++){const d=workerDistance(points[i],end);if(d<best){best=d;index=i;}}return index>=points.length-4?r.goal:points[Math.min(points.length-1,index+12)];}
 const trailAt=p=>[...trails.values()].some(t=>t.points.some(q=>p.x===q[0]&&p.z===q[2]&&p.y>=q[1]-1&&p.y<=q[1]+1))||[...sites.values()].some(s=>s.marker&&workerKey(s.marker)===workerKey(p));
 return {expeditions,trailAt,init,trail,recoverAppend,mark,roadCrew,trailsFor,getTrail:id=>trails.get(id),waypoints,goal,sites:()=>[...sites.values()],saveSite,toPoint,roadsFor,writeSign};
}
