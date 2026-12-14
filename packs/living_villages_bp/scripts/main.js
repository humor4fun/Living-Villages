import { world, system, BlockPermutation } from "@minecraft/server";
import { ActionFormData } from "@minecraft/server-ui";
import { MAX_VILLAGES, STAGES, createVillage, closestVillage, nextProject, ready, donationPlan, visitorDue, parseState, distance2 } from "./domain.js";
import { blueprint, inspectSite, candidateSites, overlaps, NATURAL_GROUND } from "./blueprints.js";

const SAVE = "living_villages:state";
const VANILLA = new Set(["minecraft:villager_v2", "minecraft:villager"]);
let state;
let disabled = false;
let constructing = false;
const forms = new Set();
const greeted = new Map();
const say = (player, text) => { if(player?.isValid) player.sendMessage(`§6[Living Villages]§r ${text}`); };
const save = () => world.setDynamicProperty(SAVE, JSON.stringify(state));
const dim = () => world.getDimension("overworld");
const nearby = v => world.getAllPlayers().filter(p => p.dimension.id === "minecraft:overworld" && distance2(p.location,v.center)<96**2);
const announce = (v,text) => nearby(v).forEach(p => say(p,text));
const blockAt = p => { try {return dim().getBlock(p);} catch {return undefined;} };
const villagersAt = (where, radius) => dim().getEntities({type:"minecraft:villager_v2",location:where,maxDistance:radius});

function* findSite(v, plan) {
  for(const site of candidateSites(v.center,plan)) {
    let y;
    // Only modest slopes are considered. Never flatten hills or fill water.
    for(let offset=6;offset>=-6;offset--) {
      const block=blockAt({x:site.x,y:v.center.y+offset,z:site.z});
      if(block && NATURAL_GROUND.has(block.typeId)) {y=v.center.y+offset; break;}
    }
    if(y !== undefined) {
      const origin={...site,y};
      const collision=state.villages.some(other => other.completed.some(b => overlaps(origin,plan,b.origin,blueprint(b.id))));
      if(!collision && (yield* inspectSite(blockAt,origin,plan))) return origin;
    }
    yield;
  }
  return undefined;
}

function placeBuilding(origin, plan) {
  // Resolve every permutation and capture previous blocks before the first edit.
  const edits=plan.blocks.map(b => {
    const location={x:origin.x+b.x,y:origin.y+b.y,z:origin.z+b.z};
    const block=blockAt(location);
    if(!block) throw new Error("Building site unloaded");
    return {location, before:block.permutation, after:BlockPermutation.resolve(b.type,b.states)};
  });
  const applied=[];
  try {
    // One bounded structure per job. No yields during this transaction.
    for(const edit of edits) {
      dim().getBlock(edit.location).setPermutation(edit.after);
      applied.push(edit);
    }
  } catch(error) {
    for(const edit of applied.reverse()) dim().getBlock(edit.location)?.setPermutation(edit.before);
    throw error;
  }
  return () => { for(const edit of edits.slice().reverse()) dim().getBlock(edit.location)?.setPermutation(edit.before); };
}

function spawnArrivals(v,plan,origin) {
  const spawned=[];
  try {
    for(const at of plan.arrivals) {
      const entity=dim().spawnEntity(at.type,{x:origin.x+at.x+0.5,y:origin.y+at.y,z:origin.z+at.z+0.5});
      spawned.push(entity);
      entity.addTag(`lv_home:${v.id}`);
      if(at.type === "living_villages:builder") entity.nameTag=`${v.name} Builder`;
    }
  } catch(error) {
    for(const entity of spawned) if(entity.isValid) entity.remove();
    throw error;
  }
  return spawned;
}

function build(v, player, initial=false) {
  if(disabled || constructing || v.pending) {say(player,"Another building is being prepared. Try again shortly."); return;}
  const project=nextProject(v);
  if(!project || (!initial && !ready(v))) {say(player,"Contribute the remaining materials first."); return;}
  constructing=true;
  system.runJob((function* () {
    let rollback;
    let arrivals=[];
    let committed=false;
    const oldCompleted=v.completed.slice();
    const oldDonations={...v.donations};
    try {
      const plan=blueprint(project.id);
      const origin=yield* findSite(v,plan);
      if(!origin) {
        v.blocked=true;
        if(initial) {v.initialized=true; v.initialTarget=v.completed.length;}
        save();
        announce(v,"There is no clear, flat plot nearby. Materials are kept. Clear a level grassy area on the outskirts, then retry from the project menu.");
        return;
      }
      // Recheck the site after the search's last yield and before mutation.
      const check=inspectSite(blockAt,origin,plan);
      let step=check.next();
      while(!step.done) step=check.next();
      if(!step.value) throw new Error("The building site changed during surveying");
      v.pending={id:project.id,origin};
      save(); // Journal before world edits; interrupted saves fail closed on reload.
      rollback=placeBuilding(origin,plan);
      arrivals=spawnArrivals(v,plan,origin);
      v.completed.push({id:project.id,origin});
      v.donations={}; v.pending=null; v.blocked=false;
      save();
      committed=true;
      announce(v,`${project.name} is ready! ${v.name} is now a ${STAGES[v.completed.length].toLowerCase()}.`);
    } catch(error) {
      if(!committed) {
        try {
          for(const entity of arrivals) if(entity.isValid) entity.remove();
          rollback?.();
          v.completed=oldCompleted; v.donations=oldDonations; v.pending=null;
          if(initial) {v.initialized=true; v.initialTarget=v.completed.length;}
          save();
        } catch(recoveryError) {
          disabled=true;
          console.error(`[Living Villages] Recovery failed: ${recoveryError}`);
        }
      }
      console.warn(`[Living Villages] Construction: ${error}`);
      say(player,"Construction paused. Your contributions are kept. Check the content log before retrying.");
    } finally {constructing=false;}
  })());
}

function contribute(player,v) {
  const inventory=player.getComponent("minecraft:inventory")?.container;
  if(!inventory) return;
  const original=[];
  const stacks=[];
  for(let slot=0;slot<inventory.size;slot++) {
    const item=inventory.getItem(slot);
    original.push(item);
    stacks.push(item ? {typeId:item.typeId,amount:item.amount,protected:!!item.nameTag || item.getLore().length>0 || (item.getComponent("minecraft:enchantable")?.getEnchantments().length ?? 0)>0} : undefined);
  }
  const plan=donationPlan(v,stacks);
  if(!plan.length) {say(player,"You aren't carrying any of the remaining project materials."); return;}
  const before={...v.donations};
  try {
    for(const entry of plan) {
      const stack=inventory.getItem(entry.slot);
      if(stack.amount === entry.amount) inventory.setItem(entry.slot,undefined);
      else {stack.amount-=entry.amount; inventory.setItem(entry.slot,stack);}
      v.donations[entry.typeId]=(v.donations[entry.typeId] ?? 0)+entry.amount;
    }
    save();
  } catch(error) {
    for(const entry of plan) inventory.setItem(entry.slot,original[entry.slot]);
    v.donations=before;
    throw error;
  }
  say(player,`Contributed ${plan.reduce((n,e)=>n+e.amount,0)} materials to ${v.name}. ${ready(v) ? "The project is ready to build!" : "Every contribution is shared."}`);
}

async function menu(player,v) {
  if(forms.has(player.id) || disabled) return;
  forms.add(player.id);
  try {
    if(!v.initialized) {say(player,"The village is being surveyed. Try again in a moment."); return;}
    const project=nextProject(v);
    const expected=project?.id;
    const progress=project ? Object.entries(project.needs).map(([id,n]) => `${id.replace("minecraft:","").replaceAll("_"," ")}: ${v.donations[id] ?? 0}/${n}`).join("\n") : "All prototype projects are complete!";
    const body=`${STAGES[v.completed.length]}\n\n${project ? "Next: "+project.name : "A thriving community"}\n${progress}\n\n${v.blocked ? "No suitable plot found. Clear level ground 24–48 blocks from the village center.\n" : ""}Contributions are shared by everyone. Only the materials still needed will be taken.`;
    const form=new ActionFormData().title(v.name).body(body);
    if(project) form.button("Contribute materials").button(ready(v) ? "Build the project" : "Materials still needed");
    form.button("Village center").button("Close");
    const result=await form.show(player);
    if(result.canceled || !player.isValid) return;
    if(player.dimension.id!=="minecraft:overworld" || distance2(player.location,v.center)>96**2) {say(player,"Return to the village to help."); return;}
    if(nextProject(v)?.id!==expected || v.pending || constructing) {say(player,"The project changed or a builder is busy. Open the menu again."); return;}
    if(project && result.selection===0) contribute(player,v);
    else if(project && result.selection===1) {
      if(ready(v)) build(v,player);
      else say(player,"Finish the material goal first. A clear, flat plot is needed 24–48 blocks from the center.");
    } else if(result.selection===(project ? 2 : 0)) say(player,`${v.name} center: ${v.center.x}, ${v.center.y}, ${v.center.z}. Sneak and interact with a villager for projects.`);
  } catch(error) {console.warn(`[Living Villages] Menu: ${error}`); say(player,"Couldn't open the project menu. Close other screens and try again.");}
  finally {forms.delete(player.id);}
}

function visitors(v) {
  const day=Math.floor(world.getAbsoluteTime()/24000);
  const time=world.getTimeOfDay();
  const tag=`lv_visitor:${v.id}`;
  const existing=dim().getEntities({tags:[tag]});
  // Departure also catches a previous day's unloaded visitor when it loads again.
  for(const entity of existing) {
    if(time>=12000 || entity.getDynamicProperty("living_villages:day")!==day) entity.remove();
  }
  if(!visitorDue(v,day,time) || existing.some(e=>e.isValid)) return;
  const market=v.completed.find(b=>b.id==="market");
  const location={x:market.origin.x+5.5,y:market.origin.y+1,z:market.origin.z+5.5};
  const ground=blockAt({...location,x:Math.floor(location.x),y:location.y-1,z:Math.floor(location.z)});
  const feet=blockAt({...location,x:Math.floor(location.x),z:Math.floor(location.z)});
  const head=blockAt({...location,x:Math.floor(location.x),y:location.y+1,z:Math.floor(location.z)});
  if(!ground?.isSolid || !feet?.isAir || !head?.isAir) return;
  v.lastVisitorDay=day;
  save(); // At most one arrival a day, even across reloads or a failed spawn.
  const entity=dim().spawnEntity("living_villages:builder",location);
  entity.addTag(tag);
  entity.setDynamicProperty("living_villages:day",day);
  entity.nameTag="Traveling Builder";
  announce(v,`A traveling builder is visiting ${v.name}'s market today.`);
}

function scan() {
  if(disabled || !state) return;
  try {
    for(const player of world.getAllPlayers()) {
      if(player.dimension.id!=="minecraft:overworld") continue;
      const residents=villagersAt(player.location,64);
      for(const resident of residents) {
        if(closestVillage(state.villages,resident.location)) continue;
        const cluster=residents.filter(e=>distance2(e.location,resident.location)<32**2);
        if(cluster.length<3 || state.villages.length>=MAX_VILLAGES) continue;
        const center=cluster.reduce((p,e)=>({x:p.x+e.location.x/cluster.length,y:p.y+e.location.y/cluster.length,z:p.z+e.location.z/cluster.length}),{x:0,y:0,z:0});
        const v=createVillage(center);
        state.villages.push(v);
        save();
      }
      const v=closestVillage(state.villages,player.location);
      if(v && greeted.get(player.id)!==v.id) {
        greeted.set(player.id,v.id);
        say(player,`You discovered ${v.name}! Sneak and interact with a villager to help the village grow.`);
      } else if(!v) greeted.delete(player.id);
    }
    for(const v of state.villages) {
      if(!nearby(v).length) continue;
      if(!v.initialized && !constructing) {
        if(v.completed.length>=v.initialTarget) {v.initialized=true; save(); announce(v,`${v.name}: ${STAGES[v.completed.length]}.`);}
        else build(v,undefined,true);
      }
      if(v.initialized) visitors(v);
    }
  } catch(error) {console.warn(`[Living Villages] Survey: ${error}`);}
}

world.beforeEvents.playerInteractWithEntity.subscribe(event => {
  if(disabled || !state || !event.player.isSneaking || (!VANILLA.has(event.target.typeId) && event.target.typeId!=="living_villages:builder")) return;
  if(event.player.dimension.id!=="minecraft:overworld") return;
  const v=closestVillage(state.villages,event.target.location);
  if(!v) return;
  event.cancel=true;
  const player=event.player;
  system.run(()=>menu(player,v));
});
system.afterEvents.scriptEventReceive.subscribe(event => {
  if(event.id!=="living_villages:status" || event.sourceEntity?.typeId!=="minecraft:player") return;
  const player=event.sourceEntity;
  if(disabled) {say(player,"Village scripts are paused; inspect the content log and saved data."); return;}
  if(!state || player.dimension.id!=="minecraft:overworld") return;
  const v=closestVillage(state.villages,player.location);
  if(v) menu(player,v); else say(player,"Find a village with at least three nearby villagers first.");
});
system.run(()=>{
  try {state=parseState(world.getDynamicProperty(SAVE));}
  catch(error) {disabled=true; console.error(`[Living Villages] Save not loaded: ${error}`);}
});
system.runInterval(scan,100);
