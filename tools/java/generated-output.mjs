// Shared writer inventory: the catalog and asset producers declare every byte
// they actually emit. No hand-maintained catalog/texture filename allowlist.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
export const generatedRoot=path.resolve('java/src/generated/resources');
const written=new Map();
export function beginGenerated(){fs.rmSync(path.dirname(generatedRoot),{recursive:true,force:true});written.clear();}
export function writeGenerated(relative,bytes){
 if(path.isAbsolute(relative)||relative.split(/[\\/]/).includes('..'))throw Error('Unsafe generated resource path');
 const file=path.join(generatedRoot,relative);fs.mkdirSync(path.dirname(file),{recursive:true});
 fs.writeFileSync(file,bytes);written.set(relative.replaceAll('\\','/'),crypto.createHash('sha256').update(bytes).digest('hex'));
}
export function finishGenerated(){
 const out=path.resolve('java/build/lv-generated.json');fs.mkdirSync(path.dirname(out),{recursive:true});
 fs.writeFileSync(out,JSON.stringify(Object.fromEntries([...written].sort()),null,2)+'\n');
}
