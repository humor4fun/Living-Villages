import {blueprint} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {sourceTheme} from './render-catalog.mjs';
import {themePalette} from './render-themes.mjs';

// A funding metaphor, not a live project, block-placement order or chest pipe.
export const SUPPLY_FLOW={
 camera:[-.25,1,2],size:[1800,760],
 first:[17,0,0],second:[36,0,0],illustrativePercent:40,
 labels:['Deliver materials','Shared Builder credit','First house funded','Surplus → next house'],
};
export function supplyFlowModel(source){
 const palette=themePalette(sourceTheme(source.theme));
 const house=blueprint('cottage','parlor',palette,0,3);
 const blocks=[],grayBlocks=[];
 for(const [index,offset] of [SUPPLY_FLOW.first,SUPPLY_FLOW.second].entries()){
  for(const b of house.blocks){
   if(b.type==='minecraft:air')continue;
   const at=[b.x+offset[0],b.y,b.z,b.type,b.states??{}];
   blocks.push(at);
   // Keep the complete real blueprint and UVs; gray the unfunded x-slice.
   if(index===1&&b.x>=Math.ceil(house.width*SUPPLY_FLOW.illustrativePercent/100))grayBlocks.push(at.slice(0,3));
  }
 }
 const stack=(x,y,z,type,states={})=>blocks.push([x,y,z,'minecraft:'+type,states]);
 // Real native resource stacks, entering the oversized illustrative hopper.
 for(const [x,z,type] of [[0,8,'oak_log'],[2,10,'cobblestone'],[0,12,'oak_log']])
  for(let y=0;y<3;y++)stack(x,y,z,type,type==='oak_log'?{pillar_axis:'y'}:{});
 for(const [x,y] of [[4,3],[6,4],[8,5]])stack(x,y,10,x===6?'cobblestone':'oak_log');
 // Matching resources continue from the funnel to the funded house, then on.
 for(const x of [13,15,32,34])stack(x,0,10,x%2?'oak_log':'cobblestone');
 return {...source,width:50,depth:house.depth,height:house.height,blocks,grayBlocks,
  props:[{kind:'hopper',position:[9,0,8],scale:3}],
  camera:SUPPLY_FLOW.camera,size:SUPPLY_FLOW.size,
  funding:{illustrative:true,percent:SUPPLY_FLOW.illustrativePercent},
 };
}
