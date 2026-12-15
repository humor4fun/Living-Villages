// Explicit provisioning; ordinary guide builds never install packages or run sudo.
import fs from 'node:fs';
import path from 'node:path';
import {spawnSync} from 'node:child_process';
import {ROOT,cacheDirectory,portablePython,browserDirectory,environmentReport} from './environment.mjs';

const args=new Set(process.argv.slice(2));
if([...args].some(a=>a!=='--with-deps'&&!a.startsWith('--python=')))throw Error('Usage: node tools/guidebook/setup.mjs [--with-deps] [--python=python3]');
const python=[...args].find(a=>a.startsWith('--python='))?.slice(9)??'python3';
function run(command,argv,env=process.env){const r=spawnSync(command,argv,{cwd:ROOT,env,stdio:'inherit'});if(r.status!==0)throw Error(`${command} failed (${r.status??r.error?.message}). For Ubuntu Python, install python3-venv if venv is unavailable.`);}
fs.mkdirSync(cacheDirectory,{recursive:true});
run(process.platform==='win32'?'npm.cmd':'npm',['ci','--prefix','tools/guidebook','--ignore-scripts','--no-audit','--no-fund']);
if(!fs.existsSync(portablePython))run(python,['-m','venv',path.join(cacheDirectory,'venv')]);
run(portablePython,['-m','pip','install','--disable-pip-version-check','--require-hashes','--only-binary=:all:','-r','tools/guidebook/requirements.lock']);
process.env.PLAYWRIGHT_BROWSERS_PATH??=browserDirectory;
run(process.execPath,['tools/guidebook/node_modules/playwright/cli.js','install',...(args.has('--with-deps')?['--with-deps']:[]),'chromium']);
process.env.GUIDEBOOK_PYTHON=portablePython;
console.log(JSON.stringify(await environmentReport(),null,2));
