import test from 'node:test';
import assert from 'node:assert/strict';
import {installMoatCommands} from '../packs/living_villages_bp/scripts/moat-runtime.js';
function fixture(){
 const queued=[],calls=[],messages=[],forms=new Set(),player={id:'actual-player',isValid:true,typeId:'minecraft:player',dimension:{id:'minecraft:overworld'},location:{x:0,y:80,z:0}};
 const building={id:'moated_fortress',name:'Original fortress'},village={id:'original-village',completed:[{id:'house'},building]};let callback,paused=false;
 const system={afterEvents:{scriptEventReceive:{subscribe(fn){callback=fn;}}},run(fn){queued.push(fn);}};
 const requests={request(...args){calls.push(['request',...args]);return {reason:'No supplies changed'};},approveCollector(...args){calls.push(['approve',...args]);return {reason:'Consent only'};},forgetCollector(...args){calls.push(['forget',...args]);return {reason:'Not a refund'};}};
 installMoatCommands({system,getVillages:()=>[village],paused:()=>paused,closestVillage:vs=>vs[0],requests,forms,say:(p,t)=>messages.push([p,t])});
 return {player,building,village,forms,calls,messages,queued,requests,pause:()=>paused=true,send(message,actor=player,id='living_villages:moat'){callback({id,sourceEntity:actor,message});},async flush(){for(const fn of queued.splice(0))await fn();}};
}
test('Console/null/nonplayer actors and unrelated script events never schedule or borrow a player',async()=>{
 const f=fixture();for(const actor of [null,undefined,{typeId:'minecraft:armor_stand'}]){if(actor===undefined)f.send('',null);else f.send('',actor);}f.send('water 2',f.player,'living_villages:status');
 assert.equal(f.queued.length,0);assert.equal(f.calls.length,0);
});
test('Public command selects actual completed index and explicit endpoint; foreign payload authority is rejected',async()=>{
 const f=fixture();f.send('water 2');await f.flush();assert.deepEqual(f.calls[0],['request',f.player,f.village.id,f.building,'water']);
 f.send('collector 2 -1 80 3');await f.flush();assert.deepEqual(f.calls[1],['approve',f.player,f.village.id,f.building,{x:-1,y:80,z:3}]);
 f.send('water 2 {"owner":"another","published":true}');f.send('water 1');await f.flush();assert.equal(f.calls.length,2);assert.ok(f.messages.some(([,t])=>t.includes('only the building number')));
});
test('Queued command rechecks pause/death/hostility and always releases only its own form guard',async()=>{
 for(const change of [f=>f.pause(),f=>f.player.isValid=false,f=>f.village.faction='pillager']){const f=fixture();f.send('water 2');change(f);await f.flush();assert.equal(f.calls.length,0);assert.equal(f.forms.size,0);}
 const f=fixture();f.requests.request=()=>{throw Error('Original endpoint unloaded');};f.send('water 2');await f.flush();assert.equal(f.forms.size,0);assert.match(f.messages[0][1],/unloaded/);
 f.forms.add(f.player.id);f.send('dry 2');await f.flush();assert.ok(f.forms.has(f.player.id));
});
test('List is read-only and uses saved completed building numbers without opening paid operations',async()=>{
 const f=fixture();f.send('');await f.flush();assert.equal(f.calls.length,0);assert.match(f.messages[0][1],/2: Original fortress/);assert.match(f.messages[0][1],/paid requests take no supplies/);
});

test('Nonempty native list payload reaches the real player read-only list path without payment or consent calls',async()=>{
 for(const message of ['list','  list  ']){
  const f=fixture();f.send(message);await f.flush();assert.equal(f.calls.length,0);assert.equal(f.forms.size,0);
  assert.equal(f.messages.length,1);assert.equal(f.messages[0][0],f.player);assert.match(f.messages[0][1],/2: Original fortress/);assert.match(f.messages[0][1],/paid requests take no supplies/);
 }
});
