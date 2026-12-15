import {spawnSync} from 'node:child_process';
import {ROOT,guideEnvironment} from './environment.mjs';
const env=guideEnvironment();
const result=spawnSync(env.GUIDEBOOK_PYTHON,['tools/guidebook/test_render.py'],{cwd:ROOT,env,stdio:'inherit'});process.exit(result.status??1);
