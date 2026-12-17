import test from 'node:test';
import assert from 'node:assert/strict';
import {surveyMoatVessels,stageMoatVessels} from '../packs/living_villages_bp/scripts/moat-vessels.js';
const opaque=Symbol('native opaque component');
class Native {
 constructor(type,id){this.typeId=type;this.id=id;this.amount=1;this.maxAmount=1;this.weight=64;this[opaque]={component:id};}
 clone(){const clone=new Native(this.typeId,this.id);clone[opaque]={...this[opaque]};return clone;}
 toJSON(){throw Error('Native item must never be serialized');}
}
const supply=mode=>({size:4,isValid:true,items:[new Native(`minecraft:${mode}_bucket`,'a'),new Native(`minecraft:${mode}_bucket`,'b'),new Native('minecraft:bucket','empty')],getItem(i){return this.items[i];}});
function storage(capacity=64){const items=[];return {getComponent(){return {container:{size:64,isValid:true,getItem:i=>items[i],addItem(item){if(item.weight>capacity||items.length)return item;items.push(item.clone());}}};}};}
for(const mode of ['water','lava'])for(const cells of [1,20,21,40])test(`Native per-vessel staging ${mode}/${cells} preserves opaque metadata and source`,()=>{
 const source=supply(mode),before=source.items.slice();let allocated=0;
 const staged=stageMoatVessels(source,mode,cells,()=>{allocated++;return storage();});
 const expected=mode==='water'?2:Math.ceil(cells/20);assert.equal(allocated,expected);assert.equal(staged.cost,expected);
 assert.deepEqual(source.items,before);assert.equal(source.items[2].typeId,'minecraft:bucket');
 for(const {storage:wrapper,slot,sourceSlot} of staged.vessels){const retained=wrapper.getComponent('minecraft:inventory').container.getItem(slot);assert.deepEqual(retained[opaque],source.items[sourceSlot][opaque]);assert.notEqual(retained,source.items[sourceSlot]);}
});
test('Dry never allocates a vessel; capacity/shortage/reentrant source changes never debit',()=>{
 const source=supply('water');assert.equal(stageMoatVessels(source,'dry',40,()=>assert.fail()).vessels.length,0);
 assert.equal(stageMoatVessels(undefined,'dry',40,()=>assert.fail()).vessels.length,0);
 assert.throws(()=>stageMoatVessels(source,'water',40,()=>storage(63)),/does not fit/);assert.equal(source.items.length,3);
 source.items[1]=undefined;assert.equal(surveyMoatVessels(source,'water',40).shortage,1);
 assert.throws(()=>stageMoatVessels(source,'water',40,()=>storage()),/found 1/);
 const changing=supply('water'),read=changing.getItem;let calls=0;changing.getItem=function(i){if(++calls===5)this.items[0]=new Native('minecraft:stone','foreign');return read.call(this,i);};
 assert.throws(()=>stageMoatVessels(changing,'water',40,()=>storage()),/changed/);assert.equal(changing.items[0].typeId,'minecraft:stone');
});
test('Each native storage must be private/empty; a shared full bundle cannot hold two buckets',()=>{
 const source=supply('water'),one=storage();assert.throws(()=>stageMoatVessels(source,'water',40,()=>one),/start empty/);
 assert.throws(()=>stageMoatVessels(source,'water',40,()=>({})),/unavailable/);
 assert.equal(source.items[0].id,'a');assert.equal(source.items[1].id,'b');
});
