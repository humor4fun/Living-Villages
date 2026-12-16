import fs from 'node:fs';
import assert from 'node:assert/strict';
import {PROJECTS} from '../packs/living_villages_bp/scripts/domain.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
const args=process.argv.slice(2);
assert(args.length===0||(args.length===1&&args[0]==='--check'),'Usage: node tools/generate_supply_graph.mjs [--check]');
const issues=JSON.parse(fs.readFileSync('docs/implementation/issues.json')).issues;
const plans=['buildings','professions'].flatMap(name=>JSON.parse(fs.readFileSync(`docs/implementation/${name}.json`)).map(p=>({key:p.key,group:p.group,title:p.title,summary:p.summary,inputs:p.inputs,outputs:p.outputs,staff:p.staff,equipment:p.equipment,issue:issues[p.key]?.number})));
assert.equal(plans.length,134);assert.equal(new Set(plans.map(p=>p.key)).size,134);
for(const p of plans){assert(Number.isInteger(p.issue),p.key);for(const field of ['inputs','outputs','staff','equipment'])assert(Array.isArray(p[field])&&p[field].length,p.key+' '+field);}
const hosts=Object.fromEntries(PROJECTS.map(p=>[p.id,[...new Set(p.variants.flatMap(variant=>workplacesFor({id:p.id,variant,decorVersion:3,layoutSeed:0}).map(slot=>slot.role)))]]));
const file='packs/living_villages_bp/scripts/supply-plans.js';
const output='// Generated from tracked implementation plans. These proposed services are NOT runtime implementations.\nexport const SUPPLY_PLANS='+JSON.stringify(plans,null,2)+';\nexport const SUPPLY_HOSTS='+JSON.stringify(hosts,null,2)+';\n';
if(args.includes('--check'))assert.equal(fs.readFileSync(file,'utf8'),output,'Supply plan source is stale; run node tools/generate_supply_graph.mjs');else fs.writeFileSync(file,output);
console.log('Verified 89 building and 45 role supply plans.');
