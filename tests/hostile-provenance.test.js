// Regression cases replace the earlier independent-image countermodels. These
// model engine-representable retention/dismantling, not observed Bedrock crashes.
import test from 'node:test';
import assert from 'node:assert/strict';
import {createHostileSites,VICTORY,SPAWN_SITE} from '../packs/living_villages_bp/scripts/hostile-sites.js';
import {HOSTILE_MARKER,MARKER_META} from '../packs/living_villages_bp/scripts/hostile-markers.js';
import {createVillage,SCHEMA} from '../packs/living_villages_bp/scripts/domain.js';
import {resetRuntime,world,permutation} from './fixtures.mjs';
function harness({active=false}={}){
 const r=resetRuntime(),v=createVillage({x:0,y:64,z:0});v.faction='pillager';v.founders=['founder'];
 let state={schema:SCHEMA,villages:[v]},image,fail=false;
 const save=()=>{if(fail)throw Error('Reservation write failed');image=JSON.stringify(state);};
 const api=createHostileSites({world,BlockPermutation:{resolve:permutation},save,getVillages:()=>state.villages});
 api.inspect(v);const p=r.player('winner');if(!active){api.death(v,'founder',p);api.broken(v.hostileSites.sites[0].at,p);}
 return {r,v,api,state,save,fail:x=>fail=x,restore:()=>{state=JSON.parse(image);return state.villages[0];}};
}
const rewards=r=>r.entities.filter(e=>e.isValid&&e.typeId===HOSTILE_MARKER&&JSON.parse(e.getDynamicProperty(MARKER_META)??'null')?.kind==='reward');
test('Reward provenance: reservation failure before publish then live foreign lookalike is preserved, never adopted',()=>{
 const h=harness();h.fail(true);assert.throws(()=>h.api.reward(h.v));const at=h.v.hostileSites.reward.at;
 const foreign=h.r.dimension.getBlock(at);foreign.setPermutation(permutation(VICTORY,{'living_villages:identity':h.v.hostileSites.slot%16,'living_villages:identity_high':Math.floor(h.v.hostileSites.slot/16)}));
 h.fail(false);for(let n=0;n<4;n++)h.api.reward(h.v);
 assert.equal(foreign.typeId,VICTORY);assert.equal(rewards(h.r).length,1);
 assert.notDeepEqual(h.v.hostileSites.reward.at,at);assert.match(rewards(h.r)[0].nameTag,/Permanent victory!/);
});
test('Reward retention: same native identity recovers unpublished town state and retired tombstone prevents a second statue',()=>{
 const h=harness();h.api.reward(h.v);const own=rewards(h.r)[0];const old=JSON.parse(JSON.stringify(h.v));old.hostileSites.reward.phase='placing';
 h.state.villages[0]=old;h.api.reward(old);assert.equal(rewards(h.r).length,1);
 h.api.struck(own,h.r.players[0]);h.api.reward(old);h.api.reward(old);
 assert.equal(rewards(h.r).length,1);assert.equal(own.getProperty('living_villages:retired'),true);assert.equal(own.nameTag,'');
 assert.equal(old.hostileSites.reward.phase,'placed');
});
test('Reward identity: another settlement native marker and a foreign inventory cannot become this award',()=>{
 const h=harness();const at={x:0,y:64,z:3};const chest=h.r.dimension.getBlock(at);chest.setType('minecraft:chest');
 const inv=chest.getComponent('minecraft:inventory').container;
 const other=h.api.markers.publish({version:1,kind:'reward',id:'other',town:'other',owner:'other',name:'other',at:{x:30,y:64,z:0},inscription:'Other victory'});
 h.api.reward(h.v);assert.equal(rewards(h.r).length,2);assert.equal(other.nameTag,'Other victory');assert.equal(chest.getComponent('minecraft:inventory').container,inv);
});
test('Automatic inscription: one keyed native label persists through disconnect, repeat callbacks and journal reload without chat spam',()=>{
 const h=harness();h.api.reward(h.v);const own=rewards(h.r)[0],text=own.nameTag;h.r.players=[];
 for(let n=0;n<5;n++)h.api.reward(h.v);const copy=h.restore();h.api.reward(copy);
 assert.equal(rewards(h.r).length,1);assert.equal(own.nameTag,text);assert.match(text,/Permanent victory!/);assert.equal(h.r.messages.length,0);
});
test('Site provenance: missing known native UUID cannot adopt a foreign block lookalike or prove destruction',()=>{
 const h=harness({active:true});const site=h.v.hostileSites.sites[0];
 for(const e of h.api.markers.find('site',site.id,h.v.id))e.remove();
 h.r.dimension.getBlock(site.at).setPermutation(permutation(SPAWN_SITE,{'living_villages:identity':h.v.hostileSites.slot%16,'living_villages:identity_high':Math.floor(h.v.hostileSites.slot/16)}));
 h.v.defeated=false;h.v.founders=['survivor'];h.api.inspect(h.v);
 assert.equal(site.phase,'intact');assert.equal(h.r.dimension.getBlock(site.at).typeId,SPAWN_SITE);assert.equal(h.api.markers.find('site',site.id,h.v.id).length,0);
});

test('Unattempted physical reservation retries after a pre-create save failure with one native identity',()=>{
 const h=harness();h.fail(true);assert.throws(()=>h.api.reward(h.v));assert.equal(rewards(h.r).length,0);h.fail(false);
 for(let i=0;i<4;i++)h.api.reward(h.v);
 assert.equal(rewards(h.r).length,1);assert.equal(h.v.hostileSites.reward.phase,'placed');
});

test('Unloaded physical footprint defers both placement and incomplete-placement recovery',()=>{
 const h=harness();h.fail(true);assert.throws(()=>h.api.reward(h.v));h.fail(false);const p=h.v.hostileSites.reward.at;
 h.r.unloaded=new Set([`${p.x},${p.y},${p.z}`]);for(let i=0;i<5;i++)h.api.reward(h.v);assert.equal(rewards(h.r).length,0);
 h.r.unloaded.clear();for(let i=0;i<4;i++)h.api.reward(h.v);assert.equal(rewards(h.r).length,1);
});

test('Observed death survives an initial journal write failure without a phantom living member',()=>{
 const h=harness();delete h.v.hostileSites;h.v.defeated=false;h.v.founders=['last'];h.fail(true);
 assert.throws(()=>h.api.death(h.v,'last',h.r.players[0]));assert.equal(h.v.founders.length,0);assert(h.v.hostileSites.dead.includes('last'));
 h.fail(false);h.api.inspect(h.v);assert.equal(h.v.founders.length,0);
});
