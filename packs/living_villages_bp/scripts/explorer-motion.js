// Explorer waypoints describe feet above a full support block (or a lowered path).
// This is a physical predicate; navigation acceptance is never travel evidence.
export const SURVEY_STOP_DISTANCE=.1,SURVEY_ARRIVAL_RADIUS=.3;
export const surveyNavigationEvent=slot=>'living_villages:worker_survey_nav_'+slot;
const path=b=>['minecraft:grass_path','minecraft:dirt_path'].includes(b?.typeId);
export function explorerTraversal(read,p,protectedAt,id){
 const foot=read(p),head=read({...p,y:p.y+1}),below=read({...p,y:p.y-1});
 if(!foot||!head||!below)return 'unknown';
 if(protectedAt?.(p,id)||!['minecraft:air','minecraft:short_grass','minecraft:tall_grass','minecraft:fern'].includes(foot.typeId)||!head.isAir||!(below.isSolid||path(below))||below.isWaterlogged||below.getComponent?.('minecraft:inventory')||/lava|magma|cactus|campfire|powder_snow/.test(below.typeId))return 'blocked';return 'walkable';
}
export function explorerCenter(read,p){return {x:p.x+.5,y:p.y-(path(read({...p,y:p.y-1}))?1/16:0),z:p.z+.5};}
export function explorerFeet(actor,read){const p={x:Math.floor(actor.location.x),y:Math.floor(actor.location.y),z:Math.floor(actor.location.z)};if(path(read(p))&&Math.abs(actor.location.y-(p.y+15/16))<=.001)p.y++;return p;}
export function explorerOccupies(actor,p,read,protectedAt,id){
 if(!actor?.isValid||actor.isOnGround!==true||explorerTraversal(read,p,protectedAt,id)!=='walkable')return false;
 const actual=explorerFeet(actor,read),center=explorerCenter(read,p),at=actor.location;
 return actual.x===p.x&&actual.y===p.y&&actual.z===p.z&&Math.abs(at.y-center.y)<=.001;
}

export function explorerArrived(actor,p,read,protectedAt,id){const c=explorerCenter(read,p);return explorerOccupies(actor,p,read,protectedAt,id)&&Math.hypot(actor.location.x-c.x,actor.location.z-c.z)<=SURVEY_ARRIVAL_RADIUS;}
