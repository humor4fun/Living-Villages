import {miningTool} from "./worker-catalog.js";
import {TREE_LOGS,ROOTS,inspectTree,chopAttempt,key,encodeTreeJob,decodeTreeJob} from "./trees.js";
import {designMetadata} from "./design-metadata.js";
import {stumpParts,validateStumps,createStumpStore,stumpBlock} from "./stumps.js";

const INDEX="living_villages:tree_jobs",jobKey=id=>`living_villages:tree_job_${id}`;
const signature=(player,item)=>JSON.stringify([player.selectedSlotIndex,item?.typeId,item?.nameTag,item?.getComponent("minecraft:durability")?.damage,item?.getComponent("minecraft:enchantable")?.getEnchantments().map(e=>[e.type.id,e.level]),player.getEffect("haste")?.amplifier,player.getEffect("mining_fatigue")?.amplifier,player.isInWater,player.isOnGround]);
const sectionKey=p=>`living_villages:placed_${Math.floor(p.x/16)}_${Math.floor(p.y/16)}_${Math.floor(p.z/16)}`;
const bit=p=>((p.y%16+16)%16)*256+((p.z%16+16)%16)*16+(p.x%16+16)%16;
const registry=raw=>{
  if(raw===undefined)return [];
  const ids=JSON.parse(raw);
  if(!Array.isArray(ids) || ids.length>4 || ids.some(id=>typeof id!=="string" || !/^[a-z0-9_]+$/.test(id)) || new Set(ids).size!==ids.length)throw new Error("Invalid tree-job index");
  return ids;
};
export function installTreeFelling({world,system,ItemStack,BlockPermutation,getVillages,isRoadProtected=()=>false}) {
  const sessions=new Map(),locks=new Map(),running=new Set(),knownJobs=new Map();
  const stumps=createStumpStore(world);
  let scans=0,jobSequence=0,halted=false,migrating=false;
  const notify=(player,text)=>system.run(()=>{if(player.isValid)player.onScreenDisplay.setActionBar(text);});
  const read=(dimension,at)=>{
    try {
      const block=dimension.getBlock(at);if(!block)return undefined;
      return {typeId:block.typeId,states:block.permutation.getAllStates(),waterlogged:block.isWaterlogged};
    } catch {return undefined;}
  };
  const placedAt=at=>{
    const value=world.getDynamicProperty(sectionKey(at));
    if(value===undefined)return false;
    if(typeof value!=="string" || value.length>1024 || /[^0-9a-f]/.test(value))return true;
    const index=bit(at);return !!((parseInt(value[Math.floor(index/4)] ?? "0",16)) & (1 << (index%4)));
  };
  const markPlaced=(at,placed)=>{
    const name=sectionKey(at),index=bit(at),offset=Math.floor(index/4);
    let value=world.getDynamicProperty(name) ?? "";
    if(typeof value!=="string" || value.length>1024 || /[^0-9a-f]/.test(value))throw new Error("Invalid placed-timber record");
    if(!placed && offset>=value.length)return;
    value=value.padEnd(offset+1,"0");
    const n=parseInt(value[offset],16),mask=1 << (index%4);
    const next=placed ? n|mask : n & ~mask;
    if(next===n)return;
    value=(value.slice(0,offset)+next.toString(16)+value.slice(offset+1)).replace(/0+$/,"");
    world.setDynamicProperty(name,value || undefined);
  };
  const protectedAt=at=>{
    if(isRoadProtected(at))return true;
    const villages=getVillages();if(!villages)return true;
    return villages.some(v=>[...v.completed,...(v.pending ? [v.pending] : [])].some(b=>{
      const p=designMetadata(b.id,b.variant,b.palette,b.layoutSeed ?? 0,b.decorVersion ?? 0),o=b.origin;
      return at.x>=o.x && at.x<o.x+p.width && at.z>=o.z && at.z<o.z+p.depth && at.y>=o.y && at.y<o.y+p.height;
    }));
  };
  const same=(block,entry)=>block?.typeId===entry.typeId && Object.entries(entry.states).every(([name,value])=>name==="update_bit" || block.states[name]===value);
  const lockKey=at=>`minecraft:overworld:${key(at)}`;
  const start=(event)=>{
    const {player,block}=event;
    const mode=player.getGameMode();
    if(halted || block.dimension.id!=="minecraft:overworld" || mode.toLowerCase()!=="survival" || !TREE_LOGS.has(block.typeId) || stumps.get(block.location)===block.typeId || placedAt(block.location) || protectedAt(block.location)) {sessions.delete(player.id);return;}
    const item=event.heldItemStack ?? event.itemStack;
    const target=lockKey(block.location),tool=signature(player,item),old=sessions.get(player.id);
    if(old?.target===target && old.tool===tool)return old;
    const session={target,tool,started:system.currentTick,hits:0,status:"pending",at:{...block.location},player,dimension:block.dimension};
    sessions.set(player.id,session);
    if(scans>=4) {session.status="ordinary";return session;}
    scans++;
    system.runJob((function*(){
      try {
        session.plan=yield* inspectTree(at=>read(block.dimension,at),session.at,{protectedAt,placedAt});
        session.status=session.plan ? "tree" : "ordinary";
      } catch {session.status="ordinary";}
      finally {scans--;}
    })());
    return session;
  };
  const persist=(id,job)=>{
    const value=JSON.stringify(job);if(value.length>30000)throw new Error("Tree journal too large");
    world.setDynamicProperty(jobKey(id),value);
  };
  // Cancelled native breaks cause no wear. Apply one ordinary tool use when
  // accepting a harvest, keeping the original stack for transaction rollback.
  function toolUse(player,expected) {
    const slot=player.selectedSlotIndex,inventory=player.getComponent("minecraft:inventory")?.container;
    const before=inventory?.getItem(slot);
    if(!player.isValid || signature(player,before)!==expected)throw new Error("Held tool changed");
    const item=before?.clone(),durability=item?.getComponent("minecraft:durability");
    if(!durability || durability.unbreakable)return {commit(){},undo(){}};
    const level=item.getComponent("minecraft:enchantable")?.getEnchantment("unbreaking")?.level ?? 0;
    if(Math.random()*100>=durability.getDamageChance(Math.min(3,level)))return {commit(){},undo(){}};
    const damage=durability.damage+(item.typeId.endsWith("_sword") ? 2 : 1);
    if(damage<durability.maxDurability)durability.damage=damage;
    return {commit(){inventory.setItem(slot,damage>=durability.maxDurability ? undefined : item);},undo(){inventory.setItem(slot,before);}};
  }
  function cutStump(event,type) {
    event.cancel=true;
    const {player,block}=event,at={...block.location},lock=lockKey(at),expected=signature(player,event.itemStack);
    locks.set(lock,"stump");
    system.run(()=>{
      let before,spawned,wear;
      try {
        if(block.typeId!==type || stumps.get(at)!==type)return;
        wear=toolUse(player,expected);before=block.permutation;
        block.setType("minecraft:air");
        if(world.gameRules.doTileDrops!==false)spawned=block.dimension.spawnItem(new ItemStack(type.replace(/_log$/,"_planks"),2),{x:at.x+0.5,y:at.y+0.5,z:at.z+0.5});
        stumps.set(at,null);wear.commit();
      } catch(error) {
        if(spawned?.isValid)spawned.remove();
        if(before && block.typeId==="minecraft:air") {block.setPermutation(before);stumps.set(at,type);}
        wear?.undo();
        console.warn("[Living Villages] Stump cut postponed: "+error);
      } finally {locks.delete(lock);}
    });
  }
  function removeJob(id) {
    const ids=registry(world.getDynamicProperty(INDEX));
    world.setDynamicProperty(INDEX,JSON.stringify(ids.filter(item=>item!==id)));
    world.setDynamicProperty(jobKey(id),undefined);
    knownJobs.delete(id);
    for(const [at,owner] of locks)if(owner===id)locks.delete(at);
  }
  function runJob(id,job) {
    if(running.has(id))return;
    const entries=decodeTreeJob(job),dimension=world.getDimension("overworld");
    if(job.stumps) {
      validateStumps(job.stumps);
      if(job.stumps.some(s=>TREE_LOGS.has(s.typeId))) {
        job.stumps=job.stumps.map(s=>({...s,typeId:stumpBlock(s.typeId),states:{}}));persist(id,job);
      }
    }
    for(const entry of entries)locks.set(lockKey(entry.location),id);
    for(const stump of job.stumps ?? [])locks.set(lockKey(stump.location),id);
    knownJobs.set(id,job);running.add(id);
    system.runJob((function*(){
      try {
        // Idempotent preparation handles reloads before the first batch.
        for(const stump of job.stumps ?? []) {
          const current=read(dimension,stump.location);if(!current)return;
          if(placedAt(stump.location) || protectedAt(stump.location))continue;
          if(same(current,stump.source) || (TREE_LOGS.has(current.typeId) && stumps.get(stump.location)===current.typeId && stumpBlock(current.typeId)===stump.typeId)) {
            dimension.getBlock(stump.location).setPermutation(BlockPermutation.resolve(stump.typeId,{}));
          }
          if(read(dimension,stump.location)?.typeId===stump.typeId)stumps.set(stump.location,null);
        }
        while(job.cursor<entries.length) {
          const batch=entries.slice(job.cursor,job.cursor+32),edits=[],drops=[],spawned=[];
          // An unloaded batch waits intact until somebody loads its chunks again.
          if(batch.some(entry=>!read(dimension,entry.location)))return;
          try {
            const loot=world.getLootTableManager();
            for(const entry of batch) {
              const current=read(dimension,entry.location);
              if(!same(current,entry) || placedAt(entry.location) || protectedAt(entry.location))continue;
              const block=dimension.getBlock(entry.location),before=block.permutation;
              const natural=loot.generateLootFromBlockPermutation(before) ?? [];
              if(TREE_LOGS.has(entry.typeId) || ROOTS.has(entry.typeId)) {
                drops.push(new ItemStack(entry.typeId,1));
                drops.push(...natural.filter(item=>item.typeId!==entry.typeId));
              } else if(entry.typeId.endsWith("_leaves") || entry.typeId==="minecraft:azalea_leaves_flowered") {
                // Deliberate feature: leaf blocks AND ordinary sapling/fruit loot.
                drops.push(new ItemStack(entry.typeId,1));
                drops.push(...natural.filter(item=>item.typeId!==entry.typeId));
              } else drops.push(...natural);
              block.setType(entry.waterlogged ? "minecraft:water" : "minecraft:air");
              edits.push({location:entry.location,before,after:entry.waterlogged ? "minecraft:water" : "minecraft:air"});
            }
            if(world.gameRules.doTileDrops!==false) {
              const counts=new Map();for(const item of drops)counts.set(item.typeId,(counts.get(item.typeId) ?? 0)+item.amount);
              for(const [typeId,count] of counts) {
                const max=new ItemStack(typeId,1).maxAmount;
                for(let left=count;left>0;left-=max)spawned.push(dimension.spawnItem(new ItemStack(typeId,Math.min(left,max)),job.dropAt));
              }
            }
          } catch(error) {
            for(const entity of spawned)if(entity.isValid)entity.remove();
            for(const edit of edits.reverse()) {
              const block=dimension.getBlock(edit.location);
              if(block?.typeId===edit.after)block.setPermutation(edit.before);
            }
            throw error;
          }
          // Removed blocks won't pay out again if a save interrupts this checkpoint.
          job.cursor+=batch.length;persist(id,job);
          yield;
        }
        removeJob(id);
      } catch(error) {console.warn(`[Living Villages] Tree harvest paused: ${error}`);}
      finally {running.delete(id);}
    })());
  }
  function resume() {
    if(halted || !getVillages())return;
    try {
      for(const id of registry(world.getDynamicProperty(INDEX))) {
        if(running.has(id))continue;
        const job=knownJobs.get(id) ?? JSON.parse(world.getDynamicProperty(jobKey(id)));
        runJob(id,job);
      }
    } catch(error) {halted=true;console.error(`[Living Villages] Tree journal not loaded: ${error}`);}
  }
  world.afterEvents.playerStartBreakingBlock.subscribe(start);
  world.afterEvents.playerCancelBreakingBlock.subscribe(event=>{
    const session=sessions.get(event.player.id);
    if(session?.target===lockKey(event.block.location) && !session.harvest) {
      sessions.delete(event.player.id);
      if(session.hits)notify(event.player,"Tree chop reset — keep chopping the same log.");
    }
  });
  world.beforeEvents.playerBreakBlock.subscribe(event=>{
    const {player,block}=event;
    if(block.dimension.id!=="minecraft:overworld")return;
    if(locks.has(lockKey(block.location))) {event.cancel=true;return;}
    if(player.getGameMode().toLowerCase()==="survival" && stumps.get(block.location)===block.typeId) {cutStump(event,block.typeId);return;}
    if(halted || !TREE_LOGS.has(block.typeId) || placedAt(block.location) || protectedAt(block.location))return;
    const session=start(event);if(!session || session.status==="ordinary")return;
    const complete=chopAttempt(session,system.currentTick);
    if(session.status==="pending" || !complete) {
      event.cancel=true;
      notify(player,session.status==="pending" ? "Checking tree…" : `Felling tree: ${Math.min(2,session.hits)}/3 — keep chopping`);
      return;
    }
    event.cancel=true;
    const plan=session.plan,stumpList=stumpParts(plan),stumpKeys=new Set(stumpList.map(s=>key(s.location)));
    const entries=[...plan.attachments,...plan.leaves,...plan.logs].filter(b=>!stumpKeys.has(key(b.location)));
    if(plan.logs.some(entry=>!same(read(block.dimension,entry.location),entry) || placedAt(entry.location) || protectedAt(entry.location))) {sessions.delete(player.id);return;}
    const ids=registry(world.getDynamicProperty(INDEX));
    const reserved=[...sessions.values()].filter(s=>s.harvest).length;
    if(ids.length+reserved>=4 || entries.some(entry=>locks.has(lockKey(entry.location)))) {event.cancel=true;notify(player,"Other trees are falling — try again shortly.");return;}
    try {
      const id=`${Math.floor(world.getAbsoluteTime())}_${jobSequence++}_${Math.random().toString(36).slice(2,8)}`;
      const job=encodeTreeJob(entries,plan.dropAt);
      job.stumps=stumpList;
      if(JSON.stringify(job).length>30000)throw new Error("Tree journal too large");
      // Cancel every native break so the retained base never drops as a log.
      // Before-events cannot write world properties: commit on the next tick.
      for(const entry of entries)locks.set(lockKey(entry.location),id);
      for(const stump of stumpList)locks.set(lockKey(stump.location),id);
      session.harvest={id,job};
      system.run(()=>{
        let wear;
        try {
          if(sessions.get(player.id)!==session)throw new Error("Chopper left");
          if(plan.logs.some(entry=>!same(read(block.dimension,entry.location),entry) || placedAt(entry.location) || protectedAt(entry.location)))throw new Error("Tree changed");
          wear=toolUse(player,session.tool);
          const current=registry(world.getDynamicProperty(INDEX));
          persist(id,job);world.setDynamicProperty(INDEX,JSON.stringify([...current,id]));wear.commit();
          runJob(id,job);
          notify(player,"Timber! Chop the stump separately for two planks.");
        } catch(error) {
          wear?.undo();removeJob(id);
          console.warn("[Living Villages] Tree harvest could not start: "+error);
        } finally {sessions.delete(player.id);}
      });
    } catch(error) {event.cancel=true;sessions.delete(player.id);console.warn(`[Living Villages] Tree setup: ${error}`);}
  });
  world.afterEvents.playerBreakBlock.subscribe(event=>{
    if(event.dimension.id!=="minecraft:overworld")return;
    try {markPlaced(event.block.location,false);} catch(error) {console.warn(`[Living Villages] Timber tracking: ${error}`);}
    try {stumps.set(event.block.location,null);} catch(error) {console.warn("[Living Villages] Stump tracking: "+error);}
    sessions.delete(event.player.id);
  });
  world.afterEvents.playerPlaceBlock.subscribe(event=>{
    if(event.dimension.id==="minecraft:overworld" && (TREE_LOGS.has(event.block.typeId) || ROOTS.has(event.block.typeId) || miningTool(event.block.typeId) || event.block.typeId.endsWith("_sapling") || event.block.typeId==="minecraft:mangrove_propagule")) {
      try {stumps.set(event.block.location,null);markPlaced(event.block.location,true);} catch(error) {halted=true;console.error(`[Living Villages] Tree felling paused: ${error}`);}
    }
  });
  world.afterEvents.playerLeave.subscribe(event=>sessions.delete(event.playerId));
  function migrateLegacy() {
    if(migrating || halted || !getVillages())return;migrating=true;
    system.runJob((function*(){
      try {
        const dimension=world.getDimension("overworld");let count=0;
        for(const entry of stumps.entries()) {
          if(++count%16===0)yield;
          const at=entry.location;if(locks.has(lockKey(at)))continue;
          const current=read(dimension,at);if(!current)continue;
          if(current.typeId===entry.typeId && !placedAt(at) && !protectedAt(at)) {
            dimension.getBlock(at).setPermutation(BlockPermutation.resolve(stumpBlock(entry.typeId),{}));
          }
          stumps.set(at,null);
        }
      }catch(error){console.warn("[Living Villages] Legacy stump conversion will retry: "+error);}
      finally{migrating=false;}
    })());
  }
  system.run(()=>{resume();migrateLegacy();});
  system.runInterval(()=>{resume();migrateLegacy();},100);
  return {placedAt:p=>halted||locks.has(lockKey(p))||placedAt(p)};
}
