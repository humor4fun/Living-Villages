import {SUPPLY_GRAPH,SUPPLY_GROUPS,supplyGroup,supplyOrder} from '../../packs/living_villages_bp/scripts/supply-graph.js';
import {buildingIllustrations,sourceTheme} from './render-catalog.mjs';
import {authoredIllustrations} from './illustrations.mjs';
import {ROLE_CATALOG,SPECIAL_ROLES} from '../../packs/living_villages_bp/scripts/role-catalog.js';
import {showcaseModels} from './render-scenes.mjs';
import {themeFor,themePalette,RENDER_THEMES} from './render-themes.mjs';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {fileURLToPath} from 'node:url';
import {blueprint,CATALOG_VARIANTS} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {PROJECTS,projectFor,MAX_BUILDINGS,MAX_VILLAGES} from '../../packs/living_villages_bp/scripts/domain.js';
import {DESIGN_LABELS,HOUSE_STYLES,COMMUNITY_TYPES} from '../../packs/living_villages_bp/scripts/architecture-catalog.js';
import {MEGAS} from '../../packs/living_villages_bp/scripts/mega-catalog.js';
import {JOBS,SPECIALISTS,workplacesFor,POPULATION} from '../../packs/living_villages_bp/scripts/jobs.js';
import {PALETTES} from '../../packs/living_villages_bp/scripts/palettes.js';
import {paletteForFaction} from '../../packs/living_villages_bp/scripts/pillager-style.js';
import {ROOM_TYPES,ROOM_LAYOUTS,roomBlueprint} from '../../packs/living_villages_bp/scripts/room-catalog.js';
import {FUELS,LIMITS} from '../../packs/living_villages_bp/scripts/machinery.js';
import {CARAVAN,ROSTER} from '../../packs/living_villages_bp/scripts/caravans.js';
import {AUTONOMY} from '../../packs/living_villages_bp/scripts/autonomy.js';
import {CONTRIBUTION_RATE} from '../../packs/living_villages_bp/scripts/economy.js';
import {REINFORCEMENT_RATE} from '../../packs/living_villages_bp/scripts/reinforcement.js';
import {designMetadata} from '../../packs/living_villages_bp/scripts/design-metadata.js';
import {STREET_DESIGNS} from '../../packs/living_villages_bp/scripts/streetscape.js';
import {LIGHT_TARGET} from '../../packs/living_villages_bp/scripts/lighting.js';
export function facts(){const F=baseFacts();const compare=(kind)=>(a,b)=>SUPPLY_GROUPS.findIndex(g=>g.id===supplyGroup(kind,a.id))-SUPPLY_GROUPS.findIndex(g=>g.id===supplyGroup(kind,b.id))||supplyOrder(kind,a.id)-supplyOrder(kind,b.id)||a.name.localeCompare(b.name);for(const b of F.buildings)b.economicGroup=supplyGroup('building',b.id);F.buildings.sort(compare('building'));F.jobs.sort(compare('role'));return {...F,supplyGraph:SUPPLY_GRAPH,roleCatalog:ROLE_CATALOG,specialRoles:[...SPECIAL_ROLES].sort(compare('role'))};}
export const CRAFT_INGREDIENTS={iron_ingot:'iron_ingot',iron_nugget:'iron_nugget',stick:'stick',redstone:'redstone_dust',diamond_pickaxe:'diamond_pickaxe'};
export const ROOT=fileURLToPath(new URL('../..',import.meta.url));
export const sha=data=>crypto.createHash('sha256').update(data).digest('hex');
export function files(root){return fs.readdirSync(root,{withFileTypes:true}).flatMap(e=>e.isDirectory()?files(path.join(root,e.name)):[path.join(root,e.name)]).sort();}
export function packState(){return files(path.join(ROOT,'packs')).map(file=>({path:path.relative(ROOT,file),hash:sha(fs.readFileSync(file))}));}
function baseFacts(){const buildings=Object.entries(CATALOG_VARIANTS).map(([id,variants],index)=>{
 const def=PROJECTS.find(p=>p.id===id);const category=MEGAS[id]?'landmarks':HOUSE_STYLES[id]||['cottage','apartment','mini_mansion','mansion','hut'].includes(id)?'homes':['guard_station','lookout','wall','armory','castle','spire','bunker','survival_vault','moated_fortress'].includes(id)?'defences':COMMUNITY_TYPES[id]?'community':['market','trader','blacksmith','repair','fletcher','tailor','enchanter','pet_store','kennel','doctor'].includes(id)?'workplaces':'civic';
 return {id,name:def.name,category,exampleTheme:themeFor(id,index),mega:MEGAS[id]??null,variants:variants.map(variant=>{const p=projectFor(id,variant,null,0,3),m=designMetadata(id,variant,null,0,3);return {id:variant,name:p.designName??DESIGN_LABELS[variant]??variant,width:m.width,depth:m.depth,height:m.height,rooms:p.rooms,floors:p.floors,beds:p.beds,needs:p.needs,workplaces:p.workplaces,terrainMode:p.terrainMode,underground:m.underground??null,jobs:[...new Set(workplacesFor({id,variant,decorVersion:3,layoutSeed:0}).map(j=>j.role))]};}),jobs:[...new Set(variants.flatMap(variant=>workplacesFor({id,variant,decorVersion:3,layoutSeed:0}).map(j=>j.role)))]};});
 return {streetDesigns:STREET_DESIGNS,lightTarget:LIGHT_TARGET,renderThemes:RENDER_THEMES,version:JSON.parse(fs.readFileSync(path.join(ROOT,'package.json'))).version,buildings,jobs:Object.entries(JOBS).map(([id,j])=>({id,...j,specialist:Object.hasOwn(SPECIALISTS,id)})),rooms:Object.values(ROOM_TYPES),roomLayouts:ROOM_LAYOUTS.map(({id,name})=>({id,name})),palettes:PALETTES,fuels:FUELS,limits:LIMITS,caravans:CARAVAN,roster:ROSTER,autonomy:AUTONOMY,population:POPULATION,contributionRate:CONTRIBUTION_RATE,reinforcementRate:REINFORCEMENT_RATE,maxBuildings:MAX_BUILDINGS,maxVillages:MAX_VILLAGES};}
export function renderSourcePaths(){return ['tools/guidebook/illustrations.mjs',...authoredIllustrations.map(source=>source.source),'tools/guidebook/render-catalog.mjs','tools/guidebook/environment.mjs','tools/guidebook/setup.mjs','tools/guidebook/requirements.lock','tools/guidebook/package-lock.json','tools/guidebook/node-version','tools/guidebook/python-version','packs/living_villages_bp/scripts/streetscape.js','packs/living_villages_bp/scripts/infrastructure.js','packs/living_villages_bp/scripts/road-materials.js','tools/guidebook/illustrate.py','tools/guidebook/render_geometry.py','tools/guidebook/render_materials.py','tools/guidebook/render_raster.py','tools/guidebook/render_options.py','tools/guidebook/render-assets.lock.json','tools/guidebook/render-themes.mjs','tools/guidebook/render-scenes.mjs','tools/guidebook/supply-flow.mjs','tools/guidebook/render_scene.py',...['packs/living_villages_bp/blocks','packs/living_villages_rp/models','packs/living_villages_rp/entity','packs/living_villages_rp/render_controllers','packs/living_villages_rp/textures'].flatMap(p=>files(path.join(ROOT,p)).map(f=>path.relative(ROOT,f)))].sort();}
export function renderSourceBytes(){return Buffer.concat(renderSourcePaths().map(p=>Buffer.concat([Buffer.from(p+'\0'),fs.readFileSync(path.join(ROOT,p))])));}
export function buildingIllustrationModel(source){
 if(source.camera!==undefined && (!Array.isArray(source.camera)||source.camera.length!==3||!source.camera.every(Number.isFinite)||Math.hypot(source.camera[0],source.camera[2])===0))throw Error('Invalid illustration camera '+source.key);
 const theme=sourceTheme(source.theme),palette=paletteForFaction(themePalette(theme),source.faction);
 const p=blueprint(source.family,source.variant,palette,source.layoutSeed??0,source.decorVersion??3);
 let blocks=p.blocks;
 // Inclusive source-cell bounds retain original coordinates and native block states.
 if(source.cellCrop){const {min,max}=source.cellCrop;blocks=blocks.filter(b=>[b.x,b.y,b.z].every((n,i)=>n>=min[i]&&n<=max[i]));}
 if(source.cutaway==='buried')blocks=blocks.filter(b=>b.y<4&&b.x<21&&b.z>5&&b.z<12);
 if(source.cutaway==='estate')blocks=blocks.filter(b=>b.y<4);
 return {...source,width:p.width,depth:p.depth,height:source.cutaway==='buried'?4:p.height,blocks:blocks.filter(b=>b.type!=='minecraft:air').map(b=>[b.x,b.y,b.z,b.type,b.states??{}])};
}
export function* illustrationModels(data=facts()){
 const model=(key,p,cut=false)=>({key,width:p.width,depth:p.depth,height:p.height,blocks:p.blocks.filter(b=>b.type!=='minecraft:air' && (!cut || b.y<4)).map(b=>[b.x,b.y,b.z,b.type,b.states??{}])});
 for(const source of buildingIllustrations(data))yield buildingIllustrationModel(source);
 for(const room of data.rooms){const p=roomBlueprint(room.id,0);p.blocks=p.blocks.filter(b=>b.y<4 && !(b.z===0 && b.x!==6) && !(b.x===6 && b.z!==6));yield model('room--'+room.id,p);}
 for(let i=0;i<data.roomLayouts.length;i++){const p=roomBlueprint('bedroom',i);p.blocks=p.blocks.filter(b=>b.y<4 && !(b.z===0 && b.x!==6) && !(b.x===6 && b.z!==6));yield model('layout--'+i,p);}
 yield* showcaseModels();
 for(const j of data.jobs)yield {key:'person--'+j.id,type:'entity',parameters:{kind:'resident',role:j.id}};
 const extras={citizen:{kind:'resident'},builder:{kind:'builder'},worker:{kind:'caravan_crew',role:'worker'},guard:{kind:'caravan_crew',role:'guard'},foreman:{kind:'pillager_builder'},settler:{kind:'pillager_resident'},charter_trader:{kind:'caravan_crew',role:'trader',raider:true},caravan_trader:{kind:'caravan_crew',role:'trader'},caravan_farmer:{kind:'caravan_crew',role:'farmer'},caravan_blacksmith:{kind:'caravan_crew',role:'blacksmith'}};
 for(const [name,parameters] of Object.entries(extras))yield {key:'person--'+name,type:'entity',parameters};
 for(const raider of [false,true])yield {key:raider?'llama--pillager':'llama',type:'entity',parameters:{kind:'caravan_llama',raider,cargo:3}};
 for(const [id,texture] of Object.entries(CRAFT_INGREDIENTS))yield {key:'ingredient--'+id,type:'item',source:'resource_pack/textures/items/'+texture+'.png'};
 for(const id of ['furnace','piston','glass','stone_bricks','glowstone','diamond_block'])yield model('ingredient--'+id,{width:1,height:1,depth:1,blocks:[{x:0,y:0,z:0,type:'minecraft:'+id}]});
 for(const face of ['up','down','north','south','west','east'])yield {...model('paver--'+face,{width:1,height:1,depth:1,blocks:[{x:0,y:0,z:0,type:'living_villages:light_paver',states:{'living_villages:light_face':face}}]}),camera:[face==='west'?-1:1,face==='down'?-.85:.85,face==='south'?1.35:-1.35]};
 yield {key:'block--upgrade_drill_bit',type:'item',source:'resource_pack/textures/items/diamond.png'};
 for(const name of ['quarry','quarry_frame','item_pipe','item_pump','oak_stump','gravestone','pillager_standard','construction_site','light_paver'])yield {key:'block--'+name,type:'custom-block',identifier:'living_villages:'+name};
}
if(process.argv.includes('--export')){
 const out=process.env.GUIDEBOOK_WORK_DIR??'/tmp/living-villages-guide';fs.mkdirSync(out,{recursive:true});const data=facts();fs.writeFileSync(path.join(out,'facts.json'),JSON.stringify(data));
 const fd=fs.openSync(path.join(out,'models.ndjson'),'w');for(const model of illustrationModels(data))fs.writeSync(fd,JSON.stringify(model)+'\n');fs.closeSync(fd);
 console.log(`Exported ${data.buildings.length} building families and ${data.rooms.length} room types.`);
}
