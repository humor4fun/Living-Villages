import {workerKey} from './worker-catalog.js';
import {designMetadata} from './design-metadata.js';
import {workplacesFor} from './jobs.js';
export const STORE_CATEGORIES=['all','food','wood','stone','metal','equipment','other'];
export function stockCategory(id){
 const name=id.replace(/^minecraft:/,'');
 if(/flour|wheat|carrot|potato|beetroot|bread|apple|melon|pumpkin|beef|porkchop|chicken|mutton|rabbit|cod|salmon|berry|berries|sugar|egg|seed|hay_block/.test(name))return 'food';
 if(/_log$|_wood$|_planks$|_sapling$|stick$|bamboo$/.test(name))return 'wood';
 if(/stone|deepslate|granite|diorite|andesite|sand|gravel|dirt|brick/.test(name))return 'stone';
 if(/ingot$|nugget$|raw_|_ore$|diamond$|emerald$|coal$|redstone$|lapis_lazuli$/.test(name))return 'metal';
 if(/_pickaxe$|_axe$|_shovel$|_hoe$|_sword$|_helmet$|_chestplate$|_leggings$|_boots$|bow$|shield$/.test(name))return 'equipment';
 return 'other';
}
export function validateStockRules(rules){
 if(!Array.isArray(rules)||rules.length>8)throw Error('At most eight public stock rules');
 const seen=new Set();for(const r of rules){if(!r||typeof r.store!=='string'||seen.has(r.store)||!STORE_CATEGORIES.includes(r.category)||!Array.isArray(r.targets)||r.targets.length>16)throw Error('Invalid public stock rule');seen.add(r.store);const ids=new Set();for(const t of r.targets){if(!t||!/^[-\w]+:[-\w.]+$/.test(t.item)||ids.has(t.item)||!Number.isInteger(t.min)||!Number.isInteger(t.max)||t.min<0||t.max<t.min||t.max>3456)throw Error('Invalid stock target (0–3456, minimum <= maximum)');ids.add(t.item);}}return rules;
}
export function nativeCapacity(inv,item){let room=0;for(let n=0;n<inv.size;n++){const old=inv.getItem(n);if(!old)room+=item.maxAmount;else if(old.isStackableWith(item))room+=Math.max(0,Math.min(old.maxAmount,item.maxAmount)-old.amount);}return room;}
// Read physical slots, never shop abstract credits. Alias detection prevents double counting.
export function observeStock(addresses,{container,aliases},rules=[]){
 validateStockRules(rules);const result=[];
 for(const at of addresses){if(result.some(s=>aliases(s.at,at)))continue;const rule=rules.find(r=>r.store===workerKey(at))??{category:'all',targets:[]},counts={};let inv,error;
  try{inv=container(at);for(let slot=0;slot<inv.size;slot++){const s=inv.getItem(slot);if(s)counts[s.typeId]=(counts[s.typeId]??0)+s.amount;}}catch(e){error=String(e.message??e);}
  result.push({at,rule,counts,inv,error,orders:rule.targets.map(t=>({...t,observed:error?null:counts[t.item]??0,shortage:error?null:Math.max(0,t.min-(counts[t.item]??0)),surplus:error?null:Math.max(0,(counts[t.item]??0)-t.max)}))});
 }return result;
}
// Whole stacks only: leave a stack in its real source when a target or capacity
// cannot accept all of it. Native transferItem performs metadata-compatible merges.
export function nextStockMove(report,aliases){
 for(const destination of report.filter(s=>s.public&&!s.error))for(const source of report.filter(s=>!s.error&&!aliases(s.at,destination.at)))for(let slot=0;slot<source.inv.size;slot++){
  const item=source.inv.getItem(slot);if(!item)continue;
  if(destination.rule.category!=='all'&&stockCategory(item.typeId)!==destination.rule.category)continue;
  const target=destination.rule.targets.find(t=>t.item===item.typeId),own=source.rule.targets.find(t=>t.item===item.typeId),count=destination.counts[item.typeId]??0;
  const misplaced=source.public&&source.rule.category!=='all'&&source.rule.category!==stockCategory(item.typeId);
  const shortage=target&&count<target.min;
  // Avoid oscillation: category routing only from personal/misplaced storage;
  // stock replenishment must leave the source's configured maximum reserve.
  if(!shortage&&!misplaced&&source.public)continue;
  if(target&&count+item.amount>target.max)continue;
  if(own&&(source.counts[item.typeId]??0)-item.amount<own.max)continue;
  if(nativeCapacity(destination.inv,item)<item.amount)continue;
  return {source:source.at,destination:destination.at,slot,item:item.typeId};
 }return null;
}
export function storekeeperStation(v,r,read,actor,near=true){
 if(!r.home||!r.work)throw Error('Storekeeper needs a reserved home and assigned granary/storehouse station');
 const home=v.completed.find(b=>b.id+':'+b.variant===r.home.building),bed=home&&designMetadata(home.id,home.variant,null,home.layoutSeed??0,home.decorVersion??0).beds[r.home.bed];
 if(!bed||read({x:home.origin.x+bed.x,y:home.origin.y+bed.y,z:home.origin.z+bed.z})?.typeId!=='minecraft:bed'||read({x:home.origin.x+bed.x,y:home.origin.y+bed.y,z:home.origin.z+bed.z+1})?.typeId!=='minecraft:bed')throw Error('Restore/load Storekeeper home bed');
 const b=v.completed.find(b=>b.id+':'+b.variant===r.work.building),slot=b&&workplacesFor(b).find(s=>s.role==='storekeeper'&&String(s.slot)===String(r.work.slot));
 if(!slot?.station)throw Error('Assign Storekeeper to a completed granary/storehouse station');
 const at={x:b.origin.x+slot.station.x,y:b.origin.y+slot.station.y,z:b.origin.z+slot.station.z};
 if(read(at)?.typeId!==slot.stationType)throw Error('Restore/load the assigned Storekeeper workstation');
 if(near&&Math.hypot(actor.location.x-at.x,actor.location.y-at.y,actor.location.z-at.z)>8)throw Error('Storekeeper must attend the assigned station within eight blocks');
 if(!actor.getComponent('minecraft:inventory')?.container)throw Error('Storekeeper native carried pack unavailable');
 return at;
}
