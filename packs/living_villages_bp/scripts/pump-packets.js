import {pumpSpeed} from "./pump-tiers.js";
import {MACHINE,add,matchesPipe} from "./machinery.js";
export const PACKET_ENTITY="living_villages:pump_packet";
// JSON records describe custody, never encode/rebuild an ItemStack. The native
// carrier's two private slots are the authoritative payload through every phase.
export function createPumpPackets({world,read,container,save,controllerReady,aliases,locked=()=>false,visual=()=>{}}){
 const show=(m,state,tier=m.packet?.tier??1)=>{try{visual(m,state,tier);}catch{/* Presentation never participates in custody. */}};
 const center=p=>({x:p.x+.5,y:p.y+.5,z:p.z+.5});
 const position=(p,units=p.units??p.index*20)=>{
   const i=Math.floor(units/20),a=center(p.path[i]),b=center(p.path[i+1]??p.path[i]);
   return add(a,{x:b.x-a.x,y:b.y-a.y,z:b.z-a.z},(units%20)/20);
 };
 const at=(entity,p)=>["x","y","z"].every(k=>Math.abs(entity.location[k]-p[k])<.001);
 const change=(m,patch)=>save(m,{packet:{...m.packet,...patch}});
 function owner(m){const p=m.packet,e=world.getEntity(p.carrier);if(!e?.isValid||e.typeId!==PACKET_ENTITY)throw Error(`Load native packet ${p.id} at ${p.path[p.index].x},${p.path[p.index].y},${p.path[p.index].z}; never replace a missing carrier`);const c=e.getComponent("minecraft:inventory")?.container;if(!c||c.size!==2)throw Error("Native packet custody inventory unavailable");return {e,c};}
 function finish(m,e,c){const returning=m.packet.returning;if(c.getItem(0)||c.getItem(1))throw Error("Packet still owns native items; repair its stores");save(m,{packet:null,clerkMachineOutcome:{state:returning?"cancelled":"committed",id:m.clerkSource?.active?.pending?.id},...(returning?{running:false}:{})});e.remove();return returning?"Native packet returned; pump paused":"Native packet delivered; custody empty";}
 function route(m){
  const p=m.packet;
  if(!controllerReady(m,p.direction))throw Error("Replace the original pump and restore its saved arrow to resume this packet");
  for(let i=1;i<p.path.length-1;i++){
   const block=read(p.path[i]);
   if(!block)throw Error("Packet waiting: load its entire pinned route");
   if(block.typeId!==MACHINE.pipe||!matchesPipe(block,p.path,i))
    throw Error("Packet waiting: restore the pinned pipe ports; cargo cannot switch lines");
  }
  const endpoint=p.returning?p.source:p.path.at(-1);
  if(!p.returning&&aliases(endpoint,p.source))throw Error("Keep the source and output inventories separate");
  if(locked(endpoint))throw Error("Output is recovering another operation");
  return container(endpoint);
 }
 function capacity(c,item){for(const empty of [false,true])for(let i=0;i<c.size;i++){const old=c.getItem(i);if(empty?!old:old&&old.isStackableWith(item)&&old.amount<old.maxAmount)return true;}return false;}
 function inject(m,routes,tier=1){
  pumpSpeed(tier);
  const source=container(routes.source),destination=container(routes.containers[0]);
  if(typeof source.moveItem!=="function")throw Error("Native custody API unavailable; source untouched");
  let slot=-1,item;for(let i=0;i<source.size;i++){const value=source.getItem(i);if(value&&capacity(destination,value)){slot=i;item=value;break;}}
  if(slot<0)throw Error("Source empty or output full; free compatible capacity");
  const e=world.getDimension("overworld").spawnEntity(PACKET_ENTITY,center(m.at)),c=e.getComponent("minecraft:inventory")?.container;
  if(!c||c.size!==2){e.remove();throw Error("Native packet carrier unavailable; source untouched");}
  const packet={version:1,id:e.id,carrier:e.id,phase:"prepared",source:routes.source,path:[{...m.at},...routes.pipes,routes.containers[0]],direction:m.direction,index:0,units:0,tier,count:item.amount};
  try{save(m,{packet});}catch(error){e.remove();throw error;}
  // Bedrock has no count-limited native move. Escrow the exact original stack
  // atomically, split only inside private native custody, and return the remainder
  // BEFORE the single-item packet can move. No player inventory is ever locked.
  source.moveItem(slot,0,c);
  change(m,{phase:"split"});const result=step(m);show(m,"extracting");return result;
 }
 function step(m){
  const {e,c}=owner(m);let p=m.packet;
  if(p.phase==="prepared"){
   if(!c.getItem(0)&&!c.getItem(1))throw Error("Extraction intent uncertain; no replay. Inspect source, then use Review / recover packet");
   if(c.getItem(1))throw Error("Prepared escrow has an unexpected staged item; preserve carrier");
   change(m,{phase:"split",count:c.getItem(0).amount});p=m.packet; // Native escrow proves ownership; never debit the source again.
  }
  if(p.phase==="split"){
   let original=c.getItem(0),one=c.getItem(1);
   if(p.count===1){if(!one&&original)c.moveItem(0,1,c);}
   else{
    if(!original||![p.count,p.count-1].includes(original.amount))throw Error("Private split journal conflict; preserve carrier for recovery");
    if(!one){if(original.amount!==p.count)throw Error("Private split incomplete; preserve native custody");one=original.clone();one.amount=1;c.setItem(1,one);}
    if(one.amount!==1)throw Error("Private split quantity conflict; preserve custody");
    // Native clone preserves even opaque/non-mergeable components. Stackability
    // governs external admission, not the identity of our protected staged clone.
    // Staged copies cannot leave this private inventory. Canonicalize the split
    // from the recorded original quantity, including write-then-throw recovery.
    if(original.amount===p.count){original.amount=p.count-1;c.setItem(0,original);}
   }
   if(c.getItem(1)?.amount!==1)throw Error("Packet must own exactly one native item");
   change(m,{phase:"return"});p=m.packet;
  }
  if(p.phase==="return"){
   if(c.getItem(0)){
    if(locked(p.source))throw Error("Return escrow waiting for source recovery; inventory remains accessible");
    c.transferItem(0,container(p.source));
    if(c.getItem(0))throw Error("Return escrow waiting: restore source chest and free compatible capacity; packet has not departed");
   }
   change(m,{phase:"transit"});return "One native item injected; remainder returned to source";
  }
  if(p.phase==="arrival"){
   if(!c.getItem(1))return finish(m,e,c);
   change(m,{phase:"paused"});throw Error("Native arrival uncertain; no replay. Item remains in packet custody; inspect output and Review / recover packet");
  }
  if(p.phase==="paused")throw Error("Native handoff paused; inspect output and choose Review / recover packet");
  if(!m.running)throw Error("Packet paused; start the original pump to resume");
  const target=route(m);
  if(p.phase==="moving"){
   const units=p.nextUnits??p.next*20;
   if(!at(e,position(p,units)))e.teleport(position(p,units));
   change(m,{phase:"transit",index:Math.floor(units/20),units,next:undefined,nextUnits:undefined});return "Native packet movement recovered";
  }
  if(!at(e,position(p)))throw Error("Native carrier position changed; preserve packet and repair its recorded location");
  const units=p.units??p.index*20,limit=(p.path.length-1)*20;
  if(p.returning?units>0:units<limit){
   const nextUnits=Math.max(0,Math.min(limit,units+(p.returning?-1:1)*pumpSpeed(p.tier??1)));
   // Persist intent before moving the projection. A write-then-throw is recovered,
   // never applied as another increment after reload.
   change(m,{phase:"moving",nextUnits});e.teleport(position(p,nextUnits));
   change(m,{phase:"transit",index:Math.floor(nextUnits/20),units:nextUnits,nextUnits:undefined});
   return `Native packet ${nextUnits/20}/${p.path.length-1} · ${pumpSpeed(p.tier??1)} blocks/s`;
  }
  const item=c.getItem(1);if(item?.amount!==1)throw Error("Packet custody changed; no fabricated replacement");
  if(!capacity(target,item))throw Error("Output full; one native item waits at the destination end");
  change(m,{phase:"arrival"});c.transferItem(1,target);
  if(c.getItem(1)){change(m,{phase:"transit"});throw Error("Output capacity changed; native item remains in packet");}
  const result=finish(m,e,c);if(!p.returning)show(m,"pushing",p.tier??1);return result;
 }
 function recover(m){
  const {e,c}=owner(m);
  if(m.packet.phase==="prepared"&&!c.getItem(0)&&!c.getItem(1))return finish(m,e,c);
  if(m.packet.phase==="paused"||m.packet.phase==="arrival"){
   if(!c.getItem(1))return finish(m,e,c);
   if(c.getItem(1).amount!==1||c.getItem(0))throw Error("Repair custody before acknowledging a handoff");
   change(m,{phase:"transit"});return "Previous native intent acknowledged; retained item can make a new admission attempt";
  }
  return step(m);
 }
 function cancel(m){const {c}=owner(m);if(m.packet.phase!=="transit"||c.getItem(0)||c.getItem(1)?.amount!==1)throw Error("Finish native escrow/intent review before returning custody");save(m,{packet:{...m.packet,returning:true},running:true});return "Return requested; repair pinned pipes and original source; pump pauses after return";}
 return {inject,step,recover,cancel,capacity};
}
