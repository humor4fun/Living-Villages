import test from 'node:test';
import assert from 'node:assert/strict';
import {MOAT_VESSEL_RECEIPT,retireMoatNativeReceipts,cancelMoatNativePreparation,prepareMoatNativePayment,stageMoatNativePayment,retainMoatNativePayment,returnMoatNativePayment,inspectMoatNativePayment} from '../packs/living_villages_bp/scripts/moat-native-payments.js';
// Mock native inventory/items. Throws on item JSON to forbid guessed refund data.
const opaque=Symbol('unlisted native component');
class Bucket {
 constructor(mode,id){this.typeId=`minecraft:${mode}_bucket`;this.amount=1;this.maxAmount=1;this[opaque]={id,raw:'opaque filtered component'};}
 clone(){const b=new Bucket(this.typeId.split(':')[1].split('_')[0],this[opaque].id);b[opaque]={...this[opaque]};return b;}
 toJSON(){throw Error('Item serialization forbidden');}
}
class Container {
 constructor(size=27){this.size=size;this.isValid=true;this.items=[];this.fault=()=>{};}
 getItem(n){return this.items[n]?.clone();}
 setItem(n,item){this.fault('set',false);this.items[n]=item?.clone();this.fault('set',true);}
 moveItem(n,m,to){this.fault('move',false);assert.equal(to.items[m],undefined);to.items[m]=this.items[n];this.items[n]=undefined;this.fault('move',true);}
}
class Bundle {
 constructor(bucket){this.typeId='minecraft:bundle';this.amount=1;this.bag=new Container(64);if(bucket)this.bag.items[0]=bucket;this.properties={};this[opaque]={wrapper:'original reusable bundle'};}
 clone(){const b=new Bundle();b.bag.items=this.bag.items.map(i=>i?.clone());b.properties={...this.properties};b[opaque]={...this[opaque]};return b;}
 getComponent(k){assert.equal(k,'minecraft:inventory');return {container:this.bag};}
 getDynamicProperty(k){return this.properties[k];}
 setDynamicProperty(k,v){this.properties[k]=v;}
 toJSON(){throw Error('Item serialization forbidden');}
}
function fixture(mode='lava',cells=40){
 const cost=mode==='water'?2:Math.ceil(cells/20),source=new Container(),escrow=new Container(),collector=new Container();
 const expected=[];for(let n=0;n<cost;n++){const item=new Bundle(new Bucket(mode,n));source.setItem(n,item);expected.push(item);}
 const i={version:1,id:'moat:payment:1',mode,cells,cost,source:'source',escrow:'escrow',collector:'collector',slots:expected.map((_,n)=>({source:n,escrow:n,collector:n}))};
 const stores={source,escrow,collector},resolve=k=>stores[k];return {i,stores,resolve,expected,cost};
}
const verify=(f,target)=>{for(let n=0;n<f.cost;n++){
 const got=f.stores[target].getItem(n);assert.deepEqual(got.bag.items[0][opaque],f.expected[n].bag.items[0][opaque]);assert.deepEqual(got[opaque],f.expected[n][opaque]);
 assert.equal(got.bag.items.filter(Boolean).length,1);assert.notEqual(got.bag.items[0].typeId,'minecraft:bucket');
}};
for(const mode of ['water','lava'])for(const cells of [1,20,21,40])test(`Native payment adapter ${mode}/${cells} retains original packages and exact refund without empties`,()=>{
 const f=fixture(mode,cells),permit=prepareMoatNativePayment(f.i,f.resolve);verify(f,'source');assert.ok(f.stores.escrow.items.every(x=>!x));
 stageMoatNativePayment(permit);assert.throws(()=>stageMoatNativePayment(permit),/consumed/);
 retainMoatNativePayment(f.i,f.resolve);verify(f,'escrow');assert.ok(f.stores.source.items.every(x=>!x));
 assert.equal(inspectMoatNativePayment(f.i,f.resolve).length,f.cost);
 returnMoatNativePayment(f.i,f.resolve,{published:Array(f.cost).fill(false)});verify(f,'collector');
 for(let n=0;n<f.cost;n++)f.stores.collector.items[n]=undefined; // Actual collection, not a refund payload retained elsewhere.
 returnMoatNativePayment(f.i,f.resolve,{published:Array(f.cost).fill(true)});
 assert.ok(f.stores.collector.items.every(x=>!x));assert.ok(f.stores.escrow.items.every(x=>!x));
});
test('Preparation cannot overwrite an intervening same-type metadata edit with an older detached clone',()=>{
 const f=fixture(),p=prepareMoatNativePayment(f.i,f.resolve);f.stores.source.items[0].bag.items[0][opaque].raw='player changed native metadata';stageMoatNativePayment(p);
 assert.equal(f.stores.source.items[0].bag.items[0][opaque].raw,'player changed native metadata');
 f.i.slots[0].source=2;assert.equal(JSON.parse(f.stores.source.items[0].getDynamicProperty(MOAT_VESSEL_RECEIPT)).slots.source,0);
});
test('All shortages, occupied outputs, loose buckets, aliases and foreign receipts are rejected before live staging',()=>{
 for(const edit of [f=>f.stores.source.items[1]=undefined,f=>f.stores.source.items[0]=new Bucket('lava','loose'),f=>f.stores.source.items[0].bag.items[1]=new Bucket('lava','extra'),
  f=>f.stores.collector.items[1]=new Bucket('lava','player'),f=>f.stores.escrow=f.stores.source,
  f=>f.stores.source.items[0].setDynamicProperty(MOAT_VESSEL_RECEIPT,'foreign malformed receipt')]){
  const f=fixture();edit(f);assert.throws(()=>prepareMoatNativePayment(f.i,f.resolve));assert.equal(f.stores.source.items[0]?.getDynamicProperty?.(MOAT_VESSEL_RECEIPT)==='foreign malformed receipt'||!f.stores.source.items[0]?.getDynamicProperty?.(MOAT_VESSEL_RECEIPT),true);
 }
});
test('Partial native staging, before/after move faults reopen from actual receipts without native item JSON or guessed refunds',()=>{
 for(const when of ['before','after']){
  const f=fixture();stageMoatNativePayment(prepareMoatNativePayment(f.i,f.resolve));let fired=false;
  f.stores.source.fault=(name,post)=>{if(name==='move'&&post===(when==='after')&&!fired){fired=true;throw Error('native move interruption');}};
  assert.throws(()=>retainMoatNativePayment(f.i,f.resolve),/interruption/);assert.ok(fired);f.stores.source.fault=()=>{};
  // New process resolves fresh native item/container snapshots, not stale prepared clones.
  for(const inv of Object.values(f.stores))inv.items=inv.items.map(x=>x?.clone());
  retainMoatNativePayment(f.i,f.resolve);verify(f,'escrow');
  let refundFault=false;f.stores.escrow.fault=(name,post)=>{if(name==='set'&&post&&!refundFault){refundFault=true;throw Error('refund marker interruption');}};
  assert.throws(()=>returnMoatNativePayment(f.i,f.resolve,{published:[false,false]}),/interruption/);f.stores.escrow.fault=()=>{};
  returnMoatNativePayment(f.i,f.resolve,{published:[false,false]});verify(f,'collector');
 }
});
test('Cancellation returns only real retained packages; missing/duplicate/older packages are not credit authority',()=>{
 const f=fixture();stageMoatNativePayment(prepareMoatNativePayment(f.i,f.resolve));retainMoatNativePayment(f.i,f.resolve);
 returnMoatNativePayment(f.i,f.resolve,{cancel:true,published:[false,false]});verify(f,'source');assert.ok(f.stores.collector.items.every(x=>!x));
 assert.throws(()=>returnMoatNativePayment(f.i,f.resolve),/Checked/);
 const missing=fixture();stageMoatNativePayment(prepareMoatNativePayment(missing.i,missing.resolve));retainMoatNativePayment(missing.i,missing.resolve);missing.stores.escrow.items[0]=undefined;
 assert.throws(()=>returnMoatNativePayment(missing.i,missing.resolve,{published:[false,false]}),/missing/);assert.ok(missing.stores.collector.items.every(x=>!x));
 const dup=fixture();stageMoatNativePayment(prepareMoatNativePayment(dup.i,dup.resolve));retainMoatNativePayment(dup.i,dup.resolve);dup.stores.collector.items[5]=dup.stores.escrow.items[0].clone();
 assert.throws(()=>returnMoatNativePayment(dup.i,dup.resolve,{published:[false,false]}),/Duplicate/);
 assert.throws(()=>returnMoatNativePayment(dup.i,dup.resolve,{published:[true,false]}),/Duplicate/);
});
test('Unavailable original participant and reentrant multiplayer request cannot publish or double-move',()=>{
 const f=fixture();stageMoatNativePayment(prepareMoatNativePayment(f.i,f.resolve));f.stores.collector.isValid=false;assert.throws(()=>retainMoatNativePayment(f.i,f.resolve),/Load/);verify(f,'source');f.stores.collector.isValid=true;
 const read=f.stores.source.getItem.bind(f.stores.source);let nested=false;f.stores.source.getItem=n=>{if(!nested){nested=true;assert.throws(()=>retainMoatNativePayment(f.i,f.resolve),/Another/);}return read(n);};
 retainMoatNativePayment(f.i,f.resolve);verify(f,'escrow');
});

test('Interrupted partial staging cancellation leaves untouched originals and restores marked originals without guessed missing credits',()=>{
 const f=fixture();const permit=prepareMoatNativePayment(f.i,f.resolve);let writes=0;
 f.stores.source.fault=(name,post)=>{if(name==='set'&&post&&++writes===1)throw Error('partial native tagging');};
 assert.throws(()=>stageMoatNativePayment(permit),/partial/);f.stores.source.fault=()=>{};
 const result=cancelMoatNativePreparation(f.i,f.resolve);assert.equal(result.returnedParts,1);assert.deepEqual(result.unknownParts,[1]);
 verify(f,'source');assert.equal(f.stores.source.items[0].getDynamicProperty(MOAT_VESSEL_RECEIPT),undefined);
 assert.ok(f.stores.escrow.items.every(x=>!x));assert.ok(f.stores.collector.items.every(x=>!x));
 // Missing receipts do not authorize a replacement, even on repeated cancel.
 assert.equal(cancelMoatNativePreparation(f.i,f.resolve).returnedParts,0);verify(f,'source');
});

test('After checked terminal destination receipts, bounded retirement removes only own wrapper receipt and frees reusable equipment',()=>{
 const f=fixture();stageMoatNativePayment(prepareMoatNativePayment(f.i,f.resolve));retainMoatNativePayment(f.i,f.resolve);
 assert.throws(()=>retireMoatNativeReceipts(f.i,f.resolve,{published:[false,false]}),/terminal/);
 assert.throws(()=>retireMoatNativeReceipts(f.i,f.resolve,{published:[true,true]}),/escrow/);
 returnMoatNativePayment(f.i,f.resolve,{published:[false,false]});
 const r=retireMoatNativeReceipts(f.i,f.resolve,{published:[true,true]});assert.equal(r.retiredParts,2);verify(f,'collector');
 assert.equal(f.stores.collector.getItem(0).getDynamicProperty(MOAT_VESSEL_RECEIPT),undefined);
 assert.equal(retireMoatNativeReceipts(f.i,f.resolve,{published:[true,true]}).retiredParts,0);
 assert.ok(f.stores.source.items.every(x=>!x));assert.ok(f.stores.escrow.items.every(x=>!x));
});
for(const name of ['set','move'])for(const post of [false,true])test(`Refund ${name}/${post?'after':'before'} fault rereads native package and never adds a second original`,()=>{
 const f=fixture();stageMoatNativePayment(prepareMoatNativePayment(f.i,f.resolve));retainMoatNativePayment(f.i,f.resolve);let fired=false;
 f.stores.escrow.fault=(stage,after)=>{if(stage===name&&after===post&&!fired){fired=true;throw Error('native refund interruption');}};
 assert.throws(()=>returnMoatNativePayment(f.i,f.resolve,{published:[false,false]}),/interruption/);f.stores.escrow.fault=()=>{};
 returnMoatNativePayment(f.i,f.resolve,{published:[false,false]});verify(f,'collector');
 assert.equal(f.stores.collector.items.filter(Boolean).length,2);assert.ok(f.stores.escrow.items.every(x=>!x));
});

test('A forged receipt raw member cannot replace canonical bytes and borrow another intent authority',()=>{
 const f=fixture();stageMoatNativePayment(prepareMoatNativePayment(f.i,f.resolve));retainMoatNativePayment(f.i,f.resolve);
 const item=f.stores.escrow.items[0],raw=item.getDynamicProperty(MOAT_VESSEL_RECEIPT),forged={...JSON.parse(raw),source:'foreign-player-store',raw};
 item.setDynamicProperty(MOAT_VESSEL_RECEIPT,JSON.stringify(forged));
 assert.throws(()=>inspectMoatNativePayment(f.i,f.resolve),/changed moat intent/);
 assert.throws(()=>returnMoatNativePayment(f.i,f.resolve,{published:[false,false]}),/changed moat intent/);
 assert.equal(f.stores.escrow.items.filter(Boolean).length,2);assert.equal(f.stores.collector.items.filter(Boolean).length,0);
 assert.equal(item.getDynamicProperty(MOAT_VESSEL_RECEIPT),JSON.stringify(forged));
});
test('Null intent slot is rejected as an unsupported intent before any native inventory access',()=>{
 const f=fixture();f.i.slots[0]=null;assert.throws(()=>prepareMoatNativePayment(f.i,()=>assert.fail('No resolution of malformed intent')),/Unsupported native moat payment/);
});
