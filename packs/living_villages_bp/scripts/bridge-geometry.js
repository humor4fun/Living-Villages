import {DIRECTIONS,validPoint} from "./roads.js";
import {validatePalette} from "./palettes.js";
export const BRIDGE={maxLength:4096,maxRecords:512,surveyPerPass:24,pierSpacing:16,pierDepth:96,batch:32,tileTicks:160,maxOps:256};
export const bridgeId=(road,index)=>road+"_"+index.toString(36);
export const cellKey=p=>`${p.x},${p.y},${p.z}`;
export const validCell=p=>p && [p.x,p.y,p.z].every(Number.isInteger) && Math.abs(p.x)<=30000000 && Math.abs(p.z)<=30000000 && p.y>=-64 && p.y<320;
export function bridgePoint(b,n,lane=0){
 const [dx,dz]=DIRECTIONS[b.direction];let y=b.from.y;
 if(b.length!==null){const rise=Math.min(4,Math.floor((b.length-Math.abs(b.to.y-b.from.y))/2)),peak=Math.max(b.from.y,b.to.y)+rise;y=Math.min(peak,b.from.y+n,b.to.y+b.length-n);}
 return {x:b.from.x+dx*n-dz*lane,y,z:b.from.z+dz*n+dx*lane};
}
export const bridgePierSection=(b,n)=>n===0 || n===b.length || n%BRIDGE.pierSpacing===0;
// Ordered supports, deck and railings. No air-clearing operations are emitted.
export function bridgeSection(b,n){
 const ops=new Map(),point=bridgePoint(b,n),add=(p,type,states={})=>ops.set(cellKey(p),{at:p,after:[type,states]});
 if(bridgePierSection(b,n))for(const lane of [-2,2]){
  const p=bridgePoint(b,n,lane),base=b.piers[n]?.[lane<0 ? 0 : 1];
  if(Number.isInteger(base))for(let y=base+1;y<point.y-1;y++)add({...p,y},b.palette.stone);
 }
 for(let lane=-2;lane<=2;lane++)add({...bridgePoint(b,n,lane),y:point.y-1},b.palette.base);
 const fence="minecraft:"+b.palette.wood+"_fence",tower=n===0 || n===b.length || bridgePierSection(b,n) && b.piers[n]?.some(Number.isInteger),u=n/b.length,cap=Math.min(7,Math.max(2,Math.floor(b.length/4))),bottom=Math.min(3,cap),cable=bottom+Math.round((cap-bottom)*(1-4*u*(1-u)));
 for(const lane of [-2,2]){
  const p=bridgePoint(b,n,lane);add(p,b.palette.stone);add({...p,y:p.y+1},fence);
  if(tower){for(let dy=1;dy<=cap;dy++)add({...p,y:p.y+dy},b.faction==="pillager" && [5,6].includes(dy) ? "minecraft:"+(dy===5 ? "gray" : "black")+"_wool" : b.palette.stone);
   add({...p,y:p.y+cap+1},b.faction==="pillager" ? "living_villages:pillager_standard" : "minecraft:lantern");
  }else {
   const cableY=p.y+cable,nearby=[n-1,n+1].filter(i=>i>=0 && i<=b.length).map(i=>{const t=i/b.length;return bridgePoint(b,i).y+bottom+Math.round((cap-bottom)*(1-4*t*(1-t)));});
   // Join stepped fence stays at the lower neighbor's level so native fence
   // connections form a continuous cable instead of separated floating posts.
   for(let y=Math.min(cableY,...nearby);y<=cableY;y++)add({...p,y},fence);
   if(n%4===0)for(let dy=2;dy<cable;dy++)add({...p,y:p.y+dy},fence);
  }
 }
 return [...ops.values()].sort((a,b)=>a.at.y-b.at.y || a.at.x-b.at.x || a.at.z-b.at.z);
}
export function validateBridge(b){
 if(!b || b.version!==1 || typeof b.road!=="string" || !/^[a-z0-9_]{1,80}$/.test(b.road) || !Number.isInteger(b.pathStart) || b.pathStart<0 || b.pathStart>=8192 || b.id!==bridgeId(b.road,b.pathStart) || !["friendly","pillager"].includes(b.faction) || !validPoint(b.from) || !Number.isInteger(b.direction) || b.direction<0 || b.direction>3 || !Number.isInteger(b.cursor) || b.cursor<1 || b.cursor>BRIDGE.maxLength+1 || typeof b.gap!=="boolean" || !Number.isInteger(b.built) || b.built< -1 || !Number.isInteger(b.offset) || b.offset<0 || b.offset>BRIDGE.maxOps || typeof b.dirty!=="boolean" || !Number.isInteger(b.auditedThrough) || b.auditedThrough< -1 || !b.piers || typeof b.piers!=="object" || Array.isArray(b.piers))throw new Error("Invalid bridge record");
 validatePalette(b.palette);
 if(!b.palette.source || cellKey(b.palette.source.at)!==cellKey(b.from))throw new Error("Bridge source is outside its abutment");
 if(b.length===null){if(b.to!==null || b.built!==-1 || b.offset || b.pending || b.repair || Object.keys(b.piers).length)throw new Error("Invalid bridge survey state");}
 else {
  if(!Number.isInteger(b.length) || b.length<2 || b.length>BRIDGE.maxLength || b.pathStart+b.length>8192 || !validPoint(b.to) || Math.abs(b.to.y-b.from.y)>b.length || b.built>b.length || b.auditedThrough>b.built || b.to.y<b.from.y-2 || b.to.y>b.from.y+16 || cellKey(bridgePoint(b,b.length))!==cellKey(b.to))throw new Error("Invalid bridge span");
  const peak=bridgePoint(b,Math.min(b.length,Math.max(0,Math.floor((b.length+b.to.y-b.from.y)/2)))).y;
  if(peak+8>=320)throw new Error("Bridge exceeds the build height");
 }
 if(Object.keys(b.piers).length>Math.ceil(BRIDGE.maxLength/16)+2)throw new Error("Too many bridge piers");
 for(const [id,values] of Object.entries(b.piers)){
  const n=Number(id);if(b.length===null || String(n)!==id || !Number.isInteger(n) || n<0 || n>b.length || !bridgePierSection(b,n) || !Array.isArray(values) || values.length!==2 || values.some(y=>y!==null && (!Number.isInteger(y) || y< -64 || y>=bridgePoint(b,n).y-1 || bridgePoint(b,n).y-1-y>BRIDGE.pierDepth)))throw new Error("Invalid bridge pier");
 }
 if(b.repair && (!Number.isInteger(b.repair.section) || b.repair.section<0 || b.repair.section>b.built || !Number.isInteger(b.repair.offset) || b.repair.offset<0 || b.repair.offset>BRIDGE.maxOps || !b.dirty))throw new Error("Invalid bridge repair");
 if(b.pending){const t=b.pending;if(!Number.isInteger(t.section) || t.section<0 || t.section>b.length || typeof t.repair!=="boolean" || t.section!==(t.repair ? b.repair?.section : b.built+1) || !Number.isInteger(t.begin) || t.begin!==(t.repair ? b.repair?.offset : b.offset) || !Number.isInteger(t.end) || t.end<=t.begin || t.end-t.begin>BRIDGE.batch || !Array.isArray(t.writes) || !t.writes.length || t.writes.length>BRIDGE.batch)throw new Error("Invalid bridge journal");
  const ops=bridgeSection(b,t.section);if(t.total!==ops.length || t.end>ops.length)throw new Error("Invalid bridge journal extent");
  const expected=new Map(ops.slice(t.begin,t.end).map(o=>[cellKey(o.at),o.after])),seen=new Set();
  for(const w of t.writes){const k=cellKey(w.at);if(!validCell(w.at) || seen.has(k) || JSON.stringify(expected.get(k))!==JSON.stringify(w.after) || !Array.isArray(w.before) || w.before.length!==2 || typeof w.before[0]!=="string" || !w.before[1] || typeof w.before[1]!=="object" || Array.isArray(w.before[1]))throw new Error("Invalid bridge journal cell");seen.add(k);}
 }
 return b;
}
