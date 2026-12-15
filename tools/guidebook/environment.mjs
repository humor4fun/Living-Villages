import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import {createRequire} from 'node:module';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {spawnSync} from 'node:child_process';

export const ROOT=fileURLToPath(new URL('../..',import.meta.url));
export const cacheDirectory=path.join(ROOT,'.build-cache/guidebook');
export const portablePython=path.join(cacheDirectory,'venv',process.platform==='win32'?'Scripts/python.exe':'bin/python');
export const browserDirectory=path.join(cacheDirectory,'browsers');
const bundled=path.join(os.homedir(),'.cache/codex-runtimes/codex-primary-runtime/dependencies');
const require=createRequire(import.meta.url);

export function pythonExecutable(){return process.env.GUIDEBOOK_PYTHON??(fs.existsSync(portablePython)?portablePython:fs.existsSync(path.join(bundled,'python/bin/python'))?path.join(bundled,'python/bin/python'):'python3');}
export function playwrightModule(){
 if(process.env.GUIDEBOOK_PLAYWRIGHT)return process.env.GUIDEBOOK_PLAYWRIGHT;
 try{return require.resolve('playwright');}catch{}
 const fallback=path.join(bundled,'node/node_modules/playwright/index.mjs');
 if(fs.existsSync(fallback))return fallback;
 throw Error('Playwright is missing. Run node tools/guidebook/setup.mjs.');
}
export async function playwrightRuntime(){const module=await import(pathToFileURL(playwrightModule()).href);return module.default??module;}
export function chromiumExecutable(chromium){
 if(process.env.GUIDEBOOK_CHROMIUM)return process.env.GUIDEBOOK_CHROMIUM;
 const expected=chromium.executablePath();if(fs.existsSync(expected))return expected;
 // Preserve the existing optional local cache fallback; CI installs its pinned browser.
 const cache=path.join(os.homedir(),'.cache/ms-playwright');
 const fallback=fs.existsSync(cache)?fs.readdirSync(cache).filter(x=>/^chromium-\d+$/.test(x)).sort((a,b)=>Number(b.split('-')[1])-Number(a.split('-')[1])).flatMap(x=>['chrome-linux64/chrome','chrome-linux/chrome'].map(p=>path.join(cache,x,p))).find(p=>fs.existsSync(p)):undefined;
 if(fallback)return fallback;
 throw Error('Chromium is missing. Run node tools/guidebook/setup.mjs.');
}
export function guideEnvironment(){
 const env={...process.env,GUIDEBOOK_PYTHON:pythonExecutable()};
 env.GUIDEBOOK_WORK_DIR??=path.join(cacheDirectory,'work');
 env.GUIDEBOOK_PRINT_TMP??=env.GUIDEBOOK_WORK_DIR;
 if(!env.PLAYWRIGHT_BROWSERS_PATH&&fs.existsSync(browserDirectory))env.PLAYWRIGHT_BROWSERS_PATH=browserDirectory;
 return env;
}
export async function environmentReport(){
 Object.assign(process.env,guideEnvironment());
 const python=pythonExecutable();
 const result=spawnSync(python,['-c',`import json,sys,importlib.metadata as m
names=['Pillow','numpy','pypdf','pdfplumber','pdfminer.six','pypdfium2','charset-normalizer','cryptography','cffi','pycparser']
print(json.dumps({'version':sys.version.split()[0],'packages':{n:m.version(n) for n in names}}))`],{encoding:'utf8'});
 if(result.status!==0)throw Error('Guide Python dependencies are missing or broken. Run node tools/guidebook/setup.mjs.\n'+(result.stderr??result.error?.message??''));
 const modulePath=playwrightModule(),{chromium}=await playwrightRuntime();
 const packagePath=require.resolve('playwright/package.json',{paths:[path.dirname(modulePath)]});
 const playwright=JSON.parse(fs.readFileSync(packagePath)).version;
 const executable=chromiumExecutable(chromium);
 const version=spawnSync(executable,['--version'],{encoding:'utf8'});
 if(version.status!==0)throw Error('Pinned Chromium is missing or cannot run. Run node tools/guidebook/setup.mjs --with-deps on Ubuntu.\n'+(version.stderr??version.error?.message??''));
 return {node:process.versions.node,python:JSON.parse(result.stdout),playwright,chromium:version.stdout.trim()};
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 try{console.log(JSON.stringify(await environmentReport(),null,2));}catch(error){console.error(error.message);process.exitCode=1;}
}
