import {siteBlockAllowed} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {suitableTool} from '../../packs/living_villages_bp/scripts/worker-catalog.js';
import {javaBlock} from './block-map.mjs';

export function controlFixtures(){
 const plots=[
  ['grass_block','flat',1,0,0],['air','flat',1,0,0],['stone','flat',1,2,3],
  ['stone','hillside',1,2,3],['stone','hillside',1,2,1],['stone','basement',5,4,0],
  ['chest','basement',5,4,0],['water','flat',1,1,1],['short_grass','flat',1,1,1]
 ].map(([block,terrain,entry,y,z])=>{
  const typeId='minecraft:'+block,plan={terrainMode:terrain,entry:{y:entry}};
  return {state:javaBlock(typeId),terrain,entry,y,z,expected:!!siteBlockAllowed({typeId,getComponent:()=>block==='chest'?{}:null},plan,{x:0,y,z})};
 });
 const tools=[['stone','wooden_pickaxe'],['iron_ore','wooden_pickaxe'],['iron_ore','stone_pickaxe'],['diamond_ore','stone_pickaxe'],['diamond_ore','iron_pickaxe'],['obsidian','iron_pickaxe'],['obsidian','diamond_pickaxe'],['dirt','wooden_shovel'],['dirt','wooden_pickaxe']].map(([block,item])=>({block:'minecraft:'+block,item:'minecraft:'+item,kind:block==='dirt'?'shovel':'pickaxe',expected:suitableTool('minecraft:'+block,{typeId:'minecraft:'+item})}));
 return {plots,tools};
}
