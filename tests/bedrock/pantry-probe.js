// ADMITTED DISPOSABLE BDS WORLD ONLY. This file is never imported by production.
// Stage this file plus its production import closure under one test pack's scripts/
// directory, preserving repository-relative paths; entry = scripts/tests/bedrock/pantry-probe.js.
import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {createWorkforce} from '../../packs/living_villages_bp/scripts/workforce-runtime.js';
import {designMetadata} from '../../packs/living_villages_bp/scripts/design-metadata.js';
import {workplacesFor} from '../../packs/living_villages_bp/scripts/jobs.js';

let active=false;
const signature=i=>i&&JSON.stringify({id:i.typeId,amount:i.amount,name:i.nameTag,lore:i.getLore(),destroy:i.getCanDestroy(),place:i.getCanPlaceOn()});
const assert=(condition,message)=>{if(!condition)throw Error(message);};
system.afterEvents.scriptEventReceive.subscribe(event=>{
 if(event.id!=='lvtest:issue86_pantry'||active)return;
 let args;try{args=JSON.parse(event.message);}catch{return;}
 if(args.scratchWorld!=='issue86-disposable'||!/^[-\w]{8,80}$/.test(args.runId??'')||![args.x,args.y,args.z].every(Number.isSafeInteger))return;
 active=true;let runtime,interval,started=system.currentTick,stage='delivery',sawCarried=false,sawWalk=false,original,pantry,second,staff,source,destination,other;
 const emit=(status,detail)=>console.warn('ISSUE86_PANTRY_NATIVE '+JSON.stringify({runId:args.runId,status,detail,ticks:system.currentTick-started}));
 const finish=(status,detail)=>{if(interval!==undefined)system.clearRun(interval);emit(status,detail);};
 system.run(()=>{try{
  const dimension=world.getDimension('overworld'),origin={x:args.x,y:args.y,z:args.z};
  const read=p=>dimension.getBlock(p),pos=(x,z)=>({x:origin.x+x,y:origin.y,z:origin.z+z});
  // A bounded disposable fixture, never an existing player world's containers.
  for(let x=-2;x<49;x++)for(let z=-2;z<30;z++){read({...pos(x,z),y:origin.y-1}).setType('minecraft:stone');read(pos(x,z)).setType('minecraft:air');read({...pos(x,z),y:origin.y+1}).setType('minecraft:air');}
  const home={id:'cottage',variant:'parlor',origin:pos(20,20)},home2={id:'cottage',variant:'gable',origin:pos(40,20)},work={id:'granary',variant:'raised_granary',origin:pos(0,0)};
  for(const h of [home,home2]){const b=designMetadata(h.id,h.variant).beds[0];for(const dz of [0,1]){const at={x:h.origin.x+b.x,y:h.origin.y+b.y,z:h.origin.z+b.z+dz};read({...at,y:at.y-1}).setType('minecraft:stone');read(at).setPermutation(BlockPermutation.resolve('minecraft:bed',{direction:0,head_piece_bit:dz===1,occupied_bit:false}));}}
  const station=workplacesFor(work).find(s=>s.role==='storekeeper'),at={x:work.origin.x+station.station.x,y:work.origin.y+station.station.y,z:work.origin.z+station.station.z};read(at).setType(station.stationType);
  source=pos(2,2);destination=pos(23,19);other=pos(43,19);for(const p of [source,destination,other])read(p).setType('minecraft:barrel');
  staff=dimension.spawnEntity('living_villages:resident',{x:source.x+1.5,y:source.y,z:source.z+.5});staff.triggerEvent('living_villages:job_storekeeper');staff.setDynamicProperty('living_villages:role','storekeeper');
  const resident={id:staff.id,role:'storekeeper',kind:'custom',manualRole:true,home:{building:'cottage:parlor',bed:0},work:{building:'granary:raised_granary',slot:station.slot}};
  const v={id:'pantry-probe:'+args.runId,name:'Pantry native probe',center:origin,palette:{wood:'oak'},completed:[home,home2,work],residents:[resident,{id:'probe-household:'+args.runId,kind:'custom',role:'citizen',home:{building:'cottage:gable',bed:0},work:null}]};
  runtime=createWorkforce({world,system,ItemStack,BlockPermutation,getVillages:()=>[v],save:()=>{},roads:{all:()=>[]},protectedAt:()=>false,placedAt:()=>false});runtime.init();runtime.configure(v,{enabled:true,automatic:false,public:[source]});
  pantry=runtime.pantries.assign(v,resident,destination,'native-probe-player-approval');second=runtime.pantries.assign(v,v.residents[1],other,'native-probe-player-approval');for(const p of [pantry,second])runtime.pantries.target(p.id,'minecraft:bread',8);
  const food=new ItemStack('minecraft:bread',8);food.nameTag='Native original pantry bread';food.setLore(['Native physical round trip',args.runId]);food.setCanDestroy(['minecraft:stone']);original=signature(food);runtime.stores.container(source).setItem(0,food);
  emit('STARTED','Real native Storekeeper, housing/station, two approved households, one native food source. No clone-only smoke assertion.');
  interval=system.runInterval(()=>{try{
   const row=runtime.pantries.records.get(pantry.id),bag=staff.getComponent('minecraft:inventory').container,from=runtime.stores.container(source),out=runtime.stores.container(destination),two=runtime.stores.container(other);
   if(!staff.isValid)throw Error('Probe staff lost; preserve scratch world and logs');
   const moving=bag.getItem(0);if(moving){sawCarried=true;assert(signature(moving)===original,'Actual native carried metadata changed');}
   if(row.flight&&Math.hypot(staff.location.x-source.x,staff.location.z-source.z)>4)sawWalk=true;
   assert(!two.getItem(0),'Two households consumed/reserved the same physical source');
   if(stage==='delivery'&&out.getItem(0)){
    assert(sawCarried&&sawWalk,'Require real carried custody and actual native walking before delivery');assert(signature(out.getItem(0))===original,'Delivered native metadata changed');assert(!from.getItem(0)&&!moving,'One real native owner after delivery');
    runtime.pantries.target(second.id,'minecraft:bread',0);runtime.pantries.target(pantry.id,'minecraft:bread',0);stage='return';emit('DELIVERED','Native physical pack and walking delivery preserved name/lore/adventure metadata.');
   }else if(stage==='return'&&from.getItem(0)){
    assert(signature(from.getItem(0))===original&&!out.getItem(0)&&!moving,'Lowered target returns exact real surplus once');runtime.configure(v,{enabled:false});finish('PASS','Two households/shared source; physical staff pack; native walking; metadata; bounded target; surplus return. Crash/save interruption and device acceptance NOT covered.');
   }
   if(system.currentTick-started>1100){runtime.configure(v,{enabled:false});throw Error('Bounded native route timeout: '+row.reason+' / '+runtime.statuses.get(staff.id));}
  }catch(error){try{runtime.configure(v,{enabled:false});}catch{}finish('FAIL',String(error.stack??error));}},1);
 }catch(error){finish('FAIL',String(error.stack??error));}});
});
