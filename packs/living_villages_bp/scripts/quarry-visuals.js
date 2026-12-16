import {QUARRY_CARGO} from "./quarry-cargo.js";
// Disposable, nonpersistent projections. They never carry items, trigger loot,
// alter terrain or decide whether an extraction can commit.
export function createQuarryVisuals({world}) {
 const owners=new Map();
 const point=(x,y,z)=>({x,y,z});
 function clear(id){for(const e of owners.get(id)??[])try{if(e.isValid)e.remove();}catch{}owners.delete(id);}
 function draw(id,m,target,lift) {
  const f=m.frame,parts=[],top=f.y+1.25;
  for(let x=f.minX;x<=f.maxX;x++)parts.push(["beam",point(x+.5,top,target.z+.5)]);
  for(let y=target.y+1;y<top;y++)parts.push(["arm",point(target.x+.5,y,target.z+.5)]);
  parts.push(["drill",point(target.x+.5,target.y+.5,target.z+.5)]);
  if(lift!==undefined) {
   // Rise along the arm, then cross to the real linked output before delivery.
   const rise=Math.min(1,lift*2),across=Math.max(0,lift*2-1);
   parts.push(["load",point(target.x+.5+(m.output.x-target.x)*across,target.y+.5+(top-target.y-.5)*rise+(m.output.y+.5-top)*across,target.z+.5+(m.output.z-target.z)*across)]);
  }
  const old=owners.get(id)??[],next=[];owners.set(id,next);
  try {
   for(let i=0;i<parts.length;i++) {
    const [kind,p]=parts[i],type="living_villages:quarry_"+kind;
    let e=old[i];if(e?.isValid&&e.typeId!==type){e.remove();e=undefined;}
    if(!e?.isValid)e=world.getDimension("overworld").spawnEntity(type,p);else e.teleport(p);
    if(kind==="load")e.setProperty("living_villages:material",Math.max(0,QUARRY_CARGO.findIndex(([type])=>type===m.pending?.block.typeId)));
    next.push(e);
   }
  }catch{/* A missing cosmetic asset cannot lose real supplies or stop recovery. */}
  for(const e of old.slice(next.length))try{if(e.isValid)e.remove();}catch{}
 }
 return {draw,clear};
}
