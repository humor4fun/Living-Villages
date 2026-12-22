import test from 'node:test';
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
