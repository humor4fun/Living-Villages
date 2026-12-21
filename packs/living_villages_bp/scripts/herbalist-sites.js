import {blueprint} from './blueprints.js';
import {workplacesFor} from './jobs.js';

// Shared catalog facts only; used by Java without regenerating or refilling rooms.
export function herbalSiteFacts(b){
 if(!['doctor','greenhouse'].includes(b.id))return [];
 const plan=blueprint(b.id,b.variant,null,b.layoutSeed??0,b.decorVersion??0);
 return workplacesFor(b).filter(s=>s.role==='herbalist').flatMap(s=>{
  const room=plan.rooms?.find(r=>(b.id==='greenhouse'||r.name==='herb_room')&&s.station.y===r.y&&s.station.x>r.x0&&s.station.x<r.x1&&s.station.z>r.z0&&s.station.z<r.z1);
  if(!room)return [];
  const shell=plan.blocks.filter(p=>p.x>=room.x0&&p.x<=room.x1&&p.z>=room.z0&&p.z<=room.z1&&p.y>=room.y-1&&p.y<=room.y+3&&(p.y===room.y-1||p.y===room.y+3||p.x===room.x0||p.x===room.x1||p.z===room.z0||p.z===room.z1)&&p.type!=='minecraft:air').map(({x,y,z})=>({x,y,z}));
  return [{slot:s.slot,shell}];
 });
}
