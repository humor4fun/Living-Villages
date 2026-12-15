import {STREET_DESIGNS,streetDecoration,streetSeed} from './streetscape.js';
import {lightingBounds} from './settlement-lighting.js';
import {designMetadata} from './design-metadata.js';
import {isBuildableGround,constructionOrder} from './blueprints.js';
import {paletteForFaction} from './pillager-style.js';

export const STREET={spacing:16,maxCandidates:64,triesPerJob:4,interval:200,maxWrites:96};
const key=p=>`${p.x},${p.y},${p.z}`;
const path=id=>id==='minecraft:grass_path'||id==='minecraft:dirt_path';
export function streetCandidates(v){
 const bounds=lightingBounds(v),result=[],seen=new Set();
 const add=(x,z,kind,nearPath=false)=>{x=Math.floor(x);z=Math.floor(z);const id=`${x},${z}`;if(seen.has(id)||result.length>=STREET.maxCandidates||x<bounds.x0+4||x>bounds.x1-4||z<bounds.z0+4||z>bounds.z1-4)return;seen.add(id);result.push({x,z,kind,nearPath});};
 for(const [i,[dx,dz]] of [[-12,-12],[12,-12],[-12,12],[12,12],[-18,0],[18,0],[0,-18],[0,18]].entries())add(v.center.x+dx,v.center.z+dz,i%2?'decor':'lamp');
 for(const b of v.completed){const m=designMetadata(b.id,b.variant,null,b.layoutSeed??0,b.decorVersion??0),x=b.origin.x+(m.entry?.x??Math.floor(m.width/2)),z=b.origin.z-4;add(x-6,z,'lamp');add(x+6,z,'decor');}
 // Fixed coordinates, not "find the next empty spot": reloading or a blocked
 // placement cannot keep adding more furnishings around the original one.
 const start=(min,center)=>center+8+Math.ceil((min+4-center-8)/STREET.spacing)*STREET.spacing;
 for(let x=start(bounds.x0,v.center.x);x<bounds.x1-4;x+=STREET.spacing)for(let z=start(bounds.z0,v.center.z);z<bounds.z1-4;z+=STREET.spacing)add(x,z,'lamp',true);
 return result;
}
export function createStreetscape({world,system,BlockPermutation,getVillages,sourcePalette,reserved=()=>false,canWork=()=>true,roadAt=()=>false,allowLamps=true}){
 const cursors=new Map();let busy=false,villageCursor=0;
 const dimension=()=>world.getDimension('overworld'),read=p=>{try{return dimension().getBlock(p);}catch{return undefined;}};
 const protectedAt=p=>reserved(p)||(getVillages()??[]).some(v=>{
  const q=v.project;if(!q?.site)return false;const m=designMetadata(q.id,q.variant,q.palette,q.layoutSeed??0,q.decorVersion??0),o=q.site;
  return p.x>=o.x-2&&p.x<o.x+m.width+2&&p.z>=o.z-4&&p.z<o.z+m.depth+2&&p.y>=o.y-1&&p.y<o.y+m.height+2;
 });
 function* place(v,c){
  if(!canWork()||v.pending)return false;
  let floor;try{floor=dimension().getTopmostBlock({x:c.x,z:c.z});}catch{return false;}
  if(!floor||!isBuildableGround(floor,v.groundTypes)||floor.getComponent?.('minecraft:inventory'))return false;
  const origin={x:c.x-3,y:floor.location.y,z:c.z-3};
  if(c.nearPath){let found=false;for(const [dx,dz] of [[-5,0],[5,0],[0,-5],[0,5],[-7,0],[7,0],[0,-7],[0,7]]){const at={x:c.x+dx,y:origin.y,z:c.z+dz},b=read(at);if(b&&(path(b.typeId)||roadAt(at)))found=true;}if(!found)return false;}
  const seed=streetSeed(`${v.id}:${c.x}:${c.z}:streets-v1`),styles=STREET_DESIGNS.filter(d=>d.group===c.kind),choice=styles[seed%styles.length];
  const palette=paletteForFaction(sourcePalette(origin,{width:7,depth:7,height:7,entry:{x:3,y:1,z:0}}).palette,v.faction),plan=streetDecoration(choice.id,palette,(seed>>>8)%4);
  // Require a flat, open 7x7 pocket. This leaves a generous clear margin
  // around the 5x5 furniture and keeps native paths and doorways untouched.
  const samples=[];let reads=0;
  for(let x=0;x<7;x++)for(let z=0;z<7;z++)for(let y=-1;y<8;y++){
   const at={x:origin.x+x,y:origin.y+y,z:origin.z+z},b=read(at);
   if(!b||protectedAt(at)||b.getComponent?.('minecraft:inventory'))return false;
   const support=isBuildableGround(b,v.groundTypes)||y===-1&&!floor.typeId.startsWith('minecraft:')&&b.isSolid;
   if(y<=0?!support:b.typeId!=='minecraft:air')return false;
   samples.push({at,before:b.permutation});if(++reads%96===0)yield;
  }
  const actors=dimension().getEntities?.({location:{x:c.x+.5,y:origin.y+2,z:c.z+.5},maxDistance:6})??[];
  if(actors.some(e=>e.isValid!==false))return false;
  if(!canWork()||v.pending)return false;
  // Recheck the entire pocket after yielding, then commit this small native
  // block batch without yielding. No inventories or paid resources move.
  for(const s of samples){const b=read(s.at);if(!b||protectedAt(s.at)||b.getComponent?.('minecraft:inventory')||!b.permutation.matches(s.before.type.id,s.before.getAllStates()))return false;}
  const edits=constructionOrder(plan.blocks).map(b=>({at:{x:origin.x+b.x,y:origin.y+b.y,z:origin.z+b.z},after:BlockPermutation.resolve(b.type,b.states)}));
  if(edits.length>STREET.maxWrites)throw Error('Street furnishing exceeds its write budget');
  const previous=new Map(samples.map(s=>[key(s.at),s.before])),written=[];
  try{for(const e of edits){const b=read(e.at);if(!b)throw Error('Street pocket unloaded');written.push(e);b.setPermutation(e.after);}}
  catch(error){for(const e of written.reverse()){const b=read(e.at);if(b?.permutation.matches(e.after.type.id,e.after.getAllStates()))b.setPermutation(previous.get(key(e.at)));}throw error;}
  return true;
 }
 function* work(v){
  const candidates=streetCandidates(v);if(!candidates.length)return;
  let n=(cursors.get(v.id)??0)%candidates.length;
  for(let tries=0;tries<Math.min(STREET.triesPerJob,candidates.length);tries++){
   const c=candidates[n];n=(n+1)%candidates.length;cursors.set(v.id,n);if(c.kind==='lamp'&&!allowLamps)continue;
   if(world.getAllPlayers().some(p=>p.dimension.id==='minecraft:overworld'&&Math.abs(p.location.x-c.x)<64&&Math.abs(p.location.z-c.z)<64)&& (yield* place(v,c)))return;
   yield;
  }
 }
 function tick(){
  if(busy||!canWork()||typeof dimension().getTopmostBlock!=='function')return;
  const villages=(getVillages()??[]).filter(v=>v.initialized&&!v.defeated&&!v.pending);if(!villages.length)return;
  const v=villages[villageCursor++%villages.length];busy=true;
  system.runJob((function*(){try{yield* work(v);}catch(e){console.warn('[Living Villages] Street furnishing deferred: '+e);}finally{busy=false;}})());
 }
 system.runInterval(tick,STREET.interval);return {tick,work,place};
}
