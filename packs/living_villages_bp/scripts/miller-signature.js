// Registered-layout signature: extremal structural blocks in eight directions
// on every occupied level, plus every grindstone. Ignores mutable furnishings.
export function millingSignature(blocks){
 const levels=new Map(),chosen=new Map(),key=c=>`${c.x},${c.y},${c.z}`;
 for(const c of blocks){if(c.type==='minecraft:grindstone')chosen.set(key(c),c);
  if(!/(_planks|_log|_wood|_stairs|_slab|_wool|stone|bricks|terracotta)$/.test(c.type))continue;
  if(!levels.has(c.y))levels.set(c.y,[]);levels.get(c.y).push(c);
 }
 for(const cells of levels.values())for(const [dx,dz]of [[1,0],[-1,0],[0,1],[0,-1],[1,1],[1,-1],[-1,1],[-1,-1]]){
  const c=cells.reduce((a,b)=>b.x*dx+b.z*dz>a.x*dx+a.z*dz?b:a);chosen.set(key(c),c);
 }
 return [...chosen.values()];
}
