// Private native acceptance fixture setup, never production terrain mutation.
// Corner availability does not prove that the whole fixture footprint is loaded.
export async function waitForLoadedBlocks(dimension,locations,tick,maxTicks=80){
  if(!locations.length||!Number.isInteger(maxTicks)||maxTicks<1)throw Error('Invalid native fixture loading bounds');
  let missing;
  for(let attempt=0;attempt<maxTicks;attempt++){
    await tick();
    missing=locations.find(p=>!dimension.getBlock(p));
    if(!missing)return;
  }
  throw Error(`Native fixture block did not load after ${maxTicks} ticks: ${missing.x},${missing.y},${missing.z}`);
}
