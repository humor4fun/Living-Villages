import {parseState,SCHEMA} from "./domain.js";
export const SAVE="living_villages:state";
function utf8Bytes(value) {
  let bytes=0;
  for(const character of value) {
    const n=character.codePointAt(0);
    bytes+=n<=0x7f ? 1 : n<=0x7ff ? 2 : n<=0xffff ? 3 : 4;
  }
  return bytes;
}
const key=id=>`living_villages:v_${id}`;
export function loadState(get) {
  const raw=get(SAVE);
  if(raw===undefined) return parseState(undefined);
  const index=JSON.parse(raw);
  if(!Array.isArray(index.villageIds)) return parseState(raw);
  if(new Set(index.villageIds).size!==index.villageIds.length || index.villageIds.some(id=>typeof id!=="string")) throw new Error("Invalid village index");
  const villages=index.villageIds.map(id=>{
    const village=JSON.parse(get(key(id)));
    if(village.id!==id) throw new Error("Mismatched village record");
    return village;
  });
  return parseState(JSON.stringify({schema:index.schema,villages}));
}
export function saveState(state,set,cache) {
  // Store towns separately so a growing world stays below each property's limit.
  for(const village of state.villages) {
    const value=JSON.stringify(village),id=key(village.id);
    if(utf8Bytes(value)>30000) throw new Error("Village record too large");
    if(cache.get(id)!==value) {set(id,value);cache.set(id,value);}
  }
  const value=JSON.stringify({schema:SCHEMA,villageIds:state.villages.map(v=>v.id)});
  if(cache.get(SAVE)!==value) {set(SAVE,value);cache.set(SAVE,value);}
}
