// Vanilla source files stay in an external cache, never in the add-on archive.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
const run=promisify(execFile),commit='8f675ac1018d3c170a8cc1027421275c7867ad2b';
export const CACHE=process.env.GUIDEBOOK_ASSET_CACHE??'/tmp/living-villages-bedrock-assets/'+commit;
const lockPath=new URL('./render-assets.lock.json',import.meta.url);
const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
const blobSha=b=>crypto.createHash('sha1').update('blob '+b.length+'\0').update(b).digest('hex');
const treePath=process.argv.find(a=>a.startsWith('--tree='))?.slice(7);
let lock=fs.existsSync(lockPath)?JSON.parse(fs.readFileSync(lockPath)): {repository:'Mojang/bedrock-samples',commit,assets:[]};
if(lock.commit!==commit)throw Error('Unexpected asset revision');
if(treePath){const tree=JSON.parse(fs.readFileSync(treePath)).tree,index=new Map(tree.map(e=>[e.path,e]));for(const file of process.argv.filter(a=>a.startsWith('--file=')).map(a=>a.slice(7))){if(!index.has(file))throw Error('Missing official asset '+file);if(!lock.assets.some(a=>a.path===file))lock.assets.push({path:file,blob:index.get(file).sha});}}
let next=0,downloaded=0;
await Promise.all(Array.from({length:4},async()=>{while(next<lock.assets.length){const entry=lock.assets[next++],file=path.join(CACHE,entry.path);if(!file.startsWith(CACHE+path.sep))throw Error('Invalid asset path');let bytes=fs.existsSync(file)?fs.readFileSync(file):null;if(!bytes||blobSha(bytes)!==entry.blob){const {stdout}=await run('gh',['api',`repos/${lock.repository}/git/blobs/${entry.blob}`,'--jq','.content'],{maxBuffer:15*1024*1024});bytes=Buffer.from(stdout,'base64');if(blobSha(bytes)!==entry.blob)throw Error('Asset hash mismatch '+entry.path);fs.mkdirSync(path.dirname(file),{recursive:true});fs.writeFileSync(file,bytes);downloaded++;}if(entry.sha256&&entry.sha256!==sha(bytes))throw Error('Asset content changed '+entry.path);entry.sha256=sha(bytes);}}));
lock.assets.sort((a,b)=>a.path.localeCompare(b.path));if(treePath)fs.writeFileSync(lockPath,JSON.stringify(lock,null,2)+'\n');
console.log(`Verified ${lock.assets.length} pinned Bedrock source assets (${downloaded} downloaded).`);
