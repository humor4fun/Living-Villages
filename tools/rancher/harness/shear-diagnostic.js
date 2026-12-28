// NEW diagnostic, not a replacement for native_shear's failed source assertion.
// Actual wool is generated only by native shearing and moved only by native
// hopper AI. Nothing in this diagnostic authorizes production adoption/credit.
import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {waitForBlocks} from './fixture-blocks.js';
const wait=ticks=>new Promise(resolve=>system.runTimeout(resolve,ticks));
export function assessDiagnostic(facts){
 if(facts.baselineItems!==0||facts.baselineCargo!==0||facts.baselineDamage!==17)throw Error('contaminated/native-action baseline');
 if(facts.sheared!==true||facts.damage!==18||facts.metadata!==true||facts.sourceOnlyTool!==true)throw Error('actual native action/tool evidence missing');
 if(facts.interference!==false||facts.foreignItems!==0||facts.looseItems!==0||facts.hopperItems!==0||!Number.isSafeInteger(facts.receivedWool)||facts.receivedWool<1||facts.receivedWool>3){
  const evidence={interference:facts.interference,foreignItems:facts.foreignItems,looseItems:facts.looseItems,hopperItems:facts.hopperItems,receivedWool:facts.receivedWool,animal:facts.animal,spawnCount:facts.nativeSpawnTrace?.length,dropCount:facts.nativeDropTrace?.length,spawns:facts.nativeSpawnTrace?.slice(0,8),drops:facts.nativeDropTrace?.slice(0,8).map(row=>({...row,itemCount:row.items?.length,items:row.items?.slice(0,8)}))};
  throw Error('ambiguous/contaminated/incomplete native custody: '+JSON.stringify(evidence));
 }
 // Even a clean causal fixture does not prove a production producer identity.
 // In particular Spawned/Loaded causes have no parent/source entity field.
 return {...facts,status:'HELD_UNPROVEN_DIAGNOSTIC_ONLY',productionMayAdopt:false,credited:0};
}
// Keep the native ItemStack alive while reading its borrowed component. A
// chained container.getItem(...).getComponent(...).damage expression loses the
// explicit owner reference; never interpret a failed getter as zero damage.
export function observeTool(container,stage){
 const item=container.getItem(0);
 if(!item||item.typeId!=='minecraft:shears'||item.amount!==1)throw Error(stage+': original single shears missing');
 try{
  const durability=item.getComponent('minecraft:durability');
  if(!durability)throw Error('native durability component missing');
  const damage=durability.damage,name=item.nameTag,lore=item.getLore();
  if(!Number.isSafeInteger(damage)||damage<0)throw Error('invalid native damage');
  return {type:item.typeId,amount:item.amount,damage,name,lore};
 }catch(error){throw Error(stage+': native tool observation failed: '+String(error));}
}
// This exemption identifies only the entity deliberately created by this
// fixture. It establishes no relationship between that animal and item drops.
export function classifySpawn(row,originalId,originalSeen){
 if(row.type==='minecraft:item')return 'item';
 return !originalSeen&&typeof originalId==='string'&&row.id===originalId&&row.type==='minecraft:sheep'&&row.cause==='Spawned'?'fixture':'foreign';
}
export async function run(probe){await probe.case('shear_custody_diagnostic',async()=>{
 const d=world.getDimension('overworld'),positions=[];d.runCommand('tickingarea add circle 8 80 8 1 lv_probe_fixture true');
 for(let x=6;x<=11;x++)for(let z=6;z<=10;z++)positions.push({x,y:78,z});
 await waitForBlocks(d,positions,()=>wait(10));
 for(const p of positions)for(let y=79;y<=82;y++)if(!d.getBlock({...p,y}))throw Error('whole diagnostic fixture not loaded');
 const nearby=()=>d.getEntities({type:'minecraft:item',location:{x:9,y:80,z:8},maxDistance:6});
 if(nearby().length)throw Error('preexisting item contamination; no action');
 for(const p of positions){d.getBlock(p).setType('minecraft:stone');for(let y=79;y<=82;y++)d.getBlock({...p,y}).setType('minecraft:air');d.getBlock({...p,y:79}).setType('minecraft:stone');}
 const block=p=>d.getBlock(p),receiver={x:9,y:78,z:8},hopper={x:9,y:79,z:8},dispenser={x:8,y:80,z:8},power={x:7,y:80,z:8};
 block(receiver).setType('minecraft:barrel');block(hopper).setPermutation(BlockPermutation.resolve('minecraft:hopper',{facing_direction:0}));block(dispenser).setPermutation(BlockPermutation.resolve('minecraft:dispenser',{facing_direction:5}));
 const shell=[{x:10,y:80,z:8},{x:10,y:81,z:8},{x:9,y:80,z:7},{x:9,y:81,z:7},{x:9,y:80,z:9},{x:9,y:81,z:9},{x:8,y:81,z:8},{x:9,y:82,z:8}];for(const p of shell)block(p).setType('minecraft:glass');
 const inventory=p=>{const c=block(p).getComponent('minecraft:inventory')?.container;if(!c)throw Error('actual native inventory unavailable');return c;},source=inventory(dispenser),to=inventory(receiver),via=inventory(hopper);
 const slots=c=>Array.from({length:c.size},(_,slot)=>({slot,item:c.getItem(slot)})).filter(r=>r.item).map(r=>({slot:r.slot,type:r.item.typeId,amount:r.item.amount}));
 if(slots(source).length||slots(to).length||slots(via).length)throw Error('native fixture inventory not empty');
 const tool=new ItemStack('minecraft:shears');tool.nameTag='Diagnostic '+probe.identity.probe_uuid;tool.setLore(['actual supplied shears; output held unproven']);tool.getComponent('minecraft:durability').damage=17;source.setItem(0,tool);
 const pulse=async()=>{if(!block(power).isAir)throw Error('power interference');block(power).setType('minecraft:redstone_block');await wait(20);if(block(power).typeId!=='minecraft:redstone_block')throw Error('pulse interference');block(power).setType('minecraft:air');await wait(4);};
 // Empty native action negative control. No sheep exists during this pulse.
 await pulse();const baselineItems=nearby().length,baselineCargo=slots(to).length+slots(via).length,baselineDamage=observeTool(source,'empty-control').damage;
 if(baselineItems||baselineCargo||baselineDamage!==17)throw Error('empty control contaminated before sheep action');
 const trace=[],drops=[],timeline=[];let interference=false,animal,observing=false,originalSpawnSeen=false;
 const spawn=event=>{const e=event.entity;if(!observing)return;if(trace.length>=64){interference=true;return;}try{const p=e.location;if(p.x<5||p.x>12||p.z<5||p.z>12||p.y<77||p.y>84)return;const s=e.getComponent('minecraft:item')?.itemStack;const row={tick:system.currentTick,id:e.id,type:e.typeId,cause:event.cause,position:p,item:s?{type:s.typeId,amount:s.amount}:null};trace.push(row);const kind=classifySpawn(row,animal?.id,originalSpawnSeen);if(kind==='fixture')originalSpawnSeen=true;else if(kind==='foreign')interference=true;}catch(error){interference=true;trace.push({error:String(error)});}};
 const dropped=event=>{if(!observing)return;if(drops.length>=64){interference=true;return;}drops.push({tick:system.currentTick,source:event.entity.id,items:event.items.map(e=>({id:e.id,type:e.getComponent('minecraft:item')?.itemStack?.typeId,amount:e.getComponent('minecraft:item')?.itemStack?.amount}))});};
 world.afterEvents.entitySpawn.subscribe(spawn);world.afterEvents.entityItemDrop.subscribe(dropped);
 try{
  animal=d.spawnEntity('minecraft:sheep',{x:9.5,y:80,z:8.5});animal.triggerEvent('spawn_adult');
  if(animal.hasComponent('minecraft:is_baby')||animal.hasComponent('minecraft:is_sheared'))throw Error('original fixture sheep not eligible');
  observing=true;await pulse();
  for(let n=0;n<100;n++){
   const occupants=d.getEntities({location:{x:9.5,y:80,z:8.5},maxDistance:1}).filter(e=>e.typeId!=='minecraft:item');if(occupants.length!==1||occupants[0].id!==animal.id)interference=true;
   if(shell.some(p=>block(p)?.typeId!=='minecraft:glass')||block(hopper)?.typeId!=='minecraft:hopper'||block(receiver)?.typeId!=='minecraft:barrel'||block(dispenser)?.typeId!=='minecraft:dispenser'||!block(power)?.isAir)interference=true;
   const cargo=slots(to),moving=slots(via);timeline.push({tick:system.currentTick,receiver:cargo,hopper:moving,loose:nearby().map(e=>e.id)});await wait(1);
  }
  const cargo=slots(to),moving=slots(via),loose=nearby(),current=observeTool(source,'after-shearing'),isWool=s=>/^minecraft:(?:white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black)_wool$/.test(s.type);
  const sourceState=slots(source);const facts={sourceOnlyTool:sourceState.length===1&&sourceState[0].slot===0&&sourceState[0].type==='minecraft:shears'&&sourceState[0].amount===1,animal:animal.id,baselineItems,baselineCargo,baselineDamage,sheared:animal.hasComponent('minecraft:is_sheared'),damage:current.damage,metadata:current.type==='minecraft:shears'&&current.name===tool.nameTag&&JSON.stringify(current.lore)===JSON.stringify(tool.getLore()),interference,foreignItems:cargo.filter(s=>!isWool(s)).length+moving.filter(s=>!isWool(s)).length,looseItems:loose.length,hopperItems:moving.length,receivedWool:cargo.filter(isWool).reduce((n,s)=>n+s.amount,0),receiver,hopper,actualCargo:cargo,nativeSpawnTrace:trace,nativeDropTrace:drops,timeline};
  return assessDiagnostic(facts);
 }finally{observing=false;world.afterEvents.entitySpawn.unsubscribe(spawn);world.afterEvents.entityItemDrop.unsubscribe(dropped);}
});}
