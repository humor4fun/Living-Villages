import {herbalSiteFacts} from '../../packs/living_villages_bp/scripts/herbalist-sites.js';
import crypto from 'node:crypto';
import {blueprint,constructionOrder} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {projectFor} from '../../packs/living_villages_bp/scripts/domain.js';
import {workplacesFor} from '../../packs/living_villages_bp/scripts/jobs.js';
import {PALETTES} from '../../packs/living_villages_bp/scripts/palettes.js';
import {javaBlock,javaItem} from './block-map.mjs';
import {HISTORICAL_MEGA_VARIANTS} from '../../packs/living_villages_bp/scripts/mega-catalog.js';
import {roomLoot} from '../../packs/living_villages_bp/scripts/room-loot.js';

// Keep published payload fields and placement ordering stable for saved native jobs.
export function exportLayout(id,variant){
 const types=new Set(),historical=HISTORICAL_MEGA_VARIANTS[id]?.includes(variant);
 const p=blueprint(id,variant,PALETTES.plains,0,3),project=projectFor(id,variant,null,0,3),palette=[],lookup=new Map();
 const blocks=constructionOrder(p.blocks).map(b=>{let type=javaBlock(b.type,b.states??{});
  // Pre-facing native templates used the bare paver ID (whose default is UP).
  // Keep those published bytes; new layouts use the current explicit mapping.
  if(historical&&b.type==='living_villages:light_paver'&&Object.keys(b.states??{}).length===0)type=b.type;
  types.add(type);if(!lookup.has(type)){lookup.set(type,palette.length);palette.push(type);}return [b.x,b.y,b.z,lookup.get(type)];});
 const needs=Object.fromEntries(Object.entries(project.needs).map(([k,v])=>[k==='logs'?'minecraft:oak_log':k==='wool'?'minecraft:white_wool':k,v]));
 const entry={id,variant,...(["doctor","greenhouse"].includes(id)?{herbalSites:herbalSiteFacts({id,variant,layoutSeed:0,decorVersion:3})}:{}),name:project.name,design:project.designName??variant,width:p.width,depth:p.depth,height:p.height,entry:p.entry,beds:p.beds,workplaces:workplacesFor({id,variant,decorVersion:3,layoutSeed:0}),containers:(p.containers??[]).map(c=>({...c,supplies:Object.fromEntries(Object.entries(PALETTES).filter(([id])=>id!=='pale').map(([key,palette])=>[key,roomLoot({id,variant,palette,layoutSeed:0},c,'java:'+id+':'+variant).map(i=>({...i,typeId:javaItem(i.typeId)}))]))})),terrain:p.terrainMode??'flat',needs,palette,blocks};
 const bytes=Buffer.from(JSON.stringify(entry)),file=id+'--'+variant+'.json.gz';
 const row={id,variant,name:project.name,design:entry.design,width:p.width,depth:p.depth,height:p.height,needs,special:project.special??false,file,hash:crypto.createHash('sha256').update(bytes).digest('hex')};
 return {entry,bytes,file,row,types:[...types]};
}
