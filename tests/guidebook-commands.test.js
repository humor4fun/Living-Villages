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
 for(const text of ['as a player','nearest settlement must be friendly','128 blocks','not from the server console','No cheats or operator permission','/lv','local frozen survey','chunks loaded','32 plan cells','living loaded Miner or Lumberjack','worker UUID, not a resident number','idle','commissioned design unchanged','does not start destructive clearing','approval spends no tools and removes no blocks','your chosen building plan','saved construction progress','cancellation waits for their recovery','unpaid project','paid construction','matching world backup'])assert(body.includes(text),text);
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
