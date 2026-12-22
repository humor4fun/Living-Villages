import {resetRuntime,world,system,BlockPermutation,SignSide,stack} from './fixtures.mjs';
import {createWorkerStores} from '../packs/living_villages_bp/scripts/worker-stores.js';
import {createWorkerProduction} from '../packs/living_villages_bp/scripts/worker-production.js';
export {world,system,BlockPermutation,SignSide};
export class SupplyItem{
 constructor(typeId,amount=1){Object.assign(this,stack(typeId,amount));this.maxAmount=/_pickaxe$|_axe$|_shovel$|_hoe$|water_bucket$|milk_bucket$|^minecraft:cake$/.test(typeId)?1:/^minecraft:(egg|bucket)$/.test(typeId)?16:64;this.damage=0;this.getDynamicPropertyIds=()=>[];this.getComponent=name=>name==='minecraft:durability'&&/_pickaxe$|_axe$|_shovel$|_hoe$/.test(typeId)?{get damage(){return this.item.damage;},set damage(v){this.item.damage=v;},maxDurability:250,item:this}:undefined;this.clone=()=>{const v=new SupplyItem(typeId,this.amount);v.damage=this.damage;v.nameTag=this.nameTag;v.lore=[...this.lore];return v;};this.isStackableWith=other=>this.maxAmount>1&&other?.maxAmount>1&&other?.typeId===typeId&&other.damage===this.damage&&!this.nameTag&&!other.nameTag&&!this.lore.length&&!other.lore?.length;}
}
export function workerFixture(){
 const r=resetRuntime(),records=new Map(),actors=new Map(),v={id:'town',name:'Green Meadow Village',center:{x:0,y:64,z:0},palette:{wood:'oak'},completed:[],residents:[]};
 const read=p=>r.dimension.getBlock(p),entity=id=>actors.get(id)??world.getEntity(id),put=j=>{world.setDynamicProperty('test-worker:'+j.id,JSON.stringify(j));records.set(j.id,j);return j;};
 const stores=createWorkerStores({world,read,entity,ItemStack:SupplyItem,BlockPermutation,put,getJob:id=>records.get(id)});
 const actor=r.dimension.spawnEntity('living_villages:resident',{x:0.5,y:64,z:.5}),slots=new Map();actor.inventory={size:16,getItem:i=>slots.get(i)?.clone(),setItem(i,item){if(++r.containerWrites===r.failContainerAt)throw Error('Injected inventory failure');if(item)slots.set(i,item.clone());else slots.delete(i);}};actor.getComponent=name=>name==='minecraft:inventory'?{container:actor.inventory}:undefined;actors.set(actor.id,actor);
 const job=put({version:1,id:actor.id,village:v.id,role:'miner',index:0,task:null,pending:null});
 const api={world,system,ItemStack:SupplyItem,BlockPermutation,SignSide,read,entity,put,stores,getJob:id=>records.get(id),records,protect:()=>false,protectedAt:()=>false,trailBlocked:()=>false,go:(j,a,p)=>{a.location={x:p.x+.5,y:p.y,z:p.z+.5};return true;},surface:p=>({x:Math.floor(p.x),y:64,z:Math.floor(p.z)}),getVillages:()=>[v],supplyAddresses:j=>[{entity:j.id}],sourceAddresses:j=>[{entity:j.id}],stepBudget:()=>{},placedAt:()=>false};
 const production=createWorkerProduction(api);api.production=production;
 const give=(type,n=1,slot)=>{const i=slot??Array.from({length:16},(_,n)=>n).find(i=>!slots.has(i));actor.inventory.setItem(i,new SupplyItem(type.includes(':')?type:'minecraft:'+type,n));};
 const chest=(p,items=[])=>{read(p).setType('minecraft:chest');const c=stores.container(p);for(const [i,[id,n]] of items.entries())c.setItem(i,new SupplyItem('minecraft:'+id,n));return c;};
 return {r,records,v,read,put,stores,actor,job,api,production,give,chest,bag:{entity:job.id}};
}
