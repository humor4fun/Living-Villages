import test from "node:test";
import assert from "node:assert/strict";
import {createBlockResolver,directionalStates} from "../packs/living_villages_bp/scripts/block-states.js";
import {blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import fs from "node:fs";
import {snapshot,expandSnapshot} from "../packs/living_villages_bp/scripts/journal.js";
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

test("Legacy marker palettes: all 128 saved values recover through native bounded states without rewriting before-images",()=>{
  const low='living_villages:identity',high='living_villages:identity_high';
  for(const name of ['hostile_spawn_site','victory_monument']){
    const type='living_villages:'+name,definition=JSON.parse(fs.readFileSync('packs/living_villages_bp/blocks/'+name+'.json'))['minecraft:block'].description.states;
    const limits=Object.fromEntries(Object.entries(definition).map(([key,value])=>[key,value.values]));
    assert.equal(limits[low].max-limits[low].min+1,16);assert.equal(limits[high].max-limits[high].min+1,8);
    const resolve=createBlockResolver({resolve(id,states){
      for(const [key,value] of Object.entries(states))assert(limits[key]&&Number.isInteger(value)&&value>=limits[key].min&&value<=limits[key].max,'Native bounded marker state');
      return {type:{id},getAllStates:()=>({[low]:0,[high]:0,...states})};
    }});
    const terrain=snapshot(Array.from({length:128},(_,slot)=>({type:{id:type},getAllStates:()=>({[low]:slot})}))),encoded=JSON.stringify(terrain);
    const loaded=JSON.parse(encoded),decoded=expandSnapshot(loaded,128).map(([id,states])=>{
      const current=resolve(id,states).getAllStates();return current[low]+16*current[high];
    });
    assert.deepEqual(decoded,Array.from({length:128},(_,slot)=>slot));assert.equal(new Set(decoded).size,128);
    assert.equal(JSON.stringify(loaded),encoded,'Loaded terrain and marker before-images remain unchanged');
  }
});

test("Legacy marker recovery: unrelated, corrupt and already-modern states remain exact or fail closed",()=>{
  const low='living_villages:identity',high='living_villages:identity_high',calls=[];
  const resolve=createBlockResolver({resolve(type,states){
    calls.push({type,states});
    if(Object.keys(states).some(k=>![low,high].includes(k)))throw Error('Unknown native state');
    if(!Number.isInteger(states[low])||states[low]<0||states[low]>15)throw Error('Invalid native marker state');
    if(high in states&&(!Number.isInteger(states[high])||states[high]<0||states[high]>7))throw Error('Invalid native marker state');
    return {type,states};
  }});
  for(const type of ['living_villages:hostile_spawn_site','living_villages:victory_monument']){
    const modern={[low]:15,[high]:7};assert.equal(resolve(type,modern).states,modern);
    for(const value of [-1,128,16.5])assert.throws(()=>resolve(type,{[low]:value}),/Invalid native marker/);
    assert.throws(()=>resolve(type,{[low]:127,[high]:7}),/Invalid native marker/);
    for(const value of [-1,8,1.5])assert.throws(()=>resolve(type,{[low]:15,[high]:value}),/Invalid native marker/);
    assert.throws(()=>resolve(type,{[low]:127,'foreign:keep':true}),/Unknown native state/);
    assert.equal(calls.at(-1).states['foreign:keep'],true,'Unknown fields are never discarded during recovery');
  }
  assert.throws(()=>resolve('minecraft:stone',{[low]:127}),/Invalid native marker/);
});
