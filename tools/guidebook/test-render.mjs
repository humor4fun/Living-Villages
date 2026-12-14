import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import {spawnSync} from 'node:child_process';
const bundled=path.join(os.homedir(),'.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python');
const py=process.env.GUIDEBOOK_PYTHON??(fs.existsSync(bundled)?bundled:'python3');
const result=spawnSync(py,['tools/guidebook/test_render.py'],{stdio:'inherit'});process.exit(result.status??1);
