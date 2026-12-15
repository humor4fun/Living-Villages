// Versioned appearance is part of the saved material snapshot. Never reinterpret
// a neutral/older palette based on the settlement's current allegiance.
export const PILLAGER_THEME="pillager_v1";
export const PILLAGER_STANDARD="living_villages:pillager_standard";
export const pillagerStyle=palette=>palette?.theme===PILLAGER_THEME;
export function paletteForFaction(palette,faction) {
  if(!palette || faction!=="pillager" || pillagerStyle(palette))return palette;
  const result={...palette,theme:PILLAGER_THEME,accent:"gray",trim:"black",roof:palette.stone};
  // Role costs must still describe materials present in the final palette.
  if(result.costs)result.costs=Object.fromEntries(Object.entries(result.costs).filter(([id])=>[result.wall,result.roof,result.base,result.stone,result.frame].includes(id)));
  return result;
}
const key=(x,y,z)=>`${x},${y},${z}`;
const empty=t=>t==="minecraft:air";
// Applied to a copied canonical plan before biome substitutions. Dense cell
// ordering, footprint, furniture, home/work addresses and supply keys stay fixed.
export function pillagerDetails(plan) {
  const blocks=plan.blocks.map(b=>({...b})),indices=new Map(blocks.map((b,i)=>[key(b.x,b.y,b.z),i]));
  const get=(x,y,z)=>blocks[indices.get(key(x,y,z))];
  const set=(x,y,z,type,states={})=>{const i=indices.get(key(x,y,z));if(i!==undefined)blocks[i]={x,y,z,type,states};};
  const protectedCells=new Set();
  const protect=p=>{for(let y=p.y-1;y<=p.y+2;y++)protectedCells.add(key(p.x,y,p.z));};
  for(const p of [...(plan.viewpoints ?? []),...(plan.workplaces ?? []),...(plan.arrivals ?? []),...(plan.containers ?? []),...(plan.rooms ?? []).map(r=>r.point)])protect(p);
  for(const p of plan.beds ?? []){protect(p);protect({...p,z:p.z+1});}
  for(const s of plan.stairs ?? [])for(const p of s.steps)protect(p);
  for(const l of plan.ladders ?? [])for(let y=l.fromY;y<=l.toY;y++)protect({x:l.x,y,z:l.z});
  const entry=plan.entry ?? {x:Math.floor(plan.width/2),y:1,z:0};
  for(let x=entry.x-1;x<=entry.x+1;x++)for(let z=0;z<=Math.min(plan.depth-1,entry.z+4);z++)protect({x,y:entry.y,z});
  let barred=0,webs=0;
  // Only vertical windows become bars; keep glass floors and skylights intact.
  for(const b of plan.blocks) {
    if(b.type==="minecraft:poppy")set(b.x,b.y,b.z,"minecraft:air");
    if(!["minecraft:glass","minecraft:glass_pane"].includes(b.type) || protectedCells.has(key(b.x,b.y,b.z)))continue;
    const up=plan.blocks[indices.get(key(b.x,b.y+1,b.z))]?.type,down=plan.blocks[indices.get(key(b.x,b.y-1,b.z))]?.type;
    const vertical=up==="minecraft:glass" || down==="minecraft:glass" || up && down && !empty(up) && !empty(down);
    if(vertical){set(b.x,b.y,b.z,"minecraft:iron_bars");barred++;}
  }
  for(const r of plan.rooms ?? []) {
    for(const [x,z] of [[r.x0+1,r.z0+1],[r.x1-1,r.z0+1]]) {
      const y=r.y+2;if(protectedCells.has(key(x,y,z)) || !empty(get(x,y,z)?.type))continue;
      set(x,y,z,"minecraft:web");webs++;break;
    }
  }
  // A collision-free one-block standard fits even an open well or market.
  // Prefer visible front-edge positions, with intact support and a clear head.
  const candidates=[];
  for(let x=0;x<plan.width;x++)for(let z=0;z<plan.depth;z++) {
    const y=entry.y,at=get(x,y,z),below=get(x,y-1,z),head=get(x,y+1,z);
    if(!at || !empty(at.type) || !head || !empty(head.type) || !below || ["minecraft:air","minecraft:water","minecraft:ladder","minecraft:bed"].includes(below.type) || protectedCells.has(key(x,y,z)))continue;
    candidates.push({x,y,z,score:z*plan.width+Math.min(x,plan.width-1-x)});
  }
  candidates.sort((a,b)=>a.score-b.score || a.x-b.x);
  const standards=[];
  for(const p of candidates) {
    if(standards.length && Math.abs(p.x-standards[0].x)<3)continue;
    set(p.x,p.y,p.z,PILLAGER_STANDARD);standards.push({x:p.x,y:p.y,z:p.z});if(standards.length===2)break;
  }
  if(!standards.length)throw new Error("No safe pillager standard position for "+plan.id+":"+plan.variant);
  return {...plan,blocks,theme:PILLAGER_THEME,standards,barredWindows:barred,cobwebs:webs};
}
