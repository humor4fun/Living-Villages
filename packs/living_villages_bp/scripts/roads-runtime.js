import {ROAD,roadId,roadPoints,roadEnd,stepCode,positionKey,columnKey,reached,validateRoad,planRoadSegment,validPoint} from "./roads.js";
import {isBuildableGround} from "./blueprints.js";
import {validatePalette} from "./palettes.js";
import {paletteForFaction} from "./pillager-style.js";
const PREFIX="living_villages:road_";
const same=(a,b)=>a.matches(b[0],b[1]);
export function createRoads({world,BlockPermutation,sourcePalette,reserved,canWork=()=>true}) {
 const records=new Map(),status=new Map(),columns=new Map();let rotation=0,disabled=false,reads=0;
 const get=p=>{if(++reads>ROAD.readBudget)return undefined;try{return world.getDimension("overworld").getBlock(p);}catch{return undefined;}};
 const put=r=>{validateRoad(r);if(r.palette)validatePalette(r.palette);const raw=JSON.stringify(r);if(raw.length>30000)throw new Error("Road record too large");world.setDynamicProperty(PREFIX+r.id,raw);records.set(r.id,r);};
 function index(r){for(const p of [...(r.started ? roadPoints(r) : []),...(r.pending ? [r.pending.point] : [])])for(const [dx,dz] of [[0,0],[1,0],[-1,0],[0,1],[0,-1]]){const k=`${p.x+dx},${p.z+dz}`,old=columns.get(k);columns.set(k,{lo:Math.min(old?.lo ?? Infinity,p.y-2),hi:Math.max(old?.hi ?? -Infinity,p.y+1),ids:new Set([...(old?.ids ?? []),r.id])});}}
 function init(){try{for(const id of world.getDynamicPropertyIds().filter(id=>id.startsWith(PREFIX))){const r=validateRoad(JSON.parse(world.getDynamicProperty(id)));if(id!==PREFIX+r.id || records.size>=ROAD.maxRoutes)throw new Error("Invalid road key/count");if(r.palette)validatePalette(r.palette);if(r.material!==null && (typeof r.material!=="string" || r.material!==r.palette?.base))throw new Error("Invalid road material snapshot");records.set(r.id,r);index(r);}}catch(e){disabled=true;console.error("[Living Villages] Road data paused: "+e);}}
 function ensure(from,to,now){const id=roadId(from.id,to.id),existing=records.get(id);if(existing){if(![existing.from,existing.to].includes(from.id) || ![existing.from,existing.to].includes(to.id))throw new Error("Road ID collision");return existing;}
  if(disabled || records.size>=ROAD.maxRoutes)return;
  const r={version:1,id,from:from.id,to:to.id,faction:from.faction==="pillager" ? "pillager" : "friendly",origin:{...from.center},goal:{...to.center},start:null,path:"",started:false,ready:false,lastTick:now,bank:0,audit:0,dirty:false,pending:null,palette:null,material:null};put(r);return r;
 }
 function inspect(p,r,repair=false){
  if(!validPoint(p) || reserved(p))return false;const foot=get(p),head=get({...p,y:p.y+1}),floor=get({...p,y:p.y-1}),under=get({...p,y:p.y-2});if(!foot || !head || !floor || !under)return undefined;
  if(!foot.isAir || !head.isAir || !under.isSolid || floor.isWaterlogged || floor.getComponent?.("minecraft:inventory") || under.getComponent?.("minecraft:inventory"))return false;
  const known=new Set([...records.values()].map(r=>r.material).filter(Boolean));
  if(known.has(floor.typeId) || floor.typeId==="minecraft:grass_path")return "reuse";
  if(isBuildableGround(floor) || floor.getTags?.().includes("living_villages:buildable_ground"))return "build";
  return repair && floor.isAir && isBuildableGround(under) ? "build" : false;
 }
 function* startAt(r){const dx=r.goal.x-r.origin.x,dz=r.goal.z-r.origin.z,angle=Math.atan2(dz,dx);
  for(const radius of [0,4,8,12,20,28,36,48,64,80,96])for(let a=0;a<(radius ? 8 : 1);a++){const dir=angle+a*Math.PI/4,x=Math.round(r.origin.x+Math.cos(dir)*radius),z=Math.round(r.origin.z+Math.sin(dir)*radius);for(const y of [r.origin.y,r.origin.y-1,r.origin.y+1,r.origin.y-2,r.origin.y+2,r.origin.y-4,r.origin.y+4]){const p={x,y,z};if(inspect(p,r))return p;if(reads>ROAD.readBudget)return;}yield;}
 }
 function recover(r){const t=r.pending;if(!t)return true;if(!canWork())return false;
  const center=inspect(t.point,r,true);if(!center){status.set(r.id,"Road center waits for clear, loaded terrain");return false;}
  for(const e of t.writes){const b=get(e.at),foot=get({...e.at,y:e.at.y+1}),head=get({...e.at,y:e.at.y+2});if(!b || !foot || !head){status.set(r.id,"Waiting for road chunks");return false;}if(reserved({...e.at,y:e.at.y+1}) || !foot.isAir || !head.isAir || b.getComponent?.("minecraft:inventory") || !same(b.permutation,e.before) && b.typeId!==r.material){status.set(r.id,"Road journal waits for changed terrain");return false;}}
  for(const e of t.writes){const b=get(e.at);if(!b)return false;if(b.typeId!==r.material)b.setPermutation(BlockPermutation.resolve(r.material));}
  const next={...r,pending:null,bank:Math.max(0,r.bank-ROAD.tileTicks)};if(!t.repair){if(!r.started)next.started=true;else next.path+=t.code;next.ready=reached(t.point,r.goal);}put(next);index(next);status.set(r.id,next.ready ? "Road connected" : "Building road");return true;
 }
 function lay(r,p,repair=false){const result=inspect(p,r,repair);if(result===undefined){status.set(r.id,"Waiting for road chunks");return false;}if(!result){status.set(r.id,"Road needs a clear, supported path");return false;}if(!canWork())return false;
  const end=r.started ? roadEnd(r) : p,dx=p.x-end.x,dz=p.z-end.z,sides=dx ? [[0,1],[0,-1]] : [[1,0],[-1,0]],writes=[];
  for(const [x,z] of [[0,0],...sides]){const at={x:p.x+x,y:p.y,z:p.z+z},kind=inspect(at,r,repair);if(!kind){if(x===0 && z===0)return false;continue;}if(kind==="build"){const floor=get({...at,y:at.y-1});if(!floor)return false;writes.push({at:{...at,y:at.y-1},before:[floor.typeId,floor.permutation.getAllStates()]});}}
  const code=r.started && !repair ? stepCode(end,p) : "";
  if(!writes.length){const next={...r,bank:Math.max(0,r.bank-ROAD.tileTicks),started:true,path:r.path+code,ready:repair ? r.ready : reached(p,r.goal)};put(next);index(next);return true;}
  const next={...r,pending:{point:p,code,writes,repair}};put(next);index(next);return recover(next);
 }
 function* build(r){
  if(r.pending){recover(r);return;}
  if(!r.start){const p=yield* startAt(r);if(!p){status.set(r.id,reads>ROAD.readBudget ? "Waiting for road chunks" : "No safe road entrance yet");return;}const context=sourcePalette(p);const palette=paletteForFaction(context.palette,r.faction);r={...r,start:p,palette,material:palette.base};put(r);}
  if(Math.abs(r.goal.x-r.origin.x)+Math.abs(r.goal.z-r.origin.z)>ROAD.maxSteps){status.set(r.id,"Nearest settlement exceeds the 8192-step road budget");return;}
  if(r.bank<ROAD.tileTicks)return;
  if(!r.started){lay(r,r.start);return;}
  if(r.path.length>=ROAD.maxSteps){status.set(r.id,"Road length budget reached; clear a shorter route");return;}
  const used=new Set([...roadPoints(r)].map(columnKey));used.delete(columnKey(roadEnd(r)));
  const plan=yield* planRoadSegment(roadEnd(r),r.goal,p=>inspect(p,r),used);if(!plan.points.length){status.set(r.id,plan.missing ? "Waiting for road chunks" : "Road blocked; clear a walkable detour");return;}lay(r,plan.points[0]);
 }
 function* auditRoad(r){if(!r.started || r.pending)return;const points=[...roadPoints(r)];let cursor=r.audit%points.length;
  for(let n=0;n<16 && n<points.length;n++) {
   const p=points[cursor],kind=inspect(p,r,true);
   // Connected roads remain usable when unloaded. A damaged road must be
   // verified all the way through before it can carry supplies again.
   if(kind===undefined && r.dirty){put({...r,audit:cursor});status.set(r.id,"Waiting to verify unloaded road");return;}
   if(kind===false || kind==="build"){
    const next={...r,ready:false,dirty:true,audit:cursor};put(next);if(kind==="build" && r.bank>=ROAD.tileTicks)lay(next,p,true);status.set(r.id,"Repairing a changed road");return;
   }
   cursor++;if(cursor===points.length){put({...r,audit:0,dirty:false,ready:reached(roadEnd(r),r.goal)});return;}
   if(n%4===3)yield;
  }put({...r,audit:cursor});
 }
 function* work(now,needed){if(disabled)return;reads=0;const list=[...new Set(needed)].map(id=>records.get(id)).filter(Boolean);if(!list.length)return;
  for(let i=0;i<Math.min(ROAD.tilesPerPass,list.length);i++){const id=list[(rotation+i)%list.length].id;let r=records.get(id);const delta=now>=r.lastTick ? Math.min(ROAD.maxBank,now-r.lastTick) : 0;const next={...r,lastTick:now,bank:Math.min(ROAD.maxBank,r.bank+delta)};
   try{put(next);r=next;if(!canWork())return;if(r.pending)recover(r);else if(r.ready || r.dirty)yield* auditRoad(r);else yield* build(r);}catch(e){status.set(id,String(e));console.warn("[Living Villages] Road work paused: "+e);}if(reads>=ROAD.readBudget)break;yield;
  }rotation=(rotation+1)%list.length;
 }
 function invalidate(at){if(disabled)return;const c=columns.get(columnKey(at));if(!c || at.y<c.lo || at.y>c.hi)return;for(const id of c.ids){const r=records.get(id);if(r?.started && (!r.dirty || r.audit!==0)){const next={...r,ready:false,dirty:true,audit:0};records.set(id,next);try{put(next);}catch(e){console.warn("[Living Villages] Road damage save awaits retry: "+e);}}}}
 const protectedAt=p=>disabled || (()=>{const c=columns.get(columnKey(p));return !!c && p.y>=c.lo && p.y<=c.hi;})();
 function collides(origin,plan){if(disabled)return true;for(let x=origin.x;x<origin.x+plan.width;x++)for(let z=origin.z;z<origin.z+plan.depth;z++){const c=columns.get(`${x},${z}`);if(c && origin.y<=c.hi && origin.y+plan.height>c.lo)return true;}return false;}
 return {init,ensure,work,get:id=>records.get(id),all:()=>[...records.values()],status:id=>status.get(id),invalidate,protectedAt,collides,isDisabled:()=>disabled};
}
