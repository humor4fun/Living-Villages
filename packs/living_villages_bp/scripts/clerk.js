import {farmerHoused} from './farmer-plan.js';
import {workplacesFor} from './jobs.js';
import {workerDistance} from './worker-catalog.js';
export {CLERK_COPY,CLERK_BATCH,copyPackage,recoverCopy,prepareCopy} from './clerk-copy.js';
export function clerkContext({v,r,actor,read}){
 if(r?.role!=='clerk'||!actor?.isValid||(actor.getComponent('minecraft:health')?.currentValue??1)<=0||!farmerHoused(v,r.id,read)||!r.work)throw Error('House a living Town Clerk and restore the assigned home bed');
 const b=v.completed.find(b=>b.id==='town_hall'&&`${b.id}:${b.variant}`===r.work.building);
 const s=b&&workplacesFor(b).find(s=>s.role==='clerk'&&String(s.slot)===String(r.work.slot));
 if(!s?.station)throw Error('Assign the Town Clerk to a completed town hall desk');
 const at={x:b.origin.x+s.station.x,y:b.origin.y+s.station.y,z:b.origin.z+s.station.z},stand={x:b.origin.x+s.x,y:b.origin.y+s.y,z:b.origin.z+s.z};
 if(read(at)?.typeId!=='minecraft:lectern')throw Error('Restore/load the Town Clerk lectern');
 if(!read(stand)?.isAir||!read({...stand,y:stand.y+1})?.isAir||!read({...stand,y:stand.y-1})?.isSolid)throw Error('Clear the Town Clerk desk standing space');
 if(actor.dimension?.id!=='minecraft:overworld'||workerDistance(actor.location,stand)>3)throw Error('Bring the Town Clerk within three blocks of the civic desk');
 return at;
}
