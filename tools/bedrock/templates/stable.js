import {world,system,ItemStack,BlockPermutation,Direction} from '@minecraft/server';
import {CONFIG} from './run-config.js';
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
async function load(){
 dim().runCommand('tickingarea add 0 70 0 63 95 63 lv26_probe true');
 for(let i=0;i<80;i++){if(dim().getBlock(at(8)))return;await idle(1);}
 throw Error('Required stable fixture area did not load');
}
function basin(n,x,z){
 const cells=Array.from({length:n},(_,i)=>at(x+i%10,81,z+Math.floor(i/10))),inside=new Set(cells.map(key));
 for(const p of cells){set(p,'minecraft:air');for(const [dx,dy,dz] of [[0,-1,0],[1,0,0],[-1,0,0],[0,0,1],[0,0,-1]]){
  const q={x:p.x+dx,y:p.y+dy,z:p.z+dz};if(!inside.has(key(q)))set(q,'minecraft:stone_bricks');
 }}
 return cells;
}
function store(p){set(p,'minecraft:barrel');const c=dim().getBlock(p).getComponent('minecraft:inventory')?.container;if(!c)throw Error('UNSUPPORTED_REQUIRED_API native block inventory');return c;}
async function nativeInitial(){
 await load();
 await runCase('capacity',()=>{
  const result={};for(const mode of ['water','lava']){
   const measured=probeNativeVesselCapacity([vessel(mode,0),vessel(mode,1)],()=>new ItemStack('minecraft:bundle',1));
   if(!measured.sameStorage.available||measured.independentPerVessel.some(x=>!x.available))throw Error('UNSUPPORTED_REQUIRED_API native bundle inventory');result[mode]=measured;
  }return result;
 });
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
  dim().runCommand('tickingarea remove lv26_probe');await idle(20);const unforced=snapshot(at(8));await load();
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
async function resumed(){
 await load();await runCase('checkpoint_reload',()=>{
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
  if(command==='resume'){if(phase!=='restart')throw Error('Resume requires same saved world');await resumed();}
  else if(CONFIG.stage==='smoke')await runCase('stable_import',()=>{const sample=vessel('water',0);return {declaredModule:'2.9.0',consoleSourceEntityPresent:!!e.sourceEntity,
    sample:observeVessel(sample),clone:observeVessel(sample.clone()),method:required(sample,'clone','ItemStack.clone():ItemStack'),scope:'Stable import/method smoke only'};});
  else{if(phase!=='initial')throw Error('Refusing overwrite of an existing checkpoint');await nativeInitial();}
  end();
 })().catch(fatal);
});
