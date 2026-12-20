import fs from 'node:fs';
import vm from 'node:vm';
import {SUPPLY_GRAPH,supplyNode,supplyNeighbours} from '../packs/living_villages_bp/scripts/supply-graph.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {organizeSupplyPages,ECONOMIC_CHAPTERS,supplyProfile,supplyAnchor} from '../guidebook/supply.mjs';
import {verifySupplyGuide} from '../tools/guidebook/supply.mjs';
test('Economic ordering keeps interaction/workshop directories early and every existing page/appendix once',()=>{
 const pages=[{id:'cover',topic:'welcome'},{id:'player-controls',topic:'welcome'},{id:'toolkit',topic:'workshop'},{id:'useful-objects',topic:'workshop'},{id:'first-village',topic:'villages'},{id:'quarry',topic:'machinery'},{id:'food-profile',topic:'buildings',supplyGroup:'food'},{id:'ore-profile',topic:'people',supplyGroup:'materials'},{id:'appendix',topic:'index',appendix:true},...ECONOMIC_CHAPTERS.map(g=>({id:'economy-'+g.id,topic:'buildings',supplyGroup:g.id,economicChapter:true}))];
 const ordered=organizeSupplyPages(pages);assert.equal(new Set(ordered.map(p=>p.id)).size,pages.length);const index=id=>ordered.findIndex(p=>p.id===id);assert(index('player-controls')<index('toolkit'));assert(index('useful-objects')<index('first-village'));assert(index('first-village')<index('economy-food'));assert(index('food-profile')<index('ore-profile'));assert(index('economy-materials')<index('quarry'));assert.equal(ordered.at(-1).id,'appendix');
});
test('Guide validation refuses an appendix-only classification that leaves real profiles in a different order',()=>{
 const F={supplyGraph:{groups:ECONOMIC_CHAPTERS,nodes:[{kind:'building',key:'bakery',group:'food',order:10,name:'Bakery'},{kind:'building',key:'windmill',group:'food',order:20,name:'Windmill'}]}},manifest={supply:{groups:ECONOMIC_CHAPTERS.map(g=>g.id),buildingOrder:['bakery','windmill'],professionOrder:[]}};
 assert.throws(()=>verifySupplyGuide(F,'<section data-building="windmill"></section><section data-building="bakery"></section>',manifest),/Building profiles must follow/);
});


test('Actual Farmer profession profile labels crop orders implemented and keeps future food services planned',()=>{
 const owner=supplyNode('role:farmer'),service=supplyNode('service:farmer_orders');
 assert.equal(service.owner,owner.id);assert.equal(service.planned,false);
 const html=supplyProfile('profession','farmer',{});
 assert.equal(html,supplyProfile('role','farmer',{}),'Actual role and profession callers agree');
 assert(html.includes('<strong>Implemented:</strong>'));assert(!html.includes('<strong>Planned:'));
 assert(html.includes('data-supply-service="service:farmer_orders"'));assert(html.includes('data-supply-status="implemented"'));
 for(const text of ['native produce quotas','harvest-cycle rotation','planting-item minima before export','Crops grow naturally','same-chunk physical field store','Bedrock uses the carried pack','Shop credits are separate','Miller, Cook and expanded granary services remain planned'])assert(html.includes(text),text);
 assert(html.includes('href="#economy-food"'));
 const links=supplyNeighbours(owner.id,'upstream').filter(({node:n})=>['building','profession','special'].includes(n.kind)).slice(0,3);assert(links.length);
 for(const {node} of links)assert(html.includes('href="#'+supplyAnchor(node)+'"'),node.id);
});

test('Native trades and free clinic care do not relabel planned expanded profiles',()=>{
 for(const [kind,id] of [['profession','miller'],['profession','healer'],['building','granary']]){
  const owner=supplyNode((kind==='building'?'building:':'role:')+id),service=SUPPLY_GRAPH.nodes.find(n=>n.owner===owner.id&&n.kind==='service');
  assert.equal(service.planned,true);const html=supplyProfile(kind,id,{});
  assert(html.includes('<strong>Planned:</strong>'));assert(html.includes('data-supply-status="planned"'));assert(html.includes('data-supply-service="'+service.id+'"'));assert(!html.includes('<strong>Implemented:'));
 }
 assert.equal(supplyNode('service:trade:baker').planned,false);assert.equal(supplyNode('service:clinic').planned,false);
});

test('Actual profile source covers every building, profession and special economic owner with explicit classification',()=>{
 const owners=SUPPLY_GRAPH.nodes.filter(n=>['building','profession','special'].includes(n.kind));assert.equal(owners.length,134);
 for(const owner of owners){
  const services=SUPPLY_GRAPH.nodes.filter(n=>n.owner===owner.id&&n.kind==='service');
  if(owner.id==='building:tailor'){
   assert.equal(services.length,0,'Tailor profession retains the only physical service ownership');
   const hosted=supplyNode('service:tailor_commission');assert.equal(hosted.owner,'role:tailor');assert(owner.services.includes(hosted.id));assert(SUPPLY_GRAPH.edges.some(e=>e.from===owner.id&&e.to===hosted.id&&e.kind==='hosts'&&e.status==='implemented'));services.push(hosted);
  }
  assert.equal(services.length,1,owner.id);
  const service=services[0],html=supplyProfile(owner.kind,owner.key,{});
  assert(html.includes('data-supply-profile="'+owner.id+'"'),owner.id);assert(html.includes('data-economic-group="'+owner.group+'"'),owner.id);assert(html.includes('href="#economy-'+owner.group+'"'),owner.id);
  assert(html.includes('data-supply-service="'+service.id+'"'),owner.id);assert(html.includes('data-supply-status="'+(service.planned?'planned':'implemented')+'"'),owner.id);
  assert(!html.includes('undefined'),owner.id);
 }
 assert.throws(()=>supplyProfile('profession','missing-required-profile',{}),/Missing economic profile/);
});

// Evaluate the SAME authored function body with damaged graph fixtures. The
// production graph is deeply frozen; no production/test dependency injection or
// duplicated renderer masks missing required data.
const profileSource=fs.readFileSync(new URL('../guidebook/supply.mjs',import.meta.url),'utf8');
const profileBody=profileSource.slice(profileSource.indexOf('export function supplyProfile('),profileSource.indexOf('export function supplyPages(')).replace('export function','function');
function invalidProfile(mutate,kind='profession',id='farmer'){
 const graph=structuredClone(SUPPLY_GRAPH);mutate(graph);
 const render=vm.runInNewContext(profileBody+'\nsupplyProfile',{SUPPLY_GRAPH:graph,SUPPLY_GROUPS:graph.groups,supplyNode:id=>graph.nodes.find(n=>n.id===id),supplyNeighbours,supplyAnchor});
 return ()=>render(kind,id,{});
}
test('Economic profiles reject missing or ambiguous required owned services',()=>{
 assert.throws(invalidProfile(g=>g.nodes=g.nodes.filter(n=>n.id!=='service:farmer_orders')),/Expected exactly one owned economic service/);
 assert.throws(invalidProfile(g=>g.nodes.push({...g.nodes.find(n=>n.id==='service:farmer_orders'),id:'service:duplicate_farmer'})),/Expected exactly one owned economic service/);
});
test('Economic profiles reject missing required classification, names and implemented descriptions',()=>{
 for(const mutate of [g=>g.groups=g.groups.filter(n=>n.id!=='food'),g=>g.groups.find(n=>n.id==='food').name='',g=>delete g.nodes.find(n=>n.id==='service:farmer_orders').planned,g=>delete g.nodes.find(n=>n.id==='service:farmer_orders').id,g=>g.nodes.find(n=>n.id==='service:farmer_orders').name=' '])assert.throws(invalidProfile(mutate),/Missing economic service classification/);
 for(const value of [undefined,'',' '])assert.throws(invalidProfile(g=>g.nodes.find(n=>n.id==='service:farmer_orders').description=value),/Missing implemented economic service description/);
 assert.throws(invalidProfile(g=>{const service=g.nodes.find(n=>n.id==='service:farmer_orders');service.planned=true;service.name=' ';}),/Missing economic service classification/);
 assert.throws(invalidProfile(g=>{const service=g.nodes.find(n=>n.id==='service:farmer_orders');service.planned=true;service.name='Farmer:   ';}),/Missing planned economic service description/);
});

test('Implemented Storekeeper profile renders real sorting, targets and accessible physical stock',()=>{
 const node=supplyNode('role:storekeeper'),service=supplyNode('service:storekeeping');
 assert.equal(service.owner,node.id);assert.equal(service.planned,false);
 const html=supplyProfile('role','storekeeper',{});
 assert.match(html,/<strong>Implemented:<\/strong>/);assert(!html.includes('<strong>Planned:'));
 assert(html.includes('data-supply-service="service:storekeeping"'));assert(html.includes('data-supply-status="implemented"'));
 for(const text of ['native category sorting','public stock targets','explicit links','Physical stock is separate from shop credits','Shortage and surplus orders reflect current native contents','players can freely open linked stores'])assert(html.includes(text),text);
 assert(!/planned:|visitor|tax|purchase authority/i.test(html));
 assert(html.includes('href="#economy-logistics"'));
 for(const {node:upstream} of supplyNeighbours(node.id,'upstream').filter(({node:n})=>['building','profession','special'].includes(n.kind)).slice(0,3))assert(html.includes('href="#'+supplyAnchor(upstream)+'"'));
 assert(html.includes('href="#building-granary"'),'Retain the real workplace economic link');
});
test('Existing trades and clinic care do not relabel still-planned expanded service profiles',()=>{
 for(const [kind,id] of [['role','miller'],['role','healer'],['building','granary']]){
  const node=supplyNode((kind==='building'?'building:':'role:')+id),planned=SUPPLY_GRAPH.nodes.find(n=>n.owner===node.id&&n.kind==='service');assert.equal(planned.planned,true);
  const html=supplyProfile(kind,id,{});assert(html.includes('<strong>Planned:</strong>'));assert(html.includes('data-supply-status="planned"'));assert(html.includes('data-supply-service="'+planned.id+'"'));assert(!html.includes('<strong>Implemented:'));
 }
 assert.equal(supplyNode('service:trade:baker').planned,false,'Native trades are a separate implemented service');
 assert.equal(supplyNode('service:clinic').planned,false,'Free care is a separate implemented service');
});
test('Actual guide profile callers cover every economic owner with required service metadata',()=>{
 const owners=SUPPLY_GRAPH.nodes.filter(n=>['building','profession','special'].includes(n.kind));
 assert.equal(owners.length,134);
 for(const node of owners){
  const html=supplyProfile(node.kind==='building'?'building':'role',node.key,{}),service=node.id==='building:tailor'?supplyNode('service:tailor_commission'):SUPPLY_GRAPH.nodes.find(n=>n.owner===node.id&&n.kind==='service');
  assert(html.includes('data-supply-profile="'+node.id+'"'),node.id);assert(html.includes('href="#economy-'+node.group+'"'),node.id);
  assert(html.includes('data-supply-status="'+(service.planned?'planned':'implemented')+'"'),node.id);
 }
 assert.throws(()=>supplyProfile('role','missing-required-profile',{}),/Missing economic profile/);
});

test('Integrated Storekeeper Farmer and Baker profiles name only their implemented native work',()=>{
 for(const [role,service] of [['storekeeper','service:storekeeping'],['farmer','service:farmer_orders'],['baker','service:baker_bread']]){
  const html=supplyProfile('role',role,{});assert(html.includes('<strong>Implemented:</strong>'));assert(html.includes('data-supply-service="'+service+'"'));assert(!html.includes('<strong>Planned:'));
 }
 const html=supplyProfile('role','baker',{}),bakery=supplyProfile('building','bakery',{});
 for(const text of ['3 plain wheat','reusable native bundle','unused ingredients','no fuel or tools','Flour, cakes and other baking recipes remain planned','shop stock is separate'])assert(html.includes(text),text);
 assert(bakery.includes('data-supply-service="service:bakery_bread"'));assert(bakery.includes('<strong>Implemented:</strong>'));
 assert.equal(supplyNode('service:planned:profession:miller').planned,true);assert(!supplyNode('service:planned:profession:baker'));
});

test('Tailor profession ownership and explicit workshop hosting render the same real commission service',()=>{
 const canonical=supplyNode('service:tailor_commission'),building=supplyNode('building:tailor');
 assert.equal(canonical.owner,'role:tailor');assert.equal(SUPPLY_GRAPH.nodes.filter(n=>n.owner==='role:tailor'&&n.kind==='service').length,1);assert.equal(SUPPLY_GRAPH.nodes.filter(n=>n.owner==='building:tailor'&&n.kind==='service').length,0);
 assert(building.services.includes(canonical.id));
 for(const kind of ['profession','building']){
  const html=supplyProfile(kind,'tailor',{});assert(html.includes('data-supply-service="service:tailor_commission"'));assert(html.includes('data-supply-status="implemented"'));assert(html.includes('href="#economy-textiles"'));
  for(const text of ['Native banner','Bandages','no healing','no automatic fitting'])assert(html.includes(text),text);
 }
});
test('Tailor building profile rejects missing or ambiguous host evidence and changed profession ownership',()=>{
 const broken=[
  g=>g.edges=g.edges.filter(e=>!(e.from==='building:tailor'&&e.to==='service:tailor_commission'&&e.kind==='hosts')),
  g=>g.nodes.find(n=>n.id==='building:tailor').services=[],
  g=>g.nodes.find(n=>n.id==='service:tailor_commission').building='bakery',
  g=>g.nodes.find(n=>n.id==='service:tailor_commission').owner='building:market',
  g=>g.nodes.find(n=>n.id==='service:tailor_commission').staff=[],
  g=>{const service=g.nodes.find(n=>n.id==='service:tailor_commission');service.owner='role:farmer';service.staff=['role:farmer'];},
  g=>{g.edges.find(e=>e.from==='building:tailor'&&e.to==='service:tailor_commission'&&e.kind==='hosts').status='planned';},
  g=>{const other={...g.nodes.find(n=>n.id==='service:tailor_commission'),id:'service:ambiguous_tailor'};g.nodes.push(other);g.nodes.find(n=>n.id==='building:tailor').services.push(other.id);g.edges.push({from:'building:tailor',to:other.id,kind:'hosts',status:'implemented'});}
 ];
 for(const mutate of broken)assert.throws(invalidProfile(mutate,'building','tailor'),/Expected exactly one owned economic service or explicit building-host reference/);
});
