import test from "node:test";
import assert from "node:assert/strict";
import {VARIANTS,blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";
import {newReinforcement,reinforcementInfo,reinforcementPlan,reinforcementDonationPlan,addReinforcementSupplies,validateReinforcement,isBuildingBlock} from "../packs/living_villages_bp/scripts/reinforcement.js";
import {installReinforcement} from "../packs/living_villages_bp/scripts/reinforcement-runtime.js";
import {createVillage,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {resetRuntime,world,system,permutation} from "./fixtures.mjs";
const building=(id="cottage",variant="legacy",palette=null)=>({id,variant,palette,origin:{x:100,y:63,z:-20},reinforcement:newReinforcement()});
const fullDelivery=b=>Object.entries(reinforcementInfo(b).needs).map(([resource,amount])=>({resource,amount}));

for(const [id,variants] of Object.entries(VARIANTS))test(`Reinforcement: ${id} variants have affordable, biome-aware layers`,()=>{
  for(const variant of variants)for(const palette of Object.values(PALETTES)) {
    const b=building(id,variant,palette),info=reinforcementInfo(b),p=blueprint(id,variant,palette),bill=billOfMaterials(p);
    assert(info.points>0);assert(Object.keys(info.needs).length);
    assert.equal(info.points,p.blocks.filter(block=>!["minecraft:air","minecraft:water"].includes(block.type)).length);
    for(const [resource,n] of Object.entries(info.needs))assert(n>0 && n<=bill[resource]*0.10+1e-8);
    addReinforcementSupplies(b,fullDelivery(b));assert.equal(b.reinforcement.durability,info.points);assert.equal(b.reinforcement.level,1);
  }
});
test("Reinforcement: repeated upgrades stack without refilling spent earlier durability",()=>{
  const b=building(),points=reinforcementInfo(b).points;
  for(let i=0;i<100;i++)assert(addReinforcementSupplies(b,fullDelivery(b)));
  assert.equal(b.reinforcement.level,100);assert.equal(b.reinforcement.durability,points*100);
  b.reinforcement.durability-=10;addReinforcementSupplies(b,fullDelivery(b));
  assert.equal(reinforcementInfo(b).maxDurability,points*101);assert.equal(b.reinforcement.durability,points*101-10);
  assert.doesNotThrow(()=>validateReinforcement(b));
});
test("Reinforcement: mixed deliveries cap at missing resources and protect keepsakes",()=>{
  const b=building(),needs=reinforcementInfo(b).needs;
  const first=reinforcementDonationPlan(b,[{typeId:"minecraft:cherry_log",amount:needs.logs-1},{typeId:"minecraft:oak_log",amount:64,protected:true}]);
  assert(!addReinforcementSupplies(b,first));assert.equal(b.reinforcement.level,0);
  const second=reinforcementDonationPlan(b,[{typeId:"other:wood",amount:64,tags:["living_villages:builder_logs"]},{typeId:"minecraft:sandstone",amount:64}]);
  assert.equal(second.find(e=>e.resource==="logs").amount,1);
  assert.equal(second.find(e=>e.resource==="minecraft:cobblestone").amount,needs["minecraft:cobblestone"]);
  assert(addReinforcementSupplies(b,second));assert.deepEqual(b.reinforcement.donations,{});
});
test("Reinforcement: invalid saves and overflow are rejected without an arbitrary low tier cap",()=>{
  const b=building(),points=reinforcementInfo(b).points;
  for(const bad of [null,{level:-1,durability:0,donations:{}},{level:0,durability:1,donations:{}},{level:1.5,durability:0,donations:{}},{level:1,durability:points+1,donations:{}},{level:1,durability:1,donations:{logs:9999}},{level:1,durability:1,donations:{diamonds:1}}]) {
    b.reinforcement=bad;assert.throws(()=>validateReinforcement(b));
  }
  b.reinforcement={level:Math.floor(Number.MAX_SAFE_INTEGER/points),durability:0,donations:{}};
  assert.doesNotThrow(()=>validateReinforcement(b));assert(!reinforcementInfo(b).canUpgrade);
  assert.throws(()=>addReinforcementSupplies(b,fullDelivery(b)));
});
test("Reinforcement: schema-four migration preserves buildings, palettes and construction credit",()=>{
  const v=createVillage({x:0,y:64,z:0}),b=building("trader","shop_home",PALETTES.desert);delete b.reinforcement;
  v.completed=[b];v.donations={logs:33};
  const state=parseState(JSON.stringify({schema:4,villages:[v]}));
  assert.equal(state.schema,SCHEMA);assert.deepEqual(state.villages[0].completed[0].reinforcement,newReinforcement());
  assert.deepEqual(state.villages[0].completed[0].palette,PALETTES.desert);assert.deepEqual(state.villages[0].donations,{logs:33});
  addReinforcementSupplies(state.villages[0].completed[0],fullDelivery(b));
  const restored=parseState(JSON.stringify(state));assert.equal(restored.villages[0].completed[0].reinforcement.level,1);
});
function setup({points=3,save}={}) {
  const r=resetRuntime(),b=building(),p=blueprint(b.id,b.variant,b.palette);
  b.reinforcement={level:1,durability:points,donations:{}};
  const parts=p.blocks.filter(block=>block.type!=="minecraft:air" && block.type!=="minecraft:water");
  const blocks=parts.map(part=>{
    const at={x:b.origin.x+part.x,y:b.origin.y+part.y,z:b.origin.z+part.z};
    const block=r.dimension.getBlock(at);block.setPermutation(permutation(part.type,part.states));return block;
  });
  let saves=0;
  installReinforcement({world,system,getVillages:()=>[{completed:[b]}],save:()=>{saves++;if(save)save(b);r.props.set("reinforcement",JSON.stringify(b.reinforcement));}});
  return {r,b,blocks,saves:()=>saves};
}
function blast(r,blocks,{cancel=false,dimension=r.dimension,fail=false}={}) {
  const event={cancel,dimension,blocks:[...blocks],getImpactedBlocks(){return this.blocks;},setImpactedBlocks(kept){if(fail)throw new Error("Injected explosion setter failure");this.blocks=kept;}};
  r.explosion(event);
  if(!event.cancel)for(const block of event.blocks)block.setType("minecraft:air");
  return event;
}
test("Blast durability: protects only matching building blocks, leaving terrain and player edits exposed",async()=>{
  const {r,b,blocks,saves}=setup();
  const unrelated=r.dimension.getBlock({x:0,y:63,z:0}),edited=blocks[2];edited.setType("minecraft:diamond_block");
  const event=blast(r,[blocks[0],blocks[1],edited,unrelated]);
  assert.equal(event.cancel,false);assert.equal(event.blocks.length,2);
  assert.notEqual(blocks[0].typeId,"minecraft:air");assert.equal(edited.typeId,"minecraft:air");assert.equal(unrelated.typeId,"minecraft:air");
  assert.equal(saves(),0,"No world-property writes occur in the before-event");
  await r.flush();assert.equal(b.reinforcement.durability,1);assert.equal(saves(),1);
});
test("Blast durability: same-tick explosions cannot overspend the shared reserve",async()=>{
  const {r,b,blocks}=setup({points:3});
  assert.equal(blast(r,blocks.slice(0,2)).blocks.length,0);
  const second=blast(r,blocks.slice(2,4));assert.equal(second.blocks.length,1);
  await r.flush();assert.equal(b.reinforcement.durability,0);
  const third=blast(r,[blocks[0]]);assert.equal(third.blocks.length,1);assert.equal(blocks[0].typeId,"minecraft:air");
});
test("Blast durability: duplicates cost one point and edits or air in the footprint do not gain protection",async()=>{
  const {r,b,blocks}=setup();
  const event=blast(r,[blocks[0],blocks[0]]);assert.equal(event.blocks.length,0);await r.flush();
  assert.equal(b.reinforcement.durability,2);
  const gap=blueprint(b.id,b.variant).blocks.find(p=>p.type==="minecraft:air"),at={x:b.origin.x+gap.x,y:b.origin.y+gap.y,z:b.origin.z+gap.z};
  const placed=r.dimension.getBlock(at);placed.setType("minecraft:chest");assert(!isBuildingBlock(b,placed));
  assert.equal(blast(r,[placed]).blocks.length,1);
});
test("Blast durability: other dimensions, canceled blasts and unfunded layers stay native",async()=>{
  const {r,b,blocks,saves}=setup();
  blast(r,[blocks[0]],{cancel:true});blast(r,[blocks[1]],{dimension:{id:"minecraft:nether"}});
  b.reinforcement=newReinforcement();const event=blast(r,[blocks[2]]);assert.equal(event.blocks.length,1);
  await r.flush();assert.equal(saves(),0);
});
test("Blast durability: setter failure does not consume armor",async()=>{
  const {r,b,blocks,saves}=setup();blast(r,[blocks[0]],{fail:true});await r.flush();
  assert.equal(b.reinforcement.durability,3);assert.equal(saves(),0);
  assert.equal(blast(r,blocks.slice(1,4)).blocks.length,0);await r.flush();assert.equal(b.reinforcement.durability,0);
});
test("Blast durability: transient persistence failure keeps spent armor spent and retries",async()=>{
  let fail=true;const {r,b,blocks}=setup({save(){if(fail)throw new Error("Injected save failure");}});
  blast(r,[blocks[0]]);await r.flush();assert.equal(b.reinforcement.durability,2);
  assert.equal(blast(r,blocks.slice(1,4)).blocks.length,1);await r.flush();assert.equal(b.reinforcement.durability,0);
  fail=false;for(const retry of [r.scan,...r.extraIntervals])retry();
  assert.equal(JSON.parse(r.props.get("reinforcement")).durability,0);
});
test("Blast durability: an upgrade before deferred damage commits preserves both operations",async()=>{
  const {r,b,blocks}=setup(),points=reinforcementInfo(b).points;
  blast(r,[blocks[0]]);addReinforcementSupplies(b,fullDelivery(b));await r.flush();
  assert.equal(b.reinforcement.level,2);assert.equal(b.reinforcement.durability,points+2);
});
test("Blast durability: adjacent reinforced buildings use independent durability reserves",async()=>{
  const r=resetRuntime(),a=building(),b=building();b.origin={...a.origin,x:a.origin.x+20};
  for(const target of [a,b])target.reinforcement={level:1,durability:1,donations:{}};
  installReinforcement({world,system,getVillages:()=>[{completed:[a,b]}],save(){}});
  const blocks=[a,b].map(target=>{const block=r.dimension.getBlock(target.origin);block.setType("minecraft:cobblestone");assert(isBuildingBlock(target,block));return block;});
  assert.equal(blast(r,blocks).blocks.length,0);await r.flush();assert.equal(a.reinforcement.durability,0);assert.equal(b.reinforcement.durability,0);
});
