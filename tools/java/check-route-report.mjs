import fs from 'node:fs';
import assert from 'node:assert/strict';
const manifest=JSON.parse(fs.readFileSync('java/src/gametest/resources/fabric.mod.json','utf8'));
const registered=manifest.entrypoints['fabric-gametest'];
for(const name of ['VillageGameTests','SettlementGameTests','SupplyGraphGameTests','SurveyPreviewGameTests','CustodyGameTests','HarvestRecoveryGameTests','GravePersistenceGameTests','FactionGameTests','FactionCustodyGameTests','RouteGameTests'])
 assert(registered.includes('com.humor4fun.livingvillages.'+name),'Missing GameTest entrypoint '+name);
const source=fs.readFileSync('java/src/gametest/java/com/humor4fun/livingvillages/RouteGameTests.java','utf8');
const names=[...source.matchAll(/@GameTest\([^)]*\)\s+public void (\w+)\(/g)].map(m=>'routegametests.'+m[1].toLowerCase());
assert(names.length>=7,'Expected the complete route scenario set');
assert.equal(new Set(names).size,names.length);
if(process.argv[2]) {
 const xml=fs.readFileSync(process.argv[2],'utf8');
 const cases=[...xml.matchAll(/<testcase\b[^>]*\bname="([^"]+)"[^>]*(?:\/>|>[\s\S]*?<\/testcase>)/g)];
 for(const name of names) {
  const hits=cases.filter(m=>m[1]===name);assert.equal(hits.length,1,'Missing or duplicate route result '+name);
  assert(!/<(?:failure|error|skipped)\b/.test(hits[0][0]),'Route scenario did not pass '+name);
 }
 assert.equal(cases.filter(m=>m[1].startsWith('routegametests.')).length,names.length,'Unexpected route report count');
}
console.log(JSON.stringify({registered,route_count:names.length,route_names:names,report_verified:!!process.argv[2]}));
