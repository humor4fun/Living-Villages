import {housingSlots} from './housing.js';
import {workplacesFor} from './jobs.js';
import {workerDistance} from './worker-catalog.js';

export {prepareBread} from './baker-custody.js';

export function bakerContext({v,r,actor,read,job,go,now,heat=false,reportOnly=false}){
 if(r?.role!=='baker'||!r.home||!r.work)throw Error('Assign a housed Baker to a bakery workplace');
 const home=housingSlots(v.completed).find(h=>h.building===r.home.building&&String(h.bed)===String(r.home.bed));
 const bed=home&&{x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};
 if(!bed||read(bed)?.typeId!=='minecraft:bed'||read({...bed,z:bed.z+1})?.typeId!=='minecraft:bed')throw Error('Restore/load the Baker home bed');
 const b=v.completed.find(b=>b.id==='bakery'&&`${b.id}:${b.variant}`===r.work.building);
 const station=b&&workplacesFor(b).find(s=>s.role==='baker'&&String(s.slot)===String(r.work.slot));
 if(!station)throw Error('Assign the Baker to a completed bakery workstation');
 const at={x:b.origin.x+station.station.x,y:b.origin.y+station.station.y,z:b.origin.z+station.station.z};
 if(read(at)?.typeId!==station.stationType)throw Error('Restore/load the assigned bakery workstation');
 const stand={x:b.origin.x+station.x,y:b.origin.y+station.y,z:b.origin.z+station.z};
 if(!read(stand)?.isAir||!read({...stand,y:stand.y+1})?.isAir||!read({...stand,y:stand.y-1})?.isSolid)throw Error('Clear the bakery workstation standing space');
 if(heat){
  let oven=false;scan:for(let x=-4;x<=4;x++)for(let y=-2;y<=2;y++)for(let z=-4;z<=4;z++)if(read({x:at.x+x,y:at.y+y,z:at.z+z})?.typeId==='minecraft:smoker'){oven=true;break scan;}
  if(!oven)throw Error('Restore/load a smoker within four blocks of the assigned bakery workstation');
 }
 // Readiness first checks ingredients and output in the adapter. Only then walk.
 if(workerDistance(actor.location,stand)>3){if(!reportOnly)go(job,actor,stand,now);throw Error(reportOnly?'Baker must reach the reserved bread workstation':'Baker walking to the reserved bread workstation');}
 return at;
}
