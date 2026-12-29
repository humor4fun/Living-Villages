// Diagnostic native observations, not a production adapter or permission to pay.
import {world,system,BlockPermutation} from '@minecraft/server';
import {CONFIG} from './run-config.js';
import {loadFixtureArea} from './fixture-area.js';
const pause=n=>new Promise(r=>system.runTimeout(r,n)),dim=()=>world.getDimension('overworld');
const at=(x,z,y=81)=>({x,y,z}),key=p=>`${p.x},${p.y},${p.z}`;
function block(p){const b=dim().getBlock(p);if(!b)throw Error('Authority fixture chunk unavailable');return b;}
function set(p,type){block(p).setPermutation(BlockPermutation.resolve(type));}
function snapshot(p){const b=block(p);return {at:p,type:b.typeId,states:b.permutation.getAllStates()};}
function listen(){
 const subscriptions=[],events=[],available=[];
 for(const [label,group,names] of [['before',world.beforeEvents,['playerBreakBlock','playerInteractWithBlock','explosion']],
  ['after',world.afterEvents,['playerBreakBlock','playerPlaceBlock','playerInteractWithBlock','blockExplode','explosion','pistonActivate']]]){
  for(const name of names){
   const signal=group[name];if(typeof signal?.subscribe!=='function')continue;available.push(label+'.'+name);
   const callback=e=>{if(events.length>=128)throw Error('Authority observation event cap exceeded');events.push({event:label+'.'+name,tick:system.currentTick,at:e.block?.location??null,cancellable:typeof e.cancel==='boolean'});};
   signal.subscribe(callback);subscriptions.push([signal,callback]);
  }
 }
 return {available,events,close(){for(const [s,c] of subscriptions)s.unsubscribe(c);}};
}
function basin(n,z,x){
 const cells=Array.from({length:n},(_,i)=>at(x+i%10,z+Math.floor(i/10))),inside=new Set(cells.map(key));
 for(const p of cells){set(p,'minecraft:air');for(const [dx,dy,dz] of [[0,-1,0],[1,0,0],[-1,0,0],[0,0,1],[0,0,-1]]){
  const q={x:p.x+dx,y:p.y+dy,z:p.z+dz};if(!inside.has(key(q)))set(q,'minecraft:stone_bricks');
 }}return cells;
}
export async function run(probe){
 await loadFixtureArea({world,dimension:dim(),probe:CONFIG.identity.probe_uuid,stage:CONFIG.identity.stage,phase:'initial',idle:()=>pause(1)});
 await probe.case('save_command_access',()=>{
  // Query-only: do not hold/resume saving, force a global cut or manufacture
  // participant durability from a command return count. Record actual access.
  let result;try{const q=dim().runCommand('save query');result={returned:true,successCount:q.successCount??null,successCountType:typeof q.successCount};}
  catch(error){result={returned:false,error:String(error)};}
  return {command:'save query',result,scope:'Dedicated-server command access only; no checked per-source/world/collector barrier or client capability proven'};
 });
 await probe.case('command_and_permutation_aba',async()=>{
  const observations=[];
  for(const mode of ['command','permutation']){
   const p=at(24,8);set(p,'minecraft:water');const before=snapshot(p),watch=listen();
   try{
    if(mode==='command'){dim().runCommand('setblock 24 81 8 air');dim().runCommand('setblock 24 81 8 water');}
    else{set(p,'minecraft:air');set(p,'minecraft:water');}
    await pause(2);observations.push({mode,before,after:snapshot(p),available:watch.available,events:watch.events});
   }finally{watch.close();}
  }
  return {observations,scope:'Only listed subscribed signals under actual command/script ABA; no assumption about unobserved hooks/player equivalence'};
 });
 await probe.case('native_flow_lining_break',async()=>{
  const observations=[];
  for(const mode of ['water','lava'])for(const n of [1,20,21,40]){
   // Reset the private basin between modes; these are uncharged native baseline
   // observations. This code is never imported into production world mutation.
   const z=n===1?4:n===20?12:n===21?20:28,x=mode==='water'?4:36,cells=basin(n,z,x),source=cells[0],outside=at(x-1,z);
   set({...outside,y:80},'minecraft:stone_bricks');set(outside,'minecraft:stone_bricks');
   set(source,'minecraft:'+mode);const sealed={source:snapshot(source),outside:snapshot(outside)},watch=listen();
   try{set(outside,'minecraft:air');await pause(mode==='lava'?40:20);observations.push({mode,cells:n,waterCost:2,lavaCost:Math.ceil(n/20),sealed,
    source:snapshot(source),outside:snapshot(outside),inside:cells.map(snapshot),available:watch.available,events:watch.events});}
   finally{watch.close();}
  }
  return {observations,scope:'Unmanaged native baseline after explicit liner break; not production containment, event completeness, refund or payment qualification'};
 });
}
