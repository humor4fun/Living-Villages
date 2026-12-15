import {LIGHT_TARGET,lightField,softLightCell} from './lighting.js';
import {lightingBounds} from './settlement-lighting.js';
import {designMetadata} from './design-metadata.js';

export const RETROFIT={nativeRadius:64,tile:12,padding:7,nativeDepth:32,readsPerYield:96,writesPerJob:8,tilesPerJob:2,interval:100};
const N='minecraft:',TORCH=N+'torch',key=p=>`${p.x},${p.y},${p.z}`;
const rock=new Set(['stone','cobblestone','mossy_cobblestone','stone_bricks','mossy_stone_bricks','brick_block','bricks','sandstone','smooth_sandstone','cut_sandstone','red_sandstone','smooth_red_sandstone','cut_red_sandstone','smooth_stone','mud_bricks','deepslate','cobbled_deepslate','deepslate_bricks','deepslate_tiles','polished_deepslate','blackstone','polished_blackstone','polished_blackstone_bricks','granite','diorite','andesite','tuff','tuff_bricks','polished_tuff','calcite','terracotta'].map(t=>N+t));
const soil=new Set(['grass_block','dirt','coarse_dirt','podzol','sand','red_sand','snow_block','moss_block','mycelium','mud'].map(t=>N+t));
const boxes=new WeakMap();
function box(b){let m=boxes.get(b);if(!m){const p=designMetadata(b.id,b.variant,null,b.layoutSeed??0,b.decorVersion??0);m={width:p.width,depth:p.depth,height:p.height};boxes.set(b,m);}return {...m,origin:b.origin??b.site,materials:new Set([b.palette?.wall,b.palette?.roof,b.palette?.base,b.palette?.stone,b.palette?.frame,b.palette?.local?.timber,b.palette?.local?.ground].filter(Boolean))};}
const within=(p,b)=>p.x>=b.origin.x&&p.x<b.origin.x+b.width&&p.z>=b.origin.z&&p.z<b.origin.z+b.depth&&p.y>=b.origin.y&&p.y<b.origin.y+b.height;
const wood=id=>id.startsWith(N)&&(/_(planks|log|wood)$/.test(id)||id==='minecraft:bamboo_block'||id==='minecraft:stripped_bamboo_block');
const crafted=id=>wood(id)||rock.has(id)&&![N+'stone',N+'deepslate',N+'granite',N+'diorite',N+'andesite',N+'tuff',N+'calcite',N+'blackstone',N+'terracotta'].includes(id)||id.startsWith(N)&&/_(bricks|tiles|terracotta|concrete|wool)$/.test(id);
function full(b,materials,known=false){
 if(!b||b.inventory||b.waterlogged)return false;const id=b.type;
 if(id.endsWith('_stairs'))return b.states.upside_down_bit===true;
 if(id.endsWith('_slab'))return id.includes('double_slab')||b.states['minecraft:vertical_half']==='top'||b.states.top_slot_bit===true;
 if(id==='living_villages:light_paver')return true;
 if(id.endsWith('_leaves')||/_(fence|wall|door|gate|carpet|trapdoor)$/.test(id))return false;
 return wood(id)||rock.has(id)||id.startsWith(N)&&/_(wool|terracotta|concrete|bricks|tiles)$/.test(id)||known&&(soil.has(id)||materials.has(id))||b.tags?.includes('living_villages:building_surface');
}
const open=id=>id===N+'air'||id?.endsWith('_carpet')||softLightCell(id)||[N+'water',N+'flowing_water'].includes(id);
const controls=id=>id===N+'ladder'||id===N+'bed'||id?.endsWith('_door')||id?.endsWith('_trapdoor')||id?.endsWith('_fence_gate');
const directions=[[1,0,'east'],[-1,0,'west'],[0,1,'south'],[0,-1,'north']];
export function buildingLightingBounds(v){const b=lightingBounds(v),x=Math.floor(v.center.x),z=Math.floor(v.center.z);return {x0:Math.min(b.x0,x-RETROFIT.nativeRadius),z0:Math.min(b.z0,z-RETROFIT.nativeRadius),x1:Math.max(b.x1,x+RETROFIT.nativeRadius),z1:Math.max(b.z1,z+RETROFIT.nativeRadius)};}
export function createBuildingLighting({world,system,BlockPermutation,getVillages,canWork=()=>true,reserved=()=>false}){
 const cursors=new Map(),bands=new Map();let busy=false,villageCursor=0;
 const dimension=()=>world.getDimension('overworld'),read=p=>{try{return dimension().getBlock(p);}catch{return undefined;}};
 const snap=b=>b&&({type:b.typeId,states:b.permutation.getAllStates(),inventory:!!b.getComponent?.('minecraft:inventory'),waterlogged:b.isWaterlogged===true,tags:b.getTags?.()??[]});
 const plans=v=>(v.completed??[]).map(box);
 function blocked(p){
  if(reserved(p))return true;
  return (getVillages()??[]).some(v=>[v.pending,v.project?.site?v.project:null].filter(Boolean).some(b=>within(p,box(b))));
 }
 function* patch(v,tx,tz,bounds,budget=RETROFIT.writesPerJob){
  if(!canWork()||v.pending)return {retry:false,writes:0};
  const pad=RETROFIT.padding,size=RETROFIT.tile+2*pad,x0=tx-pad,z0=tz-pad,profiles=plans(v),materials=new Set([v.palette?.wall,v.palette?.roof,v.palette?.base,v.palette?.stone,v.palette?.local?.timber].filter(Boolean));
  for(const b of profiles)for(const id of b.materials)materials.add(id);
  const targets=[],groups=new Set(),range=dimension().heightRange??{min:-64,max:320};let reads=0;
  for(let x=tx;x<tx+RETROFIT.tile&&x<=bounds.x1;x++)for(let z=tz;z<tz+RETROFIT.tile&&z<=bounds.z1;z++){
   if(x<bounds.x0||z<bounds.z0)continue;
   const local=profiles.filter(b=>x>=b.origin.x&&x<b.origin.x+b.width&&z>=b.origin.z&&z<b.origin.z+b.depth);
   let top;try{top=dimension().getTopmostBlock({x,z});}catch{return {retry:false,writes:0};}if(!top)return {retry:false,writes:0};
   for(let n=0;n<24&&top&&(top.typeId.endsWith('_leaves')||softLightCell(top.typeId)||[N+'snow_layer',TORCH,N+'wall_torch',N+'lantern',N+'soul_lantern',N+'soul_torch'].includes(top.typeId));n++){top=read({...top.location,y:top.location.y-1});if(++reads%RETROFIT.readsPerYield===0)yield;}
   if(!top)return {retry:false,writes:0};
   const roof=snap(top),hint=crafted(roof.type)||roof.type.endsWith('_stairs')||roof.type.endsWith('_slab')||roof.type===N+'glass'||roof.tags.includes('living_villages:building_surface')||materials.has(roof.type);
   if(!local.length&&!hint)continue;
   const low=Math.max(range.min,Math.min(...local.map(b=>b.origin.y),...(hint?[top.location.y-RETROFIT.nativeDepth]:[]))),high=Math.min(range.max-1,Math.max(top.location.y+2,...local.map(b=>b.origin.y+b.height+1)));
   let above,head;
   for(let y=high;y>=low;y--){const at={x,y,z},block=read(at);if(!block)return {retry:false,writes:0};const cell=snap(block),known=local.some(b=>within(at,b));
    if(full(cell,materials,known)&&above&&head&&open(above.type)&&open(head.type)){
     // Tree trunks are not village roofs. Native log surfaces need adjoining
     // crafted roofing/flooring; declared add-on plots already identify them.
     let structural=known||crafted(cell.type)||cell.tags.includes('living_villages:building_surface')||materials.has(cell.type);
     if(!known&&cell.type.endsWith('_log'))structural=directions.some(([dx,dz])=>{const b=read({x:x+dx,y,z:z+dz});return b&&b.typeId.endsWith('_planks');});
     if(structural){const foot={x,y:y+1,z};targets.push({foot,floor:at,cell,above,head});groups.add(Math.floor(foot.y/16));}
    }
    head=above;above=cell;if(++reads%RETROFIT.readsPerYield===0)yield;
   }
  }
  if(!targets.length)return {retry:false,writes:0};
  const list=[...groups].sort((a,b)=>a-b),id=`${v.id}:${tx}:${tz}`,number=bands.get(id)??0,group=list[number%list.length],y0=Math.max(range.min,group*16-8),height=Math.min(range.max,group*16+24)-y0,blocks=[];
  const relative=p=>({x:p.x-x0,y:p.y-y0,z:p.z-z0}),absolute=p=>({x:p.x+x0,y:p.y+y0,z:p.z+z0}),cells=new Map();
  for(let x=0;x<size;x++)for(let y=0;y<height;y++)for(let z=0;z<size;z++){
   const at=absolute({x,y,z}),b=read(at);if(!b)return {retry:false,writes:0};const cell={...snap(b),x,y,z};blocks.push(cell);cells.set(key(cell),cell);if(++reads%RETROFIT.readsPerYield===0)yield;
  }
  const field=lightField({width:size,depth:size,height,blocks}),get=p=>cells.get(key(p));let writes=0,retry=false;
  const risky=(p,live=false)=>{
   const at=absolute(p);if(at.x<bounds.x0||at.x>bounds.x1||at.z<bounds.z0||at.z>bounds.z1)return true;
   const cell=live?snap(read(at)):get(p);if(!cell||cell.type!==N+'air'||cell.inventory||blocked(at))return true;
   for(const [dx,dy,dz] of [[0,-1,0],[0,1,0],[1,0,0],[-1,0,0],[0,0,1],[0,0,-1]]){const q={x:p.x+dx,y:p.y+dy,z:p.z+dz},b=live?snap(read(absolute(q))):get(q);if(!b||b.inventory||controls(b.type))return true;}
   return false;
  };
  function mount(target){
   for(let distance=0;distance<=4;distance++)for(const dy of [1,2,0])for(let dx=-distance;dx<=distance;dx++)for(let dz=-distance;dz<=distance;dz++){
    if(Math.abs(dx)+Math.abs(dz)!==distance||distance+dy>6)continue;
    const p={x:target.x+dx,y:target.y+dy,z:target.z+dz};if(risky(p))continue;
    for(const [sx,sz,facing] of directions){const support={x:p.x+sx,y:p.y,z:p.z+sz},b=get(support);if(full(b,materials,true)&&!b.type.endsWith('_stairs')&&!b.type.endsWith('_slab')&&field.reaches(p,target,TORCH))return {p,support,facing};}
   }
   if(!risky(target)&&full(get({...target,y:target.y-1}),materials,true))return {p:target,support:{...target,y:target.y-1},facing:'top'};
  }
  for(const target of targets.filter(t=>Math.floor(t.foot.y/16)===group)){
   const foot=relative(target.foot);if(field.at(foot)>=LIGHT_TARGET)continue;
   if(writes>=budget){retry=true;continue;}
   const m=mount(foot);if(!m)continue;
   if(!canWork()||v.pending)return {retry:true,writes};
   const floor=read(target.floor),feet=read(target.foot),head=read({...target.foot,y:target.foot.y+1}),support=read(absolute(m.support)),expected=get(m.support);
   if(!floor||!feet||!head||!support||!floor.permutation.matches(target.cell.type,target.cell.states)||!feet.permutation.matches(target.above.type,target.above.states)||!head.permutation.matches(target.head.type,target.head.states)||!support.permutation.matches(expected.type,expected.states)||blocked(target.floor)||risky(m.p,true))continue;
   const at=absolute(m.p),b=read(at);b.setPermutation(BlockPermutation.resolve(TORCH,{torch_facing_direction:m.facing}));
   const cell={...get(m.p),type:TORCH,states:{torch_facing_direction:m.facing}};cells.set(key(m.p),cell);field.add(m.p,TORCH);writes++;yield;
  }
  if(!retry){bands.set(id,(number+1)%list.length);if(bands.size>1024)bands.delete(bands.keys().next().value);}
  return {retry:retry||number%list.length+1<list.length,writes};
 }
 function* work(v,players){
  const b=buildingLightingBounds(v),cols=Math.ceil((b.x1-b.x0+1)/RETROFIT.tile),rows=Math.ceil((b.z1-b.z0+1)/RETROFIT.tile),count=cols*rows;let cursor=(cursors.get(v.id)??0)%count,writes=0,worked=0;
  for(let n=0;n<Math.min(count,64)&&worked<RETROFIT.tilesPerJob&&writes<RETROFIT.writesPerJob;n++){
   const tx=b.x0+cursor%cols*RETROFIT.tile,tz=b.z0+Math.floor(cursor/cols)*RETROFIT.tile;
   if(players.some(p=>Math.abs(p.location.x-tx-6)<80&&Math.abs(p.location.z-tz-6)<80)){const result=yield* patch(v,tx,tz,b,RETROFIT.writesPerJob-writes);writes+=result.writes;worked++;if(result.retry){cursors.set(v.id,cursor);return;}}
   cursor=(cursor+1)%count;
  }
  cursors.set(v.id,cursor);
 }
 function tick(){
  if(busy||!canWork()||typeof dimension().getTopmostBlock!=='function')return;
  const players=world.getAllPlayers().filter(p=>p.dimension.id==='minecraft:overworld'),villages=(getVillages()??[]).filter(v=>v.initialized&&!v.defeated&&!v.pending&&players.some(p=>{const b=buildingLightingBounds(v);return p.location.x>=b.x0-80&&p.location.x<=b.x1+80&&p.location.z>=b.z0-80&&p.location.z<=b.z1+80;}));
  if(!villages.length)return;const v=villages[villageCursor++%villages.length];busy=true;
  system.runJob((function*(){try{yield* work(v,players);}catch(e){console.warn('[Living Villages] Building lighting will retry: '+e);}finally{busy=false;}})());
 }
 system.runInterval(tick,RETROFIT.interval);return {tick,work,patch};
}
