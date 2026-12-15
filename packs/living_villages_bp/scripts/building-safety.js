// Version 2 is applied to new commissions only; versions 0/1 remain immutable.
import {directionalStates} from "./block-states.js";
export const SAFETY_VERSION=2;
export const decorationSuffix=v=>v===3 ? ":crafted" : v===2 ? ":guarded" : v===1 ? ":decorated" : "";
const dirs=[[1,0],[-1,0],[0,1],[0,-1]],key=(x,y,z)=>`${x},${y},${z}`;
const bare=t=>t?.replace("minecraft:","");
const fence=t=>t?.endsWith("_fence"),gate=t=>t==="minecraft:fence_gate" || t?.endsWith("_fence_gate");
const door=t=>t?.endsWith("_door");
const clear=t=>t==="minecraft:air" || t?.endsWith("_carpet") || t?.endsWith("_pressure_plate");
const free=t=>clear(t) || door(t) || gate(t) || t==="minecraft:ladder";
const solid=t=>!!t && /^(?:oak_log|oak_planks|spruce_planks|cobblestone|stone_bricks|grass_block|dirt|glass|.*_wool)$/.test(bare(t));
const cuttable=t=>solid(t) || t==="minecraft:iron_bars" || fence(t);
export const needsMultipleExits=p=>!!p.mega || (p.rooms?.length ?? 0)>=8 || (p.floors ?? 1)>=3 || p.width*p.depth>=400;
function geometry(plan){
 const blocks=plan.blocks.map(b=>({...b})),indices=new Map(blocks.map((b,i)=>[key(b.x,b.y,b.z),i]));
 const inside=(x,y,z)=>x>=0 && x<plan.width && z>=0 && z<plan.depth && y>=0 && y<plan.height;
 const get=(x,y,z)=>blocks[indices.get(key(x,y,z))];
 const set=(x,y,z,type,states={})=>{if(!inside(x,y,z))throw new Error("Safety detail outside footprint");const b={x,y,z,type:type.includes(":") ? type : "minecraft:"+type,states:directionalStates(type.includes(":") ? type : "minecraft:"+type,states)},k=key(x,y,z);let i=indices.get(k);if(i===undefined){i=blocks.length;indices.set(k,i);blocks.push(b);}else blocks[i]=b;};
 return {blocks,get,set,inside};
}
// Matches the layout's one-block walking/jumping routes, with doors/gates
// considered operable. This is a geometry check, not a native AI simulation.
export function safetyNavigation(plan,get){
 get ??= (()=>{const map=new Map(plan.blocks.map(b=>[key(b.x,b.y,b.z),b]));return (x,y,z)=>map.get(key(x,y,z));})();
 const open=(x,y,z)=>y>=plan.height || free(get(x,y,z)?.type);
 const viable=(x,y,z)=>x>=0 && x<plan.width && z>=0 && z<plan.depth && y>=1 && y<plan.height && open(x,y,z) && open(x,y+1,z) && (get(x,y,z)?.type==="minecraft:ladder" || solid(get(x,y-1,z)?.type));
 const e=plan.entry ?? {x:Math.floor(plan.width/2),y:1,z:0},queue=[e],parents=new Map(),visited=new Map();
 for(let i=0;i<queue.length;i++){const p=queue[i],k=key(p.x,p.y,p.z);if(visited.has(k) || !viable(p.x,p.y,p.z))continue;visited.set(k,p);
  for(const [dx,dz] of dirs)for(const dy of [0,1,-1]){if(dy===1 && !open(p.x,p.y+2,p.z))continue;const q={x:p.x+dx,y:p.y+dy,z:p.z+dz},id=key(q.x,q.y,q.z);if(viable(q.x,q.y,q.z) && !visited.has(id) && !parents.has(id)){parents.set(id,k);queue.push(q);}}
  for(const dy of [-1,1]){const q={...p,y:p.y+dy},id=key(q.x,q.y,q.z);if((get(p.x,p.y,p.z)?.type==="minecraft:ladder" || get(q.x,q.y,q.z)?.type==="minecraft:ladder") && viable(q.x,q.y,q.z) && !visited.has(id) && !parents.has(id)){parents.set(id,k);queue.push(q);}}
 }
 return {visited,parents};
}
export function addBuildingSafety(plan){
 const {blocks,get,set,inside}=geometry(plan),entry=plan.entry ?? {x:Math.floor(plan.width/2),y:1,z:0},exits=plan.authoredExits?.map(p=>({...p})) ?? [{...entry,side:"front",primary:true}],rails=[],gates=plan.authoredGates?.map(p=>({...p})) ?? [],exitPaths=plan.authoredExitPaths?.map(path=>path.map(p=>({...p}))) ?? [];
 const fixed=new Set(),reserve=(p,low=-1,high=2)=>{for(let y=p.y+low;y<=p.y+high;y++)fixed.add(key(p.x,y,p.z));};
 for(const p of [...plan.beds,...(plan.containers ?? []),...plan.workplaces.map(p=>p.station).filter(Boolean)]){reserve(p);if(get(p.x,p.y,p.z)?.type==="minecraft:bed")reserve({...p,z:p.z+1});}
 for(const l of plan.ladders ?? [])for(let y=l.fromY;y<=l.toY;y++){reserve({x:l.x,y,z:l.z});reserve({x:l.x+l.support.dx,y,z:l.z+l.support.dz});}
 for(const s of plan.stairs ?? [])for(const p of s.steps)reserve(p);
 for(const s of plan.openShafts ?? [])for(let x=s.x-1;x<=s.x+1;x++)for(let z=s.z-1;z<=s.z+1;z++)for(let y=s.fromY;y<=s.toY;y++)fixed.add(key(x,y,z));
 const makeGate=(p,dx,dz)=>{set(p.x,p.y,p.z,"fence_gate",{direction:dx ? 1 : 0,in_wall_bit:false,open_bit:false});gates.push({...p,axis:dx ? "x" : "z"});};
 const floor=(x,y,z)=>solid(get(x,y-1,z)?.type);
 function carve(path,side){
  const y=entry.y;let opening;
  for(let i=0;i<path.length;i++){const p=path[i],old=get(p.x,y,p.z)?.type;
   if(!floor(p.x,y,p.z))set(p.x,y-1,p.z,"cobblestone");
   if(fence(old)){makeGate(p,side==="east" || side==="west" ? 1 : 0,side==="front" || side==="rear" ? 1 : 0);set(p.x,y+1,p.z,"air");opening ??= p;}
   else if(!free(old) || !free(get(p.x,y+1,p.z)?.type)){set(p.x,y,p.z,"air");set(p.x,y+1,p.z,"air");opening ??= p;}
  }
  // Put a real two-block door in the first newly opened wall, leaving existing
  // gates, fixture positions and the entire supported escape path intact.
  if(opening && !gate(get(opening.x,y,opening.z)?.type))for(const upper of [false,true])set(opening.x,y+(upper ? 1 : 0),opening.z,"wooden_door",{direction:side==="east" || side==="west" ? 0 : 1,upper_block_bit:upper,open_bit:false,door_hinge_bit:false});
  exitPaths.push(path);exits.push({...path.at(-1),side,door:opening ?? null});
 }
 function route(start,side){
  const y=entry.y,goal=p=>side==="rear" ? p.z===plan.depth-1 : side==="front" ? p.z===0 && Math.abs(p.x-entry.x)>=4 : side==="east" ? p.x===plan.width-1 : p.x===0;
  const open=[{...start,cost:0,parent:null}],seen=new Map([[key(start.x,y,start.z),0]]);let end;
  while(open.length){open.sort((a,b)=>a.cost-b.cost || b.z-a.z || a.x-b.x);const p=open.shift(),k=key(p.x,y,p.z);if((seen.get(k) ?? Infinity)<p.cost)continue;if(goal(p)){end=p;break;}
   for(const [dx,dz] of dirs){const x=p.x+dx,z=p.z+dz;if(!inside(x,y+1,z))continue;
    if(side==="rear" && z<start.z-2 || side==="front" && z>start.z+2)continue;
    if(Math.abs(x-entry.x)<=1 && z<=Math.max(3,entry.z+1))continue;
    if([y,y+1].some(yy=>fixed.has(key(x,yy,z))))continue;
    const a=get(x,y,z)?.type,b=get(x,y+1,z)?.type;
    if(![a,b].every(t=>free(t) || cuttable(t)))continue;
    if(!floor(x,y,z) && (x!==0 && x!==plan.width-1 && z!==0 && z!==plan.depth-1 || !clear(get(x,y-1,z)?.type)))continue;
    // Enclosed-wall cuts cost more than a clear passage, but less than circling
    // the whole building via the original entrance.
    const cost=p.cost+1+(!free(a) || !free(b) ? 6 : 0),id=key(x,y,z);if(cost>=(seen.get(id) ?? Infinity))continue;seen.set(id,cost);open.push({x,y,z,cost,parent:p});
   }
  }
  if(!end)throw new Error(`No secondary exit for ${plan.id}:${plan.variant}`);const path=[];for(let p=end;p;p=p.parent)path.push({x:p.x,y,z:p.z});return path.reverse();
 }
 if(plan.id==="wall" && ["palisade","stone"].includes(plan.variant)){
  const p={x:Math.floor(plan.width/2),y:entry.y,z:2};makeGate(p,0,1);set(p.x,p.y+1,p.z,"air");
 }
 if(needsMultipleExits(plan) && exits.length<2){
  const groundRooms=(plan.rooms ?? []).filter(r=>r.y===entry.y),front=groundRooms.filter(r=>r.wing==="front");
  if(front.length && plan.terrainMode!=="hillside"){
   const z=front[0].z1+2,start={x:plan.width-4,y:entry.y,z};carve(route(start,"east"),"east");
  }else{
   const options=groundRooms.filter(r=>r.point.y===entry.y && free(get(r.point.x,r.point.y,r.point.z)?.type));
   const room=plan.terrainMode==="hillside" ? options.filter(r=>r.wing==="front").sort((a,b)=>Math.abs(b.point.x-entry.x)-Math.abs(a.point.x-entry.x))[0] : options.sort((a,b)=>b.point.z-a.point.z)[0];
   const start=room?.point ?? {...entry,z:Math.min(plan.depth-2,entry.z+4)};
   carve(route(start,plan.terrainMode==="hillside" ? "front" : "rear"),plan.terrainMode==="hillside" ? "front" : "rear");
  }
 }
 // Reserve the functional routes before adding rails. Existing fences crossed
 // by those routes become operable gates only on supported walking surfaces.
 let nav=safetyNavigation({...plan,blocks},get);const essential=new Set(),targets=[...(plan.rooms ?? []).map(r=>r.point),...(plan.viewpoints ?? []),...plan.workplaces,...exits];
 for(const s of plan.stairs ?? [])targets.push(...s.steps);
 for(const b of plan.beds)for(const [dx,dz] of dirs)if(nav.visited.has(key(b.x+dx,b.y,b.z+dz)))targets.push({x:b.x+dx,y:b.y,z:b.z+dz});
 for(const b of plan.containers ?? [])for(const [dx,dz] of dirs)if(nav.visited.has(key(b.x+dx,b.y,b.z+dz)))targets.push({x:b.x+dx,y:b.y,z:b.z+dz});
 for(const t of targets){let id=key(t.x,t.y,t.z);for(let n=0;id && n<blocks.length;n++){essential.add(id);id=nav.parents.get(id);}}
 for(const path of exitPaths)for(const p of path)essential.add(key(p.x,p.y,p.z));
 const circulation=new Set();for(const id of essential){const [x,y,z]=id.split(",").map(Number);for(let dy=0;dy<=2;dy++)circulation.add(key(x,y+dy,z));}
 const stairCells=new Set((plan.stairs ?? []).flatMap(s=>s.steps.map(p=>key(p.x,p.y,p.z))));
 function dropped(p,dx,dz){const x=p.x+dx,z=p.z+dz;
  if(!inside(x,p.y,z))return true;
  if(!free(get(x,p.y,z)?.type) || !free(get(x,p.y+1,z)?.type))return false;
  return !solid(get(x,p.y-1,z)?.type) && !solid(get(x,p.y-2,z)?.type) && get(x,p.y-1,z)?.type!=="minecraft:ladder";
 }
 const candidates=[...nav.visited.values()].filter(p=>p.y>=entry.y+2 && clear(get(p.x,p.y,p.z)?.type) && floor(p.x,p.y,p.z));
 for(const p of candidates){const hazards=dirs.filter(([dx,dz])=>dropped(p,dx,dz));if(!hazards.length)continue;
  if(circulation.has(key(p.x,p.y,p.z)) || fixed.has(key(p.x,p.y,p.z)) || stairCells.has(key(p.x,p.y,p.z))){
   for(const [dx,dz] of hazards){const q={x:p.x+dx,y:p.y,z:p.z+dz};
    if(!inside(q.x,q.y+1,q.z) || !clear(get(q.x,q.y,q.z)?.type) || !clear(get(q.x,q.y+1,q.z)?.type) || [q.y,q.y+1].some(y=>fixed.has(key(q.x,y,q.z))))continue;
    if(!clear(get(q.x,q.y-1,q.z)?.type))continue;
    const supported=!fixed.has(key(q.x,q.y-1,q.z)) && !circulation.has(key(q.x,q.y-1,q.z));
    if(supported)set(q.x,q.y-1,q.z,"oak_planks");set(q.x,q.y,q.z,"oak_fence");rails.push({...q,extended:true,supported});
   }
  }else {set(p.x,p.y,p.z,"oak_fence");rails.push({...p,extended:false});}
 }
 // Where an outboard rail would intrude into the next stair's headroom,
 // close the landing itself with an operable gate. Keep the actual treads and
 // jump clearance intact; closed native gates provide the same fall barrier.
 for(const p of candidates){if(!clear(get(p.x,p.y,p.z)?.type) || fixed.has(key(p.x,p.y,p.z)))continue;
  const hazards=dirs.filter(([dx,dz])=>dropped(p,dx,dz));if(!hazards.length)continue;
  if(essential.has(key(p.x,p.y,p.z))){const [dx,dz]=hazards[0];makeGate(p,dx,dz);gates.at(-1).kind="landing";}
  else {set(p.x,p.y,p.z,"oak_fence");rails.push({...p,extended:false});}
 }
 // Fence runs that cross a supported route need an access gate. Posts and
 // rails facing a drop are deliberately excluded from this gate placement.
 const handled=new Set();
 for(const b of blocks.slice())if(fence(b.type))for(const [dx,dz] of [[1,0],[0,1]]){
  if(fence(get(b.x-dx,b.y,b.z-dz)?.type) || gate(get(b.x-dx,b.y,b.z-dz)?.type))continue;
  const run=[];let hasGate=false;
  for(let n=0;n<Math.max(plan.width,plan.depth);n++){const p={x:b.x+dx*n,y:b.y,z:b.z+dz*n},t=get(p.x,p.y,p.z)?.type;if(!fence(t) && !gate(t))break;run.push(p);hasGate ||= gate(t);}
  if(run.length<3 || hasGate)continue;
  const nx=dz,nz=dx,candidates=run.filter(p=>!handled.has(key(p.x,p.y,p.z)) && !fixed.has(key(p.x,p.y,p.z)) && floor(p.x,p.y,p.z) && [-1,1].every(n=>{const x=p.x+nx*n,z=p.z+nz*n;return inside(x,p.y+1,z) && floor(x,p.y,z) && clear(get(x,p.y,z)?.type) && clear(get(x,p.y+1,z)?.type);}));
  candidates.sort((a,b)=>Math.abs(run.indexOf(a)-run.length/2)-Math.abs(run.indexOf(b)-run.length/2));
  if(candidates.length){const p=candidates[0];makeGate(p,nx,nz);handled.add(key(p.x,p.y,p.z));}
 }
 // A gate at each supported ladder landing lets climbers pass a railing rather
 // than leaving a permanently open hole in the edge of the platform.
 for(const l of plan.ladders ?? []){
  const y=l.toY+1;
  for(const [dx,dz] of dirs){const p={x:l.x+dx,y,z:l.z+dz};if(fence(get(p.x,y,p.z)?.type) && floor(p.x,y,p.z))makeGate(p,dx,dz);}
 }
 return {...plan,entry,decorVersion:SAFETY_VERSION,blocks,exits,guardrails:rails,safetyGates:gates,exitPaths};
}
