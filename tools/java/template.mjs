import {createMoatClaim} from '../../packs/living_villages_bp/scripts/moat-claims.js';
import {herbalSiteFacts} from '../../packs/living_villages_bp/scripts/herbalist-sites.js';
import {blueprint,constructionOrder} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {workplacesFor} from '../../packs/living_villages_bp/scripts/jobs.js';
import {PALETTES,selectPalette} from '../../packs/living_villages_bp/scripts/palettes.js';
import {roomLoot} from '../../packs/living_villages_bp/scripts/room-loot.js';
import {contributionCost} from '../../packs/living_villages_bp/scripts/economy.js';
import {localPalette} from '../../packs/living_villages_bp/scripts/local-materials.js';
import {paletteForFaction} from '../../packs/living_villages_bp/scripts/pillager-style.js';
import {javaBlock,javaItem} from './block-map.mjs';
import {billOfMaterials} from '../../packs/living_villages_bp/scripts/economy.js';
import {streetDecoration} from '../../packs/living_villages_bp/scripts/streetscape.js';
import {postBlocks,postSupplies} from '../../packs/living_villages_bp/scripts/infrastructure.js';

export function nativeTemplate(input) {
 const request=JSON.parse(input);
 if(request.mode==='public_furnishing')return nativeFurnishing(request);
 const {id,variant,layoutSeed,decorVersion=3,villageId='',palette:requested=PALETTES.plains,observations,special=false,faction='friendly',moatControlsVersion=0}=request;
 if(!['friendly','pillager'].includes(faction))throw new Error('Invalid faction');
 if(![0,1].includes(moatControlsVersion))throw new Error('Unsupported moat commission version');
 const palette=paletteForFaction(observations?localPalette(selectPalette(observations),observations):requested,faction);
 if(!Number.isInteger(layoutSeed)||layoutSeed<0||layoutSeed>0xffffffff)throw new Error('Invalid layout seed');
 const p=blueprint(id,variant,palette,layoutSeed,decorVersion),types=[],lookup=new Map();
 const moat=p.moats?.length?createMoatClaim('template',{x:0,y:0,z:0},blueprint(id,variant,faction==='pillager'?{theme:'pillager_v1'}:null,layoutSeed,decorVersion),moatControlsVersion===1?'commissioned-dry':'legacy-uncredited'):null;
 const moatKeys=new Set(moat?.cells.map(p=>`${p.x},${p.y},${p.z}`)??[]);
 const blocks=constructionOrder(p.blocks).map(b=>{
  const dry=moatControlsVersion===1&&moatKeys.has(`${b.x},${b.y},${b.z}`);
  const state=javaBlock(dry?'minecraft:air':b.type,dry?{}:b.states??{});if(!lookup.has(state)){lookup.set(state,types.length);types.push(state);}
  return [b.x,b.y,b.z,lookup.get(state)];
 });
 const needs=Object.fromEntries(Object.entries(contributionCost(p,special)).map(([k,v])=>[k==='logs'?'minecraft:oak_log':k==='wool'?'minecraft:white_wool':k,v]));
 const workplaces=workplacesFor({id,variant,layoutSeed,decorVersion}).map(j=>({...j,stationType:javaItem(j.stationType)}));
 const bill=billOfMaterials(p),reinforcement={points:p.blocks.filter(b=>!['minecraft:air','minecraft:water','minecraft:flowing_water'].includes(b.type)).length,needs:Object.fromEntries(['logs','minecraft:cobblestone'].map(k=>[k,Math.floor((bill[k]??0)*.1+1e-8)]).filter(([,n])=>n>0))};
 return JSON.stringify({id,variant,layoutSeed,decorVersion,...(moat?{moatBasin:{version:moat.version,fillableCount:moat.fillableCount,migration:moat.migration,cells:moat.cells.map(p=>[p.x,p.y,p.z])}}:{}),...(["doctor","greenhouse"].includes(id)?{herbalSites:herbalSiteFacts({id,variant,layoutSeed,decorVersion})}:{}),width:p.width,depth:p.depth,height:p.height,entry:p.entry,beds:p.beds,workplaces,exits:p.exits??[],terrain:p.terrainMode??'flat',rooms:p.roomDesigns??[],needs,reinforcement,palette:types,blocks,containers:(p.containers??[]).map(c=>({...c,items:roomLoot({id,variant,palette,layoutSeed},c,villageId).map(i=>({...i,typeId:javaItem(i.typeId)}))})) ,sourcePalette:palette,nativeSnapshot:1});
}

// Use the actual shared compositions and whole crafting batches, including all
// surplus outputs. This is also used for old worlds without touching their stocks.
function nativeFurnishing({design,rotation=0,level=1,palette:requested,observations,faction='friendly',available={}}) {
 if(![1,2].includes(level))throw Error('Invalid public fixture level');
 const palette=paletteForFaction(observations?localPalette(selectPalette(observations),observations):requested,faction);
 const record={design,rotation,level,palette,origin:{x:0,y:0,z:0}};
 const posts=['crook','twins','pagoda','beacon','pennant','garden'];
 const raw=posts.includes(design)?postBlocks(record).map(b=>({...b,...b.at})):streetDecoration(design,palette,rotation).blocks;
 const blocks=raw.map(b=>({x:b.x,y:b.y,z:b.z,state:javaBlock(b.type,b.states??{}),landscape:!!b.landscape}));
 const supplies=postSupplies(raw,available);
 if(supplies.inputs['minecraft:water']){
  supplies.inputs['minecraft:water_bucket']=supplies.inputs['minecraft:water'];
  supplies.outputs.push({typeId:'minecraft:bucket',amount:supplies.inputs['minecraft:water']});
  delete supplies.inputs['minecraft:water'];
 }
 return JSON.stringify({design,rotation,level,sourcePalette:palette,blocks,inputs:supplies.inputs,outputs:supplies.outputs.map(i=>({...i,typeId:javaItem(i.typeId)}))});
}
