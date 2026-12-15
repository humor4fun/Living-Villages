import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import zlib from 'node:zlib';
import {CATALOG_VARIANTS,blueprint,constructionOrder} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {PROJECTS,projectFor} from '../../packs/living_villages_bp/scripts/domain.js';
import {billOfMaterials,materialRecipe,MASONRY} from '../../packs/living_villages_bp/scripts/economy.js';
import {ROLE_CATALOG} from '../../packs/living_villages_bp/scripts/role-catalog.js';
import {JOBS,workplacesFor} from '../../packs/living_villages_bp/scripts/jobs.js';
import {PALETTES} from '../../packs/living_villages_bp/scripts/palettes.js';
import {javaBlock,javaItem} from './block-map.mjs';
import {roomLoot} from '../../packs/living_villages_bp/scripts/room-loot.js';
const root=path.resolve('java/src/generated/resources'),out=path.join(root,'data/living_villages/catalog');fs.mkdirSync(out,{recursive:true});
const index=[],types=new Set();
for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants){
 const p=blueprint(id,variant,PALETTES.plains,0,3),project=projectFor(id,variant,null,0,3),palette=[],lookup=new Map();
 const blocks=constructionOrder(p.blocks).map(b=>{const type=javaBlock(b.type,b.states??{});types.add(type);if(!lookup.has(type)){lookup.set(type,palette.length);palette.push(type);}return [b.x,b.y,b.z,lookup.get(type)];});
 const needs=Object.fromEntries(Object.entries(project.needs).map(([k,v])=>[k==='logs'?'minecraft:oak_log':k==='wool'?'minecraft:white_wool':k,v]));
 const entry={id,variant,name:project.name,design:project.designName??variant,width:p.width,depth:p.depth,height:p.height,entry:p.entry,beds:p.beds,workplaces:workplacesFor({id,variant,decorVersion:3,layoutSeed:0}),containers:(p.containers??[]).map(c=>({...c,supplies:Object.fromEntries(Object.entries(PALETTES).filter(([id])=>id!=='pale').map(([key,palette])=>[key,roomLoot({id,variant,palette,layoutSeed:0},c,'java:'+id+':'+variant).map(i=>({...i,typeId:javaItem(i.typeId)}))]))})),terrain:p.terrainMode??'flat',needs,palette,blocks};
 const bytes=Buffer.from(JSON.stringify(entry)),file=id+'--'+variant+'.json.gz';fs.writeFileSync(path.join(out,file),zlib.gzipSync(bytes,{level:9}));
 index.push({id,variant,name:project.name,design:entry.design,width:p.width,depth:p.depth,height:p.height,needs,special:project.special??false,unlock:project.megaRequirement??null,file,hash:crypto.createHash('sha256').update(bytes).digest('hex')});
}
const reverse={oak_door:'wooden_door',white_bed:'bed',note_block:'noteblock',cobweb:'web',lily_pad:'waterlily'},recipes={};for(const type of types){const id=type.split('[')[0],short=id.replace('minecraft:',''),recipe=materialRecipe(reverse[short]??id);if(recipe)recipes[id]=recipe;}
fs.writeFileSync(path.join(out,'index.json'),JSON.stringify({roleCatalog:ROLE_CATALOG,recipes,masonry:MASONRY,schema:1,sourceVersion:JSON.parse(fs.readFileSync('package.json')).version,edition:'java-1.21.1',layouts:index,professions:Object.entries(JOBS).map(([id,j])=>({id,name:j.name,offers:j.offers,stations:j.stations}))}));
fs.writeFileSync(path.join(out,'states.json'),JSON.stringify([...types].sort()));
await import('./assets.mjs');
console.log('Exported '+index.length+' exact construction layouts and '+types.size+' native Java block-state candidates.');
