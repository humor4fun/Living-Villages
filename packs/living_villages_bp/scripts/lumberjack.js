import {TREE_LOGS,SOIL,encodeTreeJob,decodeTreeJob,key} from "./trees.js";
import {farmerHoused} from "./farmer-plan.js";
import {stumpBlock} from "./stumps.js";

function available(v){
 if(v.pending||v.clearing&&!["clear","cancelled"].includes(v.clearing.state))
  throw Error("Finish or cancel the Builder’s commissioned survey before forestry");
}

const axe=item=>/^minecraft:(wooden|stone|iron|golden|diamond|netherite)_axe$/.test(item.typeId);
const shift=(p,x,y,z)=>({x:p.x+x,y:p.y+y,z:p.z+z});
const requireSpace=(inv,count)=>{
 let free=0;
 for(let i=0;i<inv.size;i++)if(!inv.getItem(i))free++;
 if(free<count)throw Error("Free more empty slots for the entire tree and its native drops");
};

// An order authorizes one isolated, grounded trunk. An empty outer ring proves
// the survey didn't stop partway through the crown or a neighbouring structure.
export function surveyTimber(api,job,root){
 const {read,protect,placedAt}=api;
 const soil=read(shift(root,0,-1,0)),type=read(root)?.typeId;
 if(!TREE_LOGS.has(type)||!SOIL.has(soil?.typeId)||soil.isWaterlogged||protect(soil.location,job.id)||placedAt(soil.location))
  throw Error("Mark the lowest natural log on dry soil outside construction");
 const species=type.slice(10,-4),logs=[],leaves=[];
 if(["dark_oak","pale_oak","mangrove"].includes(species))throw Error("Large and wet stands need manual forestry");
 for(let y=0;y<=9;y++)for(let x=-3;x<=3;x++)for(let z=-3;z<=3;z++){
  const at=shift(root,x,y,z),b=read(at);
  if(!b)throw Error("Load the entire marked tree");
  if(b.isAir)continue;
  if(b.isWaterlogged||b.getComponent?.("minecraft:inventory")||protect(at,job.id)||placedAt(at))
   throw Error("Protected, built or wet tree. Check the construction survey and player timber");
  const states=b.permutation.getAllStates(),entry={location:at,typeId:b.typeId,states};
  if(!x&&!z&&y===logs.length&&y<9&&b.typeId===type&&(!states.pillar_axis||states.pillar_axis==="y"))logs.push(entry);
  else if(y>0&&y<9&&Math.abs(x)<3&&Math.abs(z)<3&&b.typeId==="minecraft:"+species+"_leaves"&&!states.persistent_bit)leaves.push(entry);
  else throw Error("Tree has an attachment, neighbouring build or oversized crown");
 }
 if(logs.length<2||leaves.length<4||logs.length+leaves.length>80||
    leaves.some(b=>b.location.y>root.y+logs.length+1))throw Error("Choose a compact natural tree with a complete crown");
 // Count only a connected crown supported by this trunk. A separate
 // floating island of similar leaves is still someone else's work.
 const connected=new Set(logs.map(e=>key(e.location)));
 const links=[[1,0,0],[-1,0,0],[0,1,0],[0,-1,0],[0,0,1],[0,0,-1]];
 for(let depth=0;depth<6;depth++){
  const layer=leaves.filter(e=>!connected.has(key(e.location))&&
   links.some(delta=>connected.has(key(shift(e.location,...delta)))));
  if(!layer.length)break;
  for(const e of layer)connected.add(key(e.location));
 }
 if(connected.size!==leaves.length+logs.length)throw Error("Preserving detached or neighbouring foliage");
 const stand=shift(root,-1,0,0);
 if(!read(stand)?.isAir||!read(shift(stand,0,1,0))?.isAir||!SOIL.has(read(shift(stand,0,-1,0))?.typeId))
  throw Error("Leave a supported two-block approach just west of the trunk");
 const entries=[...leaves,...logs.reverse()];
 return {kind:"tree",assigned:true,root,stand,species,cursor:0,soil:soil.typeId,tree:encodeTreeJob(entries,root)};
}

export function createTimber(api){
 const {stores,read,go,put,stepBudget,world,ItemStack}=api;
 function assignTree(job,v,root){
  available(v);
  if(job.role!=="lumberjack"||job.upgradePlan||job.haul||job.task||job.pending||job.timberDelivery||job.renewal)throw Error("Choose an idle Lumberjack or clear the old work order");
  if(!root||job.role!==v.residents.find(r=>r.id===job.id)?.role||!job.store||Math.hypot(root.x-v.center.x,root.z-v.center.z)>96)throw Error("Link personal timber storage and mark a tree within 96 blocks");
  for(const other of api.records.values())if(other.task?.kind==="tree"&&key(other.task.root)===key(root))
   throw Error("Another crew has this tree");
  put({...job,task:surveyTimber(api,job,root)});
 }
 function deliver(job,actor,now){
  const bag=stores.container({entity:job.id}),target=stores.container(job.store);
  for(let i=0;i<bag.size;i++){
   const item=bag.getItem(i);
   if(!item||!job.timberDelivery.includes(item.typeId))continue;
   if(!go(job,actor,api.approach(job.store),now))return;
   stores.plan([job.store],{},[item]);
   for(let slot=0;slot<target.size;slot++)if(!target.getItem(slot)){
    stepBudget();
    // A single native stack transfer is its own receipt on reload.
    // There is no second slot write or replay of saved item counts.
    bag.moveItem(i,slot,target);
    return;
   }
   throw Error("Empty a timber store slot. Remaining cargo stays in the pack");
  }
  put({...job,timberDelivery:null});
 }
 function lumber(job,v,actor,now){
  if(job.pending)throw Error("Restore the original native work site and finish the retained batch");
  if(!actor?.isValid||actor.getComponent("minecraft:health")?.currentValue<=0||!farmerHoused(v,job.id,read))
   throw Error("Restore the assigned Lumberjack bed and load the living worker");
  if(!job.store||!api.sourceAddresses(job).some(p=>!p.entity&&key(p)===key(job.store)))throw Error("Link a separate timber chest or barrel");
  if(job.timberDelivery)return deliver(job,actor,now);
  available(v);
  if(job.renewal)throw Error("Remove the stump at "+key(job.renewal.root)+" and give the Arborist one "+job.renewal.species+" sapling");
  if(job.task?.kind!=="tree"||job.task.assigned!==true)throw Error("Clear any old survey, then mark one natural tree through the Mayor");
  const t=job.task;
  if(!t.root||!t.stand||!Number.isSafeInteger(t.root.x)||!Number.isSafeInteger(t.root.z)||
     Math.hypot(t.root.x-v.center.x,t.root.z-v.center.z)>96||key(t.stand)!==key(shift(t.root,-1,0,0)))
   throw Error("Invalid forest coordinates; clear the order before travel");
  if(!go(job,actor,t.stand,now))return;
  if(Math.hypot(actor.location.x-t.root.x-.5,actor.location.y-t.root.y,actor.location.z-t.root.z-.5)>3)
   throw Error("Clear a safe route to the marked trunk");
  api.approach(job.store);
  const current=surveyTimber(api,job,t.root);
  if(JSON.stringify(current)!==JSON.stringify(t))throw Error("Tree changed. Clear this order and review the site again");
  const bag=[{entity:job.id}],tool=stores.plan(bag,{},[],axe).equipment;
  const outputs=[],blocks=[];
  for(const entry of decodeTreeJob(t.tree)){
   const at=entry.location,b=read(at),root=key(at)===key(t.root);
   if(!root){
    const loot=world.getLootTableManager().generateLootFromBlock(b,tool);
    if(!loot||TREE_LOGS.has(b.typeId)&&!loot.some(i=>i.typeId===b.typeId))throw Error("Native timber loot unavailable; tree preserved");
    outputs.push(...loot);
    if(b.typeId.endsWith("_leaves")&&!loot.some(i=>i.typeId===b.typeId))outputs.push(new ItemStack(b.typeId,1));
   }
   blocks.push({at,before:{type:b.typeId,states:entry.states},after:{type:root?stumpBlock(b.typeId):"minecraft:air",states:{}}});
  }
  const plan=stores.plan(bag,{},outputs,axe);
  if(plan.slots.length>27)throw Error("Too many distinct timber drops for one native batch");
  stores.plan([job.store],{},outputs);
  // The native custody carrier returns whole stacks into EMPTY slots, even
  // when a slot can be merged by the ordinary stock planner.
  const credits=plan.candidates.filter(Boolean).length;
  // Each input is restored as an entire stack. Don't trap unrelated partial
  // stacks in a delivery just because they share an output item type.
  const cargoIds=[...new Set(outputs.map(i=>i.typeId))];
  const inv=stores.container(bag[0]);
  for(let slot=0;slot<inv.size;slot++)if(cargoIds.includes(inv.getItem(slot)?.typeId))
   throw Error("Unload existing timber and leaf drops before starting a new order");
  requireSpace(stores.container(bag[0]),credits-plan.slots.filter(c=>c.before).length);
  requireSpace(stores.container(job.store),credits);
  stepBudget();
  stores.commit(job,{...plan,blocks,conservative:true,next:{task:null,
   timberDelivery:cargoIds,renewal:{root:t.root,species:t.species}}});
 }
 function renew(job,v,actor,now){
  const owner=[...(api.records?.values()??[])].find(j=>j.village===v.id&&j.role==="lumberjack"&&j.renewal&&!j.pending);
  if(!owner)return false;
  if(!v.residents.some(r=>r.id===owner.id&&r.role==="lumberjack"))return false;
  const {root,species}=owner.renewal,sapling="minecraft:"+species+"_sapling";
  const b=read(root);
  if(b?.typeId===sapling){
   put({...owner,renewal:null});
   return true;
  }
  if(!b?.isAir)throw Error("Arborist request: remove the stump by hand and leave the original planting spot empty");
  available(v);
  if(!job.store||!api.sourceAddresses(job).some(p=>!p.entity&&key(p)===key(job.store))||!farmerHoused(v,job.id,read))throw Error("Link Arborist storage and restore the assigned bed");
  if(!go(job,actor,shift(root,-1,0,0),now))return true;
  if(Math.hypot(actor.location.x-root.x-.5,actor.location.y-root.y,actor.location.z-root.z-.5)>3)
   throw Error("Approach the original root before planting");
  if(api.protect(root,job.id)||api.placedAt(root)||!SOIL.has(read(shift(root,0,-1,0))?.typeId))
   throw Error("Replanting site protected or soil missing");
  for(let y=1;y<=4;y++)if(!read(shift(root,0,y,0))?.isAir)throw Error("Replanting needs clear space");
  const plan=stores.plan([{entity:job.id}],{[sapling]:1});
  stepBudget();
  stores.commit(job,{...plan,conservative:true,blocks:[{at:root,before:{type:b.typeId,states:b.permutation.getAllStates()},after:{type:sapling,states:{}}}]});
  // A recovered planting remains visible on the next turn, so a
  // missing acknowledgement cannot collect a second sapling.
  if(read(root)?.typeId===sapling)put({...owner,renewal:null});
  return true;
 }
 return {assignTree,lumber,renew};
}
