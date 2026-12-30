import {housingSlots} from './housing.js';
import {workplacesFor} from './jobs.js';
import {workerDistance} from './worker-catalog.js';

import {blueprint} from './blueprints.js';
import {millingSignature} from './miller-signature.js';

export function millerContext({v,r,actor,read,job,go,now,reportOnly=false}){
 if(r?.role!=='miller'||!r.home||!r.work)throw Error('Assign a housed Miller to a windmill workplace');
 const home=housingSlots(v.completed).find(h=>h.building===r.home.building&&String(h.bed)===String(r.home.bed));
 const bed=home&&{x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};
 if(!bed||read(bed)?.typeId!=='minecraft:bed'||read({...bed,z:bed.z+1})?.typeId!=='minecraft:bed')throw Error('Restore/load the Miller home bed');
 const b=v.completed.find(b=>b.id==='windmill'&&`${b.id}:${b.variant}`===r.work.building);
 const station=b&&workplacesFor(b).find(s=>s.role==='miller'&&String(s.slot)===String(r.work.slot));
 if(!station)throw Error('Assign the Miller to a completed windmill workstation');
 const at={x:b.origin.x+station.station.x,y:b.origin.y+station.station.y,z:b.origin.z+station.station.z};
 if(read(at)?.typeId!==station.stationType)throw Error('Restore/load the assigned windmill workstation');
 const stand={x:b.origin.x+station.x,y:b.origin.y+station.y,z:b.origin.z+station.z};
 if(!read(stand)?.isAir||!read({...stand,y:stand.y+1})?.isAir||!read({...stand,y:stand.y-1})?.isSolid)throw Error('Clear the windmill workstation standing space');
 // Readiness first checks ingredients and output in the adapter. Only then walk.
 if(workerDistance(actor.location,stand)>3){if(!reportOnly)go(job,actor,stand,now);throw Error(reportOnly?'Miller must reach the reserved milling workstation':'Miller walking to the reserved milling workstation');}
 const plan=blueprint(b.id,b.variant,b.palette,b.layoutSeed??0,b.decorVersion??0);
 const signature=millingSignature(plan.blocks);
 if(!signature.some(c=>c.type==='minecraft:grindstone'))throw Error('Registered windmill has no milling fixture');
 for(const c of signature){const p={x:b.origin.x+c.x,y:b.origin.y+c.y,z:b.origin.z+c.z};if(read(p)?.typeId!==c.type)throw Error('Restore/load the registered windmill structure, sails and grindstone');}
 return at;
}
