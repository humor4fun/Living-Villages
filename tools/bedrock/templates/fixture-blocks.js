// Query every coordinate anew on each pass. Do not retain earlier-pass block
// handles across a yield or allow any caller mutation before the complete set.
export async function waitForBlocks(dimension,positions,wait) {
 if(!Array.isArray(positions)||positions.length<1||positions.length>64||positions.some(p=>!['x','y','z'].every(axis=>Number.isSafeInteger(p[axis]))))throw Error('invalid finite fixture coordinates');
 let missing=[];
 for(let attempt=1;attempt<=80;attempt++) {
  await wait();
  const ready=[];missing=[];
  for(const position of positions) {
   const block=dimension.getBlock(position);
   if(block)ready.push({position,block});
   else missing.push(`(${position.x},${position.y},${position.z})`);
  }
  if(!missing.length)return ready;
 }
 throw Error('private fixture blocks unavailable after 80 attempts: '+missing.join(', '));
}
