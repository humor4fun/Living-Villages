import fs from 'node:fs';
import {outfit,png} from './worker-outfits.mjs';
import {paintInsignia,INSIGNIA} from './profession-insignia.mjs';
const root='packs/living_villages_rp/textures/entity/workers/';
for(const role of Object.keys(INSIGNIA).filter(r=>['builder','foreman'].includes(r)||r.startsWith('caravan_')&&r!=='caravan_guard')){
 const bytes=outfit(role==='foreman'?1:0,role==='foreman',role);
 write(root+role+'.png',bytes);
 if(role.startsWith('caravan_')){
  // Raider cloaks cover only the lower back: suppress the otherwise half-exposed robe glyph.
  write(root+'raider_'+role+'.png',outfit(0,false,role,false));
  const rgba=Buffer.alloc(64*64*4);for(let o=0;o<rgba.length;o+=4)rgba.set([75,78,80,255],o);
  paintInsignia((x,y,w,h,c)=>{for(let a=x;a<x+w;a++)for(let b=y;b<y+h;b++)rgba.set(c,(b*64+a)*4);},role,true);
  write(root+'cloak_'+role+'.png',png(rgba));
 }
}
function write(file,bytes){if(process.argv.includes('--check')){if(!fs.readFileSync(file).equals(bytes))throw Error('Stale insignia '+file);}else fs.writeFileSync(file,bytes);}
