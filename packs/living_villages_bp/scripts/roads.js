// Compact, engine-independent road geometry and bounded route search.
import {validatePaving} from './road-materials.js';
export const ROAD={maxSteps:8192,nodes:256,lookahead:8,tileTicks:40,maxBank:576000,maxRoutes:276,readBudget:4096,tilesPerPass:4};
export const DIRECTIONS=[[0,-1],[1,0],[0,1],[-1,0]],CODES="ABCDEFGHIJKL";
export const positionKey=p=>`${p.x},${p.y},${p.z}`;
export const columnKey=p=>`${p.x},${p.z}`;
export const validPoint=p=>p && [p.x,p.y,p.z].every(Number.isInteger) && Math.abs(p.x)<=30000000 && Math.abs(p.z)<=30000000 && p.y>=-62 && p.y<319;
export function stepCode(a,b){const i=DIRECTIONS.findIndex(([x,z])=>b.x-a.x===x && b.z-a.z===z),dy=b.y-a.y;if(i<0 || Math.abs(dy)>1 || !Number.isInteger(dy))throw new Error("Invalid road step");return CODES[i*3+dy+1];}
export function* roadPoints(r){if(!r.start)return;let p={...r.start};yield p;for(const c of r.path){const n=CODES.indexOf(c);if(n<0)throw new Error("Invalid road path");const [x,z]=DIRECTIONS[Math.floor(n/3)];p={x:p.x+x,y:p.y+n%3-1,z:p.z+z};yield p;}}
export const roadEnd=r=>[...roadPoints(r)].at(-1);
export const reached=(p,target)=>Math.abs(p.x-target.x)+Math.abs(p.z-target.z)<=12 && Math.abs(p.y-target.y)<=6;
export function roadId(a,b){const seed=[a,b].sort().join("\n");let x=2166136261,y=2246822519;for(const c of seed){x=Math.imul(x^c.charCodeAt(0),16777619);y=Math.imul(y^c.charCodeAt(0),3266489917);}return (x>>>0).toString(36)+"_"+(y>>>0).toString(36);}
export function validateRoad(r){
 if(r.crewVillage!==undefined && typeof r.crewVillage!=="string" || r.trail!==undefined && r.trail!==null && typeof r.trail!=="string")throw Error("Invalid road crew or survey reference");
 if(!r || r.version!==1 || typeof r.id!=="string" || r.id!==roadId(r.from,r.to) || typeof r.from!=="string" || typeof r.to!=="string" || r.from===r.to || !["friendly","pillager"].includes(r.faction) || !validPoint(r.origin) || !validPoint(r.goal) || typeof r.path!=="string" || r.path.length>ROAD.maxSteps || !/^[A-L]*$/.test(r.path) || typeof r.ready!=="boolean" || typeof r.started!=="boolean" || !Number.isSafeInteger(r.lastTick) || r.lastTick<0 || !Number.isInteger(r.bank) || r.bank<0 || r.bank>ROAD.maxBank || !Number.isInteger(r.audit) || r.audit<0 || r.audit>ROAD.maxSteps || typeof r.dirty!=="boolean")throw new Error("Invalid road record");
 if(r.activeBridge!==undefined && r.activeBridge!==null && (typeof r.activeBridge!=="string" || !/^[a-z0-9_]{1,100}$/.test(r.activeBridge)))throw new Error("Invalid active bridge reference");
 if(r.ready && r.activeBridge)throw new Error("Unfinished bridge cannot carry supplies");
 if(r.start!==null && !validPoint(r.start))throw new Error("Invalid road start");if(!r.start && (r.path || r.started || r.ready))throw new Error("Missing road start");
 for(const p of roadPoints(r))if(!validPoint(p))throw new Error("Road leaves world bounds");
 if(r.pending){const t=r.pending;if(!validPoint(t.point) || typeof t.code!=="string" || (t.code!=="" && t.code.length!==1) || !Array.isArray(t.writes) || !t.writes.length || t.writes.length>3 || typeof t.repair!=="boolean")throw new Error("Invalid road journal");for(const e of t.writes)if(!validPoint({...e.at,y:e.at.y+1}) || !Array.isArray(e.before) || e.before.length!==2 || typeof e.before[0]!=="string" || !e.before[1] || typeof e.before[1]!=="object" || Math.abs(e.at.x-t.point.x)+Math.abs(e.at.z-t.point.z)>1 || e.at.y!==t.point.y-1)throw new Error("Invalid road journal cell");}
 if(r.started && !r.start)throw new Error("Invalid started road");
 if(r.path && !r.started || r.ready && (!r.started || r.dirty || r.pending || !reached(roadEnd(r),r.goal)))throw new Error("Invalid road completion");
 if(r.start && (!r.palette || r.material!==r.palette.base))throw new Error("Missing road palette");
 if(r.pending){const t=r.pending;if(t.code && !CODES.includes(t.code))throw new Error("Invalid journal step");
  if(t.repair){if(t.code || ![...roadPoints(r)].some(p=>positionKey(p)===positionKey(t.point)))throw new Error("Invalid repair point");}
  else if(!r.started){if(t.code || positionKey(t.point)!==positionKey(r.start))throw new Error("Invalid initial road point");}
  else if(stepCode(roadEnd(r),t.point)!==t.code)throw new Error("Invalid journal position");
 }
 if(r.repairSerial!==undefined&&(!Number.isSafeInteger(r.repairSerial)||r.repairSerial<0))throw Error("Invalid repair receipt counter");
 validatePaving(r);
 if(r.pending?.material!==undefined&&(!r.paving?.materials.includes(r.pending.material)||!Number.isInteger(r.pending.level)||r.pending.material!==r.paving.materials[r.pending.level]))throw Error('Invalid road surface journal');
 return r;
}
export function* planRoadSegment(start,goal,inspect,used=new Set()) {
 const h=p=>Math.abs(p.x-goal.x)+Math.abs(p.z-goal.z)+Math.abs(p.y-goal.y)*.25;
 const open=[{p:start,g:0,h:h(start),parent:null}],seen=new Map([[positionKey(start),0]]);let best=null,missing=false;
 for(let count=0;open.length && count<ROAD.nodes;count++) {
  open.sort((a,b)=>(a.g+a.h)-(b.g+b.h) || a.h-b.h || positionKey(a.p).localeCompare(positionKey(b.p)));const n=open.shift();
  if(n.parent && (!best || n.h<best.h))best=n;
  if(n.parent && (reached(n.p,goal) || n.g>=ROAD.lookahead)){best=n;break;}
  for(const [dx,dz] of DIRECTIONS) {
   const x=n.p.x+dx,z=n.p.z+dz;if(used.has(`${x},${z}`))continue;
   let point;
   for(const dy of [0,1,-1]){const p={x,y:n.p.y+dy,z};const ok=inspect(p);if(ok===undefined)missing=true;if(ok){point=p;break;}}
   if(!point)continue;const key=positionKey(point),g=n.g+1;if((seen.get(key) ?? Infinity)<=g)continue;seen.set(key,g);open.push({p:point,g,h:h(point),parent:n});
  }
  if(count%8===7)yield;
 }
 if(!best)return {points:[],missing};const points=[];for(let n=best;n.parent;n=n.parent)points.push(n.p);return {points:points.reverse(),missing};
}
