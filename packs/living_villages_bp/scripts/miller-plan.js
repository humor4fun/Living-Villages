// Version-one processing contracts: no trade credits or virtual food.
export const FLOUR='living_villages:flour';
export const PROCESSING=Object.freeze({
 baker_bread:{input:'minecraft:wheat',count:3,output:'minecraft:bread',yield:1,role:'baker'},
 baker_flour:{input:FLOUR,count:3,output:'minecraft:bread',yield:1,role:'baker'},
 miller_flour:{input:'minecraft:wheat',count:3,output:FLOUR,yield:3,role:'miller'}
});
export function millerPolicy(o={}){
 const p={seedReserve:o.seedReserve??16,grainReserve:o.grainReserve??16,flourTarget:o.flourTarget??64};
 for(const n of Object.values(p))if(!Number.isInteger(n)||n<0||n>3456)throw Error('Miller reserves/target must be whole counts from 0 to 3456');
 return p;
}
export function millingReady(counts,o){
 const p=millerPolicy(o);
 if((counts['minecraft:wheat_seeds']??0)<p.seedReserve)throw Error('Seed shortage: retain '+p.seedReserve+' wheat seeds in the grain store');
 if((counts['minecraft:wheat']??0)-3<p.grainReserve)throw Error('Grain shortage: retain '+p.grainReserve+' emergency wheat after a whole three-wheat batch');
 if((counts[FLOUR]??0)+3>p.flourTarget)throw Error('Flour target reached or less than one whole batch needed');
 return p;
}
// Count actual plain native items, including reusable ingredient bundles. Never
// count order JSON, shop balances or recursively nested arbitrary private storage.
export function processingStock(inventories,ItemStack,plain){
 const counts={};let reads=0;
 function add(item,bundles){if(++reads>4096)throw Error('Native stock survey budget exceeded; simplify linked ingredient bundles');if(!item)return;
  if(bundles&&(item.typeId==='minecraft:bundle'||item.typeId.endsWith('_bundle'))){const inv=item.getComponent('minecraft:inventory')?.container;if(inv)for(let i=0;i<inv.size;i++)add(inv.getItem(i),false);return;}
  try{const p=plain(item,ItemStack);if(p)counts[p.typeId]=(counts[p.typeId]??0)+p.amount;}catch{/* Native keepsakes stay private. */}
 }
 for(const inv of inventories)for(let i=0;i<inv.size;i++)add(inv.getItem(i),true);
 return counts;
}
