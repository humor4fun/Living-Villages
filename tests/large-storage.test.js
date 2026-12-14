import test from "node:test";
import assert from "node:assert/strict";
import {blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {createVillage,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {saveState,loadState,SAVE} from "../packs/living_villages_bp/scripts/storage.js";
function state() {
  const v=createVillage({x:0,y:64,z:0}),p=blueprint("mansion","grand_estate",null,0,1);
  v.project={id:"mansion",variant:"grand_estate",decorVersion:1,layoutSeed:0,palette:null};
  v.pending={...v.project,origin:{x:50,y:63,z:0},phase:"initial",terrain:{palette:[["minecraft:air",{}],["minecraft:stone",{}]],runs:p.blocks.map((_,i)=>[i%2,1])}};
  return {schema:SCHEMA,villages:[v]};
}
test("Large terrain journals split into bounded properties and hydrate exactly",()=>{
  const s=state(),props=new Map(),cache=new Map();saveState(s,(k,v)=>props.set(k,v),cache);
  const record=JSON.parse(props.get("living_villages:v_0_0"));assert(record.pending.terrain.external.count>2);
  for(const value of props.values())if(value!==undefined)assert(Buffer.byteLength(value)<30000);
  assert.deepEqual(loadState(k=>props.get(k)),s);
  const name=[...props.keys()].find(k=>k.startsWith("living_villages:terrain_")),copy=props.get(name);
  props.set(name,undefined);assert.throws(()=>loadState(k=>props.get(k)),/Missing terrain/);
  props.set(name,copy.replace("stone","diorite"));assert.throws(()=>loadState(k=>props.get(k)),/checksum|chunk/);
});
test("Interrupted shard writes preserve the previous committed terrain, then retry and collect old chunks",()=>{
  const s=state(),props=new Map(),cache=new Map(),set=(k,v)=>props.set(k,v);saveState(s,set,cache);
  const previous=loadState(k=>props.get(k)),oldKeys=[...props.keys()].filter(k=>k.startsWith("living_villages:terrain_"));
  s.villages[0].pending.terrain.palette[1][0]="minecraft:dirt";let writes=0;
  assert.throws(()=>saveState(s,(k,v)=>{if(k.startsWith("living_villages:terrain_") && ++writes===2)throw new Error("Shard failure");set(k,v);},cache),/Shard/);
  assert.deepEqual(loadState(k=>props.get(k)),previous);
  saveState(s,set,cache);assert.deepEqual(loadState(k=>props.get(k)),s);assert(oldKeys.every(k=>props.get(k)===undefined));
  s.villages[0].pending=null;saveState(s,set,cache);assert([...props].every(([k,v])=>!k.startsWith("living_villages:terrain_") || v===undefined));
});
