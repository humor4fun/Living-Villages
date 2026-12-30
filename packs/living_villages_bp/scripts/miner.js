import {farmerHoused} from './farmer-plan.js';
import {WORKER,miningTool,suitableTool,mineRoute,workerDistance,workerKey} from './worker-catalog.js';

const tuple=p=>[p.x,p.y,p.z];
const position=([x,y,z])=>({x,y,z});
const above=(p,n)=>({...p,y:p.y+n});
const neighbors=[[1,0,0],[-1,0,0],[0,-1,0],[0,1,0],[0,0,1],[0,0,-1]];
const unstable=/^minecraft:(?:water|flowing_water|lava|flowing_lava|bubble_column|gravel|sand|red_sand|suspicious_sand|suspicious_gravel|.*concrete_powder|.*anvil|dragon_egg|pointed_dripstone|scaffolding|fire|soul_fire|magma|cactus|powder_snow)$/;
const deposit=id=>id.endsWith('_ore')||id==='minecraft:ancient_debris';
const passable=b=>b.isAir||b.typeId==='minecraft:torch';

export function mineReport(t){
 if(t?.kind!=='mine')return '';
 return `Entrance ${workerKey(t.site)} · ${t.cursor}/${t.path.length} · ${t.mined??0} blocks recovered · ${t.ores??0} ore cells depleted\n${t.finding??'Awaiting face survey'}`;
}

// An explicit construction order owns just this one natural block. Never
// derive authority from a Builder preview, an unfinished plot or a road.
export function excavation(job,site,read){
 const untouched=job.task?.kind==='mine'&&!job.task.excavation&&!job.task.cursor&&job.task.lit===-1&&!job.task.mined;
 if(job.role!=='miner'||job.task&&!untouched||job.pending||job.infraReceipt||job.birth||job.colony||job.upgradePlan||job.haul)throw Error('Clear the idle Miner order before commissioning one block');
 const face={...site,x:site.x+1},id=read(face)?.typeId;
 if(!miningTool(id??''))throw Error('Stand one block west of a natural excavation face');
 return {...job,task:{kind:'mine',site,path:[tuple(face)],cursor:0,lit:-1,excavation:id,finding:'Commissioned '+id+' at '+workerKey(face)}};
}

export function mineStep(api,job,v,actor,now,{findSite,edit}){
 const {read,put,go,protect,placedAt,stores,supplyAddresses,world,stepBudget}=api;
 if(!actor?.isValid||(actor.getComponent('minecraft:health')?.currentValue??1)<=0||!farmerHoused(v,job.id,read))
  throw Error('Miner needs living staff and a loaded assigned bed');
 if(!job.store)throw Error('Link a personal recovery chest or barrel before mining');
 stores.container(job.store);
 if(!job.task){
  const site=findSite(v,job,3,3,{radius:40});
  put({...job,task:{kind:'mine',site,path:mineRoute(site,job.pattern??'branch',64).map(tuple),cursor:0,lit:-1}});
  return;
 }
 let t=job.task;
 if(t.kind!=='mine'||t.cursor>=t.path.length)throw Error('Mine complete. Read the deposit report and clear the order');
 if(!t.excavation){
  // Only an exact prefix of the catalog route can authorize a turn.
  const route=mineRoute(t.site,job.pattern??'branch',t.path.length);
  if(route.length!==t.path.length||route.some((at,i)=>workerKey(at)!==workerKey(position(t.path[i]))))
    throw Error('Saved tunnel changed; preserve the order and resurvey');
 }
 const target=position(t.path[t.cursor]),stand=t.cursor?position(t.path[t.cursor-1]):t.site;
 if(Math.abs(stand.x-target.x)+Math.abs(stand.z-target.z)!==1||![0,1].includes(stand.y-target.y)||target.y< -58)
  throw Error('Invalid mine approach; clear and resurvey');
 if(t.excavation&&(t.path.length!==1||workerKey(target)!==workerKey({...t.site,x:t.site.x+1})))throw Error('Excavation exceeds its commissioned cell');
 const block=p=>{
  const b=read(p);
  if(!b||b.isWaterlogged||b.isLiquid||unstable.test(b.typeId))throw Error('Mine paused beside fluid, loose ground or unloaded terrain at '+workerKey(p));
  if(protect(p,job.id)||b.getComponent?.('minecraft:inventory'))throw Error('Protected mine cell at '+workerKey(p));
  return b;
 };
 const floor=p=>{
  const b=block(above(p,-1));
  if(!b.isSolid||!miningTool(b.typeId))throw Error('Mine needs safe solid footing at '+workerKey(p));
 };
 floor(stand);floor(target);
 const feet=block(stand);
 if(!passable(feet)||!block(above(stand,1)).isAir)throw Error('Clear the supported mine entrance and headroom');
 const addresses=supplyAddresses(job);
 if(addresses.length!==1||addresses[0]?.entity!==job.id)throw Error('Mine supplies must be carried by the assigned Miner');
 function commit(plan,blocks,task){
  stepBudget();
  return stores.commit(job,{...plan,blocks,next:{task},conservative:true});
 }
 // Survey the full walking envelope before changing any part of it.
 // Descending stairs need a third cell for the return climb.
 const height=t.excavation?1:target.y<stand.y?3:2;
 const cells=[];
 for(let dy=height-1;dy>=0;dy--){
  const at=above(target,dy),b=block(at);
  if(t.excavation&&b.typeId!==t.excavation)throw Error('Commissioned block changed; clear and review the order');
  if(!passable(b)&&(placedAt(at)||!miningTool(b.typeId)))throw Error('Player placed or unsupported mine face at '+workerKey(at));
  for(const [x,y,z] of neighbors)block({x:at.x+x,y:at.y+y,z:at.z+z});
  if(!passable(b))cells.push({at,b});
 }
 // Finish the loaded entrance survey before asking navigation to approach.
 if(!go(job,actor,stand,now))return;
 if(Math.abs(actor.location.y-stand.y)>1.1||workerDistance(actor.location,stand)>WORKER.toolReach)throw Error('Restore a reachable entrance');
 const face=cells[0];
 if(face&&workerDistance(actor.location,face.at)>WORKER.toolReach)throw Error('Move the Miner within reach of the surveyed face');
 const finding=cells.find(c=>deposit(c.b.typeId));
 const note=finding?'Surveyed '+finding.b.typeId+' at '+workerKey(finding.at):t.finding;
 const light=t.cursor%4===0;
 const checkpoint=t.cursor-t.cursor%4;
 if(!light){
  const lamp=checkpoint?position(t.path[checkpoint-1]):t.site;
  if(block(lamp).typeId!=='minecraft:torch')throw Error('Replace the tunnel light at '+workerKey(lamp));
 }
 if(light&&feet.typeId==='minecraft:torch'&&t.lit!==t.cursor){
  // Honor existing light, but remember its removal and never pay it twice.
  t={...t,lit:t.cursor};
  put({...job,task:t});
 }
 if(light&&feet.isAir){
  for(const [x,y,z] of neighbors)block({x:stand.x+x,y:stand.y+y,z:stand.z+z});
  if(placedAt(stand))throw Error('Entrance was edited; choose another mine');
  if(t.lit===t.cursor)throw Error('Restore the missing tunnel torch before resuming');
  const plan=stores.plan(addresses,{torch:1});
  return commit(plan,[edit(stand,'torch',{torch_facing_direction:'top'})],{...t,lit:t.cursor,finding:note??'Entrance checked at '+workerKey(stand)});
 }
 if(!face){
  put({...job,task:{...t,cursor:t.cursor+1}});
  return;
 }
 const {at,b}=face,need=miningTool(b.typeId);
 const tool=item=>Number.isInteger(item.damage)&&item.damage>=0&&suitableTool(b.typeId,item);
 if(note&&note!==t.finding)put({...job,task:{...t,finding:note}});
 let equipment;
 try{({equipment}=stores.plan(addresses,{},[],tool));}
 catch(error){throw Error(error.message+' · '+b.typeId+' needs a tier '+need.tier+' '+need.kind+' at '+workerKey(at));}
 const wear=equipment.getComponent('minecraft:durability');
 if(!wear||wear.damage>=wear.maxDurability)throw Error('Replace the worn '+need.kind+' before cutting');
 const drops=world.getLootTableManager().generateLootFromBlock(b,equipment);
 if(!drops?.length)throw Error('Available tool cannot harvest this block; restore a tier '+need.tier+' '+need.kind);
 // A face may be remote. Preview the linked output too, but only mutate
 // carried slots. Ordinary walking logistics deliver the native payload.
 stores.plan([job.store],{},drops);
 const plan=stores.plan(addresses,{},drops,tool);
 const blocks=[edit(at,'air')];
 if(t.excavation&&!t.braced){
  const brace=above(stand,2);
  const anchor=block(above(target,2));
  if(!anchor.isSolid||!miningTool(anchor.typeId))throw Error('The oak brace needs a solid natural anchor over the face');
  if(workerDistance(actor.location,brace)>WORKER.toolReach||!block(brace).isAir||placedAt(brace))throw Error('Clear overhead space for the oak entrance brace');
  return commit(stores.plan(addresses,{oak_planks:1}),[edit(brace,'oak_planks')],{...t,braced:true});
 }
 if(t.excavation&&block(above(stand,2)).typeId!=='minecraft:oak_planks')throw Error('Restore the commissioned oak brace');
 if(t.excavation){
  const anchor=block(above(target,2));
  if(!anchor.isSolid||!miningTool(anchor.typeId))throw Error('Restore the overhead anchor');
 }
 const ore=deposit(b.typeId);
 commit(plan,blocks,{...t,mined:(t.mined??0)+1,ores:(t.ores??0)+Number(ore),
  finding:ore?'Depleted '+b.typeId+' at '+workerKey(at):note??'Entrance checked',
  cursor:t.cursor+Number(!!t.excavation)});
}

// The native custody owner may wake independently before the regular job.
// Do not resume terrain changes from an item description or a dead worker.
export function inspectReservedFace(r,entity,read,allowed){
 if(!r.blocks.length)return; // Walking supply transfers have no terrain effect.
 if(r.blocks.length!==1)throw Error('Preserve the original single mine cell');
 const b=r.blocks[0],face=read(b.at);
 if(!face)throw Error('Reload the reserved mine face');
 // An after-image without an acknowledged engine return could also be a
 // player edit. Never mint ore or charge a support by comparing type alone.
 if(r.phase==='world'&&face.typeId===b.after.type)throw Error('Uncertain native edit at '+workerKey(b.at)+'; retain the original carrier for review');
 if(allowed&&!allowed(r.job,b.at))throw Error('Restore the reserved Miner, home and work permission before recovery');
 const actor=entity(r.staff);
 if(!actor?.isValid||(actor.getComponent('minecraft:health')?.currentValue??1)<=0||workerDistance(actor.location,b.at)>WORKER.toolReach)
  throw Error('Load the original living Miner at the face before recovery');
 for(const [x,y,z] of [[0,0,0],...neighbors]){
  const near=read({x:b.at.x+x,y:b.at.y+y,z:b.at.z+z});
  if(!near||near.isWaterlogged||near.isLiquid||unstable.test(near.typeId)||near.getComponent?.("minecraft:inventory"))
   throw Error('Restore the dry loaded mine face before recovery');
 }
}
