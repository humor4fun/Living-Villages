import {LIGHT_PAVER,LIGHT_TARGET,lightField,softLightCell} from './lighting.js';
import {designMetadata} from './design-metadata.js';
export const LIGHTING={coreRadius:32,apron:6,tile:12,padding:7,maxCells:32000,readsPerYield:96,writesPerJob:8,tilesPerJob:4};
const natural=new Set(['grass_block','dirt','coarse_dirt','podzol','sand','red_sand','stone','cobblestone','stone_bricks','smooth_stone','sandstone','red_sandstone','cut_sandstone','cut_red_sandstone','smooth_sandstone','smooth_red_sandstone','mud','mud_bricks','moss_block','mycelium','terracotta','granite','andesite','diorite','deepslate','cobbled_deepslate','blackstone','deepslate_bricks','deepslate_tiles'].map(t=>'minecraft:'+t));
const key=p=>`${p.x},${p.y},${p.z}`;
const cachedBounds=new WeakMap();
export function lightingBounds(v){
 let x0=Math.floor(v.center.x)-LIGHTING.coreRadius,z0=Math.floor(v.center.z)-LIGHTING.coreRadius,x1=Math.floor(v.center.x)+LIGHTING.coreRadius,z1=Math.floor(v.center.z)+LIGHTING.coreRadius;
 for(const b of v.completed){let m=cachedBounds.get(b);if(!m){const p=designMetadata(b.id,b.variant,null,b.layoutSeed??0,b.decorVersion??0);m={width:p.width,depth:p.depth};cachedBounds.set(b,m);}x0=Math.min(x0,b.origin.x-LIGHTING.apron);z0=Math.min(z0,b.origin.z-LIGHTING.apron);x1=Math.max(x1,b.origin.x+m.width-1+LIGHTING.apron);z1=Math.max(z1,b.origin.z+m.depth-1+LIGHTING.apron);}
 return {x0,z0,x1,z1};
}
export function createSettlementLighting({world,system,BlockPermutation,getVillages,canWork=()=>true,reserved=()=>false,basicTorches=false}){
 const cursors=new Map(),bands=new Map();let busy=false,villageCursor=0;
 const dimension=()=>world.getDimension('overworld');
 const read=p=>{try{return dimension().getBlock(p);}catch{return undefined;}};
 const snapshot=b=>({type:b.typeId,states:b.permutation.getAllStates()});
 const ground=(b,v)=>!!b&&(natural.has(b.typeId)||v.groundTypes?.includes(b.typeId)||b.getTags?.().includes('living_villages:buildable_ground'))&&b.typeId!==LIGHT_PAVER;
 const eligible=(b,v)=>{if(!ground(b,v)||b.getComponent?.('minecraft:inventory'))return false;const under=read({...b.location,y:b.location.y-1});return !!under&&!under.getComponent?.('minecraft:inventory')&&(ground(under,v)||!b.typeId.startsWith('minecraft:')&&under.isSolid);};
 function* patch(v,tx,tz,bounds,budget){
  const pad=LIGHTING.padding,size=LIGHTING.tile+pad*2,x0=tx-pad,z0=tz-pad,columns=[],groups=new Set();let reads=0;
  for(let x=0;x<size;x++)for(let z=0;z<size;z++){
   let block;try{block=dimension().getTopmostBlock({x:x0+x,z:z0+z});}catch{return {retry:false,writes:0};}if(!block)return {retry:false,writes:0};
   // Read through foliage, never through a solid roof into somebody's home.
   for(let n=0;n<24&&block&&(block.typeId.endsWith('_leaves')||softLightCell(block.typeId)||block.typeId==='minecraft:snow_layer');n++)block=read({...block.location,y:block.location.y-1});
   if(!block)return {retry:false,writes:0};const foot={x:block.location.x,y:block.location.y+1,z:block.location.z},head=read({...foot,y:foot.y+1}),feet=read(foot);
   if(!feet||!head)return {retry:false,writes:0};
   const inner=x>=pad&&x<pad+LIGHTING.tile&&z>=pad&&z<pad+LIGHTING.tile&&foot.x>=bounds.x0&&foot.x<=bounds.x1&&foot.z>=bounds.z0&&foot.z<=bounds.z1;
   if(inner&&eligible(block,v)&&softLightCell(feet.typeId)&&softLightCell(head.typeId)&&!reserved(block.location)&&!reserved(foot)){columns.push({foot,below:{...block.location},expected:snapshot(block)});groups.add(Math.floor(foot.y/16));}
   if(++reads%LIGHTING.readsPerYield===0)yield;
  }
  if(!columns.length)return {retry:false,writes:0};
  const groupList=[...groups].sort((a,b)=>a-b),id=`${v.id}:${tx}:${tz}`,number=bands.get(id)??0,group=groupList[number%groupList.length];
  const range=dimension().heightRange??{min:-64,max:320},y0=Math.max(range.min,group*16-8),height=Math.min(range.max,group*16+24)-y0;
  if(size*size*height>LIGHTING.maxCells)return {retry:false,writes:0};
  const blocks=[];
  for(let x=0;x<size;x++)for(let y=0;y<height;y++)for(let z=0;z<size;z++){
   const b=read({x:x0+x,y:y0+y,z:z0+z});if(!b)return {retry:false,writes:0};blocks.push({x,y,z,type:b.typeId,states:b.permutation.getAllStates()});if(++reads%LIGHTING.readsPerYield===0)yield;
  }
  const field=lightField({width:size,depth:size,height,blocks});let writes=0,dark=false;
  for(const c of columns.filter(c=>Math.floor(c.foot.y/16)===group)){
   const p={x:c.foot.x-x0,y:c.foot.y-y0,z:c.foot.z-z0};if(field.at(p)>=LIGHT_TARGET)continue;
   if(writes>=budget){dark=true;continue;}
   if(!canWork())return {retry:true,writes};const b=read(c.below),feet=read(c.foot),head=read({...c.foot,y:c.foot.y+1});
   if(!b||!feet||!head||reserved(c.below)||reserved(c.foot)||!eligible(b,v)||!b.permutation.matches(c.expected.type,c.expected.states)||!softLightCell(feet.typeId)||!softLightCell(head.typeId))continue;
   // Only a clear surface gets an inset fixture. Crops and other non-air
   // blocks stay intact; nearby public fixtures can light those areas.
   if(feet.typeId!=='minecraft:air')continue;
   if(basicTorches){feet.setPermutation(BlockPermutation.resolve('minecraft:torch',{torch_facing_direction:'top'}));field.add(p,'minecraft:torch');}
   else{b.setPermutation(BlockPermutation.resolve(LIGHT_PAVER));field.add({...p,y:p.y-1},LIGHT_PAVER);}writes++;yield;
  }
  if(!dark){bands.set(id,(number+1)%groupList.length);if(bands.size>1024)bands.delete(bands.keys().next().value);}
  return {retry:dark||!dark&&number%groupList.length+1<groupList.length,writes};
 }
 function* work(v,players){
  const b=lightingBounds(v),cols=Math.ceil((b.x1-b.x0+1)/LIGHTING.tile),rows=Math.ceil((b.z1-b.z0+1)/LIGHTING.tile),count=cols*rows;let cursor=(cursors.get(v.id)??0)%count,writes=0,worked=0;
  for(let examined=0;examined<Math.min(count,64)&&worked<LIGHTING.tilesPerJob&&writes<LIGHTING.writesPerJob;examined++){
   const tx=b.x0+(cursor%cols)*LIGHTING.tile,tz=b.z0+Math.floor(cursor/cols)*LIGHTING.tile;
   if(players.some(p=>Math.abs(p.location.x-(tx+6))<80&&Math.abs(p.location.z-(tz+6))<80)){
    const result=yield* patch(v,tx,tz,b,LIGHTING.writesPerJob-writes);writes+=result.writes;worked++;if(result.retry){cursors.set(v.id,cursor);return;}
   }
   cursor=(cursor+1)%count;
  }
  cursors.set(v.id,cursor);
 }
 function tick(){
  if(busy||!canWork()||typeof dimension().getTopmostBlock!=='function')return;
  const players=world.getAllPlayers().filter(p=>p.dimension.id==='minecraft:overworld'),villages=(getVillages()??[]).filter(v=>v.initialized&&!v.defeated&&!v.pending&&players.some(p=>{const b=lightingBounds(v);return p.location.x>=b.x0-80&&p.location.x<=b.x1+80&&p.location.z>=b.z0-80&&p.location.z<=b.z1+80;}));
  if(!villages.length)return;const v=villages[villageCursor++%villages.length];busy=true;
  system.runJob((function*(){try{yield* work(v,players);}catch(error){console.warn('[Living Villages] Lighting audit will retry: '+error);}finally{busy=false;}})());
 }
 system.runInterval(tick,100);return {tick,work,patch,lightingBounds};
}
