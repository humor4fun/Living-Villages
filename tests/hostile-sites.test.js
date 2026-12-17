import test from 'node:test';
import assert from 'node:assert/strict';
import {createHostileSites,SPAWN_SITE,VICTORY,livingMembers} from '../packs/living_villages_bp/scripts/hostile-sites.js';
import {HOSTILE_MARKER,MARKER_META} from '../packs/living_villages_bp/scripts/hostile-markers.js';
import {createVillage,SCHEMA,parseState} from '../packs/living_villages_bp/scripts/domain.js';
import {saveState,loadState} from '../packs/living_villages_bp/scripts/storage.js';
import {resetRuntime,world,permutation} from './fixtures.mjs';
const BlockPermutation={resolve:permutation};
function setup(){
 const r=resetRuntime(),v=createVillage({x:0,y:64,z:0});v.faction='pillager';v.founders=['founder'];
 const state={schema:SCHEMA,villages:[v]},cache=new Map();let fail=false;
 const save=()=>{if(fail)throw Error('Injected town write failure');saveState(state,(k,x)=>r.props.set(k,x),cache);};
 const api=createHostileSites({world,BlockPermutation,save,getVillages:()=>state.villages});
 api.inspect(v);return {r,v,state,api,save,fail:x=>fail=x,reload(){const copy=loadState(k=>r.props.get(k));state.villages=copy.villages;return copy.villages[0];}};
}
const typeCount=(r,type)=>r.entities.filter(e=>e.isValid&&e.typeId===HOSTILE_MARKER&&e.getProperty('living_villages:shown')&&!e.getProperty('living_villages:retired')&&JSON.parse(e.getDynamicProperty(MARKER_META)).kind===(type===VICTORY?'reward':'site')).length;
test('Hostile sites: founders, registered settlers, workers, foreman and unloaded identities prevent defeat',()=>{
 const {v,api}=setup();v.builderId='foreman';v.residents=[{id:'settler',role:'resident'},{id:'worker',role:'farmer'}];
 const site=v.hostileSites.sites[0];api.broken(site.at);assert.equal(site.phase,'destroyed');
 assert.equal(livingMembers(v).size,4);
 for(const id of ['founder','settler','worker']){api.death(v,id);assert(!v.defeated);}
 api.death(v,'foreman');assert(v.defeated);
});
test('Hostile sites: marked identity and destroyed tombstone survive save/reload without reseeding',()=>{
 const s=setup(),site=s.v.hostileSites.sites[0];assert.equal(typeCount(s.r,SPAWN_SITE),1);
 s.api.struck(s.r.entities.find(e=>e.id===site.entity));s.api.inspect(s.v);assert.equal(site.phase,'destroyed');
 const copy=s.reload();s.api.inspect(copy);assert.equal(copy.hostileSites.sites[0].id,site.id);assert.equal(typeCount(s.r,SPAWN_SITE),0);assert(!s.api.point(copy));
});
test('Hostile sites: intact site replenishes one role per 400 ticks and keeps saved role/home/faction/supplies',()=>{
 const s=setup();s.v.donations={logs:17};
 const record={id:'old',role:'farmer',manualRole:true,home:{building:'cottage:legacy',bed:0},work:null};s.v.residents.push(record);
 s.api.death(s.v,'old');const e=s.api.admit(s.v,{type:'living_villages:pillager_resident',record:{role:'citizen',home:record.home,work:null}});
 assert(e);assert.equal(s.v.residents[0].role,'farmer');assert(s.v.residents[0].manualRole);assert.deepEqual(s.v.donations,{logs:17});
 assert(!s.api.admit(s.v,{type:'living_villages:pillager_builder',builder:true}));
 s.r.absoluteTime=world.getAbsoluteTime()+400;const foreman=s.api.admit(s.v,{type:'living_villages:pillager_builder',builder:true});assert(foreman);assert.equal(s.v.builderId,foreman.id);
 s.r.unloadedEntities=new Set([e.id,foreman.id]);s.api.inspect(s.v);assert.equal(livingMembers(s.v).size,3);assert(!s.v.defeated);
});
for(const order of ['kill-first','site-first'])test('Hostile sites: '+order+' journals last multiplayer contributor and rewards only once',()=>{
 const s=setup(),alice=s.r.player('Alice'),bob=s.r.player('Bob'),site=s.v.hostileSites.sites[0];
 if(order==='kill-first'){s.api.death(s.v,'founder',alice);assert(!s.v.defeated);s.api.broken(site.at,bob);}
 else{s.api.broken(site.at,alice);assert(!s.v.defeated);s.api.death(s.v,'founder',bob);}
 assert(s.v.defeated);assert.equal(s.v.hostileSites.reward.owner,bob.id);
 s.api.reward(s.v);s.api.reward(s.v);s.api.death(s.v,'founder',alice);s.api.reward(s.v);
 assert.equal(typeCount(s.r,VICTORY),1);assert.equal(s.r.messages.length,0);assert.match(s.r.entities.find(e=>e.id===s.v.hostileSites.reward.entity).nameTag,/Permanent victory!/);
 const copy=s.reload();s.api.reward(copy);assert.equal(typeCount(s.r,VICTORY),1);assert.equal(s.r.messages.length,0);assert.match(s.r.entities.find(e=>e.id===s.v.hostileSites.reward.entity).nameTag,/Permanent victory!/);
});
test('Hostile reward: blocked/unloaded placement retries, preserves native inventories and foreign blocks',()=>{
 const s=setup(),p=s.r.player('winner');s.api.death(s.v,'founder',p);s.api.broken(s.v.hostileSites.sites[0].at,p);
 const chest=s.r.dimension.getBlock({x:0,y:64,z:3});chest.setType('minecraft:chest');const inventory=chest.getComponent('minecraft:inventory').container;
 for(let z=4;z<=8;z++)s.r.dimension.getBlock({x:0,y:64,z}).setType('minecraft:stone');
 s.api.reward(s.v);assert.equal(s.v.hostileSites.reward.phase,'pending');assert.equal(chest.typeId,'minecraft:chest');assert.equal(chest.getComponent('minecraft:inventory').container,inventory);
 s.r.dimension.getBlock({x:0,y:64,z:4}).setType('minecraft:air');
 const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);let fail=true;
 s.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at),set=e.setProperty;e.setProperty=(key,value)=>{if(fail&&key==='living_villages:shown'){fail=false;throw Error('Injected marker presentation failure');}set(key,value);};return e;};
 assert.throws(()=>s.api.reward(s.v));const at=s.v.hostileSites.reward.at;s.r.unloaded=new Set([`${at.x},${at.y},${at.z}`]);s.r.unloadedEntities=new Set([s.v.hostileSites.reward.publication.id]);s.api.reward(s.v);assert.equal(typeCount(s.r,VICTORY),0);
 s.r.unloaded.clear();s.r.unloadedEntities.clear();for(let n=0;n<3;n++)s.api.reward(s.v);assert.equal(typeCount(s.r,VICTORY),1);assert.equal(chest.typeId,'minecraft:chest');
});
test('Hostile reward: native marker retained before town commit recovers same footprint; dismantling never creates another monument',()=>{
 const s=setup(),p=s.r.player('winner');s.api.death(s.v,'founder',p);s.api.broken(s.v.hostileSites.sites[0].at,p);
 // Physical block and old town image are independent native save domains.
 s.api.reward(s.v);const r=s.v.hostileSites.reward;const copy=JSON.parse(JSON.stringify(s.v));copy.hostileSites.reward.phase='placing';copy.hostileSites.reward.message=false;
 s.state.villages=[copy];s.api.reward(copy);assert.equal(typeCount(s.r,VICTORY),1);
 s.api.struck(s.r.entities.find(e=>e.id===r.entity));s.api.reward(copy);assert.equal(typeCount(s.r,VICTORY),0);
});
test('Hostile sites: legacy defeated saves stay defeated without new sites or rewards',()=>{
 const s=setup();delete s.v.hostileSites;s.v.defeated=true;s.api.inspect(s.v);s.api.reward(s.v);assert(!s.v.hostileSites);assert(parseState(JSON.stringify(s.state)).villages[0].defeated);
});
test('Hostile spawn: no returned native identity retains uncertain intent instead of guessing a retry',()=>{
 const s=setup();s.r.failSpawnAt=s.r.spawnCount+1;assert.throws(()=>s.api.admit(s.v,{builder:true,type:'living_villages:pillager_builder'}));
 const pending=s.v.hostileSites.pending;assert.equal(pending.creation,'uncertain');s.r.failSpawnAt=-1;
 const attempts=s.r.spawnCount;for(let n=0;n<8;n++)s.api.inspect(s.v);
 assert.equal(s.r.spawnCount,attempts);assert.equal(s.v.hostileSites.pending,pending);assert(!s.v.builderId);assert.match(pending.status,/uncertain/);
});

test('Hostile victory: environmental defeat has explicit nearby first-claim path and immutable multiplayer credit',()=>{
 const s=setup();s.api.death(s.v,'founder');s.api.broken(s.v.hostileSites.sites[0].at);
 assert.equal(s.v.hostileSites.reward.owner,null);const alice=s.r.player('Alice'),bob=s.r.player('Bob');
 bob.location={x:1000,y:64,z:0};assert.equal(s.api.claim(s.v,bob),false);assert.equal(s.api.claim(s.v,alice),true);
 bob.location={x:0,y:64,z:0};assert.equal(s.api.claim(s.v,bob),false);assert.equal(s.api.claim(s.v,alice),true);
 assert.equal(s.v.hostileSites.reward.owner,alice.id);const copy=s.reload();assert.equal(copy.hostileSites.reward.owner,alice.id);
 s.api.reward(copy);assert.match(s.api.notice(copy),/Alice/);assert.match(s.api.notice(copy),/Permanent victory!/);
});

test('Hostile integration: break event shares the tree event surface instead of shadowing it',()=>{
 const s=setup();let treeEvents=0;
 world.afterEvents.playerBreakBlock.subscribe(()=>treeEvents++);
 world.afterEvents.playerBreakBlock.subscribe(e=>s.api.broken(e.block.location,e.player));
 const at=s.v.hostileSites.sites[0].at;s.r.dimension.getBlock(at).setType('minecraft:air');
 s.r.playerBreakBlock({block:s.r.dimension.getBlock(at),dimension:s.r.dimension,player:s.r.player('breaker')});
 assert.equal(treeEvents,1);assert.equal(s.v.hostileSites.sites[0].phase,'destroyed');
});
