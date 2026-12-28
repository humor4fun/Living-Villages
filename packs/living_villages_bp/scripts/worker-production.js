import {createGardener} from './gardener.js';
import {createFarmerOrders} from './farmer-plan.js';
import {CROP,LIVESTOCK,WORKER,miningTool,suitableTool,mineRoute,workerDistance,workerKey} from "./worker-catalog.js";
import {inspectTree,encodeTreeJob,decodeTreeJob,SOIL} from "./trees.js";
const id=t=>t.includes(":")?t:"minecraft:"+t,plain=p=>[p.x,p.y,p.z],point=a=>({x:a[0],y:a[1],z:a[2]});
const snapshot=b=>({type:b.typeId,states:b.permutation.getAllStates()});
const plants=new Set(["minecraft:air","minecraft:short_grass","minecraft:tall_grass","minecraft:fern","minecraft:dandelion","minecraft:poppy","minecraft:snow_layer"]);
export function createWorkerProduction(api){
 const {world,ItemStack,read,put,stores,protect,go,surface,supplyAddresses,stepBudget}=api,trees=new Map(),farmer=createFarmerOrders(api),gardener=createGardener(api);
 const edit=(at,type,states={})=>{const b=read(at);if(!b)throw Error("Work site unloaded");if(b.getComponent?.("minecraft:inventory"))throw Error("A container protects this location");return {at:{...at},before:snapshot(b),after:{type:id(type),states}};};
 function act(job,inputs,outputs,blocks,next={},tool){stepBudget();const plan=Object.keys(inputs).length||outputs.length||tool?stores.plan(supplyAddresses(job),inputs,outputs,tool):{slots:[]};return stores.commit(job,{slots:plan.slots,blocks,next});}
 function findSite(v,job,width,depth,{radius=32}={}){
  const offset=job.index??0;
  for(let n=0;n<12;n++){const angle=(n+offset)*Math.PI/6,p=surface({x:Math.round(v.center.x+Math.cos(angle)*radius),y:v.center.y,z:Math.round(v.center.z+Math.sin(angle)*radius)},3);if(!p)continue;
   let valid=true;for(const [x,z] of [[0,0],[width-1,0],[0,depth-1],[width-1,depth-1],[Math.floor(width/2),Math.floor(depth/2)]]){const at={x:p.x+x,y:p.y,z:p.z+z},b=read(at),floor=read({...at,y:at.y-1});if(protect(at,job.id)||!b||!plants.has(b.typeId)||!read({...at,y:at.y+1})?.isAir||!floor?.isSolid||!SOIL.has(floor.typeId)||floor.getComponent?.("minecraft:inventory"))valid=false;}
   if(valid)return p;
  }throw Error("Needs a clear, supported work site outside buildings and roads");
 }
 function farm(job,v,actor,now){
  if(job.cropPlan)return farmer.step(job,v,actor,now,{findSite,edit});
  if(!job.task){const site=findSite(v,job,5,5,{radius:56});put({...job,task:{kind:"farm",site,crop:job.crop??Object.keys(CROP)[(job.index??0)%4],cursor:0,irrigated:false}});return;}
  const t=job.task,crop=CROP[t.crop];if(!crop)throw Error("Unknown crop assignment");
  const cells=[];for(let x=0;x<5;x++)for(let z=0;z<5;z++)if(x!==2||z!==2)cells.push({x:t.site.x+x,y:t.site.y,z:t.site.z+z});
  const at=cells[t.cursor%cells.length];if(!go(job,actor,at,now))return;
  if(!t.irrigated){const water={x:t.site.x+2,y:t.site.y-1,z:t.site.z+2};if(protect(water,job.id)||!SOIL.has(read(water)?.typeId))throw Error("Irrigation site changed");act(job,{water_bucket:1},[{typeId:"minecraft:bucket",amount:1}],[edit(water,"water")],{task:{...t,irrigated:true}});return;}
  if(protect(at,job.id))throw Error("Farm plot is protected");
  const b=read(at),floor=read({...at,y:at.y-1});if(!b||!floor)throw Error("Farm area unloaded");
  if(floor.typeId!=="minecraft:farmland"){
   if(!SOIL.has(floor.typeId)||!plants.has(b.typeId))throw Error("Farm soil or crop was changed; relocate the work order");
   act(job,{},[],[edit({...at,y:at.y-1},"farmland",{moisturized_amount:7})],{},item=>item.typeId.endsWith("_hoe"));return;
  }
  if(plants.has(b.typeId))act(job,{[crop.seed]:1},[],[edit(at,crop.block,{growth:0})],{task:{...t,cursor:(t.cursor+1)%cells.length}});
  else if(b.typeId===id(crop.block)&&b.permutation.getState("growth")>=crop.mature){
   const drops=world.getLootTableManager().generateLootFromBlock(b)??[],seed=drops.find(i=>i.typeId===id(crop.seed));
   let replanted=false;if(seed){if(seed.amount===1)drops.splice(drops.indexOf(seed),1);else seed.amount--;replanted=true;}
   act(job,replanted?{}:{[crop.seed]:1},drops,[edit(at,crop.block,{growth:0})],{task:{...t,cursor:(t.cursor+1)%cells.length}});
  }else put({...job,task:{...t,cursor:(t.cursor+1)%cells.length}});
 }
 function mine(job,v,actor,now){
  if(!job.task){const site=findSite(v,job,3,3,{radius:40});put({...job,task:{kind:"mine",site,path:mineRoute(site,job.pattern??"branch",64).map(plain),cursor:0,lit:-1}});return;}
  const t=job.task;if(t.cursor>=t.path.length)throw Error("This mine pattern is complete; assign another digging site");
  const target=point(t.path[t.cursor]),standing=t.cursor?point(t.path[t.cursor-1]):t.site;
  if(!go(job,actor,standing,now))return;
  if(workerDistance(actor.location,target)>WORKER.toolReach+1)throw Error("Mine target is beyond safe tool reach");
  if(t.cursor%4===0&&t.lit!==t.cursor){
   const at={...standing},below=read({...at,y:at.y-1});
   if(read(at)?.typeId==="minecraft:torch"){put({...job,task:{...t,lit:t.cursor}});return;}
   if(!read(at)?.isAir||!below?.isSolid||protect(at,job.id))throw Error("Needs a clear supported torch position beside the tunnel");
   act(job,{torch:1},[],[edit(at,"torch",{torch_facing_direction:"top"})],{task:{...t,lit:t.cursor}});return;
  }
  for(const dy of [2,1,0]){
   const at={...target,y:target.y+dy},b=read(at);if(!b)throw Error("Mine face unloaded");if(b.isAir||b.typeId==="minecraft:torch")continue;
   if(protect(at,job.id)||!miningTool(b.typeId))throw Error("Protected, constructed or unsupported block blocks this mine");
   for(const [dx,dy,dz] of [[1,0,0],[-1,0,0],[0,-1,0],[0,1,0],[0,0,1],[0,0,-1]]){const near=read({x:at.x+dx,y:at.y+dy,z:at.z+dz});if(!near||near.isWaterlogged||/water|lava|gravel|sand$/.test(near.typeId))throw Error("Mine paused beside fluid, falling material or unloaded terrain");}
   const addresses=supplyAddresses(job),tool=stores.plan(addresses,{},[],item=>suitableTool(b.typeId,item)).equipment;
   const drops=world.getLootTableManager().generateLootFromBlock(b,tool);if(drops===undefined)throw Error("Available tool cannot harvest this block; nothing was broken");
   act(job,{},drops,[edit(at,"air")],{},item=>suitableTool(b.typeId,item));return;
  }
  const floor=read({...target,y:target.y-1});if(!floor?.isSolid||floor.isWaterlogged)throw Error("Mine needs safe solid footing");
  put({...job,task:{...t,cursor:t.cursor+1}});
 }
 function forest(job,v,actor,now){
  if(!job.task){const site=findSite(v,job,3,3,{radius:48});put({...job,task:{kind:"forest",site,cursor:0}});return;}
  const t=job.task,n=t.cursor%36,at=surface({x:t.site.x+n%6*6,y:t.site.y,z:t.site.z+Math.floor(n/6)*6},4);
  if(!at){put({...job,task:{...t,cursor:t.cursor+1}});return;}
  if(!go(job,actor,{...at,x:at.x-1},now))return;
  if(protect(at,job.id)||!plants.has(read(at)?.typeId)||!SOIL.has(read({...at,y:at.y-1})?.typeId)){put({...job,task:{...t,cursor:t.cursor+1}});return;}
  for(let x=-2;x<=2;x++)for(let z=-2;z<=2;z++)for(let y=1;y<=4;y++)if(!plants.has(read({x:at.x+x,y:at.y+y,z:at.z+z})?.typeId))throw Error("Sapling needs clear growing space");
  const wood=v.palette?.wood??"oak",sapling=wood==="mangrove"?"mangrove_propagule":wood+"_sapling";
  const cluster=["dark_oak","pale_oak"].includes(wood)?[[0,0],[1,0],[0,1],[1,1]]:[[0,0]],blocks=[];
  for(const [x,z] of cluster){const p={...at,x:at.x+x,z:at.z+z};if(protect(p,job.id)||!plants.has(read(p)?.typeId)||!SOIL.has(read({...p,y:p.y-1})?.typeId))throw Error("Large-tree saplings need a clear 2 by 2 soil plot");blocks.push(edit(p,sapling));}
  act(job,{[sapling]:cluster.length},[],blocks,{task:{...t,cursor:t.cursor+1}});
 }
 function lumber(job,v,actor,now){
  if(job.task?.kind==="tree"){
   const t=job.task,entries=decodeTreeJob(t.tree);if(t.cursor>=entries.length){put({...job,task:null});return;}
   const e=entries[t.cursor],at=e.location,b=read(at);if(!b)throw Error("Tree area unloaded");
   if(!go(job,actor,t.stand,now))return;
   if(b.isAir){put({...job,task:{...t,cursor:t.cursor+1}});return;}
   if(protect(at,job.id)||b.typeId!==e.typeId)throw Error("Tree changed; preserve player edits");
   const stump=(t.roots??[t.root]).some(p=>workerKey(at)===workerKey(p)),log=b.typeId.endsWith("_log");
   const drops=stump?[]:(world.getLootTableManager().generateLootFromBlock(b)??[]);
   if(b.typeId.endsWith("_leaves"))drops.push(new ItemStack(b.typeId,1));
   act(job,{},drops,[edit(at,stump?"living_villages:"+t.species+"_stump":"air")],{task:{...t,cursor:t.cursor+1}},log||stump?item=>item.typeId.endsWith("_axe"):undefined);return;
  }
  let survey=trees.get(job.id);
  if(!survey){
   let start;
   const n=job.search??0;for(let i=0;i<24;i++){const angle=(n+i)*2.4,r=12+(n+i)%48,p=surface({x:Math.round(v.center.x+Math.cos(angle)*r),y:v.center.y,z:Math.round(v.center.z+Math.sin(angle)*r)},8,{logs:true});if(p&&read(p)?.typeId.endsWith("_log")){start=p;break;}}
   put({...job,search:n+24});if(!start)throw Error("Looking for a natural tree outside protected plots");
   survey={start,iterator:inspectTree(p=>{const b=read(p);return b&&{typeId:b.typeId,states:b.permutation.getAllStates(),waterlogged:b.isWaterlogged};},start,{protectedAt:p=>protect(p,job.id),placedAt:api.placedAt})};trees.set(job.id,survey);
  }
  let result;for(let i=0;i<2;i++){result=survey.iterator.next();if(result.done)break;}
  if(!result.done)return;trees.delete(job.id);const plan=result.value;if(!plan)throw Error("Tree did not pass natural-tree safety checks");
  if([...plan.logs,...plan.leaves,...plan.attachments].some(b=>b.waterlogged))throw Error("Waterlogged trees are reserved for player harvesting");
  const root=plan.roots[0],stand=surface({...root,x:root.x-1},3);if(!stand)throw Error("Tree has no safe working approach");
  const entries=[...plan.logs,...plan.attachments,...plan.leaves].map(e=>({...e,waterlogged:false}));
  put({...job,task:{kind:"tree",root,roots:plan.roots,stand,species:plan.species,tree:encodeTreeJob(entries,plan.dropAt),cursor:0}});
 }
 function animals(job,v,actor,now){
  if(now<(job.nextBreed??0))return;
  const kind=job.animal??"cow",spec=LIVESTOCK[kind];if(!spec)throw Error("Unknown animal assignment");
  const list=world.getDimension("overworld").getEntities({type:id(kind),location:job.task?.site??v.center,maxDistance:48}).filter(e=>e.isValid);
  if(list.length>=spec.limit)throw Error("Local animal population target reached");
  const adults=list.filter(e=>!e.hasComponent?.("minecraft:is_baby") && !api.reservedAnimal?.(e.id) && now-Number(e.getDynamicProperty("living_villages:last_bred")??-6000)>=6000).sort((a,b)=>a.id.localeCompare(b.id));
  const a=adults[0],b=adults.find(e=>e!==a&&workerDistance(e.location,a.location)<8);if(!a||!b)throw Error("Needs two nearby adult "+kind+"s");
  const at=surface(a.location,2);if(!at||!go(job,actor,at,now))return;
  // Reserve real food before birth. An interrupted reserved birth is never
  // repeated blindly; its deterministic token adopts an already tagged baby.
  const plan=stores.plan(supplyAddresses(job),{[spec.food]:2});
  const token=job.id+":"+now,pending={kind,at,parents:[a.id,b.id],token,phase:"reserved"};
  stores.commit(job,{slots:plan.slots,next:{birth:pending,nextBreed:now+6000}});
 }
 function birth(job,now){
  const b=job.birth;if(!b)return job;const dim=world.getDimension("overworld");if(!read(b.at))throw Error("Animal area unloaded");
  const tag="lv_birth:"+b.token,existing=dim.getEntities({tags:[tag]});
  if(b.phase==="spawning"&&!existing.length)throw Error("Interrupted animal birth needs review; it will not create a duplicate");
  if(!existing.length){job=put({...job,birth:{...b,phase:"spawning"}});const child=dim.spawnEntity(id(b.kind)+"<minecraft:entity_born>",{x:b.at.x+.5,y:b.at.y,z:b.at.z+.5});child.addTag(tag);}
  for(const parent of b.parents){const e=world.getEntity(parent);if(e?.isValid)e.setDynamicProperty("living_villages:last_bred",now);}
  return put({...job,birth:null,clerkOutcome:{birth:job.clerkSource?.active?.birth?.id}});
 }
 return {garden:(...args)=>gardener.step(...args,{edit}),registerGarden:gardener.register,gardenEdited:gardener.edited,farm,mine,forest,lumber,animals,birth,findSite,act,edit};
}
