import {safetyNavigation} from "./building-safety.js";
export const EXTERIOR_VERSION=3;
const key=(x,y,z)=>`${x},${y},${z}`,N="minecraft:",dirs=[[1,0],[-1,0],[0,1],[0,-1]];
const wall=t=>["oak_planks","oak_log","stone_bricks","cobblestone","smooth_stone"].some(n=>t===N+n);
// Add details inside the existing survey volume, after the historical safety
// pass. Protect every reachable floor/head cell as well as native fixtures.
export function addArchitecturalDetails(plan){
 const blocks=plan.blocks.map(b=>({...b,states:{...b.states}})),indices=new Map(blocks.map((b,i)=>[key(b.x,b.y,b.z),i]));
 const inside=(x,y,z)=>x>=0&&x<plan.width&&y>=0&&y<plan.height&&z>=0&&z<plan.depth;
 const get=(x,y,z)=>blocks[indices.get(key(x,y,z))];
 const protectedCells=new Set(),porchProtected=new Set(),protect=(p,lo=-1,hi=2,hard=true)=>{for(let dy=lo;dy<=hi;dy++){const id=key(p.x,p.y+dy,p.z);protectedCells.add(id);if(hard)porchProtected.add(id);}};
 // Reserve conservatively across every occupied support, including furniture
 // and legacy stair bays that predate the safety pass's short material list.
 const navigation=safetyNavigation(plan,(x,y,z)=>{const b=get(x,y,z);if(!b)return b;const t=b.type;
  return [N+'air',N+'water',N+'flowing_water',N+'ladder',N+'fence_gate'].includes(t)||t.endsWith('_door')||t.endsWith('_fence_gate')||t.endsWith('_carpet')||t.endsWith('_pressure_plate')?b:{...b,type:N+'oak_planks'};
 });
 for(const p of navigation.visited.values())protect(p,-1,2,false);
 for(const p of [...(plan.containers??[]),...plan.workplaces,...plan.beds,...(plan.viewpoints??[]),...(plan.exits??[])])protect(p);
 for(const b of plan.beds)protect({...b,z:b.z+1});
 for(const s of plan.stairs??[])for(const p of s.steps)protect(p);
 for(const l of plan.ladders??[])for(let y=l.fromY;y<=l.toY;y++)protect({x:l.x,y,z:l.z});
 for(const p of [...(plan.guardrails??[]),...(plan.safetyGates??[])])protect(p);
 for(const target of [...(plan.rooms??[]).map(r=>r.point),...plan.workplaces,...(plan.viewpoints??[]),...(plan.exits??[]),...(plan.containers??[]),...plan.beds]){
  const reachable=navigation.visited.has(key(target.x,target.y,target.z))?target:dirs.map(([dx,dz])=>({...target,x:target.x+dx,z:target.z+dz})).find(p=>navigation.visited.has(key(p.x,p.y,p.z)));
  let id=reachable&&key(reachable.x,reachable.y,reachable.z);while(id){const [x,y,z]=id.split(",").map(Number);protect({x,y,z});id=navigation.parents.get(id);}
 }
 const stats={roofStairs:0,roofSlabs:0,frames:0,beams:0,windows:0,masonry:0,porchPosts:0};
 const set=(x,y,z,type,states={},stat,porch=false)=>{const i=indices.get(key(x,y,z));if(i===undefined||(porch?porchProtected:protectedCells).has(key(x,y,z)))return false;blocks[i]={x,y,z,type:N+type,states};if(stat)stats[stat]++;return true;};
 // Flood only open air/landscaping from outside. Windows and closed doors
 // bound the rooms, so partition walls do not acquire exterior windows.
 const stride=plan.height*plan.depth,total=plan.width*stride,open=new Uint8Array(total),outside=new Uint8Array(total),queue=new Int32Array(total);let head=0,tail=0;
 const pos=(x,y,z)=>x*stride+y*plan.depth+z;
 for(const b of blocks)if(b.type===N+"air"||b.type.endsWith("_leaves")||[N+"poppy",N+"fern",N+"dandelion",N+"deadbush"].includes(b.type))open[pos(b.x,b.y,b.z)]=1;
 const push=i=>{if(open[i]&&!outside[i]){outside[i]=1;queue[tail++]=i;}};
 for(let x=0;x<plan.width;x++)for(let y=0;y<plan.height;y++){push(pos(x,y,0));push(pos(x,y,plan.depth-1));}
 for(let x=0;x<plan.width;x++)for(let z=0;z<plan.depth;z++){push(pos(x,0,z));push(pos(x,plan.height-1,z));}
 for(let y=0;y<plan.height;y++)for(let z=0;z<plan.depth;z++){push(pos(0,y,z));push(pos(plan.width-1,y,z));}
 while(head<tail){const i=queue[head++],x=Math.floor(i/stride),y=Math.floor(i/plan.depth)%plan.height,z=i%plan.depth;if(x)push(i-stride);if(x+1<plan.width)push(i+stride);if(y)push(i-plan.depth);if(y+1<plan.height)push(i+plan.depth);if(z)push(i-1);if(z+1<plan.depth)push(i+1);}
 const exterior=(x,y,z)=>!inside(x,y,z)||!!outside[pos(x,y,z)];
 const original=new Map(plan.blocks.map(b=>[key(b.x,b.y,b.z),b.type]));
 const roof=(x,y,z)=>original.get(key(x,y,z))===N+"spruce_planks";
 for(const b of plan.blocks){
  if(b.type!==N+"spruce_planks"||!exterior(b.x,b.y+1,b.z))continue;
  const rising=dirs.find(([dx,dz])=>roof(b.x+dx,b.y+1,b.z+dz)&&exterior(b.x-dx,b.y,b.z-dz));
  if(rising){const [dx,dz]=rising;set(b.x,b.y,b.z,"spruce_stairs",{weirdo_direction:dx===1?0:dx===-1?1:dz===1?2:3,upside_down_bit:false},"roofStairs");}
  else if([[1,0],[0,1]].some(([dx,dz])=>roof(b.x-dx,b.y-1,b.z-dz)&&roof(b.x+dx,b.y-1,b.z+dz)&&exterior(b.x-dx,b.y,b.z-dz)&&exterior(b.x+dx,b.y,b.z+dz)))set(b.x,b.y,b.z,"spruce_slab",{"minecraft:vertical_half":"bottom"},"roofSlabs");
 }
 const facades=[...(plan.rooms??[])];
 // Early shop/inn designs predate room metadata. Recognize their enclosed
 // rectangular shell for styling, without inventing rooms or moving storage.
 if(!facades.length&&plan.width>=7&&plan.depth>=7){
  const r={x0:1,x1:plan.width-2,z0:1,z1:plan.depth-2,y:plan.entry?.y??1},edge=[];
  for(let x=r.x0;x<=r.x1;x++)for(const z of [r.z0,r.z1])edge.push(get(x,r.y+1,z)?.type);
  for(let z=r.z0+1;z<r.z1;z++)for(const x of [r.x0,r.x1])edge.push(get(x,r.y+1,z)?.type);
  if(edge.filter(t=>wall(t)||[N+"glass",N+"iron_bars"].includes(t)||t?.endsWith("_door")).length>=edge.length*.65)facades.push(r);
 }
 for(const [index,r] of facades.entries()){
  const sides=[{axis:"x",a:r.x0,b:r.x1,fixed:r.z0,dx:0,dz:-1},{axis:"x",a:r.x0,b:r.x1,fixed:r.z1,dx:0,dz:1},{axis:"z",a:r.z0,b:r.z1,fixed:r.x0,dx:-1,dz:0},{axis:"z",a:r.z0,b:r.z1,fixed:r.x1,dx:1,dz:0}];
  for(const s of sides){const at=(v,y)=>s.axis==="x"?{x:v,y,z:s.fixed}:{x:s.fixed,y,z:v};
   for(let v=s.a;v<=s.b;v++){
    const p=at(v,r.y),visible=exterior(p.x+s.dx,r.y+1,p.z+s.dz);if(!visible)continue;
    const timber=[N+"oak_planks",N+"oak_log"].includes(original.get(key(p.x,r.y+1,p.z)));
    if(v===s.a||v===s.b){for(let dy=0;dy<3;dy++){const q=at(v,r.y+dy);if(wall(get(q.x,q.y,q.z)?.type))set(q.x,q.y,q.z,timber?"oak_log":"smooth_stone",timber?{pillar_axis:"y"}:{},"frames");}
     const foot=at(v,r.y-1);if(r.y===plan.entry?.y&&wall(get(foot.x,foot.y,foot.z)?.type))set(foot.x,foot.y,foot.z,"smooth_stone",{},"masonry");
    }else if(wall(get(p.x,p.y,p.z)?.type))set(p.x,p.y,p.z,v%2?"cobblestone":"stone_bricks",{},"masonry");
    const q=at(v,r.y+3),top=get(q.x,q.y,q.z)?.type;
    if([N+"oak_planks",N+"spruce_planks",N+"stone_bricks"].includes(top))set(q.x,q.y,q.z,timber?"oak_log":"smooth_stone",timber?{pillar_axis:s.axis}:{},"beams");
   }
   // Paired, two-high windows leave the corner posts and entry doors intact.
   const middle=Math.floor((s.a+s.b)/2);
   for(const v of [middle,middle+1])if(v>s.a&&v<s.b)for(const dy of [1,2]){
    const q=at(v,r.y+dy),type=get(q.x,q.y,q.z)?.type;
    if(!exterior(q.x+s.dx,q.y,q.z+s.dz)||![N+"oak_planks",N+"stone_bricks",N+"cobblestone",N+"glass"].includes(type))continue;
    if(set(q.x,q.y,q.z,index%4===3?"glass":"glass_pane",{},"windows")){
     const sill=at(v,r.y);if(wall(get(sill.x,sill.y,sill.z)?.type))set(sill.x,sill.y,sill.z,"stone_brick_slab",{"minecraft:vertical_half":"top"},"masonry");
    }
   }
  }
 }
 // Existing vertical framing gets a real grain direction; alternate bays use
 // stripped timber, so bark, dressed wood and wall infill remain distinct.
 for(const b of blocks.slice())if(b.type===N+"oak_log"&&!protectedCells.has(key(b.x,b.y,b.z))){const stripped=(b.x+b.z)%3===0;set(b.x,b.y,b.z,stripped?"stripped_oak_log":"oak_log",{pillar_axis:b.states.pillar_axis??"y"});}
 // A small supported entrance canopy fits the already surveyed front yard.
 // No space or a protected fixture means no porch, rather than a wider plot.
 const e=plan.entry,door=e&&blocks.find(b=>b.x===e.x&&b.y===e.y&&b.z>=e.z&&b.z<Math.min(plan.depth/2,12)&&b.type.endsWith("_door")&&!b.states.upper_block_bit);
 if(door&&door.z>=2&&door.x>=2&&door.x+2<plan.width&&door.y+3<plan.height){const z=door.z-2,y=door.y,posts=[door.x-2,door.x+2];
  const candidates=[];for(const x of posts)for(let dy=0;dy<3;dy++)candidates.push({x,y:y+dy,z});
  for(let x=door.x-2;x<=door.x+2;x++)for(let dz=z;dz<door.z;dz++)candidates.push({x,y:y+3,z:dz});
  const clear=candidates.every(p=>{const t=get(p.x,p.y,p.z)?.type;return p.y===y+3&&[N+"spruce_planks",N+"spruce_stairs",N+"spruce_slab"].includes(t)||t===N+"air"&&!porchProtected.has(key(p.x,p.y,p.z));})&&posts.every(x=>{const t=get(x,y-1,z)?.type;return wall(t)||[N+"grass_block",N+"dirt"].includes(t);});
  if(clear){for(const x of posts)for(let dy=0;dy<3;dy++)set(x,y+dy,z,"spruce_fence",{},"porchPosts",true);for(let x=door.x-2;x<=door.x+2;x++)for(let dz=z;dz<door.z;dz++)if(get(x,y+3,dz)?.type===N+"air")set(x,y+3,dz,"spruce_slab",{"minecraft:vertical_half":"bottom"},"roofSlabs",true);}
 }
 // Separate covered structural posts from crafted guardrails. Unknown local
 // timber may use a full-column fallback, while rails keep native fence height.
 for(const b of blocks.slice())if(b.type===N+'oak_fence'&&!protectedCells.has(key(b.x,b.y,b.z))&&[1,-1].some(dy=>[N+'oak_fence',N+'spruce_fence'].includes(get(b.x,b.y+dy,b.z)?.type)))set(b.x,b.y,b.z,'spruce_fence');
 return {...plan,decorVersion:EXTERIOR_VERSION,exteriorRevision:1,architecturalDetails:stats,_lightingRoutes:[...navigation.visited.keys()],blocks};
}
