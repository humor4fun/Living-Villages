import test from 'node:test';
import assert from 'node:assert/strict';
import {organizeSupplyPages,ECONOMIC_CHAPTERS} from '../guidebook/supply.mjs';
import {verifySupplyGuide} from '../tools/guidebook/supply.mjs';
test('Economic ordering keeps interaction/workshop directories early and every existing page/appendix once',()=>{
 const pages=[{id:'cover',topic:'welcome'},{id:'player-controls',topic:'welcome'},{id:'toolkit',topic:'workshop'},{id:'useful-objects',topic:'workshop'},{id:'first-village',topic:'villages'},{id:'quarry',topic:'machinery'},{id:'food-profile',topic:'buildings',supplyGroup:'food'},{id:'ore-profile',topic:'people',supplyGroup:'materials'},{id:'appendix',topic:'index',appendix:true},...ECONOMIC_CHAPTERS.map(g=>({id:'economy-'+g.id,topic:'buildings',supplyGroup:g.id,economicChapter:true}))];
 const ordered=organizeSupplyPages(pages);assert.equal(new Set(ordered.map(p=>p.id)).size,pages.length);const index=id=>ordered.findIndex(p=>p.id===id);assert(index('player-controls')<index('toolkit'));assert(index('useful-objects')<index('first-village'));assert(index('first-village')<index('economy-food'));assert(index('food-profile')<index('ore-profile'));assert(index('economy-materials')<index('quarry'));assert.equal(ordered.at(-1).id,'appendix');
});
test('Guide validation refuses an appendix-only classification that leaves real profiles in a different order',()=>{
 const F={supplyGraph:{groups:ECONOMIC_CHAPTERS,nodes:[{kind:'building',key:'bakery',group:'food',order:10,name:'Bakery'},{kind:'building',key:'windmill',group:'food',order:20,name:'Windmill'}]}},manifest={supply:{groups:ECONOMIC_CHAPTERS.map(g=>g.id),buildingOrder:['bakery','windmill'],professionOrder:[]}};
 assert.throws(()=>verifySupplyGuide(F,'<section data-building="windmill"></section><section data-building="bakery"></section>',manifest),/Building profiles must follow/);
});
