// Capability probe only: preserve the actual adult's natural laying timer.
// An item spawn, timing or proximity alone cannot establish its producer.
import {world,system} from '@minecraft/server';
import {waitForBlocks} from './fixture-blocks.js';
const wait=ticks=>new Promise(resolve=>system.runTimeout(resolve,ticks));
const eggs=new Set(['minecraft:egg','minecraft:brown_egg','minecraft:blue_egg']);
export function assertNaturalEgg(facts){
 const p=facts.sourceProof;
 if(typeof facts.chickenId!=='string'||!facts.chickenId||typeof facts.itemId!=='string'||!facts.itemId||
    !eggs.has(facts.type)||facts.amount!==1||!Number.isSafeInteger(facts.elapsedTicks)||facts.elapsedTicks<6000||facts.elapsedTicks>12040||
    facts.originalAdultPresent!==true||facts.shellIntact!==true||facts.itemCount!==1||!Array.isArray(facts.errors)||facts.errors.length||
    !p||p.sourceId!==facts.chickenId||p.itemId!==facts.itemId||p.type!==facts.type||p.amount!==facts.amount)
  throw Error('native natural egg/source proof failed: '+JSON.stringify(facts));
 return {...facts,status:'OBSERVED_NATIVE_EGG_SOURCE_ONLY',productionMayAdopt:false,credited:0};
}
export async function run(probe){await probe.case('native_natural_egg_source',async()=>{
 const d=world.getDimension('overworld'),floor=[],shell=[],center={x:9.5,y:80,z:9.5};
 d.runCommand('tickingarea add circle 9 80 9 1 lv_probe_fixture true');
 for(let x=7;x<=11;x++)for(let z=7;z<=11;z++)floor.push({x,y:79,z});
 await waitForBlocks(d,floor,()=>wait(10));
 for(const p of floor)for(let y=80;y<=83;y++)if(!d.getBlock({...p,y}))throw Error('natural egg fixture not fully loaded');
 const items=()=>d.getEntities({type:'minecraft:item'});
 if(items().length)throw Error('natural egg baseline contains native items');
 for(const p of floor){d.getBlock(p).setType('minecraft:stone');for(let y=80;y<=83;y++){
  const at={...p,y},wall=y===83||p.x===7||p.x===11||p.z===7||p.z===11;
  d.getBlock(at).setType(wall?'minecraft:glass':'minecraft:air');if(wall)shell.push(at);
 }}
 const intact=()=>floor.every(p=>d.getBlock(p)?.typeId==='minecraft:stone')&&shell.every(p=>d.getBlock(p)?.typeId==='minecraft:glass');
 const proofs=new Map(),drops=[],spawns=[],errors=[];let chicken;
 const drop=event=>{try{
  // Read the native event once. The server can expose indexed entries
  // without providing the iterator used by for...of.
  const items=event.items,count=items?.length;
  if(!Number.isSafeInteger(count)||count<1)throw Error('missing native source items: '+typeof items+', length='+String(count));
  if(drops.length>=64||count>64){if(!errors.length)errors.push('native source observation overflow');return;}
  const observed=[],source=event.entity;
  for(let i=0;i<count;i++){
   const entity=items[i],stack=entity?.getComponent('minecraft:item')?.itemStack;
   if(!stack||!entity.id)throw Error('drop lacks native item identity at index '+i);
   const row={sourceId:source.id,itemId:entity.id,type:stack.typeId,amount:stack.amount};
   observed.push(row);
   if(chicken&&source.id===chicken.id&&source.typeId==='minecraft:chicken')proofs.set(entity.id,row);
  }
  drops.push({sourceId:event.entity.id,items:observed.slice(0,8),itemCount:observed.length});
 }catch(error){if(errors.length<8)errors.push("source drop: "+String(error));}};
 const spawn=event=>{try{const e=event.entity;if(e.typeId!=='minecraft:item')return;if(spawns.length>=64){if(!errors.length)errors.push('native spawn observation overflow');return;}const s=e.getComponent('minecraft:item')?.itemStack;spawns.push({itemId:e.id,type:s?.typeId,amount:s?.amount,cause:event.cause,tick:system.currentTick});}catch(error){if(errors.length<8)errors.push("item spawn: "+String(error));}};
 world.afterEvents.entityItemDrop.subscribe(drop);world.afterEvents.entitySpawn.subscribe(spawn);
 try{
  chicken=d.spawnEntity('minecraft:chicken',center);chicken.triggerEvent('minecraft:ageable_grow_up');
  if(chicken.hasComponent('minecraft:is_baby'))throw Error('original native chicken is not adult');
  const started=system.currentTick;
  const adult=()=>{const e=world.getEntity(chicken.id);return !!e&&e.id===chicken.id&&e.typeId==='minecraft:chicken'&&!e.hasComponent('minecraft:is_baby')&&e.location.x>7&&e.location.x<11&&e.location.z>7&&e.location.z<11&&e.location.y>=80&&e.location.y<83;};
  while(system.currentTick-started<=12020){
   await wait(20);if(!adult()||!intact()||errors.length)throw Error('original native chicken/fixture observation lost: '+JSON.stringify({chickenId:chicken.id,elapsedTicks:system.currentTick-started,errors}));
   const found=items();if(!found.length)continue;
   // Allow the engine's deferred source/drop signal to arrive, without moving,
   // removing, tagging or reconstructing the original native item.
   await wait(20);const current=items(),item=current[0],stack=item?.getComponent('minecraft:item')?.itemStack;
   return assertNaturalEgg({chickenId:chicken.id,itemId:item?.id,type:stack?.typeId,amount:stack?.amount,elapsedTicks:system.currentTick-started,
    originalAdultPresent:adult(),shellIntact:intact(),itemCount:current.length,sourceProof:item?proofs.get(item.id):undefined,errors,
    sourceDropCount:drops.length,sourceDrops:drops.slice(0,8),nativeSpawnCount:spawns.length,nativeSpawns:spawns.slice(0,8)});
  }
  throw Error('no native egg within original laying window: '+JSON.stringify({chickenId:chicken.id,elapsedTicks:system.currentTick-started,sourceDropCount:drops.length,nativeSpawnCount:spawns.length,errors}));
 }finally{world.afterEvents.entityItemDrop.unsubscribe(drop);world.afterEvents.entitySpawn.unsubscribe(spawn);}
});}
