import {DESIGN_INDEX} from "./design-index.js";
import {blueprint,DEFAULT_VARIANT} from "./blueprints.js";
import {transformPalette} from "./palettes.js";
const cache=new Map(),castles=new Map();
export function designMetadata(id,variant,palette,layoutSeed=0,decorVersion=0) {
  variant ??= DEFAULT_VARIANT[id];
  const key=id+":"+variant+":"+(id==="castle" ? layoutSeed : 0)+":"+decorVersion+":"+JSON.stringify(palette ?? null);
  if(cache.has(key))return cache.get(key);
  let base=DESIGN_INDEX[id+":"+variant+(decorVersion ? ":decorated" : "")];if(!base)throw new Error("Unknown design metadata");
  if(id==="castle" && layoutSeed!==0) {
    const seedKey=variant+":"+layoutSeed+":"+decorVersion;
    if(!castles.has(seedKey)) {
      const p=blueprint(id,variant,null,layoutSeed,decorVersion),counts=new Map();
      for(const b of p.blocks)if(b.type!=="minecraft:air")counts.set(b.type,(counts.get(b.type) ?? 0)+1);
      if(castles.size>=128)castles.delete(castles.keys().next().value);
      castles.set(seedKey,{...base,height:p.height,cellCount:p.blocks.length,entry:p.entry,floors:p.floors,basementFloors:p.basementFloors,terrainMode:p.terrainMode,beds:p.beds,workplaces:p.workplaces,arrivals:p.arrivals,containers:p.containers ?? [],roomCount:p.rooms.length,openShafts:p.openShafts ?? [],blocks:[...counts].map(([type,amount])=>({type,amount}))});
    }
    base=castles.get(seedKey);
  }
  if(cache.size>=256)cache.delete(cache.keys().next().value);
  const metadata=transformPalette(base,palette);cache.set(key,metadata);return metadata;
}
