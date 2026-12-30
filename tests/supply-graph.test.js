import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {SUPPLY_GRAPH,validateSupplyGraph,supplyNeighbours} from '../packs/living_villages_bp/scripts/supply-graph.js';
import {SUPPLY_PLANS,SUPPLY_HOSTS} from '../packs/living_villages_bp/scripts/supply-plans.js';
import {settlementSupply,supplyDetail} from '../packs/living_villages_bp/scripts/supply-status.js';
import {PROJECTS,availableProjects} from '../packs/living_villages_bp/scripts/domain.js';
import {JOB_ORDER} from '../packs/living_villages_bp/scripts/jobs.js';
import {ROLE_CATALOG} from '../packs/living_villages_bp/scripts/role-catalog.js';
const cases=JSON.parse(fs.readFileSync('java/src/test/resources/supply-observations.json'));
test('Supply graph covers all actual families, professions and four distinct special identities with tracked plan definitions',()=>{
 assert.equal(PROJECTS.length,89);assert.equal(JOB_ORDER.length,41);assert.equal(ROLE_CATALOG.roles.length,45);assert.equal(SUPPLY_PLANS.length,134);
 assert.deepEqual(SUPPLY_GRAPH.nodes.filter(n=>n.kind==='building').map(n=>n.key).sort(),PROJECTS.map(b=>b.id).sort());
 assert.deepEqual(SUPPLY_GRAPH.nodes.filter(n=>n.kind==='profession').map(n=>n.key).sort(),[...JOB_ORDER].sort());
 assert.deepEqual(SUPPLY_GRAPH.nodes.filter(n=>n.kind==='special').map(n=>n.key).sort(),['builder','caravan_crew','citizen','foreman']);
 for(const p of SUPPLY_PLANS){assert(Number.isInteger(p.issue));for(const field of ['inputs','outputs','staff','equipment'])assert(p[field]?.length);}
 assert.equal(Object.keys(SUPPLY_HOSTS).length,89);
 for(const node of SUPPLY_GRAPH.nodes.filter(n=>n.id.startsWith('service:planned:')))assert.equal(node.planned,true);
 assert(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:clinic').description.includes('free'));
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:farmer_orders').planned,false);
 assert(!SUPPLY_GRAPH.nodes.some(n=>n.id==='service:planned:profession:farmer'));
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:miller_flour').planned,false);
 assert(!SUPPLY_GRAPH.nodes.some(n=>n.id==='service:planned:profession:miller'));
 assert.equal(SUPPLY_GRAPH.nodes.find(n=>n.id==='service:baker_bread').planned,false);
 assert(!SUPPLY_GRAPH.nodes.some(n=>n.id==='service:planned:profession:baker'));
});
test('Supply graph rejects missing catalog coverage, dangling references, accidental service claims and unexplained cycles',()=>{
 for(const mutate of [g=>g.nodes.splice(g.nodes.findIndex(n=>n.id==='building:bakery'),1),g=>g.edges.push({from:'missing:source',to:'role:baker'}),g=>g.nodes.find(n=>n.id==='service:planned:profession:cook').inputs.push('missing:ingredient'),g=>g.nodes.find(n=>n.id==='service:planned:profession:cook').planned=false,g=>g.cycles=[],g=>g.nodes.find(n=>n.kind==='service'&&n.owner).owner='missing:owner',g=>g.nodes.find(n=>n.id==='resource:minecraft:wheat').items.push('minecraft:wheat')]){const g=structuredClone(SUPPLY_GRAPH);mutate(g);assert.throws(()=>validateSupplyGraph(g),/Supply graph:/);}
 assert(supplyNeighbours('role:baker').some(({node})=>node.id==='building:bakery'));
 assert(supplyNeighbours('resource:minecraft:wheat','downstream').some(({node})=>node.id==='service:miller_flour'));
 assert.match(SUPPLY_GRAPH.cycles[0].explanation,/Food supports workers/);
});
for(const c of cases)test('Supply counts: shared native/Bedrock vector '+c.id,()=>{
 const before=JSON.stringify(c),report=settlementSupply(c);
 for(const [id,[count,operational]] of Object.entries(c.expect)){assert.equal(report.states[id].count,count,id);assert.equal(report.states[id].operational,operational,id);}
 assert.equal(JSON.stringify(c),before);for(const n of SUPPLY_GRAPH.nodes.filter(n=>n.planned))assert.equal(report.states[n.id].operational,0,n.id);
});
test('Supply observations preserve construction selection, old snapshots, credits and pending journals',()=>{
 const v={id:'empty',name:'Empty',edition:'bedrock',completed:[],residents:[],roster:[],donations:{oak_log:999},pending:{id:'bakery',phase:'initial',terrain:{edits:[['saved','full','snapshot']]}},unfinished:[{id:'bakery'}],palette:null};
 const before=JSON.stringify(v),report=settlementSupply(v);assert.equal(report.states['building:bakery'].count,0);assert.match(supplyDetail(report,'building:bakery'),/unfinished/);assert.equal(JSON.stringify(v),before);
 const free={...v,pending:null};const choices=availableProjects(free).map(p=>p.id+':'+p.variant);settlementSupply(free);assert.deepEqual(availableProjects(free).map(p=>p.id+':'+p.variant),choices);assert(choices.some(p=>p.startsWith('mega_empire:')));
 assert.match(supplyDetail(report,'service:planned:profession:cook'),/Planned service/);
});
test('Wheat and flour bread publish exact distinct ingredient requirements',()=>{
 const by=id=>SUPPLY_GRAPH.nodes.find(n=>n.id===id),wheat=by('service:baker_bread'),flour=by('service:baker_flour');
 assert.deepEqual(wheat.inputs,['resource:minecraft:wheat']);assert.deepEqual(flour.inputs,['resource:living_villages:flour']);
 assert.match(wheat.requirements.inputs.join(' '),/3 plain native wheat/);assert.match(flour.requirements.inputs.join(' '),/3 plain native living_villages:flour/);assert(!/wheat/.test(flour.requirements.inputs.join(' ')));
 const report=settlementSupply({id:'recipe-report',edition:'bedrock',completed:[],roster:[],resources:{},services:{}});
 const flourInputs=supplyDetail(report,flour.id).split('\n').find(line=>line.startsWith('Inputs:'));const wheatInputs=supplyDetail(report,wheat.id).split('\n').find(line=>line.startsWith('Inputs:'));assert.match(flourInputs,/3 plain native living_villages:flour/);assert(!/wheat/.test(flourInputs));assert.match(wheatInputs,/3 plain native wheat/);
 assert.deepEqual(flour.requirements.outputs,wheat.requirements.outputs);assert.deepEqual(flour.requirements.staff,wheat.requirements.staff);assert.deepEqual(flour.requirements.equipment,wheat.requirements.equipment);
});
