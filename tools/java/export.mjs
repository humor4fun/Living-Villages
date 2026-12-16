import fs from 'node:fs';
import {routeFixtures} from './route-parity.mjs';
import {SERVICE_DEFINITIONS} from '../../packs/living_villages_bp/scripts/service-orders.js';
import path from 'node:path';
import zlib from 'node:zlib';
import {HISTORICAL_MEGA_VARIANTS} from '../../packs/living_villages_bp/scripts/mega-catalog.js';
import {exportLayout} from './layout.mjs';
import {CATALOG_VARIANTS} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {materialRecipe,MASONRY} from '../../packs/living_villages_bp/scripts/economy.js';
import {ROLE_CATALOG} from '../../packs/living_villages_bp/scripts/role-catalog.js';
import {controlFixtures} from './control-parity.mjs';
import {parityFixtures} from './parity.mjs';
import {generatorSource} from './generator.mjs';
import {JOBS} from '../../packs/living_villages_bp/scripts/jobs.js';
import {SUPPLY_GRAPH} from '../../packs/living_villages_bp/scripts/supply-graph.js';
const root=path.resolve('java/src/generated/resources'),out=path.join(root,'data/living_villages/catalog');fs.mkdirSync(out,{recursive:true});
fs.writeFileSync(path.join(out,'route-fixtures.json'),JSON.stringify(routeFixtures()));
fs.writeFileSync(path.join(out,'generator.js'),generatorSource());
fs.writeFileSync(path.join(out,'parity-fixtures.json'),JSON.stringify(parityFixtures()));
fs.writeFileSync(path.join(out,'control-fixtures.json'),JSON.stringify(controlFixtures()));
const index=[],historicalLayouts=[],types=new Set();
function writeLayout(id,variant,rows){
 const layout=exportLayout(id,variant);
 for(const type of layout.types)types.add(type);
 fs.writeFileSync(path.join(out,layout.file),zlib.gzipSync(layout.bytes,{level:9}));
 rows.push(layout.row);
}
for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants)writeLayout(id,variant,index);
for(const [id,variants] of Object.entries(HISTORICAL_MEGA_VARIANTS))for(const variant of variants)writeLayout(id,variant,historicalLayouts);

const reverse={oak_door:'wooden_door',white_bed:'bed',note_block:'noteblock',cobweb:'web',lily_pad:'waterlily'},recipes={};for(const type of types){const id=type.split('[')[0],short=id.replace('minecraft:',''),recipe=materialRecipe(reverse[short]??id);if(recipe)recipes[id]=recipe;}
fs.writeFileSync(path.join(out,'index.json'),JSON.stringify({supplyGraph:SUPPLY_GRAPH,roleCatalog:ROLE_CATALOG,services:SERVICE_DEFINITIONS,recipes,masonry:MASONRY,schema:1,sourceVersion:JSON.parse(fs.readFileSync('package.json')).version,edition:'java-1.21.1',layouts:index,historicalLayouts,professions:Object.entries(JOBS).map(([id,j])=>({id,name:j.name,offers:j.offers,stations:j.stations}))}));
fs.writeFileSync(path.join(out,'states.json'),JSON.stringify([...types].sort()));
await import('./assets.mjs');
console.log('Exported '+index.length+' exact construction layouts and '+types.size+' native Java block-state candidates.');
