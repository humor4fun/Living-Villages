import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {expedition,drive} from './explorer-fixture.mjs';
import {createWorkerExploration} from '../packs/living_villages_bp/scripts/worker-exploration.js';
import {EXPLORER_BOOK_ID,EXPLORER_PAYLOAD,REPORT_BYTES,decodePhysicalReport,encodePhysicalReport,physicalReport,reportPoints,reportPages,itemReport,writeItemReport,installExplorerReportReader,nativeReportPages,prepareItemReport,EXPLORER_PAGE_START} from '../packs/living_villages_bp/scripts/explorer-report.js';
const vector=JSON.parse(fs.readFileSync('java/src/test/resources/explorer-report-v1.json','utf8'));
const bookSlot=(inv,id)=>Array.from({length:inv.size},(_,i)=>i).find(i=>inv.getItem(i)?.getDynamicProperty?.(EXPLORER_BOOK_ID)===id);
function carried(s){const slot=bookSlot(s.actor.inventory,s.trail().id);return {slot,item:s.actor.inventory.getItem(slot)};}
function nativeState(item){return {name:item.nameTag,lore:item.getLore(),pages:item.nativePages,foreign:item.getDynamicProperty('other:personal')};}
test('Physical report cross-edition vector carries readable provenance, all walked points, observations and blocked/unknown evidence',()=>{
 const raw=encodePhysicalReport(vector);assert(raw.length<=REPORT_BYTES);assert.deepEqual(reportPoints(decodePhysicalReport(raw)),[[0,64,0],[1,64,0],[2,64,0]]);
 const text=reportPages(raw).join('\n');for(const value of ['fixture_explorer','minecraft:overworld','iron_ore','1, 63, 0','blocked','unknown','UNKNOWN'])assert(text.includes(value));assert(text.includes('Planned only, not walked: none'));
});
test('Carried report content survives worker death/removal, ledger pruning, cold item metadata reload and native transfer',()=>{
 const s=expedition();const book=s.actor.inventory.getItem(2);book.nameTag='Original personal notebook';book.nativePages='Original non-report diary pages';book.bookPages=['Player diary text',{rawtext:[{text:'Original raw page'}]}];book.setDynamicProperty('other:personal','untouched');s.actor.inventory.setItem(2,book);
 s.read({x:1,y:63,z:0}).setType('minecraft:iron_ore');drive(s,()=>s.trail().points.length===3&&s.trail().survey.sampled===2);
 const saved=carried(s),before=nativeState(saved.item),raw=itemReport(saved.item),report=decodePhysicalReport(raw);assert(report.observed.some(o=>o.type==='minecraft:iron_ore'));assert.equal(reportPoints(report).length,3);
 // Snapshot only native item fields; a new owner has no actor/trail/global state.
 const cold=JSON.parse(JSON.stringify({properties:saved.item.properties,name:saved.item.nameTag,lore:saved.item.getLore(),pages:saved.item.nativePages,native:saved.item.bookPages}));
 s.actor.isValid=false;s.records.clear();s.r.props.clear();let transferred=saved.item.clone();transferred.properties=cold.properties;transferred.nameTag=cold.name;transferred.lore=cold.lore;transferred.nativePages=cold.pages;transferred.bookPages=cold.native;assert.deepEqual(transferred.bookPages.slice(0,2),['Player diary text',{rawtext:[{text:'Original raw page'}]}]);assert(transferred.bookPages.slice(2).join('').includes('iron_ore'));
 assert.equal(itemReport(transferred),raw);assert.deepEqual(nativeState(transferred),before);assert(reportPages(itemReport(transferred)).join('\n').includes('iron_ore'));
 // A physical move, not an ID/count reconstruction, to an unrelated native store.
 s.actor.isValid=true;const original=s.actor.inventory.getItem(saved.slot);const destination={slots:new Map(),size:1,getItem(i){return this.slots.get(i)?.clone();},nativeWrite(i,v){if(v)this.slots.set(i,v.clone());else this.slots.delete(i);}};
 s.actor.inventory.moveItem(saved.slot,0,destination);assert.equal(s.actor.inventory.getItem(saved.slot),undefined);assert.equal(itemReport(destination.getItem(0)),raw);assert.deepEqual(nativeState(destination.getItem(0)),before);assert(original);
});
test('Delivered original book remains self-contained after all ledger records and the worker are gone',()=>{
 const s=expedition();s.read({x:1,y:63,z:0}).setType('minecraft:iron_ore');drive(s,()=>s.trail().survey.stage==='delivered');const inv=s.stores.container(s.depot),slot=bookSlot(inv,s.trail().id),book=inv.getItem(slot),raw=itemReport(book);
 assert(book.bookPages.join('').includes('delivered'));assert(book.bookPages.join('').includes('iron_ore'));assert.equal(decodePhysicalReport(raw).phase,'delivered');assert.equal(reportPoints(decodePhysicalReport(raw)).length,65);s.actor.isValid=false;s.records.clear();s.r.props.clear();assert(reportPages(itemReport(book.clone())).join('\n').includes('iron_ore'));assert.equal(itemReport(inv.getItem(slot)),raw);
});
test('Original report update before/after native setter failures preserves metadata and never mints a replacement',()=>{
 for(const after of [false,true]){const s=expedition();s.step();s.step();const {slot,item}=carried(s);item.nameTag='Do not replace';item.nativePages='Personal pages';item.setDynamicProperty('other:personal','custom component');s.actor.inventory.setItem(slot,item);const before=nativeState(item),current=decodePhysicalReport(itemReport(item)),next={...current,sequence:current.sequence+1,note:'new actual snapshot'},raw=encodePhysicalReport(next);let fired=false;
  s.r.nativeHook=e=>{if(!fired&&e.name==='setItem'&&e.label==='pack'&&e.after===after){fired=true;throw Error('Injected report write boundary');}};
  if(after)writeItemReport(s.actor.inventory,slot,raw);else assert.throws(()=>writeItemReport(s.actor.inventory,slot,raw),/Injected/);s.r.nativeHook=null;assert(fired);assert.deepEqual(nativeState(s.actor.inventory.getItem(slot)),before);assert.equal(s.actor.inventory.getItem(slot).amount,1);
  writeItemReport(s.actor.inventory,slot,raw);assert.equal(itemReport(s.actor.inventory.getItem(slot)),raw);assert.deepEqual(s.actor.inventory.getItem(slot).bookPages.slice(s.actor.inventory.getItem(slot).getDynamicProperty(EXPLORER_PAGE_START)),nativeReportPages(raw));assert.equal(s.actor.inventory.getItem(slot).bookPages.join('').split('EXPLORER REPORT').length,2);assert.throws(()=>writeItemReport(s.actor.inventory,slot,encodePhysicalReport(current)),/ahead/);assert.equal(itemReport(s.actor.inventory.getItem(slot)),raw);
 }
});
test('Native book update followed by interrupted ledger write is idempotent and readable before recovery',()=>{
 const s=expedition();drive(s,()=>s.trail().survey.sampled===0);const id=s.trail().id,old=s.trail().survey.reportRevision,bread=s.stores.counts([s.bag])['minecraft:bread'];
 const original=s.api.world.setDynamicProperty;let fired=false;s.api.world.setDynamicProperty=(key,value)=>{if(!fired&&key==='living_villages:trail_'+id){fired=true;throw Error('Interrupted ledger publication');}return original(key,value);};
 try{assert.throws(s.step,/Interrupted/);}finally{s.api.world.setDynamicProperty=original;}
 assert(fired);const raw=itemReport(carried(s).item);assert.equal(decodePhysicalReport(raw).sequence,old+1);assert.equal(reportPoints(decodePhysicalReport(raw)).length,1);assert(decodePhysicalReport(raw).pending);assert.equal(s.trail().survey.reportRevision,old);
 const fresh=createWorkerExploration({...s.api,roads:{all:()=>[]}});fresh.init();fresh.expeditions.step(s.records.get(s.job.id),s.v,s.actor,100);assert.equal(itemReport(carried(s).item),raw);assert.equal(s.stores.counts([s.bag])['minecraft:bread'],bread);assert.deepEqual(carried(s).item.bookPages.slice(carried(s).item.getDynamicProperty(EXPLORER_PAGE_START)),nativeReportPages(raw));assert.equal(carried(s).item.bookPages.join('').split('EXPLORER REPORT').length,2);
});
test('Physical report rejects oversized, future-sample, off-ray, unknown-schema and corrupt item payloads without touching original',()=>{
 const s=expedition();s.step();s.step();const {slot,item}=carried(s),before=itemReport(item);
 for(const mutate of [r=>r.version=2,r=>r.walked.steps+='?',r=>r.observed[0].samples=[3],r=>r.observed[0].at=[1,63,1],r=>r.segments=Array.from({length:129},()=>r.segments[0]),r=>r.provenance.extra='hidden resource']){
  const r=JSON.parse(JSON.stringify(vector));mutate(r);assert.throws(()=>decodePhysicalReport(JSON.stringify(r)));
 }
 assert.throws(()=>decodePhysicalReport(' '.repeat(REPORT_BYTES+1)));assert.throws(()=>writeItemReport(s.actor.inventory,slot,'bad'));assert.equal(itemReport(s.actor.inventory.getItem(slot)),before);
 const long={...vector,walked:{start:[0,64,0],steps:'D'.repeat(1000)},observed:[],segments:[],note:'bounded path'};assert(encodePhysicalReport(long).length<2000);assert.equal(reportPoints(decodePhysicalReport(encodePhysicalReport(long))).length,1001);
});
test('Bedrock Sneak reader uses only the held original payload and works without settlement access or operator commands',async()=>{
 let handler;const bodies=[],scheduled=[];class Form{title(){return this;}body(text){bodies.push(text);return this;}button(){return this;}async show(){return {canceled:true};}}
 const book={typeId:'minecraft:writable_book',getDynamicProperty:key=>key===EXPLORER_BOOK_ID?vector.provenance.trail:key===EXPLORER_PAYLOAD?encodePhysicalReport(vector):undefined};
 const player={id:'reader',isValid:true,selectedSlotIndex:4,getComponent:key=>{assert.equal(key,'minecraft:inventory');return {container:{getItem:slot=>{assert.equal(slot,4);return book;}}};},sendMessage:message=>{throw Error(message);}};
 const reader=installExplorerReportReader({world:{afterEvents:{playerButtonInput:{subscribe:fn=>handler=fn}}},system:{run:fn=>scheduled.push(fn)},ActionFormData:Form,InputButton:{Sneak:'Sneak'},ButtonState:{Pressed:'Pressed'}});
 handler({player,button:'Sneak',newButtonState:'Pressed'});assert.equal(scheduled.length,1);scheduled.shift()();await new Promise(resolve=>setImmediate(resolve));assert(bodies[0].includes('fixture_explorer'));assert(bodies[0].includes('iron_ore'));await reader.show(player,encodePhysicalReport(vector));
});

test('Native report pages are bounded readable text with a lossless thousand-step walked route and explicit unknown targets',()=>{
 const raw=encodePhysicalReport({...vector,walked:{start:[0,64,0],steps:'D'.repeat(1000)},observed:[],pending:[1001,64,0]});const pages=nativeReportPages(raw),text=pages.join('');assert(pages.length<=50&&pages.every(p=>p.length<=256));for(const value of ['E0x1000','sample0','Planned only: 1001,64,0','blocked','unknown','fixture_explorer','UNKNOWN'])assert(text.includes(value));
});
test('Full prewritten native book rejects before identity, writing/travel debit or custody mutation',()=>{
 const s=expedition(),book=s.actor.inventory.getItem(2);book.bookPages=Array.from({length:50},(_,i)=>'Player page '+i);book.setDynamicProperty('other:personal','retain');s.actor.inventory.setItem(2,book);const counts=s.stores.counts([s.bag]);assert.throws(s.step,/capacity/);assert.deepEqual(s.stores.counts([s.bag]),counts);const after=s.actor.inventory.getItem(2);assert.equal(after.getDynamicProperty(EXPLORER_BOOK_ID),undefined);assert.deepEqual(after.bookPages,book.bookPages);assert.equal(after.getDynamicProperty('other:personal'),'retain');assert.equal(s.records.get(s.job.id).pending,null);
});
test('Native page setter failure after a partial clone write never changes original pages or spends supplies',()=>{
 const s=expedition(),book=s.actor.inventory.getItem(2);book.bookPages=['Keep player text'];s.actor.inventory.setItem(2,book);const counts=s.stores.counts([s.bag]);let calls=0;s.r.bookHook=(method)=>{if(method==='set'&&++calls===2)throw Error('Injected native page write');};assert.throws(s.step,/Injected/);s.r.bookHook=null;assert.deepEqual(s.actor.inventory.getItem(2).bookPages,['Keep player text']);assert.deepEqual(s.stores.counts([s.bag]),counts);assert.equal(s.actor.inventory.getItem(2).getDynamicProperty(EXPLORER_BOOK_ID),undefined);s.step();s.step();const saved=carried(s);assert.equal(saved.item.bookPages.filter(p=>p==='Keep player text').length,1);assert.equal(saved.item.bookPages.join('').split('EXPLORER REPORT').length,2);
});
test('Edited native report pages pause before food debit and are never overwritten, even after ledger reload',()=>{
 const s=expedition();s.step();s.step();const {slot,item}=carried(s),start=item.getDynamicProperty(EXPLORER_PAGE_START);item.bookPages[start]='Player edited this report';s.actor.inventory.setItem(slot,item);const counts=s.stores.counts([s.bag]);const fresh=createWorkerExploration({...s.api,roads:{all:()=>[]}});fresh.init();assert.throws(()=>fresh.expeditions.step(s.records.get(s.job.id),s.v,s.actor,100),/pages changed/);assert.equal(s.actor.inventory.getItem(slot).bookPages[start],'Player edited this report');assert.deepEqual(s.stores.counts([s.bag]),counts);
});
