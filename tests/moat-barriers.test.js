import test from 'node:test';
import assert from 'node:assert/strict';

// Executable indistinguishability witnesses for the exposed Script API contract.
// These are NOT native device/disk observations. No engine implementation is
// assumed to honor a force/transaction primitive that the pinned API lacks.
const clone=structuredClone;
test('An unproven public refund plus independent collector save duplicates exact vessels',()=>{
 const native=[{opaque:'original A',foreignComponent:{value:1}},{opaque:'original B',foreignComponent:{value:2}}];
 const disk={source:{items:[],debitReceipt:true},world:{fluid:[],drained:true},
  journal:{phase:'refund',privatePayload:clone(native)},collector:{items:[],receipt:false},third:{items:[]}};
 const live=clone(disk);
 // A setItem/moveItem refund and a dynamic-property marker are both visible.
 live.collector={items:clone(native),receipt:true};live.journal.phase='done';
 assert(live.collector.receipt);assert.equal(live.journal.phase,'done'); // readback succeeds
 // A player/hopper collects and saves in an independent participant. The API
 // supplies no checked force receipt that orders its file after collector credit.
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

test('Native move/readback without checked debit proof permits a saved uncharged fill',()=>{
 const original=[{opaque:'A'},{opaque:'B'}];
 const disk={source:clone(original),escrow:[],world:{fluid:[],owner:null},journal:{phase:'debit'}};
 const live=clone(disk);
 live.escrow=live.source.splice(0);assert.equal(live.source.length,0);
 live.journal.phase='paid';live.world={fluid:['water source'],owner:'operation:1'};
 // Permitted independent save subset after all synchronous Script API readbacks.
 disk.world=clone(live.world);disk.journal=clone(live.journal);
 const restart=clone(disk);
 assert.equal(restart.source.length,2);assert.equal(restart.escrow.length,0);
 assert.equal(restart.world.fluid.length,1);assert.equal(restart.journal.phase,'paid');
});

test('Polling and player-only events cannot distinguish command/script ABA from owned fluid',()=>{
 const untouched={block:{type:'minecraft:water',states:{liquid_depth:0}},dynamicOwner:'operation:1',events:[]};
 const foreign=clone(untouched);
 // /setblock or Block.setPermutation is not a playerBreakBlock/playerPlaceBlock
 // action. The 2.9.0 before-events surface has no universal mutation/flow callback.
 foreign.block={type:'minecraft:air',states:{}};
 foreign.block=clone(untouched.block);
 assert.deepEqual(foreign,untouched);
 // Any equality-only drain makes the same decision for both observations.
 const equalityDrain=view=>view.block.type==='minecraft:water'&&view.dynamicOwner==='operation:1';
 assert(equalityDrain(untouched));assert(equalityDrain(foreign));
 // Correct policy must clear the first and preserve the second: the observation
 // equivalence requires a mutation generation/complete event, not faster polling.
});
