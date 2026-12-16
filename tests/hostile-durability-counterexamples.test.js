import test from 'node:test';
import assert from 'node:assert/strict';
import {createHostileSites,VICTORY} from '../packs/living_villages_bp/scripts/hostile-sites.js';
import {createVillage,SCHEMA} from '../packs/living_villages_bp/scripts/domain.js';
import {saveState,loadState} from '../packs/living_villages_bp/scripts/storage.js';
import {resetRuntime,world,permutation} from './fixtures.mjs';
// These PASS when they reproduce defects. They are NOT acceptance passes.
// Domain images are deliberately independent. Native block objects (including
// opaque extra data) move to the offline collector by reference: no item IDs or
// JSON item reconstruction, and no journal flag stands in for collection.
function harness(){
 let r=resetRuntime(),state={schema:SCHEMA,villages:[createVillage({x:0,y:64,z:0})]},oldPlacing;
 const v=state.villages[0];v.faction='pillager';v.founders=['founder'];
 const cache=new Map();
 const save=()=>{saveState(state,(k,x)=>r.props.set(k,x),cache);if(!oldPlacing&&state.villages[0].hostileSites?.reward?.phase==='placing')oldPlacing=new Map(r.props);};
 const make=()=>createHostileSites({world,BlockPermutation:{resolve:permutation},save,getVillages:()=>state.villages});
 let api=make();api.inspect(v);const p=r.player('winner');api.death(v,'founder',p);api.broken(v.hostileSites.sites[0].at,p);
 return {get r(){return r;},get v(){return state.villages[0];},get api(){return api;},get oldPlacing(){return new Map(oldPlacing);},
  restart(properties,physical){r=resetRuntime();r.props=new Map(properties);r.blocks=new Map(physical);cache.clear();state=loadState(k=>r.props.get(k));api=make();r.player('winner');return state.villages[0];}
 };
}
const physicalAwards=r=>[...r.blocks.values()].filter(b=>b.typeId===VICTORY).length;
const atKey=r=>`${r.at.x},${r.at.y},${r.at.z}`;
test('COUNTEREXAMPLE B1: old placing journal + independently collected physical output produces a second monument',()=>{
 const h=harness();h.api.reward(h.v);const reward=h.v.hostileSites.reward,key=atKey(reward);
 const nativeBlock=h.r.blocks.get(key);nativeBlock.opaque={ownerExtension:Symbol('native provenance')};
 const offlineCollector=new Map();offlineCollector.set(reward.id,nativeBlock);h.r.blocks.delete(key);
 const savedChunk=new Map(h.r.blocks);h.restart(h.oldPlacing,savedChunk);h.api.reward(h.v);
 assert.equal(offlineCollector.get(reward.id),nativeBlock,'Original physical projection remains with offline collector');
 assert.equal(physicalAwards(h.r)+offlineCollector.size,2,'Defect: two physical awards for one identity');
});
test('COUNTEREXAMPLE B2: placed journal + unsaved physical chunk loses the monument',()=>{
 const h=harness(),oldChunk=new Map(h.r.blocks);h.api.reward(h.v);const committedWorld=new Map(h.r.props);
 h.restart(committedWorld,oldChunk);h.api.reward(h.v);
 assert.equal(h.v.hostileSites.reward.phase,'placed');assert.equal(physicalAwards(h.r),0,'Defect: journal completion is not physical evidence');
});
test('COUNTEREXAMPLE B3: lookalike block identity is not positive physical award provenance',()=>{
 const h=harness();h.api.reward(h.v);const r=h.v.hostileSites.reward;
 const foreign=permutation(VICTORY,{'living_villages:identity':h.v.hostileSites.slot});foreign.opaque=Symbol('foreign structure projection');
 h.r.blocks.set(atKey(r),foreign);h.restart(h.oldPlacing,new Map(h.r.blocks));h.api.reward(h.v);
 assert.equal(h.v.hostileSites.reward.phase,'placed');assert.equal(h.r.blocks.get(atKey(r)),foreign,'Defect: foreign lookalike acknowledged as the reward');
});
test('COUNTEREXAMPLE N1: saved automatic-attempt flag before transport suppresses automatic chat after restart',()=>{
 const h=harness();const p=h.r.players[0];p.sendMessage=()=>{throw Error('Process stops before client delivery');};
 assert.throws(()=>h.api.reward(h.v));const worldImage=new Map(h.r.props),physical=new Map(h.r.blocks);
 h.restart(worldImage,physical);h.api.reward(h.v);
 assert.equal(h.r.messages.length,0,'Defect: no automatic victory message was delivered');
 assert.match(h.api.notice(h.v),/Permanent victory!/,'Durable manual record repairs access, NOT exactly-once chat');
});
test('COUNTEREXAMPLE N2: delivered chat + independently old attempt journal repeats chat after restart',()=>{
 const h=harness();h.api.reward(h.v);assert.equal(h.r.messages.length,1);const physical=new Map(h.r.blocks);
 h.restart(h.oldPlacing,physical);h.api.reward(h.v);
 assert.equal(1+h.r.messages.length,2,'Defect: two client deliveries; reversing send/claim order cannot fix this');
});
