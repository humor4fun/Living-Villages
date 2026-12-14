import {TREE_LOGS,key} from "./trees.js";
const section=p=>"living_villages:stumps_"+Math.floor(p.x/16)+"_"+Math.floor(p.y/16)+"_"+Math.floor(p.z/16);
const bit=p=>((p.y%16+16)%16)*256+((p.z%16+16)%16)*16+(p.x%16+16)%16;
export function stumpParts(plan) {
  let roots=plan.roots;
  if(plan.species==="mangrove") {
    const wood=plan.logs.filter(b=>TREE_LOGS.has(b.typeId));
    const x=wood.reduce((n,b)=>n+b.location.x,0)/wood.length,z=wood.reduce((n,b)=>n+b.location.z,0)/wood.length;
    const closest=[...roots].sort((a,b)=>(a.x-x)**2+(a.z-z)**2-((b.x-x)**2+(b.z-z)**2))[0];
    roots=closest ? [closest] : [];
  }
  return roots.map(location=>{
    const source=plan.logs.find(b=>key(b.location)===key(location));
    return {location:{...location},typeId:"minecraft:"+plan.species+"_log",states:{pillar_axis:"y"},source:{typeId:source.typeId,states:source.states}};
  });
}
export function validateStumps(stumps) {
  if(!Array.isArray(stumps) || stumps.length>4 || new Set(stumps.map(s=>key(s.location))).size!==stumps.length)throw new Error("Invalid tree stump journal");
  for(const s of stumps)if(!TREE_LOGS.has(s.typeId) || !s.location || ![s.location.x,s.location.y,s.location.z].every(Number.isInteger) || !s.source || typeof s.source.typeId!=="string" || !s.source.states || s.states?.pillar_axis!=="y")throw new Error("Invalid tree stump");
}
export function createStumpStore(world) {
  function read(at) {
    const data=JSON.parse(world.getDynamicProperty(section(at)) ?? "{}");
    if(!data || typeof data!=="object" || Array.isArray(data) || Object.entries(data).some(([type,value])=>!TREE_LOGS.has(type) || typeof value!=="string" || value.length>1024 || /[^0-9a-f]/.test(value)))throw new Error("Invalid stump record");
    return data;
  }
  function get(at) {
    const data=read(at),index=bit(at),mask=1 << index%4;
    return Object.keys(data).find(type=>(parseInt(data[type][Math.floor(index/4)] ?? "0",16)&mask)!==0);
  }
  function set(at,type) {
    if(type && !TREE_LOGS.has(type))throw new Error("Invalid stump wood");
    const data=read(at),index=bit(at),offset=Math.floor(index/4),mask=1 << index%4;
    for(const wood of new Set([...Object.keys(data),...(type ? [type] : [])])) {
      let value=data[wood] ?? "";if(offset>=value.length && wood!==type)continue;
      value=value.padEnd(offset+1,"0");const n=parseInt(value[offset],16);
      value=(value.slice(0,offset)+(wood===type ? n|mask : n&~mask).toString(16)+value.slice(offset+1)).replace(/0+$/,"");
      if(value)data[wood]=value;else delete data[wood];
    }
    world.setDynamicProperty(section(at),Object.keys(data).length ? JSON.stringify(data) : undefined);
  }
  return {get,set};
}
