import fs from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
import {JAVA_COMMANDS,BEDROCK_EVENTS} from '../../guidebook/java.mjs';
export function verifyCommandReference(root,html){
 const java=['VillageCommands.java','PublicSpaceCommands.java'].map(file=>fs.readFileSync(path.join(root,'java/src/main/java/com/humor4fun/livingvillages',file),'utf8')).join('\n');
 const registered=new Set([...java.matchAll(/literal\s*\(\s*"([a-z]+)"\s*\)/g)].map(m=>m[1]).filter(id=>id!=='lv'));
 for(const [,id] of java.matchAll(/root\s*\.\s*then\s*\(\s*order\s*\(\s*"([a-z]+)"/g))registered.add(id);
 // A literal action list registers each name through the same command builder.
 // Reject expressions in that list instead of silently overlooking commands.
 for(const [,variable,list] of java.matchAll(/for\s*\(\s*String\s+(\w+)\s*:\s*List\.of\(([^)]*)\)\s*\)\s*root\.then\(\s*literal\(\s*\1\s*\)/g)){
  assert(/^\s*"[a-z]+"(?:\s*,\s*"[a-z]+")*\s*$/.test(list),'Public command action lists must contain literal names: '+variable);
  for(const [,id] of list.matchAll(/"([a-z]+)"/g))registered.add(id);
 }
 assert.deepEqual([...registered].sort(),JAVA_COMMANDS.map(c=>c.id).sort(),'Document every public Java command and remove commands that no longer exist.');
 assert(/literal\s*\(\s*"lv"\s*\)\s*\.\s*redirect\s*\(/.test(java),'Check the documented /lv alias against its registration.');
 for(const c of JAVA_COMMANDS){assert(html.includes('data-guide-command="java:'+c.id+'"'),'Missing Java command instruction '+c.id);assert(c.syntax.startsWith('/livingvillages'),'Use the real Java command prefix');}
 const bedrock=fs.readdirSync(path.join(root,'packs/living_villages_bp/scripts')).filter(f=>f.endsWith('.js')).map(f=>fs.readFileSync(path.join(root,'packs/living_villages_bp/scripts',f),'utf8')).filter(source=>source.includes('scriptEventReceive'));
 const events=new Set();
 for(const source of bedrock){
  for(const [,id] of source.matchAll(/event\.id\s*[!=]={2}\s*"(living_villages:[a-z_]+)"/g))events.add(id);
  for(const [,list] of source.matchAll(/\[([^\]]+)\]\.includes\(event\.id\)/g))for(const [,id] of list.matchAll(/"(living_villages:[a-z_]+)"/g))events.add(id);
 }
 assert.deepEqual([...events].sort(),[...BEDROCK_EVENTS].sort(),'Keep the Bedrock script-event reference synchronized.');
 for(const id of BEDROCK_EVENTS)assert(html.includes('data-guide-command="bedrock:'+id+'"'),'Missing Bedrock command instruction '+id);
 // Bedrock requires a payload even when the receiving handler ignores it.
 for(const [,example] of html.matchAll(/<code>(\/scriptevent living_villages:[^<]+)<\/code>/g))assert(/^\/scriptevent living_villages:[a-z_]+\s+\S/.test(example),'Script-event examples need the required message: '+example);
 return {java:registered.size,bedrock:events.size};
}
