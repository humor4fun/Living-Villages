import test from 'node:test';
import assert from 'node:assert/strict';
import {createRosterScheduler} from '../packs/living_villages_bp/scripts/roster-scheduler.js';

const towns=()=>Array.from({length:2},(_,n)=>({id:'town-'+n,residents:Array.from({length:128},(_,i)=>({id:n+':'+i}))}));
test('Roster scheduler bounds visits and alternates two full settlements without changing records',()=>{
  const villages=towns(),before=JSON.stringify(villages),schedule=createRosterScheduler(),seen=new Set();
  for(let tick=0;tick<16;tick++) {
    const batch=[...schedule(villages,16)];assert.equal(batch.length,16);
    assert.equal(batch.filter(({v})=>v.id==='town-0').length,8);
    for(const {r} of batch)seen.add(r.id);
  }
  assert.equal(seen.size,256);assert.equal(JSON.stringify(villages),before);
});
test('Roster scheduler advances only visited work after an early exhausted budget or unloaded actor',()=>{
  const villages=towns(),schedule=createRosterScheduler(),seen=new Set();
  for(let tick=0;tick<256;tick++)for(const {r} of schedule(villages,16)){seen.add(r.id);break;}
  assert.equal(seen.size,256);
});
test('Roster scheduler handles empty, resized and replaced rosters with bounded unique batches',()=>{
  const schedule=createRosterScheduler(),villages=towns();
  assert.deepEqual([...schedule([],16)],[]);villages[0].residents=[];
  assert.equal([...schedule(villages,16)].length,16);
  villages[1].residents=[{id:'last'}];assert.equal([...schedule(villages,16)].length,1);
  villages[1]={...villages[1],residents:[{id:'replacement'}]};
  assert.equal([...schedule(villages,16)][0].r.id,'replacement');
});
