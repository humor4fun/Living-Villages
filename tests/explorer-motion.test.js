import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {expedition,drive} from './explorer-fixture.mjs';
import {workerFixture} from './worker-fixtures.mjs';
import {createWorkerExploration} from '../packs/living_villages_bp/scripts/worker-exploration.js';
import {createWorkerNavigation} from '../packs/living_villages_bp/scripts/worker-navigation.js';
import {explorerArrived,explorerOccupies,explorerFeet,SURVEY_ARRIVAL_RADIUS,SURVEY_STOP_DISTANCE,surveyNavigationEvent} from '../packs/living_villages_bp/scripts/explorer-motion.js';
import {WORKER} from '../packs/living_villages_bp/scripts/worker-catalog.js';
const definition=name=>JSON.parse(fs.readFileSync(`packs/living_villages_bp/entities/${name}.json`))['minecraft:entity'];
test('Explorer exact adjacent-foot-cell counterexample never certifies a pending step, even when go reports success',()=>{
 const s=expedition();drive(s,()=>!!s.trail().survey.pending);s.actor.location={x:.9,y:64,z:.5};const before=s.trail().points.length,counts=s.stores.counts([s.bag]);assert.equal(explorerArrived(s.actor,{x:1,y:64,z:0},s.read),false);
 const e=createWorkerExploration({...s.api,go:()=>true,roads:{all:()=>[]}});e.init();e.expeditions.step(s.records.get(s.job.id),s.v,s.actor,100);assert.equal(e.getTrail(s.trail().id).points.length,before);assert.equal(Math.floor(s.actor.location.x),0);assert.deepEqual(s.stores.counts([s.bag]),counts);
});
test('Explorer arrival requires supported grounded feet, including vertical changes and lowered native paths',()=>{
 const s=expedition(),p={x:1,y:65,z:0};s.read({x:1,y:64,z:0}).setType('minecraft:stone');
 for(const [at,ground,expected] of [[{x:1.5,y:64.99,z:.5},true,false],[{x:1.5,y:65,z:.5},false,false],[{x:1.5,y:65,z:.5},true,true]]){s.actor.location=at;s.actor.isOnGround=ground;assert.equal(explorerArrived(s.actor,p,s.read),expected);}
 s.read({x:1,y:65,z:0}).setType('minecraft:stone');assert.equal(explorerArrived(s.actor,p,s.read),false);s.read({x:1,y:65,z:0}).setType('minecraft:air');s.r.unloaded=new Set(['1,64,0']);assert.equal(explorerArrived(s.actor,p,s.read),false);s.r.unloaded.clear();
 s.read({x:1,y:64,z:0}).setType('minecraft:air');s.read({x:1,y:63,z:0}).setType('minecraft:grass_path');s.actor.location={x:1.5,y:63+15/16,z:.5};assert.deepEqual(explorerFeet(s.actor,s.read),{x:1,y:64,z:0});assert.equal(explorerArrived(s.actor,{x:1,y:64,z:0},s.read),true);s.actor.location.y=64.2;assert.equal(explorerOccupies(s.actor,{x:1,y:64,z:0},s.read),false);
});
test('Production survey follow components stop inside certification radius; normal movement and all release transitions remain intact',()=>{
 for(const name of ['resident','pillager_resident']){const d=definition(name);for(let i=0;i<WORKER.active;i++){const regular='living_villages:worker_nav_'+i,precise=surveyNavigationEvent(i),goal=d.component_groups[precise]['minecraft:behavior.follow_mob'];assert.equal(goal.stop_distance,SURVEY_STOP_DISTANCE);assert(goal.stop_distance<SURVEY_ARRIVAL_RADIUS&&SURVEY_ARRIVAL_RADIUS<.5);assert.equal(d.component_groups[regular]['minecraft:behavior.follow_mob'].stop_distance,1);assert.equal(goal.filters.value,'living_villages_worker_guide_'+i);for(const event of [regular,precise,'living_villages:worker_stop','living_villages:home','living_villages:gather','living_villages:work'])assert(d.events[event].remove.component_groups.includes(precise));}}
 assert.equal(definition('worker_guide').components['minecraft:collision_box'].width,0);
});
test('Production navigation requests alone do not move or certify; explicit component model exposes old stop1 deadlock and new final approach',()=>{
 for(const stop of [1,SURVEY_STOP_DISTANCE]){const s=expedition();drive(s,()=>!!s.trail().survey.pending);const nav=createWorkerNavigation(s.api),e=createWorkerExploration({...s.api,go:nav.go,stopTravel:nav.release,roads:{all:()=>[]}});e.init();let tick=100;const advance=()=>e.expeditions.step(s.records.get(s.job.id),s.v,s.actor,tick++);
  const before={...s.actor.location};advance();assert.deepEqual(s.actor.location,before);assert.equal(e.getTrail(s.trail().id).points.length,1);assert(s.actor.events.includes(surveyNavigationEvent(0)));
  // A deliberately explicit follow model, not an engine pass or a go() teleport.
  for(let n=0;n<24&&e.getTrail(s.trail().id).points.length===1;n++){const guide=s.r.entities.find(a=>a.typeId==='living_villages:worker_guide'&&a.isValid);if(guide){const dx=guide.location.x-s.actor.location.x;if(Math.abs(dx)>stop)s.actor.location.x+=Math.sign(dx)*Math.min(.08,Math.abs(dx)-stop);}advance();}
  assert.equal(e.getTrail(s.trail().id).points.length,stop===1?1:2);if(stop===1)assert.equal(s.actor.location.x,.5);else assert(Math.floor(s.actor.location.x)===1);nav.clean(new Set());
 }
});
test('Survey guide turns without moving the worker; blocked and unloaded pending targets stop and retain unknown evidence and costs',()=>{
 const s=workerFixture();s.actor.isOnGround=true;const nav=createWorkerNavigation(s.api),job={...s.job,surveyActive:true};nav.go(job,s.actor,{x:1,y:64,z:0},100);nav.go(job,s.actor,{x:0,y:64,z:-1},101);const guide=s.r.entities.find(e=>e.typeId==='living_villages:worker_guide'&&e.isValid);assert.deepEqual(guide.location,{x:.5,y:64,z:-.5});assert.deepEqual(s.actor.location,{x:.5,y:64,z:.5});nav.release(job.id);
 for(const state of ['blocked','unknown']){const e=expedition();drive(e,()=>!!e.trail().survey.pending);const counts=e.stores.counts([e.bag]);if(state==='blocked')e.read({x:1,y:63,z:0}).setType('minecraft:air');else e.r.unloaded=new Set(['1,64,0']);e.step();assert.equal(e.trail().points.length,1);assert.equal(e.trail().survey.segments.at(-1).state,state);assert.deepEqual(e.stores.counts([e.bag]),counts);assert(e.actor.events.includes('living_villages:worker_stop'));}
});
test('Survey stuck or newly protected navigation releases the production guide without changing worker position',()=>{
 const s=workerFixture();s.actor.isOnGround=true;const nav=createWorkerNavigation(s.api),job={...s.job,surveyActive:true},target={x:1,y:64,z:0};nav.go(job,s.actor,target,100);assert.throws(()=>nav.go(s.records.get(job.id),s.actor,target,101+WORKER.stuckTicks),/cannot reach/);assert.equal(s.r.entities.filter(e=>e.typeId==='living_villages:worker_guide'&&e.isValid).length,0);assert.deepEqual(s.actor.location,{x:.5,y:64,z:.5});
 let blocked=false;const guarded=createWorkerNavigation({...s.api,protectedAt:()=>blocked});guarded.go(job,s.actor,target,200);blocked=true;assert.throws(()=>guarded.go(job,s.actor,target,201),/blocked or unloaded/);assert.equal(s.r.entities.filter(e=>e.typeId==='living_villages:worker_guide'&&e.isValid).length,0);
});
