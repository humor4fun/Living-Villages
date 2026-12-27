import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {facts,renderSourcePaths} from '../tools/guidebook/data.mjs';
import {illustrationSources} from '../tools/guidebook/render-catalog.mjs';
import {authoredIllustrations,illustrationHelpers,verifyIllustrationBadges} from '../tools/guidebook/illustrations.mjs';
import {mechanics} from '../guidebook/content.mjs';
import {supplyProfile,supplyAnchor} from '../guidebook/supply.mjs';
import {SUPPLY_GRAPH,supplyNode,supplyNeighbours} from '../packs/living_villages_bp/scripts/supply-graph.js';
import {HERBAL_RECIPES} from '../packs/living_villages_bp/scripts/herbalist.js';
import {SERVICE_DEFINITIONS} from '../packs/living_villages_bp/scripts/service-orders.js';

const F=facts(),sources=illustrationSources(F),art=illustrationHelpers(F,String);
test('Herbalist authored SVG is an exact registered source used by the real mechanics page',()=>{
 const registered=authoredIllustrations.filter(s=>s.key==='herbalist-orders');assert.equal(registered.length,1);
 const source=registered[0];assert.deepEqual(source,{key:'herbalist-orders',file:'herbalist-orders.svg',source:'guidebook/assets/herbalist-orders.svg',kind:'schematic'});
 assert(renderSourcePaths().includes(source.source),'Include authored SVG bytes in existing guide source fingerprints');
 const svg=fs.readFileSync(source.source,'utf8');assert(svg.startsWith('<svg'));for(const label of ['Real Herbalist clinic orders','complete recipe','Public clinic chest','Free basic Healer care stays available'])assert(svg.includes(label),label);
 const U=new Proxy({h:String,fig:art.fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png',steps:rows=>JSON.stringify(rows)},{get:(t,k)=>t[k]??(()=> '')});
 const page=mechanics(F,U).find(p=>p.id==='herbalist-clinic-supplies');assert(page);assert(page.body.includes('data-diagram-key="herbalist-orders"'));assert(page.body.includes('assets/'+source.file));verifyIllustrationBadges(F,page.body,sources);
 for(const text of ['1 honey block + 4 glass bottles + 1 dandelion','1 brown mushroom + 1 red mushroom + 1 bowl + 1 poppy','Free basic Healer treatment remains unchanged','Flowers do not multiply'])assert(page.body.includes(text),text);
});
test('Herbalist diagram registration preserves closed-registry and exact source-binding refusals',()=>{
 const html=art.fig('herbalist-orders.svg','Real recipe custody');verifyIllustrationBadges(F,html,sources);
 assert.throws(()=>art.fig('unregistered-herbalist.svg','Unknown'),/Register guide illustration/);
 assert.throws(()=>art.fig('herbalist-orders.png','Wrong suffix'),/registered authored illustration file/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('data-diagram-key="herbalist-orders"',''),sources),/source binding/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('data-diagram-key="herbalist-orders"','data-diagram-key="foreign"'),sources),/source binding/);
 assert.throws(()=>verifyIllustrationBadges(F,'<img src="assets/herbalist-orders.svg">',sources),/Bind every authored illustration/);
});
test('One owned Herbalist economic profile retains both actual recipe services and native ingredient/output flows',()=>{
 const owned=SUPPLY_GRAPH.nodes.filter(n=>n.owner==='role:herbalist'&&n.kind==='service');assert.equal(owned.length,1);const profile=owned[0];assert.equal(profile.id,'service:herbalist_orders');assert.equal(profile.planned,false);
 const html=supplyProfile('role','herbalist',{});assert(html.includes('data-supply-service="'+profile.id+'"'));assert(html.includes('<strong>Implemented:</strong>'));
 assert.deepEqual(profile.services,Object.keys(HERBAL_RECIPES).map(id=>'service:'+id));
 for(const id of Object.keys(HERBAL_RECIPES)){
  const definition=SERVICE_DEFINITIONS[id],recipe=supplyNode('service:'+id);assert(definition);assert.equal(recipe.planned,false);assert.equal(recipe.owner,profile.id);assert.equal(recipe.runtime,'herbalist');
  assert.deepEqual(recipe.inputs,definition.inputs.map(s=>'resource:'+s.item));assert.deepEqual(recipe.outputs,definition.outputs.map(s=>'resource:'+s.item));
  assert(SUPPLY_GRAPH.nodes.find(n=>n.id==='role:herbalist').services.includes(recipe.id));
  assert(SUPPLY_GRAPH.edges.some(e=>e.from===profile.id&&e.to===recipe.id&&e.kind==='recipe'&&e.status==='implemented'));
  for(const resource of recipe.inputs)assert(profile.inputs.includes(resource));for(const resource of recipe.outputs)assert(profile.outputs.includes(resource));
 }
 assert(!supplyNode('service:planned:profession:herbalist'),'Do not retain a conflicting planned owner for the implemented limited scope');
 for(const text of ['4 native honey bottles','1 native mushroom stew','Poison only','hungry survival player','Flowers do not multiply','retain metadata','Free basic clinic care stays free','expanded Healer treatment remains planned'])assert(html.includes(text),text);
 for(const id of ['service:planned:profession:healer','service:planned:building:doctor'])assert.equal(supplyNode(id).planned,true,id);
 assert(!supplyNode('service:planned:profession:miller'),'Keep the merged real Miller service implemented');
 assert.equal(supplyNode('service:miller_flour').planned,false);
 assert.equal(supplyNode('service:clinic').planned,false);assert.deepEqual(supplyNode('service:clinic').inputs,[],'Basic care remains free');
});
test('Herbalist profiles still reject missing or competing owned services instead of selecting one silently',()=>{
 const source=fs.readFileSync('guidebook/supply.mjs','utf8'),body=source.slice(source.indexOf('export function supplyProfile('),source.indexOf('export function supplyPages(')).replace('export function','function');
 for(const remove of [true,false]){
  const graph=structuredClone(SUPPLY_GRAPH);
  if(remove)graph.nodes=graph.nodes.filter(n=>n.id!=='service:herbalist_orders');else graph.nodes.find(n=>n.id==='service:herbal_honey').owner='role:herbalist';
  const render=vm.runInNewContext(body+'\nsupplyProfile',{SUPPLY_GRAPH:graph,SUPPLY_GROUPS:graph.groups,supplyNode:id=>graph.nodes.find(n=>n.id===id),supplyNeighbours,supplyAnchor});
  assert.throws(()=>render('role','herbalist',{}),/Expected exactly one owned economic service/);
 }
});
