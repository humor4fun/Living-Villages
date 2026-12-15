export const LIGHT_PAVER="living_villages:light_paver";
export const LIGHT_TARGET=8;
const N="minecraft:",key=p=>`${p.x},${p.y},${p.z}`;
const STRUCTURE=new Set(["oak_log","stripped_oak_log","oak_planks","spruce_planks","cobblestone","stone_bricks","smooth_stone","grass_block","dirt","spruce_stairs","spruce_slab","oak_stairs","oak_slab","stone_brick_stairs","stone_brick_slab"].map(t=>N+t));
const FURNITURE=new Set(["crafting_table","bookshelf","barrel","smoker","blast_furnace","smithing_table","loom","fletching_table","cartography_table","noteblock","gold_block","iron_block"].map(t=>N+t));
const EMISSION=new Map([[LIGHT_PAVER,15],...["glowstone","sea_lantern","shroomlight","jack_o_lantern","lit_pumpkin","lit_redstone_lamp"].map(t=>[N+t,15]),...["lantern","torch","wall_torch","end_rod"].map(t=>[N+t,14])]);
export const emission=type=>EMISSION.get(type)??0;
const PLANTS=new Set(['poppy','dandelion','fern','deadbush','short_grass','tall_grass','red_mushroom','brown_mushroom'].map(t=>N+t));
export const softLightCell=type=>type===N+'air'||PLANTS.has(type);
const water=type=>[N+'water',N+'flowing_water'].includes(type);
export const transmitsLight=type=>softLightCell(type)||water(type)||emission(type)>0||[N+'web','living_villages:pillager_standard'].includes(type)||type===N+"glass"||type===N+"glass_pane"||type===N+"iron_bars"||type===N+"ladder"||type?.endsWith("_carpet")||type?.endsWith("_door")||type?.startsWith(N)&&type.endsWith('_fence');
// Skylight is deliberately absent. Opaque blocks stop propagation; unknown
// shapes are conservative. Two virtual top air layers include the highest roof.
export function lightField(plan){
 const {width,depth}=plan,height=plan.height+2,stride=height*depth,total=width*stride,levels=new Uint8Array(total),pass=new Uint8Array(total),damping=new Uint8Array(total),cells=new Map();damping.fill(1);
 const index=(x,y,z)=>x*stride+y*depth+z,inside=(x,y,z)=>x>=0&&x<width&&y>=0&&y<height&&z>=0&&z<depth;
 for(const b of plan.blocks){cells.set(key(b),b);const i=index(b.x,b.y,b.z);pass[i]=transmitsLight(b.type)&&!(plan.canonicalLighting&&b.type===N+'spruce_fence')?1:0;if(water(b.type))damping[i]=3;}
 for(let x=0;x<width;x++)for(let z=0;z<depth;z++)for(let y=plan.height;y<height;y++)pass[index(x,y,z)]=1;
 const neighbours=(i,fn)=>{const x=Math.floor(i/stride),y=Math.floor(i/depth)%height,z=i%depth;if(x)fn(i-stride);if(x+1<width)fn(i+stride);if(y)fn(i-depth);if(y+1<height)fn(i+depth);if(z)fn(i-1);if(z+1<depth)fn(i+1);};
 function flood(seeds){const queue=[];for(const [i,n] of seeds)if(n>levels[i]){levels[i]=n;queue.push(i);}for(let head=0;head<queue.length;head++){const i=queue[head];if(levels[i]<=1)continue;neighbours(i,j=>{const n=levels[i]-damping[j];if(pass[j]&&levels[j]<n){levels[j]=n;queue.push(j);}});}}
 flood(plan.blocks.filter(b=>emission(b.type)).map(b=>[index(b.x,b.y,b.z),emission(b.type)]));
 // Test an additional fixture against the same opaque barriers without
 // changing the field. Used to avoid placing a light in the wrong room.
 function reaches(source,target,type,minimum=LIGHT_TARGET){
  if(!inside(source.x,source.y,source.z)||!inside(target.x,target.y,target.z))return false;
  const start=index(source.x,source.y,source.z),goal=index(target.x,target.y,target.z),seen=new Map([[start,emission(type)]]),queue=[start];
  for(let h=0;h<queue.length;h++){const i=queue[h],level=seen.get(i);if(i===goal&&level>=minimum)return true;if(level<=minimum)continue;neighbours(i,j=>{const n=level-damping[j];if(pass[j]&&n>=minimum&&n>(seen.get(j)??0)){seen.set(j,n);queue.push(j);}});}
  return false;
 }
 return {at:p=>inside(p.x,p.y,p.z)?levels[index(p.x,p.y,p.z)]:0,add(p,type){const i=index(p.x,p.y,p.z);pass[i]=1;flood([[i,emission(type)]]);},reaches,cells,inside};
}
export function spawnSurfaces(plan){
 const cells=new Map(plan.blocks.map(b=>[key(b),b])),clear=(x,y,z)=>y>=plan.height||softLightCell(cells.get(`${x},${y},${z}`)?.type);
 return [...plan.blocks.filter(b=>{const type=b.canonicalType??b.type;return (STRUCTURE.has(type)||FURNITURE.has(type)||type===LIGHT_PAVER||type===N+'glass'||type===N+'spruce_fence'||type.endsWith('_wool'))&&clear(b.x,b.y+1,b.z)&&clear(b.x,b.y+2,b.z);}).map(b=>({x:b.x,y:b.y+1,z:b.z})),...plan.blocks.filter(b=>water(b.type)).map(b=>({x:b.x,y:b.y,z:b.z}))];
}
export function addBuildingLighting(plan){
 const blocks=plan.blocks.map(b=>({...b})),byKey=new Map(blocks.map((b,i)=>[key(b),i])),field=lightField({...plan,blocks,canonicalLighting:true}),targets=spawnSurfaces(plan),jump=new Set(),routes=new Set(plan._lightingRoutes??[]);
 for(const p of [...plan.workplaces,...plan.beds,...(plan.exits??[]),...(plan.viewpoints??[]),...(plan.rooms??[]).map(r=>r.point)])routes.add(key(p));
 const clearance=new Set();for(const id of routes){const [x,y,z]=id.split(',').map(Number);for(let dy=0;dy<=2;dy++)clearance.add(`${x},${y+dy},${z}`);}
 for(const s of plan.stairs??[])for(const p of s.steps)for(let dx=-1;dx<=1;dx++)for(let dz=-1;dz<=1;dz++)for(let dy=0;dy<=3;dy++)jump.add(`${p.x+dx},${p.y+dy},${p.z+dz}`);
 for(const id of jump)clearance.add(id);
 const get=p=>blocks[byKey.get(key(p))],set=(p,type,states={})=>{const i=byKey.get(key(p));if(i===undefined)return false;blocks[i]={...p,type,states};field.add(p,type);return true;};
 const source=b=>!!b&&(STRUCTURE.has(b.type)||b.type===N+'glass'||b.type.endsWith('_wool')&&[-1,1].some(dx=>get({...b,x:b.x+dx})?.type.endsWith('_wool'))&&[-1,1].some(dz=>get({...b,z:b.z+dz})?.type.endsWith('_wool')));
 let lanterns=0,pavers=0;
 for(const p of targets){if(field.at(p)>=LIGHT_TARGET)continue;
  const support=get({...p,y:p.y-1})?.type;
  if(get(p)?.type===N+'air'&&!clearance.has(key(p))&&(STRUCTURE.has(support)||support?.endsWith('_wool'))&&!support.endsWith('_stairs')&&!support.endsWith('_slab')){set(p,N+'lantern',{hanging:false});lanterns++;if(field.at(p)>=LIGHT_TARGET)continue;}
  const lamp={...p,y:p.y+2},above={...p,y:p.y+3};
  const stepNearby=[[1,0],[-1,0],[0,1],[0,-1]].some(([dx,dz])=>STRUCTURE.has(get({...p,x:p.x+dx,z:p.z+dz})?.type));
  const ceiling=get(above)?.type;
  if(get(lamp)?.type===N+"air"&&STRUCTURE.has(ceiling)&&!ceiling.endsWith('_stairs')&&!ceiling.endsWith('_slab')&&!clearance.has(key(lamp))&&!jump.has(key(lamp))&&!stepNearby){set(lamp,N+"lantern",{hanging:true});lanterns++;if(field.at(p)>=LIGHT_TARGET)continue;}
  // A flush light never narrows a path, changes a step, or blocks a chest lid.
  let found=false;
  for(let distance=0;distance<=6&&!found;distance++)for(const drop of [0,1,2,3,4,-1,-2,-3,-4])for(let dx=-distance;dx<=distance&&!found;dx++)for(let dz=-distance;dz<=distance&&!found;dz++){
   if(found)break;
   if(Math.abs(dx)+Math.abs(dz)>distance)continue;
   const q={x:p.x+dx,y:p.y-drop,z:p.z+dz};if(!source(get(q))||PLANTS.has(get({...q,y:q.y+1})?.type))continue;
   if(set(q,LIGHT_PAVER)){pavers++;found=field.at(p)>=LIGHT_TARGET;}
  }
  if(field.at(p)<LIGHT_TARGET)throw new Error(`No safe lighting fixture for ${plan.id}:${plan.variant} at ${key(p)}`);
 }
 const minimum=targets.length?Math.min(...targets.map(p=>field.at(p))):15;
 const {_lightingRoutes,...saved}=plan;
 return {...saved,blocks,lighting:{version:1,target:LIGHT_TARGET,minimum,surfaces:targets.length,lanterns,pavers}};
}
