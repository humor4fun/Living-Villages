import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {spawnSync} from 'node:child_process';
import {pathToFileURL} from 'node:url';
import {authoredIllustrations} from '../tools/guidebook/illustrations.mjs';

function copySourceFixture(root){
  for(const item of ['package.json','packs','tools','docs','java','guidebook'])fs.cpSync(item,path.join(root,item),{recursive:true,filter:source=>!/(?:^|\/)(?:assets|build|\.gradle)(?:\/|$)/.test(source)&&!/^guidebook\/(?:index\.html|manifest\.json|print-proof\.json|.*\.pdf)$/.test(source)});
  // Authored diagrams are source inputs. Copy only registered sources; keep
  // generated art, HTML and PDF absent so source mode cannot rely on them.
  const authored=[...new Set(authoredIllustrations.map(s=>s.source))].sort();
  for(const source of authored){assert(source.startsWith('guidebook/assets/'));const dest=path.join(root,source);fs.mkdirSync(path.dirname(dest),{recursive:true});fs.copyFileSync(source,dest);}
  const assetInventory=()=>fs.readdirSync(path.join(root,'guidebook/assets'),{recursive:true,withFileTypes:true}).filter(e=>e.isFile()).map(e=>path.relative(root,path.join(e.parentPath,e.name))).sort();
  assert.deepEqual(assetInventory(),authored,'Fixture contains precisely registered authored illustration sources');
  return {authored,assetInventory};
}

// Exercise the real entry point with actual pack/guide source and no rendered guide.
// Generator subprocess fixtures keep this focused test cheap; check:source separately
// runs the real catalog and asset generators against the final authored source.
test('Source gate defers only guide artifacts and retains source, manifest and coverage checks',()=>{
 const externalChecker=path.resolve('tools/check.mjs');
 const root=fs.mkdtempSync(path.join(os.tmpdir(),'living-villages-source-check-'));
 const run=(entry='tools/check.mjs',args=['--source-only'])=>{
  const result=spawnSync(process.execPath,[entry,...args],{cwd:root,encoding:'utf8',timeout:180000});
  assert.ifError(result.error);
  return {status:result.status,output:result.stdout+result.stderr};
 };
 const rejects=(pattern,entry,args)=>{const result=run(entry,args);assert.notEqual(result.status,0,result.output);assert.match(result.output,pattern);};
 const edit=(file,change,check)=>{const dest=path.join(root,file),original=fs.readFileSync(dest,'utf8');try{fs.writeFileSync(dest,change(original));check();}finally{fs.writeFileSync(dest,original);}};
 try{
  const {authored,assetInventory}=copySourceFixture(root);
  for(const file of fs.readdirSync(path.join(root,'tools')).filter(f=>/^generate_.*\.mjs$/.test(f)))fs.writeFileSync(path.join(root,'tools',file),`import assert from 'node:assert/strict';\nassert.deepEqual(process.argv.slice(2),['--check']);\n`);
  const valid=run();assert.equal(valid.status,0,valid.output);assert.match(valid.output,/Authored guide coverage/);assert.match(valid.output,/DEFERRED:.*verified PDF/);
  for(const file of ['index.html','manifest.json','print-proof.json','Living-Villages-Field-Guide.pdf'])assert(!fs.existsSync(path.join(root,'guidebook',file)),`Source validation wrote ${file}`);
  assert.deepEqual(assetInventory(),authored,'Source validation must not generate or change the authored-only asset inventory');
  // An absolute checker path must use target cwd source and generators, even when
  // the older target checkout has no compatible source-mode guide helper.
  edit('tools/guidebook/check.mjs',()=> 'throw Error("Wrong target checker executed");\n',()=>{
   edit('tools/guidebook/generate.mjs',()=> 'throw Error("Wrong target generator executed");\n',()=>{
    const external=run(externalChecker);assert.equal(external.status,0,external.output);assert.match(external.output,/Authored guide coverage/);
    edit('guidebook/coverage.mjs',s=>s.replace("'main'","'unregistered_main'"),()=>rejects(/Document the new gameplay module main.js/,externalChecker,['--source-only']));
    edit('tools/generate_catalog.mjs',s=>s+'\nthrow Error("Target catalog fixture failed");\n',()=>rejects(/Target catalog fixture failed/,externalChecker,['--source-only']));
   });
  });
  fs.mkdirSync(path.join(root,'guidebook/assets'),{recursive:true});
  // Default validation still refuses absent/stale artifacts; it never regenerates them.
  rejects(/Guidebook is stale: index.html/,'tools/check.mjs',[]);
  for(const entry of ['tools/check.mjs','tools/guidebook/check.mjs','tools/guidebook/generate.mjs']){
   rejects(/Usage:/,entry,['--source-onyl']);
   rejects(/Usage:/,entry,['--source-only','--check']);
   rejects(/Usage:/,entry,['--source-only','--export']);
  }
  const runtime='packs/living_villages_bp/scripts/main.js';
  edit(runtime,s=>s+'\nconst invalid = ;\n',()=>rejects(/SyntaxError/));
  edit(runtime,s=>s+'\nimport {missing} from "./missing-source-check.js";\n',()=>rejects(/Missing import/));
  edit('packs/living_villages_bp/blocks/quarry.json',s=>{const block=JSON.parse(s);block['minecraft:block'].components['minecraft:geometry']='geometry.missing_source_check';return JSON.stringify(block);},()=>rejects(/Missing custom block geometry/));
  edit('packs/living_villages_bp/blocks/hostile_spawn_site.json',s=>{const block=JSON.parse(s);block['minecraft:block'].description.states['living_villages:identity'].values.max=16;return JSON.stringify(block);},()=>rejects(/Block state .*must declare 1 to 16 values/));
  edit('packs/living_villages_bp/blocks/hostile_spawn_site.json',s=>{const block=JSON.parse(s);block['minecraft:block'].description.states['living_villages:identity']=Array.from({length:17},(_,i)=>String(i));return JSON.stringify(block);},()=>rejects(/Block state .*must declare 1 to 16 values/));
  edit('packs/living_villages_bp/recipes/light_paver.json',s=>{const recipe=JSON.parse(s);delete recipe['minecraft:recipe_shaped'].unlock;return JSON.stringify(recipe);},()=>rejects(/Modern crafting recipe requires unlock data/));
  const manifest='packs/living_villages_bp/manifest.json';
  edit(manifest,s=>{const m=JSON.parse(s);m.header.version=[999,0,0];return JSON.stringify(m);},()=>rejects(/deepStrictEqual/));
  edit(manifest,s=>{const m=JSON.parse(s);m.modules[0].uuid=m.header.uuid;return JSON.stringify(m);},()=>rejects(/Duplicate pack\/module UUID/));
  edit('tools/generate_catalog.mjs',s=>s+'\nthrow Error("Catalog facts are stale");\n',()=>rejects(/Catalog facts are stale/));
  edit('guidebook/coverage.mjs',s=>s.replace("'main'","'unregistered_main'"),()=>rejects(/Document the new gameplay module main.js/,'tools/guidebook/check.mjs',['--source-only']));
  edit('guidebook/content.mjs',s=>s+'\nconst invalid = ;\n',()=>rejects(/SyntaxError/,'tools/guidebook/check.mjs',['--source-only']));
  edit('java/src/main/java/com/humor4fun/livingvillages/VillageCommands.java',s=>s.replace('literal("discover")','literal("sourcecheck")'),()=>rejects(/Document every public Java command/,'tools/guidebook/check.mjs',['--source-only']));
  edit('guidebook/java.mjs',s=>s.replace("id:'commands-java-build'","id:'missing-command-page'"),()=>rejects(/Missing appendix commands-java-build/,'tools/guidebook/check.mjs',['--source-only']));
  edit('guidebook/java.mjs',s=>s.replace('href="#java-preview"','href="#missing-source-check-anchor"'),()=>rejects(/Broken internal guide link missing-source-check-anchor/,'tools/guidebook/check.mjs',['--source-only']));

 }finally{fs.rmSync(root,{recursive:true,force:true});}
});

// The larger mutation matrix above stays intact. This focused case checks the
// precise authored-input copy contract against the real guide checker cheaply.
test('Source fixture retains only registered authored illustration inputs in the real render-source inventory',async()=>{
 const root=fs.mkdtempSync(path.join(os.tmpdir(),'living-villages-authored-fixture-'));
 try{
  const {authored,assetInventory}=copySourceFixture(root);
  // A future CLOSED registry entry must join the real source closure without a
  // second hardcoded path edit. Mutate only this disposable source fixture.
  const registry=path.join(root,'tools/guidebook/illustrations.mjs'),registered='guidebook/assets/fixture-registered.svg';
  const registryText=fs.readFileSync(registry,'utf8'),opening='export const authoredIllustrations=Object.freeze([';
  assert(registryText.includes(opening));
  fs.writeFileSync(registry,registryText.replace(opening,opening+"\n Object.freeze({key:'fixture-registered',file:'fixture-registered.svg',source:'"+registered+"',kind:'schematic'}),"));
  fs.writeFileSync(path.join(root,registered),'<svg xmlns="http://www.w3.org/2000/svg"><title>Source fixture</title></svg>');
  const expected=[...authored,registered].sort();
  // Read the actual fixture's source closure. No cwd/argv mutation can leak into
  // the canonical serial runner while its next test module is importing.
  const {renderSourcePaths,renderSourceBytes}=await import(pathToFileURL(path.join(root,'tools/guidebook/data.mjs')).href);
  assert.deepEqual(renderSourcePaths().filter(p=>p.startsWith('guidebook/assets/')),expected,'Render provenance includes precisely registered authored assets');
  assert(renderSourceBytes().length>0);assert.deepEqual(assetInventory(),expected);
  const unregistered='guidebook/assets/fixture-unregistered.svg';fs.writeFileSync(path.join(root,unregistered),'<svg/>');
  try{assert(!renderSourcePaths().includes(unregistered),'Unregistered SVGs are not source inputs');}
  finally{fs.unlinkSync(path.join(root,unregistered));}
  for(const file of ['index.html','manifest.json','print-proof.json','Living-Villages-Field-Guide.pdf'])assert(!fs.existsSync(path.join(root,'guidebook',file)),file);
  // A registered authored input is required source, never deferred generated art.
  for(const source of expected){
   const input=path.join(root,source),bytes=fs.readFileSync(input);fs.unlinkSync(input);
   try{assert.throws(()=>renderSourceBytes(),error=>error.code==='ENOENT'&&error.path===input,'Missing registered source must fail: '+source);}
   finally{fs.writeFileSync(input,bytes);}
  }
  assert.deepEqual(assetInventory(),expected);
 }finally{fs.rmSync(root,{recursive:true,force:true});}
});
