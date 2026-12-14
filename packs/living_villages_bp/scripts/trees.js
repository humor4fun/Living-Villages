// Engine-independent, bounded tree recognition and three-cycle chop accounting.
export const TREE_SPECIES=["oak","birch","spruce","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"];
export const TREE_LOGS=new Set(TREE_SPECIES.map(s=>`minecraft:${s}_log`));
export const ROOTS=new Set(["minecraft:mangrove_roots","minecraft:muddy_mangrove_roots"]);
export const SOIL=new Set(["minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol","minecraft:rooted_dirt","minecraft:mud","minecraft:moss_block","minecraft:mycelium"]);
export const LIMITS={logs:512,leaves:2048,attachments:256,reads:65536,height:48,radius:24};
export const key=p=>`${p.x},${p.y},${p.z}`;
const near=(p,dx,dy,dz)=>({x:p.x+dx,y:p.y+dy,z:p.z+dz});
const faces=[[1,0,0],[-1,0,0],[0,1,0],[0,-1,0],[0,0,1],[0,0,-1]];
const distance=(a,b)=>Math.abs(a.x-b.x)+Math.abs(a.y-b.y)+Math.abs(a.z-b.z);
const forbidden=new Set(["minecraft:planks","minecraft:oak_planks","minecraft:spruce_planks","minecraft:birch_planks","minecraft:jungle_planks","minecraft:acacia_planks","minecraft:dark_oak_planks","minecraft:mangrove_planks","minecraft:cherry_planks","minecraft:pale_oak_planks","minecraft:cobblestone","minecraft:stone_bricks","minecraft:glass","minecraft:wooden_door","minecraft:barrel","minecraft:chest","minecraft:bee_nest","minecraft:beehive","minecraft:creaking_heart"]);
export function* inspectTree(read,start,{protectedAt=()=>false,placedAt=()=>false}={}) {
  const cache=new Map();let reads=0,lastYield=0;
  const get=p=>{
    const k=key(p);
    if(!cache.has(k)) {
      if(++reads>LIMITS.reads)throw new Error("Tree survey limit");
      const block=read(p);if(!block)throw new Error("Tree crosses unloaded chunks");
      cache.set(k,{...block,location:{...p}});
    }
    return cache.get(k);
  };
  try {
    const first=get(start);if(!TREE_LOGS.has(first.typeId) || protectedAt(start) || placedAt(start))return null;
    const species=first.typeId.replace("minecraft:","").replace(/_log$/,"");
    const wood=b=>b.typeId===first.typeId || (species==="mangrove" && ROOTS.has(b.typeId));
    const foliage=new Set([`minecraft:${species}_leaves`]);
    if(species==="oak") {foliage.add("minecraft:azalea_leaves");foliage.add("minecraft:azalea_leaves_flowered");}
    const queue=[start],seen=new Set(),logs=[],roots=[];
    while(queue.length) {
      const at=queue.pop(),k=key(at);if(seen.has(k))continue;seen.add(k);
      const block=get(at);if(!wood(block))continue;
      if(protectedAt(at) || placedAt(at))return null;
      if(Math.abs(at.y-start.y)>LIMITS.height || Math.abs(at.x-start.x)>LIMITS.radius || Math.abs(at.z-start.z)>LIMITS.radius)return null;
      logs.push(block);if(logs.length>LIMITS.logs)return null;
      if(SOIL.has(get(near(at,0,-1,0)).typeId))roots.push(at);
      for(const [dx,dy,dz] of faces) {
        const type=get(near(at,dx,dy,dz)).typeId;
        if(forbidden.has(type) || /_(planks|door|fence|stairs|slab|trapdoor)$/.test(type) || type==="minecraft:ladder")return null;
      }
      for(let dx=-1;dx<=1;dx++)for(let dy=-1;dy<=1;dy++)for(let dz=-1;dz<=1;dz++)if(dx || dy || dz)queue.push(near(at,dx,dy,dz));
      if(reads-lastYield>=128) {lastYield=reads;yield;}
    }
    if(!roots.length)return null;
    const span=axis=>Math.max(...roots.map(p=>p[axis]))-Math.min(...roots.map(p=>p[axis]));
    // A 2x2 trunk is one large tree; independent grounded trunks aren't merged.
    const rootSpan=species==="mangrove" ? 8 : ["spruce","jungle","dark_oak","pale_oak"].includes(species) ? 1 : 0;
    if(span("x")>rootSpan || span("z")>rootSpan)return null;
    const own=new Set(logs.map(b=>key(b.location)));
    const bounds={};
    for(const axis of ["x","y","z"]) {
      bounds[axis]=[Math.min(...logs.map(b=>b.location[axis]))-12,Math.max(...logs.map(b=>b.location[axis]))+12];
    }
    bounds.y[0]=Math.max(-64,bounds.y[0]);bounds.y[1]=Math.min(319,bounds.y[1]);
    const volume=Object.values(bounds).reduce((n,[a,b])=>n*(b-a+1),1);if(volume>LIMITS.reads)return null;
    const leaves=[],attachments=[],foreign=[];
    for(let x=bounds.x[0];x<=bounds.x[1];x++)for(let y=bounds.y[0];y<=bounds.y[1];y++)for(let z=bounds.z[0];z<=bounds.z[1];z++) {
      const at={x,y,z},b=get(at);
      if(TREE_LOGS.has(b.typeId) && !own.has(key(at)))foreign.push(at);
      if(foliage.has(b.typeId) && b.states?.persistent_bit!==true && b.states?.persistent_bit!==1 && !protectedAt(at) && !placedAt(at))leaves.push(b);
      if(["minecraft:cocoa","minecraft:mangrove_propagule","minecraft:vine","minecraft:pale_hanging_moss"].includes(b.typeId))attachments.push(b);
      if(reads-lastYield>=128) {lastYield=reads;yield;}
    }
    const nearest=(at,list)=>list.reduce((n,p)=>Math.min(n,distance(at,p.location ?? p)),Infinity);
    const canopy=[];
    for(let i=0;i<leaves.length;i++) {
      const b=leaves[i],ownDistance=nearest(b.location,logs);
      if(ownDistance<=6 && ownDistance<nearest(b.location,foreign))canopy.push(b);
      if(i%32===0)yield;
    }
    if(canopy.length<4 || canopy.length>LIMITS.leaves)return null;
    const tree=new Set([...own,...canopy.map(b=>key(b.location))]);
    const extras=[];
    // Fruit/propagules must attach to this tree; vines/moss can continue down it.
    let changed=true;
    while(changed) {
      changed=false;
      for(let i=0;i<attachments.length;i++) {
        if(i%32===0)yield;
        const b=attachments[i];
        const at=b.location;if(tree.has(key(at)) || protectedAt(at) || placedAt(at))continue;
        if(nearest(at,logs)>9 || nearest(at,foreign)<=nearest(at,logs))continue;
        if(b.typeId==="minecraft:mangrove_propagule" && !b.states?.hanging)continue;
        if(faces.some(([dx,dy,dz])=>tree.has(key(near(at,dx,dy,dz))))) {
          tree.add(key(at));extras.push(b);changed=true;
          if(extras.length>LIMITS.attachments)return null;
        }
      }
    }
    return {species,logs,roots,leaves:canopy,attachments:extras,dropAt:{x:roots[0].x+0.5,y:Math.min(...roots.map(p=>p.y))+0.5,z:roots[0].z+0.5}};
  } catch {return null;}
}
export function chopAttempt(session,now) {
  // Cancelled native breaks can be retried rapidly by a client. Only credit
  // another complete native interval, never one hit per server callback.
  if(session.nativeTicks===undefined)session.nativeTicks=Math.max(1,now-session.started);
  if(session.lastHit!==undefined && now-session.lastHit<session.nativeTicks)return false;
  session.hits=(session.hits ?? 0)+1;session.lastHit=now;
  return session.hits>=3 && now-session.started>=session.nativeTicks*3;
}
export function encodeTreeJob(entries,dropAt) {
  const origin=Object.fromEntries(["x","y","z"].map(axis=>[axis,Math.min(...entries.map(b=>b.location[axis]))]));
  const groups=[],palette=[],indices=new Map();
  for(const b of entries) {
    const offset=["x","y","z"].map(axis=>b.location[axis]-origin[axis]);
    if(offset.some(n=>n<0 || n>=64))throw new Error("Tree journal bounds");
    const value=[b.typeId,b.states ?? {},!!b.waterlogged],signature=JSON.stringify(value);
    if(!indices.has(signature)) {indices.set(signature,palette.length);palette.push(value);groups.push([]);}
    groups[indices.get(signature)].push(offset[0]+offset[2]*64+offset[1]*4096);
  }
  return {schema:1,origin,dropAt,palette,groups,cursor:0};
}
export function decodeTreeJob(job) {
  if(job.schema!==1 || !job.origin || ![job.origin.x,job.origin.y,job.origin.z].every(Number.isInteger) || !job.dropAt || ![job.dropAt.x,job.dropAt.y,job.dropAt.z].every(Number.isFinite) || !Array.isArray(job.palette) || !Array.isArray(job.groups) || job.palette.length!==job.groups.length)throw new Error("Invalid tree journal");
  const entries=[],seen=new Set();
  job.groups.forEach((group,index)=>{
    const [typeId,states,waterlogged]=job.palette[index];
    const allowed=TREE_LOGS.has(typeId) || ROOTS.has(typeId) || TREE_SPECIES.some(s=>typeId===`minecraft:${s}_leaves`) || ["minecraft:azalea_leaves","minecraft:azalea_leaves_flowered","minecraft:cocoa","minecraft:mangrove_propagule","minecraft:vine","minecraft:pale_hanging_moss"].includes(typeId);
    if(!allowed || !states || typeof states!=="object" || Array.isArray(states) || typeof waterlogged!=="boolean" || !Array.isArray(group))throw new Error("Invalid tree palette");
    for(const code of group) {
      if(!Number.isInteger(code) || code<0 || code>=262144 || seen.has(code))throw new Error("Invalid tree position");
      seen.add(code);entries.push({typeId,states,waterlogged,location:{x:job.origin.x+code%64,z:job.origin.z+Math.floor(code/64)%64,y:job.origin.y+Math.floor(code/4096)}});
    }
  });
  if(entries.length>LIMITS.logs+LIMITS.leaves+LIMITS.attachments || !Number.isInteger(job.cursor) || job.cursor<0 || job.cursor>entries.length)throw new Error("Invalid tree checkpoint");
  return entries;
}
