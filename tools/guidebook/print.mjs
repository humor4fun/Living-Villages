// The PDF is printed from the same HTML/CSS readers see; no parallel layout engine.
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import http from 'node:http';
import {createRequire} from 'node:module';
import {spawnSync} from 'node:child_process';
import {ROOT,sha} from './data.mjs';
const require=createRequire(import.meta.url),dir=path.join(ROOT,'guidebook'),manifest=JSON.parse(fs.readFileSync(path.join(dir,'manifest.json')));
let modulePath=process.env.GUIDEBOOK_PLAYWRIGHT;
if(!modulePath){try{modulePath=require.resolve('playwright');}catch{modulePath=path.join(os.homedir(),'.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright/index.mjs');}}
if(!fs.existsSync(modulePath))throw Error('Install Playwright, or set GUIDEBOOK_PLAYWRIGHT to its module entry point.');
const {chromium}=await import(modulePath);
const printViews=new Map();
const mime={'.html':'text/html','.css':'text/css','.js':'text/javascript','.svg':'image/svg+xml','.png':'image/png','.ttf':'font/ttf','.pdf':'application/pdf','.json':'application/json'};
const server=http.createServer((req,res)=>{const url=new URL(req.url,'http://localhost');if(printViews.has(url.pathname)){res.setHeader('Content-Type','text/html');return res.end(printViews.get(url.pathname));}const target=path.resolve(dir,'.'+decodeURIComponent(new URL(req.url,'http://localhost').pathname));if(!target.startsWith(dir+path.sep)&&target!==dir){res.writeHead(403);return res.end();}const file=target===dir?path.join(dir,'index.html'):target;try{res.setHeader('Content-Type',mime[path.extname(file)]??'application/octet-stream');res.end(fs.readFileSync(file));}catch{res.writeHead(404);res.end();}});
await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
const cache=path.join(os.homedir(),'.cache/ms-playwright');
const fallback=fs.existsSync(cache)?fs.readdirSync(cache).filter(x=>/^chromium-\d+$/.test(x)).sort((a,b)=>Number(b.split('-')[1])-Number(a.split('-')[1])).flatMap(x=>['chrome-linux64/chrome','chrome-linux/chrome'].map(p=>path.join(cache,x,p))).find(p=>fs.existsSync(p)):undefined;
const executablePath=process.env.GUIDEBOOK_CHROMIUM??(fs.existsSync(chromium.executablePath())?chromium.executablePath():fallback);
if(!executablePath)throw Error('Install Chromium with Playwright, or set GUIDEBOOK_CHROMIUM.');
const browser=await chromium.launch({headless:true,executablePath,args:['--no-sandbox','--disable-dev-shm-usage','--disable-gpu']});
try{
 const page=await browser.newPage({viewport:{width:1100,height:1200},deviceScaleFactor:1});const errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:'+server.address().port+'/index.html',{waitUntil:'networkidle',timeout:120000});
 await page.evaluate(async()=>{await document.fonts.ready;});
 await page.emulateMedia({media:'print'});
 const audit=await page.evaluate(()=>[...document.querySelectorAll('.sheet')].map(p=>{const content=p.querySelector('.page-content'),rect=p.getBoundingClientRect(),footer=p.querySelector('.page-footer').getBoundingClientRect(),children=[...content.querySelectorAll('*')].filter(e=>getComputedStyle(e).display!=='none').map(e=>({tag:e.tagName,rect:e.getBoundingClientRect()})),outside=children.filter(e=>e.rect.bottom>footer.top-5||e.rect.left<rect.left+20||e.rect.right>rect.right-20);return {id:p.id,width:rect.width,height:rect.height,overflow:content.scrollHeight-content.clientHeight,outside:outside.slice(0,3).map(e=>({tag:e.tag,bottom:e.rect.bottom-footer.top}))};}));
 const bookLinks=await page.evaluate(()=>[...document.querySelectorAll('.sheet a[href^="#"]')].flatMap(a=>{const sheet=a.closest('.sheet'),paper=sheet.getBoundingClientRect(),target=a.getAttribute('href').slice(1);return [...a.getClientRects()].filter(r=>r.width&&r.height).map(r=>[Number(sheet.dataset.page)-1,[(r.left-paper.left)*.75,792-(r.bottom-paper.top)*.75,(r.right-paper.left)*.75,792-(r.top-paper.top)*.75],target]);}));
 const bad=audit.filter(p=>Math.abs(p.width-816)>.2||Math.abs(p.height-1056)>.2||p.overflow>2||p.outside.length);
 fs.mkdirSync('/tmp/living-villages-guide/qa',{recursive:true});fs.writeFileSync('/tmp/living-villages-guide/qa/layout.json',JSON.stringify(audit,null,2));
 if(errors.length)throw Error(errors.join('\n'));
 if(bad.length){for(const p of bad.slice(0,10))await page.locator('#'+p.id).screenshot({path:'/tmp/living-villages-guide/qa/'+p.id+'.png'});console.log(JSON.stringify(bad,null,2));throw Error(`${bad.length} pages overflow or violate Letter dimensions.`);}
 // Validate web controls before creating small, canonical print views. Each
 // navigation releases the previous document instead of decoding the full
 // illustrated book into multiple renderer tabs at the same time.
 await page.emulateMedia({media:'screen'});
 if(await page.locator('#print-book').getAttribute('href')!=='Living-Villages-Field-Guide.pdf')throw Error('Print control must open the verified PDF.');
 await page.locator('#first-village .page-content img').first().click();await page.locator('.art-viewer[open] img').evaluate(img=>img.decode());if(!await page.locator('.art-viewer[open]').count())throw Error('Render inspection did not open.');await page.locator('.art-viewer button').click();
 await page.locator('#guide-search').fill('windmill');await page.waitForTimeout(100);if(await page.locator('#search-results a').count()<1)throw Error('Search did not find windmill.');
 await page.locator('#chapter-jump').selectOption('gravestones');await page.waitForTimeout(150);
 const pdf=path.join(dir,'Living-Villages-Field-Guide.pdf'),parts=[],partDir=fs.mkdtempSync('/tmp/living-villages-guide/pdf-parts-');
 const linkFile=path.join(partDir,'links.json');fs.writeFileSync(linkFile,JSON.stringify(bookLinks));
 const screenshots=new Set(['clinic-treatment','editions','java-preview','index-1','index-2','cover','contents','first-village','building-character','village-lighting','streetlights','street-decorations','biome-showcase-1','biome-showcase-2','toolkit','professions-1','professions-10','professions-11','professions-12','professions-13','professions-14','working-town','worker-stores','explorers-and-crews','founding-teams','field-and-forest','mining-crews','defensive-professions','factions','machine-recipes','caravans','gravestones','buildings-homes-1','buildings-workplaces-1','buildings-landmarks-1','building-castle','building-mansion','building-mega_eiffel','building-mega_stadium','rooms-1','edition-notes']);
 for(let first=1;first<=manifest.pageCount;first++){const last=Math.min(manifest.pageCount,first);const html=await page.evaluate(({first,last,base})=>{const copy=document.documentElement.cloneNode(true);for(const e of copy.querySelectorAll('script,.toolbar,.book-status,.art-viewer'))e.remove();for(const [i,e] of [...copy.querySelectorAll('.sheet')].entries())if(i+1<first||i+1>last)e.remove();const tag=document.createElement('base');tag.href=base;copy.querySelector('head').prepend(tag);return '<!doctype html>'+copy.outerHTML;},{first,last,base:page.url()});printViews.set('/__print__/'+first+'.html',html);}
 await page.close();
 for(let first=1;first<=manifest.pageCount;first++){
  const printContext=await browser.newContext({viewport:{width:1100,height:1200},deviceScaleFactor:1}),printPage=await printContext.newPage();
  const last=Math.min(manifest.pageCount,first),file=path.join(partDir,first+'.pdf');
  await printPage.goto('http://127.0.0.1:'+server.address().port+'/__print__/'+first+'.html',{waitUntil:'networkidle'});await printPage.emulateMedia({media:'print'});await printPage.evaluate(async()=>{await document.fonts.ready;for(const i of document.images)i.loading='eager';await Promise.all([...document.images].map(i=>i.decode().catch(()=>{throw Error('Cannot decode print image '+i.src);})));});
  console.log('Printing canonical pages '+first+'-'+last);await printPage.pdf({path:file,preferCSSPageSize:true,printBackground:true,displayHeaderFooter:false,tagged:false,outline:false,timeout:120000});parts.push(file);
  await printPage.emulateMedia({media:'screen'});await printPage.evaluate(()=>document.documentElement.style.scrollBehavior='auto');for(const id of screenshots)if(await printPage.locator('#'+id).count())await printPage.locator('#'+id).screenshot({path:'/tmp/living-villages-guide/qa/'+id+'.png',timeout:30000});
  await printContext.close();
 }
 const py=process.env.GUIDEBOOK_PYTHON??path.join(os.homedir(),'.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python');
 const result=spawnSync(fs.existsSync(py)?py:'python3',[path.join(ROOT,'tools/guidebook/pdf_verify.py'),pdf,'--links='+linkFile,...parts],{encoding:'utf8'});if(result.status!==0)throw Error(result.stderr||result.stdout);process.stdout.write(result.stdout);
 const proof={sourceDigest:manifest.sourceDigest,pdfSha256:sha(fs.readFileSync(pdf)),pageCount:manifest.pageCount,paperPoints:[612,792],layoutChecked:true,searchChecked:true,renderInspectionChecked:true};fs.writeFileSync(path.join(dir,'print-proof.json'),JSON.stringify(proof,null,2)+'\n');
 fs.mkdirSync(path.join(ROOT,'output/pdf'),{recursive:true});fs.copyFileSync(pdf,path.join(ROOT,'output/pdf/Living-Villages-Field-Guide.pdf'));
 console.log('Verified every HTML page, browser search, Letter PDF dimensions and extracted PDF text.');
}finally{await browser.close();server.close();}
