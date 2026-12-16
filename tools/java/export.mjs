import {beginGenerated,writeGenerated,finishGenerated} from './generated-output.mjs';
import fs from 'node:fs';
import {caravanFixtures} from './caravan-parity.mjs';
import {routeFixtures} from './route-parity.mjs';
import {SERVICE_DEFINITIONS} from '../../packs/living_villages_bp/scripts/service-orders.js';
import zlib from 'node:zlib';
import {HISTORICAL_MEGA_VARIANTS} from '../../packs/living_villages_bp/scripts/mega-catalog.js';
import {exportLayout} from './layout.mjs';
import {CATALOG_VARIANTS} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {materialRecipe,MASONRY} from '../../packs/living_villages_bp/scripts/economy.js';
import {ROLE_CATALOG} from '../../packs/living_villages_bp/scripts/role-catalog.js';
import {controlFixtures} from './control-parity.mjs';
import {parityFixtures,factionParityFixtures} from './parity.mjs';
import {generatorSource} from './generator.mjs';
import {JOBS} from '../../packs/living_villages_bp/scripts/jobs.js';
import {SUPPLY_GRAPH} from '../../packs/living_villages_bp/scripts/supply-graph.js';
beginGenerated();
const write=(name,bytes)=>writeGenerated('data/living_villages/catalog/'+name,bytes);
write('route-fixtures.json',JSON.stringify(routeFixtures()));
write('generator.js',generatorSource());
write('parity-fixtures.json',JSON.stringify(parityFixtures()));
write('faction-fixtures.json',JSON.stringify(factionParityFixtures()));
write('control-fixtures.json',JSON.stringify(controlFixtures()));
const index=[],historicalLayouts=[],types=new Set();
function writeLayout(id,variant,rows){
 const layout=exportLayout(id,variant);
 for(const type of layout.types)types.add(type);
 write(layout.file,zlib.gzipSync(layout.bytes,{level:9}));
 rows.push(layout.row);
}
for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants)writeLayout(id,variant,index);
for(const [id,variants] of Object.entries(HISTORICAL_MEGA_VARIANTS))for(const variant of variants)writeLayout(id,variant,historicalLayouts);

const reverse={oak_door:'wooden_door',white_bed:'bed',note_block:'noteblock',cobweb:'web',lily_pad:'waterlily'},recipes={};for(const type of types){const id=type.split('[')[0],short=id.replace('minecraft:',''),recipe=materialRecipe(reverse[short]??id);if(recipe)recipes[id]=recipe;}
write('index.json',JSON.stringify({caravans:caravanFixtures(),supplyGraph:SUPPLY_GRAPH,roleCatalog:ROLE_CATALOG,services:SERVICE_DEFINITIONS,recipes,masonry:MASONRY,schema:1,sourceVersion:JSON.parse(fs.readFileSync('package.json')).version,edition:'java-1.21.1',layouts:index,historicalLayouts,professions:Object.entries(JOBS).map(([id,j])=>({id,name:j.name,offers:j.offers,stations:j.stations}))}));
write('states.json',JSON.stringify([...types].sort()));
await import('./assets.mjs');
finishGenerated();
console.log('Exported '+index.length+' exact construction layouts and '+types.size+' native Java block-state candidates.');
