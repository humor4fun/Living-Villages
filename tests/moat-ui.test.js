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

// New public controls leave the old migration preview intact. Awaited choices
// must call the coordinator again; displayed prices are never payment permits.
import {showMoatControls} from '../packs/living_villages_bp/scripts/moat-controls.js';
function controls(selection,values){
 const f=context(),calls=[],village={id:'original-village'};f.player.location={x:0,y:81,z:0};let shows=0;
 class ActionFormData extends f.ActionFormData {show(player){super.show(player);return Promise.resolve(shows++===0?{selection}:{canceled:true});}}
 class ModalFormData {title(){return this;}textField(){return this;}show(){return Promise.resolve({formValues:values});}}
 const report={claim:f.building.moatClaim,costs:{dry:0,water:2,lava:2},supplies:{water:{available:2},lava:{available:0}},problems:['10, 81, 0: Load this basin cell'],paidAvailable:false};
 const requests={inspect(...args){calls.push(['inspect',...args]);return report;},request(...args){calls.push(['request',...args]);return {reason:'Refused before payment: zero supplies changed'};},approveCollector(...args){calls.push(['approve',...args]);return {reason:'Live consent only'};},forgetCollector(...args){calls.push(['forget',...args]);return {reason:'Approval removed, no items changed'};}};
 return {...f,ActionFormData,ModalFormData,requests,calls,village,report};
}
for(const [selection,mode] of [[0,'dry'],[1,'water'],[2,'lava']])test(`Public UI ${mode} revalidates a real request and displays its no-payment outcome`,async()=>{
 const f=controls(selection);await showMoatControls(f);assert.deepEqual(f.calls[1],['request',f.player,f.village.id,f.building,mode]);
 assert.match(f.screens[0].text,/Water: 2 filled water buckets/);assert.match(f.screens[0].text,/Lava: 2 filled lava buckets/);assert.match(f.screens[0].text,/10, 81, 0: Load/);assert.match(f.screens[0].text,/Paid filling remains unavailable/);assert.match(f.screens[1].text,/zero supplies changed/);
});
test('Refund consent UI passes only explicit integer coordinates and current player/building, never native payment booleans',async()=>{
 const f=controls(3,['-10','80','2']);await showMoatControls(f);assert.deepEqual(f.calls[1],['approve',f.player,f.village.id,f.building,{x:-10,y:80,z:2}]);
 const bad=controls(3,['0','80.5','2']);await showMoatControls(bad);assert.equal(bad.calls.length,1);assert.match(bad.screens[1].text,/whole refund-store coordinates/);
});
test('Public UI reports a stale async selection without granting payment and keeps forget separate from refunds',async()=>{
 const f=controls(1);f.requests.request=()=>{throw Error('Original building changed while form was open');};await showMoatControls(f);assert.match(f.screens[1].text,/building changed/);
 const forget=controls(4);await showMoatControls(forget);assert.equal(forget.calls[1][0],'forget');
 const close=controls(5);await showMoatControls(close);assert.equal(close.calls.length,1);assert.equal(close.screens.length,1);
});
