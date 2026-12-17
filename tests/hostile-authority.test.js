import test from 'node:test';
import assert from 'node:assert/strict';
import {createHostileSites,livingMembers} from '../packs/living_villages_bp/scripts/hostile-sites.js';
import {HOSTILE_MARKER,MARKER_META} from '../packs/living_villages_bp/scripts/hostile-markers.js';
import {createVillage,SCHEMA} from '../packs/living_villages_bp/scripts/domain.js';
import {resetRuntime,world,permutation} from './fixtures.mjs';
const BUILDER='living_villages:pillager_builder',RESIDENT='living_villages:pillager_resident';
function setup(){
 const r=resetRuntime(),v=createVillage({x:0,y:64,z:0});v.faction='pillager';v.founders=['founder'];
 const state={schema:SCHEMA,villages:[v]},h={r,v,state,beforeSave:undefined,saved:undefined};
 const save=()=>{h.beforeSave?.();h.saved=JSON.parse(JSON.stringify(state));};
 h.api=createHostileSites({world,BlockPermutation:{resolve:permutation},save,getVillages:()=>state.villages});h.api.inspect(v);
 h.player=r.player('winner');h.defeat=()=>{h.api.death(v,'founder',h.player);h.api.broken(v.hostileSites.sites[0].at,h.player);};return h;
}
const actors=h=>h.r.entities.filter(e=>e.isValid&&[BUILDER,RESIDENT].includes(e.typeId));
const awards=h=>h.r.entities.filter(e=>e.isValid&&e.typeId===HOSTILE_MARKER&&JSON.parse(e.getDynamicProperty(MARKER_META)??'null')?.kind==='reward');
test('Authority: known achievement UUID hidden beyond three loaded samples never remints or completes by absence',()=>{
 const h=setup();h.defeat();h.api.reward(h.v);const reward=h.v.hostileSites.reward,id=reward.entity,text=awards(h)[0].nameTag;
 // Both lookup surfaces temporarily omit the same known actor, while all blocks stay loaded.
 h.r.unloadedEntities=new Set([id]);const attempts=h.r.spawnCount;
 for(let n=0;n<25;n++)h.api.reward(h.v);
 assert.equal(h.r.spawnCount,attempts);assert.equal(reward.entity,id);assert.equal(reward.publication.id,id);assert.equal(reward.phase,'placed');assert.match(reward.status,/Waiting for native achievement/);
 h.r.unloadedEntities.clear();h.api.reward(h.v);assert.equal(awards(h).length,1);assert.equal(awards(h)[0].id,id);assert.equal(awards(h)[0].nameTag,text);assert(!reward.status);assert.equal(h.r.messages.length,0);
});
test('Authority: incomplete known achievement stays incomplete during delayed load and resumes the same native object',()=>{
 const h=setup();h.defeat();let fail=true;
 h.beforeSave=()=>{if(fail&&h.v.hostileSites.reward.phase==='placed'){fail=false;throw Error('Terminal index write failure');}};
 assert.throws(()=>h.api.reward(h.v));const image=h.saved.villages[0];assert.equal(image.hostileSites.reward.phase,'placing');
 h.state.villages=[image];const reward=image.hostileSites.reward,id=reward.publication.id;h.beforeSave=undefined;
 h.r.unloadedEntities=new Set([id]);const attempts=h.r.spawnCount;
 for(let n=0;n<20;n++)h.api.reward(image);
 assert.equal(reward.phase,'placing');assert.equal(h.r.spawnCount,attempts);assert.equal(reward.publication.id,id);
 h.r.unloadedEntities.clear();h.api.reward(image);assert.equal(reward.phase,'placed');assert.equal(reward.entity,id);assert.equal(awards(h).length,1);
});
test('Authority: absent intact site plus final survivor death cannot award premature permanent defeat',()=>{
 const h=setup(),site=h.v.hostileSites.sites[0],id=site.entity;h.r.unloadedEntities=new Set([id]);
 h.api.death(h.v,'founder',h.player);assert.equal(livingMembers(h.v).size,0);
 const attempts=h.r.spawnCount;for(let n=0;n<25;n++)h.api.inspect(h.v);
 assert(!h.v.defeated);assert.equal(site.phase,'intact');assert.equal(site.entity,id);assert.equal(h.r.spawnCount,attempts);assert(!h.v.hostileSites.reward);
 // An unrelated block-break callback at the coordinate also is not a native-site retirement proof.
 h.api.broken(site.at,h.player);assert.equal(site.phase,'intact');assert(!h.v.defeated);
 h.r.unloadedEntities.clear();h.api.inspect(h.v);assert.equal(site.phase,'intact');assert.equal(site.entity,id);
 h.api.struck(h.r.entities.find(e=>e.id===id),h.player);assert(h.v.defeated);assert.equal(site.removalProof.entity,id);
});
test('Authority: known marker resolves through UUID even while the dimension marker query is delayed',()=>{
 const h=setup(),query=h.r.dimension.getEntities.bind(h.r.dimension);h.defeat();h.api.reward(h.v);const id=h.v.hostileSites.reward.entity;
 h.r.dimension.getEntities=q=>q.type===HOSTILE_MARKER?[]:query(q);h.api.reward(h.v);
 assert.equal(h.v.hostileSites.reward.entity,id);assert.equal(awards(h).length,1);assert(!h.v.hostileSites.reward.status);
});
for(const failure of ['tag','property','role'])test('Authority: '+failure+' initialization failure retains ONE spawned worker UUID and retries after movement',()=>{
 const h=setup(),spawn=h.r.dimension.spawnEntity.bind(h.r.dimension);let fail=true;
 h.r.dimension.spawnEntity=(type,at)=>{
  const e=spawn(type,at);if(type!==RESIDENT)return e;
  const tag=e.addTag.bind(e),prop=e.setDynamicProperty.bind(e),event=e.triggerEvent.bind(e);
  e.addTag=value=>{if(fail&&failure==='tag'){fail=false;throw Error('Tag setup failed');}tag(value);};
  e.setDynamicProperty=(key,value)=>{if(fail&&failure==='property'){fail=false;throw Error('Property setup failed');}prop(key,value);};
  e.triggerEvent=value=>{if(fail&&failure==='role'){fail=false;throw Error('Role setup failed');}event(value);};return e;
 };
 assert.throws(()=>h.api.admit(h.v,{type:RESIDENT,record:{role:'farmer',home:null,work:null}}));
 const pending=h.v.hostileSites.pending,actor=actors(h)[0];assert.equal(pending.id,actor.id);assert.equal(pending.creation,'created');assert.equal(h.saved.villages[0].hostileSites.pending.id,actor.id);
 actor.location={x:120,y:64,z:0};const attempts=h.r.spawnCount;
 h.api.inspect(h.v);assert.equal(h.r.spawnCount,attempts);assert.equal(actors(h).length,1);assert.equal(h.v.residents[0].id,actor.id);assert.equal(h.v.residents[0].role,'farmer');assert(!h.v.hostileSites.pending);
});
test('Authority: failure saving a just-returned identity occurs before initialization and retry reuses that exact foreman',()=>{
 const h=setup();let fail=true;
 h.beforeSave=()=>{const p=h.v.hostileSites.pending;if(fail&&p?.id&&p.creation==='created'){fail=false;throw Error('Captured ID checkpoint failed');}};
 assert.throws(()=>h.api.admit(h.v,{builder:true,type:BUILDER}));
 const p=h.v.hostileSites.pending,actor=actors(h)[0];assert.equal(p.id,actor.id);assert.equal(actor.tags.size,0);assert.equal(actor.getDynamicProperty('living_villages:spawn_identity'),undefined);
 const attempts=h.r.spawnCount;h.api.inspect(h.v);assert.equal(h.r.spawnCount,attempts);assert.equal(h.v.builderId,actor.id);assert.equal(actors(h).length,1);
});
test('Authority: an uncertain index resumes from a full positive native worker operation receipt, never from an empty query',()=>{
 const h=setup();let fail=true;const spawn=h.r.dimension.spawnEntity.bind(h.r.dimension);
 h.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at);if(type===BUILDER){const tag=e.addTag.bind(e);e.addTag=value=>{if(fail){fail=false;throw Error('Tag setup failed');}tag(value);};}return e;};
 assert.throws(()=>h.api.admit(h.v,{builder:true,type:BUILDER}));const p=h.v.hostileSites.pending,actor=actors(h)[0];
 // A recoverable state-machine prefix: native operation receipt exists, ID index is uncertain.
 p.id=null;p.creation='uncertain';h.api.inspect(h.v);
 assert.equal(h.v.builderId,actor.id);assert.equal(actors(h).length,1);assert(!h.v.hostileSites.pending);
});
test('Authority: positively unattempted spawn can cancel after actual final site retirement without a phantom member',()=>{
 const h=setup();let fail=true;
 h.beforeSave=()=>{if(fail&&h.v.hostileSites.pending?.creation==='unissued'){fail=false;throw Error('Intent save failed before native create');}};
 assert.throws(()=>h.api.admit(h.v,{builder:true,type:BUILDER}));assert.equal(actors(h).length,0);
 h.beforeSave=undefined;h.api.broken(h.v.hostileSites.sites[0].at,h.player);h.api.death(h.v,'founder',h.player);h.api.inspect(h.v);
 assert(!h.v.hostileSites.pending);assert.equal(h.v.hostileSites.cancelledSpawn.proof,'cancelled-before-native-create');assert(h.v.defeated);assert.equal(actors(h).length,0);
});

for(const failure of ['metadata','checkpoint'])test('Authority: marker '+failure+' failure after native return recovers exactly its retained UUID',()=>{
 const h=setup();h.defeat();let fail=true;
 if(failure==='checkpoint')h.beforeSave=()=>{const p=h.v.hostileSites.reward.publication;if(fail&&p?.id&&p.stage==='created'){fail=false;throw Error('Marker ID checkpoint failed');}};
 else{const spawn=h.r.dimension.spawnEntity.bind(h.r.dimension);h.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at),set=e.setDynamicProperty.bind(e);e.setDynamicProperty=(key,value)=>{if(fail&&key===MARKER_META){fail=false;throw Error('Marker metadata setup failed');}set(key,value);};return e;};}
 assert.throws(()=>h.api.reward(h.v));const reward=h.v.hostileSites.reward,p=reward.publication,id=p.id;
 assert(id);assert.equal(p.stage,'created');assert.equal(h.r.entities.find(e=>e.id===id).getDynamicProperty(MARKER_META),undefined);
 const attempts=h.r.spawnCount;h.beforeSave=undefined;h.api.reward(h.v);
 assert.equal(h.r.spawnCount,attempts);assert.equal(reward.entity,id);assert.equal(awards(h).length,1);assert.equal(reward.phase,'placed');
});

test('Authority: a newly housed replacement restores an unhoused worker role without sharing identity or supplies',()=>{
 const h=setup();h.v.residents.push({id:'migrant',role:'farmer',manualRole:true,home:null,work:null});h.v.donations={logs:9};
 h.api.death(h.v,'migrant');const actor=h.api.admit(h.v,{type:RESIDENT,record:{role:'citizen',home:{building:'cottage:legacy',bed:0},work:null}});
 assert(actor);assert.notEqual(actor.id,'migrant');assert.equal(h.v.residents[0].role,'farmer');assert(h.v.residents[0].manualRole);assert.deepEqual(h.v.residents[0].home,{building:'cottage:legacy',bed:0});assert.deepEqual(h.v.donations,{logs:9});
});
