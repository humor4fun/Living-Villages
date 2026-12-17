import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {facts,renderSourcePaths} from '../tools/guidebook/data.mjs';
import {illustrationSources} from '../tools/guidebook/render-catalog.mjs';
import {authoredIllustrations,illustrationHelpers,verifyIllustrationBadges} from '../tools/guidebook/illustrations.mjs';
import {JAVA_COMMANDS,commandPages} from '../guidebook/java.mjs';
import {verifyCommandReference} from '../tools/guidebook/commands.mjs';
import {WORKSHOP_GROUPS,workshopBlockTargets,workshopPages} from '../guidebook/workshop.mjs';
import {mechanics} from '../guidebook/content.mjs';
import {TOPIC_SOURCES,ENTITY_TOPICS,BLOCK_TOPICS,ENTITY_ART,RECIPE_TOPICS} from '../guidebook/coverage.mjs';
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

test('Hostile guide: actual public command enumeration verifies authored claimvictory syntax and rendered source instruction',()=>{
 const h=s=>String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;');
 const pages=commandPages({}, {h,fig:art.fig,callout:(title,body)=>`<aside>${h(title)} ${h(body)}</aside>`}),html=pages.map(p=>p.body).join('');
 const result=verifyCommandReference(process.cwd(),html);assert(result.java>30);assert(result.bedrock>0);
 const command=JAVA_COMMANDS.find(c=>c.id==='claimvictory');assert.equal(command.syntax,'/livingvillages claimvictory <settlement-id>');
 for(const term of ['128 blocks','same world','No operator','first unclaimed','checked save','three to eight'])assert(command.effect.includes(term),term);
 assert.match(html,/data-guide-command="java:claimvictory"/);assert.match(html,/server console/);
 assert.throws(()=>verifyCommandReference(process.cwd(),html.replace('data-guide-command="java:claimvictory"','data-omitted-command="java:claimvictory"')),/Missing Java command instruction claimvictory/);
 // Recreate the original omission in the authored command list. Restore before
 // the canonical serial test runner imports another module.
 const index=JAVA_COMMANDS.indexOf(command);JAVA_COMMANDS.splice(index,1);
 try{assert.throws(()=>verifyCommandReference(process.cwd(),html),/Document every public Java command/);}finally{JAVA_COMMANDS.splice(index,0,command);}
});
test('Hostile guide: full gameplay source and native-content coverage retain actual files and visible marker art',()=>{
 const documented=new Set(Object.values(TOPIC_SOURCES).flat().map(name=>name+'.js'));
 for(const file of fs.readdirSync('packs/living_villages_bp/scripts').filter(f=>f.endsWith('.js')))assert(documented.has(file),'Undocumented gameplay module '+file);
 for(const [folder,key,mapping] of [['entities','minecraft:entity',ENTITY_TOPICS],['blocks','minecraft:block',BLOCK_TOPICS],['recipes',null,RECIPE_TOPICS]]){
  for(const file of fs.readdirSync('packs/living_villages_bp/'+folder).filter(f=>f.endsWith('.json'))){
   const definition=JSON.parse(fs.readFileSync('packs/living_villages_bp/'+folder+'/'+file,'utf8'));
   const content=key?definition[key]:Object.entries(definition).find(([k])=>k.startsWith('minecraft:recipe_'))?.[1];
   if(!content)continue;const id=content.description.identifier.replace('living_villages:','');assert(Object.hasOwn(mapping,id),'Missing '+folder+' guide coverage '+id);
   if(folder==='entities'){assert(Object.hasOwn(ENTITY_ART,id),'Missing entity art decision '+id);if(ENTITY_ART[id])assert(fs.existsSync('guidebook/assets/'+ENTITY_ART[id]),'Missing authored/existing entity art '+id);}
  }
 }
 assert.equal(ENTITY_ART.hostile_marker,'hostile-sites.svg');
 for(const source of authoredIllustrations)assert(fs.existsSync(source.source),source.source);
});

test('Hostile workshop: BOTH world-only objects have actual registered art, overview anchors and zero recipes',()=>{
 const all=WORKSHOP_GROUPS.flatMap(g=>g.objects),recipes=fs.readdirSync('packs/living_villages_bp/recipes').filter(f=>f.endsWith('.json')).map(f=>JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/'+f,'utf8')));
 const U={h:String,fig:art.fig,icon:id=>`<img src="assets/block--${id}.png">`,callout:(title,body)=>title+body};
 const pages=workshopPages(F,U),body=pages.find(p=>p.id==='useful-objects').body;
 for(const id of ['hostile_spawn_site','victory_monument']){
  const row=all.find(r=>r[0]===id);assert(row,id);assert.equal(row[3],'hostile-sites');assert.deepEqual(row[4],{art:'hostile-sites.svg',acquisition:'world-only',recipes:0});
  assert.deepEqual(workshopBlockTargets[id],{page:'useful-objects',target:'object-'+id});
  assert(body.includes('id="object-'+id+'"'));assert(body.includes('data-object="'+id+'" data-acquisition="world-only" data-recipes="0"'));
  assert(!body.includes('block--'+id+'.png'),'No invented object icon '+id);
  assert(!recipes.some(r=>Object.values(r).some(d=>d?.result?.item==='living_villages:'+id)),'World-only objects have no recipe '+id);
 }
 assert.equal((body.match(/data-diagram-key="hostile-sites"/g)??[]).length,2);assert(body.includes('href="#hostile-sites"'));
 assert(!all.some(r=>r[0]==='hostile_marker'),'Native helper is not a craftable object');
 verifyIllustrationBadges(F,body,sources);
});
