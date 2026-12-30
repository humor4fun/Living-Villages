import {ownedLanes,repairLevel,stripPoints,LIGHT_PAVING} from './road-materials.js';

// One in four visits is strictly rotating. Missing supplies or a permanent
// obstruction on the busiest route cannot consume every available shift.
export function repairOrder(routes,turn,busy=true){
 const rotated=routes[(busy?Math.floor(turn/4):turn)%routes.length];
 if(!busy||turn%4===3)return rotated;
 const demand=r=>(r.pending?1024:r.dirty?512:!r.ready?256:0)+Math.min(255,r.traffic??0);
 return routes.reduce((best,r)=>demand(r)>demand(best)?r:best,rotated);
}

export function repairStrip(r,points,read,protectedAt,edit){
 const index=r.audit%points.length,mask=ownedLanes(r,index);
 const blocks=[],inputs={};
 for(const [lane,foot] of stripPoints(points,index,r).entries()){
  if(!(mask&(1<<lane)))continue;
  const at={...foot,y:foot.y-1},head={...foot,y:foot.y+1},base={...foot,y:foot.y-2};
  const floor=read(at),support=read(base);
  if(!floor||!support?.isSolid||!read(foot)?.isAir||!read(head)?.isAir||
     floor.isWaterlogged||support.isWaterlogged||support.getComponent?.('minecraft:inventory')||
     floor.getComponent?.('minecraft:inventory')||[at,foot,head,base].some(protectedAt))
   throw Error('Inspect the loaded road strip: clear both air spaces and restore solid support');
  const ownLevel=Number(r.paving?.levels[index]??0);
  if(!floor.isAir){
   if(floor.typeId===LIGHT_PAVING||floor.typeId===(r.paving?.materials[ownLevel]??r.material))continue;
   // Overlapping paid strips can be at different finishes.
   if(r.paving?.materials.includes(floor.typeId)&&r.paving.materials.indexOf(floor.typeId)>ownLevel)continue;
   throw Error('Road inspection paused: restore changed paving; player edits are preserved');
  }
  const level=repairLevel(r,points,index),material=r.paving?.materials[level]??r.material;
  const supply=material==='minecraft:grass_path'?'minecraft:dirt':material;
  inputs[supply]=(inputs[supply]??0)+1;
  blocks.push(edit(at,material));
 }
 return {inputs,blocks};
}
