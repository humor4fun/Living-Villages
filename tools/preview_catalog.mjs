// Export actual construction cells for the optional schematic renderer.
import fs from 'node:fs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
const choices=[
 ['church','bell_church',0,'Bell-tower church'],['cathedral','cruciform',0,'Cruciform cathedral'],['castle','citadel',1,'Citadel — modular layout 1'],
 ['castle','citadel',917,'Citadel — modular layout 917'],['mini_mansion','garden_villa',0,'Garden villa — 12 rooms / 3 floors'],['mansion','grand_estate',0,'Grand estate — 56 rooms / 4 floors'],
 ['mansion','sky_estate',0,'Sky estate — 60 rooms / 10 floors'],['house_timber','low',0,'Timber-frame house'],['house_modern','cellar',0,'Modern house — 6 floors including cellar'],
 ['house_hillside','cellar',0,'Hillside home — green roof / basement'],['restaurant','roof_terrace',0,'Restaurant with accessible roof terrace'],['mansion','grand_estate',0,'Grand estate — ground-floor cutaway',true]
];
const data=choices.map(([id,variant,seed,title,cutaway])=>{
 const p=blueprint(id,variant,null,seed,1),ground=(p.entry?.y ?? 1)-1;
 return {title,width:p.width,depth:p.depth,height:p.height,cutaway:!!cutaway,blocks:p.blocks.filter(b=>b.type!=='minecraft:air' && (!cutaway || b.y<=ground+3)).map(b=>[b.x,b.y,b.z,b.type.replace('minecraft:','')])};
});
fs.writeFileSync(process.argv[2] ?? '/tmp/living-villages-preview.json',JSON.stringify(data));
