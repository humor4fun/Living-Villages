import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import {spawnSync} from 'node:child_process';
const bundled=path.join(os.homedir(),'.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python');
const python=process.env.GUIDEBOOK_PYTHON??(fs.existsSync(bundled)?bundled:'python3');
for(const [bin,args] of [[process.execPath,['tools/guidebook/fetch-assets.mjs']],[process.execPath,['tools/guidebook/data.mjs','--export']],[python,['tools/guidebook/illustrate.py']],[process.execPath,['tools/guidebook/generate.mjs']],[process.execPath,['tools/guidebook/print.mjs']]]){
 const r=spawnSync(bin,args,{stdio:'inherit',env:{...process.env,GUIDEBOOK_PYTHON:python}});if(r.status!==0)process.exit(r.status??1);
}
