import test from "node:test";
import assert from "node:assert/strict";
import {createAutonomy,AUTONOMY} from "../packs/living_villages_bp/scripts/autonomy.js";
import {createVillage,nextProject,ready,remainingCredit,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
const fresh=()=>({...createVillage({x:0,y:64,z:0}),initialized:true,initialTarget:0,project:{id:"cottage",variant:"gable",decorVersion:1}});
test("Away development: first observation migrates old saves without granting pre-installation history",()=>{
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,9999999,{away:true});assert.equal(v.autonomy.lastTick,9999999);assert.equal(v.autonomy.awayTicks,undefined);assert.deepEqual(v.donations,{});
 const r=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];createAutonomy({save(){}}).step(r,10000099,{away:true});assert.equal(r.autonomy.awayTicks,100);assert.deepEqual(r.donations,{});
});
test("Away development: saved simulation funds multiple commissions without double-spending elapsed time",()=>{
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,0);m.step(v,72000,{away:true});assert.deepEqual(v.donations,{});assert.equal(v.completed.length,0);assert.equal(v.autonomy.awayTicks,72000);
 m.step(v,72000);assert(ready(v));assert(m.catchUpDue(v));const reserve=v.autonomy.awayTicks;assert(reserve>0 && reserve<72000);
 const paid=nextProject(v);v.donations=remainingCredit(v,paid);v.completed.push({id:paid.id,variant:paid.variant,origin:{x:30,y:63,z:0}});v.project=null;m.completed(v,72000);assert.equal(v.autonomy.awayTicks,reserve);assert.equal(v.autonomy.returnWork,0);
 v.project={id:"market",variant:"row",decorVersion:1};m.step(v,72000);assert(ready(v));assert(m.catchUpDue(v));assert(v.autonomy.awayTicks<reserve);
 const before=JSON.stringify(v);m.step(v,72000);assert.equal(JSON.stringify(v),before,"Repeated surveys cannot spend the same minute again");
});
test("Away development: normal nearby production still uses a walking builder",()=>{
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,0);for(let t=100;t<=36000;t+=100)m.step(v,t);assert(ready(v));assert(!m.catchUpDue(v));assert.equal(v.autonomy.awayTicks,undefined);
});
test("Away development: eight-hour cap, backwards clocks, and an unchanged world clock are bounded",()=>{
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,1000);m.step(v,1000+AUTONOMY.maxAway*10,{away:true});assert.equal(v.autonomy.awayTicks,AUTONOMY.maxAway);
 m.step(v,1000+AUTONOMY.maxAway*20,{away:true});assert.equal(v.autonomy.awayTicks,AUTONOMY.maxAway);
 m.step(v,100,{away:true});assert.equal(v.autonomy.awayTicks,AUTONOMY.maxAway);const before=JSON.stringify(v);m.step(v,100,{away:true});assert.equal(JSON.stringify(v),before);
 assert.throws(()=>m.step(v,Infinity));assert.throws(()=>m.step(v,-1));
});
test("Away development: world reload credits a missed running-world interval and preserves exact pulse remainders",()=>{
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,0);m.step(v,100);m.step(v,6001,{away:true});
 const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0],a=createAutonomy({save(){}});a.step(restored,36001);assert(ready(restored));assert(a.catchUpDue(restored));assert(restored.autonomy.awayTicks>0);
 const once=JSON.stringify(restored.donations);a.step(restored,36001);assert.equal(JSON.stringify(restored.donations),once);
});
test("Away development: paid projects require enough away work before they can complete without a builder trip",()=>{
 const v=fresh(),m=createAutonomy({save(){}});v.donations={...nextProject(v).needs};m.step(v,0);m.step(v,100,{away:true});m.step(v,100);assert(!m.catchUpDue(v));
 m.step(v,1200,{away:true});m.step(v,1200);assert(m.catchUpDue(v));assert.equal(v.autonomy.returnWork,1200);assert.equal(v.autonomy.awayTicks,0);
});
test("Away development: paused/defeated villages and suspended live construction do not earn catch-up time",()=>{
 for(const mode of ["paused","defeated","suspended"]) {
  const v=fresh(),m=createAutonomy({save(){}});m.step(v,0);
  if(mode==="paused")v.autonomy.enabled=false;if(mode==="defeated"){v.faction="pillager";v.defeated=true;}
  m.step(v,72000,{away:true,suspended:mode==="suspended"});assert.deepEqual(v.donations,{});assert.equal(v.autonomy.awayTicks,undefined);assert(!m.catchUpDue(v));
 }
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,0);v.pending={};m.step(v,72000,{away:true});assert.equal(v.autonomy.awayTicks,72000);assert.deepEqual(v.donations,{});
});
test("Away development: blocked sites preserve backlog and require nearby retry time instead of bulk retries",()=>{
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,0);m.step(v,100);v.blocked=true;m.step(v,72000,{away:true});m.step(v,72000);assert(v.blocked);assert.equal(v.autonomy.awayTicks,71900);
 for(let t=72100;t<=77900;t+=100)m.step(v,t);assert(v.blocked);m.step(v,78000);assert(!v.blocked);assert.equal(v.autonomy.awayTicks,71900);
});
test("Away development: funding/save failures roll back checkpoints, credits and automatic selection together",()=>{
 const v=fresh();let fail=false;const m=createAutonomy({save(){if(fail)throw new Error("save");}});m.step(v,0);const before=JSON.stringify(v);
 fail=true;assert.throws(()=>m.step(v,72000,{away:true}));assert.equal(JSON.stringify(v),before);fail=false;m.step(v,72000,{away:true});
 const banked=JSON.stringify(v);fail=true;assert.throws(()=>m.step(v,72000));assert.equal(JSON.stringify(v),banked);fail=false;m.step(v,72000);assert(ready(v));
});
test("Away development: malformed ledger fields are rejected while version 0.14 progress stays readable",()=>{
 const v=fresh();v.autonomy={enabled:true,key:"cottage:gable",elapsed:1000,pulse:1000,blockedTicks:0};assert.doesNotThrow(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})));
 for(const [field,value] of [["lastTick",-1],["lastTick",Number.MAX_SAFE_INTEGER+1],["awayTicks",0.5],["awayTicks",AUTONOMY.maxAway+1],["returnWork",Infinity],["returnWork",-1]]){const bad=structuredClone(v);bad.autonomy[field]=value;assert.throws(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[bad]})),field);}
});

test("Away development: changing a commission cannot reuse the previous building's worked time",()=>{
 const v=fresh(),m=createAutonomy({save(){}});m.step(v,0);m.step(v,36000,{away:true});m.step(v,36000);assert(m.catchUpDue(v));assert.equal(v.autonomy.awayTicks,0);
 v.project={id:"market",variant:"row",decorVersion:1};v.donations={...nextProject(v).needs};assert(!m.catchUpDue(v));m.step(v,36100);assert(!m.catchUpDue(v));
});
