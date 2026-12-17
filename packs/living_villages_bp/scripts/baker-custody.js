import {PROCESSING} from './miller-plan.js';
import {workerItem} from './worker-stores.js';

// The reusable, player-supplied bundle is ONE native serialization/ownership unit.
// Never serialize its contents into order JSON or reconstruct them during recovery.
export const BAKER_BATCH='living_villages:baker_batch';
const bundle=item=>item&&(item.typeId==='minecraft:bundle'||item.typeId.endsWith('_bundle'));
function contents(item){
 const inv=bundle(item)&&item.getComponent('minecraft:inventory')?.container;
 if(!inv)throw Error('Put 3 plain wheat inside a real reusable bundle in the selected ingredient slot');
 return inv;
}
export function breadPackage(o,original,ItemStack){
 const recipe=PROCESSING[o.service??'baker_bread'];if(!recipe)throw Error('Unknown processing recipe');
 const source=contents(original);let ingredient=-1;
 for(let n=0;n<source.size;n++){
  const item=source.getItem(n);if(item?.typeId!==recipe.input)continue;
  try{if(workerItem(item,ItemStack)?.amount>=3){ingredient=n;break;}}catch{/* Player keepsakes stay untouched. */}
 }
 if(ingredient<0)throw Error(recipe.input==='minecraft:wheat'?'Bread needs 3 plain wheat in the selected ingredient bundle':'Bread needs 3 plain flour in the selected ingredient bundle');
 // Both mutations are on a detached exact native clone. The original remains paid/unpaid
 // as ONE real item until setItem atomically replaces it with this complete native package.
 const paid=original.clone(),inv=contents(paid),wheat=inv.getItem(ingredient);
 if(wheat.amount===3)inv.setItem(ingredient,undefined);
 else{wheat.amount-=3;inv.setItem(ingredient,wheat);}
 if(inv.addItem(new ItemStack(recipe.output,recipe.yield)))throw Error('Ingredient bundle needs room for one bread');
 paid.setDynamicProperty(BAKER_BATCH,o.id);
 return paid;
}
const receipt=o=>o.service===undefined||o.service==='baker_bread'?'Food receipt: 3 wheat paid; native bread bundle delivered':`Processing receipt: 3 ${PROCESSING[o.service].input} paid; ${PROCESSING[o.service].yield} ${PROCESSING[o.service].output} in native bundle`;
const token=(item,id)=>bundle(item)&&item.getDynamicProperty(BAKER_BATCH)===id;
export function recoverBread(o,{from,to,validate=()=>{}}){
 for(let n=0;n<to.size;n++)if(token(to.getItem(n),o.id))return {state:'completed',reason:receipt(o)};
 let input=-1;for(let n=0;n<from.size;n++)if(token(from.getItem(n),o.id)){input=n;break;}
 if(input<0)return {state:'cancelled',reason:'No retained batch in linked stores: ingredient bundle unspent or paid bundle taken. No debit or replay'};
 if(o.cancelRequested)return {state:'cancelled',reason:'Paid bread and unused ingredients remain in the native input bundle; no refund or replay'};
 validate();
 let output=-1;for(let n=0;n<to.size;n++)if(!to.getItem(n)){output=n;break;}
 if(output<0)throw Error('Bread bundle retained at input; clear one output slot');
 // One native whole-item transfer. A throwing call leaves the native package in one
 // participant (or a player who collected it); recovery NEVER makes another package.
 from.moveItem(input,output,to);
 return {state:'completed',reason:receipt(o)};
}
export function prepareBread({o,from,to,slot,ItemStack,ready}){
 breadPackage(o,from.getItem(o.slot),ItemStack); // Capability/recipe/capacity preflight, no live writes.
 if(typeof from.moveItem!=='function')throw Error('Native bundle handoff unavailable; ingredients untouched');
 return {reservation:{slot},commit(){
  ready();if(to.getItem(slot))throw Error('Bread output slot changed; ingredients untouched');
  const paid=breadPackage(o,from.getItem(o.slot),ItemStack);
  from.setItem(o.slot,paid); // Entire exact native package, not a partial wheat debit.
  return recoverBread(o,{from,to,validate:ready});
 }};
}
