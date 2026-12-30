import {createBridges} from "./bridges-runtime.js";
import {BRIDGE} from "./bridge-geometry.js";
import {ROAD,roadId,roadPoints,roadEnd,stepCode,positionKey,columnKey,reached,validateRoad,planRoadSegment,validPoint} from "./roads.js";
import {isBuildableGround} from "./blueprints.js";
import {validatePalette} from "./palettes.js";
import {paletteForFaction} from "./pillager-style.js";
import {initialPaving,appendPaving,acceptsPaving,stripPoints,repairLevel,ownedLanes,appendLanes,LIGHT_PAVING} from './road-materials.js';
const PREFIX="living_villages:road_";
const same=(a,b)=>a.matches(b[0],b[1]);
export function createRoads({world,BlockPermutation,sourcePalette,reserved,canWork=()=>true,crewAt,surveyGoal=r=>r.goal,surfaceLocked=()=>false,progressive=true}) {
 // Direct, unstaffed simulations supply their own work budget. The game binds
 // crewAt and delegates surface repairs to the worker inventory/block journal.
 const staffed=typeof crewAt==="function";
 crewAt??=()=>true;
 const records=new Map(),status=new Map(),columns=new Map();let rotation=0,disabled=false,reads=0;
 const get=p=>{if(++reads>ROAD.readBudget)return undefined;try{return world.getDimension("overworld").getBlock(p);}catch{return undefined;}};
 const bridges=createBridges({world,BlockPermutation,sourcePalette,reserved,canWork,read:get});
 const put=r=>{validateRoad(r);if(r.palette)validatePalette(r.palette);const raw=JSON.stringify(r);if(raw.length>30000)throw new Error("Road record too large");world.setDynamicProperty(PREFIX+r.id,raw);records.set(r.id,r);};
 function index(r){for(const p of [...(r.started ? roadPoints(r) : []),...(r.pending ? [r.pending.point] : [])])for(const [dx,dz] of [[0,0],[1,0],[-1,0],[0,1],[0,-1]]){const k=`${p.x+dx},${p.z+dz}`,old=columns.get(k);columns.set(k,{lo:Math.min(old?.lo ?? Infinity,p.y-2),hi:Math.max(old?.hi ?? -Infinity,p.y+1),ids:new Set([...(old?.ids ?? []),r.id])});}}
 function init(){bridges.init();try{for(const id of world.getDynamicPropertyIds().filter(id=>id.startsWith(PREFIX))){const r=validateRoad(JSON.parse(world.getDynamicProperty(id)));if(id!==PREFIX+r.id || records.size>=ROAD.maxRoutes)throw new Error("Invalid road key/count");if(r.palette)validatePalette(r.palette);if(r.material!==null && (typeof r.material!=="string" || r.material!==r.palette?.base))throw new Error("Invalid road material snapshot");records.set(r.id,r);index(r);}bridges.validateRoads(records);for(const r of records.values())if(bridges.dirty(r.id))put({...r,ready:false,dirty:true,audit:0});}catch(e){disabled=true;console.error("[Living Villages] Road data paused: "+e);}}
 function ensure(from,to,now){const id=roadId(from.id,to.id),existing=records.get(id);if(existing){if(![existing.from,existing.to].includes(from.id) || ![existing.from,existing.to].includes(to.id))throw new Error("Road ID collision");return existing;}
  if(disabled || bridges.isDisabled() || records.size>=ROAD.maxRoutes)return;
  const r={version:1,id,from:from.id,to:to.id,faction:from.faction==="pillager" ? "pillager" : "friendly",origin:{...from.center},goal:{...to.center},start:null,path:"",started:false,ready:false,lastTick:now,bank:0,audit:0,dirty:false,pending:null,palette:null,material:null,...(progressive?{progressive:true}:{})};put(r);return r;
 }
 function inspect(p,r,repair=false){
  if(!validPoint(p) || reserved(p))return false;const foot=get(p),head=get({...p,y:p.y+1}),floor=get({...p,y:p.y-1}),under=get({...p,y:p.y-2});if(!foot || !head || !floor || !under)return undefined;
  if(!foot.isAir || !head.isAir || floor.isWaterlogged || floor.getComponent?.("minecraft:inventory") || under.getComponent?.("minecraft:inventory"))return false;
  if(bridges.isDeck(p,floor.typeId))return "reuse";
  if(!under.isSolid)return false;
  const known=new Set([...records.values()].map(r=>r.material).filter(Boolean));
  if(known.has(floor.typeId) || acceptsPaving(r,floor.typeId))return "reuse";
  if(isBuildableGround(floor) || floor.getTags?.().includes("living_villages:buildable_ground"))return "build";
  return repair && floor.isAir && isBuildableGround(under) ? "build" : false;
 }
 function* startAt(r){const dx=r.goal.x-r.origin.x,dz=r.goal.z-r.origin.z,angle=Math.atan2(dz,dx);
  for(const radius of [0,4,8,12,20,28,36,48,64,80,96])for(let a=0;a<(radius ? 8 : 1);a++){const dir=angle+a*Math.PI/4,x=Math.round(r.origin.x+Math.cos(dir)*radius),z=Math.round(r.origin.z+Math.sin(dir)*radius);for(const y of [r.origin.y,r.origin.y-1,r.origin.y+1,r.origin.y-2,r.origin.y+2,r.origin.y-4,r.origin.y+4]){const p={x,y,z};if(inspect(p,r))return p;if(reads>ROAD.readBudget)return;}yield;}
 }
 function recover(r){const t=r.pending;if(!t)return true;if(!canWork())return false;
  const center=inspect(t.point,r,true);if(!center){status.set(r.id,"Road center waits for clear, loaded terrain");return false;}
  const material=t.material??r.material;
  for(const e of t.writes){const b=get(e.at),foot=get({...e.at,y:e.at.y+1}),head=get({...e.at,y:e.at.y+2});if(!b || !foot || !head){status.set(r.id,"Waiting for road chunks");return false;}if(reserved({...e.at,y:e.at.y+1}) || !foot.isAir || !head.isAir || b.getComponent?.("minecraft:inventory") || !same(b.permutation,e.before) && b.typeId!==material){status.set(r.id,"Road journal waits for changed terrain");return false;}}
  for(const e of t.writes){const b=get(e.at);if(!b)return false;if(b.typeId!==material)b.setPermutation(BlockPermutation.resolve(material));}
  const next={...r,pending:null,bank:Math.max(0,r.bank-ROAD.tileTicks),...(t.repair?{repairSerial:(r.repairSerial??0)+1}:{})};if(!t.repair){if(!r.started)next.started=true;else next.path+=t.code;Object.assign(next,appendPaving(r,t.level??0));next.lanes=appendLanes(r,t.point,t.writes);next.ready=reached(t.point,r.goal);}put(next);index(next);status.set(r.id,next.ready ? "Road connected" : "Building road");return true;
 }
 function lay(r,p,repair=false){const result=inspect(p,r,repair);if(result===undefined){status.set(r.id,"Waiting for road chunks");return false;}if(!result){status.set(r.id,"Road needs a clear, supported path");return false;}if(!canWork())return false;
  const end=r.started ? roadEnd(r) : p,dx=p.x-end.x,writes=[];
  const points=repair?[...roadPoints(r)]:[],i=repair?points.findIndex(q=>positionKey(q)===positionKey(p)):0,level=r.paving?(repair?repairLevel(r,points,i):0):0,material=r.paving?r.paving.materials[level]:r.material;
  const sides=repair?stripPoints(points,i,r).slice(1).map(q=>[q.x-p.x,q.z-p.z]):dx?[[0,1],[0,-1]]:[[1,0],[-1,0]];
  for(const [x,z] of [[0,0],...sides]){const at={x:p.x+x,y:p.y,z:p.z+z},kind=inspect(at,r,repair);if(!kind){if(x===0 && z===0)return false;continue;}if(kind==="build"){const floor=get({...at,y:at.y-1});if(!floor)return false;writes.push({at:{...at,y:at.y-1},before:[floor.typeId,floor.permutation.getAllStates()]});}}
  const code=r.started && !repair ? stepCode(end,p) : "";
  if(!writes.length){const next={...r,bank:Math.max(0,r.bank-ROAD.tileTicks),started:true,path:r.path+code,ready:repair ? r.ready : reached(p,r.goal),...(!repair?{...appendPaving(r,level),lanes:appendLanes(r,p,[])}:{})};put(next);index(next);return true;}
  const next={...r,pending:{point:p,code,writes,repair,...(r.paving?{material,level}:{})}};put(next);index(next);return recover(next);
 }
 function* buildBridge(r){const b=bridges.get(r.activeBridge);if(!b)throw new Error("Missing active bridge");if(b.length!==null && r.bank<BRIDGE.tileTicks)return;
  const result=yield* bridges.advance(r);status.set(r.id,bridges.status(r.activeBridge) ?? "Building bridge");if(!result)return;
  const next={...r,path:r.path+result.code,lanes:(r.lanes??"1".repeat(r.path.length+1))+"0".repeat(result.code.length),...appendPaving(r,r.paving?.materials.indexOf(r.material)??0,result.code.length),bank:Math.max(0,r.bank-BRIDGE.tileTicks),activeBridge:result.done ? null : r.activeBridge};next.ready=!next.dirty && !next.activeBridge && reached(result.point,r.goal) && bridges.complete(r.id);put(next);index(next);if(next.ready)status.set(r.id,"Road and bridge connected");
 }
 function* build(r){
  if(r.pending){recover(r);return;}
  if(!r.start){const p=yield* startAt(r);if(!p){status.set(r.id,reads>ROAD.readBudget ? "Waiting for road chunks" : "No safe road entrance yet");return;}const context=sourcePalette(p);const palette=paletteForFaction(context.palette,r.faction);r={...r,start:p,palette,material:palette.base};if(r.progressive)r.paving={...initialPaving(r),levels:''};put(r);}
  if(Math.abs(r.goal.x-r.origin.x)+Math.abs(r.goal.z-r.origin.z)>ROAD.maxSteps){status.set(r.id,"Nearest settlement exceeds the 8192-step road budget");return;}
  if(r.bank<ROAD.tileTicks)return;
  if(r.crewVillage&&!r.started&&!crewAt(r,r.start)){status.set(r.id,"Crew is walking to the road entrance");return;}
  if(!r.started){lay(r,r.start);return;}
  if(r.path.length>=ROAD.maxSteps){status.set(r.id,"Road length budget reached; clear a shorter route");return;}
  const goal=surveyGoal(r),bridge=bridges.tryStart({...r,goal});if(bridge){const next={...r,activeBridge:bridge.id,ready:false};put(next);yield* buildBridge(next);return;}
  const used=new Set([...roadPoints(r)].map(columnKey));used.delete(columnKey(roadEnd(r)));
  const plan=yield* planRoadSegment(roadEnd(r),goal,p=>inspect(p,r),used);if(!plan.points.length){status.set(r.id,plan.missing ? "Waiting for road chunks" : "Road blocked; clear a walkable detour");return;}lay(r,plan.points[0]);
 }
 function* auditRoad(r){if(!r.started || r.pending)return;const points=[...roadPoints(r)];let cursor=r.audit%points.length;
  for(let n=0;n<16 && n<points.length;n++) {
   const p=points[cursor],bridge=yield* bridges.audit(r,cursor,staffed);
   if(records.get(r.id)!==r)return;
   if(bridge!=="none"){
    if(bridge==="missing" && !r.dirty){cursor++;if(cursor===points.length){put({...r,audit:0});return;}continue;}
    if(bridge!=="ok"){
     const span=bridges.at(r.id,cursor);
     const audit=staffed&&span?.repair?span.pathStart+span.repair.section:bridge==="missing"||staffed?cursor:0;
     put({...r,ready:false,dirty:true,audit,damageReports:Math.min(65535,(r.damageReports??0)+Number(!r.dirty))});
     status.set(r.id,bridges.status(span?.id)??"Waiting to verify bridge");
     return;
    }
    cursor++;if(cursor===points.length){put({...r,audit:0,dirty:bridges.dirty(r.id),ready:!r.activeBridge && !bridges.dirty(r.id) && reached(roadEnd(r),r.goal) && bridges.complete(r.id)});return;}if(n%4===3)yield;continue;
   }
   let kind=inspect(p,r,true);
   if(staffed&&kind!==undefined){
    if(kind==="build")kind=false;
    const mask=ownedLanes(r,cursor);
    for(const [lane,q] of stripPoints(points,cursor,r).entries()){
     if(!(mask&(1<<lane)))continue;
     const b=get({...q,y:q.y-1});
     if(!b){kind=undefined;break;}
     if(b.isAir){kind="build";break;}
     const level=r.paving?.materials.indexOf(b.typeId)??-1;
     if(!acceptsPaving(r,b.typeId)||b.typeId!==LIGHT_PAVING&&level<Number(r.paving?.levels[cursor]??-1)){kind=false;break;}
    }
   }
   // Connected roads remain usable when unloaded. A damaged road must be
   // verified all the way through before it can carry supplies again.
   if(kind===undefined && r.dirty){put({...r,audit:cursor});status.set(r.id,"Waiting to verify unloaded road");return;}
   if(kind===false || kind==="build"){
    const next={...r,ready:false,dirty:true,audit:cursor,damageReports:Math.min(65535,(r.damageReports??0)+Number(!r.dirty))};put(next);if(!staffed && kind==="build" && r.bank>=ROAD.tileTicks)lay(next,p,true);status.set(r.id,"Repairing a changed road");return;
   }
   cursor++;if(cursor===points.length){put({...r,audit:0,dirty:bridges.dirty(r.id),ready:!r.activeBridge && !bridges.dirty(r.id) && reached(roadEnd(r),r.goal) && bridges.complete(r.id)});return;}
   if(n%4===3){yield;if(records.get(r.id)!==r)return;}
  }put({...r,audit:cursor});
 }
 function* work(now,needed){if(disabled || bridges.isDisabled())return;reads=0;const list=[...new Set(needed)].map(id=>records.get(id)).filter(Boolean);if(!list.length)return;
  for(let i=0;i<Math.min(ROAD.tilesPerPass,list.length);i++){const id=list[(rotation+i)%list.length].id;let r=records.get(id);const delta=now>=r.lastTick ? Math.min(ROAD.maxBank,now-r.lastTick) : 0;const next={...r,lastTick:now,bank:Math.min(ROAD.maxBank,r.bank+delta)};
   try{if(surfaceLocked(id)){status.set(id,'A worker is completing a surface upgrade');continue;}put(next);r=next;if(!canWork())return;const target=r.pending?.point??(r.dirty||r.ready?[...roadPoints(r)][r.audit%Math.max(1,r.path.length+1)]:r.started?roadEnd(r):r.start??r.origin);if(!crewAt(r,target)){status.set(id,"Waiting for a supplied road crew at the work face");continue;}if(r.pending)recover(r);else if(r.activeBridge && bridges.get(r.activeBridge)?.pending)yield* buildBridge(r);else if(r.dirty)yield* auditRoad(r);else if(r.activeBridge)yield* buildBridge(r);else if(r.ready)yield* auditRoad(r);else yield* build(r);}catch(e){const failed=records.get(id);if(failed?.ready || failed?.dirty){const closed={...failed,ready:false,dirty:true,audit:0};records.set(id,closed);try{put(closed);}catch{/* Keep the live route closed until persistence recovers. */}}status.set(id,String(e));console.warn("[Living Villages] Road work paused: "+e);}if(reads>=ROAD.readBudget)break;yield;
  }rotation=(rotation+1)%list.length;
 }
 function invalidate(at){if(disabled || bridges.isDisabled())return;const c=columns.get(columnKey(at)),ids=bridges.invalidate(at);if(c && at.y>=c.lo && at.y<=c.hi)for(const id of c.ids)ids.add(id);for(const id of ids){const r=records.get(id);if(r?.started && (!r.dirty || r.audit!==0)){const next={...r,ready:false,dirty:true,audit:0,damageReports:Math.min(65535,(r.damageReports??0)+Number(!r.dirty))};records.set(id,next);try{put(next);}catch(e){console.warn("[Living Villages] Road damage save awaits retry: "+e);}}}}
 const protectedAt=p=>disabled || bridges.protectedAt(p) || (()=>{const c=columns.get(columnKey(p));return !!c && p.y>=c.lo && p.y<=c.hi;})();
 function collides(origin,plan){if(disabled || bridges.collides(origin,plan))return true;for(let x=origin.x;x<origin.x+plan.width;x++)for(let z=origin.z;z<origin.z+plan.depth;z++){const c=columns.get(`${x},${z}`);if(c && origin.y<=c.hi && origin.y+plan.height>c.lo)return true;}return false;}
 const assignCrew=(id,village,trail)=>{const r=records.get(id);if(!r||r.crewVillage&&r.crewVillage!==village)return;put({...r,crewVillage:village,...(trail?{trail}:{})});};
 const workStamp=r=>{const b=r.activeBridge&&bridges.get(r.activeBridge);return `${r.id}:${r.path.length}:${r.dirty?r.audit:"build"}:${b?b.built+":"+b.offset+":"+JSON.stringify(b.repair):"road"}${r.repairSerial===undefined?"":":"+r.repairSerial}`;};
 function recordSurface(id,i,material){
  const r=records.get(id);
  if(!r?.started||!Number.isInteger(i)||i<0||i>r.path.length)throw Error('Road upgrade target changed');
  const paving=r.paving??initialPaving(r),level=paving.materials.indexOf(material);
  if(level<0)throw Error('Upgrade is outside the saved source material family');
  if(Number(paving.levels[i])>=level)return r;
  put({...r,
   paving:{...paving,levels:paving.levels.slice(0,i)+level+paving.levels.slice(i+1)}});
  return records.get(id);
 }
 function workCost(r,p,read){
  if(!r.started||!r.dirty)return !r.paving&&!r.progressive?{cobblestone:3}:{};
  const points=[...roadPoints(r)],i=points.findIndex(q=>positionKey(q)===positionKey(p));if(i<0)return {};
  const span=bridges.at(r.id,i);
  if(span){
   if(!staffed)return {cobblestone:8,[(r.palette.wood??'oak')+'_log']:2};
   try{return bridges.estimate(span,i,read,()=>false).inputs;}catch{return {};}
  }
  const level=repairLevel(r,points,i),material=r.paving?.materials[level]??r.material;let count=0;
  for(const [lane,q] of stripPoints(points,i,r).entries()){
   if(!(ownedLanes(r,i)&(1<<lane)))continue;
   const b=read({...q,y:q.y-1}),foot=read(q),head=read({...q,y:q.y+1}),under=read({...q,y:q.y-2});
   if(!b||!foot?.isAir||!head?.isAir||!under?.isSolid||b.getComponent?.('minecraft:inventory')||under.getComponent?.('minecraft:inventory')||reserved(q))continue;
   if(b.isAir)count++;
  }
  if(staffed&&material==='minecraft:grass_path')return count?{dirt:count}:{};
  return count&&!(r.progressive&&level===0)?{[material]:count}:{};
 }
 const travelers=new Map();
 function observe(actor,location){
  if(disabled||!location||![location.x,location.y,location.z].every(Number.isFinite))return;
  const at={x:Math.floor(location.x),y:Math.floor(location.y),z:Math.floor(location.z)};
  const key=positionKey(at),prior=travelers.get(actor),now=world.getAbsoluteTime();
  if(prior?.key===key){prior.tick=now;return;}
  if(!prior&&travelers.size>=512)travelers.delete(travelers.keys().next().value);
  travelers.set(actor,{key,tick:now});
  const c=columns.get(columnKey(at));
  if(!prior||!c||now<prior.tick||now-prior.tick>200)return;
  const previous=prior.key;
  const [x,y,z]=previous.split(',').map(Number);
  if(Math.abs(at.y-y)>1||Math.abs(at.x-x)+Math.abs(at.z-z)>8)return;
  for(const id of c.ids){
   const r=records.get(id);
   if(!r?.started||r.pending||r.dirty||!r.ready||(r.traffic??0)>=255)continue;
   let from=false,to=false;
   for(const point of roadPoints(r)){
    const cell=positionKey(point);
    from||=cell===previous;
    to||=cell===key;
    if(from&&to){put({...r,traffic:(r.traffic??0)+1});break;}
   }
  }
 }
 function visit(id){
  const r=records.get(id);
  if(!r||disabled)return;
  put({...r,traffic:Math.floor((r.traffic??0)/2),inspections:Math.min(65535,(r.inspections??0)+1)});
 }
 function repaired(id){
  const r=records.get(id);
  if(r)put({...r,repairSerial:(r.repairSerial??0)+1});
 }
 return {observe,visit,repaired,bridgeAt:bridges.at,bridgePlan:bridges.estimate,init,ensure,work,assignCrew,workStamp,recordSurface,workCost,surfaceLocked,get:id=>records.get(id),all:()=>[...records.values()],status:id=>status.get(id),invalidate,protectedAt,collides,isReserved:reserved,isDisabled:()=>disabled || bridges.isDisabled(),bridges:bridges.all};
}
