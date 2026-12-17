import {SupplyItem} from './worker-fixtures.mjs';
// Model the documented native ItemInventoryComponent: getItem and clone are detached
// exact copies; only replacing the outer slot publishes a changed storage item.
export class IngredientBundle extends SupplyItem{
 constructor(items=[new SupplyItem('minecraft:wheat',12)],metadata={}){
  super('minecraft:bundle',1);this.props={...metadata};this.slots=items.map(item=>item?.clone());this.maxAmount=1;
  const baseComponent=this.getComponent;
  this.getComponent=id=>id==='minecraft:inventory'?{container:{size:64,getItem:n=>this.slots[n]?.clone(),setItem:(n,item)=>{this.slots[n]=item?.clone();},addItem:item=>{
   const weight=item=>item.amount*(/minecraft:(milk_bucket|cake)$/.test(item.typeId)?64:/minecraft:(egg|bucket)$/.test(item.typeId)?4:1);
   const total=this.slots.filter(Boolean).reduce((n,item)=>n+weight(item),0);if(total+weight(item)>64)return item.clone();
   const empty=Array.from({length:64},(_,n)=>n).find(n=>!this.slots[n]);if(empty===undefined)return item.clone();this.slots[empty]=item.clone();
  }}}:baseComponent(id);
  this.getDynamicProperty=k=>this.props[k];this.getDynamicPropertyIds=()=>Object.keys(this.props);this.setDynamicProperty=(k,v)=>{this.props[k]=v;};
  this.clone=()=>{const copy=new IngredientBundle(this.slots,this.props);copy.nameTag=this.nameTag;copy.lore=[...this.lore];return copy;};
 }
}
export function nativeTotals(...inventories){
 const counts={};
 const item=s=>{if(!s)return;const inv=s.getComponent?.('minecraft:inventory')?.container;if(inv){for(let n=0;n<inv.size;n++)item(inv.getItem(n));}else counts[s.typeId]=(counts[s.typeId]??0)+s.amount;};
 for(const inv of inventories)for(let n=0;n<inv.size;n++)item(inv.getItem(n));
 return {wheat:counts['minecraft:wheat']??0,bread:counts['minecraft:bread']??0};
}
