import {world,system,ItemStack,BlockPermutation,Direction} from '@minecraft/server';
import {stageMoatVessels} from './moat-vessels.js';
import {movePrivateMoatVessel} from './moat-native-custody.js';
import {CONFIG} from './run-config.js';
import {loadFixtureArea,removeFixtureArea} from './fixture-area.js';
import {observeVessel,probeNativeVesselCapacity} from './moat-capacity-fixture.js';
let phase='initial',origin=0,active=false,finished=false,watchdog;
const identity=Object.fromEntries(['probe_uuid','source_head','source_tree','runtime_sha256','declared_module','stage'].map(k=>[k,CONFIG[k]]));
export function emit(kind,data={}){console.warn('[LV26] '+JSON.stringify({...identity,phase,tick:system.currentTick-origin,native_tick:system.currentTick,kind,...data}));}
export function required(object,name,signature){if(typeof object?.[name]!=='function')throw Error('UNSUPPORTED_REQUIRED_API '+signature);return {signature,type:typeof object[name],arity:object[name].length};}
export const idle=ticks=>new Promise(resolve=>system.runTimeout(resolve,ticks));
export function fatal(error){if(!finished){emit('FATAL',{error:String(error),unsupported_required:String(error).includes('UNSUPPORTED_REQUIRED_API')});finished=true;system.clearRun(watchdog);}}
export async function runCase(name,fn){
 emit('CASE_START',{case:name});
 const observation=await fn();
 emit('CASE_END',{case:name,status:'observed',observation});
}
export function end(){finished=true;system.clearRun(watchdog);emit('END',{status:'observed',scope:'Linux native BDS observations only; no physical-client or paid-backend acceptance'});}
const at=(x,y=81,z=8)=>({x,y,z}),key=p=>`${p.x},${p.y},${p.z}`;
const dim=()=>world.getDimension('overworld');
export const snapshot=p=>{try{const b=dim().getBlock(p);return b?{at:p,type:b.typeId,states:b.permutation.getAllStates()}:{at:p,unloaded:true};}catch(e){return {at:p,error:String(e)};}};
const set=(p,id,states={})=>{const b=dim().getBlock(p);if(!b)throw Error('Required fixture chunk unloaded '+key(p));b.setPermutation(BlockPermutation.resolve(id,states));};
export function vessel(mode,n){
 const item=new ItemStack(`minecraft:${mode}_bucket`,1);item.nameTag=`LV26 ${mode} original ${n}`;
 item.setLore(['Native original vessel',CONFIG.probe_uuid]);item.setDynamicProperty('lv26:original',CONFIG.probe_uuid+':'+mode+':'+n);return item;
}
export function observeEvents(){
 const events=[],subscriptions=[];let truncated=false;
 for(const [group,names] of [[world.beforeEvents,['playerInteractWithBlock','playerBreakBlock','explosion','itemUse']],
  [world.afterEvents,['playerInteractWithBlock','playerBreakBlock','playerPlaceBlock','playerInventoryItemChange','explosion','pistonActivate']]])for(const name of names){
  const signal=group[name];if(!signal?.subscribe)continue;
  const callback=e=>{if(events.length>=200){truncated=true;return;}try{
   const row={kind:(group===world.beforeEvents?'before.':'after.')+name,tick:system.currentTick-origin};
   if(e.block)row.block=snapshot(e.block.location);
   for(const k of ['blockFace','slot','isFirstEvent','isExpanding'])if(e[k]!==undefined)row[k]=e[k];
   for(const k of ['itemStack','beforeItemStack','itemStackBeforeBreak','itemStackAfterBreak'])if(e[k])row[k]=observeVessel(e[k]);
   if(e.brokenBlockPermutation)row.broken={type:e.brokenBlockPermutation.type.id,states:e.brokenBlockPermutation.getAllStates()};
   if(e.piston)row.attached=e.piston.getAttachedBlocksLocations();
   events.push(row);
  }catch(error){events.push({kind:name,observationError:String(error)});}};
  signal.subscribe(callback);subscriptions.push([signal,callback]);
 }
 return ()=>{for(const [signal,callback] of subscriptions)signal.unsubscribe(callback);if(truncated)throw Error('Event log truncated');return events;};
}
const fixtureContext=()=>({world,dimension:dim(),probe:CONFIG.probe_uuid,stage:CONFIG.stage});
async function load(loadPhase='initial'){
 return loadFixtureArea({...fixtureContext(),phase:loadPhase,idle});
}

function basin(n,x,z){
 const cells=Array.from({length:n},(_,i)=>at(x+i%10,81,z+Math.floor(i/10))),inside=new Set(cells.map(key));
 for(const p of cells){set(p,'minecraft:air');for(const [dx,dy,dz] of [[0,-1,0],[1,0,0],[-1,0,0],[0,0,1],[0,0,-1]]){
  const q={x:p.x+dx,y:p.y+dy,z:p.z+dz};if(!inside.has(key(q)))set(q,'minecraft:stone_bricks');
 }}
 return cells;
}
function store(p){set(p,'minecraft:barrel');const c=dim().getBlock(p).getComponent('minecraft:inventory')?.container;if(!c)throw Error('UNSUPPORTED_REQUIRED_API native block inventory');return c;}
async function capacityCases(){
 await runCase('capacity',()=>{
  const result={};for(const mode of ['water','lava']){
   const measured=probeNativeVesselCapacity([vessel(mode,0),vessel(mode,1)],()=>new ItemStack('minecraft:bundle',1));
   result[mode]=measured;
  }
  if(Object.values(result).some(x=>!x.sameStorage.available||x.independentPerVessel.some(y=>!y.available))){
   emit('OBS',{case:'capacity',measurement:result});throw Error('UNSUPPORTED_REQUIRED_API native storage-item inventory; observed capacity data retained');
  }
  return result;
 });
 await runCase('native_vessel_staging',()=>{
  const results=[];
  for(const mode of ['water','lava'])for(const cells of [1,20,21,40]){
   const originals=[vessel(mode,0),vessel(mode,1)],before=originals.map(observeVessel);
   const source={size:2,isValid:true,getItem:i=>originals[i]};
   try{
    const staged=stageMoatVessels(source,mode,cells,()=>new ItemStack('minecraft:bundle',1));
    results.push({mode,cells,cost:staged.cost,sourceBefore:before,sourceAfter:originals.map(observeVessel),
     privateStorage:staged.vessels.map(v=>({sourceSlot:v.sourceSlot,slot:v.slot,stored:observeVessel(v.storage.getComponent('minecraft:inventory').container.getItem(v.slot))})),
     scope:'Native private staging only; no public debit or world/refund authority'});
   }catch(error){results.push({mode,cells,error:String(error),sourceAfter:originals.map(observeVessel)});}
  }
  if(results.some(r=>r.error)){emit('OBS',{case:'native_vessel_staging',measurement:results});throw Error('Required native per-vessel staging failed; observed errors retained');}
  return results;
 });
}
async function nativeInitial(){
 await load();await capacityCases();
 for(const n of [1,20,21,40])await runCase('basin_'+n,async()=>{
  const cells=basin(n,4,n===1?4:n===20?12:n===21?20:28);set(cells[0],'minecraft:water');await idle(6);
  return {fillableCount:cells.length,waterCost:2,lavaCost:Math.ceil(n/20),cells:cells.map(snapshot),scope:'Native fluid fixture, not a charged managed fill'};
 });
 for(const mode of ['command','permutation'])await runCase('aba_'+mode,async()=>{
  const p=at(24);set(p,'minecraft:water');const before=snapshot(p),done=observeEvents();
  if(mode==='command'){dim().runCommand('setblock 24 81 8 air');dim().runCommand('setblock 24 81 8 water');}
  else{set(p,'minecraft:air');set(p,'minecraft:water');}
  const after=snapshot(p);await idle(4);return {before,after,events:done(),universalCoverageNotAssumed:true};
 });
 await runCase('flow_liner',async()=>{
  const cells=basin(1,28,8),p=cells[0],outside=at(29);set(p,'minecraft:water');set(outside,'minecraft:air');set({...outside,y:80},'minecraft:stone_bricks');
  const done=observeEvents();await idle(20);return {source:snapshot(p),outside:snapshot(outside),events:done()};
 });
 await runCase('two_sources',async()=>{
  const cells=basin(3,32,8);set(cells[0],'minecraft:water');set(cells[2],'minecraft:water');await idle(20);return cells.map(snapshot);
 });
 await runCase('collision',async()=>{
  const cells=basin(2,38,8),done=observeEvents();set(cells[0],'minecraft:water');set(cells[1],'minecraft:lava');await idle(40);return {cells:cells.map(snapshot),events:done()};
 });
 await runCase('piston',async()=>{
  const done=observeEvents();set(at(46),'minecraft:piston',{facing_direction:5});set(at(47),'minecraft:stone');set(at(48),'minecraft:water');set(at(45),'minecraft:redstone_block');await idle(20);
  return {cells:[45,46,47,48,49].map(x=>snapshot(at(x))),events:done()};
 });
 await runCase('unload_reload',async()=>{
  removeFixtureArea(fixtureContext());await idle(20);const unforced=snapshot(at(8));await load();
  return {unforced,reloaded:snapshot(at(8)),unloadObserved:!!unforced.unloaded,scope:'Actual engine may retain spawn/loaded chunks; no forced unloaded result'};
 });
 await runCase('checkpoint',()=>{
  const source=store(at(8,84,48)),escrow=store(at(12,84,48)),collector=store(at(16,84,48));
  required(source,'moveItem','Container.moveItem(sourceSlot,targetSlot,targetContainer):void');
  for(let n=0;n<2;n++){source.setItem(n,vessel('water',n));source.moveItem(n,n,escrow);}
  const saved={probe:CONFIG.probe_uuid,cells:[snapshot(at(8))],items:[0,1].map(i=>observeVessel(escrow.getItem(i))),stores:[at(8,84,48),at(12,84,48),at(16,84,48)]};
  if([0,1].some(i=>source.getItem(i)||collector.getItem(i)))throw Error('Fixture custody unexpected visible source/output');
  world.setDynamicProperty('lv26:checkpoint',JSON.stringify(saved));
  return {...saved,scope:'Actual native originals held in barrel; no empty vessels issued and no JSON refund/reconstruction'};
 });
}
async function custodyCheckpoint(){
 const fixtureArea=await load('initial');await runCase('native_custody_checkpoint',()=>{
  const sourceAt=at(8,84,48),escrowAt=at(40,84,48),collectorAt=at(8,84,8);
  const source=store(sourceAt),escrow=store(escrowAt),collector=store(collectorAt);
  const methods=[required(source,'moveItem','Container.moveItem(sourceSlot,targetSlot,targetContainer):void')];
  const originals=[],cases=[];let slot=0;
  for(const mode of ['water','lava'])for(const cells of [1,20,21,40]){
   const count=mode==='water'?2:Math.ceil(cells/20),slots=[];
   for(let n=0;n<count;n++){
    const item=vessel(mode,slot);source.setItem(slot,item);originals.push(observeVessel(item));slots.push(slot++);
   }cases.push({mode,cells,count,slots});
  }
  for(let i=0;i<slot;i++){
   const storage=new ItemStack('minecraft:bundle',1),bag=storage.getComponent('minecraft:inventory')?.container;
   if(!bag)throw Error('UNSUPPORTED_REQUIRED_API native bundle inventory');
   movePrivateMoatVessel(source,i,bag,0,originals[i].typeId==='minecraft:water_bucket'?'water':'lava');
   escrow.setItem(i,storage);
   if(source.getItem(i)||!bag.getItem(0))throw Error('Native move did not remove source/retain filled vessel');
  }
  const retained=Array.from({length:slot},(_,i)=>observeVessel(escrow.getItem(i)?.getComponent('minecraft:inventory')?.container?.getItem(0)));
  if(JSON.stringify(retained)!==JSON.stringify(originals))throw Error('Native escrow writeback observations differ');
  set(at(20,81,20),'minecraft:stone_bricks'); // disposable world persistence sentinel, not fluid authority
  const saved={probe:CONFIG.probe_uuid,kind:'native-custody',sourceAt,escrowAt,collectorAt,cases,originals,
   world:snapshot(at(20,81,20)),methods,fixtureArea,capacityLineage:CONFIG.capacity_lineage};
  world.setDynamicProperty('lv26:checkpoint',JSON.stringify(saved));
  return {...saved,scope:'Disposable exact native movement into one storage item per vessel; no production paid/barrier/crash proof'};
 });
}
async function custodyReload(){
 const fixtureArea=await load('restart');await runCase('native_custody_reload',()=>{
  const raw=world.getDynamicProperty('lv26:checkpoint');if(typeof raw!=='string')throw Error('Native checkpoint missing');
  const saved=JSON.parse(raw);if(saved.kind!=='native-custody'||saved.probe!==CONFIG.probe_uuid)throw Error('Wrong native custody checkpoint');
  if(JSON.stringify(saved.fixtureArea?.definition)!==JSON.stringify(fixtureArea.definition))throw Error('Reloaded fixture area differs from checkpoint');
  const containers=[saved.sourceAt,saved.escrowAt,saved.collectorAt].map(p=>dim().getBlock(p)?.getComponent('minecraft:inventory')?.container);
  if(containers.some(c=>!c))throw Error('Reloaded source/escrow/collector missing');
  const [source,escrow,collector]=containers;
  const retained=saved.originals.map((_,i)=>observeVessel(escrow.getItem(i)?.getComponent('minecraft:inventory')?.container?.getItem(0)));
  if(saved.originals.some((_,i)=>source.getItem(i)||collector.getItem(i))||JSON.stringify(retained)!==JSON.stringify(saved.originals))throw Error('Ordinary reload original vessel observations differ');
  if(JSON.stringify(saved.capacityLineage)!==JSON.stringify(CONFIG.capacity_lineage))throw Error('Checkpoint capacity lineage changed');
  const worldAfter=snapshot(saved.world.at);
  if(JSON.stringify(worldAfter)!==JSON.stringify(saved.world))throw Error('Ordinary reload fixture block changed');
  // Extract the actual retained native items, not the diagnostic observations.
  // setItem writes the now-empty shell back; the physical collector is read back.
  // This observes normal-stop storage semantics, NOT a production save barrier.
  for(let i=0;i<saved.originals.length;i++){
   const shell=escrow.getItem(i),bag=shell?.getComponent('minecraft:inventory')?.container;
   if(!bag)throw Error('Reloaded private vessel shell unavailable');
   movePrivateMoatVessel(bag,0,collector,i,saved.originals[i].typeId==='minecraft:water_bucket'?'water':'lava');
   escrow.setItem(i,shell);
  }
  const collected=saved.originals.map((_,i)=>observeVessel(collector.getItem(i)));
  if(JSON.stringify(collected)!==JSON.stringify(saved.originals)||saved.originals.some((_,i)=>source.getItem(i)||escrow.getItem(i)?.getComponent('minecraft:inventory')?.container?.getItem(0)))
   throw Error('Native collector/original/emptied-shell observations differ');
  let repeatedExtractionRejected=false;
  try{movePrivateMoatVessel(escrow.getItem(0).getComponent('minecraft:inventory').container,0,collector,saved.originals.length,'water');}
  catch(error){if(!String(error).includes('not one original filled vessel'))throw error;repeatedExtractionRejected=true;}
  if(!repeatedExtractionRejected||collector.getItem(saved.originals.length))throw Error('Repeated native extraction admitted');
  return {saved,retained,collected,world:worldAfter,repeatedExtractionRejected,fixtureArea,
   scope:'Same-whole-world clean stop/restart and live native extraction only; no mixed prefixes/crash/production refund or independent-save proof'};
 });
}
async function resumed(){
 await load('restart');await runCase('checkpoint_reload',()=>{
  const raw=world.getDynamicProperty('lv26:checkpoint');if(typeof raw!=='string')throw Error('Native checkpoint missing after ordinary restart');
  const saved=JSON.parse(raw);if(saved.probe!==CONFIG.probe_uuid)throw Error('Wrong whole-world checkpoint');
  const [a,b,c]=saved.stores.map(p=>dim().getBlock(p)?.getComponent('minecraft:inventory')?.container);
  if(!a||!b||!c)throw Error('Native checkpoint stores missing');
  const items=[0,1].map(i=>observeVessel(b.getItem(i)));
  if(JSON.stringify(items)!==JSON.stringify(saved.items)||[0,1].some(i=>a.getItem(i)||c.getItem(i)))throw Error('Native original vessel observations changed');
  const cells=saved.cells.map(x=>snapshot(x.at));
  return {saved,items,cells,scope:'One ordinary clean whole-world restart; observable metadata only, not arbitrary opaque/native crash certification'};
 });
}
world.afterEvents.worldLoad.subscribe(()=>{
 origin=system.currentTick;phase=world.getDynamicProperty('lv26:checkpoint')?'restart':'initial';
 watchdog=system.runTimeout(()=>fatal('Native tick deadline'),CONFIG.max_ticks);
 emit('READY',{methods:{itemConstructor:typeof ItemStack,scriptEvent:typeof system.afterEvents.scriptEventReceive.subscribe},actorRequired:false});
});
system.afterEvents.scriptEventReceive.subscribe(e=>{
 if(e.id!=='lv26:driver'||active||finished)return;
 const command=e.message.trim();if(!['start','resume'].includes(command)){fatal('Unknown fixed driver command');return;}
 active=true;(async()=>{
  if(CONFIG.stage==='gametest')throw Error('Use registered GameTest command for the separately qualified stage');
  if(command==='resume'){if(phase!=='restart')throw Error('Resume requires same saved world');if(CONFIG.stage==='custody-reload')await custodyReload();else await resumed();}
  else if(CONFIG.stage==='smoke')await runCase('stable_import',()=>{const sample=vessel('water',0);return {declaredModule:'2.9.0',consoleSourceEntityPresent:!!e.sourceEntity,
    sample:observeVessel(sample),clone:observeVessel(sample.clone()),method:required(sample,'clone','ItemStack.clone():ItemStack'),scope:'Stable import/method smoke only'};});
  else if(CONFIG.stage==='capacity')await capacityCases();
  else if(CONFIG.stage==='custody-reload')await custodyCheckpoint();
  else{if(phase!=='initial')throw Error('Refusing overwrite of an existing checkpoint');await nativeInitial();}
  end();
 })().catch(fatal);
});
