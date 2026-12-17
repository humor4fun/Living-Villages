import fs from 'node:fs';
import path from 'node:path';
import {pathToFileURL,fileURLToPath} from 'node:url';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
const args=process.argv.slice(2);
assert(args.length===0 || (args.length===1 && args[0]==='--source-only'),'Usage: node tools/guidebook/check.mjs [--source-only]');
const sourceOnly=args.includes('--source-only');
// Source-only checks bind authored inputs to the target checkout's working directory.
const sourceRoot=sourceOnly?process.cwd():fileURLToPath(new URL('../..',import.meta.url));
const sourceModule=relative=>import(pathToFileURL(path.join(sourceRoot,relative)).href);
const {TOPIC_SOURCES,ENTITY_TOPICS,BLOCK_TOPICS,RECIPE_TOPICS,ENTITY_ART,JAVA_PUBLIC_SPACE_SOURCES}=await sourceModule('guidebook/coverage.mjs');
const {BUILDING_NOTES,PROFESSION_NOTES}=await sourceModule('guidebook/reference.mjs');
const {ROOM_SHOWCASE,roomDescription}=await sourceModule('guidebook/rooms.mjs');
const {verifyCommandReference}=await sourceModule('tools/guidebook/commands.mjs');
const {verifyIllustrationBadges,verifyBiomeComparison,verifyArchitectureComparison}=await sourceModule('tools/guidebook/illustrations.mjs');
const {verifySupplyGuide}=await sourceModule('tools/guidebook/supply.mjs');
const {ROOT,files,sha,illustrationModels,renderSourceBytes}=await sourceModule('tools/guidebook/data.mjs');
for(const folder of ['guidebook','tools/guidebook'])for(const file of files(path.join(ROOT,folder)).filter(f=>/\.(mjs|js)$/.test(f)))execFileSync(process.execPath,['--check',file],{stdio:'pipe'});
// Always validate the current templates in memory; only the full gate compares artifacts.
if(!sourceOnly)process.argv.push('--check');
const generated=await import('./generate.mjs');
const dir=path.join(ROOT,'guidebook');
const manifest=sourceOnly?generated.manifest:JSON.parse(fs.readFileSync(path.join(dir,'manifest.json')));
const html=sourceOnly?generated.html:fs.readFileSync(path.join(dir,'index.html'),'utf8');
verifyCommandReference(ROOT,html);
const appendixStart=manifest.pages.find(p=>p.id==='editions')?.number;
assert(appendixStart>Math.max(...manifest.pages.filter(p=>['buildings','rooms'].includes(p.topic)).map(p=>p.number)),'Keep installation after the main guide and atlas.');
for(const id of ['bedrock-install','java-install','java-macos','commands-bedrock','commands-bedrock-biomes','commands-java-build','commands-java-workers','commands-java-orders','profession-index','block-index'])assert(manifest.pages.some(p=>p.id===id&&p.appendix),'Missing appendix '+id);
assert(!html.includes('${'),'Do not print unevaluated template expressions.');
assert(html.includes('Playing together?'),'Use the multiplayer question heading.');
assert(!/Read the kit.s JAVA_EDITION/.test(html),'Installation must be self-contained.');
const anchors=new Set([...html.matchAll(/\bid="([^"]+)"/g)].map(m=>m[1]));
for(const [,target] of html.matchAll(/href="#([^"]+)"/g))assert(anchors.has(target),'Broken internal guide link '+target);
const anchorPages=new Map([...html.matchAll(/<article\b[^>]*data-page="(\d+)"[^>]*>[\s\S]*?<\/article>/g)].flatMap(([markup,number])=>[...markup.matchAll(/\bid="([^"]+)"/g)].map(([,id])=>[id,Number(number)])));
for(const [kind,entries] of Object.entries(manifest.lookups))for(const entry of entries){assert.equal(anchorPages.get(entry.target),entry.page,'Wrong '+kind+' lookup page '+entry.target);assert(anchors.has(entry.target),'Missing '+kind+' lookup target '+entry.target);const page=manifest.pages.find(p=>p.number===entry.page);assert(page,'Invalid index page '+entry.target);}
assert.deepEqual(manifest.lookups.buildings.map(e=>e.id).sort(),manifest.buildings.map(b=>b.id).sort(),'Index every building.');
assert.deepEqual(manifest.lookups.professions.map(e=>e.id).sort(),[...manifest.jobs,'builder','foreman','citizen','caravan_crew'].sort(),'Index every profession and special role.');
assert.deepEqual(manifest.lookups.blocks.map(e=>e.id).sort(),Object.keys(BLOCK_TOPICS).sort(),'Index every new block.');
const contents=[...html.matchAll(/<a class="toc-card" data-contents-topic="([^"]+)" href="#([^"]+)"[^>]*>[\s\S]*?<b>(\d+)<\/b><\/a>/g)];
let previousPage=0;for(const [,topic,id,number] of contents){const target=manifest.pages.find(p=>p.id===id);assert(target&&target.topic===topic,'Wrong contents destination '+id);assert.equal(Number(number),target.number,'Wrong contents page '+id);assert(target.number>previousPage,'Contents must follow page order');previousPage=target.number;}
assert.deepEqual([...new Set(contents.map(c=>c[1]))].sort(),manifest.topics.filter(t=>!['welcome','index'].includes(t)).sort(),'Contents must include every chapter');
const documented=new Set(Object.values(TOPIC_SOURCES).flat().map(n=>n+'.js'));
for(const file of files(path.join(ROOT,'packs/living_villages_bp/scripts')).filter(f=>f.endsWith('.js')))assert(documented.has(path.basename(file)),`Document the new gameplay module ${path.basename(file)} in guidebook/coverage.mjs and the player guide.`);
const topic=id=>assert(manifest.topics.includes(id),'Missing reader-facing topic '+id);
for(const [file,id] of Object.entries(JAVA_PUBLIC_SPACE_SOURCES)){assert(fs.existsSync(path.join(ROOT,'java/src/main/java/com/humor4fun/livingvillages',file)),'Missing native source '+file);topic(id);}
assert(manifest.pages.some(p=>p.id==='commands-java-public-spaces'),'Document native public-space modules in the illustrated guide');
for(const [folder,key,map] of [['entities','minecraft:entity',ENTITY_TOPICS],['blocks','minecraft:block',BLOCK_TOPICS]])for(const file of files(path.join(ROOT,'packs/living_villages_bp',folder))){const def=JSON.parse(fs.readFileSync(file))[key],id=def.description.identifier.replace('living_villages:','');assert(Object.hasOwn(map,id),`Document the new ${folder} content ${id}`);topic(map[id]);if(folder==='entities'){assert(Object.hasOwn(ENTITY_ART,id),'Provide guidebook artwork or explicitly mark an internal entity '+id);if(ENTITY_ART[id])assert(html.includes('assets/'+ENTITY_ART[id]),'Missing visible entity artwork '+id);}}
for(const file of files(path.join(ROOT,'packs/living_villages_bp/recipes'))){const recipe=Object.values(JSON.parse(fs.readFileSync(file))).find(v=>v?.description?.identifier);const id=recipe.description.identifier.replace('living_villages:','');assert(RECIPE_TOPICS[id],'Document new recipe '+id);topic(RECIPE_TOPICS[id]);assert(html.includes('data-recipe="living_villages:'+id+'"'),'Missing visible crafting instruction '+id);}
const F=generated.F;verifyArchitectureComparison(F,html);verifySupplyGuide(F,html,manifest);verifyIllustrationBadges(F,html,manifest.illustrations);verifyBiomeComparison(F,html,manifest.pages);assert.equal(manifest.buildings.length,F.buildings.length);assert.equal(manifest.jobs.length,F.jobs.length);assert.equal(manifest.rooms.length,F.rooms.length);
const coverStats={buildingFamilies:F.buildings.length,buildingLayouts:F.buildings.reduce((n,b)=>n+b.variants.length,0),roomLayouts:F.rooms.length*F.roomLayouts.length,professions:F.jobs.length,megaFamilies:F.buildings.filter(b=>b.mega).length,biomeThemes:F.renderThemes.length};
assert.deepEqual(manifest.coverStats,coverStats,'Cover statistics must be generated from the actual catalog');
for(const [id,n] of Object.entries(coverStats))assert(new RegExp(`data-cover-stat="${id}">${n}<`).test(html),'Show the correct cover count for '+id);
assert.deepEqual(manifest.streetDesigns,F.streetDesigns.map(d=>d.id));for(const d of F.streetDesigns)assert(html.includes(`data-street-design="${d.id}"`),'Document street furnishing '+d.id);
assert.equal(manifest.format,'field-guide-profiles');
assert.equal(manifest.artStyle,'textured-3d');
if(!sourceOnly){const provenance=JSON.parse(fs.readFileSync(path.join(dir,'assets/render-provenance.json')));assert.equal(provenance.source_sha256,sha(renderSourceBytes()));}
for(const b of F.buildings){
 const entry=manifest.buildings.find(e=>e.id===b.id);assert.deepEqual(entry.variants,b.variants.map(v=>v.id),'Stale design inventory for '+b.id);
 assert(html.includes(`data-building="${b.id}"`),'Missing structure profile '+b.id);assert(entry.theme===b.exampleTheme.id,'Wrong source-biome example '+b.id);assert(html.includes(`data-biome="${b.exampleTheme.id}"`),'Label the example biome '+b.id);
 assert(html.includes(`data-example="${b.id}:${entry.example}"`),'Missing representative structure example '+b.id);
 assert(html.includes(`data-building-use="${b.id}"`)&&html.includes(`data-building-rule="${b.id}"`),'Explain structure usefulness and rules '+b.id);
 if(!b.mega)assert(BUILDING_NOTES[b.id]?.use&&BUILDING_NOTES[b.id]?.rule,'Write a structure explanation for '+b.id);
}
for(const j of F.jobs){assert(html.includes(`data-profession="${j.id}"`),'Missing profession '+j.id);assert(PROFESSION_NOTES[j.id]?.task&&PROFESSION_NOTES[j.id]?.machines,'Explain worker tasks and machines '+j.id);for(const field of ['task','machines'])assert(html.includes(`data-worker-${field}="${j.id}"`),'Missing visible worker '+field+' for '+j.id);}
assert.equal(F.roleCatalog.roles.length,45,'Keep the full role catalog available to guide and supply graph data');
for(const role of F.specialRoles){assert(html.includes(`data-special-role="${role.id}"`),'Document special role '+role.id);assert(html.includes(`id="role-${role.id}"`),'Provide special role directory target '+role.id);}
for(const r of F.rooms)assert(html.includes(`data-room="${r.id}"`),'Missing room '+r.id);
assert.equal(manifest.pages.filter(p=>p.id.startsWith('rooms-')).length,1,'Keep room renderings to one page');
assert(!html.includes('src="assets/layout--'),'Do not add a second gallery of room layout renderings');
assert.deepEqual(manifest.roomShowcase,ROOM_SHOWCASE);assert.equal(ROOM_SHOWCASE.length,Math.min(4,F.rooms.length));
for(const r of F.rooms){assert(roomDescription(r)&&roomDescription(r)!=='Established room function','Describe room '+r.id);assert.equal(html.includes(`data-room-showcase="${r.id}"`),ROOM_SHOWCASE.includes(r.id));}
if(sourceOnly){
 console.log(`Authored guide coverage: ${manifest.pageCount} pages; gameplay modules, entities, blocks, recipes, buildings, jobs and rooms validated without writing or rendering artifacts.`);
}else{
const cache=JSON.parse(fs.readFileSync(path.join(dir,'assets/render-index.json'))),renderer=renderSourceBytes();
const artSources=new Map(manifest.illustrations.map(s=>[s.key,s]));
let images=0;for(const model of illustrationModels(F)){if(artSources.has(model.key)){const source=artSources.get(model.key);assert.equal(model.theme,source.theme,'Model theme mismatch '+model.key);assert.equal(model.biome,source.biome,'Model source biome mismatch '+model.key);}const entry=cache[model.key],image=path.join(dir,'assets',model.key+'.png'),expected=sha(Buffer.concat([renderer,Buffer.from(JSON.stringify(model)+'\n')]));assert(entry?.input===expected,'Re-render changed geometry '+model.key);assert(fs.existsSync(image)&&entry.output===sha(fs.readFileSync(image)),'Re-render missing or edited illustration '+model.key);images++;}
for(const [,relative] of html.matchAll(/(?:src|href)="(assets\/[^"#]+)"/g))assert(fs.existsSync(path.join(dir,relative)),'Missing guide asset '+relative);
const proof=JSON.parse(fs.readFileSync(path.join(dir,'print-proof.json'))),pdf=path.join(dir,'Living-Villages-Field-Guide.pdf');assert.equal(proof.sourceDigest,manifest.sourceDigest,'Re-export and verify the PDF after guide or pack changes');assert.equal(proof.pdfSha256,sha(fs.readFileSync(pdf)),'PDF changed after verification');assert.equal(proof.pageCount,manifest.pageCount);assert.deepEqual(proof.paperPoints,[612,792]);assert(proof.layoutChecked&&proof.searchChecked&&proof.renderInspectionChecked);
console.log(`Guidebook coverage: ${manifest.pageCount} pages, ${images} checked textured model images; all current content and the verified PDF are synchronized.`);
}
