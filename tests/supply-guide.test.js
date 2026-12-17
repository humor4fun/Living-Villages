import test from 'node:test';
import assert from 'node:assert/strict';
import {organizeSupplyPages,ECONOMIC_CHAPTERS,supplyProfile,supplyAnchor} from '../guidebook/supply.mjs';
import {SUPPLY_GRAPH,supplyNode,supplyNeighbours} from '../packs/living_villages_bp/scripts/supply-graph.js';
import {verifySupplyGuide} from '../tools/guidebook/supply.mjs';
test('Economic ordering keeps interaction/workshop directories early and every existing page/appendix once',()=>{
 const pages=[{id:'cover',topic:'welcome'},{id:'player-controls',topic:'welcome'},{id:'toolkit',topic:'workshop'},{id:'useful-objects',topic:'workshop'},{id:'first-village',topic:'villages'},{id:'quarry',topic:'machinery'},{id:'food-profile',topic:'buildings',supplyGroup:'food'},{id:'ore-profile',topic:'people',supplyGroup:'materials'},{id:'appendix',topic:'index',appendix:true},...ECONOMIC_CHAPTERS.map(g=>({id:'economy-'+g.id,topic:'buildings',supplyGroup:g.id,economicChapter:true}))];
 const ordered=organizeSupplyPages(pages);assert.equal(new Set(ordered.map(p=>p.id)).size,pages.length);const index=id=>ordered.findIndex(p=>p.id===id);assert(index('player-controls')<index('toolkit'));assert(index('useful-objects')<index('first-village'));assert(index('first-village')<index('economy-food'));assert(index('food-profile')<index('ore-profile'));assert(index('economy-materials')<index('quarry'));assert.equal(ordered.at(-1).id,'appendix');
});
test('Guide validation refuses an appendix-only classification that leaves real profiles in a different order',()=>{
 const F={supplyGraph:{groups:ECONOMIC_CHAPTERS,nodes:[{kind:'building',key:'bakery',group:'food',order:10,name:'Bakery'},{kind:'building',key:'windmill',group:'food',order:20,name:'Windmill'}]}},manifest={supply:{groups:ECONOMIC_CHAPTERS.map(g=>g.id),buildingOrder:['bakery','windmill'],professionOrder:[]}};
 assert.throws(()=>verifySupplyGuide(F,'<section data-building="windmill"></section><section data-building="bakery"></section>',manifest),/Building profiles must follow/);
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
 for(const [kind,id] of [['role','baker'],['role','healer'],['building','granary']]){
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
  const html=supplyProfile(node.kind==='building'?'building':'role',node.key,{}),service=SUPPLY_GRAPH.nodes.find(n=>n.owner===node.id&&n.kind==='service');
  assert(html.includes('data-supply-profile="'+node.id+'"'),node.id);assert(html.includes('href="#economy-'+node.group+'"'),node.id);
  assert(html.includes('data-supply-status="'+(service.planned?'planned':'implemented')+'"'),node.id);
 }
 assert.throws(()=>supplyProfile('role','missing-required-profile',{}),/Missing economic profile/);
});
