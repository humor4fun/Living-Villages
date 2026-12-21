// Private real-engine hypotheses. No harvested ItemStack or offspring creation.
// A negative result excludes only the exact action/fixture, never all native routes.
import {world,system,ItemStack,BlockPermutation,EntityInitializationCause} from '@minecraft/server';
import {waitForBlocks} from './fixture-blocks.js';
const at={x:8,y:80,z:8},wait=ticks=>new Promise(resolve=>system.runTimeout(resolve,ticks));
export function assertShear(facts) {
 if(facts.sheared!==true||!Number.isSafeInteger(facts.wool)||facts.wool<1||facts.wool>3||facts.damage!==18||facts.metadata!==true||facts.proven!==true)throw Error('native shearing/state/durability/metadata/source proof failed: '+JSON.stringify(facts));
 return facts;
}
export function assertCow(facts,feed) {
 if(!Number.isSafeInteger(facts.unspent)||facts.unspent!==0||(feed?(!Array.isArray(facts.children)||facts.children.length!==1||typeof facts.children[0]!=='string'||!facts.children[0]||facts.parents?.includes(facts.children[0])):(facts.milk!==1||facts.looseMilk!==0)))throw Error('native '+(feed?'feeding/birth':'milk/bucket conservation')+' hypothesis failed: '+JSON.stringify(facts));
 return facts;
}
export async function action(probe,mode) {
 const id=mode==='shear'?'native_shear':mode==='milk'?'native_dispenser_milk':'native_dispenser_feed_birth';
 await probe.case(id,async()=>{
  const d=world.getDimension('overworld'),positions=[];
  d.runCommand('tickingarea add circle 8 80 8 1 lv_probe_fixture true');
  for(let x=6;x<=11;x++)for(let z=7;z<=11;z++)positions.push({x,y:79,z});
  await waitForBlocks(d,positions,()=>wait(10));
  // Check ALL mutation cells from one complete pass before mutating any cell.
  for(let y=80;y<=82;y++)for(const p of positions)if(!d.getBlock({...p,y}))throw Error('fixture air cell unavailable');
  for(const p of positions){d.getBlock(p).setType('minecraft:stone');for(let y=80;y<=82;y++)d.getBlock({...p,y}).setType('minecraft:air');}
  const proofs=new Map(),children=[],sources=[],parents=[],power=[],supplied=[];
  const drop=event=>{for(const item of event.items){const stack=item.getComponent('minecraft:item')?.itemStack;if(stack)proofs.set(item.id,{source:event.entity.id,type:stack.typeId,amount:stack.amount});}};
  const born=event=>{const e=event.entity,p=e.location;if(event.cause===EntityInitializationCause.Born&&e.typeId==='minecraft:cow'&&p.x>=6&&p.x<=12&&p.z>=7&&p.z<=12&&p.y>=79&&p.y<=83)children.push(e.id);};
  world.afterEvents.entityItemDrop.subscribe(drop);world.afterEvents.entitySpawn.subscribe(born);
  try {
   for(let i=0;i<(mode==='feed'?2:1);i++){
    const z=8+i*2,block=d.getBlock({...at,z});block.setPermutation(BlockPermutation.resolve('minecraft:dispenser',{facing_direction:5}));
    const c=block.getComponent('minecraft:inventory')?.container;if(!c)throw Error('native dispenser inventory missing');
    const item=new ItemStack(mode==='shear'?'minecraft:shears':mode==='milk'?'minecraft:bucket':'minecraft:wheat');
    if(mode==='shear'){item.nameTag='Rancher '+probe.identity.probe_uuid;item.setLore(['actual supplied tool']);item.getComponent('minecraft:durability').damage=17;}
    c.setItem(0,item);sources.push(c);supplied.push(item);power.push({x:7,y:80,z});
    const e=d.spawnEntity(mode==='shear'?'minecraft:sheep':'minecraft:cow',{x:9.5,y:80,z:z+.5});e.triggerEvent(mode==='shear'?'spawn_adult':'minecraft:spawn_adult');
    if(e.hasComponent('minecraft:is_baby')||mode==='shear'&&e.hasComponent('minecraft:is_sheared'))throw Error('native fixture animal not eligible adult');parents.push(e);
   }
   await wait(4);for(const p of power)d.getBlock(p).setType('minecraft:redstone_block');
   await wait(20);for(const p of power)d.getBlock(p).setType('minecraft:air');
   // Preserve native mating window, bounded below the harness 1200 tick ceiling.
   if(mode==='feed')await wait(700);
   // Milk ejection anywhere in the loaded private dimension must fail; a
   // distance cutoff cannot hide loose output from this candidate.
   const drops=d.getEntities(mode==='milk'?{type:'minecraft:item'}:{type:'minecraft:item',location:at,maxDistance:8}).map(e=>({id:e.id,stack:e.getComponent('minecraft:item')?.itemStack})).filter(x=>x.stack);
   if(mode==='shear'){
    const wool=drops.filter(x=>x.stack.typeId.endsWith('_wool')),tool=sources[0].getItem(0);
    return assertShear({animal:parents[0].id,sheared:parents[0].hasComponent('minecraft:is_sheared'),wool:wool.reduce((n,x)=>n+x.stack.amount,0),damage:tool?.getComponent('minecraft:durability')?.damage,metadata:tool?.typeId==='minecraft:shears'&&tool.nameTag===supplied[0].nameTag&&JSON.stringify(tool.getLore())===JSON.stringify(supplied[0].getLore()),proven:wool.length>0&&wool.every(x=>{const p=proofs.get(x.id);return p?.source===parents[0].id&&p.type===x.stack.typeId&&p.amount===x.stack.amount;}),proofs:[...proofs]});
   }
   const retained=[];for(const c of sources)for(let slot=0;slot<c.size;slot++){const stack=c.getItem(slot);if(stack)retained.push(stack);}
   const loose=drops.map(x=>x.stack),stacks=[...retained,...loose];
   return assertCow({parents:parents.map(e=>e.id),children,milk:retained.filter(s=>s.typeId==='minecraft:milk_bucket').reduce((n,s)=>n+s.amount,0),looseMilk:loose.filter(s=>s.typeId==='minecraft:milk_bucket').reduce((n,s)=>n+s.amount,0),unspent:stacks.filter(s=>s.typeId===(mode==='feed'?'minecraft:wheat':'minecraft:bucket')).reduce((n,s)=>n+s.amount,0),scope:'Exact dispenser hypothesis only; no eligibility/cooldown/custody/both-parent authority qualification'},mode==='feed');
  } finally {world.afterEvents.entityItemDrop.unsubscribe(drop);world.afterEvents.entitySpawn.unsubscribe(born);}
 });
}
