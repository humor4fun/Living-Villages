import fs from 'node:fs';
import path from 'node:path';
import {spawnSync} from 'node:child_process';
import {ROOT,guideEnvironment} from './environment.mjs';
const env=guideEnvironment();
// Diagnostic artifacts must belong to this build, never a previous attempt.
fs.rmSync(path.join(env.GUIDEBOOK_PRINT_TMP,'qa'),{recursive:true,force:true});
for(const [bin,args] of [[process.execPath,['tools/guidebook/fetch-assets.mjs']],[process.execPath,['tools/guidebook/data.mjs','--export']],[env.GUIDEBOOK_PYTHON,['tools/guidebook/illustrate.py']],[process.execPath,['tools/guidebook/generate.mjs']],[process.execPath,['tools/guidebook/print.mjs']],[process.execPath,['tools/guidebook/check.mjs']]]){
 const r=spawnSync(bin,args,{cwd:ROOT,stdio:'inherit',env});if(r.status!==0)process.exit(r.status??1);
}
