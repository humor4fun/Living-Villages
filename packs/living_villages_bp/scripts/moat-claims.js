// Claims describe the FINAL authored cells, not the enclosing rectangular ditch.
// Keep this separate from blueprint generation: old layouts/hashes must not change.
export const MOAT_CLAIM_VERSION=1;
export const moatCellKey=p=>`${p.x},${p.y},${p.z}`;
const point=p=>p&&[p.x,p.y,p.z].every(Number.isSafeInteger);
const inBasin=(p,m)=>p.x>=m.x0&&p.x<=m.x1&&p.z>=m.z0&&p.z<=m.z1&&
 !(p.x>=m.innerX0&&p.x<=m.innerX1&&p.z>=m.innerZ0&&p.z<=m.innerZ1)&&
 p.y>m.bottomY&&p.y<=m.waterY;
const fluids=new Set(['minecraft:water','minecraft:flowing_water','minecraft:lava','minecraft:flowing_lava']);
export function moatCost(mode,n){
 if(!['dry','water','lava'].includes(mode)||!Number.isSafeInteger(n)||n<1||n>16384)throw Error('Invalid moat mode or fillable-cell count');
 return mode==='dry'?0:mode==='water'?2:Math.ceil(n/20);
}
export function validateMoatClaim(c){
 if(!c||c.version!==MOAT_CLAIM_VERSION||typeof c.id!=='string'||!/^[-\w:]{1,160}$/.test(c.id)||
  !point(c.origin)||!Array.isArray(c.cells)||c.cells.length<1||c.cells.length>16384||
  c.fillableCount!==c.cells.length||!['legacy-uncredited','commissioned-dry'].includes(c.migration)||
  !Number.isSafeInteger(c.revision)||c.revision<0)throw Error('Unsupported moat claim; preserve saved record');
 const seen=new Set();
 for(const p of c.cells){if(!point(p)||seen.has(moatCellKey(p)))throw Error('Invalid or duplicate moat cell');seen.add(moatCellKey(p));}
 return c;
}
// canonicalPlan must be the exact saved design/seed/decor/faction with no local
// palette substitutions: dry-biome water->air must not erase the basin topology.
// The final block map excludes bridge piers, decks, lights and other fixtures.
export function createMoatClaim(id,origin,canonicalPlan,migration='legacy-uncredited'){
 if(!point(origin))throw Error('Invalid moat origin');
 const cells=canonicalPlan.blocks.filter(p=>fluids.has(p.type)&&(canonicalPlan.moats??[]).some(m=>inBasin(p,m)))
  .map(({x,y,z})=>({x:x+origin.x,y:y+origin.y,z:z+origin.z}))
  .sort((a,b)=>a.y-b.y||a.z-b.z||a.x-b.x);
 if(!cells.length)return null;
 return validateMoatClaim({version:MOAT_CLAIM_VERSION,id,origin:{...origin},cells,fillableCount:cells.length,migration,revision:0});
}
// Legacy water is deliberately not ownership evidence. Equal block types cannot
// distinguish a builder's water from a later player edit (including ABA).
export function previewMoat(claim,mode,read,owned=new Map()){
 validateMoatClaim(claim);
 const cost=moatCost(mode,claim.fillableCount),problems=[];
 for(const at of claim.cells){
  const b=read(at),k=moatCellKey(at),receipt=owned.get(k);
  if(!b){problems.push({at,kind:'unloaded',message:'Load this basin cell and its containing chunk'});continue;}
  if(receipt&&b.revision===receipt.revision&&b.state===receipt.state)continue;
  if(b.type==='minecraft:air')continue;
  problems.push({at,kind:fluids.has(b.type)?'foreign-fluid':'blocked',message:fluids.has(b.type)?
   'Uncredited or player fluid: remove it yourself before managing this basin':
   'Player block or fixture: clear it yourself; moat controls never overwrite it'});
 }
 return {mode,fillableCount:claim.fillableCount,cost,item:mode==='dry'?null:`minecraft:${mode}_bucket`,problems};
}
