// Vanilla source files stay in an external cache, never in the add-on archive.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {fileURLToPath} from 'node:url';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
const run=promisify(execFile),commit='8f675ac1018d3c170a8cc1027421275c7867ad2b';
export const CACHE=process.env.GUIDEBOOK_ASSET_CACHE??'/tmp/living-villages-bedrock-assets/'+commit;
const lockPath=new URL('./render-assets.lock.json',import.meta.url);
const sha=b=>crypto.createHash('sha256').update(b).digest('hex');
const blobSha=b=>crypto.createHash('sha1').update('blob '+b.length+'\0').update(b).digest('hex');
async function downloadBlob(repository,blob){
 const {stdout}=await run('gh',['api',`repos/${repository}/git/blobs/${blob}`,'--jq','.content'],{maxBuffer:15*1024*1024});
 return Buffer.from(stdout,'base64');
}
export async function fetchAssets({lock,cache=CACHE,download=downloadBlob}){
 if(lock.commit!==commit)throw Error('Unexpected asset revision');
 cache=path.resolve(cache);
 let next=0,downloaded=0;
 await Promise.all(Array.from({length:4},async()=>{while(next<lock.assets.length){
  const entry=lock.assets[next++],file=path.resolve(cache,entry.path);
  if(!file.startsWith(cache+path.sep))throw Error('Invalid asset path');
  let bytes=fs.existsSync(file)?fs.readFileSync(file):null;
  const missingOrCorrupt=!bytes||blobSha(bytes)!==entry.blob||(entry.sha256&&entry.sha256!==sha(bytes));
  if(missingOrCorrupt)bytes=await download(lock.repository,entry.blob);
  if(blobSha(bytes)!==entry.blob)throw Error('Asset hash mismatch '+entry.path);
  if(entry.sha256&&entry.sha256!==sha(bytes))throw Error('Asset content changed '+entry.path);
  // Never install a response until both pinned hashes have been checked.
  if(missingOrCorrupt){fs.mkdirSync(path.dirname(file),{recursive:true});fs.writeFileSync(file,bytes);downloaded++;}
  entry.sha256=sha(bytes);
 }}));
 return {verified:lock.assets.length,downloaded};
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 const treePath=process.argv.find(a=>a.startsWith('--tree='))?.slice(7);
 const lock=fs.existsSync(lockPath)?JSON.parse(fs.readFileSync(lockPath)): {repository:'Mojang/bedrock-samples',commit,assets:[]};
 if(treePath){const tree=JSON.parse(fs.readFileSync(treePath)).tree,index=new Map(tree.map(e=>[e.path,e]));for(const file of process.argv.filter(a=>a.startsWith('--file=')).map(a=>a.slice(7))){if(!index.has(file))throw Error('Missing official asset '+file);if(!lock.assets.some(a=>a.path===file))lock.assets.push({path:file,blob:index.get(file).sha});}}
 const {verified,downloaded}=await fetchAssets({lock});
 lock.assets.sort((a,b)=>a.path.localeCompare(b.path));if(treePath)fs.writeFileSync(lockPath,JSON.stringify(lock,null,2)+'\n');
 console.log(`Verified ${verified} pinned Bedrock source assets (${downloaded} downloaded).`);
}
