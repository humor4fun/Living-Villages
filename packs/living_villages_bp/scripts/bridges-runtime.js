import {DIRECTIONS,roadPoints,roadEnd,columnKey,stepCode} from "./roads.js";
import {BRIDGE,bridgeId,bridgePoint,bridgePierSection,bridgeSection,validateBridge,cellKey} from "./bridge-geometry.js";
import {isBuildableGround} from "./blueprints.js";
import {paletteForFaction} from "./pillager-style.js";
const PREFIX="living_villages:bridge_",water=b=>["minecraft:water","minecraft:flowing_water"].includes(b?.typeId),surface=b=>water(b) || ["minecraft:ice","minecraft:packed_ice","minecraft:blue_ice","minecraft:frosted_ice"].includes(b?.typeId),empty=b=>!!b && (b.isAir || water(b)),same=(b,p)=>b?.permutation.matches(p[0],p[1]);
export function createBridges({world,BlockPermutation,sourcePalette,reserved,canWork,read}){
 const records=new Map(),buckets=new Map(),statuses=new Map();let disabled=false;
 function index(b){if(b.length===null)return;const end=bridgePoint(b,b.length),minX=Math.floor((Math.min(b.from.x,end.x)-2)/64),maxX=Math.floor((Math.max(b.from.x,end.x)+2)/64),minZ=Math.floor((Math.min(b.from.z,end.z)-2)/64),maxZ=Math.floor((Math.max(b.from.z,end.z)+2)/64);for(let x=minX;x<=maxX;x++)for(let z=minZ;z<=maxZ;z++){const k=`${x},${z}`;if(!buckets.has(k))buckets.set(k,new Set());buckets.get(k).add(b.id);}}
 const put=b=>{validateBridge(b);const text=JSON.stringify(b);if(text.length>30000)throw new Error("Bridge record too large");world.setDynamicProperty(PREFIX+b.id,text);records.set(b.id,b);index(b);return b;};
 function init(){try{for(const id of world.getDynamicPropertyIds().filter(k=>k.startsWith(PREFIX))){const b=validateBridge(JSON.parse(world.getDynamicProperty(id)));if(id!==PREFIX+b.id || records.size>=BRIDGE.maxRecords)throw new Error("Invalid bridge key/count");records.set(b.id,b);index(b);}}catch(e){disabled=true;console.error("[Living Villages] Bridge data paused: "+e);}}
 const spans=road=>[...records.values()].filter(b=>b.road===road);
 function validateRoads(roads){for(const b of records.values()){const r=roads.get(b.road),points=r && [...roadPoints(r)];if(!r || !r.started || cellKey(points[b.pathStart] ?? {})!==cellKey(b.from) || b.faction!==r.faction)throw new Error("Bridge owner/abutment mismatch");if(r.activeBridge===b.id && r.path.length-b.pathStart>b.built && b.built>=0)throw new Error("Bridge path is ahead of construction");
   for(let n=0;n<=Math.min(b.built,r.path.length-b.pathStart);n++)if(cellKey(points[b.pathStart+n])!==cellKey(bridgePoint(b,n)))throw new Error("Bridge path geometry mismatch");
   if(b.built>=0 && r.activeBridge!==b.id && (b.built!==b.length || r.path.length<b.pathStart+b.length))throw new Error("Unreferenced constructed bridge");}for(const r of roads.values())if(r.activeBridge){const b=records.get(r.activeBridge);if(!b || b.road!==r.id || b.pathStart>r.path.length || b.length!==null && r.path.length>b.pathStart+b.length || b.built-r.path.length+b.pathStart>1)throw new Error("Missing or mismatched active bridge");}}
 function coordinates(b,p){const [dx,dz]=DIRECTIONS[b.direction],x=p.x-b.from.x,z=p.z-b.from.z,n=x*dx+z*dz,lane=-x*dz+z*dx;return {n,lane};}
 function at(road,i){return spans(road).find(b=>b.length!==null && i>=b.pathStart && i<=b.pathStart+Math.max(-1,b.built));}
 function contains(b,p){if(b.length===null)return false;const {n,lane}=coordinates(b,p);if(n<0 || n>b.length || Math.abs(lane)>2)return false;const feet=bridgePoint(b,n),base=Math.abs(lane)===2 ? b.piers[n]?.[lane<0 ? 0 : 1] : null,lo=Number.isInteger(base) ? base+1 : feet.y-1;return p.y>=lo && p.y<=feet.y+8;}
 const candidates=p=>[...(buckets.get(`${Math.floor(p.x/64)},${Math.floor(p.z/64)}`) ?? [])].map(id=>records.get(id));
 const protectedAt=p=>disabled || candidates(p).some(b=>contains(b,p));
 function collides(origin,plan){if(disabled)return true;for(let x=Math.floor(origin.x/64);x<=Math.floor((origin.x+plan.width-1)/64);x++)for(let z=Math.floor(origin.z/64);z<=Math.floor((origin.z+plan.depth-1)/64);z++)for(const id of buckets.get(`${x},${z}`) ?? []){const b=records.get(id),end=bridgePoint(b,b.length);if(origin.x>Math.max(b.from.x,end.x)+2 || origin.x+plan.width<=Math.min(b.from.x,end.x)-2 || origin.z>Math.max(b.from.z,end.z)+2 || origin.z+plan.depth<=Math.min(b.from.z,end.z)-2)continue;const low=Math.min(b.from.y,b.to.y)-BRIDGE.pierDepth-2,high=Math.max(b.from.y,b.to.y)+13;if(origin.y<=high && origin.y+plan.height>low)return true;}return false;}
 function invalidate(p){const ids=new Set();for(const b of candidates(p)){if(!contains(b,p))continue;ids.add(b.road);const next={...b,dirty:true,auditedThrough:-1};records.set(b.id,next);try{put(next);}catch(e){console.warn("[Living Villages] Bridge damage save awaits retry: "+e);}}return ids;}
 function isDeck(p,type){return candidates(p).some(b=>{const {n,lane}=coordinates(b,p);return n>=0 && n<=b.built && Math.abs(lane)<=1 && p.y===bridgePoint(b,n).y && type===b.palette.base;});}
 const dirty=road=>spans(road).some(b=>b.dirty || b.repair);
 const complete=road=>spans(road).every(b=>b.length===null || b.built===b.length && !b.dirty && !b.pending && !b.repair);
 function gapAhead(r,direction){const from=roadEnd(r),[dx,dz]=DIRECTIONS[direction];for(let n=1;n<=8;n++){
  const p={x:from.x+dx*n,y:from.y,z:from.z+dz*n},f=read({...p,y:p.y-1}),under=read({...p,y:p.y-2});if(!f || !under)return undefined;
  if(surface(f) || f.isAir && (under.isAir || water(under)))return true;
  if(!isBuildableGround(f) && f.typeId!==r.material && f.typeId!=="minecraft:grass_path" && !f.isAir)return false;
 }return false;}
 function tryStart(r){if(disabled || !r.started)return;const from=roadEnd(r),directions=DIRECTIONS.map(([dx,dz],direction)=>({direction,score:Math.abs(from.x+dx-r.goal.x)+Math.abs(from.z+dz-r.goal.z)})).sort((a,b)=>a.score-b.score || a.direction-b.direction);
  for(const {direction,score} of directions){if(score>=Math.abs(from.x-r.goal.x)+Math.abs(from.z-r.goal.z))continue;if(gapAhead(r,direction)!==true)continue;
   const id=bridgeId(r.id,r.path.length),old=records.get(id);if(old)return old;if(records.size>=BRIDGE.maxRecords)return;
   const context=sourcePalette(from),palette=paletteForFaction(context.palette,r.faction);return put({version:1,id,road:r.id,faction:r.faction,pathStart:r.path.length,from:{...from},direction,palette,length:null,to:null,cursor:1,gap:false,built:-1,offset:0,piers:{},pending:null,repair:null,dirty:false,auditedThrough:-1});
  }
 }
 function landing(b,n){const p=bridgePoint(b,n),floor=read({...p,y:p.y-1}),under=read({...p,y:p.y-2});if(!floor || !under)return {missing:true};const gap=surface(floor) || floor.isAir && (under.isAir || water(under));
  for(const dy of [0,-1,-2,...Array.from({length:16},(_,i)=>i+1)]){const feet={...p,y:b.from.y+dy},g=read({...feet,y:feet.y-1});if(!g)return {missing:true};if(!isBuildableGround(g))continue;const f=read(feet),h=read({...feet,y:feet.y+1});if(!f || !h)return {missing:true};if(f.isAir && h.isAir && !reserved(feet))return {point:feet,gap};}
  return {gap};
 }
 function* survey(b){let next={...b};for(let count=0;count<BRIDGE.surveyPerPass;count++){
  if(next.cursor>Math.min(BRIDGE.maxLength,8192-next.pathStart)){statuses.set(b.id,"Bridge survey reached its 4096-block/road length budget");put(next);return;}
  const result=landing(next,next.cursor);if(result.missing){statuses.set(b.id,"Bridge survey waits for loaded terrain");put(next);return;}
  const alreadyGap=next.gap;next.gap ||= result.gap;
  if((alreadyGap || result.point?.y>=next.from.y) && next.gap && result.point && next.cursor>=2 && Math.abs(result.point.y-next.from.y)<=next.cursor){next={...next,length:next.cursor,to:result.point,cursor:next.cursor+1};put(next);statuses.set(b.id,"Bridge banks located; building crossing");return;}
  next.cursor++;if(count%4===3)yield;
 }put(next);statuses.set(b.id,"Surveying a far bank for the bridge");}
 function* piers(b,n){if(!bridgePierSection(b,n) || Object.hasOwn(b.piers,n))return b;const bases=[];
  for(const lane of [-2,2]){const p=bridgePoint(b,n,lane);let base=null;for(let depth=0;depth<BRIDGE.pierDepth;depth++){const y=p.y-2-depth;if(y< -64)break;const cell=read({...p,y});if(!cell){statuses.set(b.id,"Bridge supports wait for loaded chunks");return;}
    if(!empty(cell)){if(isBuildableGround(cell) && !cell.getComponent?.("minecraft:inventory") && !reserved({...p,y}))base=y;break;}if(depth%16===15)yield;
   }bases.push(base);
  }return put({...b,piers:{...b.piers,[n]:bases}});
 }
 function clearance(b,n){const p=bridgePoint(b,n);for(const lane of [-1,0,1])for(const dy of [0,1,2]){const q={...bridgePoint(b,n,lane),y:p.y+dy},cell=read(q);if(!cell)return undefined;if(!cell.isAir || reserved(q))return false;}return true;}
 function allowed(b,n,op,cell,r){if(!cell || reserved(op.at) || cell.getComponent?.("minecraft:inventory") || cell.isWaterlogged)return false;if(same(cell,op.after))return true;if(empty(cell))return true;
  const p=bridgePoint(b,n),deck=op.at.y===p.y-1;if(deck && (n===0 || n===b.length))return isBuildableGround(cell) || cell.typeId==="minecraft:grass_path" || n===0 && cell.typeId===r.material;
  return false;
 }
 function finishBatch(b,t){let next={...b,pending:null};if(t.repair){next.repair=t.end===t.total ? null : {...b.repair,offset:t.end};}else if(t.end===t.total){next.built=t.section;next.offset=0;}else next.offset=t.end;return put(next);}
 function recover(b,r){const t=b.pending;if(!t)return b;if(!canWork())return;const space=clearance(b,t.section);if(!space){statuses.set(b.id,space===undefined ? "Bridge work waits for chunks" : "Bridge walkway blocked; clear the route");return;}
  for(const w of t.writes){const cell=read(w.at);if(!cell){statuses.set(b.id,"Bridge journal waits for loaded chunks");return;}if(!allowed(b,t.section,w,cell,r) || !same(cell,w.before) && !same(cell,w.after) && !(empty(cell) && ["minecraft:air","minecraft:water","minecraft:flowing_water"].includes(w.before[0]))){statuses.set(b.id,"Bridge journal waits for changed terrain");return;}}
  if(!canWork())return;
  for(const w of t.writes){const cell=read(w.at);if(!cell)return;if(!same(cell,w.after))cell.setPermutation(BlockPermutation.resolve(...w.after));}
  return finishBatch(b,t);
 }
 function* buildSection(b,r,repair=false){const n=repair ? b.repair.section : b.built+1;if(n>b.length)return b;b=yield* piers(b,n);if(!b)return;
  const space=clearance(b,n);if(!space){statuses.set(b.id,space===undefined ? "Bridge waits for loaded chunks" : "Bridge walkway blocked; clear the route");return;}
  const ops=bridgeSection(b,n),begin=repair ? b.repair.offset : b.offset,end=Math.min(ops.length,begin+BRIDGE.batch),writes=[];
  for(const op of ops.slice(begin,end)){const cell=read(op.at);if(!cell){statuses.set(b.id,"Bridge waits for loaded chunks");return;}if(!allowed(b,n,op,cell,r)){statuses.set(b.id,"Bridge preserves an obstruction; clear its corridor");return;}if(!same(cell,op.after))writes.push({...op,before:[cell.typeId,cell.permutation.getAllStates()]});}
  const t={section:n,repair,begin,end,total:ops.length,writes};if(!writes.length)return finishBatch(b,t);b=put({...b,pending:t});return recover(b,r);
 }
 function* advance(r){let b=records.get(r.activeBridge);if(!b || disabled)return;
  if(b.length===null){yield* survey(b);return;}
  const mapped=r.path.length-b.pathStart;
  if(b.pending)b=recover(b,r);
  else if(b.repair)b=yield* buildSection(b,r,true);
  else if(b.built<=mapped)b=yield* buildSection(b,r);
  if(!b)return;statuses.set(b.id,`Building bridge: ${Math.max(0,b.built)}/${b.length} blocks`);
  if(b.built>mapped){const point=bridgePoint(b,mapped+1);return {point,code:stepCode(roadEnd(r),point),done:mapped+1===b.length};}
 }
 function* audit(r,i,staffed=false){let b=at(r.id,i);if(!b)return "none";const n=i-b.pathStart;
  if(b.pending){recover(b,r);return "repair";}
  if(b.repair&&!staffed){yield* buildSection(b,r,true);return "repair";}
  if(b.repair&&staffed&&b.repair.section!==n)return "repair";
  const space=clearance(b,n);if(space===undefined)return "missing";if(!space){put({...b,dirty:true,auditedThrough:-1});statuses.set(b.id,"Bridge walkway blocked; clear the route");return "blocked";}
  let reads=0;for(const op of bridgeSection(b,n)){const cell=read(op.at);if(!cell)return "missing";if(!same(cell,op.after)){
    if(!allowed(b,n,op,cell,r)||staffed&&!cell.isAir){put({...b,dirty:true,auditedThrough:-1});statuses.set(b.id,"Bridge repair preserves a changed block");return "blocked";}
    put({...b,dirty:true,auditedThrough:-1,repair:{section:n,offset:0}});statuses.set(b.id,"Repairing bridge deck, railings or supports");return "repair";
   }if(++reads%32===0)yield;
  }
  if(staffed&&b.repair)b=put({...b,repair:null});
  if(b.dirty){const through=n===0 ? 0 : b.auditedThrough===n-1 ? n : -1;put({...b,auditedThrough:through,dirty:through!==b.built});}
  return "ok";
 }
 function estimate(b,i,fetch,blocked,edit){
  if(b.pending)throw Error('Bridge repair waits for its original journal');
  if(!b.repair)return {blocks:[],inputs:{}};
  const n=b.repair.section;
  if(i!==n+b.pathStart)throw Error('Inspect the damaged bridge section first');
  if(!clearance(b,n))throw Error('Clear and load the bridge walkway before repairs');
  const blocks=[],inputs={};let amount=0;
  for(const op of bridgeSection(b,n)){
   const cell=fetch(op.at);
   if(!cell)throw Error('Load the entire bridge section for inspection');
   if(same(cell,op.after))continue;
   if(!cell.isAir||cell.isWaterlogged||cell.getComponent?.('minecraft:inventory')||reserved(op.at)||blocked(op.at))
    throw Error('Restore the edited bridge cell first; player blocks are preserved');
   const [material,states]=op.after;
   inputs[material]=(inputs[material]??0)+1;
   if(edit)blocks.push(edit(op.at,material,states));
   if(++amount===3)break;
  }
  return {blocks,inputs};
 }
 return {estimate,init,validateRoads,tryStart,advance,audit,at,dirty,complete,isDeck,protectedAt,collides,invalidate,isDisabled:()=>disabled,get:id=>records.get(id),all:()=>[...records.values()],status:id=>statuses.get(id)};
}
