import fs from "node:fs";
import {ADDITIONAL_ROOMS,ROOM_LAYOUTS,ROOM_TYPES,roomBlueprint} from "../packs/living_villages_bp/scripts/room-catalog.js";
const all=process.argv.includes("--all"),type=process.argv.find(a=>a.startsWith("--type="))?.split("=")[1] ?? "bedroom";
const choices=all ? ADDITIONAL_ROOMS.map(r=>[r.id,0]) : ROOM_LAYOUTS.map((_,i)=>[type,i]);
const models=choices.map(([id,i])=>{const p=roomBlueprint(id,i);return {title:ROOM_TYPES[id].name+" — "+ROOM_LAYOUTS[i].name,width:p.width,depth:p.depth,height:p.height,blocks:p.blocks.filter(b=>b.type!=="minecraft:air" && b.y<4 && (b.x!==6 || b.z===6) && (b.z!==0 || b.x===6)).map(b=>[b.x,b.y,b.z,b.type.replace("minecraft:","")])};});
fs.writeFileSync(process.argv.find(a=>a.endsWith(".json")) ?? "/tmp/living-rooms.json",JSON.stringify(models));
