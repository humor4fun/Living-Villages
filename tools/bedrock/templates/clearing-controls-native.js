// Native module first-path qualification only; never activates production controls.
import {world,system,ItemStack} from '@minecraft/server';
import {createBedrockClearingBackend,clearingItem,clearingStanding,clearingToolDamage} from './construction-clearing-native.js';
import {createClearingControls} from './construction-clearing-runtime.js';
import {canonical} from './construction-clearing.js';
import {inspectTree} from './trees.js';
import {waitForBlocks} from './fixture-blocks.js';
const KEY='lv_probe:controls_clearing',pause=()=>new Promise(r=>system.runTimeout(r,1)),need=(ok,s)=>{if(!ok)throw Error(s);};
const ORE={x:8,y:300,z:8},ROOT={x:8,y:300,z:11},STORE={x:12,y:300,z:8};
const DEPARTURES=[{"at":{"x":8,"y":300,"z":8},"pose":{"x":10.5,"y":300,"z":8.5}},{"at":{"x":7,"y":302,"z":11},"pose":{"x":6.5,"y":300,"z":11.5}},{"at":{"x":8,"y":302,"z":10},"pose":{"x":8.5,"y":300,"z":9.5}},{"at":{"x":8,"y":302,"z":12},"pose":{"x":8.5,"y":300,"z":13.5}},{"at":{"x":9,"y":302,"z":11},"pose":{"x":9.5,"y":300,"z":11.5}},{"at":{"x":8,"y":302,"z":11},"pose":{"x":9.5,"y":300,"z":11.5}},{"at":{"x":8,"y":301,"z":11},"pose":{"x":9.5,"y":300,"z":11.5}},{"at":{"x":8,"y":300,"z":11},"pose":{"x":10.5,"y":300,"z":11.5}}];
const observe=c=>Array.from({length:c.size},(_,n)=>clearingItem(c.getItem(n)));
export async function run(probe){
 const d=world.getDimension('overworld'),block=p=>d.getBlock(p);
 need(DEPARTURES.length===8&&new Set(DEPARTURES.map(r=>canonical(r.at))).size===8&&DEPARTURES.every(({at,pose})=>Math.hypot(pose.x-at.x,pose.y-at.y,pose.z-at.z)<=3.2),'Private departure table exceeds native reach before fixture work');
 const backend=()=>createBedrockClearingBackend({world,entity:id=>world.getEntity(id),block,output:()=>({container:block(STORE).getComponent('minecraft:inventory').container,at:STORE}),
  authorize(o,c,a){need(a.getDynamicProperty('lv_probe:worker')===probe.identity.probe_uuid,'Wrong real worker');need([ORE,ROOT].some(p=>canonical(p)===canonical(c.at)),'Unapproved face');need(Math.hypot(a.location.x-c.at.x,a.location.y-c.at.y,a.location.z-c.at.z)<3.2,'Worker moved out of real reach');need(clearingStanding(a,block,c.at),'Worker support lost: '+JSON.stringify({worker:a.location,target:c.at,floor:block({x:Math.floor(a.location.x),y:Math.floor(a.location.y)-1,z:Math.floor(a.location.z)})?.typeId}));}});
 if(probe.phase==='initial')await probe.case('clearing_controls_approved_native',async()=>{
  need(world.getDynamicProperty(KEY)===undefined,'Foreign checkpoint');d.runCommand('tickingarea add circle 8 300 8 2 lv_clear_live true');
  const places=[];for(let x=6;x<=13;x++)for(let z=7;z<=14;z++)places.push({x,y:300,z});await waitForBlocks(d,places,pause);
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
  const resident={id:a.id,role:'miner'},v={id:probe.identity.probe_uuid,residents:[resident]},project={id:'private',site:{x:8,y:299,z:8}};
  const plan={width:1,height:4,depth:4,blocks:[{x:0,y:1,z:0},{x:0,y:1,z:3}]};
  const stateKey=KEY+':village',read=p=>{const b=block(p),container=b?.getComponent('minecraft:inventory')?.container;return b?{typeId:b.typeId,states:b.permutation.getAllStates(),isAir:b.isAir,waterlogged:b.isWaterlogged,liquid:b.isLiquid,hasInventory:!!container,container}:undefined;};
  const controls=createClearingControls({world,save:()=>world.setDynamicProperty(stateKey,JSON.stringify(v)),read,protectedAt:()=>false,placedAt:p=>controls.placed(p),entity:id=>world.getEntity(id),getStores:()=>[STORE],isClear:()=>v.clearing.cells.every(c=>block(c.at).isAir)});
  // Newly placed native foliage may process update bits before review. Observe
  // a stable initial image; never rewrite states or relax a frozen preimage.
  const initialFaces=[ORE,...tree.logs.map(b=>b.location),...tree.leaves.map(b=>b.location)];
  let last=null,stable=0;
  for(let tick=0;tick<80&&stable<10;tick++){
   await pause();const image=canonical(initialFaces.map(p=>({at:p,typeId:block(p).typeId,states:block(p).permutation.getAllStates()})));
   stable=image===last?stable+1:0;last=image;
  }
  need(stable===10,'Native initial foliage did not stabilize before frozen review');
  const review=controls.review(v,project,plan);for(;;){const result=review.next();if(result.done)break;await pause();}
  need(v.clearing.state==='review'&&v.clearing.cells.length===8,'Full frozen ore/tree review missing');
  const firstFace=v.clearing.cells[0],firstPose=DEPARTURES.find(r=>canonical(r.at)===canonical(firstFace.at))?.pose;
  need(firstPose&&canonical(firstFace.at)===canonical(ORE),'First unconfirmed face must be the prevalidated ore');
  a.teleport(firstPose,{facingLocation:{x:ORE.x+.5,y:ORE.y+.5,z:ORE.z+.5}});await pause();
  need(clearingStanding(a,block,firstFace.at)&&Math.hypot(a.location.x-ORE.x,a.location.y-ORE.y,a.location.z-ORE.z)<=3.2,'Unconfirmed check needs safe eligible worker pose: '+JSON.stringify({tick:system.currentTick,pose:a.location,face:firstFace.at}));
  const frozen=canonical(v.clearing.cells),unconfirmedPack=observe(pack),unconfirmedStore=observe(store);
  controls.approve(v,a.id,'miner');controls.step(v,project,plan);
  need(v.clearing.state==='pending'&&v.clearing.cursor===0&&!v.clearing.operation&&v.clearing.reason.includes('separately confirm'),'Unconfirmed natural source must refuse before native evaluation: '+JSON.stringify({tick:system.currentTick,state:v.clearing.state,cursor:v.clearing.cursor,operation:v.clearing.operation,reason:v.clearing.reason,pose:a.location,face:firstFace.at,placed:controls.placed(firstFace.at),confirmations:v.clearing.naturalConfirmations??null}));
  need(canonical(observe(pack))===canonical(unconfirmedPack)&&canonical(observe(store))===canonical(unconfirmedStore)&&block(ORE).typeId==='minecraft:diamond_ore','Unconfirmed order changed physical custody');
  need(world.getDynamicProperty('living_villages:clearing_native_'+v.clearing.id+'_0_0')===undefined,'Unconfirmed order issued native custody');
  // PRIVATE SAVE INPUT ONLY: model a previously authenticated frozen review.
  // This does not call/bypass production attest(), alter defaults or qualify UI.
  v.clearing={...v.clearing,naturalConfirmations:Object.fromEntries(v.clearing.cells.map(c=>[`${c.at.x},${c.at.y},${c.at.z}`,{order:v.clearing.id,binding:v.clearing.binding,batch:v.clearing.batch??0,before:c.before,player:'preauthorized-fixture-review:'+probe.identity.probe_uuid}]))};
  world.setDynamicProperty(stateKey,JSON.stringify(v));v.clearing=JSON.parse(world.getDynamicProperty(stateKey)).clearing;
  controls.approve(v,a.id,'miner');let lumber=false;
  for(let turn=0;turn<100&&v.clearing.state!=='clear';turn++){
   const order=v.clearing,cell=order.cells[order.cursor];
   if(cell&&!order.operation){
    if(cell.kind==='tree'&&!lumber){resident.role='lumberjack';controls.approve(v,a.id,'lumberjack');lumber=true;}
    const at=cell.at,pose=DEPARTURES.find(r=>canonical(r.at)===canonical(at))?.pose;need(pose,'No prevalidated departure for '+canonical(at));
    a.teleport(pose,{facingLocation:{x:at.x+0.5,y:at.y+0.5,z:at.z+0.5}});await pause();
   }
   controls.step(v,project,plan);need(canonical(v.clearing.cells)===frozen,'Frozen review mutated');
   need(!['pending','cancelled'].includes(v.clearing.state),'Ordinary clearing waits: '+JSON.stringify({tick:system.currentTick,cursor:v.clearing.cursor,pose:a.location,face:cell?.at,reason:v.clearing.reason}));await pause();
  }
  need(v.clearing.state==='clear'&&v.clearing.cursor===8&&!v.clearing.operation,'Ordinary controls did not complete exactly once');
  const ids=v.clearing.cells.map((_,n)=>v.clearing.id+'_0_'+n);
  // Retain both original native stack owners across every component read.
  const nativeTools=[pack.getItem(0),pack.getItem(1)];
  const damage=nativeTools.map((tool,n)=>clearingToolDamage(tool,'Post-harvest native custody slot '+n));
  need(damage[0]===8&&damage[1]===14,'One native use per reviewed face: '+JSON.stringify(damage));
  need(nativeTools.every((tool,n)=>tool.getDynamicProperty('lv_probe:tool')===probe.identity.probe_uuid+':'+n),'Original named tool identity differs');
  const items=Array.from({length:store.size},(_,n)=>store.getItem(n)).filter(Boolean);need(items.filter(i=>i.typeId==='minecraft:diamond').reduce((n,i)=>n+i.amount,0)===1&&items.filter(i=>i.typeId==='minecraft:oak_log').reduce((n,i)=>n+i.amount,0)===3,'Native ore/trunk outputs differ');
  const saved={identity:probe.identity,worker:a.id,ids,order:v.clearing,project,plan,pack:observe(pack),store:observe(store)};world.setDynamicProperty(KEY,JSON.stringify(saved));return {...saved,scope:'Production-default post-approval native work from private preauthorized save input; human attestation UI and crash atomicity not qualified'};
 });
 else await probe.case('clearing_controls_reload_no_replay',async()=>{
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
  const restored=JSON.parse(world.getDynamicProperty(KEY+':village'));need(canonical(restored.clearing)===canonical(saved.order)&&restored.clearing.state==='clear','Completed order changed across reload');
  const restoredControls=createClearingControls({world,save:()=>{throw Error('Terminal order attempted a reload write');},read:p=>{const b=block(p);return b&&{typeId:b.typeId,states:b.permutation.getAllStates()};},protectedAt:()=>false,placedAt:()=>false,entity:id=>world.getEntity(id),getStores:()=>[STORE],isClear:()=>true});
  restoredControls.step(restored,saved.project,saved.plan);
  need(canonical(restored.clearing)===canonical(saved.order),'Terminal order replayed after reload');
  need(canonical(observe(a.getComponent('minecraft:inventory').container))===canonical(saved.pack)&&canonical(observe(block(STORE).getComponent('minecraft:inventory').container))===canonical(saved.store),'Terminal control changed physical custody');
  const service=backend();for(const id of saved.ids)need(service.step(id).settled===false,'Restart must not invent physical receipts or replay');return {worker:a.id,pack:saved.pack,store:saved.store,recovery:'quarantined, no replay',scope:'Clean same-world retention; uncertain source intervals remain quarantined, not production-ready'};
 });
}
