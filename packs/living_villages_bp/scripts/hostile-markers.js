// Whole native actor ownership, not appearance or query absence, authorizes a
// marker. Native identity/inscription/retirement serialize on the same actor.
export const HOSTILE_MARKER='living_villages:hostile_marker';
export const MARKER_META='living_villages:hostile_marker_identity';
const at=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
export function createHostileMarkers({world}){
 const dim=()=>world.getDimension('overworld');
 const entity=id=>{try{return id?world.getEntity(id):undefined;}catch{return;}};
 function read(e){try{
  if(!e?.isValid||e.typeId!==HOSTILE_MARKER)return;
  const r=JSON.parse(e.getDynamicProperty(MARKER_META)??'null');
  if(r?.version!==1||!['site','reward'].includes(r.kind)||typeof r.id!=='string'||typeof r.town!=='string'||!r.at||!['x','y','z'].every(k=>Number.isInteger(r.at[k]))||typeof r.inscription!=='string')return;
  if(r.kind==='reward'&&(typeof r.owner!=='string'||typeof r.name!=='string'))return;
  return r;
 }catch{return;}}
 function find(kind,id,town){return dim().getEntities({type:HOSTILE_MARKER}).filter(e=>{const r=read(e);return r?.kind===kind&&r.id===id&&r.town===town;});}
 function retired(e){return e.getProperty('living_villages:retired')===true;}
 function show(e){const r=read(e);if(!r)return false;
  const victory=r.kind==='reward';if(e.getProperty('living_villages:victory')!==victory)e.setProperty('living_villages:victory',victory);
  const text=retired(e)?'':r.inscription;if(e.nameTag!==text)e.nameTag=text;
  if(e.getProperty('living_villages:shown')!==true)e.setProperty('living_villages:shown',true);return true;
 }
 function publication(r){
  if(!r.publication)r.publication={version:1,operation:r.id+':publication',id:r.entity??null,
   stage:r.entity?'published':r.phase==='planned'||r.phase==='pending'?'unissued':'uncertain'};
  return r.publication;
 }
 function owns(e,record,p){const r=read(e);return r?.kind===record.kind&&r.id===record.id&&r.town===record.town&&(!r.operation||r.operation===p.operation);}
 function locate(record,p){
  if(p.id){const e=entity(p.id);if(!e?.isValid)return;return e;}
  const candidates=find(record.kind,record.id,record.town).filter(e=>!read(e).operation||read(e).operation===p.operation);
  if(candidates.length>1)throw Error('Conflicting native marker identities for '+p.operation+'; preserve both for inspection');
  return candidates[0];
 }
 function publish(record,retained,save=()=>{},mayCreate=true){
  const p=retained??{version:1,operation:record.id+':publication',id:null,stage:'unissued'};
  let e=locate(record,p);
  try{
   if(e&&!p.id){p.id=e.id;p.stage='configured';save();}
   if(!e){
    if(p.id||p.stage!=='unissued'||!mayCreate)return;
    p.stage='creating';
    try{save();}catch(error){p.stage='unissued';throw error;} // create was not invoked
    try{e=dim().spawnEntity(HOSTILE_MARKER,{x:record.at.x+.5,y:record.at.y,z:record.at.z+.5});}
    catch(error){p.stage='uncertain';p.failure='Native creation returned no identity; preserve the attempted operation for positive recovery';save();throw error;}
    // First action after native return: capture the assigned identity. No tag,
    // metadata, role, name, or callback can throw before this retained reference.
    p.id=e.id;p.stage='created';save();
   }
   if(p.stage==='created')save(); // retry a failed captured-ID checkpoint before initialization
   if(e.typeId!==HOSTILE_MARKER)throw Error('Reserved marker UUID has a foreign native type; preserve it');
   if(!owns(e,record,p)){
    if(p.stage!=='created')throw Error('Reserved marker UUID lacks matching publication provenance; preserve it');
    e.setDynamicProperty(MARKER_META,JSON.stringify({...record,operation:p.operation}));
    if(!owns(e,record,p))throw Error('Native hostile marker identity readback failed');
   }
   p.stage='configured';save();show(e);p.stage='published';save();return e;
  }catch(error){
   // Production publications retain the captured UUID and retry the same actor.
   // A standalone, unindexed unpublished actor can be compensated only by its
   // actual returned reference; no query-absence compensation is permitted.
   if(!retained&&e?.isValid&&p.stage!=='published')e.remove();
   throw error;
  }
 }
 function retire(e){if(!read(e))return false;e.triggerEvent('living_villages:retire');e.setProperty('living_villages:retired',true);show(e);return true;}
 return {read,find,retired,show,publish,publication,locate,retire,cell:at};
}
