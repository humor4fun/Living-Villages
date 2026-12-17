// Stable @minecraft/server 2.9 native action probe. Private disposable world only.
// No wool/egg/milk stacks or offspring are created by this script.
import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {MODE,RUN_ID} from './settings.js';

const dimension=()=>world.getDimension('overworld');
const origin={x:0,y:120,z:0};
let stopped=false,started=0,chickenId;
const log=(phase,data={})=>console.warn('LV_RANCHER_PROBE '+JSON.stringify({version:1,run:RUN_ID,mode:MODE,tick:system.currentTick,phase,...data}));
function finish(pass,reason,data={}){if(stopped)return;stopped=true;log(pass?'PASS':'FAIL',{reason,...data});}
const nativeItems=()=>dimension().getEntities({type:'minecraft:item',location:origin,maxDistance:12}).map(e=>({entity:e,stack:e.getComponent('minecraft:item')?.itemStack})).filter(x=>x.stack);
const damage=item=>item?.getComponent('minecraft:durability')?.damage;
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
     const facts={animal:sheep.id,sheared:sheep.hasComponent('minecraft:is_sheared'),wool,toolDamage:damage(tool),toolName:tool?.nameTag,toolLore:tool?.getLore(),nativeDropIds:drops.map(x=>x.entity.id)};
     finish(facts.sheared&&wool>=1&&wool<=3&&facts.toolDamage===18&&facts.toolName===shears.nameTag&&JSON.stringify(facts.toolLore)===JSON.stringify(shears.getLore()),'native dispenser sheep action/state/loot/durability/metadata observation',facts);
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
   if(eggs.length){finish(true,'natural native egg observed in untouched single-chicken fixture',{animal:chickenId,elapsedTicks:system.currentTick-started,eggs:eggs.map(x=>({id:x.entity.id,type:x.stack.typeId,amount:x.stack.amount}))});return;}
   if(system.currentTick-started>12400)finish(false,'No natural egg observed within separately granted native window');
  }catch(error){finish(false,String(error));}
 },20);
}
system.runTimeout(()=>{
 try{
  log('START',{contract:'@minecraft/server 2.9.0',minEngine:[1,26,40],limitations:'No production custody/breeding/milking/device or oldest-engine acceptance'});
  dimension().runCommand('tickingarea add circle 0 120 0 2 lv_rancher_probe true');
  system.runTimeout(()=>{try{started=system.currentTick;if(MODE==='shear')shear();else if(MODE==='eggs')eggs();else finish(false,'Unknown admitted probe mode');}catch(error){finish(false,String(error));}},40);
 }catch(error){finish(false,String(error));}
},40);
