import fs from 'node:fs';
import {INSIGNIA} from '../tools/profession-insignia.mjs';
// Actual outfit UV swatches, embedded from committed textures; no guide rendering here.
export function insigniaExample(role){
 const icon=INSIGNIA[role];if(!icon)throw Error('Missing guide insignia '+role);
 const bytes=fs.readFileSync(new URL('../packs/living_villages_rp/textures/entity/workers/'+role+'.png',import.meta.url)).toString('base64');
 const swatch=(x,y,label)=>`<span><svg viewBox="${x} ${y} 8 18" width="32" height="72" role="img" aria-label="${label}: ${icon.label}" style="image-rendering:pixelated;background:#68777d"><image href="data:image/png;base64,${bytes}" width="64" height="64"/></svg><small>${label}</small></span>`;
 return `<figure class="insignia-example" data-insignia="${role}">${swatch(6,44,'Front')}${swatch(20,44,'Back')}<figcaption>${icon.label} · outfit UV detail</figcaption></figure>`;
}
