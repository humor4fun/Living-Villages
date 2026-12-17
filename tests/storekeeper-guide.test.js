import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {TOPIC_SOURCES,ENTITY_TOPICS,BLOCK_TOPICS,RECIPE_TOPICS} from '../guidebook/coverage.mjs';
import {PROFESSION_NOTES} from '../guidebook/reference.mjs';
import {mechanics} from '../guidebook/content.mjs';
import {machineRecipeCards} from '../guidebook/workshop.mjs';
import {supplyPages} from '../guidebook/supply.mjs';
import {commandPages,JAVA_COMMANDS,BEDROCK_EVENTS} from '../guidebook/java.mjs';
import {verifyCommandReference} from '../tools/guidebook/commands.mjs';
import {CARAVAN} from '../packs/living_villages_bp/scripts/caravans.js';
import {LIMITS,FUELS} from '../packs/living_villages_bp/scripts/machinery.js';
import {AUTONOMY} from '../packs/living_villages_bp/scripts/autonomy.js';
import {MAX_BUILDINGS,MAX_VILLAGES} from '../packs/living_villages_bp/scripts/domain.js';
import {CONTRIBUTION_RATE} from '../packs/living_villages_bp/scripts/economy.js';
import {REINFORCEMENT_RATE} from '../packs/living_villages_bp/scripts/reinforcement.js';
import {STREET_DESIGNS} from '../packs/living_villages_bp/scripts/streetscape.js';
import {ROOM_TYPES,ROOM_LAYOUTS} from '../packs/living_villages_bp/scripts/room-catalog.js';
import {RENDER_THEMES} from '../tools/guidebook/render-themes.mjs';

// Assemble authored mechanic/command strings only. No catalog building generation,
// guide generator, rendered artwork, PDF or artifact writer is invoked.
const h=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const U={h,drillBitRecipe:()=>machineRecipeCards([JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/upgrade_drill_bit.json'))['minecraft:recipe_shaped']],U),name:id=>String(id).replace('minecraft:','').replaceAll('_',' '),fuelRows:()=>Object.entries(FUELS),machineRecipes:()=>machineRecipeCards(['quarry','frame','pipe','pump'].map(file=>JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/'+file+'.json'))['minecraft:recipe_shaped']),U),ingredient:id=>h(id),fig:(asset,caption)=>`<figure data-asset="${h(asset)}">${caption}</figure>`,person:(id,caption)=>`<figure data-person="${h(id)}">${caption}</figure>`,building:id=>id,pillager:id=>id,icon:id=>id,callout:(title,body)=>`<aside><h3>${title}</h3><p>${body}</p></aside>`,steps:rows=>rows.flat().join('\n'),tiles:rows=>rows.flat().join('\n'),table:(head,rows)=>[head,...rows].flat().join('\n')};
const F={caravans:CARAVAN,limits:LIMITS,autonomy:AUTONOMY,maxBuildings:MAX_BUILDINGS,maxVillages:MAX_VILLAGES,contributionRate:CONTRIBUTION_RATE,reinforcementRate:REINFORCEMENT_RATE,streetDesigns:STREET_DESIGNS,renderThemes:RENDER_THEMES,rooms:Object.values(ROOM_TYPES),roomLayouts:ROOM_LAYOUTS};
const pages=mechanics(F,U),commands=commandPages(F,U);
const topics=new Set([...pages,...supplyPages(F,U),...commands].map(p=>p.topic));

test('Every actual gameplay module has a reader-facing coverage topic, including Storekeeper',()=>{
 const scripts=fs.readdirSync('packs/living_villages_bp/scripts').filter(p=>p.endsWith('.js'));
 const documented=new Set(Object.values(TOPIC_SOURCES).flat().map(name=>name+'.js'));
 assert.deepEqual(scripts.filter(name=>!documented.has(name)),[],'Document every gameplay module before the full source gate');
 assert.deepEqual(Object.entries(TOPIC_SOURCES).filter(([,names])=>names.includes('storekeeper')).map(([topic])=>topic),['people']);
 for(const topic of Object.keys(TOPIC_SOURCES))assert(topics.has(topic),'Actual authored topic missing: '+topic);
});
test('Every actual player entity, block and recipe has documented reader-facing coverage',()=>{
 for(const [folder,key,map] of [['entities','minecraft:entity',ENTITY_TOPICS],['blocks','minecraft:block',BLOCK_TOPICS]])for(const name of fs.readdirSync('packs/living_villages_bp/'+folder)){
  const def=JSON.parse(fs.readFileSync(path.join('packs/living_villages_bp',folder,name)))[key],id=def.description.identifier.replace('living_villages:','');
  assert(Object.hasOwn(map,id),'Missing '+folder+' coverage: '+id);assert(topics.has(map[id]),'Missing authored topic for '+id);
 }
 for(const name of fs.readdirSync('packs/living_villages_bp/recipes')){
  const def=Object.values(JSON.parse(fs.readFileSync(path.join('packs/living_villages_bp/recipes',name)))).find(v=>v?.description?.identifier),id=def.description.identifier.replace('living_villages:','');
  assert(Object.hasOwn(RECIPE_TOPICS,id),'Missing recipe coverage: '+id);assert(topics.has(RECIPE_TOPICS[id]),'Missing recipe topic: '+id);assert(pages.some(p=>p.body.includes('data-recipe="living_villages:'+id+'"')),'Missing authored recipe instruction: '+id);
 }
});
test('Storekeeper coverage points to illustrated instructions for actual native sorting and public targets',()=>{
 const page=pages.find(p=>p.id==='worker-stores');assert(page);assert.equal(page.topic,'people');assert(TOPIC_SOURCES[page.topic].includes('storekeeper'));
 assert(page.body.includes('data-person="storekeeper"'));assert(page.body.includes('data-asset="granary"'));
 for(const instruction of ['Configure a Storekeeper','Storekeeper public stock / categories / targets','minimum/maximum stock','whole stack','Compatible native stacks merge','Names, enchantments, wear and other components stay native','accessible stores within eight blocks','Stores stay open to players and hoppers','Unloaded stores show unknown counts','Both proofs are required','uncertain handoffs pause sorting','Free basic clinic care stays free'])assert(page.body.includes(instruction),instruction);
 const note=PROFESSION_NOTES.storekeeper;assert.match(note.task,/Sorts whole native stacks/);assert.match(note.task,/Trades remain separate/);assert.match(note.machines,/Players keep free access/);assert(!note.machines.includes('does not sort'));
});
test('All actual Java commands and Bedrock events are covered, including every Storekeeper control',()=>{
 const html=commands.map(p=>p.body).join('\n');
 assert.deepEqual(verifyCommandReference(process.cwd(),html),{java:JAVA_COMMANDS.length,bedrock:BEDROCK_EVENTS.length});
 for(const id of ['stock','storecategory','storetarget','storekeeperstation']){
  const command=JAVA_COMMANDS.find(c=>c.id===id);assert(command);assert(command.effect.length>40);assert(html.includes('data-guide-command="java:'+id+'"'));assert(pages.find(p=>p.id==='worker-stores').body.includes('/livingvillages '+id));
 }
});
