import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {validateAudits,stageGuideArtifact} from '../tools/guidebook/artifact.mjs';
import {ROOT,cacheDirectory} from '../tools/guidebook/environment.mjs';
import {fetchAssets} from '../tools/guidebook/fetch-assets.mjs';

const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
function scratch(prefix){fs.mkdirSync(cacheDirectory,{recursive:true});return fs.mkdtempSync(path.join(cacheDirectory,prefix));}
function fixture(){
 const root=scratch('artifact-test-'),guide=path.join(root,'guidebook'),qaDir=path.join(root,'qa');fs.mkdirSync(path.join(guide,'assets'),{recursive:true});fs.mkdirSync(qaDir);
 const write=(file,data)=>fs.writeFileSync(path.join(root,file),typeof data==='string'?data:JSON.stringify(data));
 const manifest={version:'1.2.3',pageCount:1,pages:[{id:'cover'}],sourceDigest:'verified-source'};
 const proof={sourceDigest:manifest.sourceDigest,pageCount:1,paperPoints:[612,792],pdfSha256:sha('verified PDF fixture'),layoutChecked:true,searchChecked:true,renderInspectionChecked:true};
 const sheets=width=>{const zoom=width?Math.min(1,(width-24)/816):1;return[{id:'cover',width:816*zoom,height:1056*zoom,overflow:0,footerGap:20,outside:[]}];};
 const print=sheets(),screen=[1100,768,600].map(width=>({width,sheets:sheets(width)}));
 write('package.json',{version:manifest.version});write('guidebook/manifest.json',manifest);write('guidebook/print-proof.json',proof);write('guidebook/Living-Villages-Field-Guide.pdf','verified PDF fixture');
 write('guidebook/index.html','guide');write('guidebook/guide.css','style');write('guidebook/appendices.css','appendices');write('guidebook/guide.js','script');write('guidebook/assets/render-provenance.json',{kind:'textured-model-renders'});write('guidebook/assets/illustration.png','art');
 fs.mkdirSync(path.join(guide,'.openai'));write('guidebook/.openai/private.json','must not ship');write('guidebook/content.mjs','authoring source must not ship');write('qa/layout.json',print);write('qa/screen-layout.json',screen);write('qa/cover.png','QA screenshot');
 return {root,guide,qaDir,manifest,print,screen,write,output:path.join(root,'artifact'),commit:'abc123',environment:{node:process.versions.node}};
}
test('Guide artifact: validated public output includes new styles, provenance and checksums without private/source files',()=>{
 const f=fixture();try{
  const result=stageGuideArtifact(f);assert.equal(result.commit,'abc123');assert.equal(result.version,'1.2.3');
  for(const file of result.files)assert.equal(sha(fs.readFileSync(path.join(f.output,file.path))),file.sha256);
  for(const file of ['guidebook/appendices.css','guidebook/assets/render-provenance.json','qa/screen-layout.json','build-environment.json'])assert(result.files.some(e=>e.path===file));
  assert(!fs.existsSync(path.join(f.output,'guidebook/.openai')));assert(!fs.existsSync(path.join(f.output,'guidebook/content.mjs')));
 }finally{fs.rmSync(f.root,{recursive:true,force:true});}
});
test('Guide CI: callable/manual producer leaves push and PR triggers to its verification caller',()=>{
 const workflow=fs.readFileSync(path.join(ROOT,'.github/workflows/guidebook.yml'),'utf8');
 const on=workflow.match(/^on:\n([\s\S]*?)^permissions:/m)?.[1];
 assert(on,'Guide workflow must declare entrypoints');
 const events=[...on.matchAll(/^  ([a-z_]+):/gm)].map(m=>m[1]).sort();
 assert.deepEqual(events,['workflow_call','workflow_dispatch'],'Standalone push/PR events duplicate the verification caller render');
 assert.match(on,/ref:[\s\S]*?type: string/);
 assert.match(workflow,/ref: \$\{\{ inputs.ref \|\| github.sha \}\}/);
});
test('Guide CI: official assets are verified with a job token before renderer imports on every cache hit or miss',()=>{
 const workflow=fs.readFileSync(path.join(ROOT,'.github/workflows/guidebook.yml'),'utf8');
 const steps=workflow.split(/^      - /m).slice(1);
 const runner=steps.find(s=>/run: python3 tools\/release\/execution.py --kind guide/.test(s));
 assert(runner,'Guide gates must execute through the recorded runner');
 assert.match(runner,/GH_TOKEN: \$\{\{ github.token \}\}/);
 assert.doesNotMatch(runner,/^        if:/m,'Restored caches still need verification and repair');
 const execution=fs.readFileSync(path.join(ROOT,'tools/release/execution.py'),'utf8');
 const fetch=execution.indexOf("['npm', 'run', 'guidebook:assets']");
 const renderer=execution.indexOf("['npm', 'run', 'guidebook:render:test']");
 assert(fetch>=0&&renderer>fetch,'A cold cache must be populated before render_geometry imports its metadata');
});
test('Guide assets: cold cache is populated, corrupt/missing entries repaired, verified entries reused offline',async()=>{
 const cache=scratch('cold-cache-test-');
 const sources=new Map([
  ['resource_pack/biomes_client.json',Buffer.from('{"biomes":{"default":{"water_surface_color":"#0000ff"}}}')],
  ['resource_pack/blocks.json',Buffer.from('{"stone":{"textures":"stone"}}')],
  ['resource_pack/textures/terrain_texture.json',Buffer.from('{"texture_data":{"stone":{"textures":"textures/blocks/stone"}}}')]
 ]);
 const lock={repository:'fixture/official-assets',commit:JSON.parse(fs.readFileSync(path.join(ROOT,'tools/guidebook/render-assets.lock.json'))).commit,
  assets:[...sources].map(([file,bytes])=>({path:file,blob:crypto.createHash('sha1').update('blob '+bytes.length+'\0').update(bytes).digest('hex'),sha256:sha(bytes)}))};
 const requests=[];
 const download=async(repository,blob)=>{assert.equal(repository,lock.repository);requests.push(blob);return sources.get(lock.assets.find(e=>e.blob===blob).path);};
 const verify=()=>{for(const [file,bytes] of sources)assert.deepEqual(fs.readFileSync(path.join(cache,file)),bytes);};
 try{
  assert.deepEqual(await fetchAssets({lock,cache,download}),{verified:3,downloaded:3});verify();assert.equal(requests.length,3);
  fs.writeFileSync(path.join(cache,'resource_pack/biomes_client.json'),'corrupt cache');fs.rmSync(path.join(cache,'resource_pack/blocks.json'));
  requests.length=0;assert.deepEqual(await fetchAssets({lock,cache,download}),{verified:3,downloaded:2});verify();assert.equal(requests.length,2);
  assert.deepEqual(await fetchAssets({lock,cache,download:()=>assert.fail('Verified cache must work offline')}),{verified:3,downloaded:0});
  fs.rmSync(path.join(cache,'resource_pack/blocks.json'));
  await assert.rejects(fetchAssets({lock,cache,download:async()=>Buffer.from('bad download')}),/Asset hash mismatch/);
  assert(!fs.existsSync(path.join(cache,'resource_pack/blocks.json')),'Invalid responses must not enter the cache');
  const wrongSha={...lock,assets:[{...lock.assets[1],sha256:'0'.repeat(64)}]};
  await assert.rejects(fetchAssets({lock:wrongSha,cache,download}),/Asset content changed/);
  assert(!fs.existsSync(path.join(cache,'resource_pack/blocks.json')),'Both pinned hashes must pass before installation');
 }finally{fs.rmSync(cache,{recursive:true,force:true});}
});
test('Guide artifact: stale PDF, source proof and version fail before any successful artifact is staged',()=>{
 const f=fixture();try{
  f.write('guidebook/Living-Villages-Field-Guide.pdf','changed PDF');assert.throws(()=>stageGuideArtifact(f),/proof does not match/);assert(!fs.existsSync(f.output));
  f.write('guidebook/Living-Villages-Field-Guide.pdf','verified PDF fixture');f.write('guidebook/manifest.json',{...f.manifest,sourceDigest:'other-source'});assert.throws(()=>stageGuideArtifact(f),/proof does not match/);
  f.write('guidebook/manifest.json',f.manifest);f.write('package.json',{version:'9.9.9'});assert.throws(()=>stageGuideArtifact(f),/proof does not match/);
 }finally{fs.rmSync(f.root,{recursive:true,force:true});}
});
test('Guide artifact: missing responsive width, old page map or footer overlap is rejected',()=>{
 const f=fixture();try{
  assert.throws(()=>validateAudits(f.manifest,f.print,f.screen.slice(1)),/Missing responsive/);
  const stale=structuredClone(f.screen);stale[1].sheets[0].id='old-page';assert.throws(()=>validateAudits(f.manifest,f.print,stale),/QA pages/);
  const bad=structuredClone(f.screen);bad[1].sheets[0].footerGap=-12;bad[1].sheets[0].outside=[{tag:'P'}];assert.throws(()=>validateAudits(f.manifest,f.print,bad),/Unverified layout/);
 }finally{fs.rmSync(f.root,{recursive:true,force:true});}
});
