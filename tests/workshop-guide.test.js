import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {execFileSync} from 'node:child_process';
import {WORKSHOP_GROUPS,workshopBlockTargets,machineRecipeCards} from '../guidebook/workshop.mjs';

let generated;
function guide(){
 if(generated)return generated;
 const artifacts=['guidebook/index.html','guidebook/manifest.json','guidebook/print-proof.json','guidebook/Living-Villages-Field-Guide.pdf'];
 const before=artifacts.map(p=>fs.readFileSync(p));
 generated=JSON.parse(execFileSync(process.execPath,['--input-type=module','-e',`process.argv=[process.execPath,'tools/guidebook/generate.mjs','--source-only'];console.log=()=>{};const {html,manifest}=await import('./tools/guidebook/generate.mjs');process.stdout.write(JSON.stringify({html,manifest}));`],{encoding:'utf8',maxBuffer:20*1024*1024}));
 artifacts.forEach((p,i)=>assert.deepEqual(fs.readFileSync(p),before[i],'In-memory checks changed '+p));
 return generated;
}
const article=(html,id)=>html.match(new RegExp('<article\\b[^>]*id="'+id+'"[^>]*>([\\s\\S]*?)</article>'))?.[1];
const text=html=>html.replace(/<[^>]+>/g,'');
test('Workshop directory precedes every linked tutorial and separates machinery from useful objects',()=>{
 const {html,manifest}=guide(),page=id=>manifest.pages.find(p=>p.id===id);
 assert(page('village-interactions').number<page('toolkit').number);
 assert(page('toolkit').number<page('useful-objects').number);
 assert(page('useful-objects').number<page('first-village').number);
 assert.deepEqual(WORKSHOP_GROUPS.map(g=>g.kind),['machinery','quality-of-life']);
 assert.deepEqual(WORKSHOP_GROUPS[0].objects.map(o=>o[0]),['quarry','quarry_frame','item_pump','item_pipe']);
 assert.deepEqual(WORKSHOP_GROUPS[1].objects.map(o=>o[0]),['light_paver','oak_stump','gravestone','pillager_standard','construction_site','hostile_spawn_site','victory_monument']);
 for(const group of WORKSHOP_GROUPS){
  const body=article(html,group.page);assert(body.includes('data-object-group="'+group.kind+'"'));
  assert.deepEqual([...body.matchAll(/data-object="([^"]+)"/g)].map(m=>m[1]),group.objects.map(o=>o[0]));
  for(const [id,label,,target] of group.objects){assert(body.includes('id="object-'+id+'"'));assert(text(body).includes(label));assert(body.includes('href="#'+target+'"'));assert(page(group.page).number<page(target).number,target+' must follow its introduction');}
 }
 assert(!html.includes('&lt;a href='),'Directory links must be real links, not escaped callout text');
});
test('Directory routes, jump menu, index anchors and future PDF bookmarks use the new order',()=>{
 const {html,manifest}=guide(),page=id=>manifest.pages.find(p=>p.id===id);
 assert.match(html,new RegExp('data-contents-topic="workshop" href="#toolkit"[^>]*>[\\s\\S]*?<b>'+page('toolkit').number+'</b>'));
 assert.match(html,new RegExp('data-contents-topic="machinery" href="#quarry"[^>]*>[\\s\\S]*?<b>'+page('quarry').number+'</b>'));
 for(const id of ['toolkit','useful-objects']){assert(html.includes('<option value="'+id+'">p. '+page(id).number));assert.match(page(id).bookmarkTitle,/Workshop objects \/ /);}
 const pdf=fs.readFileSync('tools/guidebook/pdf_verify.py','utf8');assert(pdf.includes("'workshop':'Object directory'"));assert(pdf.includes("'machinery':'Quarry machinery'"));
 const anchors=new Set([...html.matchAll(/\bid="([^"]+)"/g)].map(m=>m[1]));
 for(const [,id] of html.matchAll(/href="#([^"]+)"/g))assert(anchors.has(id),'Broken link '+id);
 for(const entry of manifest.lookups.blocks){const target=workshopBlockTargets[entry.id];assert(target,'Missing overview for '+entry.id);assert.equal(entry.target,target.target);assert.equal(entry.page,page(target.page).number);assert(anchors.has(entry.target));}
 assert(manifest.pages.find(p=>p.id==='player-controls'));assert(manifest.pages.find(p=>p.id==='glossary-1').appendix);
});
test('Neutral Trader and Tree Stump illustrations have visible accurate labels',()=>{
 const {html}=guide(),trader=article(html,'pillager-life'),forest=article(html,'forestry');
 assert.match(trader,/<figure class="person"><img[^>]*person--charter_trader\.png[^>]*><figcaption>Trader \(neutral caravan\)<\/figcaption><\/figure>/);
 assert.match(forest,/block--oak_stump\.png[^>]*><figcaption>Tree Stump<\/figcaption>/);
 const runtime=fs.readFileSync('packs/living_villages_bp/scripts/caravans-runtime.js','utf8');assert(runtime.includes('m.role[0].toUpperCase()+m.role.slice(1)'));
 assert(!text(trader).includes('Charter Trader'),'Do not invent a new in-game role name');
});
test('Larger machinery result models retain every native ingredient cell and actual output count',()=>{
 const recipes=['quarry','frame','pipe','pump'].map(file=>JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/'+file+'.json'))['minecraft:recipe_shaped']);
 const U={h:String,name:String,ingredient:id=>'<img data-item="'+id+'">',icon:id=>'<figure data-model="'+id+'"></figure>'};
 const html=machineRecipeCards(recipes,U),cards=[...html.matchAll(/<section class="recipe"[\s\S]*?<\/section>/g)].map(m=>m[0]);assert.equal(cards.length,4);
 for(const [i,r] of recipes.entries()){
  const card=cards[i],grid=card.match(/<div class="craft-grid"[^>]*>([\s\S]*?)<\/div>/)[1];
  const actual=[...grid.matchAll(/<span>([\s\S]*?)<\/span>/g)].map(([,cell])=>cell.match(/data-item="([^"]+)"/)?.[1]??null);
  assert.deepEqual(actual,r.pattern.join('').split('').map(k=>k===' '?null:r.key[k].item));assert.equal(actual.length,9);
  assert(card.includes('data-result="'+r.result.item+'"'));assert(card.includes('data-result-count="'+(r.result.count??1)+'"'));assert(card.includes('Makes '+(r.result.count??1)));
  assert(card.indexOf('recipe-output')>card.indexOf('craft-grid'));
 }
 const {html:book}=guide(),paver=article(book,'village-lighting');assert(paver.includes('4× Stone Brick / 1× Glowstone'));assert(paver.includes('<strong>16×</strong>'));
 assert.equal((paver.match(/ingredient--stone_bricks\.png/g)??[]).length,4);assert.equal((paver.match(/ingredient--glowstone\.png/g)??[]).length,1);
 const pipes=article(book,'straight-pipes');assert(pipes.includes('empty offhand')||pipes.includes('offhand empty')||pipes.includes('offhand too'));assert(text(article(book,'fuel-and-pipes')).includes('two opposite')); 
 assert(book.includes('class="grave-nameplate"'));assert(book.includes('data-source-biome='));
});
test('Authored layout budgets enlarge results without shrinking native ingredient grids or writing artifacts',()=>{
 const css=fs.readFileSync('guidebook/workshop.css','utf8');
 assert.match(css,/#machine-recipes \.recipe-output \.block-figure img\s*\{[^}]*height: 136px;[^}]*width: 136px;/);
 assert.match(css,/#machine-recipes \.craft-grid\s*\{[^}]*repeat\(3,42px\); gap: 4px;/);
 assert.match(css,/\.paver-output \.block-figure img\s*\{[^}]*height: 112px; width: 112px;/);
 assert.match(css,/\.inline-art\[data-recipe\] \.block-figure img\s*\{[^}]*height: 112px;/);
 // Paper-source budget only: 3×42 + 2×4 ingredients, arrow, 136px result and two gaps.
 // This is not a browser layout or PDF acceptance result.
 const recipeRow=134+18+136+2*8,cardContent=(816-2*.52*96-20)/2-2*12-2;
 assert(recipeRow<=cardContent);assert(136>64);assert(112>80);
 const {html}=guide();assert(html.indexOf('href="workshop.css"')>html.indexOf('href="showcase.css"'));
});

test('Drill-bit recipe and illustrated recovery instructions match the native supplies and cargo',()=>{
 const recipe=JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/upgrade_drill_bit.json'))['minecraft:recipe_shaped'];
 assert.deepEqual(recipe.pattern,['PRP','RDR','PRP']);
 assert.deepEqual(recipe.key,{P:{item:'living_villages:item_pipe'},R:{item:'minecraft:redstone'},D:{item:'minecraft:diamond_block'}});
 assert.deepEqual(recipe.result,{item:'living_villages:upgrade_drill_bit',count:1});
 const {html}=guide(),bits=article(html,'quarry-upgrades'),quarry=article(html,'quarry');
 assert.equal((bits.match(/block--item_pipe.png/g)??[]).length,4);
 assert.equal((bits.match(/ingredient--redstone.png/g)??[]).length,4);
 assert.equal((bits.match(/ingredient--diamond_block.png/g)??[]).length,1);
 assert(bits.includes('data-result="living_villages:upgrade_drill_bit"'));
 for(const phrase of ['first slot','All stores remain accessible','six effective; excess preserved','not an item you can collect','unfamiliar blocks may appear as stone','restore the recorded slot contents','unloaded areas pause work','On return or reload','player&#39;s replacement block','world administrator'])assert(text(bits).includes(phrase),phrase);
 assert(quarry.includes('scene--quarry.png'));
 for(const phrase of ['two chests hold fuel and output','optional upgrade store','Full output pauses before new fuel'])assert(text(quarry).includes(phrase),phrase);
});
