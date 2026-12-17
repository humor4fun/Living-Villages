import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {facts,renderSourcePaths} from '../tools/guidebook/data.mjs';
import {illustrationSources} from '../tools/guidebook/render-catalog.mjs';
import {authoredIllustrations,illustrationHelpers,verifyIllustrationBadges} from '../tools/guidebook/illustrations.mjs';
import {mechanics} from '../guidebook/content.mjs';
import {TOPIC_SOURCES,ENTITY_TOPICS,BLOCK_TOPICS} from '../guidebook/coverage.mjs';
const F=facts(),sources=illustrationSources(F),art=illustrationHelpers(F,String);
test('Hostile guide: actual authored schematic is registered, source-bound and used by mechanics entrypoint',()=>{
 const source=authoredIllustrations.find(s=>s.key==='hostile-sites');assert.equal(source.file,'hostile-sites.svg');
 const svg=fs.readFileSync(source.source,'utf8');assert(svg.startsWith('<svg'));assert.match(svg,/Zero surviving sites/);assert.match(svg,/Zero living members/);
 assert(renderSourcePaths().includes(source.source));assert(renderSourcePaths().includes('tools/guidebook/illustrations.mjs'));
 const U=new Proxy({h:String,fig:art.fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png',steps:rows=>JSON.stringify(rows)},{get:(t,k)=>t[k]??(()=> '')});
 const page=mechanics(F,U).find(p=>p.id==='hostile-sites');assert(page);assert.match(page.body,/data-diagram-key="hostile-sites"/);assert.match(page.body,/automatically visible Permanent victory inscription/);assert.match(page.body,/Unloaded terrain|unloaded terrain/);
 assert(!page.body.includes('biome-badge'));verifyIllustrationBadges(F,page.body,sources);
});
test('Hostile guide: closed registry rejects unknown SVG, wrong registered suffix and missing or forged source binding',()=>{
 const html=art.fig('hostile-sites.svg','Victory conditions');verifyIllustrationBadges(F,html,sources);
 assert.throws(()=>art.fig('unknown.svg','Unknown'),/Register guide illustration/);
 assert.throws(()=>art.fig('hostile-sites.png','Wrong file'),/registered authored illustration file/);
 assert.throws(()=>art.fig('biome--plains.svg','Wrong render'),/registered rendered illustration file/);
 assert.throws(()=>verifyIllustrationBadges(F,'<img src="assets/unknown.svg">',sources),/Register guide illustration/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('data-diagram-key="hostile-sites"',''),sources),/source binding/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('data-diagram-key="hostile-sites"','data-diagram-key="foreign"'),sources),/source binding/);
 assert.throws(()=>verifyIllustrationBadges(F,'<img src="assets/hostile-sites.svg">',sources),/Bind every authored illustration/);
 assert.throws(()=>verifyIllustrationBadges(F,html.replace('<img','<span class="biome-badge">Plains</span><img'),sources),/Do not badge authored schematics/);
 const themed=art.fig('biome--plains.png','Rendered biome');assert.throws(()=>verifyIllustrationBadges(F,themed.replace('data-biome="plains"','data-biome="desert"'),sources),/Wrong illustration theme/);
});
test('Hostile guide: actual issue30 modules, native actor and marker blocks have authored faction coverage',()=>{
 for(const module of ['hostile-sites','hostile-markers'])assert(TOPIC_SOURCES.factions.includes(module));
 assert.equal(ENTITY_TOPICS.hostile_marker,'factions');for(const block of ['hostile_spawn_site','victory_monument'])assert.equal(BLOCK_TOPICS[block],'factions');
});
