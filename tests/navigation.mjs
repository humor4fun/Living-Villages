export function navigate(plan) {
  const cells=new Map(plan.blocks.map(b=>[`${b.x},${b.y},${b.z}`,b]));
  const get=(x,y,z)=>cells.get(`${x},${y},${z}`);
  const free=(x,y,z)=>y>=plan.height || ["minecraft:air","minecraft:ladder","minecraft:wooden_door","minecraft:fence_gate","living_villages:pillager_standard"].includes(get(x,y,z)?.type) || get(x,y,z)?.type.endsWith("_carpet") || get(x,y,z)?.type.endsWith("_door") || get(x,y,z)?.type.endsWith("_fence_gate") || get(x,y,z)?.type.endsWith("_pressure_plate");
  const viable=(x,y,z)=>x>=0 && x<plan.width && z>=0 && z<plan.depth && y>=1 && y<plan.height && free(x,y,z) && free(x,y+1,z) && (get(x,y,z)?.type==="minecraft:ladder" || ![undefined,"minecraft:air","minecraft:ladder","minecraft:water","living_villages:pillager_standard"].includes(get(x,y-1,z)?.type));
  const visited=new Set(),queue=[plan.entry ? [plan.entry.x,plan.entry.y,plan.entry.z] : [Math.floor(plan.width/2),1,0]];
  for(let i=0;i<queue.length;i++) {
    const [x,y,z]=queue[i],key=`${x},${y},${z}`;if(visited.has(key) || !viable(x,y,z))continue;visited.add(key);
    for(const [dx,dz] of [[1,0],[-1,0],[0,1],[0,-1]])for(const dy of [0,1,-1]) {
      if(dy===1 && !free(x,y+2,z))continue;
      const next=[x+dx,y+dy,z+dz];if(viable(...next) && !visited.has(next.join(",")))queue.push(next);
    }
    for(const dy of [-1,1])if((get(x,y,z)?.type==="minecraft:ladder" || get(x,y+dy,z)?.type==="minecraft:ladder") && viable(x,y+dy,z) && !visited.has(`${x},${y+dy},${z}`))queue.push([x,y+dy,z]);
  }
  return {cells,get,visited};
}
