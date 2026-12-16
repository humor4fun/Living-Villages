// Opt-in disposable native-world probe; NEVER imported by the shipped pack.
// Requires manager admission before execution. No native results are asserted.
// /scriptevent living_villages:moat_probe aba command|permutation
// /scriptevent living_villages:moat_probe capacity water|lava
// /scriptevent living_villages:moat_probe watch 80  (manual bucket/flow/piston/mixing)
// /scriptevent living_villages:moat_probe checkpoint label|compare
// /scriptevent living_villages:moat_probe stop
import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {observeVessel,probeNativeVesselCapacity} from './moat-capacity-fixture.js';
const checkpointKey='living_villages:moat_probe:last';
let active;
const emit=(player,value)=>{const line=JSON.stringify(value);console.warn('[moat-native-probe] '+line);if(player.isValid)player.sendMessage('Moat native observation logged: '+(value.probe??value.kind??'record')+'; not a durability/ownership certification.');};
const point=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
const snapshot=(dimension,at)=>{try{const block=dimension.getBlock(at);return block?{at,typeId:block.typeId,states:block.permutation.getAllStates()}:{at,unloaded:true};}catch(error){return {at,error:String(error)};}};
const safeItem=item=>{try{return observeVessel(item);}catch(error){return {observationError:String(error)};}};
function cells(player){const p=point(player.location);p.x+=2;return [p,...[[1,0,0],[-1,0,0],[0,1,0],[0,-1,0],[0,0,1],[0,0,-1]].map(([x,y,z])=>({x:p.x+x,y:p.y+y,z:p.z+z}))];}
function inventory(player,mode){
 const container=player.getComponent('minecraft:inventory')?.container;if(!container)throw Error('Native player inventory unavailable');
 const result=[];for(let i=0;i<container.size;i++){const item=container.getItem(i);if(item?.typeId===`minecraft:${mode}_bucket`&&item.amount===1)result.push(item);}
 return result;
}
function observedContainer(container){
 const contents=[];
 for(let i=0;i<container.size;i++){const item=container.getItem(i);if(item)contents.push({slot:i,observable:safeItem(item)});}
 return {size:container.size,weight:container.weight,weightLimit:container.containerRules?.weightLimit??null,contents};
}
function observedStores(player){
 return cells(player).flatMap(at=>{try{const container=player.dimension.getBlock(at)?.getComponent('minecraft:inventory')?.container;
  return container?[{at,inventory:observedContainer(container)}]:[];}catch(error){return [{at,observationError:String(error)}];}});
}
function observedPlayerStorage(player){
 const container=player.getComponent('minecraft:inventory')?.container;if(!container)return [];
 const result=[];for(let i=0;i<container.size;i++){const item=container.getItem(i);const inside=item?.getComponent('minecraft:inventory')?.container;
  if(inside)result.push({slot:i,item:safeItem(item),inside:observedContainer(inside)});}
 return result;
}
function stop(){
 if(!active)return;const s=active;active=undefined;
 for(const [signal,callback] of s.subscriptions)signal.unsubscribe(callback);
 if(Number.isInteger(s.poll))system.clearRun(s.poll);if(Number.isInteger(s.timeout))system.clearRun(s.timeout);
 emit(s.player,{probe:s.label,status:'OBSERVED_ONLY',startedTick:s.started,endedTick:system.currentTick,
  events:s.events,truncated:s.truncated,counts:s.counts,observations:s.observations,
  scope:'Only declared events and these seven sampled cells; absence is not proof of universal mutation coverage or independent crash ordering'});
}
function watch(player,label,ticks=80){
 if(active)throw Error('A native probe is already watching; use stop first');
 const dimension=player.dimension,targets=cells(player),s={player,label,started:system.currentTick,events:[],counts:{},observations:[],subscriptions:[],truncated:false};
 active=s;
 const record=(kind,event)=>{
  try{
   if(event.player&&event.player.id!==player.id)return;
   if(event.source?.typeId==='minecraft:player'&&event.source.id!==player.id)return;
   if(event.dimension&&event.dimension.id!==dimension.id)return;
   if(event.block&&event.block.dimension.id!==dimension.id)return;
   if(event.block&&Math.max(...['x','y','z'].map(k=>Math.abs(event.block.location[k]-targets[0][k])))>8)return;
   s.counts[kind]=(s.counts[kind]??0)+1;
   if(s.events.length>=200){s.truncated=true;return;}
   const row={kind,tick:system.currentTick};
   if(event.block)row.block=snapshot(dimension,point(event.block.location));
   for(const field of ['blockFace','isFirstEvent','slot','isExpanding','inventoryType'])if(event[field]!==undefined)row[field]=event[field];
   if('beforeItemStack' in event)row.beforeItem=safeItem(event.beforeItemStack);
   if('itemStack' in event)row.item=safeItem(event.itemStack);
   if('itemStackBeforeBreak' in event)row.beforeBreakItem=safeItem(event.itemStackBeforeBreak);
   if('itemStackAfterBreak' in event)row.afterBreakItem=safeItem(event.itemStackAfterBreak);
   if(event.brokenBlockPermutation)row.brokenPermutation={typeId:event.brokenBlockPermutation.type.id,states:event.brokenBlockPermutation.getAllStates()};
   if(event.getImpactedBlocks)row.impacted=event.getImpactedBlocks().slice(0,30).map(b=>point(b.location));
   if(event.piston)row.attached=event.piston.getAttachedBlocksLocations().slice(0,30);
   s.events.push(row);
  }catch(error){s.truncated=true;s.events.push({kind,observationError:String(error)});}
 };
 for(const [phase,names] of [[world.beforeEvents,['playerInteractWithBlock','playerBreakBlock','explosion','itemUse']],
   [world.afterEvents,['playerInteractWithBlock','playerBreakBlock','playerPlaceBlock','playerInventoryItemChange','explosion','blockExplode','pistonActivate']]])for(const name of names){
  const signal=phase[name];if(!signal?.subscribe)continue;
  const callback=event=>record((phase===world.beforeEvents?'before.':'after.')+name,event);signal.subscribe(callback);s.subscriptions.push([signal,callback]);
 }
 s.poll=system.runInterval(()=>{
  if(s.observations.length<100)s.observations.push({tick:system.currentTick,blocks:targets.map(at=>snapshot(dimension,at))});else s.truncated=true;
 },2);
 s.timeout=system.runTimeout(stop,ticks);
 return s;
}
system.afterEvents.scriptEventReceive.subscribe(e=>{
 if(e.id!=='living_villages:moat_probe'||!e.sourceEntity)return;
 const player=e.sourceEntity,dimension=player.dimension,[action='aba',argument='command']=(e.message??'').trim().split(/\s+/);
 try{
  if(action==='stop'){stop();return;}
  if(action==='capacity'){
   const mode=argument==='lava'?'lava':'water',samples=inventory(player,mode).slice(0,2);
   if(samples.length!==2)throw Error('Bring two actual filled '+mode+' buckets; they remain in your inventory');
   emit(player,{probe:'native-bundle-capacity-'+mode,...probeNativeVesselCapacity(samples,()=>new ItemStack('minecraft:bundle',1))});return;
  }
  if(action==='checkpoint'){
   const current={dimension:dimension.id,blocks:cells(player).map(at=>snapshot(dimension,at)),water:inventory(player,'water').slice(0,4).map(safeItem),lava:inventory(player,'lava').slice(0,4).map(safeItem),stores:observedStores(player),playerStorage:observedPlayerStorage(player)};
   if(argument==='compare'){
    const raw=world.getDynamicProperty(checkpointKey);emit(player,{probe:'ordinary-reload-checkpoint',previous:typeof raw==='string'?JSON.parse(raw):null,current,
     scope:'Manual ordinary save/reload observations only; no forced write acknowledgement or arbitrary backup mixing'});return;
   }
   const row={label:argument,tick:system.currentTick,current};const raw=JSON.stringify(row);
   if(raw.length>24000)throw Error('Checkpoint too large; use smaller sample metadata');
   world.setDynamicProperty(checkpointKey,raw);emit(player,{probe:'live-checkpoint-written',label:argument,
    scope:'Live property only. Manager must perform and record ordinary native save/reload; not a source/world commit proof'});return;
  }
  if(action==='watch'){const n=Number(argument);watch(player,'manual-bucket-flow-liner-piston-mixing',Number.isFinite(n)?Math.max(20,Math.min(200,n)):80);return;}
  if(action!=='aba')throw Error('Use aba, capacity, watch, checkpoint or stop');
  const at=cells(player)[0],block=dimension.getBlock(at);if(!block?.isAir)throw Error('The cell two blocks east must be empty');
  const prior=block.permutation,s=watch(player,'native-'+argument+'-water-ABA',4);
  try{
   block.setPermutation(BlockPermutation.resolve('minecraft:water'));
   const before=snapshot(dimension,at);
   if(argument==='permutation'){
    block.setPermutation(BlockPermutation.resolve('minecraft:air'));block.setPermutation(BlockPermutation.resolve('minecraft:water'));
   }else{
    dimension.runCommand(`setblock ${at.x} ${at.y} ${at.z} air`);dimension.runCommand(`setblock ${at.x} ${at.y} ${at.z} water`);
   }
   s.observations.push({phase:'immediate-ABA',before,after:snapshot(dimension,at)});
  }finally{block.setPermutation(prior);}
  // Keep subscriptions for four ticks, including deferred after-event delivery.
  // Immediate unsubscribe would incorrectly hide queued native observations.
 }catch(error){emit(player,{probe:'refused-or-error',error:String(error)});if(active?.player===player)stop();}
});
