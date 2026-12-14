import {directionalStates} from "./block-states.js";
// Applied only to newly commissioned builds. Historical variants remain intact.
export function decorateBlueprint(plan) {
  const blocks=plan.blocks.map(b=>({...b,states:directionalStates(b.type,b.states)})),indices=new Map(blocks.map((b,i)=>[`${b.x},${b.y},${b.z}`,i])),containers=[];
  const get=(x,y,z)=>blocks[indices.get(`${x},${y},${z}`)];
  const set=(x,y,z,type,states={})=>{const i=indices.get(`${x},${y},${z}`);if(i!==undefined)blocks[i]={x,y,z,type:"minecraft:"+type,states};};
  const air=(x,y,z)=>get(x,y,z)?.type==="minecraft:air";
  const support=(x,y,z)=>{const type=get(x,y-1,z)?.type;return type && !["minecraft:air","minecraft:water","minecraft:ladder"].includes(type);};
  const chest=(x,y,z,room)=>{
    if(!air(x,y,z) || !air(x,y+1,z) || !support(x,y,z))return false;
    // Separate single chests avoid accidental double-container pairings.
    if([[1,0],[-1,0],[0,1],[0,-1]].some(([dx,dz])=>get(x+dx,y,z+dz)?.type==="minecraft:chest"))return false;
    set(x,y,z,"chest",{"minecraft:cardinal_direction":"north"});containers.push({x,y,z,room,key:`${x}_${y}_${z}`});return true;
  };
  for(const room of plan.rooms ?? []) {
    const candidates=[[room.x1-1,room.z1-1],[room.x0+1,room.z1-1],[room.x1-1,room.z0+1],[room.x0+1,room.z0+1]];
    for(const [x,z] of candidates)if(chest(x,room.y,z,room.name))break;
    const color=["throne_room","great_room","treasury"].includes(room.name) ? "red" : ["ward","consulting_room","herb_room"].includes(room.name) ? "white" : "green";
    for(let x=room.x0+2;x<room.x1-1;x++)if(air(x,room.y,room.z0+2) && support(x,room.y,room.z0+2))set(x,room.y,room.z0+2,color+"_carpet");
  }
  // Open civic structures and old roomless designs get supply caches along
  // edges rather than on their entrances, beds, ladders or worker positions.
  const forbidden=new Set((plan.beds ?? []).flatMap(b=>[[b.x,b.y,b.z],[b.x,b.y,b.z+1],[b.x+1,b.y,b.z],[b.x-1,b.y,b.z]].map(p=>p.join(","))));
  for(const p of [...(plan.workplaces ?? []),...(plan.viewpoints ?? [])])forbidden.add(`${p.x},${p.y},${p.z}`);
  const y=plan.entry?.y ?? 1;
  if(!containers.length) {
    const candidates=[];
    for(let x=0;x<plan.width;x++)for(let z=0;z<plan.depth;z++)candidates.push({x,z,edge:Math.min(x,z,plan.width-1-x,plan.depth-1-z)});
    candidates.sort((a,b)=>a.edge-b.edge || a.x-b.x || a.z-b.z);
    for(const {x,z} of candidates) {
      if(containers.length>=2)break;
      if(Math.abs(x-(plan.entry?.x ?? Math.floor(plan.width/2)))<=1 || forbidden.has(`${x},${y},${z}`))continue;
      chest(x,y,z,plan.id);
    }
  }
  if(!containers.length)throw new Error("No safe supply-cache position for "+plan.id+":"+plan.variant);
  return {...plan,decorVersion:1,blocks,containers};
}
