// Native module first-path qualification only; never activates production controls.
import {world,system,ItemStack} from '@minecraft/server';
import {createBedrockClearingBackend,clearingItem,clearingStanding,clearingToolDamage} from './construction-clearing-native.js';
import {canonical} from './construction-clearing.js';
import {inspectTree} from './trees.js';
import {waitForBlocks} from './fixture-blocks.js';
const KEY='lv_probe:live_clearing',pause=()=>new Promise(r=>system.runTimeout(r,1)),need=(ok,s)=>{if(!ok)throw Error(s);};
const ORE={x:8,y:300,z:8},ROOT={x:8,y:300,z:11},STORE={x:12,y:300,z:8};
const observe=c=>Array.from({length:c.size},(_,n)=>clearingItem(c.getItem(n)));
export async function run(probe){
 const d=world.getDimension('overworld'),block=p=>d.getBlock(p);
 const backend=()=>createBedrockClearingBackend({world,entity:id=>world.getEntity(id),block,output:()=>({container:block(STORE).getComponent('minecraft:inventory').container,at:STORE}),permit:()=>true,
  authorize(o,c,a){need(a.getDynamicProperty('lv_probe:worker')===probe.identity.probe_uuid,'Wrong real worker');need([ORE,ROOT].some(p=>canonical(p)===canonical(c.at)),'Unapproved face');need(Math.hypot(a.location.x-c.at.x,a.location.y-c.at.y,a.location.z-c.at.z)<3.2,'Worker moved out of real reach');need(clearingStanding(a,block,c.at),'Worker support lost: '+JSON.stringify({worker:a.location,target:c.at,floor:block({x:Math.floor(a.location.x),y:Math.floor(a.location.y)-1,z:Math.floor(a.location.z)})?.typeId}));}});
 if(probe.phase==='initial')await probe.case('clearing_live_two_faces',async()=>{
  need(world.getDynamicProperty(KEY)===undefined,'Foreign checkpoint');d.runCommand('tickingarea add circle 8 300 8 2 lv_clear_live true');
  const places=[];for(let x=7;x<=12;x++)for(let z=7;z<=12;z++)places.push({x,y:300,z});await waitForBlocks(d,places,pause);
  for(const p of places){need(block(p).typeId==='minecraft:air','Foreign fixture block');block({...p,y:299}).setType('minecraft:stone');}
  block(ORE).setType('minecraft:diamond_ore');block({...ROOT,y:299}).setType('minecraft:dirt');for(let n=0;n<3;n++)block({...ROOT,y:300+n}).setType('minecraft:oak_log');
  for(const [dx,dz]of [[1,0],[-1,0],[0,1],[0,-1]])block({x:ROOT.x+dx,y:302,z:ROOT.z+dz}).setType('minecraft:oak_leaves');
  const scan=inspectTree(p=>{const b=block(p);return b&&{typeId:b.typeId,isAir:b.isAir,states:b.permutation.getAllStates()};},ROOT);let tree;for(;;){const v=scan.next();if(v.done){tree=v.value;break;}await pause();}need(tree,'Native constructed tree must pass real recognition');
  block(STORE).setType('minecraft:barrel');
  // Publish the placed collision shapes before the native actor/ray procedure.
  await pause();await pause();
  const store=block(STORE).getComponent('minecraft:inventory').container;need(observe(store).every(x=>x===null),'Occupied store');
  const a=d.spawnEntity('minecraft:villager_v2',{x:9.5,y:300,z:9.5});a.setDynamicProperty('lv_probe:worker',probe.identity.probe_uuid);const pack=a.getComponent('minecraft:inventory')?.container;need(pack&&pack.size>=4,'Real living worker native inventory unavailable');
  for(const [slot,type]of [[0,'diamond_pickaxe'],[1,'diamond_axe']]){const tool=new ItemStack('minecraft:'+type);tool.nameTag='Original native '+type;tool.setLore([probe.identity.probe_uuid]);tool.setDynamicProperty('lv_probe:tool',probe.identity.probe_uuid+':'+slot);const durability=tool.getComponent('minecraft:durability');need(durability,'Fixture tool lacks durability: '+type);durability.damage=7;need(clearingToolDamage(tool,'Fixture equipment '+type)===7,'Initial tool damage differs');pack.setItem(slot,tool);}
  const service=backend(),ids=[];
  for(const [n,at,tool,kind]of [[0,ORE,'pickaxe','terrain'],[1,ROOT,'axe','tree']]){
   // Keep the ore adjacent; stand two cells east of the trunk so the eye ray
   // enters the approved bottom log below its top, rather than the log above.
   // No diagonal cast past the other fixture source, canopy or collector.
   const pose={x:at.x+(kind==='tree'?2.5:1.5),y:at.y,z:at.z+0.5},target={x:at.x+0.5,y:at.y+0.5,z:at.z+0.5};
   a.teleport(pose,{facingLocation:target});await pause();await pause();
   need(clearingStanding(a,block,at),'Face-adjacent worker support changed: '+JSON.stringify(a.location));
   const eye=a.getHeadLocation(),distance=Math.hypot(target.x-eye.x,target.y-eye.y,target.z-eye.z);
   const direction={x:(target.x-eye.x)/distance,y:(target.y-eye.y)/distance,z:(target.z-eye.z)/distance};
   const hit=d.getBlockFromRay(eye,direction,{maxDistance:3.5,includeLiquidBlocks:true});
   need(hit&&canonical(hit.block.location)===canonical(at),'Published private face obstructed: '+JSON.stringify({pose:a.location,eye,target,direction,hit:hit?.block?.location,type:hit?.block?.typeId}));
   const o={id:probe.identity.probe_uuid,batch:0,cursor:n,staff:a.id},cell={at,before:canonical({typeId:block(at).typeId,states:block(at).permutation.getAllStates()}),tool,kind};const op=service.begin(o,cell);ids.push(op.id);const result=service.step(op.id);need(result.settled,'Real harvest did not settle: '+result.reason);need(block(at).isAir,'Approved real source retained');
  }
  // Retain both original native stack owners across every component read.
  const nativeTools=[pack.getItem(0),pack.getItem(1)];
  const damage=nativeTools.map((tool,n)=>clearingToolDamage(tool,'Post-harvest native custody slot '+n));
  need(damage[0]===8&&damage[1]===8,'One actual slot use per native tool: '+JSON.stringify(damage));
  need(nativeTools.every((tool,n)=>tool.getDynamicProperty('lv_probe:tool')===probe.identity.probe_uuid+':'+n),'Original named tool identity differs');
  const items=Array.from({length:store.size},(_,n)=>store.getItem(n)).filter(Boolean);need(items.length===2&&items.some(i=>i.typeId==='minecraft:diamond'&&i.amount===1)&&items.some(i=>i.typeId==='minecraft:oak_log'&&i.amount===1),'Native ore/trunk outputs differ');
  const saved={identity:probe.identity,worker:a.id,ids,pack:observe(pack),store:observe(store)};world.setDynamicProperty(KEY,JSON.stringify(saved));return {...saved,scope:'Real module live source/tool/native transfer path; no production activation or crash qualification'};
 });
 else await probe.case('clearing_live_reload_quarantines_no_replay',async()=>{
  const saved=JSON.parse(world.getDynamicProperty(KEY));need(canonical(saved.identity)===canonical(probe.identity),'Foreign identity');
  // The driver may enter at tick zero, before the original chunk entities load.
  // Infrastructure only: never spawn a substitute or touch physical custody.
  d.runCommand('tickingarea add circle 8 300 8 2 lv_clear_reload true');
  let a,lastRead='not yet loaded';
  for(let tick=0;tick<180;tick++){
   await pause();
   let candidate,ready=false;
   try{
    ready=!!(block(ORE)&&block(ROOT)&&block(STORE)?.getComponent('minecraft:inventory')?.container);
    if(ready)candidate=world.getEntity(saved.worker);
   }catch(error){lastRead=error.message;}
   if(candidate?.isValid){
    need(candidate.id===saved.worker&&candidate.getDynamicProperty('lv_probe:worker')===probe.identity.probe_uuid,'Original worker identity changed; preserve world');
    a=candidate;break;
   }
  }
  need(a?.isValid,'Original worker absent after 180 readiness ticks; preserve world: '+lastRead);
  need(block(ORE).isAir&&block(ROOT).isAir,'Physical source differs');need(canonical(observe(a.getComponent('minecraft:inventory').container))===canonical(saved.pack),'Original tool/pack differs');need(canonical(observe(block(STORE).getComponent('minecraft:inventory').container))===canonical(saved.store),'Original collector differs');
  const service=backend();for(const id of saved.ids)need(service.step(id).settled===false,'Restart must not invent physical receipts or replay');return {worker:a.id,pack:saved.pack,store:saved.store,recovery:'quarantined, no replay',scope:'Clean same-world retention; uncertain source intervals remain quarantined, not production-ready'};
 });
}
