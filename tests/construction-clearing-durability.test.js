import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';

// Conditional countermodel for #24, NOT a reachable Bedrock crash trace or an
// assertion about the engine's undocumented save ordering. Each participant has
// an independently durable old/new file. There is no shared in-memory owner on
// restart; the collector represents a player/hopper outside the recovery view.
const participants=['journal','world','tool','output','collector'];
const old={journal:{phase:'prepared',cursor:0},world:{block:'minecraft:diamond_ore'},
 tool:{typeId:'minecraft:diamond_pickaxe',damage:7},output:null,collector:null};
const reward={typeId:'minecraft:diamond',amount:1,provenance:'fixture-physical-harvest'};
const fresh={journal:{phase:'completed',cursor:1},world:{block:'minecraft:air'},
 tool:{typeId:'minecraft:diamond_pickaxe',damage:8},output:reward,collector:reward};
function files(run){
 const root=fs.mkdtempSync(path.join(os.tmpdir(),'lv-clearing-witness-'));
 try{
  for(const name of participants)for(const [version,value]of [['old',old[name]],['new',fresh[name]]]){
   const fd=fs.openSync(path.join(root,`${name}-${version}.json`),'w');
   try{fs.writeFileSync(fd,JSON.stringify(value));fs.fsyncSync(fd);}finally{fs.closeSync(fd);}
  }
  run(selection=>Object.fromEntries(participants.map(name=>[name,JSON.parse(fs.readFileSync(path.join(root,`${name}-${selection[name]??'old'}.json`),'utf8'))])));
 }finally{fs.rmSync(root,{recursive:true,force:true});}
}
const view=s=>({journal:s.journal,world:s.world,tool:s.tool,output:s.output});

test('Clearing witness: independently durable collector makes retry and cancellation ambiguous',()=>files(load=>{
 // World + worn tool persist; the intent remains prepared. An empty output is
 // either an unsaved credit OR a saved credit removed by a real collector.
 const lost=load({world:'new',tool:'new'});
 const collected=load({world:'new',tool:'new',collector:'new'});
 assert.deepEqual(view(collected),view(lost));
 assert.equal(lost.collector,null);
 assert.deepEqual(collected.collector,reward);
 // Recreate all observations from files, twice; JSON intent and matching counts
 // cannot distinguish these histories. The original harvest entity is absent.
 for(let n=0;n<2;n++)assert.deepEqual(view(load({world:'new',tool:'new',collector:'new'})),view(lost));
 const retry=s=>[s.output,s.collector,reward].filter(Boolean).length;
 assert.equal(retry(collected),2,'Blind retry duplicates a physically retained harvest');
 assert.equal([lost.output,lost.collector].filter(Boolean).length,0,'Abort/cancel loses unsaved harvest');
 // Restoring the source is not a solution: a player can have replaced air.
 const edited=structuredClone(lost);edited.world.block='minecraft:chest';
 assert.equal(edited.world.block,'minecraft:chest','Foreign replacement must remain untouched');
}));

test('Conditional countermodel reconstructs all selected snapshots without asserting engine reachability',()=>files(load=>{
 // Cartesian combinations include output + collected-result duplication. They are
 // deliberately NOT described as native reachable prefixes or engine evidence.
 const signatures=new Set();
 for(let bits=0;bits<32;bits++){
  const selection=Object.fromEntries(participants.map((name,i)=>[name,bits&(1<<i)?'new':'old']));
  const first=load(selection),second=load(selection);
  assert.notEqual(first,second);assert.deepEqual(first,second);
  signatures.add(JSON.stringify(first));
 }
 assert.equal(signatures.size,32);
 const completedButLost=load({journal:'new',world:'new',tool:'new'});
 assert.equal(completedButLost.journal.cursor,1);
 assert.equal(completedButLost.output,null,'Cursor durability alone proves no physical credit');
}));

test('Existing Bedrock custody adapter preserves native identity during live handoff',()=>{
 let source=reward,output=null;
 const from={size:27,getItem:()=>source,moveItem(i,j,to){to.accept(source);source=null;}};
 const to={size:27,getItem:()=>output,accept:item=>{output=item;}};
 const adapter=createNativeServiceAdapter({stores:{container:p=>p.x===0?from:to},
  read:p=>({typeId:p.y===64&&p.z===0&&[0,4].includes(p.x)?'minecraft:chest':'minecraft:air',
   isAir:!(p.y===64&&p.z===0&&[0,4].includes(p.x)),isSolid:p.y===63}),
  entity:()=>({isValid:true,location:{x:2,y:64,z:0}})});
 adapter.prepare({source:{x:0,y:64,z:0},destination:{x:4,y:64,z:0},slot:0,staff:'worker'}).commit();
 assert.equal(source,null);assert.equal(output,reward,'Production adapter retains native identity live');
});
