import fs from 'node:fs';
import assert from 'node:assert/strict';
const base='java/src/main/java/com/humor4fun/livingvillages/';
const feature=fs.readFileSync(base+'FactionCustody.java','utf8');
const pack=fs.readFileSync(base+'FactionPackInventory.java','utf8');
const worker=fs.readFileSync(base+'WorkerEntity.java','utf8');
const tests=fs.readFileSync('java/src/gametest/java/com/humor4fun/livingvillages/FactionCustodyGameTests.java','utf8');
assert.match(feature,/public final class FactionCustody\b/);
assert.match(tests,/public class FactionCustodyGameTests\b/);
assert.ok(feature.includes('living_villages/faction-custody'));
assert.ok(feature.includes('living_villages:faction_custody_v1'));
assert.ok(feature.includes('living_villages:faction_custody'));
assert.ok(feature.includes('factionCustodyReceipts'));
assert.ok(worker.includes('nbt.put("living_villages:faction_custody"'));
assert.doesNotMatch(pack, /\b(?:getStack|isEmpty|removeStack|setStack|clear)\s*\(/,'Native inventory methods remain normal, with no pending read masks/throws');
assert.doesNotMatch(feature,/\bguard(?:Pack|Container)\s*\(/);
const mixins=JSON.parse(fs.readFileSync('java/src/main/resources/living_villages.mixins.json','utf8')).mixins;
assert.ok(!mixins.includes('CustodyContainerMixin')&&!mixins.includes('CustodyClearMixin'));
for(const boundary of ['FactionHopperMixin','FactionSlotMixin','FactionScreenMixin','FactionBreakMixin','FactionChunkMutationMixin','FactionPlayerBreakMixin','FactionExplosionMixin'])assert.ok(mixins.includes(boundary),boundary);
const entries=JSON.parse(fs.readFileSync('java/src/gametest/resources/fabric.mod.json','utf8')).entrypoints['fabric-gametest'];
assert.ok(entries.includes('com.humor4fun.livingvillages.FactionCustodyGameTests'));
for(const entry of entries)assert.ok(fs.existsSync('java/src/gametest/java/'+entry.replaceAll('.','/')+'.java'),`Missing registered GameTest ${entry}`);
// Optional coexistence check only: no dependency on an unmerged API or Git/network state.
if(fs.existsSync(base+'NativeStoreCustody.java')) {
 const shared=fs.readFileSync(base+'NativeStoreCustody.java','utf8');
 const id=shared.match(/RECEIPTS_ID\s*=\s*"([^"]+)"/);
 if(id)assert.notEqual(id[1],'living_villages:faction_custody','Shared and faction receipt writes must remain distinct');
}
if(fs.existsSync(base+'ServiceCustody.java')) {
 const engine=fs.readFileSync(base+'ServiceEngine.java','utf8');
 assert.match(engine,/new ServiceOrders\.Plan\(output, \(\) -> ServiceCustody\.begin\(w, o, reserved\), true(?:\)|, \(\) -> \{)/);
 assert.ok(engine.includes('ServiceCustody.reconcile(w)'));
 assert.ok(engine.includes('journal.get(o.get("id").getAsString()) == null'));
 assert.ok(mixins.includes('DoubleInventoryAccessor'));
 assert.ok(entries.includes('com.humor4fun.livingvillages.CustodyGameTests'));
}
console.log('Verified faction class/registration/write namespaces and operation-boundary source contracts; native execution remains separate.');
