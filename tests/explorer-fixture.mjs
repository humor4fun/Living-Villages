import assert from 'node:assert/strict';
import {workerFixture} from './worker-fixtures.mjs';
import {nativeInventory} from './native-inventory-fixture.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {createWorkerExploration} from '../packs/living_villages_bp/scripts/worker-exploration.js';
export function expedition(){
 const s=workerFixture();s.actor.isOnGround=true;nativeInventory(s.r,s.actor.inventory,'pack');
 const spawn=s.r.dimension.spawnEntity.bind(s.r.dimension);s.r.dimension.spawnEntity=(type,at)=>{const e=spawn(type,at);if(type==='living_villages:farmer_custody')nativeInventory(s.r,e.inventory,'custody');return e;};
 const home={id:'house_garden',variant:'low',origin:{x:20,y:63,z:20}};s.v.completed=[home];const h=housingSlots([home])[0],bed={x:Math.floor(h.location.x),y:h.location.y,z:Math.floor(h.location.z)};
 s.read(bed).setType('minecraft:bed');s.read({...bed,z:bed.z+1}).setType('minecraft:bed');s.v.residents=[{id:s.job.id,kind:'custom',role:'explorer',home:{building:h.building,bed:h.bed}}];
 s.depot={x:-2,y:64,z:2};nativeInventory(s.r,s.chest(s.depot),'archive');
 const copyBook=(book)=>{const clone=book.clone.bind(book);book.maxAmount=1;book.properties={};book.getDynamicProperty=k=>book.properties[k];book.setDynamicProperty=(k,v)=>{book.properties[k]=v;};book.getDynamicPropertyIds=()=>Object.keys(book.properties);const component=book.getComponent?.bind(book);book.bookPages=[];book.getComponent=id=>id==='minecraft:book'?{get isSigned(){return false;},get pageCount(){return book.bookPages.length;},getPageContent:i=>typeof book.bookPages[i]==='string'?book.bookPages[i]:undefined,getRawPageContent:i=>typeof book.bookPages[i]==='object'?book.bookPages[i]:undefined,removePage:i=>{s.r.bookHook?.('remove',book,i);book.bookPages.splice(i,1);},setPageContent:(i,text)=>{s.r.bookHook?.('set',book,i);if(i>=50||text.length>256)throw Error('Native book limits');while(book.bookPages.length<=i)book.bookPages.push('');book.bookPages[i]=text;}}:component?.(id);book.clone=()=>{const next=copyBook(clone());next.properties={...book.properties};next.nativePages=book.nativePages;next.bookPages=JSON.parse(JSON.stringify(book.bookPages));return next;};return book;};
 const set=s.actor.inventory.setItem.bind(s.actor.inventory);s.actor.inventory.setItem=(slot,item)=>set(slot,item?.typeId==='minecraft:writable_book'&&!item.setDynamicProperty?copyBook(item):item);
 for(const [id,n] of Object.entries({iron_shovel:1,compass:1,writable_book:1,bread:9,torch:5,paper:1,ink_sac:1}))s.give(id,n);
 s.put({...s.job,role:'explorer',store:s.depot});s.exploration=createWorkerExploration({...s.api,roads:{all:()=>[]}});
 s.configure=()=>s.exploration.expeditions.configure(s.records.get(s.job.id),s.v,s.actor,'all',1);
 s.step=()=>s.exploration.expeditions.step(s.records.get(s.job.id),s.v,s.actor,100);
 s.trail=()=>s.exploration.getTrail(s.records.get(s.job.id).task.trail);s.configure();return s;
}
export function drive(s,predicate,limit=600){for(let n=0;n<limit&&!predicate();n++)s.step();assert(predicate(),'bounded fixture failed to reach expected stage');}
