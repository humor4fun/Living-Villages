import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {execFileSync} from 'node:child_process';
import {GUIDE_TERMS,guideTerm,linkGuideTerms,interactionPages,glossaryPages,escapePlayerText,guideSearchText} from '../guidebook/player-language.mjs';

const U={table:(head,rows)=>JSON.stringify([head,...rows]),callout:(title,text)=>`<aside><h3>${title}</h3><p>${text}</p></aside>`};
test('Plain text stays inert in prose and search, including literal entity examples',()=>{
 const raw=`<worker> & "bread" 'kit' &lt;literal&gt; <img src=x onerror="alert(1)">`;
 const encoded='&lt;worker&gt; &amp; &quot;bread&quot; &#39;kit&#39; &amp;lt;literal&amp;gt; &lt;img src=x onerror=&quot;alert(1)&quot;&gt;';
 assert.equal(escapePlayerText(raw),encoded);
 const body='<p><code>'+encoded+'</code>&nbsp;A &amp; B</p>';
 const search=guideSearchText('Roads & paths',body);
 assert.equal(search,'roads & paths '+raw+' a & b');
 assert.equal(escapePlayerText(search),'roads &amp; paths '+encoded+' a &amp; b');
 assert.equal(linkGuideTerms(body),body);
});

test('Player vocabulary links prose without changing commands, existing links or attributes',()=>{
 const source='<p title="Village Builder">Visit the Village Builder at the plot. <a href="#old">Village Builder</a> <code>/livingvillages choose plot</code></p><pre>Mayor</pre>';
 const result=linkGuideTerms(source);
 assert(result.includes('title="Village Builder"'));
 assert(result.includes('href="#glossary-builder">Village Builder</a>'));
 assert(result.includes('href="#glossary-plot">plot</a>'));
 assert(result.includes('<a href="#old">Village Builder</a>'));
 assert(result.includes('<code>/livingvillages choose plot</code>'));
 assert(result.includes('<pre>Mayor</pre>'));
 assert.equal(linkGuideTerms(result),result,'Linking must not nest glossary links');
 assert.equal(guideTerm('builder','<Builder & friends>'),'<a class="guide-term" href="#glossary-builder">&lt;Builder &amp; friends&gt;</a>');
 assert.throws(()=>guideTerm('missing'),/Unknown guide term/);
});
test('Glossary provides one unique reachable definition per term and a return to controls',()=>{
 const pages=glossaryPages({},U),body=pages.map(p=>p.body).join('');
 assert.equal(new Set(GUIDE_TERMS.map(t=>t.id)).size,GUIDE_TERMS.length);
 assert(pages.every(p=>p.appendix&&p.indexKind==='glossary'));
 for(const t of GUIDE_TERMS){assert.equal(body.split(`id="glossary-${t.id}"`).length-1,1);assert(t.meaning.length>30);}
 assert(body.includes('href="#player-controls"'));
});
test('Controls introduce input actions, trade exceptions and Java held-item behavior',()=>{
 const pages=interactionPages({},U),text=pages.map(p=>p.body).join('');
 assert.equal(pages[0].id,'player-controls');assert.equal(pages[1].id,'village-interactions');
 for(const control of ['Keyboard and mouse','Touch screen','Controller (Bedrock)','Sneak/Crouch','Interact/Use'])assert(text.includes(control));
 assert(text.includes('Open the Healer’s trades.'));assert(text.includes('Open Clinic treatment'));
 assert(text.includes('Open workforce and supply-store controls.'));
 assert(text.includes('give that stack as supplies'));assert(text.includes('empty hand'));
});
test('In-memory guide introduces controls before play and preserves recipes, names and street cards',()=>{
 const before=['guidebook/index.html','guidebook/manifest.json','guidebook/print-proof.json'].map(p=>fs.readFileSync(p));
 const script=`process.argv=['node','player-guide-test','--source-only'];
 const {html,manifest}=await import('./tools/guidebook/generate.mjs');
 const assert=(await import('node:assert/strict')).default;
 const page=id=>manifest.pages.find(p=>p.id===id);
 // Inspect both article prose and the separately serialized search attribute.
 assert(!/&amp;(?:lt|gt|quot|amp|#39|nbsp);|&lt;(?:code|[/]code)&gt;/.test(html),'Escaped markup leaked into the guide or search index');
 const explore='/livingvillages explore &lt;worker&gt; &lt;objective&gt; &lt;bearing&gt; [budget]';
 const field=html.split('id="explorers-and-crews"')[1].split('</article>')[0];
 assert(field.replace(/<[^>]*>/g,'').includes('In Bedrock, open the Mayor'));
 assert(field.includes('In Java, run '+explore));
 assert(field.match(/data-search="[^"]*"/)[0].includes(explore));
 assert(html.includes('<code>'+explore+'</code>'));
 const instructions=html.split('id="commands-java-build"')[0].replace(/<[^>]*>/g,' ');
 for(const command of ['tailorreturn &lt;order&gt;','storekeeperstation &lt;worker&gt;','pantryassign &lt;resident&gt;','pantrytarget &lt;pantry-id&gt; &quot;minecraft:bread&quot; 16','pantryretire &lt;pantry-id&gt;','pantryrelease &lt;pantry-id&gt;','serviceorder &lt;worker&gt; &lt;slot&gt;']){
  assert(instructions.includes('/livingvillages '+command),command);
 }
 assert(html.includes('/scriptevent living_villages:register_biome_rule {&quot;id&quot;:'));
 assert(html.includes('<code>&lt;value&gt;</code>'));
 assert(!html.includes('<worker>'));
 assert(page('player-controls').number<page('first-village').number);
 assert(page('village-interactions').number<page('clinic-treatment').number);
 assert(page('glossary-1').appendix);
 assert(html.includes('href="#glossary-1"'));
 assert(html.includes('href="#glossary-builder"'));
 assert(html.includes('data-recipe="living_villages:light_paver"'));
 assert(html.includes('4× Stone Brick / 1× Glowstone'));
 assert(html.includes('class="grave-nameplate"'));
 assert(html.includes('class="street-gallery decor-gallery"'));
 assert(page('paver-orientation'));
 for(const face of ['up','south','down'])assert(html.includes('paver--'+face+'.png'));
 assert(html.includes('Clear your offhand too in Java'));
 assert(html.includes('empty main hand'));
 assert(!html.includes('(through trades)'));assert(!html.includes('(layout dependent)'));
 assert(!/playtests? remain pending|visual acceptance remain|source fingerprint|construction recovery journal|saved creation-time seed/.test(html));
 assert(html.includes('Edition v'+manifest.version));
 for(const id of ['glossary-plot','glossary-sneak','glossary-paver'])assert(html.includes('id="'+id+'"'));
 `;
 execFileSync(process.execPath,['--input-type=module','-e',script],{stdio:'pipe'});
 for(const [i,p] of ['guidebook/index.html','guidebook/manifest.json','guidebook/print-proof.json'].entries())assert.deepEqual(fs.readFileSync(p),before[i],'Source-only editorial checks must not refresh artifacts');
});
