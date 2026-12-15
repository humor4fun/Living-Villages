// Executes the real entry point against a small engine adapter. This verifies
// orchestration and rollback; it does not validate Bedrock rendering or schemas.
import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {newReinforcement,reinforcementInfo} from "../packs/living_villages_bp/scripts/reinforcement.js";
import {resetRuntime,permutation,world,ItemStack} from "./fixtures.mjs";
import {MACHINE,framePositions} from "../packs/living_villages_bp/scripts/machinery.js";
import {createVillage,parseState,PROJECTS as CATALOG_PROJECTS,SCHEMA,projectFor,availableProjects,nextProject,MAX_BUILDINGS,ready} from "../packs/living_villages_bp/scripts/domain.js";
const PROJECTS=CATALOG_PROJECTS.map(p=>p.id==="cottage" ? projectFor("cottage","legacy") : p);
let instance=0;
async function setup({funded=true,project,biomeId}={}) {
  const village=createVillage({x:0,y:64,z:0});
  village.initialized=true;
  village.initialTarget=0;
  village.project=project ?? {id:"cottage",variant:"legacy"};
  village.donations=funded ? {...(project ? projectFor(project.id,project.variant,project.palette ?? null,project.layoutSeed ?? 0,project.decorVersion ?? 0) : PROJECTS[0]).needs} : {};
  const r=resetRuntime();r.biomeId=biomeId;
  const builder=r.dimension.spawnEntity("living_villages:builder",{x:0.5,y:64,z:0.5});
  village.builderId=builder.id;
  r.saved=JSON.stringify({schema:SCHEMA,villages:[village]});
  await loadEntry(r);
  return r;
}
async function loadEntry(r) {
  r.scan=null;r.extraIntervals=[];r.scriptHandlers=[];r.handlers={};
  let source=fs.readFileSync(new URL("../packs/living_villages_bp/scripts/main.js",import.meta.url),"utf8");
  source=source.replaceAll('"@minecraft/server"',JSON.stringify(new URL("./fixtures.mjs",import.meta.url).href))
    .replaceAll('"@minecraft/server-ui"',JSON.stringify(new URL("./fixtures.mjs",import.meta.url).href))
    .replaceAll('"./domain.js"',JSON.stringify(new URL("../packs/living_villages_bp/scripts/domain.js",import.meta.url).href))
    .replaceAll('"./blueprints.js"',JSON.stringify(new URL("../packs/living_villages_bp/scripts/blueprints.js",import.meta.url).href))
    .replaceAll('"./economy.js"',JSON.stringify(new URL("../packs/living_villages_bp/scripts/economy.js",import.meta.url).href));
  source=source.replaceAll('"./journal.js"',JSON.stringify(new URL("../packs/living_villages_bp/scripts/journal.js",import.meta.url).href));
  for(const name of ["housing","storage","tree-runtime","biome-runtime","reinforcement","reinforcement-runtime","design-metadata","loot-runtime","block-states","building-info","building-plaques","machinery-runtime","jobs","residents-runtime","mega-catalog","autonomy","factions","pillager-style","roads-runtime","networks","gravestones-runtime","caravans-runtime","workforce-runtime","workforce-ui","worker-colonies","building-lighting","settlement-lighting","streetscape-runtime"]) source=source.replaceAll(`"./${name}.js"`,JSON.stringify(new URL(`../packs/living_villages_bp/scripts/${name}.js`,import.meta.url).href));
  await import(`data:text/javascript;base64,${Buffer.from(source+`\n// instance ${instance++}`).toString("base64")}`);
  await r.flush();
}
async function fundRequotedProject(r) {
 const s=parseState(r.saved),v=s.villages[0],p=nextProject(v);for(const [id,n] of Object.entries(p.needs))v.donations[id]=Math.max(v.donations[id] ?? 0,n);r.saved=JSON.stringify(s);await loadEntry(r);
}
async function choose(r,player,selection) {
  r.formResponses.push({canceled:false,selection});
  r.scriptEvent({id:"living_villages:status",sourceEntity:player});
  await r.flush();
  for(let i=0;i<8 && r.jobs.length;i++){r.finishJobs();await r.flush();}
}
test("Runtime: a completed building has a saved identity, an entrance plaque and matching builder requests",async()=>{
  const r=await setup(),p=r.player();await choose(r,p,1);await r.drain();
  const b=parseState(r.saved).villages[0].completed[0];
  assert.equal(b.name.split(" ").length,4);assert(b.plaque);
  const block=r.dimension.getBlock(b.plaque),event={block,player:p,isFirstEvent:true};
  r.blockInteract(event);assert(event.cancel);await r.flush();
  const info=r.forms.at(-1);assert.equal(info.title,b.name);assert(info.body.includes("Any logs:"));assert(info.body.includes("Blast durability: 0/0"));assert(!info.body.includes("undefined"));
  const count=r.forms.length;r.blockInteract({block,player:p,isFirstEvent:false});await r.flush();assert.equal(r.forms.length,count);
  await reinforceFromMenu(r,p);
  assert(r.forms.some(f=>f.title==="Reinforce a building" && f.buttons.some(label=>label.startsWith(b.name))));
  await loadEntry(r);assert.equal(parseState(r.saved).villages[0].completed[0].name,b.name);
  r.blockInteract({block,player:p,isFirstEvent:true});await r.flush();assert.equal(r.forms.at(-1).title,b.name);
});
test("Runtime: older completed buildings gain plaques without changing layouts, contributions, stock or reinforcement",async()=>{
  const r=await setup(),p=r.player();await choose(r,p,1);await r.drain();
  const old=parseState(r.saved),b=old.villages[0].completed[0];
  r.dimension.getBlock(b.plaque).setType("minecraft:air");delete b.name;delete b.plaque;
  b.reinforcement.donations={logs:1};old.villages[0].donations={logs:7};
  const snapshot=JSON.stringify(b);r.saved=JSON.stringify(old);await loadEntry(r);
  const renamed=parseState(r.saved).villages[0].completed[0];assert(renamed.name);assert.equal(renamed.plaque,undefined);
  r.scan();await r.drain();const now=parseState(r.saved).villages[0].completed[0];assert(now.plaque);
  const {name,plaque,...unchanged}=now;assert.equal(JSON.stringify(unchanged),snapshot);
  assert.deepEqual(parseState(r.saved).villages[0].donations,{logs:7});
});
test("Runtime: plaque health and material requests update immediately after payments and explosion wear",async()=>{
  const r=await setup(),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  await choose(r,p,1);await r.drain();await reinforceFromMenu(r,p);
  const b=parseState(r.saved).villages[0].completed[0],sign=r.dimension.getBlock(b.plaque).getComponent("minecraft:sign");
  assert(sign.getText().includes("R1 B100%"));
  const block=r.dimension.getBlock(b.origin),event={dimension:r.dimension,blocks:[block],getImpactedBlocks(){return this.blocks;},setImpactedBlocks(blocks){this.blocks=blocks;}};
  r.explosion(event);await r.flush();assert(sign.getText().includes("R1 B99%"));
  r.blockInteract({block:r.dimension.getBlock(b.plaque),player:p,isFirstEvent:true});await r.flush();
  assert(r.forms.at(-1).body.includes(`Blast durability: ${b.reinforcement.durability-1}/${b.reinforcement.durability}`));
});
test("Runtime: builder walks to the site, builds in stages and consumes contributions once",async()=>{
  const r=await setup(), player=r.player();
  await choose(r,player,1);
  r.finishJobs();await r.flush();
  assert.equal(JSON.parse(r.saved).villages[0].pending.phase,"walking");
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="minecraft:bed").length,0);
  assert(r.entities[0].events.includes("living_villages:travel"));
  await r.drain();
  const village=parseState(r.saved).villages[0];
  assert.deepEqual(village.completed.map(b=>b.id),["cottage"]);
  assert.deepEqual(village.donations,{});
  assert.equal(r.entities.filter(e=>e.isValid).length,3);
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="minecraft:bed").length,4);
  assert.equal(village.pending,null);
  assert(r.entities[0].events.includes("living_villages:work"));
  assert.equal(r.entities[0].events.at(-1),"living_villages:finish");
  assert(![...r.blocks.values()].some(b=>b.typeId==="living_villages:construction_site"));
  await choose(r,player,1);
  await r.drain();
  assert.equal(parseState(r.saved).villages[0].completed.length,1);
});
for(const failure of ["block writes","resident spawning"]) {
  test(`Runtime: failed ${failure} rolls back buildings and keeps contributions`,async()=>{
    const r=await setup(), player=r.player();
    if(failure==="block writes") r.failEditAt=20; else r.failSpawnAt=3;
    await choose(r,player,1);
    await r.drain();
    const village=parseState(r.saved).villages[0];
    assert.equal(village.completed.length,0);
    assert.deepEqual(village.donations,PROJECTS[0].needs);
    assert.equal(r.entities.filter(e=>e.isValid).length,1);
    for(const [key,b] of r.blocks) assert.equal(b.typeId,key.split(",")[1]==="63" ? "minecraft:grass_block" : "minecraft:air");
  });
}
test("Runtime: multiplayer contributions never overcharge a completed material goal",async()=>{
  const r=await setup();
  // Finish the funded cottage, then let two players fund the same market.
  const first=r.player("first",[["minecraft:birch_log",64],["minecraft:red_wool",64],["minecraft:cobblestone",64]]);
  await choose(r,first,1);await r.drain();
  const second=r.player("second",[["minecraft:spruce_log",64],["minecraft:white_wool",64],["minecraft:cobblestone",64]]);
  await choose(r,first,0);
  const request=nextProject(parseState(r.saved).villages[0]);
  await choose(r,second,0);
  assert.equal(first.inventory.getItem(0).amount,64-request.needs.logs);
  assert.equal(first.inventory.getItem(1).amount,64-request.needs.wool);
  assert.equal(second.inventory.getItem(0).amount,64);
  assert.equal(second.inventory.getItem(1).amount,64);
  const village=parseState(r.saved).villages[0];
  assert.deepEqual(village.donations,request.needs);
  await r.drain();
});
test("Runtime: villagers are discovered without commands and initialized at a bounded stage",async()=>{
  const r=await setup();
  const player=r.player();player.location={x:500,y:64,z:0};
  for(const x of [498,500,502]) r.dimension.spawnEntity("minecraft:villager_v2",{x,y:64,z:0});
  for(let i=0;i<4;i++) {r.scan();await r.drain();}
  const discovered=parseState(r.saved).villages.find(v=>v.center.x===500);
  assert(discovered);
  assert(discovered.initialized);
  assert.equal(discovered.completed.length,discovered.initialTarget);
  assert(discovered.builderId);
});
test("Runtime: final delivery automatically sends the builder without a separate Build action",async()=>{
  const r=await setup({funded:false});
  const p=r.player("donor",[["minecraft:cherry_log",64],["minecraft:cobblestone",64],["minecraft:black_wool",64],["minecraft:sand",64]]);
  await choose(r,p,0);
  r.finishJobs();await r.flush();
  assert.equal(JSON.parse(r.saved).villages[0].pending.phase,"walking");
  await r.drain();
  assert.equal(parseState(r.saved).villages[0].completed.length,1);
});
test("Runtime: unreachable sites time out without teleporting, building, or losing resources",async()=>{
  const r=await setup(),p=r.player();r.canNavigate=false;
  await choose(r,p,1);await r.drain();
  const v=parseState(r.saved).villages[0];
  assert.equal(v.completed.length,0);assert.deepEqual(v.donations,PROJECTS[0].needs);
  assert.equal(r.entities[0].location.x,0.5);
  assert.equal(v.blocked,true);
  assert(![...r.blocks.values()].some(b=>b.typeId==="living_villages:construction_site"));
});
test("Runtime: player edits during construction are preserved when the builder cancels",async()=>{
  const r=await setup(),p=r.player();
  await choose(r,p,1);r.finishJobs();await r.flush();
  // Wait for the foundation to appear, then replace one foundation block.
  for(let i=0;i<30 && ![...r.blocks.values()].some(b=>b.typeId==="minecraft:cobblestone");i++) await r.advance();
  const foundation=[...r.blocks].find(([,b])=>b.typeId==="minecraft:cobblestone");
  assert(foundation);
  r.blocks.set(foundation[0],permutation("minecraft:diamond_block"));
  await r.drain();
  assert.equal(r.blocks.get(foundation[0]).typeId,"minecraft:diamond_block");
  assert.equal(parseState(r.saved).villages[0].completed.length,0);
  assert.deepEqual(parseState(r.saved).villages[0].donations,PROJECTS[0].needs);
});
for(const phase of ["walking","building"]) {
  test(`Runtime: saving during ${phase} recovers and rebuilds once after reload`,async()=>{
    const r=await setup(),p=r.player();
    await choose(r,p,1);r.finishJobs();await r.flush();
    if(phase==="building") {
      for(let i=0;i<30 && ![...r.blocks.values()].some(b=>b.typeId==="minecraft:cobblestone");i++) await r.advance();
    }
    assert.equal(JSON.parse(r.saved).villages[0].pending.phase,phase);
    assert.doesNotThrow(()=>parseState(r.saved));
    r.timers=[];r.jobs=[];r.deferred=[];
    await loadEntry(r);
    r.scan();await r.drain();
    const v=parseState(r.saved).villages[0];
    assert.equal(v.completed.length,1);
    assert.equal(v.pending,null);
    assert.equal(r.entities.filter(e=>e.isValid).length,3);
    assert(![...r.blocks.values()].some(b=>b.typeId==="living_villages:construction_site"));
  });
}
test("Runtime: attached trader shop creates a housed merchant and does not duplicate on scans",async()=>{
  const r=await setup({project:{id:"trader",variant:"shop_home"}}),p=r.player();
  await choose(r,p,1);await r.drain();
  let v=parseState(r.saved).villages[0];
  assert.equal(v.completed[0].variant,"shop_home");
  assert.equal(v.residents.length,1);
  assert.equal(v.residents[0].home.building,"trader:shop_home");
  assert.equal(v.residents[0].work.building,"trader:shop_home");
  assert.equal(r.entities.find(e=>e.id===v.residents[0].id).typeId,"living_villages:merchant");
  r.scan();r.scan();await r.drain();
  v=parseState(r.saved).villages[0];assert.equal(v.residents.length,1);
});
test("Runtime: standalone store gains a shopkeeper after a separate house is built",async()=>{
  const r=await setup({project:{id:"trader",variant:"store"}});
  const p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64],["minecraft:white_wool",64],["minecraft:sand",64],["minecraft:birch_log",64],["minecraft:oak_log",64]]);
  await choose(r,p,1);await r.drain();
  let v=parseState(r.saved).villages[0];assert.equal(v.residents.length,0);
  r.formResponses.push({canceled:false,selection:3},{canceled:false,selection:0},{canceled:false,selection:1});
  r.scriptEvent({id:"living_villages:status",sourceEntity:p});await r.flush();
  assert.equal(parseState(r.saved).villages[0].project.variant,"gable");
  await choose(r,p,0);await r.drain();
  v=parseState(r.saved).villages[0];
  const merchant=v.residents.find(r=>r.role==="trader");
  assert(merchant,JSON.stringify({project:v.project,donations:v.donations,messages:r.messages.slice(-5)}));assert.equal(merchant.home.building,"cottage:gable");
  assert.equal(merchant.work.building,"trader:store");
});
test("Runtime: native blacksmith starts with an armorer profession and attached housing",async()=>{
  const r=await setup({project:{id:"blacksmith",variant:"forge_home"}}),p=r.player();
  await choose(r,p,1);await r.drain();
  const v=parseState(r.saved).villages[0],smith=v.residents.find(r=>r.role==="blacksmith");
  assert(smith);assert.equal(smith.home.building,"blacksmith:forge_home");
  assert(r.entities.find(e=>e.id===smith.id).events.includes("minecraft:become_armorer"));
});
test("Runtime: saving during an attached workshop build keeps the selected variant on recovery",async()=>{
  const r=await setup({project:{id:"repair",variant:"workshop_home"}}),p=r.player();
  await choose(r,p,1);r.finishJobs();await r.flush();
  for(let i=0;i<30 && ![...r.blocks.values()].some(b=>b.typeId==="minecraft:cobblestone");i++)await r.advance();
  assert.equal(JSON.parse(r.saved).villages[0].pending.variant,"workshop_home");
  r.timers=[];r.jobs=[];r.deferred=[];await loadEntry(r);
  r.scan();await r.drain();
  const v=parseState(r.saved).villages[0];
  assert.equal(v.completed[0].id,"repair");assert.equal(v.completed[0].variant,"workshop_home");
  assert.equal(v.residents.filter(r=>r.role==="repairer").length,1);
});
test("Runtime: tower ladders are installed after their backing blocks",async()=>{
  const r=await setup({project:{id:"lookout",variant:"stone"}}),p=r.player();r.enforceLadderSupport=true;
  await choose(r,p,1);await r.drain();
  const v=parseState(r.saved).villages[0];
  assert.equal(v.completed[0].variant,"stone");
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="minecraft:ladder").length,8);
  assert.equal(r.entities.filter(e=>e.isValid).length,1);
});
for(const variant of ["bell","fountain"]) {
  test(`Runtime: ${variant} square completes as a civic structure without spawning villagers`,async()=>{
    const r=await setup({project:{id:"town_square",variant}}),p=r.player();
    await choose(r,p,1);await r.drain();
    assert.equal(parseState(r.saved).villages[0].completed[0].variant,variant);
    assert.equal(r.entities.filter(e=>e.isValid).length,1);
  });
}
test("Runtime: an armory recruits an armorer housed in the barracks",async()=>{
  const r=await setup({project:{id:"guard_station",variant:"barracks"}});
  const p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64],["minecraft:iron_block",4],["minecraft:cobblestone",64],["minecraft:sand",64]]);
  await choose(r,p,1);await r.drain();
  let v=parseState(r.saved).villages[0];assert.equal(v.residents.length,0);
  r.formResponses.push({canceled:false,selection:3},{canceled:false,selection:12},{canceled:false,selection:1},{canceled:false,selection:1});
  r.scriptEvent({id:"living_villages:status",sourceEntity:p});await r.flush();
  await choose(r,p,0);await r.drain();
  v=parseState(r.saved).villages[0];
  const armorer=v.residents.find(r=>r.role==="armorer");
  assert(armorer,JSON.stringify({project:v.project,donations:v.donations,messages:r.messages.slice(-5)}));assert.equal(armorer.home.building,"guard_station:barracks");
  assert.equal(armorer.work.building,"armory:reinforced");
  assert.equal(p.inventory.getItem(2).amount,3);
});
test("Runtime: an interrupted lookout resumes with its access ladder intact",async()=>{
  const r=await setup({project:{id:"lookout",variant:"timber"}}),p=r.player();
  r.enforceLadderSupport=true;
  await choose(r,p,1);r.finishJobs();await r.flush();
  for(let i=0;i<30 && ![...r.blocks.values()].some(b=>b.typeId==="minecraft:cobblestone");i++)await r.advance();
  r.timers=[];r.jobs=[];r.deferred=[];await loadEntry(r);
  r.scan();await r.drain();
  const v=parseState(r.saved).villages[0];
  assert.equal(v.completed[0].id,"lookout");assert.equal(v.pending,null);
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="minecraft:ladder").length,6);
});

test("Runtime: desert buildings use local materials, reprice fairly, and recover with the exact saved palette",async()=>{
  const r=await setup({biomeId:"minecraft:desert"}),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:sandstone",64],["minecraft:cobblestone",64],["minecraft:sand",64],["minecraft:white_wool",64]]);
  await choose(r,p,1);await r.drain();
  let v=parseState(r.saved).villages[0];
  assert.equal(v.palette.id,"desert");
  assert.equal(v.completed.length,0,"The original timber budget cannot silently underpay a masonry building");
  assert.equal(v.project.palette.id,"desert");assert(v.project.site,"The actual plot and revised request are pinned before waiting for more supplies");
  const source=structuredClone(v.project.palette.source);assert.equal(source.biomeId,"minecraft:desert");
  const credit={...v.donations};assert(credit.logs>0);
  await choose(r,p,0);r.finishJobs();await r.flush();
  assert.equal(parseState(r.saved).villages[0].pending.palette.wall,"minecraft:smooth_sandstone");
  for(let i=0;i<30 && ![...r.blocks.values()].some(b=>b.typeId==="minecraft:smooth_sandstone");i++)await r.advance();
  assert([...r.blocks.values()].some(b=>b.typeId==="minecraft:smooth_sandstone"));
  r.timers=[];r.jobs=[];r.deferred=[];r.biomeId="minecraft:taiga";
  await loadEntry(r);r.scan();await r.drain();
  v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);
  assert.equal(v.completed[0].palette.id,"desert");assert.deepEqual(v.completed[0].palette.source,source);
  assert([...r.blocks.values()].some(b=>b.typeId==="minecraft:smooth_sandstone"));
  assert([...r.blocks.values()].some(b=>b.typeId==="minecraft:acacia_door"));
  assert(![...r.blocks.values()].some(b=>b.typeId==="minecraft:spruce_log"));
  assert(v.donations.logs>0,"Unused timber credit carries forward");
});
test("Runtime: project plots crossing a biome boundary take the plot's own materials",async()=>{
  const r=await setup({funded:false}),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64],["minecraft:cobblestone",64],["minecraft:sand",64],["minecraft:white_wool",64]]);
  const getBlock=r.dimension.getBlock;
  r.dimension.getBlock=at=>{
    if(at.y===62 && Math.hypot(at.x,at.z)>15)return {...getBlock(at),typeId:"minecraft:blackstone"};
    return getBlock(at);
  };
  r.dimension.getBiome=at=>({id:Math.hypot(at.x,at.z)>15 ? "other:basalt_fields" : "minecraft:plains",getTags(){return [];}});
  await choose(r,p,0);await r.drain();
  let v=parseState(r.saved).villages[0];assert.equal(v.palette.id,"plains");
  if(!v.completed.length){await choose(r,p,0);await r.drain();v=parseState(r.saved).villages[0];}
  assert.equal(v.completed[0].palette.id,"volcanic");assert.equal(v.completed[0].palette.source.biomeId,"other:basalt_fields");
  assert([...r.blocks.values()].some(b=>b.typeId==="minecraft:blackstone"));
});
test("Runtime: a migrated walking project keeps its unthemed materials in a different biome",async()=>{
  const r=await setup(),p=r.player();await choose(r,p,1);r.finishJobs();await r.flush();
  const old=JSON.parse(r.saved);old.schema=3;
  for(const v of old.villages){delete v.palette;delete v.groundTypes;if(v.project)delete v.project.palette;if(v.pending)delete v.pending.palette;}
  // Replace the registry with a legacy aggregate save, as used by older packs.
  r.saved=JSON.stringify(old);r.timers=[];r.jobs=[];r.deferred=[];r.biomeId="minecraft:desert";
  await loadEntry(r);r.scan();await r.drain();
  const v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(v.completed[0].palette,null);
  assert([...r.blocks.values()].some(b=>b.typeId==="minecraft:oak_planks"));
  assert(![...r.blocks.values()].some(b=>b.typeId==="minecraft:smooth_sandstone"));
});

async function reinforceFromMenu(r,player,index=0,selection=5) {
  r.formResponses.push({canceled:false,selection},{canceled:false,selection:index},{canceled:false,selection:0});
  r.scriptEvent({id:"living_villages:status",sourceEntity:player});await r.flush();
}
test("Runtime: builder accepts repeated per-building reinforcements and preserves construction credit",async()=>{
  const r=await setup(),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  await choose(r,p,1);await r.drain();
  const before=parseState(r.saved).villages[0],cost=reinforcementInfo(before.completed[0]).needs,points=reinforcementInfo(before.completed[0]).points;
  for(let i=0;i<3;i++)await reinforceFromMenu(r,p);
  const v=parseState(r.saved).villages[0],b=v.completed[0];
  assert.equal(b.reinforcement.level,3);assert.equal(b.reinforcement.durability,points*3);
  assert.equal(p.inventory.getItem(0).amount,64-cost.logs*3);assert.equal(p.inventory.getItem(1).amount,64-cost["minecraft:cobblestone"]*3);
  assert.deepEqual(v.donations,before.donations);assert.equal(v.completed.length,1);
  assert(r.forms.some(f=>f.title===b.name && f.body.includes("+"+points)));
  const block=r.dimension.getBlock(b.origin),event={block,dimension:r.dimension,player:p};r.treeBefore(event);assert(!event.cancel,"Player mining remains normal");
  await loadEntry(r);
  assert.equal(parseState(r.saved).villages[0].completed[0].reinforcement.level,3);
});
test("Runtime: shared partial reinforcement deliveries persist, without overcharging the final donor",async()=>{
  const r=await setup(),a=r.player("first",[["minecraft:birch_log",2]]);
  await choose(r,a,1);await r.drain();
  const cost=reinforcementInfo(parseState(r.saved).villages[0].completed[0]).needs;
  await reinforceFromMenu(r,a);
  let b=parseState(r.saved).villages[0].completed[0];assert.equal(b.reinforcement.level,0);assert.deepEqual(b.reinforcement.donations,{logs:2});
  await loadEntry(r);
  const second=r.player("second",[["minecraft:cherry_log",64],["minecraft:sandstone",64],["minecraft:oak_log",64,"Keepsake"]]);
  await reinforceFromMenu(r,second);
  b=parseState(r.saved).villages[0].completed[0];assert.equal(b.reinforcement.level,1);assert.deepEqual(b.reinforcement.donations,{});
  assert.equal(second.inventory.getItem(0).amount,64-(cost.logs-2));assert.equal(second.inventory.getItem(1).amount,64-cost["minecraft:cobblestone"]);
  assert.equal(second.inventory.getItem(2).amount,64);
});
test("Runtime: a stale reinforcement confirmation never pays for an unintended extra level",async()=>{
  const r=await setup(),a=r.player("first",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]),b=r.player("second",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  await choose(r,a,1);await r.drain();
  let respond;
  r.formResponses.push({canceled:false,selection:5},{canceled:false,selection:0},new Promise(resolve=>{respond=resolve;}));
  r.scriptEvent({id:"living_villages:status",sourceEntity:a});await r.flush();assert(respond);
  await reinforceFromMenu(r,b);respond({canceled:false,selection:0});await r.flush();
  assert.equal(parseState(r.saved).villages[0].completed[0].reinforcement.level,1);
  assert.equal(a.inventory.getItem(0).amount,64);assert.equal(a.inventory.getItem(1).amount,64);
  assert(r.messages.some(m=>m.includes("Another player reinforced")));
});
test("Runtime: a failed reinforcement save restores resources and the prior layer",async()=>{
  const r=await setup(),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  await choose(r,p,1);await r.drain();await reinforceFromMenu(r,p);
  const previous=parseState(r.saved).villages[0].completed[0].reinforcement,amounts=[p.inventory.getItem(0).amount,p.inventory.getItem(1).amount];
  const set=world.setDynamicProperty;let fail=true;
  world.setDynamicProperty=(id,value)=>{if(fail && id.startsWith("living_villages:v_")){fail=false;throw new Error("Injected reinforcement save failure");}return set(id,value);};
  try {await reinforceFromMenu(r,p);} finally {world.setDynamicProperty=set;}
  assert.deepEqual(parseState(r.saved).villages[0].completed[0].reinforcement,previous);
  assert.deepEqual([p.inventory.getItem(0).amount,p.inventory.getItem(1).amount],amounts);
  await reinforceFromMenu(r,p);assert.equal(parseState(r.saved).villages[0].completed[0].reinforcement.level,2);
});
test("Runtime: unavailable builders and unfinished buildings cannot take reinforcement payments",async()=>{
  const r=await setup(),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  r.formResponses.push({canceled:false,selection:5});r.scriptEvent({id:"living_villages:status",sourceEntity:p});await r.flush();
  assert(r.messages.some(m=>m.includes("Complete a village building first")));
  await choose(r,p,1);await r.drain();r.entities[0].isValid=false;
  await reinforceFromMenu(r,p);assert.equal(p.inventory.getItem(0).amount,64);assert.equal(parseState(r.saved).villages[0].completed[0].reinforcement.level,0);
});
test("Runtime: explosion wear is saved and remains spent after reload",async()=>{
  const r=await setup(),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  await choose(r,p,1);await r.drain();await reinforceFromMenu(r,p);
  const b=parseState(r.saved).villages[0].completed[0],max=b.reinforcement.durability;
  const block=r.dimension.getBlock(b.origin),event={dimension:r.dimension,blocks:[block],getImpactedBlocks(){return this.blocks;},setImpactedBlocks(blocks){this.blocks=blocks;}};
  r.explosion(event);assert.equal(event.blocks.length,0);await r.flush();
  assert.equal(parseState(r.saved).villages[0].completed[0].reinforcement.durability,max-1);
  await loadEntry(r);await reinforceFromMenu(r,p);
  const now=parseState(r.saved).villages[0].completed[0].reinforcement;assert.equal(now.level,2);assert.equal(now.durability,max*2-1);
});

test("Runtime: reinforcements remain available when the village has reached its addition limit",async()=>{
  const r=await setup(),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  await choose(r,p,1);await r.drain();
  const state=parseState(r.saved),v=state.villages[0];
  for(const option of availableProjects(v).slice(0,MAX_BUILDINGS-1))v.completed.push({id:option.id,variant:option.variant,palette:v.palette,origin:{x:100+v.completed.length*25,y:63,z:0},reinforcement:newReinforcement()});
  v.project=null;r.saved=JSON.stringify(state);await loadEntry(r);
  assert.equal(nextProject(parseState(r.saved).villages[0]),undefined);
  await reinforceFromMenu(r,p,0,3);
  const completed=parseState(r.saved).villages[0].completed;
  assert.equal(completed.length,MAX_BUILDINGS);assert.equal(completed[0].reinforcement.level,1);
});
test("Runtime: a partial inventory failure during reinforcement rolls the whole delivery back",async()=>{
  const r=await setup(),p=r.player("parent",[["minecraft:oak_log",64],["minecraft:cobblestone",64]]);
  await choose(r,p,1);await r.drain();
  const set=p.inventory.setItem;let calls=0;
  p.inventory.setItem=(slot,item)=>{if(++calls===2)throw new Error("Injected inventory write failure");return set(slot,item);};
  try {await reinforceFromMenu(r,p);} finally {p.inventory.setItem=set;}
  assert.equal(p.inventory.getItem(0).amount,64);assert.equal(p.inventory.getItem(1).amount,64);
  assert.deepEqual(parseState(r.saved).villages[0].completed[0].reinforcement,newReinforcement());
});

test("Runtime: the new catalog pages through structure types and selects a decorated design",async()=>{
  const r=await setup({funded:false}),p=r.player();
  const options=availableProjects(parseState(r.saved).villages[0]),types=CATALOG_PROJECTS.filter(t=>options.some(p=>p.id===t.id));
  const index=types.findIndex(p=>p.id==="doctor"),page=Math.floor(index/12),designs=options.filter(p=>p.id==="doctor");
  r.formResponses.push({canceled:false,selection:3});for(let i=0;i<page;i++)r.formResponses.push({canceled:false,selection:12});
  r.formResponses.push({canceled:false,selection:index%12},{canceled:false,selection:designs.findIndex(p=>p.variant==="herb_clinic")});
  r.scriptEvent({id:"living_villages:status",sourceEntity:p});await r.flush();await r.flush();
  const v=parseState(r.saved).villages[0];assert.equal(v.project.id,"doctor");assert.equal(v.project.variant,"herb_clinic");assert.equal(v.project.decorVersion,3);
  assert(r.forms.filter(f=>f.title==="Building catalog").every(f=>f.buttons.length<=15));
});
test("Runtime: a fifty-plus-room mansion builds in stages, stocks rooms once and keeps reinforcement compatible",async()=>{
  const r=await setup({project:{id:"mansion",variant:"grand_estate",decorVersion:1,layoutSeed:0}}),p=r.player();
  await choose(r,p,1);await r.drain();
  let v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);
  const b=v.completed[0];assert.equal(b.decorVersion,1);assert.equal(b.stocked.length,56);
  assert.equal([...r.blocks.values()].filter(b=>b.typeId==="minecraft:chest").length,56);
  assert([...r.inventories.values()].every(inv=>inv.getItem(0)));
  const inventory=r.inventories.values().next().value;for(let i=0;i<inventory.size;i++)inventory.setItem(i,undefined);
  await loadEntry(r);r.scan();await r.drain();assert.equal(inventory.getItem(0),undefined);
  v=parseState(r.saved).villages[0];assert.equal(v.completed[0].stocked.length,56);
  assert(reinforcementInfo(v.completed[0]).points>1000);
});
test("Runtime: an interrupted excavated hillside home restores its journal and rebuilds once",async()=>{
  const r=await setup({project:{id:"house_hillside",variant:"cellar",decorVersion:1,layoutSeed:0}}),p=r.player();
  // The first candidate's front is open, with a naturally solid slope behind.
  for(let x=15;x<=33;x++)for(let z=-4;z<=9;z++)for(let y=64;y<=70;y++)r.blocks.set(`${x},${y},${z}`,permutation((x+y+z)%2 ? "minecraft:stone" : "minecraft:andesite"));
  await choose(r,p,1);
  for(let i=0;i<40 && parseState(r.saved).villages[0].pending?.phase!=="building";i++)await r.advance();
  let v=parseState(r.saved).villages[0];assert.equal(v.pending?.phase,"building");assert.equal(v.pending.origin.y,59);
  assert([...r.props.keys()].some(k=>k.startsWith("living_villages:terrain_")),"Excavated terrain can use a sharded journal");
  r.timers=[];r.jobs=[];r.deferred=[];await loadEntry(r);r.scan();await r.drain();
  v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(v.completed[0].variant,"cellar");assert.equal(v.completed[0].origin.y,59);
  assert(v.completed[0].stocked.length>0);assert.equal(v.pending,null);
  assert([...r.props].every(([k,value])=>!k.startsWith("living_villages:terrain_") || value===undefined));
});
test("Runtime: a modular castle retains its seed, treasury and room supplies through saving",async()=>{
  const r=await setup({project:{id:"castle",variant:"citadel",layoutSeed:917,decorVersion:1}}),p=r.player();
  await choose(r,p,1);await r.drain();
  const v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(v.completed[0].layoutSeed,917);assert(v.completed[0].stocked.length>6);
  await loadEntry(r);r.scan();await r.drain();assert.equal(parseState(r.saved).villages[0].completed[0].layoutSeed,917);
});

for(const afterCapture of [false,true])test(`Runtime: a player edit ${afterCapture ? "after" : "before"} terrain capture is preserved when excavation cancels`,async()=>{
  const r=await setup({project:{id:"house_hillside",variant:"cellar",decorVersion:1,layoutSeed:0}}),p=r.player();
  await choose(r,p,1);
  // Stop after capture resolves, with the yielded terrain-encoding job pending.
  for(let i=0;i<40 && !(r.entities[0].mode==="work" && r.jobs.length);i++)await r.advance();
  if(afterCapture){r.finishJobs();await r.flush();}
  const before=parseState(r.saved).villages[0];assert.equal(before.pending.phase,"walking");
  const at={x:before.pending.origin.x+10,y:before.pending.origin.y+1,z:before.pending.origin.z+10};
  r.dimension.getBlock(at).setType("minecraft:diamond_block");await r.drain();
  const after=parseState(r.saved).villages[0];assert.equal(after.completed.length,0);assert.equal(after.pending,null);
  assert.equal(r.dimension.getBlock(at).typeId,"minecraft:diamond_block");assert.deepEqual(after.donations,before.donations);
});

for(const [id,variant] of [["bakery","hearth_bakery"],["granary","raised_granary"],["windmill","post_mill"],["sawmill","timber_yard"],["greenhouse","glasshouse"],["bathhouse","village_baths"],["town_hall","council_hall"],["post_office","postal_cottage"],["stable","pony_barn"],["observatory","sky_dome"]])test(`Runtime: ${id} builds, stocks rooms and saves its source and identity`,async()=>{
  const r=await setup({project:{id,variant,decorVersion:1,layoutSeed:0}}),p=r.player();
  await choose(r,p,1);await r.drain();const v=parseState(r.saved).villages[0],b=v.completed[0];
  assert(b,id+" completed");assert.equal(b.id,id);assert.equal(b.variant,variant);assert(b.name);assert(b.plaque);assert(b.stocked.length);
  assert.equal(b.palette.source.biomeId,"minecraft:plains");assert.equal(b.palette.local.version,1);assert.equal(v.pending,null);
  assert.equal(b.reinforcement.level,0);await loadEntry(r);assert.deepEqual(parseState(r.saved).villages[0].completed[0],b);
});
for(const [id,variant] of [["bunker","buried_shelter"],["survival_vault","seed_vault"],["moated_fortress","water_ring_hall"]])test(`Runtime: protected ${id} builds, stocks once and retains controls after reload`,async()=>{
 const r=await setup({project:{id,variant,decorVersion:2,layoutSeed:917}}),player=r.player();await choose(r,player,1);await r.drain();let v=parseState(r.saved).villages[0];
 if(!v.completed.length && v.project?.site){await fundRequotedProject(r);await choose(r,player,1);await r.drain();v=parseState(r.saved).villages[0];}
 const b=v.completed[0];assert(b,id+" completed");assert.equal(v.pending,null);
 const {blueprint}=await import("../packs/living_villages_bp/scripts/blueprints.js"),plan=blueprint(id,variant,b.palette,b.layoutSeed,2);
 assert.equal(b.stocked.length,plan.containers.length);assert.equal(plan.exits.length,2);
 for(const d of plan.doorControls)for(const c of d.controls)assert.equal(r.dimension.getBlock({x:b.origin.x+c.x,y:b.origin.y+c.y,z:b.origin.z+c.z}).typeId,"minecraft:"+c.type);
 const snapshot=JSON.stringify(b),writes=r.containerWrites;await loadEntry(r);r.scan();await r.drain();assert.equal(JSON.stringify(parseState(r.saved).villages[0].completed[0]),snapshot);assert.equal(r.containerWrites,writes);
});
test("Runtime: unsupported unknown-biome materials keep all donations and never edit the plot",async()=>{
  const r=await setup(),p=r.player();r.biomeId="future:opaque";const before=structuredClone(parseState(r.saved).villages[0].donations);
  await choose(r,p,1);await r.drain();const v=parseState(r.saved).villages[0];
  assert.equal(v.completed.length,0);assert.equal(v.pending,null);assert.deepEqual(v.donations,before);assert.equal(r.edits,0);
  assert(r.messages.some(m=>m.includes("verify local materials")));
});

for(const [id,variant] of [["windmill","tower_mill"],["castle","spiral_citadel"]])test(`Runtime: interrupted spiral ${id} retains its source and stairs after biome changes`,async()=>{
  const layoutSeed=id==="castle" ? 917 : 0;
  const r=await setup({project:{id,variant,layoutSeed,decorVersion:1}}),p=r.player();
  await choose(r,p,1);r.finishJobs();await r.flush();
  const before=parseState(r.saved).villages[0].pending;assert(before);assert(before.palette.source);
  r.timers=[];r.jobs=[];r.deferred=[];r.biomeId="minecraft:desert";
  await loadEntry(r);r.scan();await r.drain();
  const v=parseState(r.saved).villages[0],b=v.completed[0];assert(b);assert.equal(b.variant,variant);assert.equal(b.layoutSeed,layoutSeed);assert.deepEqual(b.palette,before.palette);assert.equal(v.pending,null);assert(b.stocked.length);
});
test("Runtime: survival machine controls detect a frame, link chests, orient a pump and resume after reload",async()=>{
  const r=await setup({funded:false}),p=r.player(),at={x:0,y:64,z:0};
  const put=(pos,type,states={})=>r.dimension.getBlock(pos).setPermutation(permutation(type,states));
  for(const pos of framePositions({minX:0,maxX:3,minZ:0,maxZ:3,y:64}))put(pos,MACHINE.frame);put(at,MACHINE.quarry);
  const place={block:r.dimension.getBlock(at),player:p,isFirstEvent:true,itemStack:new ItemStack(MACHINE.frame,1)};r.blockInteract(place);assert(!place.cancel,"Sneak with an item keeps native placement against a controller");
  const fuel={x:-1,y:64,z:0},output={x:0,y:64,z:-1},pump={x:1,y:64,z:-1},destination={x:3,y:64,z:-1};
  for(const pos of [fuel,output,destination])put(pos,"minecraft:chest");put(pump,MACHINE.pump,{"living_villages:direction":"north"});put({x:2,y:64,z:-1},MACHINE.pipe);
  const inv=pos=>r.dimension.getBlock(pos).getComponent("minecraft:inventory").container;
  inv(fuel).setItem(0,new ItemStack("minecraft:charcoal",2));r.loot=()=>[new ItemStack("minecraft:dirt",1)];
  const click=async(pos,responses=[])=>{r.formResponses.push(...responses);const e={block:r.dimension.getBlock(pos),player:p,isFirstEvent:true};r.blockInteract(e);assert(e.cancel);await r.flush();return e;};
  await click(at,[{canceled:false,selection:1},{canceled:true}]);
  await click(at,[{canceled:false,selection:2}]);await click(fuel);
  await click(at,[{canceled:false,selection:3}]);await click(output);
  await click(at,[{canceled:false,selection:0},{canceled:true}]);
  await click(pump,[{canceled:false,selection:4},{canceled:false,selection:0},{canceled:true}]);
  const tick=()=>{for(const poll of r.extraIntervals)poll();};tick();assert.equal(inv(destination).getItem(0).typeId,"minecraft:dirt");assert.equal(inv(fuel).getItem(0).amount,1);
  const saved=[...r.props].filter(([id])=>id.startsWith("living_villages:machine_"));assert.equal(saved.length,2);assert(saved.some(([,raw])=>JSON.parse(raw).direction==="east"));
  await loadEntry(r);tick();assert.equal(inv(destination).getItem(0).amount,2);assert.equal(inv(fuel).getItem(0).amount,1);
});
test("Runtime: spare housing gains named residents gradually and keeps unloaded resident reservations after reload",async()=>{
  const r=await setup({project:{id:"cottage",variant:"longhouse"}}),p=r.player();await choose(r,p,1);await r.drain();
  let v=parseState(r.saved).villages[0];assert.equal(v.residents.length,2);r.scan();await r.drain();
  v=parseState(r.saved).villages[0];assert.equal(v.residents.length,3);const citizen=v.residents.find(x=>x.kind==="custom");assert(citizen.name);assert.equal(r.entities.find(e=>e.id===citizen.id).typeId,"living_villages:resident");
  r.entities.find(e=>e.id===citizen.id).isValid=false;await loadEntry(r);r.scan();await r.drain();assert.equal(parseState(r.saved).villages[0].residents.length,3);
  r.absoluteTime=world.getAbsoluteTime()+400;r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.residents.length,4);assert(v.residents.some(x=>x.id===citizen.id));assert.equal(new Set(v.residents.map(x=>x.home.building+":"+x.home.bed)).size,4);
});
test("Runtime: a bakery recruits a specialist with useful trades after housing is built",async()=>{
  const r=await setup({project:{id:"bakery",variant:"hearth_bakery",decorVersion:1}}),p=r.player();await choose(r,p,1);await r.drain();
  let state=parseState(r.saved),v=state.villages[0];assert.equal(v.residents.length,0);
  const home={id:"cottage",variant:"legacy",origin:{x:-30,y:63,z:0},reinforcement:newReinforcement()};v.completed.push(home);
  const {blueprint}=await import("../packs/living_villages_bp/scripts/blueprints.js");
  for(const c of blueprint(home.id,home.variant).blocks)r.blocks.set(`${home.origin.x+c.x},${home.origin.y+c.y},${home.origin.z+c.z}`,permutation(c.type,c.states));
  r.saved=JSON.stringify(state);await loadEntry(r);r.scan();await r.drain();v=parseState(r.saved).villages[0];
  const baker=v.residents.find(x=>x.role==="baker");assert(baker);assert.equal(baker.home.building,"cottage:legacy");assert.equal(baker.work.building,"bakery:hearth_bakery");
  const e=r.entities.find(e=>e.id===baker.id);assert.equal(e.typeId,"living_villages:resident");assert(e.events.includes("living_villages:job_baker"));
  p.isSneaking=true;const event={player:p,target:e};r.interact(event);assert(event.cancel);await r.flush();
});
test("Runtime: population settings persist without removing residents and actual deaths permit later replacement",async()=>{
  const r=await setup({project:{id:"cottage",variant:"longhouse"}}),p=r.player();await choose(r,p,1);await r.drain();
  r.formResponses.push({canceled:false,selection:6},{canceled:false,selection:2});r.scriptEvent({id:"living_villages:status",sourceEntity:p});await r.flush();
  assert.equal(parseState(r.saved).villages[0].populationLimit,48);r.scan();await r.drain();let v=parseState(r.saved).villages[0];const citizen=v.residents.find(x=>x.kind==="custom");
  const e=r.entities.find(e=>e.id===citizen.id);e.isValid=false;r.entityDie({deadEntity:e});assert(!parseState(r.saved).villages[0].residents.some(x=>x.id===citizen.id));
  r.absoluteTime=world.getAbsoluteTime()+400;r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.residents.length,3);assert(!v.residents.some(x=>x.id===citizen.id));assert.equal(v.populationLimit,48);
});

test("Runtime: an autonomous production pulse dispatches the builder without consuming any player items",async()=>{
 const r=await setup({funded:false}),p=r.player();let s=parseState(r.saved),v=s.villages[0];
 v.donations={...nextProject(v).needs};v.donations.logs--;v.autonomy={enabled:true,key:"cottage:legacy",elapsed:23900,pulse:1100,blockedTicks:0};r.saved=JSON.stringify(s);await loadEntry(r);
 const items=JSON.stringify(p.inventory.slots);r.scan();await r.drain();r.absoluteTime=world.getAbsoluteTime()+100;r.scan();await r.drain();
 v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(v.pending,null);assert.equal(JSON.stringify(p.inventory.slots),items);
});
test("Runtime: patrols do not become towns; anchored outposts discover persistent hostile settlements",async()=>{
 const r=resetRuntime(),p=r.player();p.location={x:300,y:64,z:0};
 for(let i=0;i<3;i++)r.dimension.spawnEntity("minecraft:pillager",{x:300+i,y:64,z:0});await loadEntry(r);r.scan();await r.drain();assert.equal(parseState(r.saved).villages.length,0);
 for(let x=293;x<=309;x++)for(let z=-8;z<=8;z++)for(const y of [73,77,81])r.blocks.set(`${x},${y},${z}`,permutation("minecraft:dark_oak_planks"));
 r.scan();await r.drain();let v=parseState(r.saved).villages[0];assert(v);assert.equal(v.faction,"pillager");assert.equal(v.founders.length,3);
 for(let i=0;i<4;i++){r.scan();await r.drain();}v=parseState(r.saved).villages[0];assert(v.builderId);assert.equal(r.entities.find(e=>e.id===v.builderId).typeId,"living_villages:pillager_builder");
 await loadEntry(r);r.scan();await r.drain();assert.equal(parseState(r.saved).villages.length,1);
 r.scriptEvent({id:"living_villages:status",sourceEntity:p});await r.flush();assert(r.forms.at(-1).title.includes("pillager settlement"));assert.deepEqual(r.forms.at(-1).buttons,["Close"]);
});
test("Runtime: pillagers construct housing, keep hostile residents on reload, and stop rebuilding after defeat",async()=>{
 const r=await setup(),p=r.player();let s=parseState(r.saved),v=s.villages[0];v.faction="pillager";v.founders=[];v.builderId=null;r.entities[0].isValid=false;r.saved=JSON.stringify(s);await loadEntry(r);
 r.scan();await r.drain();assert.equal(parseState(r.saved).villages[0].project.palette.theme,"pillager_v1");await fundRequotedProject(r);r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(v.residents.length,2);const foreman=v.builderId;
 for(const person of v.residents){assert.equal(person.kind,"custom");assert.equal(r.entities.find(e=>e.id===person.id).typeId,"living_villages:pillager_resident");}
 assert(!r.entities.some(e=>e.isValid && e.typeId==="minecraft:villager_v2"));await loadEntry(r);r.scan();await r.drain();assert.equal(parseState(r.saved).villages[0].residents.length,2);
 for(const id of [...v.residents.map(r=>r.id),foreman]){const e=r.entities.find(e=>e.id===id);e.isValid=false;r.entityDie({deadEntity:e});}
 v=parseState(r.saved).villages[0];assert(v.defeated);const count=r.entities.length;r.absoluteTime=world.getAbsoluteTime()+24000;r.scan();await r.drain();assert.equal(r.entities.length,count);assert.equal(parseState(r.saved).villages[0].completed.length,1);
});
for(const faction of ["friendly","pillager"])test(`Runtime: an unlocked ${faction} mega monument builds, stocks, and reloads through the existing journal pipeline`,async()=>{
 const r=await setup({funded:false}),p=r.player();const s=parseState(r.saved),v=s.villages[0];
 const {assignHomes}=await import("../packs/living_villages_bp/scripts/housing.js");
 const houses=CATALOG_PROJECTS.filter(p=>!p.id.startsWith("mega_")).flatMap(p=>p.variants.map(variant=>projectFor(p.id,variant))).sort((a,b)=>b.beds-a.beds).slice(0,14);
 v.completed=houses.map((p,i)=>({id:p.id,variant:p.variant,origin:{x:1000+i*70,y:63,z:0},reinforcement:newReinforcement()}));
 v.residents=assignHomes(v.completed,Array.from({length:40},(_,i)=>({id:"old-resident-"+i,role:"resident",home:null,work:null})));
 if(faction==="pillager"){v.faction="pillager";v.builderId=null;r.entities[0].isValid=false;}
 v.project={id:"mega_eiffel",variant:"mega_eiffel_heritage",decorVersion:1};v.donations={...nextProject(v).needs};r.saved=JSON.stringify(s);await loadEntry(r);
 r.scan();await r.drain();if(faction==="pillager"){await fundRequotedProject(r);r.scan();await r.drain();}let saved=parseState(r.saved).villages[0],b=saved.completed.find(b=>b.id==="mega_eiffel");assert(b);assert.equal(b.stocked.length,2);assert(b.palette.source);assert.equal(saved.pending,null);
 await loadEntry(r);r.scan();await r.drain();saved=parseState(r.saved).villages[0];assert.equal(saved.completed.filter(b=>b.id==="mega_eiffel").length,1);assert.deepEqual(saved.completed.find(b=>b.id==="mega_eiffel"),b);
});

async function awayVillage({faction="friendly",ticks=72000}={}) {
 const r=await setup({funded:false,project:{id:"cottage",variant:"legacy",decorVersion:1}}),p=r.player("explorer",[["minecraft:diamond",7]]);
 if(faction==="pillager"){const s=parseState(r.saved),v=s.villages[0];v.faction="pillager";v.founders=[];v.builderId=null;r.entities[0].isValid=false;r.saved=JSON.stringify(s);await loadEntry(r);}
 r.scan();await r.drain();const time=world.getAbsoluteTime();p.location={x:1000,y:64,z:1000};r.absoluteTime=time+ticks;
 r.scan();await r.drain();return {r,p,time};
}
for(const faction of ["friendly","pillager"])test(`Runtime: ${faction} villages complete multiple away-time projects on return without walking or duplicate stock`,async()=>{
 const {r,p}=await awayVillage({faction}),before=parseState(r.saved).villages[0];assert.equal(before.completed.length,0);assert.equal(before.autonomy.awayTicks,72000);
 p.location={x:0,y:64,z:0};r.canNavigate=false;r.scan();await r.drain();if(faction==="pillager"){r.scan();await r.drain();}let v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert(!r.entities.some(e=>e.events.includes("living_villages:travel")));assert.equal(p.inventory.getItem(0).amount,7);
 r.scan();await r.drain();v=parseState(r.saved).villages[0];assert(v.completed.length>=2);assert(v.autonomy.awayTicks<before.autonomy.awayTicks);assert.equal(new Set(v.completed.map(b=>b.id+":"+b.variant)).size,v.completed.length);
 if(faction==="pillager")for(const person of v.residents)assert.equal(r.entities.find(e=>e.id===person.id).typeId,"living_villages:pillager_resident");
 const b=v.completed[0],at={x:b.origin.x,y:b.origin.y+1,z:b.origin.z},saved=JSON.stringify(b.stocked);assert(b.stocked.length);const count=v.completed.length;
 await loadEntry(r);r.scan();await r.drain();v=parseState(r.saved).villages[0];assert(v.completed.length>=count);assert.equal(JSON.stringify(v.completed[0].stocked),saved);assert.equal(new Set(v.residents.map(r=>r.id)).size,v.residents.length);
});
test("Runtime: away simulation never reads unloaded terrain or requires its saved builder to be loaded",async()=>{
 const r=await setup({funded:false}),p=r.player();r.scan();await r.drain();const time=world.getAbsoluteTime();p.location={x:1000,y:64,z:0};const get=r.dimension.getBlock;
 r.dimension.getBlock=()=>{throw new Error("Unloaded world access must not happen");};r.absoluteTime=time+36000;r.scan();await r.drain();let v=parseState(r.saved).villages[0];assert.equal(v.autonomy.awayTicks,36000);assert.equal(v.completed.length,0);
 r.dimension.getBlock=get;r.entities.find(e=>e.id===v.builderId).isValid=false;p.location={x:0,y:64,z:0};r.canNavigate=false;r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert(!r.entities.some(e=>e.isValid && e.typeId==="living_villages:builder"));
});
test("Runtime: a running-world gap survives reload while closed-world time and a paused village grant no new production",async()=>{
 const r=await setup({funded:false}),p=r.player();r.scan();await r.drain();const time=world.getAbsoluteTime();await loadEntry(r);r.scan();await r.drain();let v=parseState(r.saved).villages[0];assert.deepEqual(v.donations,{});assert.equal(v.completed.length,0);
 p.location={x:1000,y:64,z:0};r.absoluteTime=time+36000;await loadEntry(r);r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.autonomy.awayTicks,36000);
 const s=parseState(r.saved);s.villages[0].autonomy.enabled=false;r.saved=JSON.stringify(s);await loadEntry(r);r.absoluteTime+=72000;r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.autonomy.awayTicks,36000);p.location={x:0,y:64,z:0};r.scan();await r.drain();assert.equal(parseState(r.saved).villages[0].completed.length,0);
});
test("Runtime: return-time surveys preserve player structures placed while the village was away",async()=>{
 const {r,p}=await awayVillage();const at={x:22,y:65,z:-2};r.blocks.set(`${at.x},${at.y},${at.z}`,permutation("minecraft:diamond_block"));p.location={x:0,y:64,z:0};r.canNavigate=false;r.scan();await r.drain();
 const v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(r.dimension.getBlock(at).typeId,"minecraft:diamond_block");assert(!(v.completed[0].origin.x===20 && v.completed[0].origin.z===-4));
});
test("Runtime: catch-up placement builds fixture supports first and gives each room one stock claim",async()=>{
 const {r,p}=await awayVillage(),get=r.dimension.getBlock;let lanterns=0;
 r.dimension.getBlock=at=>{const b=get(at);if(!b)return b;const put=b.setPermutation.bind(b);b.setPermutation=value=>{if(value.typeId==="minecraft:lantern"){lanterns++;const support=get({...at,y:at.y+(value.states.hanging ? 1 : -1)});assert(support && !support.isAir,"Lantern support already exists");}put(value);};return b;};
 p.location={x:0,y:64,z:0};r.canNavigate=false;r.scan();await r.drain();const v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert(lanterns>0);assert.equal(v.completed[0].stocked.length,2);
});
test("Runtime: catch-up retains its durable journal when chunks unload mid-placement and resumes without a reload",async()=>{
 const {r,p}=await awayVillage(),get=r.dimension.getBlock;let writes=0;
 r.dimension.getBlock=at=>{const b=get(at);if(!b)return b;const put=b.setPermutation.bind(b);b.setPermutation=value=>{put(value);const pending=parseState(r.saved).villages[0].pending;if(pending?.phase==="initial" && value.typeId!=="minecraft:air" && ++writes===10){r.unloaded=new Set();for(let x=0;x<9;x++)for(let z=0;z<9;z++)for(let y=0;y<8;y++)r.unloaded.add(`${pending.origin.x+x},${pending.origin.y+y},${pending.origin.z+z}`);}};return b;};
 p.location={x:0,y:64,z:0};r.canNavigate=false;r.scan();await r.drain();let v=parseState(r.saved).villages[0];assert.equal(v.completed.length,0);assert.equal(v.pending?.phase,"initial");assert(v.pending.terrain);const paid={...v.donations};
 r.dimension.getBlock=get;r.unloaded.clear();r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(v.pending,null);assert.equal(v.residents.length,2);assert(Object.values(paid).some(n=>n>0));assert.equal(r.entities.filter(e=>e.isValid && e.typeId==="minecraft:villager_v2").length,2);
});
test("Runtime: an unloaded returning plot waits and retries when chunks load without losing away-time supplies",async()=>{
 const {r,p}=await awayVillage(),get=r.dimension.getBlock;r.dimension.getBlock=()=>undefined;p.location={x:0,y:64,z:0};r.scan();await r.drain();let v=parseState(r.saved).villages[0];assert.equal(v.completed.length,0);assert(!v.blocked);assert(ready(v));
 const supplies={...v.donations};r.dimension.getBlock=get;r.canNavigate=false;r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert(v.completed[0].stocked.length);assert(Object.values(supplies).some(n=>n>0));
});

test("Runtime: pausing and resuming autonomy preserves the away ledger without granting paused time",async()=>{
 const {r,p}=await awayVillage();p.location={x:0,y:64,z:0};await choose(r,p,7);let v=parseState(r.saved).villages[0];assert.equal(v.autonomy.enabled,false);assert.equal(v.autonomy.awayTicks,72000);
 r.absoluteTime+=72000;r.scan();await r.drain();assert.equal(parseState(r.saved).villages[0].completed.length,0);await choose(r,p,7);v=parseState(r.saved).villages[0];assert(v.autonomy.enabled);assert.equal(v.autonomy.awayTicks,72000);r.canNavigate=false;r.scan();await r.drain();assert.equal(parseState(r.saved).villages[0].completed.length,1);
});
test("Runtime: a catch-up completion save failure restores supplies, away budget and arrivals",async()=>{
 const {r,p}=await awayVillage(),put=world.setDynamicProperty;let failed=false;p.location={x:0,y:64,z:0};r.canNavigate=false;
 world.setDynamicProperty=(id,value)=>{if(!failed && id.startsWith("living_villages:v_") && JSON.parse(value).completed?.length===1){failed=true;throw new Error("Injected catch-up completion save failure");}put(id,value);};
 try{r.scan();await r.drain();}finally{world.setDynamicProperty=put;}
 const v=parseState(r.saved).villages[0];assert(failed);assert.equal(v.completed.length,0);assert.equal(v.pending,null);assert(ready(v));assert(v.autonomy.awayTicks>0);assert(v.autonomy.returnWork>=1200);assert.equal(v.residents.length,0);assert.equal(r.entities.filter(e=>e.isValid && e.typeId==="minecraft:villager_v2").length,0);
});
test("Runtime: unloading during rollback after a completion save failure retains a recoverable catch-up journal",async()=>{
 const {r,p}=await awayVillage(),put=world.setDynamicProperty;let failed=false;p.location={x:0,y:64,z:0};r.canNavigate=false;
 world.setDynamicProperty=(id,value)=>{if(!failed && id.startsWith("living_villages:v_") && JSON.parse(value).completed?.length===1){failed=true;r.unloaded=new Set();const pending=parseState(r.saved).villages[0].pending;for(let x=0;x<9;x++)for(let z=0;z<9;z++)for(let y=0;y<8;y++)r.unloaded.add(`${pending.origin.x+x},${pending.origin.y+y},${pending.origin.z+z}`);throw new Error("Injected save failure with unloading");}put(id,value);};
 try{r.scan();await r.drain();}finally{world.setDynamicProperty=put;}
 let v=parseState(r.saved).villages[0];assert(failed);assert.equal(v.completed.length,0);assert(v.pending?.terrain);r.unloaded.clear();r.scan();await r.drain();v=parseState(r.saved).villages[0];assert.equal(v.completed.length,1);assert.equal(v.pending,null);assert.equal(v.residents.length,2);
});

test("Runtime: returning to two towns together queues construction without discarding the second town's away interval",async()=>{
 const r=await setup({funded:false}),p=r.player();const s=parseState(r.saved),first=s.villages[0],second=createVillage({x:3000,y:64,z:0});second.initialized=true;second.initialTarget=0;second.project={id:"cottage",variant:"legacy",decorVersion:1};
 for(const v of [first,second])v.autonomy={enabled:true,key:"cottage:legacy",elapsed:0,pulse:0,blockedTicks:0,lastTick:0};s.villages.push(second);r.saved=JSON.stringify(s);const q=r.player("second explorer");q.location={x:3000,y:64,z:0};r.absoluteTime=72000;r.canNavigate=false;await loadEntry(r);r.scan();await r.drain();
 let towns=parseState(r.saved);assert.equal(towns.villages[0].completed.length,1);assert.equal(towns.villages[1].completed.length,0);assert.equal(towns.villages[1].autonomy.awayTicks,72000);
 towns.villages[0].autonomy.enabled=false;r.saved=JSON.stringify(towns);await loadEntry(r);r.scan();await r.drain();towns=parseState(r.saved);assert.equal(towns.villages[1].completed.length,1);assert(towns.villages[1].autonomy.awayTicks<72000);
});

test("Runtime: new hostile construction pins faction colors, places illager standards and keeps themed loot claimed on reload",async()=>{
 const r=await setup({project:{id:"cottage",variant:"gable",decorVersion:1}}),p=r.player();const s=parseState(r.saved),v=s.villages[0];v.faction="pillager";v.founders=[];v.builderId=null;r.entities[0].isValid=false;r.saved=JSON.stringify(s);await loadEntry(r);r.scan();await r.drain();
 let saved=parseState(r.saved).villages[0];assert.equal(saved.project.palette.theme,"pillager_v1");assert.equal(saved.completed.length,0,"Updated local masonry costs are quoted before edits");assert.equal(r.edits,0);await fundRequotedProject(r);r.scan();await r.drain();saved=parseState(r.saved).villages[0];const b=saved.completed[0];assert(b);assert.equal(b.palette.theme,"pillager_v1");assert.equal(b.palette.accent,"gray");assert.equal(b.palette.trim,"black");assert.equal(b.palette.roof,b.palette.stone);assert.equal(b.palette.source.biomeId,"minecraft:plains");
 const {designMetadata}=await import("../packs/living_villages_bp/scripts/design-metadata.js");const m=designMetadata(b.id,b.variant,b.palette,b.layoutSeed,b.decorVersion);assert(m.standards.length);
 for(const flag of m.standards)assert.equal(r.dimension.getBlock({x:b.origin.x+flag.x,y:b.origin.y+flag.y,z:b.origin.z+flag.z}).typeId,"living_villages:pillager_standard");
 const inv=r.dimension.getBlock({x:b.origin.x+m.containers[0].x,y:b.origin.y+m.containers[0].y,z:b.origin.z+m.containers[0].z}).getComponent("minecraft:inventory").container;assert(Array.from({length:inv.size},(_,i)=>inv.getItem(i)).some(i=>i?.typeId==="minecraft:gray_wool"));
 for(let i=0;i<inv.size;i++)inv.setItem(i,undefined);const body=JSON.stringify(b);await loadEntry(r);r.scan();await r.drain();assert.equal(JSON.stringify(parseState(r.saved).villages[0].completed[0]),body);assert.equal(inv.getItem(0),undefined);
});
test("Runtime: an older hostile prepared plot keeps its neutral appearance and does not receive new standards",async()=>{
 const r=await setup({project:{id:"cottage",variant:"gable",decorVersion:1}}),p=r.player();const s=parseState(r.saved),v=s.villages[0];v.faction="pillager";v.founders=[];v.builderId=null;r.entities[0].isValid=false;v.project.site={x:24,y:63,z:0};r.saved=JSON.stringify(s);await loadEntry(r);r.scan();await r.drain();const b=parseState(r.saved).villages[0].completed[0];assert(b);assert.equal(b.palette?.theme,undefined);assert.equal([...r.blocks.values()].filter(b=>b.typeId==="living_villages:pillager_standard").length,0);
});

// Native follow_mob movement is simulated here; retail walking is a device check.
function walkMockCaravans(r,steps=140){for(let step=0;step<steps;step++){
 const guide=r.entities.find(e=>e.isValid && e.typeId==="living_villages:caravan_guide");
 if(guide)for(const e of r.entities.filter(e=>e.isValid && ["living_villages:caravan_crew","living_villages:caravan_llama"].includes(e.typeId)))e.location={...guide.location};
 for(const poll of r.extraIntervals)poll();
}}
test("Runtime: full-town roads connect, wait for physical caravans and preserve delivery receipts on reload",async()=>{
 const r=resetRuntime(),a=createVillage({x:0,y:64,z:0}),b=createVillage({x:160,y:64,z:0});for(const v of [a,b]){v.initialized=true;v.initialTarget=0;}
 a.completed=CATALOG_PROJECTS.flatMap(p=>p.variants.map(variant=>({id:p.id,variant}))).slice(0,MAX_BUILDINGS).map((p,i)=>({...p,origin:{x:5000+i*200,y:63,z:5000}}));r.saved=JSON.stringify({schema:SCHEMA,villages:[a,b]});r.absoluteTime=0;await loadEntry(r);
 for(let i=0;i<=170;i++){r.absoluteTime=i*100;r.scan();await r.drain();}
 const roadKey=world.getDynamicPropertyIds().find(k=>k.startsWith("living_villages:road_")),road=JSON.parse(world.getDynamicProperty(roadKey));assert(road.ready);assert.equal(road.palette.source.biomeId,"minecraft:plains");assert.equal(road.palette.source.at.x,road.start.x);
 let target=parseState(r.saved).villages[1];assert.equal(target.autonomy.supportReceived?.[a.id],undefined);assert.deepEqual(target.donations,{},"Unloaded crews cannot deliver instant cargo");assert.equal(target.completed.length,0);
 walkMockCaravans(r);target=parseState(r.saved).villages[1];assert(target.caravanReceived);assert(Object.values(target.donations).some(n=>n>0));
 const supplies=JSON.stringify(target.donations),receipts=JSON.stringify(target.caravanReceived);await loadEntry(r);r.scan();await r.drain();walkMockCaravans(r,3);r.scan();await r.drain();assert.equal(JSON.stringify(parseState(r.saved).villages[1].donations),supplies);assert.equal(JSON.stringify(parseState(r.saved).villages[1].caravanReceived),receipts);
 const p=r.player();await choose(r,p,6);assert(r.forms.at(-1).title.endsWith("roads and supplies"));assert(r.forms.at(-1).body.includes(b.name));
 const center={x:road.start.x+10,y:road.start.y-1,z:road.start.z},block=r.dimension.getBlock(center);r.treeBefore({block,player:p});block.setType("minecraft:chest");await r.flush();assert.equal(JSON.parse(world.getDynamicProperty(roadKey)).ready,false);r.scan();await r.drain();assert.equal(block.typeId,"minecraft:chest");assert.equal(JSON.parse(world.getDynamicProperty(roadKey)).ready,false);
});

test("Runtime: a seeded interior and multiple exits build with the walking marker, stock once and keep their seed on reload",async()=>{
 const r=await setup({project:{id:"apartment",variant:"walkup",decorVersion:2,layoutSeed:917}}),p=r.player();await choose(r,p,1);await r.drain();let v=parseState(r.saved).villages[0];if(!v.completed.length && v.project?.site){await fundRequotedProject(r);await choose(r,p,1);await r.drain();v=parseState(r.saved).villages[0];}
 const b=v.completed[0];assert(b);assert.equal(b.layoutSeed,917);assert.equal(b.decorVersion,2);const {blueprint}=await import("../packs/living_villages_bp/scripts/blueprints.js"),plan=blueprint(b.id,b.variant,b.palette,b.layoutSeed,b.decorVersion);assert(plan.exits.length>=2);assert(plan.roomDesigns.length>0);assert.equal(b.stocked.length,plan.containers.length);
 for(const bed of plan.beds)assert.equal(r.dimension.getBlock({x:b.origin.x+bed.x,y:b.origin.y+bed.y,z:b.origin.z+bed.z}).typeId,"minecraft:bed");
 const snapshot=JSON.stringify(b);await loadEntry(r);r.scan();await r.drain();assert.equal(JSON.stringify(parseState(r.saved).villages[0].completed[0]),snapshot);
 r.blockInteract({block:r.dimension.getBlock(b.plaque),player:p,isFirstEvent:true});await r.flush();assert(r.forms.at(-1).body.includes("functional rooms"));assert(r.forms.at(-1).body.includes("bed spaces"));
});
for(const phase of ["walking","building"])test(`Runtime: version-2 ${phase} recovery preserves the room seed, exits, beds and stock claims`,async()=>{
 const r=await setup({project:{id:"apartment",variant:"walkup",decorVersion:2,layoutSeed:917}}),p=r.player();await choose(r,p,1);r.finishJobs();await r.flush();
 if(phase==="building")for(let i=0;i<40 && parseState(r.saved).villages[0].pending?.phase!=="building";i++)await r.advance();
 let pending=parseState(r.saved).villages[0].pending;assert.equal(pending?.phase,phase);assert.equal(pending.layoutSeed,917);assert.equal(pending.decorVersion,2);r.timers=[];r.jobs=[];r.deferred=[];await loadEntry(r);r.scan();await r.drain();const v=parseState(r.saved).villages[0],b=v.completed[0];assert(b);assert.equal(v.pending,null);assert.equal(b.layoutSeed,917);assert.equal(b.decorVersion,2);assert.equal(b.stocked.length,12);assert.equal(v.completed.length,1);
 const count=r.containerWrites;await loadEntry(r);r.scan();await r.drain();assert.equal(r.containerWrites,count);
});

test("Runtime: trade roads build guarded ocean bridges and wait for full connectivity before dispatching supplies",async()=>{
 const r=resetRuntime(),a=createVillage({x:0,y:64,z:0}),b=createVillage({x:180,y:64,z:0});for(const v of [a,b]){v.initialized=true;v.initialTarget=0;}
 a.completed=CATALOG_PROJECTS.flatMap(p=>p.variants.map(variant=>({id:p.id,variant}))).slice(0,MAX_BUILDINGS).map((p,i)=>({...p,origin:{x:5000+i*200,y:63,z:5000}}));r.terrain=p=>p.x>=20 && p.x<=60 ? p.y>=64 ? "minecraft:air" : p.y>=35 ? "minecraft:water" : "minecraft:stone" : p.y===63 ? "minecraft:grass_block" : p.y<63 ? "minecraft:dirt" : "minecraft:air";
 r.saved=JSON.stringify({schema:SCHEMA,villages:[a,b]});r.absoluteTime=0;await loadEntry(r);let sawBridge=false;
 for(let i=0;i<350;i++){r.absoluteTime=i*100;r.scan();await r.drain();const bridges=world.getDynamicPropertyIds().filter(k=>k.startsWith("living_villages:bridge_")).map(k=>JSON.parse(world.getDynamicProperty(k)));if(bridges.some(b=>b.built>=0 && b.built<b.length)){sawBridge=true;assert.equal(parseState(r.saved).villages[1].autonomy.supportReceived?.[a.id],undefined,"No cargo credit crosses an unfinished bridge");}}
 const bridge=JSON.parse(world.getDynamicProperty(world.getDynamicPropertyIds().find(k=>k.startsWith("living_villages:bridge_"))));assert(sawBridge);assert.equal(bridge.built,bridge.length);assert.equal(bridge.palette.source.at.x,bridge.from.x);walkMockCaravans(r,160);assert(parseState(r.saved).villages[1].caravanReceived);assert(Object.values(parseState(r.saved).villages[1].donations).some(n=>n>0));assert([...r.blocks.values()].some(p=>p.typeId==="minecraft:oak_fence"));
 const snapshot=JSON.stringify(bridge);await loadEntry(r);assert.equal(world.getDynamicProperty("living_villages:bridge_"+bridge.id),snapshot);
});
