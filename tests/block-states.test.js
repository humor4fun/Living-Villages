import test from "node:test";
import assert from "node:assert/strict";
import {createBlockResolver,directionalStates} from "../packs/living_villages_bp/scripts/block-states.js";
import {blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
test("Directional states: new decorations use current door/gate names without changing beds or old plans",()=>{
  const old=blueprint("cottage","legacy"),modern=blueprint("cottage","legacy",null,0,1);
  assert(old.blocks.find(b=>b.type==="minecraft:wooden_door").states.direction!==undefined);
  assert(modern.blocks.find(b=>b.type==="minecraft:wooden_door").states["minecraft:cardinal_direction"]);
  assert.equal(directionalStates("minecraft:bed",{direction:0}).direction,0);
});
test("Directional states: historical plans resolve against the current door/gate schema",()=>{
  const resolve=createBlockResolver({resolve(type,states){if('direction' in states)throw new Error("Unknown legacy state");return {type,states};}});
  assert.deepEqual(resolve("minecraft:wooden_door",{direction:1,open_bit:false}).states,{"minecraft:cardinal_direction":"south",open_bit:false});
  assert.deepEqual(resolve("minecraft:cherry_fence_gate",{direction:0,open_bit:true}).states,{"minecraft:cardinal_direction":"south",open_bit:true});
  assert.throws(()=>resolve("minecraft:stone",{direction:3}),/Unknown legacy/);
});
test("Directional states: modern plans can resolve on a legacy engine and retain flags",()=>{
  const resolve=createBlockResolver({resolve(type,states){if('minecraft:cardinal_direction' in states)throw new Error("Unknown modern state");return {type,states};}});
  assert.deepEqual(resolve("minecraft:wooden_door",{"minecraft:cardinal_direction":"south",upper_block_bit:true}).states,{direction:1,upper_block_bit:true});
  assert.deepEqual(resolve("minecraft:chest",{"minecraft:cardinal_direction":"north"}).states,{facing_direction:2});
});
