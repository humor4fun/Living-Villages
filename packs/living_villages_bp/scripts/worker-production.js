import {mineStep} from './miner.js';
import {createGardener} from './gardener.js';
import {holdLegacyRancher} from './rancher.js';
import {createFarmerOrders} from './farmer-plan.js';
import {CROP,workerKey} from "./worker-catalog.js";
import {createTimber} from "./lumberjack.js";
import {SOIL} from "./trees.js";
const id=t=>t.includes(":")?t:"minecraft:"+t;
const snapshot=b=>({type:b.typeId,states:b.permutation.getAllStates()});
const plants=new Set(["minecraft:air","minecraft:short_grass","minecraft:tall_grass","minecraft:fern","minecraft:dandelion","minecraft:poppy","minecraft:snow_layer"]);
export function createWorkerProduction(api){
 const {world,read,put,stores,protect,go,surface,supplyAddresses,stepBudget}=api,timber=createTimber(api),farmer=createFarmerOrders(api),gardener=createGardener(api);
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
  return mineStep(api,job,v,actor,now,{findSite,edit});
 }
 function forest(job,v,actor,now){
  if(timber.renew(job,v,actor,now))return;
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
 function animals(job,v,actor,now){
  holdLegacyRancher(job);
  if(!api.rancher)throw Error('Explicitly register existing Rancher livestock/paddock; native action routes need the Rancher service');
  return api.rancher.step(job,v,actor,now);
 }
 function birth(job){
  // Preserve every legacy reserved/spawning/token/supply receipt verbatim.
  // A prototype spawn event was never proof of a native mating action.
  return holdLegacyRancher(job);
 }
 return {garden:(...args)=>gardener.step(...args,{edit}),registerGarden:gardener.register,gardenEdited:gardener.edited,farm,mine,forest,lumber:timber.lumber,assignTree:timber.assignTree,animals,birth,findSite,act,edit};
}
