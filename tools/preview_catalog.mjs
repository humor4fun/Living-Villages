import {paletteForFaction} from "../packs/living_villages_bp/scripts/pillager-style.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {MEGAS,MEGA_VARIANTS} from "../packs/living_villages_bp/scripts/mega-catalog.js";
// Export actual construction cells for the optional schematic renderer.
import fs from 'node:fs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {COMMUNITY_VARIANTS,DESIGN_LABELS} from '../packs/living_villages_bp/scripts/architecture-catalog.js';
const choices=process.argv.includes('--mega') ? Object.entries(MEGAS).map(([id,m])=>[id,MEGA_VARIANTS[id][0],0,m.name]) : process.argv.includes('--community') ? Object.entries(COMMUNITY_VARIANTS).flatMap(([id,variants])=>variants.map(v=>[id,v,0,DESIGN_LABELS[v]])) : process.argv.includes('--spiral') ? [
 ['windmill','tower_mill',0,'Tall windmill — open shaft'],['windmill','tower_mill',0,'Windmill — staircase section','shaft'],['observatory','star_tower',0,'Observatory — staircase section','shaft'],
 ['lookout','spiral_watch',0,'Spiral watchtower'],['lookout','spiral_watch',0,'Watchtower — staircase section','shaft'],['spire','sky_spiral',0,'Sky-stair spire — section','shaft'],
 ['castle','spiral_keep',17,'Spiral courtyard keep'],['castle','spiral_citadel',917,'Spiral citadel'],['castle','spiral_viking_hold',17,'Spiral great-hall hold'],
 ['castle','spiral_border_castle',17,'Spiral border castle'],['castle','spiral_palace_fort',17,'Spiral palace fortress'],['castle','spiral_citadel',917,'Castle towers — staircase section','shaft']
] : [
 ['church','bell_church',0,'Bell-tower church'],['cathedral','cruciform',0,'Cruciform cathedral'],['castle','spiral_citadel',1,'Spiral citadel — modular layout 1'],
 ['castle','spiral_citadel',917,'Spiral citadel — modular layout 917'],['mini_mansion','garden_villa',0,'Garden villa — 12 rooms / 3 floors'],['mansion','grand_estate',0,'Grand estate — 56 rooms / 4 floors'],
 ['mansion','sky_estate',0,'Sky estate — 60 rooms / 10 floors'],['house_timber','low',0,'Timber-frame house'],['house_modern','cellar',0,'Modern house — 6 floors including cellar'],
 ['house_hillside','cellar',0,'Hillside home — green roof / basement'],['restaurant','roof_terrace',0,'Restaurant with accessible roof terrace'],['mansion','grand_estate',0,'Grand estate — ground-floor cutaway',true]
];
const selectedPalette=process.argv.includes("--pillager") ? paletteForFaction(PALETTES[process.argv.includes("--desert") ? "desert" : "dark_forest"],"pillager") : null;
const data=choices.map(([id,variant,seed,title,cutaway])=>{
 const p=blueprint(id,variant,selectedPalette,seed,1),ground=(p.entry?.y ?? 1)-1;
 return {title:(selectedPalette ? "Pillager: " : "")+title,width:p.width,depth:p.depth,height:p.height,cutaway:!!cutaway,blocks:p.blocks.filter(b=>b.type!=='minecraft:air' && (!cutaway || (cutaway==='shaft' ? !(b.x>=Math.floor(p.width/2) && b.z<=Math.floor(p.depth/2)) : b.y<=ground+3))).map(b=>[b.x,b.y,b.z,b.type.replace('minecraft:','')])};
});
fs.writeFileSync(process.argv.slice(2).find(a=>!a.startsWith('--')) ?? '/tmp/living-villages-preview.json',JSON.stringify(data));
