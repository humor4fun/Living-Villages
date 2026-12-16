import {createMoatClaim} from '../../packs/living_villages_bp/scripts/moat-claims.js';
import {blueprint,constructionOrder} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {workplacesFor} from '../../packs/living_villages_bp/scripts/jobs.js';
import {PALETTES,selectPalette} from '../../packs/living_villages_bp/scripts/palettes.js';
import {roomLoot} from '../../packs/living_villages_bp/scripts/room-loot.js';
import {contributionCost} from '../../packs/living_villages_bp/scripts/economy.js';
import {localPalette} from '../../packs/living_villages_bp/scripts/local-materials.js';
import {paletteForFaction} from '../../packs/living_villages_bp/scripts/pillager-style.js';
import {javaBlock,javaItem} from './block-map.mjs';

export function nativeTemplate(input) {
 const {id,variant,layoutSeed,decorVersion=3,villageId='',palette:requested=PALETTES.plains,observations,special=false,faction='friendly',moatControlsVersion=0}=JSON.parse(input);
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
 return JSON.stringify({id,variant,layoutSeed,decorVersion,...(moat?{moatBasin:{version:moat.version,fillableCount:moat.fillableCount,migration:moat.migration,cells:moat.cells.map(p=>[p.x,p.y,p.z])}}:{}),width:p.width,depth:p.depth,height:p.height,entry:p.entry,beds:p.beds,workplaces,exits:p.exits??[],terrain:p.terrainMode??'flat',rooms:p.roomDesigns??[],needs,palette:types,blocks,containers:(p.containers??[]).map(c=>({...c,items:roomLoot({id,variant,palette,layoutSeed},c,villageId).map(i=>({...i,typeId:javaItem(i.typeId)}))})) ,sourcePalette:palette,nativeSnapshot:1});
}
