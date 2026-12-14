// Run-length encoded terrain keeps restart recovery well below dynamic-property
// string limits even though a complete building volume can exceed 1,000 cells.
export function snapshot(permutations) {
  const job=snapshotSteps(permutations);let step;do {step=job.next();}while(!step.done);return step.value;
}
export function* snapshotSteps(permutations) {
  let count=0;
  const palette=[],runs=[],indices=new Map();
  for(const permutation of permutations) {
    const entry=[permutation.type.id,permutation.getAllStates()];
    const key=JSON.stringify(entry);
    if(!indices.has(key)) {indices.set(key,palette.length);palette.push(entry);}
    const index=indices.get(key);
    if(runs.at(-1)?.[0]===index) runs.at(-1)[1]++;
    else runs.push([index,1]);
    if(++count%32===0)yield;
  }
  return {palette,runs};
}
export function expandSnapshot(terrain,size) {
  if(!terrain || !Array.isArray(terrain.palette) || !Array.isArray(terrain.runs) || terrain.palette.length>size || terrain.runs.length>size) throw new Error("Invalid terrain journal");
  for(const entry of terrain.palette) if(!Array.isArray(entry) || entry.length!==2 || typeof entry[0]!=="string" || !entry[1] || typeof entry[1]!=="object" || Array.isArray(entry[1])) throw new Error("Invalid terrain palette");
  const result=[];
  for(const run of terrain.runs) {
    if(!Array.isArray(run) || !Number.isInteger(run[0]) || run[0]<0 || run[0]>=terrain.palette.length || !Number.isInteger(run[1]) || run[1]<=0 || result.length+run[1]>size) throw new Error("Invalid terrain run");
    for(let i=0;i<run[1];i++) result.push(terrain.palette[run[0]]);
  }
  if(result.length!==size) throw new Error("Incomplete terrain journal");
  return result;
}
export function validPending(village,expectedId) {
  const p=village.pending;
  if(p===null) return true;
  if(!p || p.id!==expectedId || !p.origin || ![p.origin.x,p.origin.y,p.origin.z].every(Number.isInteger)) return false;
  if(p.phase==="walking") return !!p.marker && [p.marker.x,p.marker.y,p.marker.z].every(Number.isInteger) && Array.isArray(p.markerBefore) && p.markerBefore.length===2;
  if(!["building","initial"].includes(p.phase)) return false;
  if(p.phase==="building" && (!p.marker || ![p.marker.x,p.marker.y,p.marker.z].every(Number.isInteger) || !Array.isArray(p.markerBefore) || p.markerBefore.length!==2)) return false;
  return true;
}
