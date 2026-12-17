import test from "node:test";
import assert from "node:assert/strict";
import {ensureBuildingNames,validateBuildingIdentity,plaqueText,plaqueValueText,remainingReinforcement} from "../packs/living_villages_bp/scripts/building-info.js";
import {createBuildingPlaques} from "../packs/living_villages_bp/scripts/building-plaques.js";
import {newReinforcement,reinforcementInfo,addReinforcementSupplies} from "../packs/living_villages_bp/scripts/reinforcement.js";
import {resetRuntime,BlockPermutation,SignSide} from "./fixtures.mjs";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";

const building=()=>({id:"cottage",variant:"legacy",origin:{x:0,y:63,z:0},reinforcement:newReinforcement()});
function setup() {
  const r=resetRuntime(),b=building(),v={id:"town",completed:[b],groundTypes:[]};
  ensureBuildingNames([v]);
  let saves=0,fail=false;
  const plaques=createBuildingPlaques({dimension:()=>r.dimension,BlockPermutation,SignSide,save(){if(fail)throw new Error("Injected plaque save failure");saves++;}});
  return {r,b,v,plaques,get saves(){return saves;},fail(value){fail=value;}};
}
test("Building names: all 384 tracked buildings get persistent unique four-word names, including colliding seeds",()=>{
  const villages=Array.from({length:24},()=>({id:"same seed",completed:Array.from({length:16},building)}));
  assert(ensureBuildingNames(villages));
  const names=villages.flatMap(v=>v.completed.map(b=>b.name));
  assert.equal(new Set(names).size,384);
  for(const name of names) {
    assert.equal(name.split(" ").length,4);assert.match(name,/ \d{1,2}$/);
    const words=name.split(" ");assert(words.slice(0,2).join(" ").length<=15);assert(words.slice(2).join(" ").length<=15);
  }
  villages.reverse();assert.equal(ensureBuildingNames(villages),false);
  assert.deepEqual(villages.flatMap(v=>v.completed.map(b=>b.name)).sort(),names.sort());
});
test("Building names: invalid identities and duplicate saved names fail closed",()=>{
  for(const name of ["Two Words","A B C 100","A B C D E F G","Bad\nName 1",null])assert.throws(()=>validateBuildingIdentity({...building(),name},new Set()));
  const b=building();ensureBuildingNames([{id:"a",completed:[b]}]);
  const used=new Set();validateBuildingIdentity(b,used);assert.throws(()=>validateBuildingIdentity(b,used));
  assert.throws(()=>validateBuildingIdentity({...b,plaque:{x:10000,y:64,z:0}},new Set()));
});
test("Plaques: place one waxed two-sided sign outside the saved footprint and do not rewrite unchanged signs",()=>{
  const s=setup();s.plaques.refreshAll([s.v]);
  assert(s.b.plaque);assert(s.b.plaque.z<0);assert.equal(s.saves,1);
  const block=s.r.dimension.getBlock(s.b.plaque),sign=block.getComponent("minecraft:sign");
  assert.equal(block.typeId,"minecraft:standing_sign");assert(sign.isWaxed);
  assert.deepEqual(Object.values(sign.texts),Object.values(plaqueText(s.b)));assert(sign.getText().includes("R: 0 B: 0%"));
  assert.deepEqual(s.plaques.find([s.v],block),{village:s.v,building:s.b});
  const edits=s.r.edits;s.plaques.refreshAll([s.v]);assert.equal(s.r.edits,edits);assert.equal(s.saves,1);
});
test("Plaques: remaining supplies and health follow partial donations, stacked levels and explosion wear",()=>{
  const s=setup();s.plaques.refreshAll([s.v]);
  const info=reinforcementInfo(s.b),cost=info.needs.logs;
  addReinforcementSupplies(s.b,[{resource:"logs",amount:1}]);
  assert.equal(remainingReinforcement(s.b).logs,cost-1);
  s.plaques.refreshAll([s.v]);assert(s.r.signs.values().next().value.getText(SignSide.Back).includes(`L: ${cost-1}`));
  addReinforcementSupplies(s.b,Object.entries(remainingReinforcement(s.b)).map(([resource,amount])=>({resource,amount})));
  s.b.reinforcement.durability=Math.floor(info.points/2);
  s.plaques.refreshAll([s.v]);const sign=s.r.signs.values().next().value;
  assert(sign.getText().includes(`R: 1 B: ${Math.floor(Math.floor(info.points/2)/info.points*100)}%`));
  assert.equal(remainingReinforcement(s.b).logs,cost);
});
test("Plaques: preserve foreign blocks and edited signs; restore removed signs without moving the identity",()=>{
  const s=setup();s.plaques.refreshAll([s.v]);const at={...s.b.plaque},block=s.r.dimension.getBlock(at);
  block.setType("minecraft:chest");s.plaques.refreshAll([s.v]);assert.equal(block.typeId,"minecraft:chest");assert.equal(s.plaques.find([s.v],block),undefined);
  block.setType("minecraft:air");s.plaques.refreshAll([s.v]);assert.equal(block.typeId,"minecraft:standing_sign");assert.deepEqual(s.b.plaque,at);
  const sign=block.getComponent("minecraft:sign");sign.setText("Player's sign");s.plaques.refreshAll([s.v]);assert.equal(sign.getText(),"Player's sign");assert.equal(s.plaques.find([s.v],block),undefined);
});
test("Plaques: blocked or unloaded approaches and failed claims never overwrite terrain",()=>{
  const s=setup(),get=s.r.dimension.getBlock;
  s.r.dimension.getBlock=()=>undefined;s.plaques.refreshAll([s.v]);assert.equal(s.b.plaque,undefined);assert.equal(s.saves,0);
  s.r.dimension.getBlock=get;
  s.fail(true);const warn=console.warn;console.warn=()=>{};
  try{s.plaques.refreshAll([s.v]);}finally{console.warn=warn;}
  assert.equal(s.b.plaque,undefined);assert.equal(s.r.edits,0);
  s.fail(false);s.plaques.refreshAll([s.v]);assert(s.b.plaque);
});
test("Plaques: keep another building's footprint and an occupied approach clear",()=>{
  const s=setup();s.r.dimension.getBlock({x:3,y:64,z:-2}).setType("minecraft:chest");
  const other={...building(),origin:{x:0,y:63,z:-10}};
  s.v.completed.push(other);ensureBuildingNames([s.v]);
  s.plaques.refreshAll([s.v]);
  // The second cottage occupies all candidate front positions for the first.
  assert.equal(s.b.plaque,undefined);assert.equal(s.r.dimension.getBlock({x:3,y:64,z:-2}).typeId,"minecraft:chest");
});
test("Plaques: every built-in biome uses its saved wood species and valid native sign sides",()=>{
  for(const palette of Object.values(PALETTES)) {
    const s=setup();s.b.palette=palette;s.plaques.refreshAll([s.v]);
    const target=s.r.dimension.getBlock(s.b.plaque),expected=`minecraft:${palette.wood==="oak" ? "" : palette.wood+"_"}standing_sign`;
    assert.equal(target.typeId,expected);assert(s.plaques.find([s.v],target));
    assert.equal(target.getComponent("minecraft:sign").getText(SignSide.Back),plaqueText(s.b).back);
  }
});
test("Plaques: failed block writes retry the reserved position without renaming the building",()=>{
  const s=setup(),name=s.b.name;s.r.failEditAt=1;const warn=console.warn;console.warn=()=>{};
  try{s.plaques.refreshAll([s.v]);}finally{console.warn=warn;}
  const at={...s.b.plaque};assert.equal(s.r.dimension.getBlock(at).typeId,"minecraft:air");
  s.plaques.refreshAll([s.v]);assert.deepEqual(s.b.plaque,at);assert.equal(s.b.name,name);
  assert.equal(s.r.dimension.getBlock(at).typeId,"minecraft:standing_sign");assert.equal(s.saves,1);
});

test("Plaques: refresh legacy values at zero, partial and full durability without changing saved state",()=>{
  const s=setup();s.plaques.refreshAll([s.v]);
  const sign=s.r.dimension.getBlock(s.b.plaque).getComponent("minecraft:sign");
  const words=s.b.name.split(" ");
  sign.setText(`${words.slice(0,2).join(" ")}\n${words.slice(2).join(" ")}\nR0 No armor\nL4 M7 Tap`);
  const points=reinforcementInfo(s.b).points;
  for(const [level,durability,percent] of [[0,0,0],[2,0,0],[2,Math.floor(points*1.7),Math.floor(Math.floor(points*1.7)/(points*2)*100)],[2,points*2,100]]) {
    Object.assign(s.b.reinforcement,{level,durability});
    const before=JSON.stringify(s.b);
    s.plaques.refreshAll([s.v]);
    assert(sign.getText().includes(`R: ${level} B: ${percent}%`));
    assert.equal(JSON.stringify(s.b),before);
    assert.deepEqual(s.plaques.find([s.v],s.r.dimension.getBlock(s.b.plaque)),{village:s.v,building:s.b});
  }
});
test("Plaques: long saved names and maximal safe levels fit all four native lines and remain refreshable",()=>{
  const s=setup();s.b.name="Extraordinary Copper Willow Reinforced Workshop 99";
  validateBuildingIdentity(s.b,new Set());
  s.b.reinforcement.level=Math.floor(Number.MAX_SAFE_INTEGER/reinforcementInfo(s.b).points);
  s.b.reinforcement.durability=s.b.reinforcement.level*reinforcementInfo(s.b).points;
  s.plaques.refreshAll([s.v]);const before=JSON.stringify(s.b);
  for(const face of Object.values(plaqueText(s.b))) {
    assert.equal(face.split("\n").length,4);
    assert(face.split("\n").every(line=>line.length<=15));
  }
  assert(s.plaques.find([s.v],s.r.dimension.getBlock(s.b.plaque)));
  s.plaques.refreshAll([s.v]);assert.equal(JSON.stringify(s.b),before);
});

test("Plaques: large remaining material counts use bounded display abbreviations only",()=>{
  for(const count of [999,1000,123456,1e6,1e9,1e12,Number.MAX_SAFE_INTEGER]) {
    const r={level:2,durability:170,maxDurability:200},needs={logs:count,"minecraft:cobblestone":count};
    const before=JSON.stringify({r,needs}),text=plaqueValueText(r,needs);
    assert.equal(text.front.split("\n")[0],"R: 2 B: 85%");
    assert.equal(text.back.split("\n").length,4);
    assert([...text.front.split("\n"),...text.back.split("\n")].every(line=>line.length<=15));
    assert.equal(JSON.stringify({r,needs}),before);
  }
  assert.equal(plaqueValueText({level:2,durability:170,maxDurability:200},{logs:12,"minecraft:cobblestone":24}).front,"R: 2 B: 85%\nL: 12 M: 24");
});
