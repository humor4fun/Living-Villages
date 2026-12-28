// Survey facts are observations of exposed blocks, never estimates of buried stock.
// A record keeps every distinct walked sample; repeated ticks are idempotent.
export const EXPLORER_OBJECTIVES=['all','deposits','landmarks','hazards'];
export const EXPLORER_LIMITS=Object.freeze({steps:1000,radius:2,reads:24,observations:64,samples:128});
const deposits=new Set(['coal_ore','iron_ore','copper_ore','gold_ore','redstone_ore','lapis_ore','diamond_ore','emerald_ore','nether_gold_ore','nether_quartz_ore','ancient_debris']);
const landmarks=new Set(['obsidian','amethyst_block','budding_amethyst','mossy_cobblestone','spawner']);
const hazards=new Set(['water','flowing_water','lava','flowing_lava','fire','soul_fire','magma','magma_block','cactus','powder_snow','sweet_berry_bush','campfire','soul_campfire']);
export function explorerKind(type){
 if(!type?.startsWith('minecraft:'))return null;
 const name=type.slice(10);if(deposits.has(name.replace(/^deepslate_/,'')))return 'deposits';
 return hazards.has(name)?'hazards':landmarks.has(name)?'landmarks':null;
}
export const explorerKey=p=>`${p.x},${p.y},${p.z}`;
export function observeExplorer(read,at,objective='all'){
 if(!EXPLORER_OBJECTIVES.includes(objective))throw Error('Unknown Explorer objective');
 const result=[];let reads=0,unknown=false;
 // Six short rays stop at their FIRST non-air block. No cave/ore through-wall
 // inspection, terrain-height probing, chunk request or remote settlement lookup.
 for(const [x,y,z] of [[1,0,0],[-1,0,0],[0,0,1],[0,0,-1],[0,-1,0],[0,1,0]]){
  for(let n=1;n<=EXPLORER_LIMITS.radius;n++){
   if(++reads>EXPLORER_LIMITS.reads)break;
   const p={x:at.x+x*n,y:at.y+y*n,z:at.z+z*n},b=read(p);
   if(!b){unknown=true;break;}
   if(b.isAir)continue;
   const kind=explorerKind(b.typeId);if(kind&&(objective==='all'||objective===kind))result.push({key:explorerKey(p)+':'+b.typeId,at:p,type:b.typeId,kind});
   break;
  }
 }
 return {observations:result,unknown,reads};
}
export function retainExplorerEvidence(observations,sample,index){
 const next=JSON.parse(JSON.stringify(observations));
 for(const fact of sample){
  let row=next.find(r=>r.key===fact.key);
  if(!row){if(next.length>=EXPLORER_LIMITS.observations)throw Error('Explorer observation budget reached; return retained findings');row={...fact,samples:[]};next.push(row);}
  if(!row.samples.includes(index)){if(row.samples.length>=EXPLORER_LIMITS.samples)throw Error('Explorer evidence budget reached; return retained findings');row.samples.push(index);}
 }
 return next;
}
export function explorerReports(trails,{delivered=false}={}){
 const result=new Map();
 for(const t of trails){const s=t.survey;if(!s||delivered&&s.stage!=='delivered')continue;
  for(const row of s.observations){let fact=result.get(row.key);if(!fact){fact={key:row.key,at:row.at,type:row.type,kind:row.kind,evidence:[]};result.set(row.key,fact);}
   fact.evidence.push({trail:t.id,staff:s.staff,delivered:s.stage==='delivered',samples:row.samples.map(index=>({index,at:t.points[index]}))});
  }
 }
 return [...result.values()];
}
export function validateExplorerSurvey(s,points){
 const integer=(n,max)=>Number.isInteger(n)&&n>=0&&n<=max;
 const position=p=>p&&[p.x,p.y,p.z].every(Number.isInteger)&&Math.abs(p.x)<=30000000&&Math.abs(p.z)<=30000000&&p.y>=-64&&p.y<=512;
 const coord=p=>Array.isArray(p)&&p.length===3&&position({x:p[0],y:p[1],z:p[2]});
 const fail=()=>{throw Error('Invalid Explorer evidence; preserve original save and native custody');};
 if(!s||s.version!==1||typeof s.staff!=='string'||!s.staff||!EXPLORER_OBJECTIVES.includes(s.objective)||!position(s.archive)||!integer(s.revision,1000000)||!['preparing','outbound','returning','delivery','delivered'].includes(s.stage)||![64,256,1000].includes(s.budget??64)||!integer(s.cursor,EXPLORER_LIMITS.steps)||!Number.isInteger(s.sampled)||s.sampled< -1||s.sampled>EXPLORER_LIMITS.steps||s.pending!==null&&!coord(s.pending)||!Array.isArray(s.observations)||s.observations.length>EXPLORER_LIMITS.observations||!Array.isArray(s.segments)||s.segments.length>EXPLORER_LIMITS.steps)fail();
 if(points&&(!points.length||points.length>(s.budget??64)+1||s.cursor>=points.length||s.sampled>=points.length))fail();
 const keys=new Set();for(const row of s.observations){if(!position(row.at)||row.key!==explorerKey(row.at)+':'+row.type||keys.has(row.key)||explorerKind(row.type)!==row.kind||!Array.isArray(row.samples)||!row.samples.length||row.samples.length>EXPLORER_LIMITS.samples||new Set(row.samples).size!==row.samples.length||row.samples.some(i=>!integer(i,EXPLORER_LIMITS.steps)||points&&i>=points.length))fail();keys.add(row.key);}
 for(const seg of s.segments)if(!coord(seg.from)||!coord(seg.to)||!['blocked','unknown'].includes(seg.state))fail();
 return s;
}
