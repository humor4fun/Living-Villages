import {world,system,ItemStack} from '@minecraft/server';
import {copyPackage,recoverCopy,CLERK_BATCH} from './production/clerk-copy.js';
import {waitForBlocks} from './fixture-blocks.js';
import {clerkProbeStages} from './clerk-probe-stage.js';
import {clerkOwnedInventory} from './clerk-probe-owner.js';
const require=(ok,message)=>{if(!ok)throw Error(message);};
const metadata=item=>({type:item.typeId,amount:item.amount,name:item.nameTag,lore:item.getLore(),destroy:item.getCanDestroy(),place:item.getCanPlaceOn(),properties:item.getDynamicPropertyIds().sort().map(k=>[k,item.getDynamicProperty(k)])});
const inventory=item=>{const c=item.getComponent('minecraft:inventory')?.container;require(c&&c.size>=4,'Actual native bundle inventory unavailable');return c;};
export async function run(probe){
 await probe.case('clerk_native_book_bundle_recovery',()=>clerkProbeStages(async at=>{
  at('creating native writing bundle and ingredients');
  const id='clerk:'+probe.identity.probe_uuid,o={id,clerkText:'Actual committed receipt\nshipment:17:committed'};
  // Native API fixture inputs are deliberate; production must spend exactly these
  // real stacks. No ItemStack replacement, fake container or reconstructed payload.
  const original=new ItemStack('minecraft:bundle',1);require(original.maxAmount===1,'Bundle must be non-stackable');
  original.nameTag='Family writing bag';original.setLore(['Preserve native custody']);original.setDynamicProperty('lv_probe:unknown',id);
  const c=inventory(original);for(const [slot,type] of ['paper','book','ink_sac'].entries())c.setItem(slot,new ItemStack('minecraft:'+type,2));
  const keepsake=new ItemStack('minecraft:book',1);keepsake.nameTag='Family history';keepsake.setLore(['Never consume']);keepsake.setCanDestroy(['minecraft:stone']);keepsake.setCanPlaceOn(['minecraft:dirt']);c.setItem(3,keepsake);
  const before=metadata(original),keepsakeBefore=metadata(keepsake);
  at('production copyPackage on detached native bundle');
  const paid=copyPackage(o,original,ItemStack),inside=inventory(paid);
  at('checking unpaid and paid native contents');
  require(JSON.stringify(metadata(original))===JSON.stringify(before),'Original outer metadata changed');
  for(let n=0;n<3;n++){require(c.getItem(n).amount===2,'Original supplies changed');require(inside.getItem(n).amount===1,'Wrong real supply debit');}
  require(JSON.stringify(metadata(inside.getItem(3)))===JSON.stringify(keepsakeBefore),'Remaining native book metadata changed');
  require(paid.getDynamicProperty(CLERK_BATCH)===id&&paid.getDynamicProperty('lv_probe:unknown')===id,'Outer bundle authority/metadata missing');
  require(paid.nameTag===original.nameTag&&JSON.stringify(paid.getLore())===JSON.stringify(original.getLore()),'Outer name/lore changed');
  const books=[];for(let n=0;n<inside.size;n++){const item=inside.getItem(n);if(item?.nameTag==='Town Clerk ledger copy')books.push(item);}
  require(books.length===1,'Expected exactly one native copy book');const book=books[0];
  require(book.typeId==='minecraft:book'&&book.amount===1&&book.getLore()[0]===id&&book.getLore().includes('shipment:17:committed'),'Native book type/name/lore mismatch');
  require(book.getDynamicPropertyIds().length===0,'Inner book must not carry dynamic authority');
  const expectedInside=Array.from({length:inside.size},(_,n)=>{const item=inside.getItem(n);return item?metadata(item):null;});
  at('loading complete native recovery floor');
  const dimension=world.getDimension('overworld'),wait=()=>new Promise(r=>system.runTimeout(r,10));
  dimension.runCommand('tickingarea add circle 8 80 8 1 lv_probe_fixture true');
  const positions=[];for(let x=7;x<=9;x++)for(let z=7;z<=9;z++)positions.push({x,y:79,z});
  for(const {block} of await waitForBlocks(dimension,positions,wait))block.setType('minecraft:stone');
  at('creating native recovery entity inventories');
  const source=dimension.spawnEntity('minecraft:chest_minecart',{x:8,y:80,z:8}),destination=dimension.spawnEntity('minecraft:chest_minecart',{x:9,y:80,z:8});
  const from=source.getComponent('minecraft:inventory')?.container,to=destination.getComponent('minecraft:inventory')?.container;
  require(from&&to&&typeof from.moveItem==='function','Native recovery inventories/move unavailable');
  at('publishing paid bundle to native source');from.setItem(0,paid);
  at('filling native output inventory');
  for(let n=0;n<to.size;n++)to.setItem(n,new ItemStack('minecraft:stone',64));
  at('production recoverCopy against full native output');
  let blocked=false;try{recoverCopy(o,{from,to});}catch(e){if(!String(e).includes('Clear one output slot'))throw e;blocked=true;}
  at('reading retained paid source and clearing output slot');
  require(blocked&&from.getItem(0).getDynamicProperty(CLERK_BATCH)===id,'Full output lost paid custody');to.setItem(0,undefined);
  at('production recoverCopy native handoff');
  require(recoverCopy(o,{from,to}).state==='completed'&&!from.getItem(0),'Native move did not complete');
  at('reading delivered outer native metadata');
  const delivered=metadata(to.getItem(0));
  at('production completed recovery replay');for(let n=0;n<5;n++)require(recoverCopy(o,{from,to}).state==='completed','Duplicate recovery failed');
  require(JSON.stringify(metadata(to.getItem(0)))===JSON.stringify(delivered),'Recovery changed outer native metadata');
  at('reading delivered bundle inventory and remaining metadata');
  const deliveredBundle=to.getItem(0);
  const held=clerkOwnedInventory(deliveredBundle),actual=held.container;
  require(JSON.stringify(metadata(actual.getItem(3)))===JSON.stringify(keepsakeBefore),'Moved native contents changed');
  require(JSON.stringify(Array.from({length:actual.size},(_,n)=>{const item=actual.getItem(n);return item?metadata(item):null;}))===JSON.stringify(expectedInside),'Moved supplies or copy metadata changed');
  let copies=0;for(let n=0;n<actual.size;n++)if(actual.getItem(n)?.nameTag==='Town Clerk ledger copy')copies++;
  require(copies===1,'Duplicate recovery copied the book');
  // Use the retained owner after the final borrowed-container read, keeping
  // both parent objects live throughout keepsake, quantity and copy checks.
  require(JSON.stringify(metadata(held.item))===JSON.stringify(delivered),'Retained native owner metadata changed');
  at('collection and production missing-package recovery');to.setItem(0,undefined);require(recoverCopy(o,{from,to}).state==='cancelled'&&!from.getItem(0)&&!to.getItem(0),'Collected bundle was replaced');
  return {book:metadata(book),outer:delivered,remainingBook:keepsakeBefore,scope:'actual production copyPackage/recoverCopy and native book/bundle/inventory; no restart or full Clerk qualification'};
 }));
}
