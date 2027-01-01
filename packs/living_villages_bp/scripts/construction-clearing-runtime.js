import {createBedrockClearingBackend,clearingStanding,clearingToolAllowed,clearingOccupiedSupport} from './construction-clearing-native.js';
import {inspectTree,TREE_LOGS} from './trees.js';
import {canonical,clearingFaceImage,clearingBinding,newClearing,approveClearing,cancelClearing,clearingStep,validateClearing,CLEARING_LIMIT} from './construction-clearing.js';

const terrain=new Set(['stone','granite','diorite','andesite','deepslate','tuff','calcite','dirt','coarse_dirt','rooted_dirt','grass_block','podzol','mycelium','mud','sand','red_sand','gravel','sandstone','red_sandstone','terracotta','moss_block'].map(s=>'minecraft:'+s));
export function terrainTool(type){
 if(!terrain.has(type)&&!/^minecraft:(?:deepslate_)?(?:coal|iron|copper|gold|redstone|emerald|lapis|diamond)_ore$/.test(type))return null;
 return /(?:dirt|grass_block|podzol|mycelium|mud|sand|gravel|moss_block)$/.test(type)?'shovel':'pickaxe';
}
export const clearingWorkerIdle=job=>!!job&&!['pending','timberDelivery','renewRoot','renewal','birth','haul','surveyActive','surveyDelivery','surveyUpdate','infraReceipt','upgradePlan'].some(k=>job[k])&&!job.task?.assigned&&!job.task?.excavation;
// Finite local frontier search; no terrain changes, teleports or guessed paths.
export function clearingApproach(actor,cell,read,protectedAt){
 const eyeOffset=actor.getHeadLocation().y-actor.location.y,candidates=[];
 for(let dx=-2;dx<=2;dx++)for(let dz=-2;dz<=2;dz++)for(let dy=-2;dy<=1;dy++){
  const at={x:cell.at.x+dx,y:cell.at.y+dy,z:cell.at.z+dz},pose={x:at.x+.5,y:at.y,z:at.z+.5};
  if(protectedAt(at)||!clearingStanding({location:pose},read,cell.at)||Math.hypot(pose.x-cell.at.x,pose.y-cell.at.y,pose.z-cell.at.z)>3.2)continue;
  const eye={...pose,y:pose.y+eyeOffset},target={x:cell.at.x+.5,y:cell.at.y+.5,z:cell.at.z+.5},distance=Math.hypot(target.x-eye.x,target.y-eye.y,target.z-eye.z);
  if(!distance||distance>3.5)continue;
  const hit=actor.dimension.getBlockFromRay(eye,{x:(target.x-eye.x)/distance,y:(target.y-eye.y)/distance,z:(target.z-eye.z)/distance},{maxDistance:3.5,includeLiquidBlocks:true});
  if(!hit||canonical(hit.block.location)!==canonical(cell.at))continue;
  candidates.push(at);
 }
 candidates.sort((a,b)=>Math.hypot(a.x+.5-actor.location.x,a.y-actor.location.y,a.z+.5-actor.location.z)-Math.hypot(b.x+.5-actor.location.x,b.y-actor.location.y,b.z+.5-actor.location.z));
 return candidates[0]??null;
}
export function* surveyClearing({plan,origin,read,protectedAt,placedAt}){
 const cells=new Map(),deferred=[];
 const add=(at,b,kind,tool)=>{
  const key=`${at.x},${at.y},${at.z}`;
  if(cells.has(key))return;
  if(protectedAt(at)||placedAt(at)||b.hasInventory||b.waterlogged||b.liquid||at.y<=-64)throw Error(`Protected, wet or unsafe work face at ${key}`);
  cells.set(key,{at:{...at},before:clearingFaceImage(b,kind),kind,tool});
 };
 let count=0;
 for(const cell of plan.blocks){
  if(++count%32===0)yield;
  if(cell.y<=0)continue; // Preserve the commissioned supporting floor.
  const at={x:origin.x+cell.x,y:origin.y+cell.y,z:origin.z+cell.z},b=read(at);
  if(!b)throw Error('Clearing survey crosses unloaded terrain');
  if(b.typeId==='minecraft:air')continue;
  if(protectedAt(at)||placedAt(at))throw Error(`Protected player/build face at ${at.x}, ${at.y}, ${at.z}`);
  if(['minecraft:short_grass','minecraft:tall_grass','minecraft:fern','minecraft:snow_layer','minecraft:dandelion','minecraft:poppy'].includes(b.typeId))continue;
  if(TREE_LOGS.has(b.typeId)){
   if(cells.has(`${at.x},${at.y},${at.z}`))continue;
   const tree=yield* inspectTree(read,at,{protectedAt,placedAt});
   if(!tree)throw Error('Unrecognized/protected tree; preserve it and inspect the plot');
   // Attachments and the complete recognized canopy are explicitly part of approval.
   for(const group of [tree.attachments,tree.leaves,tree.logs])for(const entry of [...group].sort((a,b)=>b.location.y-a.location.y))add(entry.location,entry,'tree','axe');
  }else{
   const tool=terrainTool(b.typeId);
   if(!tool){
    if(b.typeId.endsWith('_leaves')||['minecraft:azalea_leaves_flowered','minecraft:cocoa','minecraft:vine','minecraft:mangrove_propagule','minecraft:mangrove_roots','minecraft:muddy_mangrove_roots'].includes(b.typeId)){
     deferred.push({at,b});
    }else throw Error(`Preserve unsupported block ${b.typeId} at ${at.x}, ${at.y}, ${at.z}`);
   }else add(at,b,'terrain',tool);
  }
 }
 for(const {at,b} of deferred){if(++count%32===0)yield;const c=cells.get(`${at.x},${at.y},${at.z}`);if(!c||c.before!==clearingFaceImage(b,'tree'))throw Error('Unrecognized or changed tree canopy/attachment; preserve it and review the full tree');}
 return [...cells.values()];
}

// This UUID binds a scheduling order, never issuance or item ownership authority.
const uuid=()=> 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g,c=>{const n=Math.floor(Math.random()*16);return(c==='x'?n:(n&3)|8).toString(16);});
export function createClearingControls({world,save,read,protectedAt,placedAt,entity,getStores=()=>[],isClear,staffAvailable=()=>true,canAttest=()=>true}){
 const villages=new Map();
 const native=createBedrockClearingBackend({world,commitImmediately:true,entity:id=>world.getEntity?.(id)??entity(id),block:at=>world.getDimension('overworld').getBlock(at),
  output(o,a){for(const at of getStores(villages.get(o.village)?.v)){if(Math.hypot(a.location.x-at.x,a.location.y-at.y,a.location.z-at.z)>8)continue;const container=world.getDimension('overworld').getBlock(at)?.getComponent('minecraft:inventory')?.container;if(container)return {container,at};}throw Error('Load the original registered reachable native output');},
  authorize(o,c,a){const context=villages.get(o.village),v=context?.v;if(!v||v.pending||clearingBinding(context.project,context.plan,context.project.site)!==o.binding||v.clearing?.id!==o.id||v.clearing.cursor!==o.cursor||canonical(v.clearing.cells[o.cursor])!==canonical(c))throw Error('Frozen order authority changed');if(clearingOccupiedSupport(a.dimension,c.at))throw Error('Move living occupants off the approved support');safeNeighbors(v,c.at);if(!confirmed(o,c))throw Error('Confirm this exact natural source before harvest');const role=c.kind==='tree'?'lumberjack':'miner';if(!v?.residents.some(r=>entity(r.id)?.id===a.id&&r.role===role&&staffAvailable(v,r.id))||protectedAt(c.at,v)||placedAt(c.at))throw Error('Worker/protected face authority changed');if(Math.hypot(a.location.x-c.at.x,a.location.y-c.at.y,a.location.z-c.at.z)>3.2)throw Error('Reach the exact approved face');const feet={x:Math.floor(a.location.x),y:Math.floor(a.location.y),z:Math.floor(a.location.z)};if(!clearingStanding(a,read,c.at)||c.at.y<=-64)throw Error('Restore dry supported approach');if(c.at.x===feet.x&&c.at.z===feet.z&&c.at.y<=feet.y)throw Error('Preserve occupied support');if(read(c.at)?.hasInventory||read(c.at)?.liquid||read(c.at)?.waterlogged)throw Error('Preserve inventories/liquids');}});
 function safeNeighbors(v,at){
  for(const [x,y,z]of [[1,0,0],[-1,0,0],[0,1,0],[0,-1,0],[0,0,1],[0,0,-1]]){
   const p={x:at.x+x,y:at.y+y,z:at.z+z},b=read(p);
   if(!b||b.liquid||b.waterlogged||/^minecraft:(?:flowing_)?(?:water|lava)$/.test(b.typeId))throw Error('Load dry safe neighbors before clearing this source');
   if(y===1&&(placedAt(p)||protectedAt(p,v)||/_(?:concrete_powder|anvil)$/.test(b.typeId)||['minecraft:sand','minecraft:red_sand','minecraft:gravel','minecraft:anvil'].includes(b.typeId)))throw Error('Preserve the protected or falling block above this source');
  }
 }
 function confirmed(o,c){const a=o.naturalConfirmations?.[key(c.at)];return !!a&&a.order===o.id&&a.binding===o.binding&&a.batch===(o.batch??0)&&a.before===c.before&&typeof a.player==='string';}
 const finalChecks=new Map(),key=p=>`${p.x},${p.y},${p.z}`;
 function invalidate(at){for(const task of finalChecks.values())if(task.checked.has(key(at)))task.invalid=true;}
 function check(v,o,plan,site){
  let task=finalChecks.get(o.id);
  if(!task||task.invalid){task={checked:new Set(),invalid:false};const result=isClear(v,plan,site,p=>task.checked.add(key(p)));if(!result||typeof result.next!=='function')return result;task.iterator=result;finalChecks.set(o.id,task);}
  const result=task.iterator.next();if(!result.done)return undefined;finalChecks.delete(o.id);return result.value;
 }
 function put(v,order){
  validateClearing(order);const previous=v.clearing;v.clearing=order;
  try{save();}catch(error){if(previous===undefined)delete v.clearing;else v.clearing=previous;throw error;}
  if(['cancelled','clear'].includes(order.state))finalChecks.delete(order.id);
  return order;
 }
 return {
  invalidate,
  attest(v,project,plan,player,expected){
   const o=validateClearing(v.clearing),c=o.cells[o.cursor];
   if(!c||o.operation||o.cancel||!['review','approved','pending'].includes(o.state)||v.pending||!project?.site||clearingBinding(project,plan,project.site)!==o.binding||canonical(expected)!==canonical(c))throw Error('Review the unchanged exact source before confirmation');
   const authenticated=world.getAllPlayers().find(p=>p.id===player?.id&&p.isValid&&p.typeId==='minecraft:player');
   if(!authenticated||!canAttest(v,authenticated)||authenticated.dimension.id!=='minecraft:overworld'||Math.hypot(authenticated.location.x-c.at.x,authenticated.location.y-c.at.y,authenticated.location.z-c.at.z)>16)throw Error('The confirming player must inspect this source in person');
   safeNeighbors(v,c.at);const b=read(c.at);if(!b||clearingFaceImage(b,c.kind)!==c.before||protectedAt(c.at,v)||placedAt(c.at)||b.hasInventory||b.liquid||b.waterlogged||clearingOccupiedSupport(authenticated.dimension,c.at))throw Error('Changed, placed, occupied or protected source cannot be confirmed');
   return put(v,{...o,naturalConfirmations:{...o.naturalConfirmations,[key(c.at)]:{order:o.id,binding:o.binding,batch:o.batch??0,before:c.before,player:authenticated.id}},reason:'Exact natural source confirmed; assign equipped crew and keep its approach and storage loaded'});
  },
  walk(v,r,actor,job,now,navigation){
   const o=v.clearing;if(!native.verified||!o||['review','clear','cancelled'].includes(o.state)||o.crew?.[r.role]!==r.id)return false;
   if(!clearingWorkerIdle(job)){navigation.release(r.id);return true;}
   const cell=o.cells[o.cursor];if(!cell||o.operation||cell.kind!==(r.role==='lumberjack'?'tree':'terrain')){navigation.release(r.id);return true;}
   const target=clearingApproach(actor,cell,read,p=>protectedAt(p,v)||placedAt(p));
   if(!target){navigation.release(r.id);return true;}
   navigation.go(job,actor,target,now);return true;
  },
  review:function*(v,project,plan){
   if(v.pending||!project?.site)throw Error('Finish a frozen plot survey before reviewing clearing');
   if(v.clearing&&!['cancelled','clear'].includes(validateClearing(v.clearing).state))return v.clearing;
   // A review can yield across many ticks. Bind the commissioned inputs before
   // its first read, rather than attaching a later design to earlier preimages.
   const previous=v.clearing,binding=clearingBinding(project,plan,project.site);
   const frozenPlan=JSON.parse(canonical(plan)),origin={...project.site};
   const cells=yield* surveyClearing({plan:frozenPlan,origin,read,protectedAt:p=>protectedAt(p,v),placedAt});
   if(v.pending||v.clearing!==previous||!project.site||binding!==clearingBinding(project,plan,project.site))
    throw Error('Construction or clearing approval changed during review; keep the current order and review again');
   const order=newClearing({id:uuid(),village:v.id,binding,origin,cells});
   return put(v,order);
  },
  approve(v,staff,role){return put(v,approveClearing(v.clearing,staff,role));},
  cancel(v){return put(v,cancelClearing(v.clearing));},
  step(v,project,plan){
   if(!v.clearing)return;villages.set(v.id,{v,project,plan});
   return clearingStep(v.clearing,{binding:project?.site?clearingBinding(project,plan,project.site):'',
    backend:native,
    clear:o=>check(v,o,plan,project.site),put:o=>put(v,o),ready(o,cell){
     const role=cell.kind==='tree'?'lumberjack':'miner',staff=o.crew?.[role]??(o.role===role?o.staff:null);
     const r=v.residents.find(r=>r.id===staff),actor=entity(staff);
     if(!r||r.role!==role||!actor?.isValid||!staffAvailable(v,staff))throw Error(`Assign a living loaded ${role}; current staff is absent or reassigned`);
     if(actor.dimension?.id!=='minecraft:overworld'||Math.hypot(actor.location.x-cell.at.x,actor.location.y-cell.at.y,actor.location.z-cell.at.z)>3.2)throw Error('Worker must reach the loaded clearing face by a safe walking route: '+JSON.stringify({cursor:o.cursor,pose:actor.location,face:cell.at}));
     const feet={x:Math.floor(actor.location.x),y:Math.floor(actor.location.y),z:Math.floor(actor.location.z)};
     if(!clearingStanding(actor,read,cell.at))throw Error('Provide a supported standing space and two blocks of headroom');
     const current=read(cell.at);
     const observed=current?clearingFaceImage(current,cell.kind):null,protectedFace=protectedAt(cell.at,v),placedFace=placedAt(cell.at);
     if(!current||observed!==cell.before||protectedFace||placedFace)throw Error('Frozen face is unloaded, protected or changed; cancel and review without overwriting edits: '+JSON.stringify({cursor:o.cursor,at:cell.at,expected:cell.before,observed,protected:!!protectedFace,placed:!!placedFace}));
     safeNeighbors(v,cell.at);if(!confirmed(o,cell))throw Error('Inspect and separately confirm this exact natural terrain/tree source; unknown history is not automatically trusted');
     const pack=actor.getComponent('minecraft:inventory')?.container;
     let tool=false;for(let slot=0;slot<(pack?.size??0);slot++){
      const item=pack.getItem(slot),wear=item?.getComponent('minecraft:durability');
      if(clearingToolAllowed(item,cell)&&(!wear||wear.damage<wear.maxDurability))tool=true;
     }
     if(!tool)throw Error(`Supply a real intact ${cell.tool} in the assigned worker pack`);
     let capacity=false;
     for(const at of getStores(v)){
      const store=read(at)?.container;
      if(store&&Math.hypot(actor.location.x-at.x,actor.location.y-at.y,actor.location.z-at.z)<=8)for(let slot=0;slot<store.size;slot++)if(!store.getItem(slot))capacity=true;
     }
     if(!capacity)throw Error('Link a loaded reachable real output store with empty capacity before harvesting');
    }});
  },
  recordPlacement(at){
   invalidate(at);
   const name=`living_villages:clearing_placed_${Math.floor(at.x/16)}_${Math.floor(at.y/16)}_${Math.floor(at.z/16)}`;
   const n=((at.y%16+16)%16)*256+((at.z%16+16)%16)*16+(at.x%16+16)%16,offset=Math.floor(n/4);
   let raw=world.getDynamicProperty(name)??'';
   if(typeof raw!=='string'||raw.length>1024||/[^0-9a-f]/.test(raw))throw Error('Invalid placement provenance; clearing must wait');
   raw=raw.padEnd(offset+1,'0');const nibble=parseInt(raw[offset],16)|(1<<(n%4));
   world.setDynamicProperty(name,raw.slice(0,offset)+nibble.toString(16)+raw.slice(offset+1));
  },
  placed(at){
   const raw=world.getDynamicProperty(`living_villages:clearing_placed_${Math.floor(at.x/16)}_${Math.floor(at.y/16)}_${Math.floor(at.z/16)}`);
   if(raw===undefined)return false;
   if(typeof raw!=='string'||raw.length>1024||/[^0-9a-f]/.test(raw))return true;
   const n=((at.y%16+16)%16)*256+((at.z%16+16)%16)*16+(at.x%16+16)%16;
   return !!(parseInt(raw[Math.floor(n/4)]??'0',16)&(1<<(n%4)));
  }
 };
}
