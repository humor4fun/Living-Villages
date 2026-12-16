import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {facts} from '../tools/guidebook/data.mjs';
import {mechanics} from '../guidebook/content.mjs';
import {AUTONOMY} from '../packs/living_villages_bp/scripts/autonomy.js';
import {CARAVAN} from '../packs/living_villages_bp/scripts/caravans.js';
import {MAX_BUILDINGS} from '../packs/living_villages_bp/scripts/domain.js';

const h=s=>String(s),F=facts();
const U=new Proxy({h,building:h,fig:(id,label)=>`<figure><img src="${id}" alt="${label}"></figure>`,callout:(title,body)=>`<aside>${title}: ${body}</aside>`,tiles:rows=>rows.flat().join(' ')},{get:(t,k)=>t[k]??(()=> '')});
const pages=mechanics(F,U),page=id=>pages.find(p=>p.id===id).body;

test('Growth timeline distinguishes completed additions, beds and housed residents without building locks',()=>{
 const body=page('growth');
 assert.match(body,/<ol class="growth-timeline"/);
 assert.equal((body.match(/<li>/g)??[]).length,4);
 assert.equal((body.match(/<figure>/g)??[]).length,4);
 assert(body.includes(`${CARAVAN.tradeBuildings} completed add-on buildings per settlement`));
 assert(body.includes(`${MAX_BUILDINGS} completed add-on buildings: settlement capacity`));
 for(const text of ['0 completed add-on buildings required','Count housed managed residents separately','an empty bed is not a resident','not people, beds or vanilla houses','not building unlocks','In Bedrock, both towns','Neither locks your building choices'])assert(body.includes(text),text);
 assert(!body.includes('class="milestones"'));
});

test('Autonomy chart labels runtime-derived minimums and cap on one scale, including realistic blocked work',()=>{
 const body=page('autonomy'),rows=[...body.matchAll(/<section data-autonomy-ticks="(\d+)">[\s\S]*?<strong>([^<]+)<\/strong>[\s\S]*?width:([\d.]+)%/g)];
 assert.deepEqual(rows.map(r=>[Number(r[1]),r[2],Number(r[3])]),[
  [AUTONOMY.normalMinimum,'20 minutes',100*AUTONOMY.normalMinimum/AUTONOMY.maxAway],
  [AUTONOMY.megaMinimum,'2 hours',100*AUTONOMY.megaMinimum/AUTONOMY.maxAway],
  [AUTONOMY.maxAway,'8 hours',100]
 ]);
 for(const text of ['Minimum ordinary-project self-funding','Minimum landmark self-funding','Maximum banked away time','not a completion deadline','cottage selected','lattice tower selected','stopped or suspended world earns no time','missing materials','Return nearby','different pulse sizes and rates','Player deliveries can shorten'])assert(body.includes(text),text);
 assert(!body.includes('class="stat-strip"'));
});

test('Java timing guard and bank cap still match the chart; API implementation remains edition-specific',()=>{
 const source=fs.readFileSync('java/src/main/java/com/humor4fun/livingvillages/SettlementRuntime.java','utf8');
 const guard=source.match(/boolean hold = age < \(project\(t\).*?\? (\d+) : (\d+)\)/);
 assert(guard,'Review guide timing when native funding guard changes');
 assert.deepEqual(guard.slice(1).map(Number),[AUTONOMY.megaMinimum,AUTONOMY.normalMinimum]);
 const bank=source.match(/Math\.min\((\d+), t\.get\("bank"\)\.getAsLong\(\) \+ elapsed\)/);
 assert(bank,'Review guide cap when native bank implementation changes');
 assert.equal(Number(bank[1]),AUTONOMY.maxAway);
});
