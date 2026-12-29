import {buildingMoatClaim} from './moat-controls.js';
import {moatCost,previewMoat} from './moat-claims.js';
import {surveyMoatNativePackages} from './moat-native-payments.js';
import {hostile,builderType} from './factions.js';

// These are outstanding production requirements, not switches that a command,
// saved JSON boolean, live inventory readback or `save query` can turn on.
export const BEDROCK_MOAT_PENDING=Object.freeze([
 'checked-source-world-collector-publication',
 'external-edit-ABA-ownership',
 'native-flow-containment'
]);
const validPoint=p=>p&&[p.x,p.y,p.z].every(Number.isFinite);
const storePoint=p=>validPoint(p)&&[p.x,p.y,p.z].every(Number.isSafeInteger);
const distance=(a,b)=>(a.x-b.x)**2+(a.y-b.y)**2+(a.z-b.z)**2;
const standing=[[1,0],[-1,0],[0,1],[0,-1]];
function sourceInventory(player){
 const c=player.getComponent('minecraft:inventory')?.container;
 if(!c||c.isValid!==true||!Number.isSafeInteger(c.size)||c.size<1||c.size>256)throw Error('Load your original player inventory; supplies stay with you');
 return c;
}
function snapshot(read,p){const b=read(p);return b?{type:b.typeId}:undefined;}

/** Real public caller boundary. Approvals are one-use LIVE consent for this
 * player and endpoint, never paid/durable ownership or chest property rights.
 * Reload invalidates them without locking a chest or inventing a refund.
 * This stage imports only the READ-ONLY half of native payment operations.
 */
export function createMoatRequests({getVillages,read,entity,now,paused=()=>false}){
 const grants=new Map(),busy=new Set();
 function context(player,villageId,building){
  if(paused())throw Error('Village scripts are paused; no moat supplies changed');
  if(player?.typeId!=='minecraft:player'||player.isValid!==true||typeof player.id!=='string'||
    entity(player.id)!==player||player.dimension?.id!=='minecraft:overworld'||!validPoint(player.location))
   throw Error('Open moat controls as the current player in the Overworld');
  const village=getVillages()?.find(v=>v.id===villageId);
  if(!village||hostile(village)||village.defeated||!village.completed?.includes(building))throw Error('Original friendly village/building changed; reopen its plaque');
  const claim=buildingMoatClaim(building);
  if(building.id!=='moated_fortress'||!claim||!storePoint(building.origin)||['x','y','z'].some(k=>claim.origin[k]!==building.origin[k]))throw Error('Original saved moat basin unavailable; preserve its layout and record');
  if(distance(player.location,claim.origin)>96**2)throw Error('Stand within 96 blocks of this original basin');
  const tick=now();if(!Number.isSafeInteger(tick)||tick<0||tick>Number.MAX_SAFE_INTEGER-1200)throw Error('Current request clock unavailable; reopen controls');
  const binding=JSON.stringify({village:village.id,id:building.id,variant:building.variant,layoutSeed:building.layoutSeed??0,decorVersion:building.decorVersion??0,claim});
  return {player,village,building,claim,tick,binding,key:village.id+'/'+claim.id};
 }
 function serial(c,fn){
  if(busy.has(c.key)||busy.has(c.player))throw Error('Another moat request is being inspected; refresh controls');
  busy.add(c.key);busy.add(c.player);try{return fn();}finally{busy.delete(c.key);busy.delete(c.player);}
 }
 function pending(c){
  // No Bedrock paid producer previously existed. Unknown/newer paid records
  // must not acquire a free dry/drain/refund interpretation from this rollout.
  if(['moatOperation','moatPayment','moatPaid'].some(k=>c.building[k]!==undefined)||c.village.moatOperations!==undefined||c.claim.operation!==undefined||c.claim.paid!==undefined)
   throw Error('Saved moat custody needs its original checked recovery adapter; preserve records and native packages');
 }
 function target(c,at){
  if(!storePoint(at)||distance(at,c.claim.origin)>96**2||distance(c.player.location,{x:at.x+.5,y:at.y+.5,z:at.z+.5})>4**2)
   throw Error('Stand within four blocks of a refund store within 96 blocks of the basin');
  const b=read(at),inv=b?.getComponent('minecraft:inventory')?.container;
  if(!b||!['minecraft:chest','minecraft:barrel'].includes(b.typeId)||!inv||inv.isValid!==true||inv.size!==27)
   throw Error('Load an intact separate single chest or barrel; double chests are not approved by these controls');
  if(inv===sourceInventory(c.player))throw Error('Choose a separate physical refund store');
  if(!standing.some(([x,z])=>{const p={x:at.x+x,y:at.y,z:at.z+z};return read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&read({...p,y:p.y-1})?.isSolid===true;}))throw Error('Refund store needs a loaded clear standing space with a solid floor');
  return {block:b,container:inv,type:b.typeId};
 }
 function approved(c){
  const a=grants.get(c.player.id);
  if(!a||a.player!==c.player||a.binding!==c.binding||c.tick<a.issued||c.tick>a.expires)throw Error('Approve your original refund store again; approvals expire or are lost on reload');
  const current=target(c,a.at);
  if(a.container.isValid!==true||current.container!==a.container||current.type!==a.type)throw Error('Refund store changed or was replaced; inspect and approve it again');
  return a;
 }
 function builder(c){
  const actor=c.village.builderId?entity(c.village.builderId):undefined;
  if(!actor||actor.isValid!==true||actor.id!==c.village.builderId||actor.typeId!==builderType(c.village)||actor.dimension?.id!=='minecraft:overworld'||!validPoint(actor.location)||distance(actor.location,c.claim.origin)>96**2)
   throw Error('Load the living assigned village builder within 96 blocks of the basin');
  if(c.village.pending)throw Error('Let the builder finish the saved construction first');
 }
 function inspectIn(c){
  pending(c);const water=moatCost('water',c.claim.fillableCount),lava=moatCost('lava',c.claim.fillableCount);
  const cells=previewMoat(c.claim,'water',p=>snapshot(read,p)),problems=cells.problems.map(p=>`${p.at.x}, ${p.at.y}, ${p.at.z}: ${p.message}`);
  let supplies,collector;
  try{const inv=sourceInventory(c.player);supplies={water:surveyMoatNativePackages(inv,'water',c.claim.fillableCount),lava:surveyMoatNativePackages(inv,'lava',c.claim.fillableCount)};}catch(error){problems.push(error.message);}
  try{builder(c);}catch(error){problems.push(error.message);}
  try{const a=approved(c);collector={at:{...a.at},expires:a.expires};}catch(error){problems.push(error.message);}
  return {claim:c.claim,costs:{dry:0,water,lava},supplies,collector,problems,pendingRequirements:[...BEDROCK_MOAT_PENDING],paidAvailable:false};
 }
 function inspect(player,villageId,building){const c=context(player,villageId,building);return serial(c,()=>inspectIn(c));}
 function approveCollector(player,villageId,building,at){
  const c=context(player,villageId,building);return serial(c,()=>{
   pending(c);const t=target(c,at);
   for(const [id,g] of grants)if(g.expires<c.tick||g.player.isValid!==true)grants.delete(id);
   if(!grants.has(player.id)&&grants.size>=64)throw Error('Too many active control approvals; wait for an approval to expire');
   grants.set(player.id,{player,binding:c.binding,at:Object.freeze({...at}),container:t.container,type:t.type,issued:c.tick,expires:c.tick+1200});
   return {state:'live-consent-only',at:{...at},expires:c.tick+1200,reason:'Refund endpoint approved for this player/request only. It stays freely accessible. This is not paid custody or a saved ownership proof.'};
  });
 }
 function forgetCollector(player,villageId,building){const c=context(player,villageId,building);return serial(c,()=>{const old=grants.get(player.id);if(old?.player===player)grants.delete(player.id);return {state:'approval-forgotten',reason:'Your live refund approval was removed; no items, pending records or blocks changed.'};});}
 function request(player,villageId,building,mode){
  if(!['dry','water','lava'].includes(mode))throw Error('Choose dry, water or lava; caller-supplied costs/proofs are not accepted');
  const c=context(player,villageId,building);return serial(c,()=>{
   pending(c);
   if(mode==='dry')return {state:'unpaid-dry-noop',mode,cost:0,refund:0,reason:'Dry is free. No managed paid fill exists in this adapter; player and legacy fluid are untouched. No buckets are charged or refunded.'};
   const cost=moatCost(mode,c.claim.fillableCount);builder(c);const a=approved(c);
   const survey=surveyMoatNativePackages(sourceInventory(player),mode,c.claim.fillableCount);
   if(survey.shortage)throw Error(`Keep ${cost} original filled ${mode} buckets, one in each reusable native bundle, in your inventory; found ${survey.available} eligible packages. No supplies changed.`);
   let empty=0;for(let n=0;n<a.container.size;n++)if(!a.container.getItem(n))empty++;
   if(empty<cost)throw Error(`Your refund store needs ${cost} empty package slots; no supplies changed.`);
   const cells=previewMoat(c.claim,mode,p=>snapshot(read,p));
   if(cells.problems.length)throw Error(cells.problems.slice(0,6).map(p=>`${p.at.x}, ${p.at.y}, ${p.at.z}: ${p.message}`).join('\n'));
   // The consent is one-use, even if capabilities refuse. No payment permit,
   // phase, serial number or native payload is issued before this boundary.
   grants.delete(player.id);
   return {state:'refused-before-payment',mode,cost,charged:0,refund:0,pendingRequirements:[...BEDROCK_MOAT_PENDING],reason:'Paid moat filling is unavailable in this build. Your original filled vessels stay in your inventory; no refund is due. No blocks or supplies changed.'};
  });
 }
 return {inspect,approveCollector,forgetCollector,request};
}

export function parseMoatCommand(raw){
 if(typeof raw!=='string'||raw.length>160)throw Error('Moat command is too long');
 // Native /scriptevent requires a nonempty message. Keep the internal empty
 // message compatible while giving real player commands an explicit list alias.
 const words=raw.trim().split(/\s+/);if(words.length===1&&['','list'].includes(words[0]))return {action:'list'};
 const [action,number,...rest]=words;
 if(!['preview','dry','water','lava','collector','clear'].includes(action)||!/^\d+$/.test(number??'')||Number(number)<1||!Number.isSafeInteger(Number(number)))throw Error('Use moat list, moat preview|dry|water|lava|clear N, or moat collector N X Y Z');
 if(action==='collector'){
  if(rest.length!==3||rest.some(v=>! /^-?\d+$/.test(v)))throw Error('Refund coordinates must be three whole numbers');
  const [x,y,z]=rest.map(Number);if(!storePoint({x,y,z}))throw Error('Refund coordinates are out of range');return {action,index:Number(number),at:{x,y,z}};
 }
 if(rest.length)throw Error('This moat action accepts only the building number');
 return {action,index:Number(number)};
}
