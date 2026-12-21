// Stable @minecraft/server 2.9 native action probe. Private disposable world only.
// No wool/egg/milk stacks or offspring are created by this script.
import {world,system,ItemStack,BlockPermutation,EntityInitializationCause} from '@minecraft/server';
import {MODE,RUN_ID} from './settings.js';

const dimension=()=>world.getDimension('overworld');
const origin={x:0,y:120,z:0};
let stopped=false,started=0,chickenId;
const log=(phase,data={})=>console.warn('LV_RANCHER_PROBE '+JSON.stringify({version:1,run:RUN_ID,mode:MODE,tick:system.currentTick,phase,...data}));
function finish(pass,reason,data={}){if(stopped)return;stopped=true;log(pass?'PASS':'FAIL',{reason,...data});}
const nativeItems=()=>dimension().getEntities({type:'minecraft:item',location:origin,maxDistance:12}).map(e=>({entity:e,stack:e.getComponent('minecraft:item')?.itemStack})).filter(x=>x.stack);
const damage=item=>item?.getComponent('minecraft:durability')?.damage;
const nativeDropProofs=new Map();
world.afterEvents.entityItemDrop.subscribe(event=>{
 const items=event.items.filter(e=>e.isValid).map(e=>({id:e.id,type:e.getComponent('minecraft:item')?.itemStack?.typeId,amount:e.getComponent('minecraft:item')?.itemStack?.amount}));
 for(const item of items)nativeDropProofs.set(item.id,{source:event.entity.id,...item});
 if(items.length)log('NATIVE_DROP',{source:event.entity.id,sourceType:event.entity.typeId,items});
});
function floor(){
 for(let x=-3;x<=5;x++)for(let z=-3;z<=3;z++){
  dimension().getBlock({x,y:119,z}).setType('minecraft:stone');
  for(let y=120;y<=123;y++)dimension().getBlock({x,y,z}).setType('minecraft:air');
 }
}
function shear(){
 floor();const dispenser=dimension().getBlock(origin);
 dispenser.setPermutation(BlockPermutation.resolve('minecraft:dispenser',{facing_direction:5}));
 const source=dispenser.getComponent('minecraft:inventory')?.container;
 if(!source){finish(false,'native dispenser inventory unavailable');return;}
 const shears=new ItemStack('minecraft:shears');shears.nameTag='Rancher native probe';shears.setLore(['physical supplied shears']);shears.getComponent('minecraft:durability').damage=17;source.setItem(0,shears);
 const sheep=dimension().spawnEntity('minecraft:sheep',{x:1.5,y:120,z:.5});
 // Fixture initialization uses the pinned vanilla adult initialization event.
 // This is not the shearing event, loot generation or a harvest action.
 sheep.triggerEvent('spawn_adult');
 const beforeItems=new Set(nativeItems().map(x=>x.entity.id));
 log('BEFORE',{animal:sheep.id,baby:sheep.hasComponent('minecraft:is_baby'),sheared:sheep.hasComponent('minecraft:is_sheared'),toolDamage:damage(source.getItem(0)),toolLore:source.getItem(0)?.getLore()});
 system.runTimeout(()=>{
  try{
   dimension().getBlock({x:-1,y:120,z:0}).setType('minecraft:redstone_block');
   system.runTimeout(()=>{
    try{
     const tool=source.getItem(0),drops=nativeItems().filter(x=>!beforeItems.has(x.entity.id));
     const wool=drops.filter(x=>x.stack.typeId.endsWith('_wool')).reduce((n,x)=>n+x.stack.amount,0);
     const facts={animal:sheep.id,sheared:sheep.hasComponent('minecraft:is_sheared'),wool,toolDamage:damage(tool),toolName:tool?.nameTag,toolLore:tool?.getLore(),nativeDropIds:drops.map(x=>x.entity.id),proofs:drops.filter(x=>x.stack.typeId.endsWith('_wool')).map(x=>nativeDropProofs.get(x.entity.id)),proven:drops.filter(x=>x.stack.typeId.endsWith('_wool')).every(x=>nativeDropProofs.get(x.entity.id)?.source===sheep.id&&nativeDropProofs.get(x.entity.id)?.amount===x.stack.amount)};
     finish(facts.proven&&facts.sheared&&wool>=1&&wool<=3&&facts.toolDamage===18&&facts.toolName===shears.nameTag&&JSON.stringify(facts.toolLore)===JSON.stringify(shears.getLore()),'native dispenser sheep action/state/loot/durability/metadata observation',facts);
    }catch(error){finish(false,String(error));}
   },20);
  }catch(error){finish(false,String(error));}
 },4);
}
function eggs(){
 floor();const chicken=dimension().spawnEntity('minecraft:chicken',{x:1.5,y:120,z:.5});chicken.triggerEvent('minecraft:spawn_adult');chickenId=chicken.id;
 log('BEFORE',{animal:chickenId,baby:chicken.hasComponent('minecraft:is_baby'),note:'Native adult timer is initialized normally and never edited. Private single-chicken fixture; spatial attribution is not a production provenance API.'});
 const existing=new Set(nativeItems().map(x=>x.entity.id));
 const timer=system.runInterval(()=>{
  try{
   if(stopped){system.clearRun(timer);return;}
   const eggs=nativeItems().filter(x=>!existing.has(x.entity.id)&&['minecraft:egg','minecraft:brown_egg','minecraft:blue_egg'].includes(x.stack.typeId));
   if(eggs.length){const proven=eggs.every(x=>nativeDropProofs.get(x.entity.id)?.source===chickenId&&nativeDropProofs.get(x.entity.id)?.amount===x.stack.amount);finish(proven,'natural native egg and exact native source/item event observed in untouched single-chicken fixture',{animal:chickenId,elapsedTicks:system.currentTick-started,eggs:eggs.map(x=>({id:x.entity.id,type:x.stack.typeId,amount:x.stack.amount}))});return;}
   if(system.currentTick-started>12400)finish(false,'No natural egg observed within separately granted native window');
  }catch(error){finish(false,String(error));}
 },20);
}
// Hypotheses, not enabled production adapters: run the real dispenser action
// with a real bucket/feed and require native results. Ejection is a failure,
// never converted into a synthetic milk stack or a synthetic breeding event.
function dispenserRoute(feed){
 floor();const animals=[],sources=[],beforeDrops=new Set(nativeItems().map(x=>x.entity.id));
 for(let i=0;i<(feed?2:1);i++){
  const z=i*2,block=dimension().getBlock({x:0,y:120,z});block.setPermutation(BlockPermutation.resolve('minecraft:dispenser',{facing_direction:5}));
  const source=block.getComponent('minecraft:inventory')?.container;if(!source)throw new Error('Missing actual native dispenser inventory');
  source.setItem(0,new ItemStack(feed?'minecraft:wheat':'minecraft:bucket'));sources.push(source);
  const cow=dimension().spawnEntity('minecraft:cow',{x:1.5,y:120,z:z+.5});cow.triggerEvent('minecraft:spawn_adult');animals.push(cow.id);
 }
 let child;
 world.afterEvents.entitySpawn.subscribe(event=>{
  if(!stopped&&feed&&event.cause===EntityInitializationCause.Born&&event.entity.typeId==='minecraft:cow'&&event.entity.location.y>=119&&event.entity.location.y<=124&&Math.hypot(event.entity.location.x-origin.x,event.entity.location.z-origin.z)<=8)child=event.entity.id;
 });
 log('BEFORE',{animals,supplied:sources.map(x=>({type:x.getItem(0)?.typeId,amount:x.getItem(0)?.amount})),hypothesis:feed?'Native dispenser feed invokes animal breeding':'Native dispenser bucket invokes cow milk interaction'});
 system.runTimeout(()=>{
  try{for(let i=0;i<sources.length;i++)dimension().getBlock({x:-1,y:120,z:i*2}).setType('minecraft:redstone_block');}catch(error){finish(false,String(error));}
 },4);
 system.runTimeout(()=>{
  try{
   const slots=sources.map(x=>x.getItem(0)),drops=nativeItems().filter(x=>!beforeDrops.has(x.entity.id));
   const milk=slots.filter(x=>x?.typeId==='minecraft:milk_bucket').reduce((n,x)=>n+x.amount,0)+drops.filter(x=>x.stack.typeId==='minecraft:milk_bucket').reduce((n,x)=>n+x.stack.amount,0);
   const unspent=slots.filter(x=>x?.typeId===(feed?'minecraft:wheat':'minecraft:bucket')).reduce((n,x)=>n+x.amount,0)+drops.filter(x=>x.stack.typeId===(feed?'minecraft:wheat':'minecraft:bucket')).reduce((n,x)=>n+x.stack.amount,0);
   const pass=feed?Boolean(child)&&unspent===0:milk===1&&unspent===0;
   finish(pass,feed?'Native dispenser feed hypothesis: requires real consumed feed and Born child':'Native dispenser milk hypothesis: requires native milk and bucket conservation',{animals,child,milk,unspent,slots:slots.map(x=>x?{type:x.typeId,amount:x.amount}:null),drops:drops.map(x=>({id:x.entity.id,type:x.stack.typeId,amount:x.stack.amount})),limitation:'This hypothesis probe does not qualify production custody, all routes, cooldowns, eligibility or other species; failure excludes only this exact fixture/action.'});
  }catch(error){finish(false,String(error));}
 },feed?1200:30);
}
function custody(){
 floor();const supplied=new ItemStack('minecraft:shears');supplied.nameTag='Native custody supply';supplied.setLore(['original native input']);supplied.setDynamicProperty('rancher:opaque','receipt-50');supplied.getComponent('minecraft:durability').damage=17;
 const carrier=dimension().spawnEntity('living_villages:rancher_custody',{x:1.5,y:120,z:.5});let itemId,complete=false;
 const native=carrier.getComponent('minecraft:inventory'),inv=native?.container;if(!inv||inv.size!==27||native.private!==true||native.canBeSiphonedFrom!==false)throw new Error('Real private native inventory contract differs');
 world.beforeEvents.entityItemPickup.subscribe(event=>{if(event.entity.id===carrier.id&&(event.item.id!==itemId||event.item.getDynamicProperty('living_villages:rancher_drop')!==JSON.stringify({input:itemId,carrier:carrier.id})))event.cancel=true;else if(event.item.id===itemId&&event.entity.id!==carrier.id)event.cancel=true;});
 world.afterEvents.entityItemPickup.subscribe(event=>{
  if(event.entity.id!==carrier.id||complete)return;complete=true;
  system.run(()=>{
   try{
    const held=Array.from({length:inv.size},(_,i)=>({slot:i,item:inv.getItem(i)})).filter(x=>x.item);if(held.length!==1)throw new Error('Expected one actual native pickup stack');
    const verify=item=>item?.typeId==='minecraft:shears'&&item.nameTag===supplied.nameTag&&JSON.stringify(item.getLore())===JSON.stringify(supplied.getLore())&&item.getDynamicProperty('rancher:opaque')==='receipt-50'&&damage(item)===17;
    if(!verify(held[0].item)||world.getEntity(itemId)?.isValid)throw new Error('Native pickup did not preserve actual owner/metadata');
    const recipient=dimension().spawnEntity('minecraft:chest_minecart',{x:4.5,y:120,z:.5}),to=recipient.getComponent('minecraft:inventory')?.container;if(!to)throw new Error('Missing original native cart recipient');
    for(let i=0;i<to.size;i++)to.setItem(i,new ItemStack('minecraft:stone',64));
    if(!verify(inv.getItem(held[0].slot)))throw new Error('Full recipient lost private native input');
    to.setItem(0,undefined);inv.moveItem(held[0].slot,0,to);
    finish(!inv.getItem(held[0].slot)&&verify(to.getItem(0)),'Actual native pickup and whole-stack move preserve real supplied metadata; no harvested output claim',{carrier:carrier.id,input:itemId,recipient:recipient.id,nativePickups:event.items.length,limitations:'No animal action, crash durability, device or oldest-engine acceptance'});
   }catch(error){finish(false,String(error));}
  });
 });
 // This is the actual supplied TOOL for a private pickup/move probe, not
 // harvested produce or a fabricated animal-action result.
 const item=dimension().spawnItem(supplied,{x:1.5,y:120,z:.5});itemId=item.id;item.setDynamicProperty('living_villages:rancher_drop',JSON.stringify({input:itemId,carrier:carrier.id}));log('BEFORE',{carrier:carrier.id,input:itemId});
 system.runTimeout(()=>{if(!complete)finish(false,'Native private pickup goal did not complete within its admitted window');},600);
}
function componentFeed(){
 floor();for(let x=-3;x<=5;x++)for(let z=-3;z<=3;z++)if(x===-3||x===5||z===-3||z===3)dimension().getBlock({x,y:120,z}).setType('minecraft:oak_fence');const parents=[];let child;
 world.afterEvents.entitySpawn.subscribe(event=>{if(event.cause===EntityInitializationCause.Born&&event.entity.typeId==='minecraft:cow'&&event.entity.location.y>=119&&event.entity.location.y<=124&&Math.hypot(event.entity.location.x,event.entity.location.z)<12)child=event.entity.id;});
 for(let i=0;i<2;i++){const cow=dimension().spawnEntity('minecraft:cow',{x:1.5,y:120,z:i*2+.5});cow.triggerEvent('minecraft:spawn_adult');parents.push(cow);dimension().spawnItem(new ItemStack('minecraft:wheat'),cow.location);}
 log('BEFORE',{parents:parents.map(e=>e.id),hypothesis:'Native pickup/eat_carried_item plus otherwise unchanged pinned cow breedable/AI can consume accepted species food and enter native mating; NO love event or child is invoked'});
 system.runTimeout(()=>{
  try{const remaining=nativeItems().filter(x=>x.stack.typeId==='minecraft:wheat').reduce((n,x)=>n+x.stack.amount,0),inventories=parents.map(e=>{const c=e.getComponent('minecraft:inventory')?.container;return c?Array.from({length:c.size},(_,i)=>c.getItem(i)).filter(Boolean).map(s=>({type:s.typeId,amount:s.amount})):null;});
   const unspent=remaining+inventories.flat().filter(Boolean).filter(s=>s.type==='minecraft:wheat').reduce((n,s)=>n+s.amount,0);
   finish(Boolean(child)&&unspent===0,'Native component feed hypothesis requires actual consumed feed AND native Born child',{parents:parents.map(e=>e.id),child,unspent,inventories,limitations:'Failure excludes this fixture only; no universal impossibility, production route, cooldown, species parity or custody acceptance'});
  }catch(error){finish(false,String(error));}
 },1200);
}
system.runTimeout(()=>{
 try{
  log('START',{contract:'@minecraft/server 2.9.0',minEngine:[1,26,40],limitations:'No production custody/breeding/milking/device or oldest-engine acceptance'});
  dimension().runCommand('tickingarea add circle 0 120 0 2 lv_rancher_probe true');
  system.runTimeout(()=>{try{started=system.currentTick;if(MODE==='shear')shear();else if(MODE==='eggs')eggs();else if(MODE==='dispenser-milk')dispenserRoute(false);else if(MODE==='dispenser-feed')dispenserRoute(true);else if(MODE==='native-custody')custody();else if(MODE==='component-feed')componentFeed();else finish(false,'Unknown admitted probe mode');}catch(error){finish(false,String(error));}},40);
 }catch(error){finish(false,String(error));}
},40);
