import test from 'node:test';
import assert from 'node:assert/strict';
import {createVillage,SCHEMA} from '../packs/living_villages_bp/scripts/domain.js';
import {saveState,loadState} from '../packs/living_villages_bp/scripts/storage.js';
import {newClearing} from '../packs/living_villages_bp/scripts/construction-clearing.js';
const id='00000000-0000-4000-8000-000000000024';
function fixture(){const village=createVillage({x:0,y:64,z:0}),state={schema:SCHEMA,villages:[village]},props=new Map(),cache=new Map();return {village,state,props,cache,set:(k,v)=>props.set(k,v)};}
function order(village,count){return newClearing({id,village:village.id,binding:'frozen-design',origin:{x:0,y:63,z:0},cells:Array.from({length:count},(_,x)=>({at:{x,y:64,z:0},kind:'terrain',tool:'pickaxe',before:'minecraft:stone[states:preserve-precisely]'}))});}
test('Large clearing controls use external bounded properties beyond the old whole-village limit',()=>{
 const f=fixture();f.village.clearing=order(f.village,5000);assert(JSON.stringify(f.village.clearing).length>500000);
 saveState(f.state,f.set,f.cache);for(const value of f.props.values())if(value!==undefined)assert(Buffer.byteLength(value)<30000);
 assert.deepEqual(loadState(k=>f.props.get(k)),f.state);
 const page=[...f.props.keys()].find(k=>k.startsWith('living_villages:clearing_'));f.props.set(page,undefined);assert.throws(()=>loadState(k=>f.props.get(k)),/Missing clearing/);
});
test('Interrupted clearing-control page writes preserve the older review and retry without touching pending construction',()=>{
 const f=fixture();f.village.clearing=order(f.village,1);saveState(f.state,f.set,f.cache);const old=loadState(k=>f.props.get(k)),pending=f.village.pending;
 f.village.clearing=order(f.village,5000);let writes=0;
 assert.throws(()=>saveState(f.state,(k,v)=>{if(k.startsWith('living_villages:clearing_')&&++writes===2)throw Error('control-page interruption');f.set(k,v);},f.cache),/interruption/);
 assert.deepEqual(loadState(k=>f.props.get(k)),old);assert.equal(f.village.pending,pending);
 saveState(f.state,f.set,f.cache);assert.deepEqual(loadState(k=>f.props.get(k)),f.state);
 // This proves control serialization only, not native item/world interruption conservation.
});
