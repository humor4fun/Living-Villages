// The physical marker is the native persistent actor itself. No inventory or
// collectible loot is involved. Its identity, inscription and retired state
// serialize together; the town record is an index, not proof of placement.
export const HOSTILE_MARKER='living_villages:hostile_marker';
export const MARKER_META='living_villages:hostile_marker_identity';
const at=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
export function createHostileMarkers({world}){
 const dim=()=>world.getDimension('overworld');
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
 function publish(record){
  let e;try{
   e=dim().spawnEntity(HOSTILE_MARKER,{x:record.at.x+.5,y:record.at.y,z:record.at.z+.5});
   e.setDynamicProperty(MARKER_META,JSON.stringify(record));
   e.setProperty('living_villages:victory',record.kind==='reward');
   if(!read(e))throw Error('Native hostile marker identity readback failed');
   show(e);return e;
  }catch(error){if(e?.isValid)e.remove();throw error;}
 }
 function retire(e){if(!read(e))return false;e.triggerEvent('living_villages:retire');e.setProperty('living_villages:retired',true);show(e);return true;}
 return {read,find,retired,show,publish,retire,cell:at};
}
