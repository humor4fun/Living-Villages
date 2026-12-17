import {designMetadata} from "./design-metadata.js";
import {isBuildableGround} from "./blueprints.js";
import {plaqueText,plaqueNameLines} from "./building-info.js";

const signType=b=>`minecraft:${!b.palette?.wood || b.palette.wood==="oak" ? "" : b.palette.wood+"_"}standing_sign`;
const same=(a,b)=>a && b && a.x===b.x && a.y===b.y && a.z===b.z;
// Plaques sit outside saved footprints, so old layouts and construction journals
// remain byte-for-byte compatible. No support blocks or terrain are replaced.
export function createBuildingPlaques({dimension,BlockPermutation,SignSide,save}) {
  const block=p=>{try{return dimension().getBlock(p);}catch{return undefined;}};
  const supported=(p,v)=>{const below=block({...p,y:p.y-1});return below?.isSolid && isBuildableGround(below,v.groundTypes);};
  const owns=(sign,b)=>[b.name,plaqueNameLines(b.name).join(" ")].includes(sign?.getText()?.split("\n").slice(0,2).join(" "));
  function refresh(v,b,villages) {
    if(!b.name)return;
    const type=signType(b);
    if(!b.plaque) {
      const plan=designMetadata(b.id,b.variant,null,b.layoutSeed ?? 0,b.decorVersion ?? 0),o=b.origin;
      const entry={x:o.x+(plan.entry?.x ?? Math.floor(plan.width/2)),y:o.y+(plan.entry?.y ?? 1),z:o.z};
      const buildings=villages.flatMap(t=>[...t.completed,t.pending].filter(Boolean));
      const occupied=p=>buildings.some(other=>{
        if(same(p,other.plaque))return true;
        const m=designMetadata(other.id,other.variant,null,other.layoutSeed ?? 0,other.decorVersion ?? 0),a=other.origin;
        return p.x>=a.x && p.x<a.x+m.width && p.z>=a.z && p.z<a.z+m.depth && p.y>=a.y && p.y<a.y+m.height;
      });
      search: for(const dz of [-2,-3,-4])for(const dx of [-1,1,-2,2,0]) {
        const p={x:entry.x+dx,y:entry.y,z:entry.z+dz};
        if(!block(p)?.isAir || !supported(p,v) || occupied(p))continue;
        b.plaque=p;
        try {save();}catch(error){delete b.plaque;throw error;}
        break search;
      }
      if(!b.plaque)return;
    }
    const target=block(b.plaque);if(!target)return;
    let sign=target.getComponent("minecraft:sign");
    if(target.isAir) {
      if(!supported(b.plaque,v))return;
      target.setPermutation(BlockPermutation.resolve(type,{ground_sign_direction:8}));
      sign=target.getComponent("minecraft:sign");
      const text=plaqueText(b);
      try {if(!sign)throw new Error("Missing native sign component");sign.setText(text.front);sign.setText(text.back,SignSide.Back);sign.setWaxed(true);}
      catch(error){if(target.typeId===type && (!sign?.getText() || owns(sign,b)))target.setType("minecraft:air");throw error;}
    } else if(target.typeId===type && owns(sign,b)) {
      const text=plaqueText(b);
      if(sign.getText()!==text.front)sign.setText(text.front);
      if(sign.getText(SignSide.Back)!==text.back)sign.setText(text.back,SignSide.Back);
      if(!sign.isWaxed)sign.setWaxed(true);
    }
    // A foreign block/sign at the saved position is left alone. Removing the
    // obstruction lets the next loaded survey restore the plaque in that spot.
  }
  function refreshAll(villages,active=()=>true) {
    for(const v of villages)for(const b of v.completed) {
      if(!b.plaque && !active(v))continue;
      try{refresh(v,b,villages);}catch(error){console.warn("[Living Villages] Plaque will retry: "+error);}
    }
  }
  function find(villages,target) {
    if(target.dimension.id!=="minecraft:overworld" || !target.getComponent("minecraft:sign"))return;
    for(const v of villages)for(const b of v.completed)if(target.typeId===signType(b) && same(b.plaque,target.location) && owns(target.getComponent("minecraft:sign"),b))return {village:v,building:b};
  }
  return {refreshAll,find};
}
