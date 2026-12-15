// Stage only public guide output after the canonical coverage/freshness gate.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {fileURLToPath} from 'node:url';
import {execFileSync} from 'node:child_process';
import {ROOT,guideEnvironment,environmentReport} from './environment.mjs';

const hash=bytes=>crypto.createHash('sha256').update(bytes).digest('hex');
const json=file=>JSON.parse(fs.readFileSync(file));
export function validateAudits(manifest,print,screen){
 const ids=manifest.pages.map(p=>p.id).sort();
 const validate=(sheets,width)=>{
  if(JSON.stringify(sheets.map(p=>p.id).sort())!==JSON.stringify(ids))throw Error('QA pages do not match the guide manifest');
  const zoom=width?Math.min(1,(width-24)/816):1;
  for(const p of sheets)if(!Number.isFinite(p.overflow)||p.overflow>2||!Array.isArray(p.outside)||p.outside.length||!Number.isFinite(p.footerGap)||p.footerGap<5||Math.abs(p.width-816*zoom)>.2||Math.abs(p.height-1056*zoom)>.2)throw Error('Unverified layout in QA: '+p.id);
 };
 validate(print);
 if(JSON.stringify(screen.map(a=>a.width).sort((a,b)=>a-b))!==JSON.stringify([600,768,1100]))throw Error('Missing responsive guide QA');
 for(const a of screen)validate(a.sheets,a.width);
}
export function stageGuideArtifact({root,qaDir,output,commit,environment}){
 const guide=path.join(root,'guidebook'),manifest=json(path.join(guide,'manifest.json')),proof=json(path.join(guide,'print-proof.json'));
 const version=json(path.join(root,'package.json')).version,pdf=path.join(guide,'Living-Villages-Field-Guide.pdf');
 if(manifest.version!==version||proof.sourceDigest!==manifest.sourceDigest||proof.pageCount!==manifest.pageCount||proof.pdfSha256!==hash(fs.readFileSync(pdf))||!proof.layoutChecked||!proof.searchChecked||!proof.renderInspectionChecked||JSON.stringify(proof.paperPoints)!=='[612,792]')throw Error('Guide/PDF proof does not match this source version');
 validateAudits(manifest,json(path.join(qaDir,'layout.json')),json(path.join(qaDir,'screen-layout.json')));
 fs.rmSync(output,{recursive:true,force:true});fs.mkdirSync(output,{recursive:true});
 const files=[];
 const copy=(source,relative)=>{
  const stat=fs.lstatSync(source);if(stat.isSymbolicLink())throw Error('Do not include symlinks in guide artifacts: '+relative);
  if(stat.isDirectory()){for(const child of fs.readdirSync(source).sort())copy(path.join(source,child),relative+'/'+child);return;}
  if(!stat.isFile())throw Error('Unexpected guide artifact file: '+relative);
  const bytes=fs.readFileSync(source),target=path.join(output,relative);fs.mkdirSync(path.dirname(target),{recursive:true});fs.writeFileSync(target,bytes);files.push({path:relative,sha256:hash(bytes)});
 };
 for(const file of ['index.html','Living-Villages-Field-Guide.pdf','manifest.json','print-proof.json',...fs.readdirSync(guide).filter(f=>/\.(css|js)$/.test(f)).sort()])copy(path.join(guide,file),'guidebook/'+file);
 copy(path.join(guide,'assets'),'guidebook/assets');
 for(const file of fs.readdirSync(qaDir).filter(f=>/\.(json|png)$/.test(f)).sort())copy(path.join(qaDir,file),'qa/'+file);
 const report=Buffer.from(JSON.stringify(environment,null,2)+'\n');fs.writeFileSync(path.join(output,'build-environment.json'),report);files.push({path:'build-environment.json',sha256:hash(report)});
 const provenance={commit,version,sourceDigest:manifest.sourceDigest,files:files.sort((a,b)=>a.path.localeCompare(b.path))};
 fs.writeFileSync(path.join(output,'artifact-manifest.json'),JSON.stringify(provenance,null,2)+'\n');return provenance;
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 const env=guideEnvironment();Object.assign(process.env,env);
 execFileSync(process.execPath,['tools/guidebook/check.mjs'],{cwd:ROOT,stdio:'inherit',env});
 const commit=execFileSync('git',['rev-parse','HEAD'],{cwd:ROOT,encoding:'utf8'}).trim();
 const result=stageGuideArtifact({root:ROOT,qaDir:path.join(env.GUIDEBOOK_PRINT_TMP,'qa'),output:path.join(ROOT,'dist/guidebook'),commit,environment:await environmentReport()});
 console.log(`Staged ${result.files.length} verified guide files for ${result.commit} / v${result.version}.`);
}
