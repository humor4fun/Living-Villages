// Read canonical IDs without constructing geometry or generating guide artifacts.
import path from 'node:path';
import {pathToFileURL} from 'node:url';
const root = path.resolve(process.argv[2] ?? new URL('../..', import.meta.url).pathname);
const scripts = path.join(root, 'packs/living_villages_bp/scripts');
const {CATALOG_VARIANTS} = await import(pathToFileURL(path.join(scripts, 'blueprints.js')));
const {ROLE_CATALOG} = await import(pathToFileURL(path.join(scripts, 'role-catalog.js')));
console.log(JSON.stringify({buildings: Object.keys(CATALOG_VARIANTS), roles: ROLE_CATALOG.roles.map(role => role.id)}));
