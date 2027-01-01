import test from 'node:test';
import {readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import {commandPages,JAVA_COMMANDS,JAVA_COMMAND_SECTIONS} from '../guidebook/java.mjs';
import {verifyCommandReference} from '../tools/guidebook/commands.mjs';
const h=value=>String(value).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
const pages=()=>commandPages({}, {h,fig:(file,alt,cls,after)=>`<figure><img src="assets/${h(file)}" alt="${h(alt)}">${after}</figure>`,callout:(title,body)=>`<aside><b>${title}</b>${body}</aside>`});
test('Actual authored command pages cover every registered Java and Bedrock command exactly once',()=>{
 const html=pages().map(p=>p.body).join('\n');
 const result=verifyCommandReference(process.cwd(),html);assert.equal(result.java,JAVA_COMMANDS.length);assert.equal(result.bedrock,3);
 for(const c of JAVA_COMMANDS){assert.equal(html.split(`data-guide-command="java:${c.id}"`).length-1,1,c.id);assert(html.includes(h(c.syntax)),c.id);assert(html.includes(h(c.effect)),c.id);assert(html.includes(h(c.example)),c.id);}
 assert.deepEqual(Object.values(JAVA_COMMAND_SECTIONS).flat().sort(),JAVA_COMMANDS.map(c=>c.id).sort());
});
test('Field reference includes every Farmer control and Miner pattern with real permissions and boundaries',()=>{
 const body=pages().find(p=>p.id==='commands-java-orders').body;
 for(const id of ['crop','farmfield','farmorder','pattern','clear'])assert(body.includes(`data-guide-command="java:${id}"`),id);
 for(const text of ['no cheats or operator permission','1–128','1–4096','0–64','true or false','one to four unique','2–13','five blocks','one chunk','assigned bed','water bucket','hoe','native drops','seed','planting or player withdrawals','grow naturally','not calendar seasons','Pending native custody','original field','shop credits','Miller or Cook','Configured Farmer fields refuse clear','branch, gallery or straight'])assert(body.includes(text),text);
});
test('Real command reference validation rejects removal of each crop or pattern instruction',()=>{
 const html=pages().map(p=>p.body).join('\n');
 for(const id of ['crop','farmfield','farmorder','pattern','clear'])assert.throws(()=>verifyCommandReference(process.cwd(),html.replace(`data-guide-command="java:${id}"`,'')),new RegExp('Missing Java command instruction '+id));
});
test('Clearing reference covers all four real controls with player permissions, UUID selection and pending behavior',()=>{
 const ids=['clearing','clearingreview','clearingapprove','clearingcancel'];
 assert.deepEqual(JAVA_COMMAND_SECTIONS.clearing,ids);
 const body=pages().find(p=>p.id==='commands-java-clearing').body;
 assert.deepEqual([...body.matchAll(/data-guide-command="java:([a-z]+)"/g)].map(m=>m[1]),ids);
 const syntax=['/livingvillages clearing','/livingvillages clearingreview','/livingvillages clearingapprove <worker-uuid>','/livingvillages clearingcancel'];
 for(let i=0;i<ids.length;i++){const c=JAVA_COMMANDS.find(c=>c.id===ids[i]);assert.equal(c.syntax,syntax[i]);assert(body.includes(h(c.syntax)));assert(body.includes(h(c.example)));assert(body.includes(h(c.effect)));}
 assert.match(JAVA_COMMANDS.find(c=>c.id==='clearingapprove').example,/^\/livingvillages clearingapprove [0-9a-f-]{36}$/);
 const cancel=JAVA_COMMANDS.find(c=>c.id==='clearingcancel').effect;
 for(const text of ['your chosen building plan','saved construction progress','tools or harvested items','returned or delivered','cancellation waits for their recovery','saved recovery data'])assert(cancel.includes(text),text);
 assert.doesNotMatch(cancel,/construction recovery journal/);
 for(const text of ['as a player','nearest settlement must be friendly','128 blocks','not from the server console','No cheats or operator permission','/lv','local frozen survey','chunks loaded','32 plan cells','living loaded Miner or Lumberjack','worker UUID, not a resident number','idle','commissioned design unchanged','native harvesting with real tool wear and storage','approval authorizes native harvest only after safety and storage checks','your chosen building plan','saved construction progress','cancellation waits for their recovery','unpaid project','paid construction','matching world backup'])assert(body.includes(text),text);
});
test('All four clearing instructions remain required and the exact-once grouping rejects missing or duplicate entries',()=>{
 const ids=['clearing','clearingreview','clearingapprove','clearingcancel'];
 const html=pages().map(p=>p.body).join('\n');
 for(const id of ids)assert.throws(()=>verifyCommandReference(process.cwd(),html.replace(`data-guide-command="java:${id}"`,'')),new RegExp('Missing Java command instruction '+id));
 const original=JAVA_COMMAND_SECTIONS.clearing;
 try{for(const id of ids){
  JAVA_COMMAND_SECTIONS.clearing=original.filter(value=>value!==id);
  assert.throws(pages,/Every Java command needs exactly one instruction group/,`missing ${id}`);
  JAVA_COMMAND_SECTIONS.clearing=[...original,id];
  assert.throws(pages,/Every Java command needs exactly one instruction group/,`duplicate ${id}`);
 }}finally{JAVA_COMMAND_SECTIONS.clearing=original;}
 assert.doesNotThrow(pages);
});
test('Company convoy instructions use one explicit group and preserve physical recovery boundaries',()=>{
 const ids=['caravans','charter','caravancancel','caravancollector','caravanarchive'];
 assert.deepEqual(JAVA_COMMAND_SECTIONS.caravans,ids);
 const body=pages().find(p=>p.id==='commands-java-caravans').body;
 for(const id of ids)assert.equal(body.split(`data-guide-command="java:${id}"`).length-1,1,id);
 assert(body.toLowerCase().includes('two real pack animals'));
 for(const text of ['eight neutral company crew','Already published or looted items are never regenerated','Original private physical proofs','Never delete the convoy journal','New Trader and CaravanCrew economic services are separate planned work'])assert(body.includes(text),text);
 const charter=JAVA_COMMANDS.find(c=>c.id==='charter').effect;
 for(const text of ['saved recipe of one to five full cargo bags','each with 27 real stacks','no player-depot stock or carried items are required or taken','physically consumed cargo becomes builder resource credit once','no second public item copy','Older already-funded store shipments retain their original physical delivery and recovery'])assert(charter.includes(text),text);
 assert(!charter.includes('27 occupied source slots'),'New production must not require occupied player-store slots');
 for(const text of ['reserve earned support at half the normal autonomous rate before issuing a shipment','a lost shipment does not refund that reservation','original animal or checked private custody','Those outcomes are exclusive','Older store-funded manifests keep physical recipient delivery','original stores needed by older store-funded shipments or recovery collectors','Player stores remain accessible'])assert(body.includes(text),text);
 const html=pages().map(p=>p.body).join('\n');
 for(const id of ids)assert.throws(()=>verifyCommandReference(process.cwd(),html.replace(`data-guide-command="java:${id}"`,'')),new RegExp('Missing Java command instruction '+id));
});

test('Integrated clearing refuses unfinished Miner, timber delivery and renewal assignments before mutation',()=>{
 const source=name=>readFileSync(new URL(`../java/src/main/java/com/humor4fun/livingvillages/${name}.java`,import.meta.url),'utf8');
 const orders=source('ClearingOrders');
 const guard=orders.split('static void requireCrewAvailable(')[1].split('static void approve(')[0];
 for(const marker of ['MineCustody.pending(worker)','WorkerMining.ordered(worker)','getBoolean("timberDelivery")','contains("renewRoot")'])assert(guard.includes(marker),marker);
 const approval=orders.split('static void approve(')[1];
 assert(approval.indexOf('requireCrewAvailable(worker)')<approval.indexOf('o.getAsJsonObject("crew").addProperty'));
 const harvest=source('ClearingHarvest');
 const entry=harvest.split('String begin(')[1].split('static void safeFace(')[0];
 assert(entry.indexOf('requireMineIdle(worker)')<entry.indexOf('journal.issue'));
 for(const marker of ['MineCustody.pending(worker)','WorkerMining.ordered(worker)','getBoolean("timberDelivery")','contains("renewRoot")'])assert(entry.includes(marker),marker);
 const mining=source('WorkerMining').split('static boolean ordered(')[1].split('static String report(')[0];
 for(const marker of ['worker.role().equals("miner")','contains("site")','getInt("cursor") <','contains("excavate") ? 1 : 128'])assert(mining.includes(marker),marker);
 const role=source('WorkerEntity').split('public void role(String role)')[1].split('getDataTracker().set(ROLE, role)')[0];
 for(const marker of ['MineCustody.pending(this)','WorkerMining.ordered(this)','FactionCustody.requireIdle(this)','getBoolean("timberDelivery")','contains("renewRoot")'])assert(role.includes(marker),marker);
 assert(role.indexOf('if (role.equals(role())) return')<role.indexOf('WorkerMining.ordered(this)'));
 const commands=source('VillageCommands');
 const clearStarts=[...commands.matchAll(/root\.then\(\s*literal\("clear"\)/g)];
 assert.equal(clearStarts.length,1,'One actual clear command registration');
 const clear=commands.slice(clearStarts[0].index);
 const renewal=clear.indexOf('worker.work.contains("renewRoot")');
 const reset=clear.indexOf('worker.work = new net.minecraft.nbt.NbtCompound()');
 assert(renewal>=0&&reset>=0&&renewal<reset,'Renewal refusal precedes explicit order reset');
 const recover=source('MineCustody').split('static void recover(')[1];
 assert(!recover.includes('WorkerMining.ordered('));assert(!recover.includes('ClearingToolIssue.busy('));
 const fixture=readFileSync(new URL('../java/src/gametest/java/com/humor4fun/livingvillages/ClearingSourceGameTests.java',import.meta.url),'utf8').split('void retainedNativeMineReceiptExcludesClearingAndClearingExcludesNewMineDebit(')[1].split('private static void collisionRefused(')[0];
 for(const marker of ['MineCustody.recover(', 'worker.work.putInt("cursor",1);ClearingOrders.requireCrewAvailable(worker)', 'List.of("timberDelivery","renewRoot")','backend.begin(', 'backend.step(', 'backend.retire('])assert(fixture.includes(marker),marker);
 const registration=JSON.parse(readFileSync(new URL('../java/src/gametest/resources/fabric.mod.json',import.meta.url),'utf8')).entrypoints;
 for(const name of ['CaravanGameTests','LumberjackGameTests','ClearingSourceGameTests','MinerGameTests'])assert(registration['fabric-gametest'].includes(`com.humor4fun.livingvillages.${name}`),name);
 assert(registration.server.includes('com.humor4fun.livingvillages.ClearingRestartServer'));
});
