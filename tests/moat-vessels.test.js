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

// The public save/world barriers are intentionally outside this primitive.
import {movePrivateMoatVessel} from '../packs/living_villages_bp/scripts/moat-native-custody.js';
function physical(items=[]){return {items,size:27,isValid:true,getItem(i){return this.items[i];},moveItem(from,to,target){
 assert.equal(target.items[to],undefined);target.items[to]=this.items[from];this.items[from]=undefined;
}};}
for(const mode of ['water','lava'])for(const cells of [1,20,21,40])test(`Private native original movement and once-only extraction ${mode}/${cells}`,()=>{
 const n=mode==='water'?2:Math.ceil(cells/20),originals=Array.from({length:n},(_,i)=>new Native(`minecraft:${mode}_bucket`,i));
 const source=physical(originals.slice()),escrow=physical(),collector=physical();
 for(let i=0;i<n;i++)assert.equal(movePrivateMoatVessel(source,i,escrow,i,mode).status,'native-live-moved-uncommitted');
 assert.ok(source.items.every(x=>!x));
 for(let i=0;i<n;i++){
  assert.equal(escrow.items[i],originals[i]);movePrivateMoatVessel(escrow,i,collector,i,mode);
  assert.equal(collector.items[i],originals[i]);assert.deepEqual(collector.items[i][opaque],originals[i][opaque]);
  assert.throws(()=>movePrivateMoatVessel(escrow,i,collector,i+n,mode),/not one original/);
 }
 assert.equal(collector.items.filter(Boolean).length,n);assert.ok(escrow.items.every(x=>!x));
 assert.ok(collector.items.every(x=>x.typeId!== 'minecraft:bucket'));
});
test('Private native custody refuses foreign/occupied/invalid/aliased targets without mutation',()=>{
 const source=physical([new Native('minecraft:water_bucket','original')]),foreign=new Native('minecraft:stone','foreign'),target=physical([foreign]);
 for(const attempt of [()=>movePrivateMoatVessel(source,0,target,0,'water'),()=>movePrivateMoatVessel(source,0,source,1,'water'),
  ()=>movePrivateMoatVessel(source,-1,target,1,'water'),()=>movePrivateMoatVessel(source,0,target,27,'water'),
  ()=>movePrivateMoatVessel(source,0,target,1,'dry'),()=>movePrivateMoatVessel(target,0,source,1,'water')])assert.throws(attempt);
 assert.equal(target.items[0],foreign);assert.equal(source.items[0].id,'original');
 target.isValid=false;assert.throws(()=>movePrivateMoatVessel(source,0,target,1,'water'),/unavailable/);
});
test('Native exceptions after movement retain actual custody; no replay, clone or destructive rollback',()=>{
 const original=new Native('minecraft:lava_bucket','original'),source=physical([original]),target=physical();
 const move=source.moveItem;source.moveItem=function(...args){move.apply(this,args);throw Error('native post-move fault');};
 assert.throws(()=>movePrivateMoatVessel(source,0,target,0,'lava'),/post-move fault/);
 assert.equal(source.items[0],undefined);assert.equal(target.items[0],original);
 assert.throws(()=>movePrivateMoatVessel(source,0,target,1,'lava'),/not one original/);
 assert.equal(target.items.filter(Boolean).length,1);
});
test('Private native custody rejects reentrant concurrent source or destination requests',()=>{
 const source=physical([new Native('minecraft:water_bucket','original')]),target=physical();
 const get=source.getItem;source.getItem=function(i){
  assert.throws(()=>movePrivateMoatVessel(source,0,target,1,'water'),/already moving/);return get.call(this,i);
 };
 movePrivateMoatVessel(source,0,target,0,'water');assert.equal(target.items[0].id,'original');
});
