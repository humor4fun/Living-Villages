import {machineSources} from './clerk-sources.js';
import {pumpTier,pumpSpeed} from "./pump-tiers.js";
import {createQuarryVisuals} from "./quarry-visuals.js";
import {createPumpPackets} from "./pump-packets.js";
import {DRILL_BIT,quarryTicks,MACHINE,DIRECTIONS,LIMITS,FUELS,add,posKey,samePos,validPos,distance,detectFrame,framePositions,volume,digPosition,overlapsDig,mineable,plainItem,sameItem,depositPlan,validateMachine,pipeRoutes,PIPE_AXES,pipeAxis,BEND,shapePipes} from "./machinery.js";
import {designMetadata} from "./design-metadata.js";
const PREFIX="living_villages:machine_";
const containers=new Set(["minecraft:chest","minecraft:trapped_chest","minecraft:barrel"]);
const machineId=(kind,at)=>PREFIX+(kind==="quarry" ? "q_" : "p_")+`${at.x}_${at.y}_${at.z}`;
export function installMachinery({world,system,ItemStack,BlockPermutation,ActionFormData,getVillages,observeWork=()=>{},isRoadProtected=()=>false,inventoryLocked=()=>false}) {
  const clocks=new Map(),flights=new Map(),workFaces=new Map(),debits=new WeakSet();
  const records=new Map(),status=new Map(),forms=new Set(),links=new Map();let halted=false,loaded=false,qTurn=0,pTurn=0;
  const dim=()=>world.getDimension("overworld");
  const read=p=>{try{return dim().getBlock(p);}catch{return undefined;}};
  const note=(player,text)=>{if(player?.isValid)player.sendMessage("§6[Living Villages]§r "+text);};
  const key=m=>machineId(m.kind,m.at);
  function put(m,patch={},config=false) {
    if(config&&m.kind==="quarry")clocks.set(key(m),system.currentTick);
    let next={...m,...patch,rev:m.rev+(config ? 1 : 0)};validateMachine(next);if(JSON.stringify(next).length>28000){const core={...next};for(const field of ['clerkSource','clerkGeneration','clerkMachineOutcome','clerkVillage','clerkWorker'])delete core[field];if(JSON.stringify(core).length>28000)throw Error("Machinery record is too large");next=core;}let events=[];try{let projected=next;if(!next.clerkGeneration){const n=world.getDynamicProperty("living_villages:clerkMachineSequence")??0;if(!Number.isSafeInteger(n)||n<0||n>=Number.MAX_SAFE_INTEGER)throw Error("Machine report identity unavailable");world.setDynamicProperty("living_villages:clerkMachineSequence",n+1);projected={...next,clerkGeneration:n+1};}const result=machineSources(m,projected),candidate={...projected,clerkSource:result.meta};if(JSON.stringify(candidate).length<=28000){next=candidate;events=result.events;}}catch{/* Source stays authoritative when reporting is unavailable. */}
    const raw=JSON.stringify(next);if(raw.length>28000)throw new Error("Machinery record is too large");
    world.setDynamicProperty(key(m),raw);Object.assign(m,next);records.set(key(m),m);try{observeWork(m,events);}catch{}return m;
  }
  const visuals=createQuarryVisuals({world,system});
  const resetClock=m=>clocks.set(key(m),system.currentTick);
  function bits(m){
    if(!m.upgrade)return 0;
    if([m.fuel,m.output].some(p=>p&&aliases(p,m.upgrade)))throw Error("Upgrade inventory must be separate from fuel and output");
    const item=nativeContainer(m.upgrade).getItem(0);
    if(item&&item.typeId!==DRILL_BIT)throw Error("Upgrade slot 1 needs Upgrade Drill Bits or must be empty");
    return item?.amount??0;
  }
  function remove(m){try{observeWork(m,m.clerkSource?machineSources(m,m).events:[]);}catch{}visuals.clear(key(m));clocks.delete(key(m));flights.delete(key(m));world.setDynamicProperty(key(m),undefined);records.delete(key(m));status.delete(key(m));}
  function get(kind,at,create=false) {
    const id=machineId(kind,at);if(records.has(id))return records.get(id);if(!create)return;
    if([...records.values()].filter(m=>m.kind===kind).length>=LIMITS[kind==="quarry" ? "quarries" : "pumps"])throw new Error("World machinery limit reached");
    if(kind==="quarry" && at.y< -56)throw new Error("Place the quarry at least eight blocks above the world's minimum height");
    const m={schema:1,kind,at:{...at},running:false,rev:0,...(kind==="quarry" ? {frame:null,depth:at.y>=-48 ? 16 : 8,cursor:0,fuelCredit:0,fuel:null,output:null,pending:null} : {direction:"north"})};
    resetClock(m);return put(m);
  }
  const active=m=>world.getAllPlayers().some(p=>p.dimension.id==="minecraft:overworld" && distance(p.location,m.at)<=64);
  const nativeContainer=p=>{const b=read(p);if(!b)throw new Error("Container area unloaded");if(!containers.has(b.typeId))throw new Error("Linked chest/barrel is missing");const c=b.getComponent("minecraft:inventory")?.container;if(!c)throw new Error("Container unavailable");return c;};
  // Adjacent double-chest halves expose the same native inventory. Excluding
  // adjacent chest endpoints also avoids self-transfers without relying on JS
  // wrapper identity, which is not stable across native getComponent calls.
  const aliases=(a,b)=>samePos(a,b) || distance(a,b)<=1 && Math.abs(a.x-b.x)+Math.abs(a.y-b.y)+Math.abs(a.z-b.z)===1 && [a,b].every(p=>["minecraft:chest","minecraft:trapped_chest"].includes(read(p)?.typeId)) && [a,b].some(p=>read(p)?.getComponent("minecraft:inventory")?.container?.size>27);
  const locked=p=>inventoryLocked(p)||[...records.values()].some(m=>m.kind==="quarry" && m.pending && [m.fuel,m.output].some(c=>samePos(c,p) || distance(c,p)<=1));
  function protectedAt(at) {
    if(isRoadProtected(at))return true;
    const villages=getVillages();if(!villages)throw new Error("Village protection data unavailable");
    return villages.some(v=>[...v.completed,...(v.pending ? [v.pending] : [])].some(b=>{
      const p=designMetadata(b.id,b.variant,b.palette,b.layoutSeed ?? 0,b.decorVersion ?? 0),o=b.origin;
      return at.x>=o.x && at.x<o.x+p.width && at.y>=o.y && at.y<o.y+p.height && at.z>=o.z && at.z<o.z+p.depth;
    }));
  }
  function frameReady(m) {
    if(!m.frame)throw new Error("Detect a complete frame first");
    for(const p of framePositions(m.frame)) {
      const b=read(p);if(!b)throw new Error("Quarry frame area unloaded");
      if(b.typeId!==(samePos(p,m.at) ? MACHINE.quarry : MACHINE.frame))throw new Error("Quarry frame broken");
    }
    const at=digPosition(m.frame,Math.min(m.cursor,volume(m.frame,m.depth)-1));
    for(const x of [m.frame.minX+1,m.frame.maxX-1])for(const z of [m.frame.minZ+1,m.frame.maxZ-1])if(!read({x,y:at.y,z}))throw new Error("Excavation area unloaded");
  }
  function checkChanges(container,changes) {
    for(const c of changes) {
      if(c.slot>=container.size)throw new Error("Recovery container changed size");
      const item=plainItem(container.getItem(c.slot),ItemStack);
      if(!sameItem(item,c.before) && !sameItem(item,c.after))throw new Error("Recovery conflict: a recorded slot changed; restore its saved contents before retrying");
    }
  }
  function applyChanges(container,changes) {
    for(const c of changes)if(!sameItem(plainItem(container.getItem(c.slot),ItemStack),c.after))container.setItem(c.slot,c.after ? new ItemStack(c.after.typeId,c.after.amount) : undefined);
  }
  function recover(m,verified=false) {
    const t=m.pending;if(!t)return;
    if(!active(m))throw new Error("Quarry area unloaded or no nearby player");
    if(!verified) {
      for(const p of framePositions(m.frame))if(!read(p))throw new Error("Quarry frame area unloaded");
      for(const x of [m.frame.minX+1,m.frame.maxX-1])for(const z of [m.frame.minZ+1,m.frame.maxZ-1])if(!read({x,y:t.at.y,z}))throw new Error("Excavation area unloaded");
    }
    const b=read(t.at);if(!b)throw new Error("Excavation area unloaded");
    if(inventoryLocked(m.output)||inventoryLocked(m.fuel))throw Error("Worker inventory operation is recovering");
    const output=nativeContainer(m.output),fuel=nativeContainer(m.fuel);
    if(aliases(m.output,m.fuel))throw new Error("Fuel and output must be separate inventories");
    if(protectedAt(t.at))throw new Error("Village building protects this location");
    if(t.phase!=="harvested") {
      if(t.phase==="removing") {
        if(!debits.has(t))throw Error("Uncertain quarry removal; preserve the saved operation and work face for administrator reconciliation. Never retry the debit.");
      } else {
        if(t.phase!=="prepared")throw Error("Legacy quarry intent has no extraction receipt; preserve its bytes and reconcile before retrying. No block or inventory is changed.");
        if(!b.permutation.matches(t.block.typeId,t.block.states)||!mineable(b))throw Error("Recovery conflict: excavation block changed; preserve player edits");
        checkChanges(output,t.output);checkChanges(fuel,t.fuel);
        put(m,{pending:{...t,phase:"removing"}});
        const removing=m.pending;
        try {b.setType("minecraft:air");}
        catch(error) {
          // A synchronous unchanged read proves this call did not remove the block.
          // After restart an unresolved 'removing' intent never gets this privilege.
          if(b.permutation.matches(t.block.typeId,t.block.states))put(m,{pending:{...t,phase:"prepared"}});
          throw error;
        }
        debits.add(removing);
      }
      put(m,{pending:{...m.pending,phase:"harvested"}});
    }
    // Harvested is authoritative: even an identical replacement is someone else's
    // block. Recovery may credit the one original harvest but NEVER touches terrain.
    checkChanges(output,t.output);checkChanges(fuel,t.fuel);
    // Only new operations animate before credit. Legacy pending journals retain
    // their original recovery behavior. No visual has inventory or world drops.
    if(t.animate && t.output.length) {
      if(!flights.has(key(m)))flights.set(key(m),system.currentTick);
      const age=system.currentTick-flights.get(key(m));
      visuals.draw(key(m),m,t.at,Math.min(1,age/5));
      if(age<5){status.set(key(m),"Lifting native harvest");return;}
    }
    applyChanges(fuel,t.fuel);applyChanges(output,t.output);
    put(m,{cursor:t.nextCursor,fuelCredit:t.credit,pending:null,clerkMachineOutcome:{state:"committed",id:m.clerkSource?.active?.pending?.id},running:m.running && read(m.at)?.typeId===MACHINE.quarry});
    flights.delete(key(m));workFaces.delete(key(m));resetClock(m);
    try {dim().playSound("dig.stone",t.at);}catch{/* Cosmetic only. */}
  }
  function quarry(m) {
    if(!active(m))throw new Error("Quarry area unloaded or no nearby player");
    if(m.pending){recover(m);if(!m.pending)status.set(key(m),"Saved operation recovered");return;}
    if(!m.running)return;
    frameReady(m);
    if(m.cursor>=volume(m.frame,m.depth)){put(m,{running:false},true);status.set(key(m),"Complete");return;}
    if(!m.fuel || !m.output)throw new Error("Link separate fuel and output chests");
    if(aliases(m.fuel,m.output))throw new Error("Fuel and output must be separate inventories");
    const output=nativeContainer(m.output),fuel=nativeContainer(m.fuel),at=digPosition(m.frame,m.cursor),block=read(at);
    if(!block)throw new Error("Excavation area unloaded");
    if(locked(m.fuel) || locked(m.output))throw new Error("A chest is reserved for another quarry's recovery");
    if(protectedAt(at))throw new Error("Village building protects this location");
    if(block.isAir){workFaces.delete(key(m));resetClock(m);put(m,{cursor:m.cursor+1});return;}
    if(!mineable(block))throw new Error("Blocked by "+block.typeId+"; liquids, containers and protected/nonterrain blocks need attention");
    const count=bits(m),duration=quarryTicks(count);
    const face=JSON.stringify([at,block.typeId,block.permutation.getAllStates(),count]);
    if(workFaces.has(key(m))&&workFaces.get(key(m))!==face)resetClock(m);
    workFaces.set(key(m),face);
    visuals.draw(key(m),m,at);
    if(!clocks.has(key(m)))resetClock(m);
    const drops=world.gameRules.doTileDrops===false ? [] : world.getLootTableManager().generateLootFromBlock(block,new ItemStack("minecraft:diamond_pickaxe",1));
    if(!drops)throw new Error("The quarry's diamond drill cannot harvest this block");
    const plan=depositPlan(output,drops,ItemStack);if(!plan)throw new Error("Output storage full");
    let credit=m.fuelCredit,consumed=[];
    if(!credit) {
      for(let slot=0;slot<fuel.size;slot++) {
        const item=fuel.getItem(slot),units=FUELS[item?.typeId];if(!units)continue;
        let before;try {before=plainItem(item,ItemStack);}catch{continue;}
        credit=units;consumed=[{slot,before,after:item.amount>1 ? {typeId:item.typeId,amount:item.amount-1} : null}];break;
      }
      if(!credit)throw new Error("Fuel chest needs coal, charcoal, coal blocks, blaze rods, dried kelp blocks, logs, planks or sticks");
    }
    if(system.currentTick-clocks.get(key(m))<duration-5){status.set(key(m),`Drilling: ${duration/20}s · ${Math.min(count,6)}/6 effective bits (${count} stored)`);return;}
    const pending={phase:"prepared",animate:true,at,block:{typeId:block.typeId,states:block.permutation.getAllStates()},output:plan,fuel:consumed,nextCursor:m.cursor+1,credit:credit-1};
    put(m,{pending});recover(m,true);
  }
  const strokes=new Map();
  function pumpVisual(m,state,tier) {
    const id=key(m),now=system.currentTick;
    if(state==="extracting"||state==="pushing")strokes.set(id,{state,until:now+Math.max(1,Math.ceil(10/pumpSpeed(tier??m.packet?.tier??(pumpTier(read(m.at)?.typeId)||1))))});
    else if(strokes.get(id)?.until>now)state=strokes.get(id).state;
    else strokes.delete(id);
    try {
      const b=read(m.at);
      if(pumpTier(b?.typeId)>0 && b.permutation.getAllStates()["living_villages:direction"]===m.direction)
        b.setPermutation(BlockPermutation.resolve(read(m.at).typeId,{...b.permutation.getAllStates(),"living_villages:motion":state}));
    } catch { /* Visual failures never interrupt transport or its journal. */ }
  }
  const packets=createPumpPackets({visual:pumpVisual,world,read,container:nativeContainer,save:put,locked,aliases,controllerReady:(m,direction)=>pumpTier(read(m.at)?.typeId)>0&&read(m.at).permutation.getAllStates()["living_villages:direction"]===direction});
  function pump(m) {
    if(m.packet){status.set(key(m),packets.step(m));return;}
    if(system.currentTick%20!==0)return;
    if(!m.running)return;if(!active(m))throw new Error("Pump area unloaded or no nearby player");
    if(!pumpTier(read(m.at)?.typeId))throw new Error("Pump missing");
    if(read(m.at).permutation.getAllStates()["living_villages:direction"]!==m.direction)throw new Error("Pump arrow changed; choose its direction again");
    const routes=pipeRoutes(read,m.at,m.direction);
    if(locked(routes.source))throw new Error("Source reserved for another recovery");
    routes.containers=routes.containers.filter(p=>!aliases(p,routes.source)&&!locked(p));
    if(!routes.containers.length)throw new Error("Connect the arrow side to an output chest with matching pipe ports; rotate old pipes with empty-hand sneak-use");
    status.set(key(m),packets.inject(m,routes,pumpTier(read(m.at).typeId)));
  }
  function tick(includePumps=true,includeQuarries=true) {
    if(halted || !loaded)return;
    if(system.currentTick%20===0)for(const m of records.values())try{if(m.clerkSource)observeWork(m,machineSources(m,m).events);}catch{}
    if(includePumps)for(const m of records.values())if(m.kind==="pump")pumpVisual(m,m.packet||m.running?"waiting":"idle");
    for(const m of records.values())if(m.kind==="quarry"&&(!active(m)||!m.running&&!m.pending)){resetClock(m);visuals.clear(key(m));}
    for(const m of records.values())if(!m.pending && !m.packet && active(m)) {
      const b=read(m.at);
      if(b && (m.kind==="pump"?!pumpTier(b.typeId):b.typeId!==MACHINE.quarry))try{remove(m);}catch(error){status.set(key(m),"Machine retirement will retry: "+error);}
    }
    const eligible=[...records.values()].filter(m=>(m.running || m.pending || m.packet) && active(m));
    const quarries=includeQuarries?eligible.filter(m=>m.kind==="quarry"):[],pumps=includePumps?eligible.filter(m=>m.kind==="pump"):[];
    for(const [list,start,run] of [[quarries,qTurn,quarry],[pumps,pTurn,pump]])for(let i=0;i<Math.min(list===pumps?64:4,list.length);i++) {
      const m=list[(start+i)%list.length];
      if(!m.running && !m.pending && !m.packet)continue;
      try {
        if(!m.pending && !m.packet && (m.kind==="pump"?!pumpTier(read(m.at)?.typeId):read(m.at)?.typeId!==MACHINE.quarry))throw new Error("Machine missing or unloaded");
        run(m);
      } catch(error){resetClock(m);visuals.clear(key(m));status.set(key(m),String(error.message ?? error));}
    }
    if(includeQuarries)qTurn=quarries.length ? (qTurn+4)%quarries.length : 0;if(includePumps)pTurn=pumps.length ? (pTurn+4)%pumps.length : 0;
  }
  const context=(player,m)=>player.isValid && player.dimension.id==="minecraft:overworld" && distance(player.location,m.at)<=8 && (m.kind==="pump"?pumpTier(read(m.at)?.typeId)>0:read(m.at)?.typeId===MACHINE.quarry) && records.get(key(m))===m;
  function ensureFrame(m) {
    if(m.running || m.pending || m.cursor)throw new Error("Stop the machine; an excavated frame stays pinned until the controller is dismantled");
    const frame=detectFrame(read,m.at),next={...m,frame};
    if([...records.values()].some(other=>other!==m && other.kind==="quarry" && overlapsDig(next,other)))throw new Error("Another quarry already reserves this excavation area");
    put(m,{frame},true);
  }
  async function menu(player,m) {
    if(forms.has(player.id))return;forms.add(player.id);
    try {
      while(context(player,m) && !halted) {
        const revision=m.rev;
        const body=m.kind==="quarry" ? `${status.get(key(m)) ?? "Stopped"}\n${m.running ? "Enabled" : "Stopped"} · Fuel reserve: ${m.fuelCredit} blocks\nFrame: ${m.frame ? `${m.frame.minX},${m.frame.minZ} → ${m.frame.maxX},${m.frame.maxZ}` : "not detected"}\nDepth: ${m.depth} · Progress: ${m.cursor}/${m.frame ? volume(m.frame,m.depth) : "?"}\nFuel: ${m.fuel ? posKey(m.fuel) : "not linked"}\nOutput: ${m.output ? posKey(m.output) : "not linked"}\nUpgrade slot: ${m.upgrade ? posKey(m.upgrade)+" slot 1" : "not linked (zero bits)"} · 2s base, −0.25s per bit, six effective bits / 0.5s minimum. Excess bits stay reusable.\n\nUse a complete 4–17 block outer frame with this controller at one corner. Link separate nearby chests/barrels. One coal or charcoal mines 32 solid blocks; other fuels last different times. Liquid/protected blocks pause work. Work resumes when storage and loaded areas are available.${m.pending ? "\nA saved operation needs recovery; linked chests are reserved from pumps." : ""}` : `${status.get(key(m)) ?? "Stopped"}\n${m.running ? "Enabled" : "Stopped"} · Tier ${pumpTier(read(m.at)?.typeId)} · ${pumpSpeed(pumpTier(read(m.at)?.typeId))} blocks/s · Output arrow: ${m.direction}\n\nPlace the source chest directly behind the arrow. Connect the arrow side to pipes and destination chests/barrels. All six pump directions work. Pipes connect only through two ports, straight or bent; side stores and branches never connect. Place against the matching face or sneak-use an empty hand to rotate old pipes. Older pipes default to vertical. Click a free tip to turn it. Bridge offset tips with one straight pipe. One native item travels in persistent packet custody at its captured tier speed. The original stack is briefly escrowed and its remainder returned before departure; a full/missing source pauses this return. Output merges compatible native stacks before empty slots. Repair the pinned route and replace a destroyed pump at its original coordinates; no automatic rerouting or uncertain-handoff replay. Packet: ${m.packet ? `${m.packet.id} · ${m.packet.phase} · ${m.packet.index}/${m.packet.path.length-1} at ${posKey(m.packet.path[m.packet.index])}` : "none"}. Limit: 128 pipe segments including bends. Pumps need no fuel in this first version.`;
        const form=new ActionFormData().title(m.kind==="quarry" ? "Framed quarry" : "Directional item pump").body(body).button(m.running ? "Pause" : "Start / retry");
        if(m.kind==="quarry")form.button("Detect rectangular frame").button("Link fuel chest").button("Link output chest").button("Change depth (before digging)").button("Link upgrade slot (chest/barrel slot 1)");
        else {form.button("Review / recover packet");for(const direction of Object.keys(DIRECTIONS))form.button("Arrow: "+direction);form.button("Return packet to original source");}
        form.button("Close");const result=await form.show(player);if(result.canceled || !context(player,m))return;
        if(m.rev!==revision){note(player,"Another player changed this machine. Open it again.");return;}
        if(result.selection===0) {
          if(!m.running && m.kind==="quarry"){frameReady(m);if(!m.fuel || !m.output)throw new Error("Link fuel and output chests first");}
          resetClock(m);put(m,{running:!m.running,...(m.kind==="quarry"?{manualPaused:m.running}:{})},true);
        } else if(m.kind==="quarry") {
          if(result.selection===1)ensureFrame(m);
          else if([2,3,5].includes(result.selection)) {
            if(m.running || m.pending)throw new Error("Pause and finish recovery before changing chest links");
            links.set(player.id,{id:key(m),role:result.selection===2 ? "fuel" : result.selection===3 ? "output" : "upgrade",rev:m.rev,until:system.currentTick+600});note(player,"Interact with a chest/barrel within eight blocks of the quarry to link it.");return;
          } else if(result.selection===4) {
            if(m.running || m.pending || m.cursor)throw new Error("Depth is pinned after digging starts");
            const depths=[8,16,32,64].filter(n=>m.at.y-n>=-64),depth=depths[(depths.indexOf(m.depth)+1)%depths.length],next={...m,depth};
            if([...records.values()].some(o=>o!==m && o.kind==="quarry" && overlapsDig(next,o)))throw new Error("Depth would overlap another quarry");put(m,{depth},true);
          } else return;
        } else {
          if(result.selection===8){if(m.packet)status.set(key(m),packets.cancel(m));continue;}
          if(result.selection===1){if(m.packet)status.set(key(m),packets.recover(m));continue;}
          const direction=Object.keys(DIRECTIONS)[result.selection-2];if(!direction)return;
          if(m.running)throw new Error("Pause the pump before changing direction");
          if(m.packet&&direction!==m.packet.direction)throw new Error("Restore only the saved packet arrow; return or deliver custody before rerouting");
          put(m,{direction},true);read(m.at).setPermutation(BlockPermutation.resolve(read(m.at).typeId,{"living_villages:direction":direction}));
        }
      }
    } catch(error){note(player,String(error.message ?? error));}
    finally{forms.delete(player.id);}
  }
  world.beforeEvents.playerInteractWithBlock.subscribe(event=>{
    if(halted || !loaded || event.player.dimension.id!=="minecraft:overworld")return;
    const repair=event.block.typeId===MACHINE.pipe && event.player.isSneaking && !event.itemStack;
    if(repair) {
      event.cancel=true;if(event.isFirstEvent===false)return;
      const player=event.player,at={...event.block.location},before=event.block.permutation.getAllStates();
      system.run(()=>{try {
        if(!player.isValid || player.dimension.id!=="minecraft:overworld" || distance(player.location,at)>8)return;
        const block=read(at);if(block?.typeId!==MACHINE.pipe || JSON.stringify(block.permutation.getAllStates())!==JSON.stringify(before))return;
        const axes=Object.keys(PIPE_AXES),axis=axes[(axes.indexOf(pipeAxis(block))+1)%axes.length];
        orient(block,PIPE_AXES[axis][0],0);
        note(player,`Pipe axis: ${axis.toUpperCase()}. Only its two end ports connect; extend a free end to bend it.`);
      }catch(error){note(player,String(error.message ?? error));}});return;
    }
    const player=event.player,block=event.block,kind=block.typeId===MACHINE.quarry ? "quarry" : pumpTier(block.typeId)>0 ? "pump" : undefined,link=links.get(player.id);
    if(!kind && !(link && containers.has(block.typeId)))return;
    if(kind && player.isSneaking && event.itemStack)return;
    event.cancel=true;if(event.isFirstEvent===false)return;
    const at={...block.location};system.run(()=>{
      try {
        if(!player.isValid || player.dimension.id!=="minecraft:overworld")return;
        if(kind){if(distance(player.location,at)<=8 && read(at)?.typeId===MACHINE[kind])void menu(player,get(kind,at,true));return;}
        links.delete(player.id);const m=records.get(link.id);
        if(!m || link.until<system.currentTick || m.rev!==link.rev || !context(player,m) || distance(at,m.at)>LIMITS.links || m.running || m.pending)throw new Error("Chest linking expired or the machine changed; try again");
        nativeContainer(at);const others=["fuel","output","upgrade"].filter(role=>role!==link.role).map(role=>m[role]).filter(Boolean);
        if(others.some(other=>aliases(at,other)))throw new Error("Choose separate fuel/output/upgrade inventories");
        put(m,{[link.role]:at},true);note(player,"Linked "+link.role+" chest at "+posKey(at));
      }catch(error){note(player,String(error.message ?? error));}
    });
  });
  world.beforeEvents.playerBreakBlock.subscribe(event=>{
    if(event.block.dimension.id!=="minecraft:overworld" || event.block.typeId!==MACHINE.quarry)return;
    const m=get("quarry",event.block.location);if(m?.pending){event.cancel=true;note(event.player,"The quarry has a saved operation to recover before dismantling.");}
  });
  world.afterEvents.playerLeave.subscribe(event=>{links.delete(event.playerId);forms.delete(event.playerId);});
  function orient(block,face,bend){
    block.setPermutation(BlockPermutation.resolve(MACHINE.pipe,{...block.permutation.getAllStates(),"minecraft:block_face":face,[BEND]:bend}));
  }
  world.afterEvents.playerPlaceBlock.subscribe(event=>{
    if(event.block.dimension.id!=="minecraft:overworld")return;
    if(event.block.typeId===MACHINE.pipe)shapePipes(read,event.block.location,orient);
    const kind=event.block.typeId===MACHINE.quarry ? "quarry" : pumpTier(event.block.typeId)>0 ? "pump" : undefined;
    const m=kind && get(kind,event.block.location);if(m)try{put(m,{running:false},true);}catch(error){halted=true;console.error("[Living Villages] Machine replacement save failed: "+error);}
  });
  world.afterEvents.playerBreakBlock.subscribe(event=>{
    if(event.dimension.id!=="minecraft:overworld")return;
    if(event.brokenBlockPermutation?.type.id===MACHINE.pipe)
      shapePipes(read,event.block.location,orient,event.brokenBlockPermutation);
    for(const kind of ["quarry","pump"]) {
      const m=get(kind,event.block.location);if(!m)continue;
      try {if(m.pending||m.packet){put(m,{running:false},true);if(m.packet)note(event.player,`Packet journal retained. Replace the pump at ${posKey(m.at)} with arrow ${m.packet.direction}, repair its pipes and review custody.`);}else remove(m);}catch(error){halted=true;console.error("[Living Villages] Machine removal save failed: "+error);}
    }
  });
  system.run(()=>{
    try {
      for(const id of world.getDynamicPropertyIds().filter(id=>id.startsWith(PREFIX))) {
        const m=validateMachine(JSON.parse(world.getDynamicProperty(id)));if(key(m)!==id)throw new Error("Machine save key mismatch");records.set(id,m);resetClock(m);try{observeWork(m,m.clerkSource?machineSources(m,m).events:[]);}catch{}
      }
      for(const kind of ["quarry","pump"])if([...records.values()].filter(m=>m.kind===kind).length>LIMITS[kind==="quarry" ? "quarries" : "pumps"])throw new Error("Too many saved machines");
      loaded=true;
    } catch(error){halted=true;console.error("[Living Villages] Machinery paused; saved records preserved: "+error);}
  });
  system.runInterval(()=>{
    if(halted||!loaded)return;
    for(const m of records.values())if(m.kind==="quarry"&&m.pending?.animate&&flights.has(key(m))&&active(m))
      visuals.draw(key(m),m,m.pending.at,Math.min(1,(system.currentTick-flights.get(key(m)))/5));
  },1);
  system.runInterval(()=>tick(true,system.currentTick%5===0),1);
  return {tick,records,status,get,put,menu,detect:ensureFrame,recover,packets,bits,isHalted:()=>halted};
}
