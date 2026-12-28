// Block.isSolid is a prerelease API and is absent in the declared stable module.
// Keep real legacy boolean results; stable native callers verify collision tops.
export function hasStandingSupport(block){
  if(!block)return false;
  try{if(typeof block.isSolid==='boolean')return block.isSolid;}catch{/* Use the stable native collision API below. */}
  try{
    if(block.isAir||block.isLiquid)return false;
    const at=block.location,dimension=block.dimension;
    if(!at||![at.x,at.y,at.z].every(Number.isSafeInteger)||typeof dimension?.getBlockFromRay!=='function')return false;
    for(const [x,z]of [[.5,.5],[.21,.21],[.21,.79],[.79,.21],[.79,.79]]){
      // Integer range avoids the stable raycast's fractional-distance boundary.
      // A deeper/adjacent hit never substitutes for this exact support cell.
      const hit=dimension.getBlockFromRay({x:at.x+x,y:at.y+1.25,z:at.z+z},{x:0,y:-1,z:0},{maxDistance:2,includeLiquidBlocks:false,includePassableBlocks:false});
      const p=hit?.block?.location;
      const y=hit?.faceLocation?.y;
      // BDS stable 2.9 reports an integral Up-face hit with fractional Y=0;
      // the documented block-relative encoding reports Y=1. Keep both exact
      // top encodings; a partial-height hit is neither and remains rejected.
      if(!p||p.x!==at.x||p.y!==at.y||p.z!==at.z||hit.face!=='Up'||!Number.isFinite(y)||Math.min(Math.abs(y),Math.abs(y-1))>.001)return false;
    }
    return true;
  }catch{return false;}
}
