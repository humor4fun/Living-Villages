import test from 'node:test';
import assert from 'node:assert/strict';
import {probeNativeVesselCapacity} from './bedrock/moat-capacity-fixture.js';

// Executable indistinguishability witnesses for the exposed Script API contract.
// These are NOT native device/disk observations. No engine implementation is
// assumed to honor a force/transaction primitive that the pinned API lacks.
const clone=structuredClone;
test('Conditional manually mixed-backup model: unproven refund can duplicate; not a Bedrock crash trace',()=>{
 const native=[{opaque:'original A',foreignComponent:{value:1}},{opaque:'original B',foreignComponent:{value:2}}];
 const disk={source:{items:[],debitReceipt:true},world:{fluid:[],drained:true},
  journal:{phase:'refund',privatePayload:clone(native)},collector:{items:[],receipt:false},third:{items:[]}};
 const live=clone(disk);
 // A setItem/moveItem refund and a dynamic-property marker are both visible.
 live.collector={items:clone(native),receipt:true};live.journal.phase='done';
 assert(live.collector.receipt);assert.equal(live.journal.phase,'done'); // readback succeeds
 // Hypothesis of this model: manually select independently saved file versions.
 // No assertion that Bedrock's supported crash/save process produces this cut.
 live.third.items=live.collector.items.splice(0);disk.third=clone(live.third);
 // Crash: collector and journal restore their older completed file writes.
 const restart=clone(disk);
 assert.equal(restart.collector.receipt,false);assert.equal(restart.journal.phase,'refund');
 // A recovery based on absent receipt/current empty slot replays the same NBT.
 restart.collector={items:clone(restart.journal.privatePayload),receipt:true};
 assert.equal(restart.collector.items.length+restart.third.items.length,4);
 assert.deepEqual(restart.collector.items,restart.third.items);
 assert.equal([...restart.collector.items,...restart.third.items].filter(x=>x.emptyBucket).length,0,
  'Holding whole filled vessels alone does not fix the save-barrier problem');
});

test('Conditional manually mixed-backup model: moved source and world can disagree; no native-crash claim',()=>{
 const original=[{opaque:'A'},{opaque:'B'}];
 const disk={source:clone(original),escrow:[],world:{fluid:[],owner:null},journal:{phase:'debit'}};
 const live=clone(disk);
 live.escrow=live.source.splice(0);assert.equal(live.source.length,0);
 live.journal.phase='paid';live.world={fluid:['water source'],owner:'operation:1'};
 // A deliberately selected backup subset, NOT an observed native crash prefix.
 disk.world=clone(live.world);disk.journal=clone(live.journal);
 const restart=clone(disk);
 assert.equal(restart.source.length,2);assert.equal(restart.escrow.length,0);
 assert.equal(restart.world.fluid.length,1);assert.equal(restart.journal.phase,'paid');
});

test('Observation model: equality polling and player-only events cannot distinguish a silent command/script ABA',()=>{
 const untouched={block:{type:'minecraft:water',states:{liquid_depth:0}},dynamicOwner:'operation:1',events:[]};
 const foreign=clone(untouched);
 // Hypothesis: external command/script writes produce none of the selected
 // player-only observations. The native probe must measure actual event delivery.
 foreign.block={type:'minecraft:air',states:{}};
 foreign.block=clone(untouched.block);
 assert.deepEqual(foreign,untouched);
 // Any equality-only drain makes the same decision for both observations.
 const equalityDrain=view=>view.block.type==='minecraft:water'&&view.dynamicOwner==='operation:1';
 assert(equalityDrain(untouched));assert(equalityDrain(foreign));
 // Correct policy must clear the first and preserve the second: the observation
 // equivalence requires a mutation generation/complete event, not faster polling.
});

test('Capacity fixture measures native rules and tries independent vessels; no two-buckets-per-bundle assumption',()=>{
 const sample=n=>({typeId:'minecraft:water_bucket',amount:1,maxAmount:1,weight:64,nameTag:`Original ${n}`,
  getLore:()=>['native lore'],getDynamicPropertyIds:()=>['foreign:marker'],getDynamicProperty:()=>n,
  clone(){return sample(n);}});
 const samples=[Object.freeze(sample(1)),Object.freeze(sample(2))];
 const result=probeNativeVesselCapacity(samples,()=>{
  const items=[];return {getComponent:()=>({container:{size:64,containerRules:{weightLimit:64,allowedItems:[],bannedItems:[]},
   get weight(){return items.reduce((sum,x)=>sum+x.weight,0);},
   addItem(item){assert(!samples.includes(item),'Never move the observed original into a scratch fixture');if(this.weight+item.weight>this.containerRules.weightLimit)throw Error('Native weight rule');items.push(item);},
   getItem:i=>items[i]}})};
 });
 assert.equal(result.sameStorage.attempts[0].accepted,true);
 assert.equal(result.sameStorage.attempts[1].accepted,false);
 assert(result.independentPerVessel.every(x=>x.attempts[0].accepted));
 assert.deepEqual(result.inputObservations,result.sourceObservationsAfter);
 assert.equal(result.independentPerVessel[1].contents[0].observable.dynamicProperties['foreign:marker'],2);
 // The modeled 64/64 values test the fixture. They are NOT claimed observed
 // defaults for actual Bedrock buckets/bundles; native logs supply those values.
});
