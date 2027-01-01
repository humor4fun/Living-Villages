import {constructionRequest} from './clerk-sources.js';
import {parseState,SCHEMA} from "./domain.js";
export const SAVE="living_villages:state";
const CHUNK=8000,MAX_JOURNAL=2000000;
export function utf8Bytes(value) {
  let bytes=0;for(const character of value){const n=character.codePointAt(0);bytes+=n<=0x7f ? 1 : n<=0x7ff ? 2 : n<=0xffff ? 3 : 4;}return bytes;
}
const key=id=>`living_villages:v_${id}`;
const recordPrefix=id=>`living_villages:record_${id}__`;
const clearingPrefix=id=>`living_villages:clearing_${id}__`;
const terrainPrefix=id=>`living_villages:terrain_${id}__`;
const checksum=value=>{
  let a=2166136261,b=0x9e3779b9;
  for(let i=0;i<value.length;i++){a=Math.imul(a^value.charCodeAt(i),16777619);b=Math.imul(b^value.charCodeAt(i),2246822519);}
  return (a>>>0).toString(36)+"_"+(b>>>0).toString(36)+"_"+value.length;
};
function hydrate(village,get,cache) {
  const clearing=village.clearing?.external;
  if(clearing){
    if(typeof clearing.id!=="string"||!/^[a-z0-9_]+$/.test(clearing.id)||!Number.isSafeInteger(clearing.length)||clearing.length<=CHUNK||clearing.count!==Math.ceil(clearing.length/CHUNK))throw new Error("Invalid external clearing review");
    const chunks=[];for(let i=0;i<clearing.count;i++){const name=clearingPrefix(village.id)+clearing.id+"_"+i,value=get(name);if(typeof value!=="string"||value.length>CHUNK)throw new Error("Missing clearing review chunk");chunks.push(value);cache.set(name,value);}
    const data=chunks.join("");if(data.length!==clearing.length||checksum(data)!==clearing.id)throw new Error("Clearing review checksum mismatch");village.clearing=JSON.parse(data);
  }
  const ref=village.pending?.terrain?.external;if(!ref)return village;
  if(typeof ref.id!=="string" || !/^[a-z0-9_]+$/.test(ref.id) || !Number.isInteger(ref.length) || ref.length<=CHUNK || ref.length>MAX_JOURNAL || ref.count!==Math.ceil(ref.length/CHUNK))throw new Error("Invalid external terrain journal");
  let data="";
  for(let i=0;i<ref.count;i++) {
    const id=terrainPrefix(village.id)+ref.id+"_"+i,value=get(id);
    if(typeof value!=="string" || value.length>CHUNK)throw new Error("Missing terrain journal chunk");
    data+=value;cache.set(id,value);
  }
  if(data.length!==ref.length || checksum(data)!==ref.id)throw new Error("Terrain journal checksum mismatch");
  village.pending.terrain=JSON.parse(data);return village;
}
export function loadState(get,cache=new Map()) {
  const raw=get(SAVE);if(raw===undefined)return parseState(undefined);
  const index=JSON.parse(raw);if(!Array.isArray(index.villageIds))return parseState(raw);
  if(new Set(index.villageIds).size!==index.villageIds.length || index.villageIds.some(id=>typeof id!=="string"))throw new Error("Invalid village index");
  const villages=index.villageIds.map(id=>{
    const record=get(key(id));let village=JSON.parse(record);
    if(village.record) {
      const ref=village.record;
      if(typeof ref.id!=="string" || !/^[a-z0-9_]+$/.test(ref.id) || !Number.isInteger(ref.length) || ref.length<=CHUNK || ref.length>500000 || ref.count!==Math.ceil(ref.length/CHUNK))throw new Error("Invalid external village record");
      let data="";
      for(let i=0;i<ref.count;i++){const name=recordPrefix(id)+ref.id+"_"+i,value=get(name);if(typeof value!=="string" || value.length>CHUNK)throw new Error("Missing village record chunk");data+=value;cache.set(name,value);}
      if(data.length!==ref.length || checksum(data)!==ref.id)throw new Error("Village record checksum mismatch");
      village=JSON.parse(data);
    }
    if(village.id!==id)throw new Error("Mismatched village record");
    cache.set(key(id),record);return hydrate(village,get,cache);
  });
  return parseState(JSON.stringify({schema:index.schema,villages}));
}
export function saveState(state,set,cache) {
  for(const village of state.villages) {
    try{constructionRequest(village);}catch{/* Reporting never blocks the authoritative settlement save. */}
    if(utf8Bytes(village.name)>512)throw new Error("Village name too large");
    let record=village,active="";
    if(village.pending?.terrain) {
      const data=JSON.stringify(village.pending.terrain);
      if(data.length>MAX_JOURNAL)throw new Error("Terrain journal too large");
      if(data.length>CHUNK) {
        const id=checksum(data),count=Math.ceil(data.length/CHUNK);active=terrainPrefix(village.id)+id+"_";
        // Content-addressed chunks are written before publishing the town's
        // reference. Interrupted writes cannot corrupt the previous journal.
        for(let i=0;i<count;i++) {
          const name=active+i,value=data.slice(i*CHUNK,(i+1)*CHUNK);
          if(cache.get(name)!==value){set(name,value);cache.set(name,value);}
        }
        record={...village,pending:{...village.pending,terrain:{external:{id,count,length:data.length}}}};
      }
    }
    let clearingActive="";
    if(village.clearing){
      const data=JSON.stringify(village.clearing).replace(/[\u007f-\uffff]/g,c=>"\\u"+c.charCodeAt(0).toString(16).padStart(4,"0"));
      if(data.length>CHUNK){const ref={id:checksum(data),count:Math.ceil(data.length/CHUNK),length:data.length};clearingActive=clearingPrefix(village.id)+ref.id+"_";
        for(let i=0;i<ref.count;i++){const name=clearingActive+i,part=data.slice(i*CHUNK,(i+1)*CHUNK);if(cache.get(name)!==part){set(name,part);cache.set(name,part);}}
        record={...record,clearing:{external:ref}};
      }
    }
    let value=JSON.stringify(record),recordActive="";const id=key(village.id);
    if(utf8Bytes(value)>30000) {
      // ASCII record chunks cannot split a surrogate pair across native strings.
      value=value.replace(/[\u007f-\uffff]/g,c=>"\\u"+c.charCodeAt(0).toString(16).padStart(4,"0"));
      if(value.length>500000){
        // Optional reporting cannot turn a previously fitting source save into a
        // prerequisite. Retain original construction/cargo; expose lost detail.
        const copy=JSON.parse(JSON.stringify(record));delete copy.clerkConstruction;delete copy.clerkConstructionLast;delete copy.clerkConstructionNext;for(const b of copy.completed??[])delete b.clerkConstruction;
        value=JSON.stringify(copy).replace(/[\u007f-\uffff]/g,c=>"\\u"+c.charCodeAt(0).toString(16).padStart(4,"0"));
        if(value.length>500000)throw new Error("Village record too large");village.clerkReportGap=true;
      }
      const ref={id:checksum(value),count:Math.ceil(value.length/CHUNK),length:value.length};recordActive=recordPrefix(village.id)+ref.id+"_";
      for(let i=0;i<ref.count;i++){const name=recordActive+i,part=value.slice(i*CHUNK,(i+1)*CHUNK);if(cache.get(name)!==part){set(name,part);cache.set(name,part);}}
      value=JSON.stringify({id:village.id,record:ref});
    }
    if(cache.get(id)!==value){set(id,value);cache.set(id,value);}
    for(const name of [...cache.keys()])if(name.startsWith(recordPrefix(village.id)) && (!recordActive || !name.startsWith(recordActive))){try{set(name,undefined);cache.delete(name);}catch{}}
    for(const name of [...cache.keys()])if(name.startsWith(clearingPrefix(village.id))&&(!clearingActive||!name.startsWith(clearingActive))){try{set(name,undefined);cache.delete(name);}catch{}}
    // Only collect known obsolete chunks after the new town record commits.
    for(const name of [...cache.keys()])if(name.startsWith(terrainPrefix(village.id)) && (!active || !name.startsWith(active))) {
      try {set(name,undefined);cache.delete(name);}catch {/* Retrying a later save is safe. */}
    }
  }
  const value=JSON.stringify({schema:SCHEMA,villageIds:state.villages.map(v=>v.id)});
  if(cache.get(SAVE)!==value){set(SAVE,value);cache.set(SAVE,value);}
}
