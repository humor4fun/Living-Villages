import test from 'node:test';
import assert from 'node:assert/strict';
import {emptyReports,observeReport,prioritizeReports,validateReports,reportStorage,reportId} from '../packs/living_villages_bp/scripts/clerk-reports.js';
import {sourceEvent,workerSources,constructionRequest,constructionSources,machineSources,farmerSource,caravanSource} from '../packs/living_villages_bp/scripts/clerk-sources.js';
import {ledgerRows,ledgerPage} from '../packs/living_villages_bp/scripts/clerk-ledger.js';
import {prepareEvent,sealEvent} from '../packs/living_villages_bp/scripts/clerk-events.js';
import {createVillage,chooseProject} from '../packs/living_villages_bp/scripts/domain.js';
import {saveState,loadState} from '../packs/living_villages_bp/scripts/storage.js';
const disk=()=>{const m=new Map();return {m,getDynamicProperty:k=>m.get(k),getDynamicPropertyIds:()=>[...m.keys()],setDynamicProperty(k,v){if(v===undefined)m.delete(k);else m.set(k,v);}};};
const event=(n,state='pending',stream='crew')=>sourceEvent('worker',stream,stream+':'+n,n,state,'Worker shipment',state==='blocked'?'Supply seeds and clear output':'Original work retains its own cargo');
const view=r=>({version:1,entries:[],workEntries:r.rows});
test('Report priorities persist through status, duplicate recovery and storage reload; page selection is deterministic',()=>{
 const w=disk(),s=reportStorage(w);s.capture('town',event(1));s.capture('town',event(2,'pending','other'));
 let r=prioritizeReports(s.load('town'),event(2,'pending','other').id,'first');s.save('town',r);s.capture('town',event(2,'blocked','other'));s.capture('town',event(2,'committed','other'));
 for(let n=0;n<8;n++)s.capture('town',event(2,'pending','other'));
 r=reportStorage(w).load('town');assert.equal(r.rows.length,2);const rows=ledgerRows(view(r));assert.equal(rows[0].priority,'first');assert.equal(rows[0].state,'committed');assert(ledgerPage(view(r),0).includes(rows[0].event));assert.match(ledgerPage(view(r),0),/Report first.*reports only/);
 r=prioritizeReports(r,rows[0].id,'normal');assert.deepEqual(ledgerRows(view(r)).map(x=>x.id),r.rows.map(x=>x.id).sort());assert.throws(()=>prioritizeReports(r,rows[0].id,'dispatch'),/Choose/);
});
test('A full work report archives identities and final priority; stale terminal replay cannot re-enter retired detail',()=>{
 let r=prioritizeReports(observeReport(emptyReports(),event(1,'committed')),event(1).id,'first'),normal=observeReport(emptyReports(),event(1,'committed'));
 for(let n=2;n<=180;n++){r=observeReport(r,event(n,'committed'));normal=observeReport(normal,event(n,'committed'));}
 assert.equal(r.rows.length,64);assert.equal(r.archive.count,116);assert.notEqual(r.archive.digest,normal.archive.digest);assert.deepEqual(observeReport(r,event(1,'committed')),r);assert.equal(r.streams[event(1).stream].ordinal,180);assert.throws(()=>prioritizeReports(r,event(1).id,'first'),/archived/);
});
test('Pending detail displaced by other sources can later capture its current committed receipt exactly once with priority intact',()=>{
 let r=prioritizeReports(observeReport(emptyReports(),event(1)),event(1).id,'attention');for(let n=0;n<80;n++)r=observeReport(r,event(1,'committed','other-'+n));assert(!r.rows.some(x=>x.id===event(1).id));
 r=observeReport(r,event(1,'committed'));assert.equal(r.rows.find(x=>x.id===event(1).id).priority,'attention');assert.equal(r.rows.find(x=>x.id===event(1).id).state,'committed');const after=structuredClone(r);for(let n=0;n<10;n++)r=observeReport(r,event(1,'committed'));assert.deepEqual(r,after);
});
test('Chunk/header failures preserve the previous report image and actual source state; later source replay repairs capture',()=>{
 for(const edge of ['page','header']){
 const w=disk(),s=reportStorage(w);s.capture('town',event(1));const source={id:'actual',cargo:{native:'opaque'},state:'committed'},before=structuredClone(source),set=w.setDynamicProperty.bind(w);let fired=false;
 w.setDynamicProperty=(k,v)=>{if(!fired&&(edge==='page'?k.includes(':'):k==='living_villages:work_report_town')){fired=true;throw Error('disk interruption');}set(k,v);};
 assert.throws(()=>s.capture('town',event(1,source.state)),/interruption/);assert.deepEqual(source,before);assert.equal(s.load('town').rows[0].state,'pending');w.setDynamicProperty=set;s.capture('town',event(1,source.state));assert.equal(reportStorage(w).load('town').rows[0].state,'committed');assert.equal(s.load('town').rows.length,1);
 }
});
test('Construction commit and archive before Clerk observation survives actual source save/reload; legacy buildings remain unknown',()=>{
 const v=createVillage({x:0,y:64,z:0});v.project={id:'cottage',variant:'parlor'};const props=new Map(),save=()=>saveState({schema:1,villages:[v]},(k,x)=>props.set(k,x),new Map());save();const requested=constructionRequest(v);v.pending={...v.project,phase:'building'};save();assert.equal(constructionRequest(v).id,requested.id);
 const b={...v.project,origin:{x:8,y:64,z:0},clerkConstruction:{...v.clerkConstruction}};v.completed.push(b);v.clerkConstruction.closed=true;v.pending=null;v.project=null;save();
 const reloaded=loadState(k=>props.get(k)).villages[0];let r=emptyReports();for(const e of constructionSources(reloaded))r=observeReport(r,e);assert.equal(r.rows.find(x=>x.id===requested.id).state,'committed');for(const e of constructionSources(reloaded))r=observeReport(r,e);assert.equal(r.rows.length,1);
 reloaded.completed.push({id:'cottage',variant:'old',origin:{x:24,y:64,z:0}});assert(constructionSources(reloaded).some(x=>x.state==='unknown'));assert.equal(r.rows[0].state,'committed');
});
test('Replaced construction requests have explicit cancellation receipts and fresh identity, not manufactured completion',()=>{
 const v=createVillage({x:0,y:64,z:0});assert(chooseProject(v,'cottage','parlor'));const first=constructionRequest(v);assert(chooseProject(v,'cottage','gable'));const second=constructionRequest(v);assert.notEqual(first.id,second.id);const events=constructionSources(v);assert.equal(events.find(e=>e.id===first.id).state,'cancelled');assert.equal(events.find(e=>e.id===second.id).state,'requested');assert(!events.some(e=>e.state==='committed'));
});
test('Worker custody final receipts survive cleared fields, absent Clerk, reload and newer operations; disappearing fields stay unknown',()=>{
 let p=workerSources(null,{id:'resident',village:'town',pending:{slots:[],blocks:[],next:{}}});const id=p.events[0].id;
 let next=workerSources(p.job,{...p.job,pending:null,clerkOutcome:{pending:id}});assert.equal(next.events.find(e=>e.id===id).state,'committed');const saved=JSON.parse(JSON.stringify(next.job));assert.equal(workerSources(saved,saved).events.find(e=>e.id===id).state,'committed');
 next=workerSources(saved,{...saved,pending:{slots:[],blocks:[],next:{}}});assert(next.events.some(e=>e.id===id&&e.state==='committed'));const current=next.events.find(e=>e.state==='pending');assert.notEqual(current.id,id);
 const lost=workerSources(next.job,{...next.job,pending:null});assert.equal(lost.events.find(e=>e.id===current.id).state,'unknown');assert(!lost.events.some(e=>e.id===current.id&&e.state==='committed'));
 const report=observeReport(emptyReports(),event(4,'committed'));assert.match(report.gap,/Earlier source outcomes/);
});
test('Machine completion is source-receipted only after real handoff; stale prior completion cannot commit a later lost operation',()=>{
 const base={kind:'quarry',at:{x:1,y:64,z:1},pending:null};let first={...base,pending:{phase:'owned'}};first.clerkSource=machineSources(base,first).meta;
 let done={...first,pending:null,clerkMachineOutcome:{state:'committed',id:first.clerkSource.active.pending.id}};let result=machineSources(first,done);done.clerkSource=result.meta;assert(result.events.some(e=>e.state==='committed'));
 let second={...done,pending:{phase:'owned'}};second.clerkSource=machineSources(done,second).meta;const lost={...second,pending:null};result=machineSources(second,lost);assert(result.events.some(e=>e.state==='unknown'));assert(!result.events.some(e=>e.state==='committed'));
 const reloaded={...done};assert(machineSources(reloaded,reloaded).events.some(e=>e.state==='committed'));
});
test('Field and caravan adapters never equate done/requested/speculative cargo with delivered goods',()=>{
 const r={staff:'farmer',sequence:7,phase:'done'};assert.equal(farmerSource(r,'carrier').state,'unknown');assert.equal(farmerSource({...r,reportOutcome:'cancelled'},'carrier').state,'cancelled');assert.equal(farmerSource({...r,reportOutcome:'committed'},'carrier').state,'committed');
 const c={origin:'town',legs:['route'],id:'cargo',sequence:1,phase:'forming',bags:[{published:false}]};assert.equal(caravanSource(c).state,'requested');assert.equal(caravanSource({...c,phase:'delivered'}).state,'pending');assert.equal(caravanSource({...c,phase:'delivered',bags:[{removed:true}]}).state,'committed');assert.equal(caravanSource({...c,phase:'wreck'}).state,'unknown');
});
test('Service report priority survives real event capture and is bound at archive retirement without altering source orders',()=>{
 const source=n=>({id:'order:'+n,village:'town',service:'native_delivery',state:'completed',reason:'Delivered'});let r={version:1,entries:[]},o=source(1);let p=prepareEvent(r,o);o.clerkAudit=p.receipt;r=sealEvent(p.ledger,o.id,p.receipt);r.entries[0].priority='first';const snapshot=structuredClone(o);r=prepareEvent(r,o).ledger;assert.equal(r.entries[0].priority,'first');assert.deepEqual(o,snapshot);
 for(let n=2;n<70;n++){let x=source(n),p=prepareEvent(r,x);r=sealEvent(p.ledger,x.id,p.receipt);}assert.equal(r.archive.count,5);assert.equal(prepareEvent(r,o).retired,true);assert.deepEqual(o,snapshot);
});
test('Unsupported report data fails closed without resetting identity; bounded source capacity is explicit unknown',()=>{
 const r=emptyReports();r.archive.digest='x'.repeat(64);assert.throws(()=>validateReports(r),/inspection/);
 const full=emptyReports();for(let n=0;n<4096;n++)full.streams[reportId('worker','s'+n)]={id:reportId('worker','i'+n),ordinal:1,state:'committed'};const after=observeReport(full,event(1));assert.equal(Object.keys(after.streams).length,4096);assert.equal(after.rows.length,0);assert.match(after.gap,/capacity.*unknown/);
});

test('Replacement native machine generations never reuse a retired handoff identity',()=>{const base={kind:'quarry',at:{x:1,y:64,z:1}},pending={phase:'owned'};const a=machineSources({...base,clerkGeneration:1},{...base,clerkGeneration:1,pending}),b=machineSources({...base,clerkGeneration:2},{...base,clerkGeneration:2,pending});assert.notEqual(a.events[0].id,b.events[0].id);assert.equal(a.events[0].ordinal,1);assert.equal(b.events[0].ordinal,1);});
