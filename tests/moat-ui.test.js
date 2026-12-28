import test from 'node:test';
import assert from 'node:assert/strict';
import {showMoatPreview} from '../packs/living_villages_bp/scripts/moat-controls.js';
function context(){
 const building={name:'Original fortress name',id:'moated_fortress',origin:{x:0,y:80,z:0},moatClaim:{version:1,id:'moat:ui',origin:{x:0,y:80,z:0},cells:Array.from({length:40},(_,x)=>({x,y:81,z:0})),fillableCount:40,migration:'legacy-uncredited',revision:0}};
 const screens=[],player={getComponent(){return {container:{size:27,isValid:true,getItem(n){return n<2?{typeId:'minecraft:water_bucket',amount:1,maxAmount:1}:undefined;}}};}};
 class ActionFormData {title(t){this.heading=t;return this;}body(t){this.text=t;return this;}button(t){(this.buttons??=[]).push(t);return this;}show(p){assert.equal(p,player);screens.push(this);return Promise.resolve({canceled:false,selection:0});}}
 return {building,screens,player,ActionFormData,read:p=>p.x===0?undefined:p.x===1?{typeId:'minecraft:water'}:p.x===2?{typeId:'minecraft:diamond_block'}:{typeId:'minecraft:air'},save(){assert.fail('Existing claim preview must not save or pay');}};
}
test('Real player preview reports exact two-water/two-forty-lava prices and actionable unloaded/foreign/player cells without charging',async()=>{
 const f=context(),before=structuredClone(f.building);await showMoatPreview(f);assert.equal(f.screens.length,1);
 const text=f.screens[0].text;assert.match(text,/Dry: free/);assert.match(text,/Water: 2 filled water buckets/);assert.match(text,/Lava: 2 filled lava buckets/);
 assert.match(text,/water 2\/2; lava 0\/2/);assert.match(text,/Load this basin cell/);assert.match(text,/Uncredited or player fluid/);assert.match(text,/Player block or fixture/);
 assert.match(text,/Legacy automatic water has no paid refund credit/);assert.match(text,/unavailable on Bedrock/);assert.deepEqual(f.building,before);
});
test('Missing native inventory is an actionable survey problem, never an invented item or false paid status',async()=>{
 const f=context();f.player.getComponent=()=>{throw Error('Original inventory unloaded');};await showMoatPreview(f);assert.match(f.screens[0].text,/Original inventory unloaded/);assert.match(f.screens[0].text,/takes no items and changes no blocks/);
});
