import {decorationSuffix} from "./building-safety.js";
import {pillagerStyle,PILLAGER_THEME} from "./pillager-style.js";
import {DESIGN_INDEX} from "./design-index.js";
import {blueprint,DEFAULT_VARIANT} from "./blueprints.js";
import {transformPalette} from "./palettes.js";
const cache=new Map(),castles=new Map();
export function designMetadata(id,variant,palette,layoutSeed=0,decorVersion=0) {
  variant ??= DEFAULT_VARIANT[id];
  const key=id+":"+variant+":"+(id==="castle" || decorVersion>=2 ? layoutSeed : 0)+":"+decorVersion+":"+JSON.stringify(palette ?? null);
  if(cache.has(key))return cache.get(key);
  let base=DESIGN_INDEX[id+":"+variant+decorationSuffix(decorVersion)+(pillagerStyle(palette) ? ":"+PILLAGER_THEME : "")];if(!base)throw new Error("Unknown design metadata");
  if((id==="castle" || decorVersion>=2) && layoutSeed!==0) {
    const seedKey=id+":"+variant+":"+layoutSeed+":"+decorVersion+":"+(pillagerStyle(palette) ? PILLAGER_THEME : "neutral");
    if(!castles.has(seedKey)) {
      const p=blueprint(id,variant,pillagerStyle(palette) ? {...palette,wall:"minecraft:oak_planks",roof:"minecraft:spruce_planks",base:"minecraft:cobblestone",stone:"minecraft:stone_bricks",wood:"oak",accent:"green",trim:"white",local:undefined,source:undefined,costs:undefined} : null,layoutSeed,decorVersion),counts=new Map();
      for(const b of p.blocks)if(b.type!=="minecraft:air"){const type=decorVersion>=3?(b.canonicalType??b.type):b.type;counts.set(type,(counts.get(type) ?? 0)+1);}
      if(castles.size>=128)castles.delete(castles.keys().next().value);
      castles.set(seedKey,{...base,height:p.height,cellCount:p.blocks.length,...(p.exteriorRevision?{exteriorRevision:p.exteriorRevision,architecturalDetails:p.architecturalDetails,lighting:p.lighting}:{}),entry:p.entry,floors:p.floors,basementFloors:p.basementFloors,terrainMode:p.terrainMode,beds:p.beds,workplaces:p.workplaces,arrivals:p.arrivals,containers:p.containers ?? [],roomDesigns:p.roomDesigns ?? [],suites:p.suites ?? [],roomCount:p.rooms?.length ?? 0,exits:p.exits ?? [],guardrailCount:p.guardrails?.length ?? 0,safetyGates:p.safetyGates ?? [],openShafts:p.openShafts ?? [],standards:p.standards ?? [],barredWindows:p.barredWindows ?? 0,cobwebs:p.cobwebs ?? 0,blocks:[...counts].map(([type,amount])=>({type,amount}))});
    }
    base=castles.get(seedKey);
  }
  if(cache.size>=256)cache.delete(cache.keys().next().value);
  const metadata=transformPalette(base,palette);cache.set(key,metadata);return metadata;
}
