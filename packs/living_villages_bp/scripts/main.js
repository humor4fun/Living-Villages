import {createMoatRequests} from './moat-requests.js';
import {installMoatCommands} from './moat-runtime.js';
import {moatCommissionPlan,completedMoatClaim} from './moat-commission.js';
import {buildingMoatClaim,showMoatControls} from "./moat-controls.js";
import {installExplorerReportReader} from './explorer-report.js';
import {createHostileSites} from './hostile-sites.js';
import {createSurveyPreviews,surveyText,SURVEY_HELP} from './survey-preview.js';
import {createClearingControls,clearingWorkerIdle} from './construction-clearing-runtime.js';
import {clearingBlocksConstruction} from './construction-clearing.js';
import {createClinic} from './clinic.js';
import {createBathhouse} from './bathhouse.js';
import {installLightPaver} from './light-paver.js';
import {createCaravans} from "./caravans-runtime.js";
import {createRoads} from "./roads-runtime.js";
import {installGravestones} from "./gravestones-runtime.js";
import {createNetworks} from "./networks.js";
import {paletteForFaction,PILLAGER_STANDARD} from "./pillager-style.js";
import {hostile,builderType,PILLAGER_BUILDER,PILLAGER_RESIDENT,outpostAnchor} from "./factions.js";
import {createAutonomy} from "./autonomy.js";
import {MEGAS} from "./mega-catalog.js";
import { world, system, BlockPermutation,ItemStack,SignSide,InputButton,ButtonState } from "@minecraft/server";
import { ActionFormData, ModalFormData } from "@minecraft/server-ui";
import { PROJECTS,MAX_VILLAGES,MAX_BUILDINGS, stage, createVillage, closestVillage, nextProject, ready, donationPlan, visitorDue, distance2, remainingCredit,availableProjects,chooseProject,buildingKey,hash,projectFor } from "./domain.js";
import { blueprint, inspectSite, candidateSites, overlaps,isBuildableGround,siteBlockAllowed,constructionOrder,constructionBatches } from "./blueprints.js";
import { resourceName } from "./economy.js";
import { snapshotSteps, expandSnapshot } from "./journal.js";
import { housingSlots } from "./housing.js";
import { loadState,saveState } from "./storage.js";
import { installTreeFelling } from "./tree-runtime.js";
import {newReinforcement,reinforcementInfo,reinforcementDonationPlan,addReinforcementSupplies} from "./reinforcement.js";
import {createResidents} from "./residents-runtime.js";
import {CUSTOM_RESIDENT,POPULATION,populationLimit,workplacesFor,roleLabel,SPECIALISTS} from "./jobs.js";
import {installMachinery} from "./machinery-runtime.js";
import {installReinforcement} from "./reinforcement-runtime.js";
import {designMetadata} from "./design-metadata.js";
import {stockBuilding} from "./loot-runtime.js";
import {createBlockResolver} from "./block-states.js";
import {ensureBuildingNames,remainingReinforcement} from "./building-info.js";
import {createBuildingPlaques} from "./building-plaques.js";
import {createBiomeStyles} from "./biome-runtime.js";
import {createWorkforce} from "./workforce-runtime.js";
import {createWorkforceUI} from "./workforce-ui.js";
import {createSupplyUI} from "./supply-ui.js";
import {observeBedrockSupply} from "./supply-bedrock.js";
import {createWorkerColonies} from "./worker-colonies.js";
import {createSettlementLighting} from "./settlement-lighting.js";
import {createBuildingLighting} from "./building-lighting.js";
import {createStreetscape} from "./streetscape-runtime.js";

installExplorerReportReader({world,system,ActionFormData,InputButton,ButtonState});
installLightPaver({system,world});
const resolve=createBlockResolver(BlockPermutation);
const VANILLA = new Set(["minecraft:villager_v2", "minecraft:villager"]);
let state;
let disabled = false;
let constructing = false;
let constructingVillage=null;
let workforce,workforceUI,clinic,bathhouse;
const forms = new Set();
const greeted = new Map();
const say = (player, text) => { if(player?.isValid) player.sendMessage(`§6[Living Villages]§r ${text}`); };
const saveCache=new Map();
const save = () => {saveState(state,(id,value)=>world.setDynamicProperty(id,value),saveCache);try{workforce.observeConstruction();}catch{/* Original source save already succeeded; reporting is advisory. */}};
let network;
const autonomy=createAutonomy({save,getSupport:v=>network?.getSupport(v) ?? []});
const dim = () => world.getDimension("overworld");
const hostileSites=createHostileSites({world,BlockPermutation,save,getVillages:()=>state?.villages??[],reserved:p=>settlementReserved(p)});
const residents=createResidents({world,save,getState:()=>state,hostileSites,serviceAssigned:id=>!!workforce&&[...workforce.services.records.values()].some(o=>o.staff===id&&!["completed","cancelled","paused"].includes(o.state))});
const plaques=createBuildingPlaques({dimension:dim,BlockPermutation,SignSide,save});
const refreshPlaques=()=>{if(state && !disabled)plaques.refreshAll(state.villages,v=>nearby(v).length>0);};
const styles=createBiomeStyles({world,system,BlockPermutation});
const roadBuildingBounds=new WeakMap();
function settlementReserved(p){return !state || caravans.protectedAt(p) || state.villages.some(v=>[...v.completed,...(v.pending ? [v.pending] : [])].some(b=>{
    const o=b.origin;if(p.x<o.x || p.z<o.z || p.y<o.y)return false;
    let plan=roadBuildingBounds.get(b);if(!plan){plan=designMetadata(b.id,b.variant,b.palette,b.layoutSeed ?? 0,b.decorVersion ?? 0);roadBuildingBounds.set(b,plan);}
    return p.x>=o.x && p.x<o.x+plan.width && p.z>=o.z && p.z<o.z+plan.depth && p.y>=o.y && p.y<o.y+plan.height+2;
  }));}
const roads=createRoads({world,BlockPermutation,
  sourcePalette:p=>styles.samplePlot(dim(),{...p,y:p.y-1},{width:1,depth:1,height:3,entry:{y:1}}),
  canWork:()=>!disabled && !constructing,
  crewAt:(r,p)=>!workforce||workforce.crewAt(r,p),
  surfaceLocked:id=>!!workforce?.upgrades?.surfaceLocked(id),
  surveyGoal:r=>workforce?.exploration.goal(r)??r.goal,
  reserved:p=>settlementReserved(p)||!!workforce?.protectedAt(p)
});
const caravans=createCaravans({world,system,ItemStack,BlockPermutation,SignSide,getVillages:()=>disabled ? undefined : state?.villages,roads,save,observeWork:r=>{try{workforce.observeCaravan(r);}catch{}},
 sourcePalette:p=>styles.samplePlot(dim(),{...p,y:p.y-1},{width:1,depth:1,height:3,entry:{y:1}})});
network=createNetworks({world,getVillages:()=>state?.villages,roads,transport:caravans});
function prepareStyle(v) {
  if(v.palette)return;
  const context=styles.sample(dim(),v.center);
  v.palette=context.palette;v.groundTypes=context.groundTypes;save();
}
const nearby = v => world.getAllPlayers().filter(p => p.dimension.id === "minecraft:overworld" && distance2(p.location,v.center)<96**2);
const announce = (v,text) => nearby(v).forEach(p => say(p,text));
const blockAt = p => { try {return dim().getBlock(p);} catch {return undefined;} };
const moatRequests=createMoatRequests({getVillages:()=>state?.villages,read:blockAt,
 entity:id=>{try{return world.getEntity(id);}catch{return undefined;}},now:()=>system.currentTick,paused:()=>disabled});
const villagersAt = (where, radius) => dim().getEntities({type:"minecraft:villager_v2",location:where,maxDistance:radius});
const waitTicks = ticks => new Promise(resolve=>system.runTimeout(resolve,ticks));
const MARKER = "living_villages:construction_site";
const same = (a,b) => a.matches(b.type.id,b.getAllStates());
const unloaded=message=>Object.assign(new Error(message),{unloaded:true});
const builderFor = v => {try {return v.builderId ? world.getEntity(v.builderId) : undefined;} catch {return undefined;}};

function ensureBuilder(v) {
  if(v.defeated)return;
  // A saved but currently unloaded builder must never be duplicated.
  if(v.builderId) {
    const builder=builderFor(v);
    if(builder?.isValid && !v.pending && builder.getDynamicProperty("living_villages:on_duty")) {
      builder.triggerEvent("living_villages:finish");
      builder.setDynamicProperty("living_villages:on_duty",false);
    }
    return builder;
  }
  if(hostile(v))return hostileSites.admit(v,{builder:true,type:PILLAGER_BUILDER});
  const legacy=dim().getEntities({type:builderType(v),tags:[`lv_home:${v.id}`]})[0];
  if(legacy) {
    legacy.triggerEvent("living_villages:finish");
    legacy.addTag(`lv_builder:${v.id}`);
    v.builderId=legacy.id;
    save();
    return legacy;
  }
  const residents=villagersAt(v.center,48).sort((a,b)=>distance2(a.location,v.center)-distance2(b.location,v.center));
  const candidates=[v.center,...residents.map(e=>e.location)];
  for(const at of candidates) {
    const feet={x:Math.floor(at.x),y:Math.floor(at.y),z:Math.floor(at.z)};
    if(!blockAt(feet)?.isAir || !blockAt({...feet,y:feet.y+1})?.isAir || !blockAt({...feet,y:feet.y-1})?.isSolid) continue;
    const builder=dim().spawnEntity(builderType(v),{x:feet.x+0.5,y:feet.y,z:feet.z+0.5});
    try {
      builder.nameTag=`${v.name} ${hostile(v) ? "Pillager Foreman" : "Builder"}`;
      builder.addTag(`lv_builder:${v.id}`);
      v.builderId=builder.id;
      save();
    } catch(error) {v.builderId=null; builder.remove(); throw error;}
    return builder;
  }
  return undefined;
}

function markerLocation(origin,plan,groundTypes=[]) {
  // Ground marker outside the building footprint keeps the builder out of walls.
  const at={x:origin.x+(plan.entry?.x ?? Math.floor(plan.width/2)),y:origin.y+(plan.entry?.y ?? 1)-1,z:origin.z-2};
  if(!isBuildableGround(blockAt(at),groundTypes) || !blockAt({...at,y:at.y+1})?.isAir || !blockAt({...at,y:at.y+2})?.isAir) return undefined;
  return at;
}

function* findSite(v, plan, builder,preferred) {
  let missing=false;
  for(const site of preferred ? [preferred] : candidateSites(v.center,plan)) {
    let y;
    // Only modest slopes are considered. Never flatten hills or fill water.
    if(preferred)y=preferred.y;
    else for(let offset=6;offset>=-6;offset--) {
      const probe=plan.entry ? {x:site.x+plan.entry.x,y:v.center.y+offset,z:site.z-2} : {x:site.x,y:v.center.y+offset,z:site.z};
      const block=blockAt(probe);if(!block)missing=true;
      if(block && !block.typeId.startsWith("minecraft:") && block.isSolid) {
        const local=styles.sample(dim(),{x:site.x+Math.floor(plan.width/2),y:v.center.y+offset+1,z:site.z+Math.floor(plan.depth/2)});
        v.groundTypes=[...new Set([...v.groundTypes,...local.groundTypes])];
      }
      if(isBuildableGround(block,v.groundTypes)) {y=v.center.y+offset-((plan.entry?.y ?? 1)-1); break;}
    }
    if(y !== undefined) {
      const origin={...site,y};
      const collision=roads.collides(origin,plan) || caravans.collides(origin,plan) || workforce?.collides(origin,plan) || state.villages.some(other => other.completed.some(b => overlaps(origin,plan,b.origin,designMetadata(b.id,b.variant,b.palette,b.layoutSeed ?? 0,b.decorVersion ?? 0))));
      const marker=builder ? markerLocation(origin,plan,v.groundTypes) : undefined;
      if(!collision && (!builder || (marker && distance2(builder.location,marker)<90**2)) && (yield* inspectSite(at=>{const b=blockAt(at);if(!b)missing=true;return b;},origin,plan,v.groundTypes))) return origin;
    }
    yield;
  }
  if(missing)throw unloaded("Building plots are not fully loaded");
  return undefined;
}

function survey(v,plan,builder,preferred) {
  return new Promise((resolve,reject)=>system.runJob((function*(){
    try {resolve(yield* findSite(v,plan,builder,preferred));} catch(error) {reject(error);}
  })()));
}

const previewBusy=new Set();
const previews=createSurveyPreviews({tick:()=>system.currentTick,current:id=>{const v=state?.villages.find(v=>v.id===id);return !disabled&&v&&!v.pending&&!v.defeated?v.project:undefined;},loaded:p=>!!blockAt({x:Math.floor(p.x),y:Math.max(-64,Math.min(319,Math.floor(p.y))),z:Math.floor(p.z)}),viewers:id=>{const v=state?.villages.find(v=>v.id===id);return v&&nearby(v).length>0;},emit:p=>dim().spawnParticle("living_villages:survey_point",p)});
async function previewPlot(player,v){
 if(previews.has(v.id)){previews.hide(v.id);say(player,"Survey frame hidden. The frozen plot and all delivered supplies are kept.");return;}
 if(previewBusy.has(v.id)||v.pending||constructing||!v.project)return;
 const selected=v.project;previewBusy.add(v.id);
 try{
  let project=nextProject(v),plan=blueprint(project.id,project.variant,project.palette,project.layoutSeed??0,project.decorVersion??0);
  const origin=project.site??await survey(v,plan,undefined);
  if(v.project!==selected||v.pending||constructing||!player.isValid||!nearby(v).some(p=>p.id===player.id))return;
  if(!origin){say(player,"No loaded, safe plot could be surveyed. Clear a level area and walkable approaches manually, keeping buildings, containers and equipment intact; then try Survey plot again.");return;}
  if(!project.site){
   const context=styles.samplePlot(dim(),origin,plan),old=v.project,oldGround=v.groundTypes;
   v.groundTypes=[...new Set([...v.groundTypes,...context.groundTypes])];
   v.project={...old,palette:paletteForFaction(context.palette,v.faction),site:{...origin}};
   try{save();}catch(error){v.project=old;v.groundTypes=oldGround;throw error;}
   project=nextProject(v);plan=blueprint(project.id,project.variant,project.palette,project.layoutSeed??0,project.decorVersion??0);
  }
  let obstacle;
  const clear=await work(inspectSite(p=>{const b=blockAt(p);obstacle={...p,type:b?.typeId??"unloaded terrain"};return b;},origin,plan,v.groundTypes));
  if(v.project?.site!==project.site||v.pending||constructing)return;
  previews.show(v.id,v.project,plan,origin);
  say(player,surveyText(plan,origin)+"\n"+(clear?"Terrain and approaches currently clear; other reservations are rechecked before building.":`Check ${obstacle?.type??"terrain"} at ${obstacle?.x}, ${obstacle?.y}, ${obstacle?.z}. The frozen plot is obstructed or unloaded; construction will wait. Clear the approach/obstruction manually without removing belongings.`)+"\n"+SURVEY_HELP);
 }finally{previewBusy.delete(v.id);}
}

function work(iterator) {
  return new Promise((resolve,reject)=>system.runJob((function*(){
    try {resolve(yield* iterator);}catch(error){reject(error);}
  })()));
}
function* captureEdits(origin,plan,terrain,groundTypes=[]) {
  const edits=[];let count=0;
  for(const b of plan.blocks) {
    const location={x:origin.x+b.x,y:origin.y+b.y,z:origin.z+b.z},block=blockAt(location);
    if(!block)throw unloaded("Building site unloaded");
    if(!terrain && !siteBlockAllowed(block,plan,b,groundTypes))throw new Error("Terrain changed during capture");
    edits.push({location,before:terrain ? resolve(...terrain[edits.length]) : block.permutation,after:resolve(b.type,b.states),type:b.type,y:b.y});
    if(++count%32===0)yield;
  }
  return edits;
}
async function clearPlot(origin,plan,v) {return await work(inspectSite(blockAt,origin,plan,v.groundTypes));}

async function buildWithBuilder(v,builder,origin,plan) {
  const at=markerLocation(origin,plan,v.groundTypes);
  if(!at) throw new Error("No safe approach to the building site");
  const markerBefore=blockAt(at).permutation;
  const marker=resolve(MARKER);
  const applied=[];
  let released=false;
  const undo=async()=>await work((function*(){
    // Preserve other players' edits if a construction site changes mid-build.
    let count=0;
    for(const edit of applied.slice().reverse()) {
      const block=blockAt(edit.location);
      if(!block) throw unloaded("Cannot roll back an unloaded construction site");
      if(same(block.permutation,edit.after)) block.setPermutation(edit.before);
      if(++count%32===0)yield;
    }
  })());
  const release=()=>{
    if(released) return;
    const block=blockAt(at);
    if(!block) throw unloaded("Cannot clean up an unloaded construction marker");
    if(same(block.permutation,marker)) block.setPermutation(markerBefore);
    if(builder.isValid) {builder.triggerEvent("living_villages:finish");builder.setDynamicProperty("living_villages:on_duty",false);}
    released=true;
  };
  try {
    v.pending={id:plan.id,variant:plan.variant,palette:plan.palette ?? null,layoutSeed:plan.layoutSeed ?? 0,decorVersion:plan.decorVersion ?? 0,origin,moatControlsVersion:plan.moatControlsVersion??0,phase:"walking",marker:at,markerBefore:[markerBefore.type.id,markerBefore.getAllStates()],builderId:builder.id};
    save();
    blockAt(at).setPermutation(marker);
    builder.setDynamicProperty("living_villages:on_duty",true);
    builder.triggerEvent("living_villages:travel");
    announce(v,`${v.name}'s builder has the materials and is heading to the site.`);
    const deadline=system.currentTick+20*90;
    while(true) {
      if(!builder.isValid || !nearby(v).length) throw unloaded("Builder or village unloaded");
      if(!same(blockAt(at)?.permutation ?? markerBefore,marker)) throw new Error("Construction marker removed");
      if(distance2(builder.location,{x:at.x+0.5,z:at.z+0.5})<=2.5**2 && Math.abs(builder.location.y-(at.y+1))<2) break;
      if(system.currentTick>=deadline) throw new Error("Builder couldn't reach the site; clear a path and retry");
      await waitTicks(10);
    }
    // Survey again after the walk: players may have built here in the meantime.
    if(!await clearPlot(origin,plan,v))throw new Error("Building site changed while the builder was walking");
    builder.triggerEvent("living_villages:work");
    const edits=await work(captureEdits(origin,plan,undefined,v.groundTypes));
    v.pending.phase="building";
    v.pending.terrain=await work(snapshotSteps(edits.map(edit=>edit.before)));
    save(); // Complete rollback terrain is durable before the first block edit.
    // Remove plants before changing their support, so normal block updates don't
    // look like player edits when the walls are placed a few seconds later.
    const air=resolve("minecraft:air");
    await work((function*(){
    let count=0;
    for(const edit of edits) {
      if(++count%32===0)yield;
      if(edit.y===0 || same(edit.before,air)) continue;
      const block=blockAt(edit.location);
      if(!block || !same(block.permutation,edit.before))throw new Error("Terrain changed before excavation");
      block.setPermutation(air);
      applied.push({location:edit.location,before:edit.before,after:air});
      edit.before=air;
    }
    })());
    const batches=constructionBatches(edits,plan.height);
    for(const batch of batches) {
      const liquids=batch.length>0 && ["minecraft:water","minecraft:flowing_water","minecraft:lava","minecraft:flowing_lava"].includes(batch[0].type);
      if(!builder.isValid || !nearby(v).length) throw unloaded("Builder or village unloaded");
      await work((function*(){let count=0;
      for(const edit of batch) {
        const block=blockAt(edit.location);
        if(!block || !same(block.permutation,edit.before)) throw new Error("Building site changed during construction");
        if(!same(edit.before,edit.after)) {block.setPermutation(edit.after); applied.push(edit);}
        if(++count%32===0 && !liquids)yield;
      }
      })());
      try {dim().playSound("dig.wood",builder.location,{volume:0.5,pitch:1});} catch {/* Cosmetic only. */}
      await waitTicks(20);
    }
    const finalEdits=new Map(applied.map(edit=>[`${edit.location.x},${edit.location.y},${edit.location.z}`,edit]));
    await work((function*(){let count=0;for(const edit of finalEdits.values()){if(!same(blockAt(edit.location)?.permutation ?? edit.before,edit.after))throw new Error("Construction was disturbed");if(++count%32===0)yield;}})());
    return {rollback:undo,release};
  } catch(error) {
    try {await undo();release();} catch(recoveryError) {
      recoveryError.recoveryFailed=true;
      throw recoveryError;
    }
    throw error;
  }
}

async function placeBuilding(origin,plan,edits) {
  const applied=[];
  const undo=async()=>await work((function*(){let count=0;for(const edit of applied.slice().reverse()){
    const block=blockAt(edit.location);if(!block)throw unloaded("Rollback site unloaded");
    if(same(block.permutation,edit.after))block.setPermutation(edit.before);if(++count%32===0)yield;
  }})());
  try {await work((function*(){
    let count=0;const air=resolve("minecraft:air");
    for(const edit of edits) {
      if(edit.y>0 && !same(edit.before,air)) {
        const block=blockAt(edit.location);if(!block)throw unloaded("Construction site unloaded");if(!same(block.permutation,edit.before))throw new Error("Initial site changed");
        block.setPermutation(air);applied.push({location:edit.location,before:edit.before,after:air});edit.before=air;
      }
      if(++count%32===0)yield;
    }
    const ordered=constructionOrder(edits);
    for(const edit of ordered){
      const block=blockAt(edit.location);if(!block)throw unloaded("Construction site unloaded");if(!same(block.permutation,edit.before))throw new Error("Initial site changed");
      if(!same(edit.before,edit.after)){block.setPermutation(edit.after);applied.push(edit);}if(++count%32===0 && !["minecraft:water","minecraft:flowing_water","minecraft:lava","minecraft:flowing_lava"].includes(edit.type))yield;
    }
  })());}catch(error){try{await undo();}catch(recoveryError){recoveryError.recoveryFailed=true;throw recoveryError;}throw error;}
  return undo;
}

function spawnArrivals(v,plan,origin) {
  if(hostile(v))return []; // Hostile admission belongs to marked, bounded sites.
  const spawned=[];
  try {
    for(const at of plan.arrivals) {
      if(v.residents.length+spawned.length>=populationLimit(v) || !residents.canAdd(v))break;
      const entity=dim().spawnEntity(hostile(v) ? PILLAGER_RESIDENT : at.type,{x:origin.x+at.x+0.5,y:origin.y+at.y,z:origin.z+at.z+0.5});
      spawned.push(entity);
      entity.addTag(`lv_home:${v.id}`);
      entity.addTag(`lv_project:${v.id}:${plan.id}:${plan.variant}`);
      if(at.type === "living_villages:builder") entity.nameTag=`${v.name} Builder`;
    }
  } catch(error) {
    for(const entity of spawned) if(entity.isValid) entity.remove();
    throw error;
  }
  return spawned;
}

function reconcileResidents(v) {residents.reconcile(v);}

async function catalog(player,v,expected) {
  const options=availableProjects(v);
  if(!options.length){say(player,"No more building designs fit this village's project limit.");return;}
  const types=PROJECTS.filter(type=>options.some(p=>p.id===type.id));let page=0;
  const valid=()=>player.isValid && player.dimension.id==="minecraft:overworld" && distance2(player.location,v.center)<=96**2 && !v.pending && (nextProject(v) ? buildingKey(nextProject(v)) : "")===expected;
  while(valid()) {
    const shown=types.slice(page*12,page*12+12),form=new ActionFormData().title("Building catalog").body(`Choose a structure type. Page ${page+1}/${Math.ceil(types.length/12)}. Each type offers distinct designs; local biome materials apply to all of them. Every building family is available from the start, including landmarks. Supply the materials and a suitable plot for your chosen design. This village has ${v.completed.length} completed buildings and ${v.residents.filter(r=>r.home).length} housed added residents.`);
    for(const type of shown)form.button(`${type.name}\n${options.filter(p=>p.id===type.id).length} designs available`);
    const next=page*12+12<types.length ? shown.length : -1;if(next>=0)form.button("Next page");
    const previous=page>0 ? shown.length+(next>=0 ? 1 : 0) : -1;if(previous>=0)form.button("Previous page");
    form.button("Close");const result=await form.show(player);
    if(result.canceled || !valid())return;
    if(result.selection===next){page++;continue;}if(result.selection===previous){page--;continue;}
    const type=shown[result.selection];if(!type)return;
    const designs=options.filter(p=>p.id===type.id),detail=new ActionFormData().title(type.name).body((MEGAS[type.id] ? `Inspired by ${MEGAS[type.id].inspiration}. ${MEGAS[type.id].features}.\n\n` : "")+"Choose a design. Contributions stay as village credit. Basements and hillside designs excavate ordinary terrain; large buildings need larger plots. Castles get a saved modular layout specific to this village.");
    for(const p of designs)detail.button(`${p.designName}\n${p.rooms || "Open"} rooms · ${p.floors} floors · ${p.beds} beds`);
    detail.button("Back to structure types");const choice=await detail.show(player);
    if(choice.canceled || !valid())return;
    const project=designs[choice.selection];if(!project)continue;
    if(!chooseProject(v,project.id,project.variant))return;
    save();say(player,`Selected ${project.name}: ${project.designName}. Open the builder's menu for the local material request.`);
    if(ready(v) && !constructing)void build(v,player);
    return;
  }
}

async function populationMenu(player,v) {
  const target=populationLimit(v),homes=housingSlots(v.completed).length,jobs=v.completed.reduce((n,b)=>n+workplacesFor(b).length,0);
  const form=new ActionFormData().title(`${v.name}: population and jobs`).body(`${v.residents.length} added residents · target ${target} · ${homes} planned beds\n${jobs} available jobs · ${v.residents.filter(r=>r.work).length} staffed\n\nBuild housing to attract more people. Spare, intact beds admit one new resident about every 20 seconds while nearby. Jobs recruit housed workers first. Lowering a target never removes existing villagers. Each settlement supports up to ${POPULATION.max} managed residents independently. The default target is 128; saved lower targets stay unchanged. Resident and worker updates rotate in bounded batches, so large towns may wait longer between updates.\n\nSpecialists: ${Object.values(SPECIALISTS).map(j=>j.name).join(", ")}.\n\nSpecialists trade normally. Sneak and interact for village projects. Their daily routine visits work fixtures, a gathering point and nearby beds; exact bed/jobsite claiming remains native for ordinary villagers.`);
  for(const limit of POPULATION.targets)form.button(`${limit} added residents${limit===target ? " (current)" : ""}`);
  form.button("Close");const result=await form.show(player);
  if(result.canceled || result.selection>=POPULATION.targets.length || !player.isValid || player.dimension.id!=="minecraft:overworld" || distance2(player.location,v.center)>96**2 || v.pending)return;
  if(populationLimit(v)!==target){say(player,"Another player changed the population target. Open it again.");return;}
  const old=v.populationLimit;v.populationLimit=POPULATION.targets[result.selection];
  try{save();}catch(error){if(old===undefined)delete v.populationLimit;else v.populationLimit=old;throw error;}
  say(player,`Population target: ${v.populationLimit} added residents. More intact housing brings more villagers.`);
}

async function roster(player,v) {
  const label=key=>{
    const building=v.completed.find(b=>buildingKey(b)===key);
    if(!building)return "none";
    const project=projectFor(building.id,building.variant);
    return `${building.name}: ${project.name} — ${project.designName}`;
  };
  const display=r=>{try{return world.getEntity(r.id)?.nameTag || r.name || roleLabel(r.role);}catch{return r.name || roleLabel(r.role);}};
  const lines=v.residents.map(r=>`${display(r)}: home ${r.home ? label(r.home.building) : "awaiting housing"}; work ${r.work ? label(r.work.building) : "none"}`);
  const slots=housingSlots(v.completed).length;
  const jobs=v.completed.reduce((n,b)=>n+workplacesFor(b).length,0);
  const staffed=v.residents.filter(r=>r.work).length;
  await new ActionFormData().title(`${v.name}: homes and workplaces`).body(`${v.residents.length}/${populationLimit(v)} added residents · ${slots} beds\n${staffed}/${jobs} workplaces staffed\nSpare housing attracts one new resident about every 20 seconds. Specialists have their own trades. Existing native professions remain intact.\n\n${lines.join("\n") || "No added residents yet."}\n\nThese are village planning assignments. Minecraft's villager AI controls exact bed and job-site claims.`).button("Close").show(player);
}

async function recoverConstruction(v) {
  const pending=v.pending;
  const plan=moatCommissionPlan(blueprint(pending.id,pending.variant,pending.palette,pending.layoutSeed ?? 0,pending.decorVersion ?? 0),pending.moatControlsVersion??0);
  const marker=pending.marker ? blockAt(pending.marker) : undefined;
  if(pending.marker && !marker) return false;
  if(pending.phase!=="walking") {
    const terrain=expandSnapshot(pending.terrain,plan.blocks.length);
    const edits=await work(captureEdits(pending.origin,plan,terrain));
    await work((function*(){let count=0;for(const edit of edits.reverse()){
      const block=blockAt(edit.location);if(!block)throw new Error("Recovery site unloaded");
      if(same(block.permutation,edit.after) || (edit.y>0 && block.isAir))block.setPermutation(edit.before);
      if(++count%32===0)yield;
    }})());
    for(const entity of dim().getEntities({tags:[`lv_project:${v.id}:${plan.id}:${plan.variant}`]})) entity.remove();
    if(plan.variant==="legacy") for(const entity of dim().getEntities({tags:[`lv_project:${v.id}:${plan.id}`]})) entity.remove();
  }
  if(marker?.typeId===MARKER) marker.setPermutation(resolve(...pending.markerBefore));
  const builder=builderFor(v);
  if(builder?.isValid) {builder.triggerEvent("living_villages:finish");builder.setDynamicProperty("living_villages:on_duty",false);}
  v.project={id:pending.id,variant:pending.variant,palette:pending.palette ?? null,layoutSeed:pending.layoutSeed ?? 0,decorVersion:pending.decorVersion ?? 0,moatControlsVersion:pending.moatControlsVersion??0,site:pending.origin};
  v.pending=null;v.blocked=false;
  try {save();} catch(error) {v.pending=pending;throw error;}
  announce(v,"The builder is resuming the saved project. All delivered materials are still available.");
  return true;
}

async function build(v, player, initial=false, catchUp=false) {
  if(disabled || constructing || v.pending) {say(player,"Another building is being prepared. Try again shortly."); return;}
  if(clearingBlocksConstruction(v.clearing)){say(player,"The approved clearing order is pending. Read Clearing order status, or cancel before resuming the commissioned design.");return;}
  if(catchUp && !autonomy.catchUpDue(v))return;
  prepareStyle(v);
  let project=nextProject(v);
  if(!project || (!initial && !ready(v))) {say(player,"Contribute the remaining materials first."); return;}
  let builder;
  try {builder=initial || catchUp ? undefined : ensureBuilder(v);} catch(error) {console.warn(`[Living Villages] Builder: ${error}`);say(player,"Couldn't find the village builder. Try again shortly.");return;}
  if(!initial && !catchUp && !builder?.isValid) {say(player,"The village builder is away. Return to the village center and try again."); return;}
  constructing=true;constructingVillage=v.id;
  {
    let rollback;
    let release;
    let arrivals=[];
    let committed=false,durablePending;
    const oldCompleted=v.completed.slice();
    const oldDonations={...v.donations};
    const oldResidents=v.residents.slice(),oldAutonomy=v.autonomy && {...v.autonomy};let oldProject=v.project;
    const retainJournal=error=>{
      const pending=v.pending ?? durablePending;if(!error.unloaded || !pending)return false;
      v.completed=oldCompleted;v.donations=oldDonations;v.residents=oldResidents;v.project=oldProject;v.pending=pending;v.blocked=false;
      if(oldAutonomy===undefined)delete v.autonomy;else v.autonomy=oldAutonomy;
      save();console.warn("[Living Villages] Construction journal retained while chunks are unloaded.");return true;
    };
    try {
      let plan=blueprint(project.id,project.variant,project.palette,project.layoutSeed ?? 0,project.decorVersion ?? 0);
      const origin=await survey(v,plan,builder,project.site);
      if(!origin) {
        v.blocked=true;
        if(initial) {v.initialized=true; v.initialTarget=v.completed.length;}
        save();
        announce(v,"There is no clear, flat plot nearby. Materials are kept. Clear a level grassy area on the outskirts, then retry from the project menu.");
        return;
      }
      if(!project.site) {
        const context=styles.samplePlot(dim(),origin,plan);
        v.groundTypes=[...new Set([...v.groundTypes,...context.groundTypes])];
        v.project={id:project.id,variant:project.variant,palette:paletteForFaction(context.palette,v.faction),layoutSeed:project.layoutSeed ?? 0,decorVersion:project.decorVersion ?? 0,site:origin};
        save();oldProject=v.project;
        project=nextProject(v);plan=blueprint(project.id,project.variant,project.palette,project.layoutSeed ?? 0,project.decorVersion ?? 0);
        if(!initial && !ready(v)) {
          announce(v,"The builder found a plot with different local materials. Open the project menu for the updated request; delivered supplies are kept.");
          return;
        }
      }
      plan=moatCommissionPlan(plan,project.moatControlsVersion??1);
      // Recheck the site after the search's last yield and before mutation.
      if(!await clearPlot(origin,plan,v))throw new Error("The building site changed during surveying");
      if(initial || catchUp) {
        const edits=await work(captureEdits(origin,plan,undefined,v.groundTypes));
        const terrain=await work(snapshotSteps(edits.map(edit=>edit.before)));
        v.pending={id:project.id,variant:project.variant,palette:project.palette,layoutSeed:project.layoutSeed ?? 0,decorVersion:project.decorVersion ?? 0,origin,moatControlsVersion:plan.moatControlsVersion??0,phase:"initial",terrain};
        save();durablePending=v.pending;
        rollback=await placeBuilding(origin,plan,edits);
      } else {
        const transaction=await buildWithBuilder(v,builder,origin,plan);
        rollback=transaction.rollback;release=transaction.release;
      }
      durablePending=v.pending;
      arrivals=spawnArrivals(v,plan,origin);
      release?.();
      const building={id:project.id,variant:project.variant,palette:project.palette,layoutSeed:project.layoutSeed ?? 0,decorVersion:project.decorVersion ?? 0,origin,reinforcement:newReinforcement()};
      const moatClaim=completedMoatClaim(plan,origin,`moat:${building.id}:${building.variant}:${origin.x}:${origin.y}:${origin.z}`);
      if(moatClaim){building.moatControlsVersion=1;building.moatClaim=moatClaim;}
      if(v.clerkConstruction){building.clerkConstruction={...v.clerkConstruction};v.clerkConstruction.closed=true;}
      v.completed.push(building);
      ensureBuildingNames(state.villages);
      const home=buildingKey(building);
      for(let i=0;i<arrivals.length;i++) v.residents.push({id:arrivals[i].id,role:hostile(v) ? "citizen" : "resident",...(hostile(v) ? {kind:"custom"} : {}),home:plan.beds[i] ? {building:home,bed:i} : null,work:null});
      v.donations=initial ? oldDonations : remainingCredit(v,project);
      v.pending=null; v.blocked=false; v.project=null;
      autonomy.completed(v,world.getAbsoluteTime());
      save();
      committed=true;
      refreshPlaques();
      try {await work(stockBuilding({village:v,building,dimension:dim(),ItemStack,save}));}catch(error){console.warn("[Living Villages] Room stocking will retry: "+error);}
      try {reconcileResidents(v);} catch(error) {console.warn(`[Living Villages] Staffing: ${error}`);}
      announce(v,catchUp ? `${v.name} worked on ${project.name} while you were away. It is now ready!` : `${project.name} is ready! ${v.name} is now a ${stage(v).toLowerCase()}.`);
    } catch(error) {
      if(!committed) {
        try {
          if(error.recoveryFailed){if(retainJournal(error))return;throw error;}
          for(const entity of arrivals) if(entity.isValid) entity.remove();
          await rollback?.();
          release?.();
          v.completed=oldCompleted; v.donations=oldDonations; v.pending=null;
          v.residents=oldResidents;v.project=oldProject;
          if(oldAutonomy===undefined)delete v.autonomy;else v.autonomy=oldAutonomy;
          v.blocked=!error.unloaded;
          if(initial) {v.initialized=true; v.initialTarget=v.completed.length;}
          save();
        } catch(recoveryError) {
          try {if(retainJournal(recoveryError))return;}catch(saveError){recoveryError=saveError;}
          disabled=true;
          console.error(`[Living Villages] Recovery failed: ${recoveryError}`);
        }
      }
      if(error.unloaded)return;
      console.warn(`[Living Villages] Construction: ${error}`);
      announce(v,error.sourceBiome ? "The builder could not verify local materials for this biome. Supplies are kept. Reload the area or add a biome material rule, then retry." : "The builder couldn't finish. Materials are kept. Clear the plot and a walkable path, then choose Retry with builder.");
    } finally {constructing=false;constructingVillage=null;}
  }
}

function carriedSupplies(player) {
  const inventory=player.getComponent("minecraft:inventory")?.container;
  if(!inventory)return;
  const original=[];
  const stacks=[];
  for(let slot=0;slot<inventory.size;slot++) {
    const item=inventory.getItem(slot);
    original.push(item);
    stacks.push(item ? {typeId:item.typeId,amount:item.amount,tags:item.getTags?.() ?? [],protected:!!item.nameTag || item.getLore().length>0 || (item.getComponent("minecraft:enchantable")?.getEnchantments().length ?? 0)>0} : undefined);
  }
  return {inventory,original,stacks};
}

function contribute(player,v) {
  const carried=carriedSupplies(player);if(!carried)return;
  const {inventory,original,stacks}=carried;
  const plan=donationPlan(v,stacks);
  if(!plan.length) {say(player,"You aren't carrying any of the remaining project materials."); return;}
  const before={...v.donations};
  try {
    for(const entry of plan) {
      const stack=inventory.getItem(entry.slot);
      if(stack.amount === entry.amount) inventory.setItem(entry.slot,undefined);
      else {stack.amount-=entry.amount; inventory.setItem(entry.slot,stack);}
      v.donations[entry.resource]=(v.donations[entry.resource] ?? 0)+entry.amount;
    }
    save();
  } catch(error) {
    for(const entry of plan) inventory.setItem(entry.slot,original[entry.slot]);
    v.donations=before;
    throw error;
  }
  say(player,`Delivered ${plan.reduce((n,e)=>n+e.amount,0)} materials to ${v.name}'s builder. ${ready(v) ? "That's everything — the builder can get to work!" : "Every contribution is shared."}`);
  if(ready(v) && !constructing) {v.blocked=false; void build(v,player);}
}

function reinforcementContext(player,v,building) {
  return player.isValid && !disabled && v.initialized && !v.pending && player.dimension.id==="minecraft:overworld" && distance2(player.location,v.center)<=96**2 && (!building || v.completed.includes(building));
}
function reinforce(player,v,building,expectedLevel) {
  if(!reinforcementContext(player,v,building)) {say(player,"Return to the village while its builder is idle to reinforce this building.");return;}
  const info=reinforcementInfo(building);
  if(info.level!==expectedLevel) {say(player,"Another player reinforced this building. Open its reinforcement request again.");return;}
  if(!info.canUpgrade) {say(player,"This building has reached the reinforcement limit.");return;}
  if(!ensureBuilder(v)?.isValid) {say(player,"The village builder is away. Return to the village center and try again.");return;}
  const carried=carriedSupplies(player);if(!carried)return;
  const {inventory,original,stacks}=carried,delivery=reinforcementDonationPlan(building,stacks);
  if(!delivery.length) {say(player,"You aren't carrying any of the remaining reinforcement materials.");return;}
  const before=building.reinforcement;
  let upgraded;
  try {
    for(const entry of delivery) {
      const item=inventory.getItem(entry.slot);
      if(item.amount===entry.amount)inventory.setItem(entry.slot,undefined);
      else {item.amount-=entry.amount;inventory.setItem(entry.slot,item);}
    }
    upgraded=addReinforcementSupplies(building,delivery);save();
  } catch(error) {
    building.reinforcement=before;
    for(const entry of delivery)inventory.setItem(entry.slot,original[entry.slot]);
    console.warn("[Living Villages] Reinforcement delivery: "+error);
    say(player,"The builder could not save the reinforcement. Your supplies were returned; try again.");
    return;
  }
  refreshPlaques();
  const name=building.name,now=reinforcementInfo(building);
  say(player,upgraded ? `${name} reinforced to level ${now.level}! Extra blast durability: ${now.durability}/${now.maxDurability}. You can reinforce it again.` : `Delivered ${delivery.reduce((n,e)=>n+e.amount,0)} reinforcement supplies for ${name}. Everyone's deliveries count toward its next level.`);
}
async function reinforcementsMenu(player,v) {
  if(!v.completed.length) {say(player,"Complete a village building first, then return here to reinforce it.");return;}
  while(reinforcementContext(player,v)) {
    const options=v.completed.slice(),list=new ActionFormData().title("Reinforce a building").body("Choose a completed building. Each paid reinforcement adds another reserve of blast durability. Deliveries are shared for that building and kept separately from new construction.");
    for(const building of options) {
      const p=projectFor(building.id,building.variant),r=reinforcementInfo(building),o=building.origin;
      list.button(`${building.name} — level ${r.level}\n${p.name}: ${p.designName} · Blast ${r.durability}/${r.maxDurability} · ${o.x}, ${o.y}, ${o.z}`);
    }
    list.button("Close");
    const choice=await list.show(player),building=options[choice.selection];
    if(choice.canceled || !building || !reinforcementContext(player,v,building))return;
    const info=reinforcementInfo(building),p=projectFor(building.id,building.variant);
    const progress=Object.entries(info.needs).map(([id,n])=>`${resourceName(id)}: ${info.donations[id] ?? 0}/${n}`).join("\n");
    const detail=new ActionFormData().title(building.name).body(`${p.name}: ${p.designName}\nLevel ${info.level} · Extra blast durability ${info.durability}/${info.maxDurability}\n\nNext reinforcement: +${info.points} durability, stacking with previous levels. Each protected building block costs one point when an explosion would destroy it.\n\n${progress}\n\nThe builder supplies the rest. Only still-needed materials are taken, and named/enchanted keepsakes are protected. Player mining stays normal. Fire, residents and surrounding terrain are not protected. Reinforcing does not rebuild missing blocks or refill spent older levels.`).button("Deliver reinforcement materials").button("Choose another building").button("Close");
    const result=await detail.show(player);
    if(result.canceled || !reinforcementContext(player,v,building))return;
    if(result.selection===1)continue;
    if(result.selection===0)reinforce(player,v,building,info.level);
    return;
  }
}

const supplyUI=createSupplyUI({ActionFormData,getVillage:id=>state?.villages.find(v=>v.id===id),observe:v=>observeBedrockSupply(v,{world,read:blockAt,workforce,caravans,ItemStack,bathhouse}),valid:(p,v)=>p.dimension.id==="minecraft:overworld"&&distance2(p.location,v.center)<=128**2});

async function menu(player,v) {
  if(hostile(v)) {
    if(forms.has(player.id))return;forms.add(player.id);
    try{const inspection=await new ActionFormData().title(v.name+" — pillager settlement").body(`${v.defeated ? "Defeated" : "Hostile"} · ${stage(v)}\n${v.completed.length} added buildings · ${v.residents.length} managed pillagers\n\nPillager foremen build and develop this settlement autonomously. Their catalog includes every landmark, without building or population requirements. You cannot direct or fund a hostile settlement. Dismantle every labeled purple Hostile Spawn Site and eliminate every founder, settler, worker and foreman for permanent victory. Unloaded members still count. Intact sites replace missing roles gradually. Its existing structures and loot remain after defeat.\n\n${hostileSites.recoveryStatus(v)}\n${network.describe(v)}`).button("Supply graph (read only)").button(v.defeated&&v.hostileSites?.reward ? "Victory record / claim" : "Close").show(player);if(!inspection.canceled&&inspection.selection===0)await supplyUI(player,v.id);
      if(!inspection.canceled&&inspection.selection===1&&v.defeated&&v.hostileSites?.reward){
        const result=await new ActionFormData().title("Permanent victory").body(hostileSites.notice(v)).button(v.hostileSites.reward.owner?"Close":"Claim victory").show(player);
        if(!result.canceled&&!v.hostileSites.reward.owner&&result.selection===0){hostileSites.claim(v,player);await new ActionFormData().title("Victory record").body(hostileSites.notice(v)).button("Close").show(player);}
      }
    }finally{forms.delete(player.id);}return;
  }
  if(forms.has(player.id) || disabled) return;
  forms.add(player.id);
  try {
    if(!v.initialized) {say(player,"The village is being surveyed. Try again in a moment."); return;}
    if(v.pending) {const result=await new ActionFormData().title(v.name+": construction in progress").body("The unfinished project is not completed capacity. You can inspect the supply graph while recovery/construction continues.").button("Supply graph (read only)").button("Close").show(player);if(!result.canceled&&result.selection===0)await supplyUI(player,v.id);return;}
    prepareStyle(v);
    if(!v.project){const planned=nextProject(v);if(planned){const variant=planned.variants.includes(planned.variant) ? planned.variant : planned.variants[hash(v.id+":"+planned.id)%planned.variants.length];if(chooseProject(v,planned.id,variant))save();}}
    const project=nextProject(v);
    const expected=project ? buildingKey(project) : "";
    const progress=project ? Object.entries(project.needs).map(([id,n]) => `${resourceName(id)}: ${Math.min(v.donations[id] ?? 0,n)}/${n}`).join("\n") : "Choose an available design from the building catalog.";
    const bounds=project?designMetadata(project.id,project.variant,project.palette,project.layoutSeed??0,project.decorVersion??0):null;
    const dimensions=bounds?`Required envelope: ${bounds.width} × ${bounds.depth} × ${bounds.height} blocks; two-block walk-out approaches. Use Survey plot for the frozen location and buried levels.\n`:"";
    const body=`${dimensions}${stage(v)}\nAutonomous growth: ${v.autonomy?.enabled===false ? "paused" : "on"} · ${Math.floor((v.autonomy?.awayTicks ?? 0)/1200)} min unspent development time\n\n${project ? "Next: "+project.name+" — "+project.designName+(project.special ? " (special building)" : "") : v.completed.length>=MAX_BUILDINGS ? "Building capacity reached — open Roads and supplies." : "Choose another building design"}\n${progress}\n\nThe village supplies most materials. Your share is at most 25% of the building's material cost.\n\n${v.blocked ? "Clear a flat plot and a walkable path 24–48 blocks from the center, then retry.\n" : ""}Deliver the remaining materials and the builder will go build it. Everyone can help; only what is still needed will be taken.`;
    const form=new ActionFormData().title(v.name).body(body);
    if(project) form.button("Deliver materials to builder").button(ready(v) ? "Retry with builder" : "Materials still needed");
    form.button("Village center").button("Choose building / variant").button("Homes and workplaces").button("Reinforce existing building").button("Population and jobs").button(v.autonomy?.enabled===false ? "Autonomous growth: paused" : "Autonomous growth: on").button("Roads and supplies").button("Supply graph (read only)").button("Close");
    if(project)form.button(previews.has(v.id)?"Hide survey frame":"Survey plot / dimensions").button("Clearing order / status");
    const result=await form.show(player);
    if(result.canceled || !player.isValid) return;
    if(player.dimension.id!=="minecraft:overworld" || distance2(player.location,v.center)>96**2) {say(player,"Return to the village to help."); return;}
    if((nextProject(v) ? buildingKey(nextProject(v)) : "")!==expected || v.pending) {say(player,"The project changed or the builder is busy. Open the menu again."); return;}
    if(project && result.selection===12)await clearingMenu(player,v);
    else if(project && result.selection===11)await previewPlot(player,v);
    else if(project && result.selection===0) contribute(player,v);
    else if(project && result.selection===1) {
      if(ready(v)) {v.blocked=false; void build(v,player);}
      else say(player,"Finish the material goal first. A clear, flat plot is needed 24–48 blocks from the center.");
    } else if(result.selection===(project ? 2 : 0)) say(player,`${v.name} center: ${v.center.x}, ${v.center.y}, ${v.center.z}. Sneak and interact with a villager for projects.`);
    else if(result.selection===(project ? 3 : 1)) await catalog(player,v,expected);
    else if(result.selection===(project ? 4 : 2)) await roster(player,v);
    else if(result.selection===(project ? 5 : 3)) await reinforcementsMenu(player,v);
    else if(result.selection===(project ? 6 : 4)) await populationMenu(player,v);
    else if(result.selection===(project ? 7 : 5)) {
      const old=v.autonomy;v.autonomy={...(old ?? {key:"",elapsed:0,pulse:0,blockedTicks:0,cycle:0}),enabled:old?.enabled===false,lastTick:world.getAbsoluteTime()};
      try{save();}catch(error){if(old===undefined)delete v.autonomy;else v.autonomy=old;throw error;}
      say(player,v.autonomy.enabled ? "Autonomous growth enabled, including progress while you explore elsewhere. Your contributions speed up construction." : "Autonomous growth paused. You can still fund and build projects normally.");
    } else if(result.selection===(project ? 8 : 6))await new ActionFormData().title(v.name+": roads and supplies").body(network.describe(v)).button("Close").show(player);
    else if(result.selection===(project ? 9 : 7))await supplyUI(player,v.id);
  } catch(error) {console.warn(`[Living Villages] Menu: ${error}`); say(player,"Couldn't open the project menu. Close other screens and try again.");}
  finally {forms.delete(player.id);}
}

function visitors(v) {
  if(hostile(v))return;
  const day=Math.floor(world.getAbsoluteTime()/24000);
  const time=world.getTimeOfDay();
  const tag=`lv_visitor:${v.id}`;
  const existing=dim().getEntities({tags:[tag]});
  // Departure also catches a previous day's unloaded visitor when it loads again.
  for(const entity of existing) {
    if(time>=12000 || entity.getDynamicProperty("living_villages:day")!==day) entity.remove();
  }
  if(!visitorDue(v,day,time) || existing.some(e=>e.isValid)) return;
  const market=v.completed.find(b=>b.id==="market" || b.id==="trader");
  const plan=designMetadata(market.id,market.variant,market.palette,market.layoutSeed ?? 0,market.decorVersion ?? 0);
  const at=plan.workplaces[0] ?? {x:5,y:1,z:5};
  const location={x:market.origin.x+at.x+0.5,y:market.origin.y+at.y,z:market.origin.z+at.z+0.5};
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

let scanning=false;
async function scan() {
  if(scanning || disabled || !state)return;scanning=true;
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
      const pillagers=dim().getEntities({type:"minecraft:pillager",location:player.location,maxDistance:64}).slice(0,32),surveyed=new Set();
      for(const raider of pillagers) {
        if(surveyed.has(raider.id))continue;
        if(closestVillage(state.villages,raider.location,160) || state.villages.length>=MAX_VILLAGES)continue;
        const cluster=pillagers.filter(e=>distance2(e.location,raider.location)<32**2);for(const e of cluster)surveyed.add(e.id);if(cluster.length<3)continue;
        const center=cluster.reduce((p,e)=>({x:p.x+e.location.x/cluster.length,y:p.y+e.location.y/cluster.length,z:p.z+e.location.z/cluster.length}),{x:0,y:0,z:0});
        if(!outpostAnchor(blockAt,center))continue;
        if(state.villages.some(v=>cluster.some(e=>(v.founders??[]).includes(e.id)||(v.hostileSites?.dead??[]).includes(e.id))))continue;
        const camp=createVillage(center);camp.faction="pillager";camp.name="Blackbanner "+camp.name;camp.founders=cluster.slice(0,32).map(e=>e.id);for(const founder of cluster)if(!founder.nameTag)founder.nameTag="Blackbanner Founder";camp.initialTarget=hash(camp.id+":pillager")%3;
        state.villages.push(camp);save();
      }
      const v=closestVillage(state.villages,player.location);
      if(v && greeted.get(player.id)!==v.id) {
        greeted.set(player.id,v.id);
        say(player,hostile(v) ? `You discovered ${v.name}, a ${v.defeated ? "defeated" : "hostile"} pillager settlement.` : `You discovered ${v.name}! Sneak and interact with a villager to help the village grow.`);
      } else if(!v) greeted.delete(player.id);
    }
    refreshPlaques();
    const populationBatch=new Set(residents.select(state.villages.filter(v=>!v.defeated&&nearby(v).length)));
    for(const v of state.villages) {
      if(hostile(v)){hostileSites.inspect(v);hostileSites.reward(v);}
      if(!nearby(v).length){autonomy.step(v,world.getAbsoluteTime(),{away:true});continue;}
      if(v.defeated){autonomy.step(v,world.getAbsoluteTime(),{suspended:true});continue;}
      if(constructing)autonomy.step(v,world.getAbsoluteTime(),{away:constructingVillage!==v.id,suspended:constructingVillage===v.id});
      else if(v.pending)autonomy.step(v,world.getAbsoluteTime(),{away:true});
      prepareStyle(v);
      if(v.pending && !constructing) {
        constructing=true;constructingVillage=v.id;try {if(!await recoverConstruction(v))continue;}finally{constructing=false;constructingVillage=null;}
      }
      if(!v.initialized && !constructing) {
        if(v.completed.length>=v.initialTarget) {v.initialized=true; save(); announce(v,`${v.name}: ${stage(v)}.`);}
        else {
          const project=nextProject(v);
          if(!v.project) {
            chooseProject(v,project.id,v.founding?project.variant:project.variants[hash(`${v.id}:${project.id}`)%project.variants.length]);save();
          }
          void build(v,undefined,true);
        }
      }
      if(v.initialized) {
        ensureBuilder(v);
        if(!v.pending) {if(populationBatch.has(v)){reconcileResidents(v);residents.immigrate(v);residents.activities(v);}for(const building of v.completed)await work(stockBuilding({village:v,building,dimension:dim(),ItemStack,save}));}
        autonomy.step(v,world.getAbsoluteTime(),{away:constructing && constructingVillage!==v.id,suspended:constructing && constructingVillage===v.id});
        visitors(v);
        if(ready(v) && !v.blocked && !v.pending && !constructing) void build(v,undefined,false,autonomy.catchUpDue(v));
      }
    }
    const needed=network.tick(world.getAbsoluteTime());
    const commerce=caravans.plan(world.getAbsoluteTime());
    if(!constructing)await work(roads.work(world.getAbsoluteTime(),[...needed,...commerce,...(workforce?.roadIds()??[])]));
  } catch(error) {console.warn(`[Living Villages] Survey: ${error}`);}
  finally {scanning=false;}
}

world.beforeEvents.playerInteractWithBlock.subscribe(event=>{
  if(workforceUI?.blockInteraction(event))return;
  if(disabled || !state)return;
  const match=plaques.find(state.villages,event.block);if(!match)return;
  event.cancel=true;
  if(event.isFirstEvent===false || forms.has(event.player.id))return;
  const player=event.player,{village:v,building:b}=match;
  system.run(async()=>{
    if(!player.isValid || forms.has(player.id) || disabled)return;
    forms.add(player.id);
    try {
      const p=projectFor(b.id,b.variant,b.palette,b.layoutSeed ?? 0,b.decorVersion ?? 0),r=reinforcementInfo(b),o=b.origin;
      const needs=Object.entries(remainingReinforcement(b)).map(([id,n])=>`${resourceName(id)}: ${n} still needed (${r.donations[id] ?? 0}/${r.needs[id]} delivered)`).join("\n");
      const information=new ActionFormData().title(b.name).body(`${p.name}: ${p.designName}\nVillage: ${v.name}\nLocation: ${o.x}, ${o.y}, ${o.z}\nMaterials: ${b.palette?.id ?? "original palette"}\nAppearance: ${b.palette?.theme==="pillager_v1" ? "Pillager" : "Original village style"}\nSource biome: ${b.palette?.source?.biomeId ?? "legacy / unrecorded"}\n${p.rooms} functional rooms · ${p.floors} floors\n${p.beds} bed spaces${p.decorVersion>=2 ? " · "+p.exits.length+" exits · "+p.suites.length+" master suites" : ""}\n\nReinforcement level ${r.level}\nBlast durability: ${r.durability}/${r.maxDurability}\nThis is extra explosion protection, not a measurement of remaining structural blocks. Player mining stays normal.\n\nNext reinforcement adds ${r.points} blast durability.\n${needs}\n\nOn the sign: R = reinforcement level, B = remaining blast durability percentage, L = logs still needed, M = common masonry still needed. Large sign values are rounded down; exact values appear here.\n\nTalk to the village builder and choose this same name under Reinforce existing building to deliver supplies.`);
      const moat=hostile(v)?null:buildingMoatClaim(b);
      if(moat)information.button('Moat controls and exact costs');
      information.button('Close');
      const choice=await information.show(player);
      if(moat&&!choice.canceled&&choice.selection===0&&player.isValid&&v.faction!=='pillager')
        await showMoatControls({player,village:v,building:b,requests:moatRequests,ActionFormData,ModalFormData});
    } catch(error){say(player,error.message??String(error));console.warn("[Living Villages] Building information: "+error);}
    finally{forms.delete(player.id);}
  });
});

world.beforeEvents.playerInteractWithEntity.subscribe(event => {
  if(bathhouse?.entityInteraction(event))return;
  if(clinic?.entityInteraction(event))return;
  if(workforceUI?.entityInteraction(event))return;
  if(disabled || !state || (!VANILLA.has(event.target.typeId) && !["living_villages:builder","living_villages:merchant",CUSTOM_RESIDENT,PILLAGER_BUILDER,PILLAGER_RESIDENT].includes(event.target.typeId))) return;
  if(event.player.dimension.id!=="minecraft:overworld") return;
  const v=closestVillage(state.villages,event.target.location);
  if(!v) return;
  // Normal interaction with the resident builder opens projects. Visitors keep
  // their trade interaction, and sneak + interact with other villagers still works.
  if(event.target.id===v.builderId ? event.player.isSneaking && !v.pending : !event.player.isSneaking) return;
  event.cancel=true;
  const player=event.player;
  system.run(()=>menu(player,v));
});
world.afterEvents.entityDie.subscribe(event=>{
  if(!state || disabled) return;
  const id=event.deadEntity.id,player=event.damageSource?.damagingEntity;
  for(const village of state.villages) {
    if(hostile(village)){hostileSites.death(village,id,player);continue;}
    const changed=village.builderId===id||village.residents.some(r=>r.id===id);
    if(village.builderId===id)village.builderId=null;
    village.residents=village.residents.filter(r=>r.id!==id);if(changed)save();
  }
});
installMoatCommands({system,getVillages:()=>state?.villages,paused:()=>disabled,closestVillage,
 requests:moatRequests,forms,say,ActionFormData,ModalFormData});
system.afterEvents.scriptEventReceive.subscribe(event => {
  if(event.id!=="living_villages:status" || event.sourceEntity?.typeId!=="minecraft:player") return;
  const player=event.sourceEntity;
  if(disabled) {say(player,"Village scripts are paused; inspect the content log and saved data."); return;}
  if(!state || player.dimension.id!=="minecraft:overworld") return;
  const v=closestVillage(state.villages,player.location);
  if(v) menu(player,v); else say(player,"Find a village with at least three nearby villagers first.");
});
system.run(()=>{
  try {state=loadState(id=>world.getDynamicProperty(id),saveCache);if(ensureBuildingNames(state.villages))save();network.init();caravans.init();}
  catch(error) {disabled=true; console.error(`[Living Villages] Save not loaded: ${error}`);}
});
world.afterEvents.projectileHitEntity.subscribe(event=>{if(state&&!disabled)hostileSites.struck(event.getEntityHit().entity,event.source);});
world.afterEvents.entityHitEntity.subscribe(event=>{if(state&&!disabled)hostileSites.struck(event.hitEntity,event.damagingEntity);});
world.afterEvents.playerBreakBlock.subscribe(event=>{if(state&&!disabled&&event.dimension.id==="minecraft:overworld")hostileSites.broken(event.block.location,event.player);});
system.runInterval(scan,100);
system.runInterval(()=>previews.step(),20);
caravans.start();
const workerTrees=installTreeFelling({world,system,ItemStack,BlockPermutation,getVillages:()=>state?.villages,isRoadProtected:p=>roads.protectedAt(p) || caravans.protectedAt(p) || !!workforce?.protectedAt(p)});
const clearingSets=new WeakMap();
const clearingControls=createClearingControls({world,save,canAttest:(v,p)=>!hostile(v)&&closestVillage(state.villages,p.location,128)===v,staffAvailable:(v,id)=>clearingWorkerIdle(workforce?.records.get(id)),
 isClear:(v,plan,origin,checked)=>inspectSite(p=>{checked(p);return blockAt(p);},origin,plan,v.groundTypes),
 read:p=>{const b=blockAt(p);const container=b?.getComponent("minecraft:inventory")?.container;return b?{typeId:b.typeId,states:b.permutation.getAllStates(),waterlogged:b.isWaterlogged,liquid:b.isLiquid,isAir:b.isAir,isSolid:b.isSolid,hasInventory:!!container,container}:undefined;},
 protectedAt:(p,own)=>settlementReserved(p)||roads.protectedAt(p)||caravans.protectedAt(p)||!!workforce?.protectedAt(p)||state.villages.some(v=>{
  if(v===own||!v.clearing||['clear','cancelled'].includes(v.clearing.state))return false;
  let cells=clearingSets.get(v.clearing);if(!cells){cells=new Set(v.clearing.cells.map(c=>`${c.at.x},${c.at.y},${c.at.z}`));clearingSets.set(v.clearing,cells);}return cells.has(`${p.x},${p.y},${p.z}`);
 }),placedAt:p=>workerTrees.placedAt(p)||clearingControls.placed(p),entity:id=>{try{return world.getEntity(id);}catch{return undefined;}},getStores:v=>workforce?.publicStores(v)??[]});
// Bound normal clearing work to one order turn per village per second.
system.runInterval(()=>{
 if(!state||disabled)return;
 for(const v of state.villages){
  if(!v.clearing||['review','clear','cancelled'].includes(v.clearing.state))continue;
  const project=nextProject(v);if(!project?.site)continue;
  const plan=blueprint(project.id,project.variant,project.palette,project.layoutSeed??0,project.decorVersion??0);
  try{clearingControls.step(v,project,plan);}catch(error){console.warn('[Living Villages] Clearing waits: '+error);}
 }
},20);
world.afterEvents.playerPlaceBlock.subscribe(e=>{if(e.block.dimension.id!=="minecraft:overworld")return;try{clearingControls.recordPlacement(e.block.location);}catch(error){console.warn('[Living Villages] Clearing placement provenance unavailable: '+error);}});
world.afterEvents.playerBreakBlock?.subscribe?.(e=>{if(e.block.dimension.id==='minecraft:overworld')clearingControls.invalidate(e.block.location);});
world.afterEvents.blockExplode?.subscribe?.(e=>{if(e.block.dimension.id==='minecraft:overworld')clearingControls.invalidate(e.block.location);});

async function clearingMenu(player,v){
 const project=nextProject(v);
 if(!project?.site||v.pending){say(player,'Use Survey plot first. Existing pending construction keeps its original recovery journal.');return;}
 const plan=blueprint(project.id,project.variant,project.palette,project.layoutSeed??0,project.decorVersion??0);
 const order=await work(clearingControls.review(v,project,plan));
 if(v.clearing!==order||!player.isValid)return;
 if(order.state!=='review')clearingControls.step(v,project,plan);
 const current=v.clearing;
 const form=new ActionFormData().title(v.name+' — clearing review').body(
  `${current.id}\n${current.cells.length} frozen cells (including complete recognized tree attachments).\nProgress ${current.cursor}/${current.cells.length} · ${current.state}\n${current.reason}\n\nUnknown history is not automatically trusted. Inspect the next named source and separately confirm it is natural unbuilt terrain/tree before equipped crew can harvest it. Known placements remain protected. The commissioned design stays unchanged.`);
 const candidates=v.residents.filter(r=>['miner','lumberjack'].includes(r.role)).slice(0,32);
 const assignable=['review','pending','approved'].includes(current.state)&&!current.operation;
 if(assignable)for(const r of candidates)form.button(`Approve: ${r.name??r.role} (${r.role})`);
 const face=current.cells[current.cursor],confirmable=!!face&&!current.operation&&!current.cancel;
 if(confirmable)form.button('Inspect and confirm next natural source');
 form.button('Cancel clearing order').button('Close');
 const result=await form.show(player);if(result.canceled||!player.isValid||v.clearing!==current)return;
 const approvals=assignable?candidates.length:0;
 if(result.selection<approvals){const r=candidates[result.selection];clearingControls.approve(v,r.id,r.role);clearingControls.step(v,project,plan);say(player,v.clearing.reason);}
 else if(confirmable&&result.selection===approvals){
  const confirmation=await new ActionFormData().title('Confirm only this natural source').body(`${JSON.stringify(face.at)}\n${face.before}\n\nInspect this exact block. Confirm only natural, unbuilt terrain or a recognized natural tree. Never confirm player work. This is separate from assigning crew; changed plans, known placements and protected blocks remain blocked.`).button('I inspected this exact natural source').button('Keep it protected').show(player);
  if(!confirmation.canceled&&confirmation.selection===0&&player.isValid&&v.clearing===current){try{clearingControls.attest(v,project,plan,player,face);say(player,v.clearing.reason);}catch(error){say(player,error.message);}}
 }else if(result.selection===approvals+(confirmable?1:0)){clearingControls.cancel(v);say(player,v.clearing.reason);}
}

installReinforcement({world,system,getVillages:()=>disabled ? undefined : state?.villages,save,onChange:refreshPlaques});

const workerMachines=installMachinery({observeWork:(m,events)=>{try{workforce.observeMachine(m,events);}catch{}},world,system,ItemStack,BlockPermutation,ActionFormData,getVillages:()=>disabled ? undefined : state?.villages,inventoryLocked:p=>workforce?.inventoryLocked(p)??false,isRoadProtected:p=>roads.protectedAt(p) || caravans.protectedAt(p) || !!workforce?.protectedAt(p,null,{machinery:true}) || !!workforce?.exploration.trailAt(p)});
function workerDiscovery(at,source){
  if(!state||disabled)return;const known=closestVillage(state.villages,at,64);if(known)return known.id===source?.id?undefined:known;
  const villagers=dim().getEntities({type:"minecraft:villager_v2",location:at,maxDistance:40});
  if(villagers.length<3||state.villages.length>=MAX_VILLAGES)return;
  const cluster=villagers.filter(e=>distance2(e.location,villagers[0].location)<32**2);if(cluster.length<3)return;
  const center=cluster.reduce((p,e)=>({x:p.x+e.location.x/cluster.length,y:p.y+e.location.y/cluster.length,z:p.z+e.location.z/cluster.length}),{x:0,y:0,z:0}),v=createVillage(center);
  state.villages.push(v);try{save();}catch(error){state.villages.pop();throw error;}return v;
}
function foundSettlement(source,site,members,token){
  if(!state||disabled)return;const existing=state.villages.find(v=>v.founding?.token===token);if(existing)return existing;
  if(state.villages.length>=MAX_VILLAGES)return;const center={x:site.at[0],y:site.at[1],z:site.at[2]};if(closestVillage(state.villages,center,128))return;
  const camp=createVillage(center);camp.faction=source.faction??"friendly";camp.palette=site.palette;camp.initialTarget=3;camp.workforceEnabled=true;
  camp.founding={version:1,token,from:source.id,queue:[{id:"cottage",variant:"parlor"},{id:"cottage",variant:"gable"},{id:"market",variant:"row"}]};
  const ids=new Set(members.map(e=>e.id)),before=source.residents;source.residents=before.filter(r=>!ids.has(r.id));
  const roles=["pioneer","farmer","lumberjack","miner","arborist"];
  camp.residents=members.map((e,i)=>({id:e.id,kind:"custom",role:roles[i],name:e.nameTag||roleLabel(roles[i]),home:null,work:null,manualRole:true}));
  state.villages.push(camp);try{save();}catch(error){state.villages.pop();source.residents=before;throw error;}
  for(const [i,e] of members.entries()){e.removeTag(`lv_home:${source.id}`);e.setDynamicProperty("living_villages:home","null");e.setDynamicProperty("living_villages:work","null");e.addTag(`lv_home:${camp.id}`);e.triggerEvent("living_villages:job_"+roles[i]);e.setDynamicProperty("living_villages:role",roles[i]);}
  return camp;
}
workforce=createWorkforce({world,system,ItemStack,BlockPermutation,SignSide,getVillages:()=>disabled?undefined:state?.villages,save,roads,machinery:workerMachines,paused:()=>disabled||constructing,clearingWork:(v,r,actor,job,now,navigation)=>clearingControls.walk(v,r,actor,job,now,navigation),
 sourcePalette:p=>styles.samplePlot(dim(),{...p,y:p.y-1},{width:1,depth:1,height:3,entry:{y:1}}),placedAt:p=>workerTrees?.placedAt(p)??false,discover:workerDiscovery,foundSettlement,
 protectedAt:p=>roads.protectedAt(p)||caravans.protectedAt(p)||settlementReserved(p),trailBlocked:p=>caravans.protectedAt(p)||settlementReserved(p)});
workforce.api.colonies=createWorkerColonies(workforce.api);
workforceUI=createWorkforceUI({world,system,ActionFormData,ModalFormData,workforce,getVillages:()=>disabled?undefined:state?.villages});
installGravestones({world,system,BlockPermutation});
createSettlementLighting({world,system,BlockPermutation,getVillages:()=>disabled?undefined:state?.villages,canWork:()=>!disabled&&!constructing,basicTorches:true,
 reserved:p=>settlementReserved(p)||roads.protectedAt(p)||caravans.protectedAt(p)||!!workforce?.protectedAt(p)});
createBuildingLighting({world,system,BlockPermutation,getVillages:()=>disabled?undefined:state?.villages,canWork:()=>!disabled&&!constructing,
 reserved:p=>roads.protectedAt(p)||caravans.protectedAt(p)||!!workforce?.protectedAt(p)});
createStreetscape({world,system,BlockPermutation,getVillages:()=>disabled?undefined:state?.villages,canWork:()=>!disabled&&!constructing,allowLamps:false,
 sourcePalette:(origin,plan)=>styles.samplePlot(dim(),origin,plan),roadAt:p=>roads.protectedAt(p),
 reserved:p=>settlementReserved(p)||roads.protectedAt(p)||caravans.protectedAt(p)||!!workforce?.protectedAt(p)});

// Defer writes out of restricted before-event execution. Conservative audits
// are harmless if another add-on cancels the corresponding world change.
world.beforeEvents.playerBreakBlock.subscribe(event=>{
  if(event.block.dimension.id!=="minecraft:overworld")return;
  const at={...event.block.location};if(workforce?.stores.farmerReservedAt(at)){event.cancel=true;return;}system.run(()=>{if(!disabled && state)roads.invalidate(at);});
});
world.beforeEvents.explosion.subscribe(event=>{
  if(event.dimension.id!=="minecraft:overworld")return;
  event.setImpactedBlocks(event.getImpactedBlocks().filter(b=>!workforce?.stores.farmerReservedAt(b.location)));
  const affected=event.getImpactedBlocks().map(b=>({...b.location}));
  system.run(()=>{if(!disabled && state)for(const at of affected)roads.invalidate(at);});
});

clinic=createClinic({world,system,ActionFormData,getVillages:()=>state?.villages,read:blockAt,disabled:()=>disabled,requestSupplies:(player,v)=>workforceUI.services(player,v)});
bathhouse=createBathhouse({world,system,ActionFormData,ItemStack,getVillages:()=>state?.villages,read:blockAt,disabled:()=>disabled});
system.runInterval(()=>bathhouse.tick(),1);
world.afterEvents.entityDie.subscribe(({deadEntity})=>bathhouse.stop(deadEntity.id));
world.afterEvents.playerLeave.subscribe(({playerId})=>bathhouse.stop(playerId));

// Stable interaction hook also guards placement/seed use into the one reserved
// work face. Public chests and all unreserved field cells stay accessible.
world.beforeEvents.playerInteractWithBlock.subscribe(event=>{
 if(event.block.dimension.id!=="minecraft:overworld")return;
 const p=event.block.location,offset={Up:[0,1,0],Down:[0,-1,0],North:[0,0,-1],South:[0,0,1],East:[1,0,0],West:[-1,0,0]}[event.blockFace]??[0,0,0];
 if(workforce?.stores.farmerReservedAt(p)||(!event.block.getComponent("minecraft:inventory")||event.player.isSneaking)&&workforce?.stores.farmerReservedAt({x:p.x+offset[0],y:p.y+offset[1],z:p.z+offset[2]}))event.cancel=true;
});
