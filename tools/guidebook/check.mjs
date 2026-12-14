import fs from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
import {ROOT,facts,files,sha,illustrationModels} from './data.mjs';
import {TOPIC_SOURCES,ENTITY_TOPICS,BLOCK_TOPICS,RECIPE_TOPICS,ENTITY_ART} from '../../guidebook/coverage.mjs';
import {BUILDING_NOTES,PROFESSION_NOTES} from '../../guidebook/reference.mjs';
// Regeneration must be checked, never silently written by the validation gate.
if(!process.argv.includes('--check'))process.argv.push('--check');
await import('./generate.mjs');
const dir=path.join(ROOT,'guidebook'),manifest=JSON.parse(fs.readFileSync(path.join(dir,'manifest.json'))),html=fs.readFileSync(path.join(dir,'index.html'),'utf8');
const documented=new Set(Object.values(TOPIC_SOURCES).flat().map(n=>n+'.js'));
for(const file of files(path.join(ROOT,'packs/living_villages_bp/scripts')).filter(f=>f.endsWith('.js')))assert(documented.has(path.basename(file)),`Document the new gameplay module ${path.basename(file)} in guidebook/coverage.mjs and the player guide.`);
const topic=id=>assert(manifest.topics.includes(id),'Missing reader-facing topic '+id);
for(const [folder,key,map] of [['entities','minecraft:entity',ENTITY_TOPICS],['blocks','minecraft:block',BLOCK_TOPICS]])for(const file of files(path.join(ROOT,'packs/living_villages_bp',folder))){const def=JSON.parse(fs.readFileSync(file))[key],id=def.description.identifier.replace('living_villages:','');assert(Object.hasOwn(map,id),`Document the new ${folder} content ${id}`);topic(map[id]);if(folder==='entities'){assert(Object.hasOwn(ENTITY_ART,id),'Provide guidebook artwork or explicitly mark an internal entity '+id);if(ENTITY_ART[id])assert(html.includes('assets/'+ENTITY_ART[id]),'Missing visible entity artwork '+id);}}
for(const file of files(path.join(ROOT,'packs/living_villages_bp/recipes'))){const recipe=Object.values(JSON.parse(fs.readFileSync(file))).find(v=>v?.description?.identifier);const id=recipe.description.identifier.replace('living_villages:','');assert(RECIPE_TOPICS[id],'Document new recipe '+id);topic(RECIPE_TOPICS[id]);assert(html.includes('data-recipe="living_villages:'+id+'"'),'Missing visible crafting instruction '+id);}
const F=facts();assert.equal(manifest.buildings.length,F.buildings.length);assert.equal(manifest.jobs.length,F.jobs.length);assert.equal(manifest.rooms.length,F.rooms.length);
assert.equal(manifest.format,'field-guide-profiles');
for(const b of F.buildings){
 const entry=manifest.buildings.find(e=>e.id===b.id);assert.deepEqual(entry.variants,b.variants.map(v=>v.id),'Stale design inventory for '+b.id);
 assert(html.includes(`data-building="${b.id}"`),'Missing structure profile '+b.id);assert(html.includes(`data-example="${b.id}:${entry.example}"`),'Missing representative structure example '+b.id);
 assert(html.includes(`data-building-use="${b.id}"`)&&html.includes(`data-building-rule="${b.id}"`),'Explain structure usefulness and rules '+b.id);
 if(!b.mega)assert(BUILDING_NOTES[b.id]?.use&&BUILDING_NOTES[b.id]?.rule,'Write a structure explanation for '+b.id);
}
for(const j of F.jobs){assert(html.includes(`data-profession="${j.id}"`),'Missing profession '+j.id);assert(PROFESSION_NOTES[j.id]?.task&&PROFESSION_NOTES[j.id]?.machines,'Explain worker tasks and machines '+j.id);for(const field of ['task','machines'])assert(html.includes(`data-worker-${field}="${j.id}"`),'Missing visible worker '+field+' for '+j.id);}
for(const r of F.rooms)assert(html.includes(`data-room="${r.id}"`),'Missing room '+r.id);
const cache=JSON.parse(fs.readFileSync(path.join(dir,'assets/render-index.json'))),renderer=fs.readFileSync(path.join(ROOT,'tools/guidebook/illustrate.py'));
let images=0;for(const model of illustrationModels(F)){const entry=cache[model.key],image=path.join(dir,'assets',model.key+'.png'),expected=sha(Buffer.concat([renderer,Buffer.from(JSON.stringify(model)+'\n')]));assert(entry?.input===expected,'Re-render changed geometry '+model.key);assert(fs.existsSync(image)&&entry.output===sha(fs.readFileSync(image)),'Re-render missing or edited illustration '+model.key);images++;}
for(const [,relative] of html.matchAll(/(?:src|href)="(assets\/[^"#]+)"/g))assert(fs.existsSync(path.join(dir,relative)),'Missing guide asset '+relative);
const proof=JSON.parse(fs.readFileSync(path.join(dir,'print-proof.json'))),pdf=path.join(dir,'Living-Villages-Field-Guide.pdf');assert.equal(proof.sourceDigest,manifest.sourceDigest,'Re-export and verify the PDF after guide or pack changes');assert.equal(proof.pdfSha256,sha(fs.readFileSync(pdf)),'PDF changed after verification');assert.equal(proof.pageCount,manifest.pageCount);assert.deepEqual(proof.paperPoints,[612,792]);assert(proof.layoutChecked&&proof.searchChecked);
console.log(`Guidebook coverage: ${manifest.pageCount} pages, ${images} checked construction/room images; all current content and the verified PDF are synchronized.`);
