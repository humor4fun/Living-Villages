import {pumpTier} from "../../packs/living_villages_bp/scripts/pump-tiers.js";
import {pipeAxis,BEND,ELBOWS} from '../../packs/living_villages_bp/scripts/machinery.js';
import {PAVER_FACE} from '../../packs/living_villages_bp/scripts/light-paver.js';
// Explicit edition translation. Unknown states are rejected by native Java validation.
const aliases={wooden_door:'oak_door',standing_sign:'oak_sign',wall_sign:'oak_wall_sign',fence_gate:'oak_fence_gate',fence:'oak_fence',web:'cobweb',bed:'white_bed',deadbush:'dead_bush',snow_layer:'snow',grass_path:'dirt_path',stone_stairs:'cobblestone_stairs',stonebrick:'stone_bricks',tallgrass:'short_grass',lit_pumpkin:'jack_o_lantern',noteblock:'note_block',silver_carpet:'light_gray_carpet',silver_wool:'light_gray_wool'};
const facing=['down','up','north','south','west','east'],cardinal=['south','west','north','east'];
export function javaBlock(type,states={}){
 let [namespace,id]=type.split(':'),p={};
 if(namespace==='minecraft')id=(aliases[id]??id).replaceAll('pale_oak','birch');
 if(type==='living_villages:light_paver')p.facing=states[PAVER_FACE]??'up';
 if(states.pillar_axis)p.axis=states.pillar_axis;
 if(pumpTier(type))p.facing=states['living_villages:direction']??'north';
 if(type==='living_villages:item_pipe')p.axis=pipeAxis({permutation:{getAllStates:()=>states}});
 if(type==='living_villages:item_pipe'&&states[BEND]){
   if(!Number.isInteger(states[BEND])||!ELBOWS[states[BEND]-1])throw Error('Invalid pipe bend');
   p.bend=states[BEND];
 }
 if(states['minecraft:cardinal_direction'])p.facing=states['minecraft:cardinal_direction'];
 if(states.facing_direction!==undefined)p.facing=facing[states.facing_direction];
 if(states.direction!==undefined)p.facing=cardinal[states.direction];
 if(id.endsWith('_stairs')){p.facing=['east','west','south','north'][states.weirdo_direction??0];p.half=states.upside_down_bit?'top':'bottom';p.shape='straight';}
 if(id.endsWith('_slab'))p.type=states['minecraft:vertical_half']==='top'?'top':'bottom';
 if(id.endsWith('_door')){p.half=states.upper_block_bit?'upper':'lower';p.hinge=states.door_hinge_bit?'right':'left';p.open=!!states.open_bit;}
 if(id.endsWith('_fence_gate')){p.open=!!states.open_bit;delete p.half;}
 if(id.endsWith('_bed'))p.part=states.head_piece_bit?'head':'foot';
 if(id.endsWith('_leaves')){p.persistent=true;p.distance=1;}
 if(id.endsWith('_sign')&&!id.endsWith('_wall_sign'))p.rotation=states.ground_sign_direction??0;
 if(id==='lantern')p.hanging=!!states.hanging;
 if(id==='torch'&&states.torch_facing_direction&&states.torch_facing_direction!=='top'){id='wall_torch';p.facing=states.torch_facing_direction;}
 if(id==='lever'){const s=states.lever_direction??'up_north_south';p.face=s.startsWith('up')?'floor':s.startsWith('down')?'ceiling':'wall';p.facing=s.includes('east_west')?'east':s.includes('north_south')?'north':s;p.powered=!!states.open_bit;}
 if(id.endsWith('_button')){p.face=states.facing_direction===0?'ceiling':states.facing_direction===1?'floor':'wall';p.facing=[0,1].includes(states.facing_direction)?'north':p.facing??'north';p.powered=!!states.button_pressed_bit;}
 if(id==='iron_bars'||id==='glass_pane'||id.endsWith('_fence')||id.endsWith('_wall'))delete p.facing;
 if(id==='water'){p={level:states.liquid_depth??0};}
 return namespace+':'+id+(Object.keys(p).length?'['+Object.entries(p).sort().map(([k,v])=>k+'='+v).join(',')+']':'');
}
export function javaItem(type){if(type.includes(':')&&!type.startsWith('minecraft:'))return type;const id=type.replace('minecraft:','');return 'minecraft:'+({wooden_door:'oak_door',bed:'white_bed',web:'cobweb',waterlily:'lily_pad',pale_oak_log:'birch_log'}[id]??id);}
