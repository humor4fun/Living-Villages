// Native containers hold the items; JSON holds locations and transfer journals only.
export const GRAVE="living_villages:gravestone",GRAVE_STORAGE="living_villages:grave_inventory";
const PREFIX="living_villages:grave_",META="living_villages:grave_record",SAFE="living_villages:grave_safe";
const EQUIPMENT=["Head","Chest","Legs","Feet","Offhand"],MAX_GRAVES=512;
const replaceable=new Set(["air","water","flowing_water","lava","flowing_lava","short_grass","tallgrass","snow_layer","vine","deadbush"].map(s=>"minecraft:"+s));
const hazard=id=>/lava|fire|cactus|magma|campfire|portal|powder_snow|sweet_berry/.test(id);
const cell=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
const same=(a,b)=>a.x===b.x && a.y===b.y && a.z===b.z;
const center=p=>({x:p.x+.5,y:p.y+.1,z:p.z+.5});
const container=e=>e.getComponent("minecraft:inventory")?.container;
const read=(o,k)=>{const raw=o.getDynamicProperty(k);return typeof raw==="string" ? JSON.parse(raw) : undefined;};
const write=(o,k,v)=>o.setDynamicProperty(k,v===undefined ? undefined : JSON.stringify(v));

// Presentation only: keep the recorded name and all inventory journals intact.
// Two short lines bound adjacent native nameplates; never allow formatting or
// control characters to hide/reorder another player's label.
export function graveNameLines(name) {
  const plain=String(name ?? "").replace(/§[\s\S]?/gu,"").replace(/[\u0000-\u001f\u007f-\u009f\u200b-\u200f\u202a-\u202e\u2060-\u206f\ufeff]/gu,"").replace(/\s+/gu," ").trim() || "Player";
  const chars=Array.from(plain),bounded=chars.length>16 ? [...chars.slice(0,15),"…"] : chars;
  return [bounded.slice(0,8).join(""),bounded.slice(8).join("")].filter(Boolean);
}

export function installGravestones({world,system,BlockPermutation}) {
  let records=new Map(),loaded=false,ready=false,serial=0;
  const notice=(p,m)=>p?.sendMessage("§7[Gravestones] §r"+m);
  const warn=error=>console.warn("[Living Villages] Gravestones: "+error);
  const dimension=r=>world.getDimension(r.dimension);
  function save(r,entity){write(world,PREFIX+r.id,r);if(entity)write(entity,META,r);records.set(r.id,r);}
  function load(){
    if(loaded)return;
    const next=new Map();
    for(const key of world.getDynamicPropertyIds().filter(k=>k.startsWith(PREFIX) && k!==SAFE)){
      // Other feature properties never share this prefix. Invalid data pauses us.
      const r=read(world,key);if(!r || r.schema!==1 || key!==PREFIX+r.id || !r.at || !r.death || !["capturing","ready","releasing","released"].includes(r.phase))throw new Error("Unrecognized grave record "+key);
      next.set(r.id,r);
    }
    records=next;loaded=true;
  }
  function arm(){if(world.gameRules.keepInventory!==true)world.gameRules.keepInventory=true;ready=false;load();ready=world.gameRules.keepInventory===true;}
  function block(d,p){try{return d.getBlock(p);}catch{return undefined;}}
  function within(d,p){const h=d.heightRange;return !h || p.y>=h.min && p.y<h.max;}
  function reserved(d,p,id){return [...records.values()].some(r=>r.id!==id && r.dimension===d.id && r.phase!=="released" && same(r.at,p));}
  function spot(d,at,id){
    for(let dy=0;dy<=2;dy++)for(let radius=0;radius<=4;radius++)for(let x=-radius;x<=radius;x++)for(let z=-radius;z<=radius;z++){
      if(Math.max(Math.abs(x),Math.abs(z))!==radius)continue;
      const p={x:at.x+x,y:at.y+dy,z:at.z+z},b=within(d,p) && block(d,p);
      if(b && replaceable.has(b.typeId) && !reserved(d,p,id))return p;
    }
  }
  function safeDrop(d,p){
    const b=block(d,p),above=block(d,{...p,y:p.y+1}),below=block(d,{...p,y:p.y-1});
    return b && above && below && (b.typeId===GRAVE || b.isAir) && above.isAir && below.isSolid && below.typeId!==GRAVE && !hazard(below.typeId);
  }
  function releaseSpot(d,at,player){
    for(const dy of [0,-1,1,-2,2])for(let radius=0;radius<=4;radius++)for(let x=-radius;x<=radius;x++)for(let z=-radius;z<=radius;z++){
      if(Math.max(Math.abs(x),Math.abs(z))!==radius)continue;
      const p={x:at.x+x,y:at.y+dy,z:at.z+z};if(safeDrop(d,p))return p;
    }
    if(player?.dimension.id===d.id){const p=cell(player.location);if(Math.hypot(p.x-at.x,p.y-at.y,p.z-at.z)<=8 && safeDrop(d,p))return p;}
  }
  function storage(r){
    let e=r.entity && world.getEntity(r.entity);
    if(e?.isValid && e.typeId===GRAVE_STORAGE && read(e,META)?.id===r.id)return e;
    e=dimension(r).getEntities({type:GRAVE_STORAGE,location:center(r.at),maxDistance:10}).find(e=>read(e,META)?.id===r.id);
    if(e){r.entity=e.id;save(r,e);}return e;
  }
  function label(r,e){
    const b=block(dimension(r),r.at);
    // Reuse the native carrier: no spawn/identify window for a second helper,
    // and no extra entity that could survive the one native inventory release.
    const text=r.phase!=="released" && b?.typeId===GRAVE ? graveNameLines(r.name).join("\n") : "";
    if(text && r.phase!=="releasing"){
      const at=center(r.at);
      if(e.dimension.id!==r.dimension || Math.hypot(e.location.x-at.x,e.location.y-at.y,e.location.z-at.z)>.01)e.teleport(at,{dimension:dimension(r)});
    }
    if(e.nameTag!==text)e.nameTag=text;
  }
  function snapshot(r,p){
    const inv=container(p),eq=p.getComponent("minecraft:equippable");
    if(!inv || inv.size>49)throw new Error("Unsupported player inventory; retained items were left with their owner");
    r.slots=[];for(let i=0;i<inv.size;i++)if(inv.getItem(i))r.slots.push(i);
    r.equipment=[];
    for(let i=0;i<EQUIPMENT.length;i++){
      const slot=EQUIPMENT[i],item=eq?.getEquipment(slot);
      if(item)r.equipment.push({slot,target:49+i,type:item.typeId,amount:item.amount,original:item.nameTag ?? null,token:`§0LV:${r.id}:${slot}`});
    }
    r.snapshotted=true;save(r);
  }
  function equipMove(tx,eq,inv,target){
    if(tx.done)return;
    let source=eq.getEquipment(tx.slot),dest=target.getItem(tx.target);
    if(!dest){
      // A player may have moved a marked item after an interrupted handoff.
      // Find that same native stack rather than copying a replacement item.
      for(let i=0;i<inv.size;i++)if(inv.getItem(i)?.nameTag===tx.token){inv.moveItem(i,tx.target,target);dest=target.getItem(tx.target);break;}
    }
    if(!dest){
      const moved=EQUIPMENT.find(slot=>eq.getEquipment(slot)?.nameTag===tx.token),slot=moved ?? tx.slot;
      source=eq.getEquipment(slot);
      if(!source)throw new Error("Equipment is temporarily unavailable");
      if(source.nameTag!==tx.token){
        if(source.typeId!==tx.type || source.amount!==tx.amount || (source.nameTag ?? null)!==tx.original)throw new Error("Equipment changed before capture; retained items are safe with their owner");
        source.nameTag=tx.token;if(eq.setEquipment(slot,source)===false)throw new Error("Could not mark equipment");
      }
      // A unique temporary name makes the copy/clear handoff recoverable. The
      // original name is restored before the sealed grave can ever be opened.
      source=eq.getEquipment(slot);if(source?.nameTag!==tx.token)throw new Error("Equipment changed during capture");
      target.setItem(tx.target,source);dest=target.getItem(tx.target);
    }
    if(!dest || dest.typeId!==tx.type || dest.amount!==tx.amount || ![tx.token,tx.original].includes(dest.nameTag ?? null))throw new Error("Unexpected equipment in sealed storage");
    for(const slot of EQUIPMENT)if(eq.getEquipment(slot)?.nameTag===tx.token && eq.setEquipment(slot,undefined)===false)throw new Error("Could not clear transferred equipment");
    for(let i=0;i<inv.size;i++)if(inv.getItem(i)?.nameTag===tx.token)inv.setItem(i,undefined);
    if(dest.nameTag===tx.token){dest.nameTag=tx.original ?? undefined;target.setItem(tx.target,dest);}
    tx.done=true;
  }
  function capture(r,p){
    if(r.phase!=="capturing")return;
    if(!r.snapshotted)snapshot(r,p);
    const d=dimension(r);
    if(!within(d,r.at)){
      // Default world spawn uses Y=32767 until native terrain chooses a height.
      // Resolve it only in a loaded column; never query/spawn an out-of-world carrier.
      const top=d.getTopmostBlock({x:r.at.x,z:r.at.z});if(!top)return;
      r.at={...r.at,y:Math.min(top.location.y+1,d.heightRange.max-1)};save(r);
    }
    let e=storage(r);
    if(!e){
      // An existing carrier might simply be unloaded. Never create a replacement.
      if(r.entity)return;
      const at=spot(d,r.at,r.id);if(!at)return;
      r.at=at;save(r);
      e=d.spawnEntity(GRAVE_STORAGE,center(at));
      // Identify the empty carrier before any inventory is moved into it.
      r.entity=e.id;write(e,META,r);save(r,e);
    }
    const b=block(d,r.at);if(!b)return;
    if(b.typeId!==GRAVE){if(!replaceable.has(b.typeId))return;b.setPermutation(BlockPermutation.resolve(GRAVE));}
    attempt(()=>label(r,e));
    const target=container(e),inv=container(p),eq=p.getComponent("minecraft:equippable");
    if(!target || target.size<54 || !inv)throw new Error("Inventory container unavailable");
    for(const slot of r.slots){
      // Native slot-to-slot moves preserve full ItemStack data. An occupied
      // destination acknowledges a move interrupted before the journal write.
      if(!target.getItem(slot) && !r.moved?.includes(slot)){
        if(!inv.getItem(slot))throw new Error("Inventory changed before capture could finish");
        inv.moveItem(slot,slot,target);
      }
      r.moved ??= [];if(!r.moved.includes(slot))r.moved.push(slot);save(r,e);
    }
    for(const tx of r.equipment){if(!eq)throw new Error("Equipment container unavailable");equipMove(tx,eq,inv,target);save(r,e);}
    r.phase="ready";save(r,e);
    notice(p,`Your grave is at ${r.at.x}, ${r.at.y}, ${r.at.z} (${r.dimension.replace("minecraft:","")}). Break it to release your items.`);
  }
  function death(player){
    // Actual deaths only: vanilla damage, totems and resurrection remain native.
    if(!ready || world.gameRules.keepInventory!==true)return;
    load();
    const pending=[...records.values()].find(r=>r.owner===player.id && r.phase==="capturing");
    if(pending){capture(pending,player);return;}
    if(records.size>=MAX_GRAVES){notice(player,"Grave limit reached. Your items remain with you; recover older graves first.");return;}
    const death={dimension:player.dimension.id,...cell(player.location)};
    let at=cell(player.location),d=player.dimension;
    if(!within(d,at)){
      const safe=read(player,SAFE);
      if(safe){d=world.getDimension(safe.dimension);at=cell(safe);}
      else {d=world.getDimension("minecraft:overworld");at=cell(world.getDefaultSpawnLocation());}
    }
    const id=`${Date.now().toString(36)}_${(serial++).toString(36)}_${Math.floor(Math.random()*0xffffff).toString(36)}`;
    const r={schema:1,id,owner:player.id,name:player.name ?? "Player",death,dimension:d.id,at,phase:"capturing"};
    save(r);capture(r,player);
  }
  function finishRelease(r,e){
    const d=dimension(r),b=block(d,r.at);
    // Never interpret a missing/unloaded carrier as proof its items were dropped.
    if(!e)return;
    if(!r.drop || !safeDrop(d,r.drop))return;
    e.teleport(center(r.drop),{dimension:d});
    e.triggerEvent("living_villages:release");
    const rules=world.gameRules,old={doMobLoot:rules.doMobLoot,doEntityDrops:rules.doEntityDrops};
    try {
      rules.doMobLoot=true;rules.doEntityDrops=true;
      if(!e.kill()){e.triggerEvent("living_villages:guard");return;}
    }catch(error){if(e.isValid)e.triggerEvent("living_villages:guard");throw error;
    }finally{for(const [k,v] of Object.entries(old))if(v!==undefined)rules[k]=v;}
    // No scripted ItemStack copies/spawn loops on release: the native container
    // drops its inventory once, even if record/block cleanup has to be retried.
    r.phase="released";save(r);
    if(e.isValid)attempt(()=>label(r,e));
    // Native death may leave an addressable corpse until a later tick. Keep its
    // released journal so the loaded-carrier recovery scan cannot reopen it.
    if(e.isValid)write(e,META,r);
    if(b?.typeId===GRAVE)b.setPermutation(BlockPermutation.resolve("minecraft:air"));
    if(!e.isValid){write(world,PREFIX+r.id,undefined);records.delete(r.id);}
  }
  function open(r,player){
    if(r.phase==="capturing"){notice(player,"This grave is still securing its owner's inventory. Wait for the owner to respawn.");return;}
    if(r.phase==="released")return;
    const e=storage(r);if(!e){notice(player,"Grave storage is unavailable; your items have not been discarded.");return;}
    const drop=releaseSpot(dimension(r),r.at,player);
    if(!drop){notice(player,"Build a dry platform next to this grave before releasing its items.");return;}
    r.drop=drop;r.phase="releasing";save(r,e);finishRelease(r,e);
  }
  function atBlock(b){return [...records.values()].find(r=>r.dimension===b.dimension.id && same(r.at,b.location));}
  function attempt(fn){try{fn();}catch(error){warn(error);}}
  world.afterEvents.entityDie.subscribe(event=>{if(event.deadEntity.typeId==="minecraft:player")attempt(()=>death(event.deadEntity));});
  world.afterEvents.playerSpawn.subscribe(({player})=>attempt(()=>{
    for(const r of records.values())if(r.owner===player.id && r.phase==="capturing")capture(r,player);
  }));
  world.beforeEvents.playerBreakBlock.subscribe(event=>{
    if(event.block.typeId!==GRAVE)return;
    event.cancel=true;const r=atBlock(event.block),p=event.player;
    system.run(()=>attempt(()=>{if(r)open(r,p);else notice(p,"Storage record unavailable. This marker is being retained for recovery.");}));
  });
  world.beforeEvents.playerInteractWithBlock.subscribe(event=>{
    if(event.block.typeId!==GRAVE)return;
    event.cancel=true;if(event.isFirstEvent===false)return;
    const r=atBlock(event.block);system.run(()=>notice(event.player,r ? `${r.name}'s grave. ${r.phase==="capturing" ? "Securing inventory" : "Break this stone to release the stored items"}. Death: ${r.death.x}, ${r.death.y}, ${r.death.z} (${r.death.dimension.replace("minecraft:","")}).` : "Grave storage record unavailable; marker retained for recovery."));
  });
  // Blocks and carrier inventories survive explosions independently of scripts.
  world.beforeEvents.explosion.subscribe(event=>event.setImpactedBlocks(event.getImpactedBlocks().filter(b=>b.typeId!==GRAVE)));
  function tick(){
    attempt(()=>{
      arm();
      // A carrier stores a second copy of its journal, never a JSON copy of its
      // inventory. Recover a missing registry entry when its native entity loads.
      for(const id of ["minecraft:overworld","minecraft:nether","minecraft:the_end"]){
        for(const e of world.getDimension(id).getEntities({type:GRAVE_STORAGE})){
          const r=read(e,META);if(r?.schema===1 && typeof r.id==="string" && !records.has(r.id)){r.entity=e.id;save(r,e);}
        }
      }
      for(const player of world.getAllPlayers()){
        const health=player.getComponent("minecraft:health");if(health && health.currentValue<=0)continue;
        for(const r of records.values())if(r.owner===player.id && r.phase==="capturing")attempt(()=>capture(r,player));
        const p=cell(player.location),previous=read(player,SAFE);
        if(player.isOnGround && safeDrop(player.dimension,p) && (!previous || previous.dimension!==player.dimension.id || !same(previous,p)))write(player,SAFE,{dimension:player.dimension.id,...p});
      }
      for(const r of [...records.values()]){
        if(r.phase==="released"){
          const e=storage(r);if(e)attempt(()=>label(r,e));
          const b=block(dimension(r),r.at);if(!b)continue;
          if(b.typeId===GRAVE)b.setPermutation(BlockPermutation.resolve("minecraft:air"));
          if(storage(r))continue;
          write(world,PREFIX+r.id,undefined);records.delete(r.id);continue;
        }
        const e=storage(r);if(!e)continue;
        if(r.phase==="releasing"){attempt(()=>finishRelease(r,e));continue;}
        const b=block(dimension(r),r.at);
        // A command or another add-on may remove the block. Restore its marker;
        // never destroy the hidden inventory or spill it into unsafe terrain.
        if(b && b.typeId!==GRAVE && replaceable.has(b.typeId))b.setPermutation(BlockPermutation.resolve(GRAVE));
        attempt(()=>label(r,e));
      }
    });
  }
  system.run(()=>attempt(arm));system.runInterval(tick,20);
  return {tick,records:()=>[...records.values()]};
}
