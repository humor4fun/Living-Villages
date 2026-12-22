import {roadPoints,validPoint} from "./roads.js";
import {LOGS,WOOL,MASONRY} from "./economy.js";
export const CARAVAN={maxActive:4,maxRecords:64,chestSlots:27,minChests:1,maxChests:5,interval:12000,shipmentMinimum:6000,maxShipment:24000,tradeBuildings:4,stepAhead:2,tailDistance:26,disperseTicks:600};
export const CREW="living_villages:caravan_crew",PACK="living_villages:caravan_llama",GUIDE="living_villages:caravan_guide";
// Positions/professions and the cargo recipe are versioned with saved convoys.
export const ROSTER=["worker","worker","trader","trader","guard","guard","farmer","blacksmith","pack","pack"];
export const memberFamily=(channel,index)=>`living_villages_caravan_${channel}_${index}`;
export const guideFamily=channel=>`living_villages_caravan_guide_${channel}`;
export const aggressorTag=channel=>`living_villages:caravan_aggressor_${channel}`;
export function seedFor(value){let h=2166136261;for(const c of value)h=Math.imul(h^c.charCodeAt(0),16777619);return h>>>0;}
export const chestCount=seed=>1+(seed%5);
export function cargoPool(palette){return [...new Set([palette.local?.timber ?? `minecraft:${palette.wood}_log`,palette.base,"minecraft:cobblestone","minecraft:coal","minecraft:wheat","minecraft:bread","minecraft:carrot","minecraft:potato","minecraft:white_wool","minecraft:iron_ingot","minecraft:leather","minecraft:paper"])];}
export function cargoSlot(r,bag,slot){if(r.version!==1)throw new Error("Unsupported cargo recipe");const n=seedFor(`${r.seed}:${bag}:${slot}`);return {type:r.pool[n%r.pool.length],amount:1+((n>>>8)%8)};}
const resourceFor=(palette,type)=>LOGS.includes(type) || type===palette.local?.timber ? "logs" : MASONRY.includes(type) || palette.costs?.[type]?.["minecraft:cobblestone"] ? "minecraft:cobblestone" : WOOL.includes(type) ? "wool" : type;
export function physicalCargoTotals(palette,stacks){const result={};for(const stack of stacks){if(!stack)continue;const type=stack.typeId,amount=stack.amount;if(typeof type!=="string" || !Number.isSafeInteger(amount) || amount<1)throw Error("Invalid physical caravan cargo");const resource=resourceFor(palette,type);const next=(result[resource] ?? 0)+amount;if(!Number.isSafeInteger(next))throw Error("Physical caravan cargo overflow");result[resource]=next;}return result;}
export function cargoTotals(r){const stacks=[];for(let bag=0;bag<r.bags.length;bag++)for(let slot=0;slot<27;slot++){const {type,amount}=cargoSlot(r,bag,slot);stacks.push({typeId:type,amount});}return physicalCargoTotals(r.palette,stacks);}
export function routePath(legs,origin){
 const result=[];let at=origin;
 for(const r of legs){if(!r?.ready || r.dirty || r.pending || ![r.from,r.to].includes(at))return;
  const points=[...roadPoints(r)];if(r.to===at)points.reverse();if(!points.length)return;
  if(result.length){let p={...result.at(-1)},end=points[0];if(Math.abs(p.x-end.x)+Math.abs(p.z-end.z)>64 || Math.abs(p.y-end.y)>12)return;
   while(p.x!==end.x || p.z!==end.z || p.y!==end.y){const dx=Math.sign(end.x-p.x),dz=dx ? 0 : Math.sign(end.z-p.z);if(!dx && !dz)return;const dy=Math.sign(end.y-p.y);p={x:p.x+dx,y:p.y+dy,z:p.z+dz};if(!validPoint(p))return;result.push(p);}
  }
  for(const p of points)if(!result.length || p.x!==result.at(-1).x || p.y!==result.at(-1).y || p.z!==result.at(-1).z)result.push(p);
  at=r.from===at ? r.to : r.from;
 }
 return result.length<=32768 ? result : undefined;
}
export function validateCaravan(r){
 const phases=["forming","travelling","delivering","delivered","wreck","lost"];
 if(!r || r.version!==1 || typeof r.id!=="string" || !/^[a-z0-9_-]{1,100}$/.test(r.id) || !Number.isInteger(r.channel) || r.channel<0 || r.channel>=CARAVAN.maxActive || !phases.includes(r.phase) || typeof r.origin!=="string" || typeof r.target!=="string" || r.origin===r.target || !Array.isArray(r.legs) || !r.legs.length || r.legs.length>24 || r.legs.some(id=>typeof id!=="string") || !Number.isSafeInteger(r.seed) || r.seed<0 || !Number.isSafeInteger(r.sequence) || r.sequence<1 || !Number.isSafeInteger(r.cursor) || r.cursor<0 || !validPoint(r.at) || !Array.isArray(r.pool) || !r.pool.length || r.pool.length>20 || r.pool.some(id=>!/^\w[\w.-]*:[\w./-]+$/.test(id)) || !Array.isArray(r.members) || r.members.length!==10 || r.members.some((m,i)=>m.role!==ROSTER[i] || typeof m.dead!=="boolean") || !Array.isArray(r.bags) || r.bags.length<1 || r.bags.length>5 || r.bags.some(b=>!Number.isInteger(b.filled) || b.filled<0 || b.filled>27 || typeof b.published!=="boolean" || b.spot && !validPoint(b.spot)))throw new Error("Invalid caravan record");
 if(!r.palette || typeof r.palette.wood!=="string" || !Number.isSafeInteger(r.started) || r.started<0 || typeof r.cleaned!=="boolean" || typeof r.supply!=="boolean")throw new Error("Invalid caravan metadata");
 if(typeof r.raider!=="boolean" || !r.guide || !Array.isArray(r.attackers) || r.attackers.length>32 || r.attackers.some(a=>typeof a.id!=="string" || !Number.isSafeInteger(a.until) || a.until<0))throw new Error("Invalid caravan actors");
 return r;
}
