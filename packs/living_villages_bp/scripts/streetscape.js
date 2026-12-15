import {transformPalette} from './palettes.js';
import {pillagerStyle,PILLAGER_STANDARD} from './pillager-style.js';
import {LIGHT_PAVER} from './lighting.js';

// These are small public furnishings, not commissioned buildings or work sites.
// Version 1 geometry and coordinates stay deterministic across reloads.
export const STREET_DESIGNS=[
 {id:'crook',name:"Shepherd's crook",group:'lamp',description:'A bent timber arm suspends a lantern over a stone-footed post.'},
 {id:'twins',name:'Twin lanterns',group:'lamp',description:'Two hanging lanterns balance a long crossbeam above a masonry foot.'},
 {id:'pagoda',name:'Canopied lantern',group:'lamp',description:'Four slender supports carry a broad little roof above a hanging light.'},
 {id:'beacon',name:'Mason’s beacon',group:'lamp',description:'A capped stone-and-glass lantern with an inset glowing footing.'},
 {id:'pennant',name:'Pennant lightpost',group:'lamp',description:'A tall post flies settlement colors beside its hanging lantern.'},
 {id:'garden',name:'Garden lamp',group:'lamp',description:'A lantern rises between two low planters filled with local foliage.'},
 {id:'bench',name:'Lantern bench',group:'decor',description:'A three-seat stair bench with a timber back and two illuminated end stones.'},
 {id:'cart',name:'Planter cart',group:'decor',description:'A decorative handcart carries local greenery beneath a small lantern arm.'},
 {id:'noticeboard',name:'Village noticeboard',group:'decor',description:'A roofed display of timber and colored cloth. Decorative, with no quest menu.'},
 {id:'trough',name:'Wayside trough',group:'decor',description:'A lit stone basin holds water only when its source biome supplies it; otherwise it becomes a dry planter.'},
 {id:'cairn',name:'Meeting cairn',group:'decor',description:'An uneven cluster of dressed stone supports a beacon and a colored marker.'},
 {id:'trellis',name:'Garden trellis',group:'decor',description:'A walk-through timber canopy carries local foliage and paired lanterns.'}
];
export function streetSeed(text){let n=2166136261;for(const c of String(text))n=Math.imul(n^c.charCodeAt(0),16777619);return n>>>0;}
export function streetDecoration(id,palette,rotation=0){
 if(!STREET_DESIGNS.some(d=>d.id===id)||!Number.isInteger(rotation)||rotation<0||rotation>3)throw Error('Unknown street furnishing');
 const blocks=new Map(),set=(x,y,z,t,states={})=>blocks.set(`${x},${y},${z}`,{x,y,z,type:t.includes(':')?t:'minecraft:'+t,states});
 const post=(x,z,top=3)=>{set(x,0,z,'cobblestone');for(let y=1;y<=top;y++)set(x,y,z,'spruce_fence');};
 const beam=(x0,x1,y,z)=>{for(let x=x0;x<=x1;x++)set(x,y,z,'stripped_oak_log',{pillar_axis:'x'});};
 const lamp=(x,y,z,hanging=false)=>set(x,y,z,'lantern',{hanging});
 const slab=(x,y,z)=>set(x,y,z,'spruce_slab',{'minecraft:vertical_half':'bottom'});
 const hostile=pillagerStyle(palette),foliage=palette.local?.foliage??null;
 const planting=(x,z,y=1)=>{set(x,y,z,palette.local?.ground??palette.base);if(foliage)set(x,y+1,z,foliage,foliage.startsWith('minecraft:')&&foliage.endsWith('_leaves')?{persistent_bit:true,update_bit:false}:{});};
 const flag=(x,y,z)=>{if(hostile)set(x,y,z,PILLAGER_STANDARD);else{set(x,y,z,'green_wool');set(x+1,y,z,'white_wool');}};
 set(3,0,3,LIGHT_PAVER);
 if(id==='crook'){post(3,3,4);beam(3,5,5,3);lamp(5,4,3,true);slab(3,6,3);}
 if(id==='twins'){post(3,3,4);beam(1,5,5,3);lamp(1,4,3,true);lamp(5,4,3,true);slab(3,6,3);}
 if(id==='pagoda'){
  for(const x of [2,4])for(const z of [2,4])post(x,z,3);
  for(let x=1;x<=5;x++)for(let z=1;z<=5;z++)slab(x,4,z);
  set(3,5,3,'stone_brick_slab',{'minecraft:vertical_half':'bottom'});lamp(3,3,3,true);
 }
 if(id==='beacon'){
  set(3,1,3,'stone_bricks');set(3,2,3,hostile?'iron_bars':'glass');lamp(3,3,3);
  for(const [x,z] of [[2,3],[4,3],[3,2],[3,4]])set(x,3,z,hostile?'iron_bars':'glass_pane');
  for(let x=2;x<=4;x++)for(let z=2;z<=4;z++)set(x,4,z,'stone_brick_slab',{'minecraft:vertical_half':'bottom'});
 }
 if(id==='pennant'){post(3,3,4);beam(2,4,5,3);lamp(2,4,3,true);flag(4,3,3);}
 if(id==='garden'){post(3,3,2);set(3,3,3,'smooth_stone');lamp(3,4,3);for(const x of [1,5])planting(x,3);}
 if(id==='bench'){
  for(let x=2;x<=4;x++){set(x,1,3,'oak_stairs',{weirdo_direction:3,upside_down_bit:false});set(x,2,4,'spruce_fence');set(x,1,4,'oak_planks');}
  for(const x of [1,5]){set(x,1,3,'smooth_stone');lamp(x,2,3);}
 }
 if(id==='cart'){
  for(const x of [1,5])for(const z of [2,4])set(x,1,z,'stone_brick_slab',{'minecraft:vertical_half':'bottom'});
  for(let x=2;x<=4;x++)for(let z=2;z<=4;z++)slab(x,1,z);
  for(const x of [2,4])planting(x,3,2);set(3,1,1,'spruce_fence');post(5,4,3);beam(4,5,4,4);lamp(4,3,4,true);
 }
 if(id==='noticeboard'){
  for(const x of [1,5])post(x,3,3);
  for(let x=2;x<=4;x++)for(let y=2;y<=3;y++)set(x,y,3,x===3?'oak_planks':y===2?'green_wool':'white_wool');
  for(let x=1;x<=5;x++)for(let z=2;z<=4;z++)slab(x,4,z);lamp(3,3,2,true);
 }
 if(id==='trough'){
  for(let x=2;x<=4;x++)for(let z=2;z<=4;z++)if(x!==3||z!==3)set(x,1,z,'stone_bricks');
  if(palette.local?.water)set(3,1,3,'water',{liquid_depth:0});else planting(3,3);
  set(5,1,3,'smooth_stone');lamp(5,2,3);
 }
 if(id==='cairn'){
  for(const [x,z] of [[2,3],[3,3],[4,3],[3,2],[3,4],[4,4]])set(x,1,z,'cobblestone');
  set(2,2,3,'stone_brick_slab',{'minecraft:vertical_half':'bottom'});set(3,2,3,'stone_bricks');set(3,3,3,'smooth_stone');lamp(3,4,3);post(4,4,2);flag(4,3,4);
 }
 if(id==='trellis'){
  for(const x of [1,5])for(const z of [2,4])post(x,z,3);
  for(const z of [2,4])beam(1,5,4,z);
  if(foliage)for(const x of [1,3,5])set(x,4,3,foliage,foliage.startsWith('minecraft:')&&foliage.endsWith('_leaves')?{persistent_bit:true,update_bit:false}:{});
  for(const z of [2,4])lamp(3,3,z,true);
 }
 for(const roof of ['pagoda','beacon','noticeboard','trellis'])if(id===roof)set(3,4,3,LIGHT_PAVER);
 if(['crook','twins'].includes(id))set(3,6,3,LIGHT_PAVER);
 if(id==='pagoda')set(3,5,3,LIGHT_PAVER);
 // The center footing is also a useful level-15 ground light.
 set(3,0,3,LIGHT_PAVER);
 const plan=transformPalette({id:'street_'+id,variant:'v1',width:7,depth:7,height:7,exteriorRevision:1,blocks:[...blocks.values()]},palette);
 return {...plan,rotation,blocks:plan.blocks.map(b=>{
  let {x,z}=b;for(let i=0;i<rotation;i++)[x,z]=[6-z,x];const states={...b.states};
  if(rotation%2&&['x','z'].includes(states.pillar_axis))states.pillar_axis=states.pillar_axis==='x'?'z':'x';
  if(states.weirdo_direction!==undefined){const turns=[2,3,1,0];for(let i=0;i<rotation;i++)states.weirdo_direction=turns[states.weirdo_direction];}
  return {...b,x,z,states};
 })};
}
