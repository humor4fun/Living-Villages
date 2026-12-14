import fs from "node:fs";
import {bridgePoint,bridgeSection,bridgePierSection} from "../packs/living_villages_bp/scripts/bridge-geometry.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {paletteForFaction} from "../packs/living_villages_bp/scripts/pillager-style.js";
const models=[];
for(const [title,profile,faction,deep] of [["Ocean trade viaduct","plains","friendly",false],["Deep ravine suspension crossing","plains","friendly",true],["Pillager desert trade bridge","desert","pillager",false]]){
 const b={from:{x:0,y:64,z:0},to:{x:64,y:64,z:0},direction:1,length:64,piers:{},palette:paletteForFaction(PALETTES[profile],faction),faction};
 for(let n=0;n<=64;n++)if(bridgePierSection(b,n))b.piers[n]=deep && n!==0 && n!==64 ? [null,null] : [n===0 || n===64 ? 62 : 31,n===0 || n===64 ? 62 : 31];
 const blocks=new Map();for(let n=0;n<=64;n++)for(const op of bridgeSection(b,n))blocks.set(`${op.at.x},${op.at.y},${op.at.z}`,[op.at.x,op.at.y,op.at.z,op.after[0].replace("minecraft:","")]);
 // Contextual banks/water explain the gap; these context cells are not placed
 // by the bridge builder. The bridge itself is exported from actual operations.
 for(const n of [0,64])for(let z=-4;z<=4;z++)blocks.set(`${n},62,${z}`,[n,62,z,profile==="desert" ? "sandstone" : "grass_block"]);
 if(!deep)for(let n=1;n<64;n++)for(let z=-4;z<=4;z++)blocks.set(`${n},50,${z}`,[n,50,z,"water"]);
 models.push({title,width:65,depth:9,height:48,blocks:[...blocks.values()].map(([x,y,z,t])=>[x,y-31,z+4,t])});
}
fs.writeFileSync(process.argv[2] ?? "/tmp/living-bridges.json",JSON.stringify(models));
