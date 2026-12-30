import {pumpSpeed,pumpTier} from "./pump-tiers.js";
// Engine-independent limits, frame geometry, routing and storage plans.
export const MACHINE={quarry:"living_villages:quarry",frame:"living_villages:quarry_frame",pipe:"living_villages:item_pipe",pump:"living_villages:item_pump"};
export const DIRECTIONS={north:{x:0,y:0,z:-1},south:{x:0,y:0,z:1},west:{x:-1,y:0,z:0},east:{x:1,y:0,z:0},up:{x:0,y:1,z:0},down:{x:0,y:-1,z:0}};
export const LIMITS={quarries:16,pumps:64,span:17,pipes:128,depth:64,coalBlocks:32,links:8};
export const FUELS={"minecraft:coal":32,"minecraft:charcoal":32,"minecraft:coal_block":320,"minecraft:blaze_rod":48,"minecraft:dried_kelp_block":80,"minecraft:stick":2,...Object.fromEntries(["oak","spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","pale_oak"].flatMap(w=>[["minecraft:"+w+"_log",6],["minecraft:"+w+"_planks",6]]))};
export const DRILL_BIT="living_villages:upgrade_drill_bit";
export const quarryTicks=bits=>40-5*Math.min(6,Math.max(0,Math.floor(bits)));
export const MAX_FUEL=Math.max(...Object.values(FUELS));
export const posKey=p=>`${p.x},${p.y},${p.z}`;
export const add=(a,b,scale=1)=>({x:a.x+b.x*scale,y:a.y+b.y*scale,z:a.z+b.z*scale});
export const samePos=(a,b)=>!!a && !!b && a.x===b.x && a.y===b.y && a.z===b.z;
export const validPos=p=>!!p && [p.x,p.y,p.z].every(Number.isInteger) && Math.abs(p.x)<=30000000 && Math.abs(p.z)<=30000000 && p.y>=-64 && p.y<320;
export const distance=(a,b)=>Math.max(Math.abs(a.x-b.x),Math.abs(a.y-b.y),Math.abs(a.z-b.z));
export function framePositions(f) {
  const points=[];for(let x=f.minX;x<=f.maxX;x++)for(let z=f.minZ;z<=f.maxZ;z++)if(x===f.minX || x===f.maxX || z===f.minZ || z===f.maxZ)points.push({x,y:f.y,z});return points;
}
export function detectFrame(read,at) {
  const cached=new Map(),get=p=>{const k=posKey(p);if(!cached.has(k))cached.set(k,read(p));return cached.get(k);};
  if(get(at)?.typeId!==MACHINE.quarry)throw new Error("Place the quarry at a frame corner");
  for(const sx of [1,-1])for(const sz of [1,-1]) {
    if(get(add(at,{x:sx,y:0,z:0}))?.typeId!==MACHINE.frame || get(add(at,{x:0,y:0,z:sz}))?.typeId!==MACHINE.frame)continue;
    for(let w=3;w<LIMITS.span;w++)for(let d=3;d<LIMITS.span;d++) {
      const f={minX:Math.min(at.x,at.x+w*sx),maxX:Math.max(at.x,at.x+w*sx),minZ:Math.min(at.z,at.z+d*sz),maxZ:Math.max(at.z,at.z+d*sz),y:at.y};
      if(framePositions(f).every(p=>samePos(p,at) || get(p)?.typeId===MACHINE.frame))return f;
    }
  }
  throw new Error("Complete a level rectangular frame, 4–17 blocks on each outer side, with the quarry at one corner");
}
export function validFrame(f,at) {
  return f && Number.isInteger(f.y) && [f.minX,f.maxX,f.minZ,f.maxZ].every(Number.isInteger) && f.maxX-f.minX>=3 && f.maxX-f.minX<LIMITS.span && f.maxZ-f.minZ>=3 && f.maxZ-f.minZ<LIMITS.span && f.y===at.y && [f.minX,f.maxX].includes(at.x) && [f.minZ,f.maxZ].includes(at.z);
}
export const volume=(f,depth)=>(f.maxX-f.minX-1)*(f.maxZ-f.minZ-1)*depth;
export function digPosition(f,index) {
  const w=f.maxX-f.minX-1,d=f.maxZ-f.minZ-1,layer=Math.floor(index/(w*d)),offset=index%(w*d),row=Math.floor(offset/w);
  return {x:f.minX+1+(row%2 ? w-1-offset%w : offset%w),y:f.y-1-layer,z:f.minZ+1+row};
}
export function overlapsDig(a,b) {
  return a.frame && b.frame && a.frame.minX<b.frame.maxX && a.frame.maxX>b.frame.minX && a.frame.minZ<b.frame.maxZ && a.frame.maxZ>b.frame.minZ && a.frame.y-a.depth<b.frame.y && b.frame.y-b.depth<a.frame.y;
}
// Two opposite ports per axis. Old blocks without a face state default to Y,
// matching both editions' placement defaults; repair changes only the block state.
export const PIPE_AXES={y:["down","up"],x:["west","east"],z:["north","south"]};
export const directionAxis=direction=>DIRECTIONS[direction]?.x ? "x" : DIRECTIONS[direction]?.y ? "y" : DIRECTIONS[direction]?.z ? "z" : undefined;
export function pipeAxis(block) {
  const face=block.permutation?.getAllStates()["minecraft:block_face"] ?? "down";
  const axis=Object.keys(PIPE_AXES).find(a=>PIPE_AXES[a].includes(face));
  if(!axis)throw Error("Invalid pipe orientation; replace or rotate this pipe");
  return axis;
}
export const BEND="living_villages:bend";
export const ELBOWS=Object.values(PIPE_AXES).flatMap((faces,i)=>
  faces.flatMap(face=>Object.values(PIPE_AXES).slice(i+1).flat().map(other=>[face,other])));
const opposite=d=>PIPE_AXES[directionAxis(d)].find(face=>face!==d);
export function pipePorts(block) {
  const bend=block.permutation?.getAllStates()[BEND]??0;
  if(!bend)return PIPE_AXES[pipeAxis(block)];
  if(!ELBOWS[bend-1])throw Error("Unknown elbow orientation");
  return ELBOWS[bend-1];
}
const stores=new Set(["minecraft:chest","minecraft:trapped_chest","minecraft:barrel"]);
function joins(block,toward) {
  if(block.typeId===MACHINE.pipe)return pipePorts(block).includes(toward);
  return stores.has(block.typeId)||pumpTier(block.typeId)>0&&block.permutation.getAllStates()["living_villages:direction"]===toward;
}
// Plan before writing. A missing cell leaves the neighboring tip untouched.
export function shapePipes(read,at,write,broken) {
  const remove=broken?pipePorts({permutation:broken}):null;
  const face=remove?null:read(at).permutation.getAllStates()["minecraft:block_face"]??"down";
  const clicked=face&&read(add(at,DIRECTIONS[face],-1))?.typeId===MACHINE.pipe;
  let axis=face&&directionAxis(face);
  const plans=[];
  for(const side of clicked?PIPE_AXES[axis]:Object.keys(DIRECTIONS)){
    if(remove&&!remove.includes(side))continue;
    const pos=add(at,DIRECTIONS[side]),block=read(pos),target=opposite(side);
    if(!block){
      if(!clicked&&!remove)return;
      continue;
    }
    if(block.typeId!==MACHINE.pipe){
      if(!remove&&joins(block,target))plans.push({side});
      continue;
    }
    const ports=pipePorts(block);
    if(remove&&!ports.includes(target))continue;
    const connected=[];
    let uncertain=false;
    for(const port of ports){
      if(port===target)continue;
      const neighbor=read(add(pos,DIRECTIONS[port]));
      if(!neighbor)uncertain=true;
      else if(joins(neighbor,opposite(port)))connected.push(port);
    }
    if(uncertain){
      if(!clicked&&!remove)return;
      continue;
    }
    if(connected.length===2||remove&&!block.permutation.getAllStates()[BEND])continue;
    if(!remove&&ports.includes(target)){
      plans.push({side}); // Already aligned. Preserve both the stored face and bend.
      continue;
    }
    if(!connected.length&&(remove||block.permutation.getAllStates()[BEND]))continue;
    const keep=connected[0];
    const bend=remove||!keep||directionAxis(keep)===directionAxis(target)?0:
      ELBOWS.findIndex(pair=>pair.includes(keep)&&pair.includes(target))+1;
    plans.push({side,block,bend,face:keep??target});
  }
  if(!remove&&!clicked){
    const axes=new Set(plans.map(plan=>directionAxis(plan.side)));
    if(axes.size!==1)return;
    axis=directionAxis(plans[0].side);
    if(axis!==directionAxis(face))write(read(at),PIPE_AXES[axis][0],0);
  }
  for(const plan of plans)if(plan.block&&(remove||directionAxis(plan.side)===axis))
    write(plan.block,plan.face,plan.bend);
}
export const stepFace=(from,to)=>Object.keys(DIRECTIONS).find(d=>samePos(add(from,DIRECTIONS[d]),to));
export function matchesPipe(block,path,i){
  const ports=pipePorts(block);
  return ports.includes(stepFace(path[i],path[i-1]))&&ports.includes(stepFace(path[i],path[i+1]));
}
export function pipeRoutes(read,pump,direction) {
  const vector=DIRECTIONS[direction];if(!vector)throw new Error("Choose a pump direction");
  const source=add(pump,vector,-1),pipes=[],seen=new Set([posKey(pump),posKey(source)]);
  let forward=direction;
  for(let p=add(pump,vector);;p=add(p,DIRECTIONS[forward])) {
    if(seen.has(posKey(p)))throw Error("Pipe loop or source return");
    seen.add(posKey(p));
    const b=read(p);if(!b)throw new Error("Pipe route unloaded; items remain in the source");
    if(b.typeId===MACHINE.pipe) {
      const ports=pipePorts(b),entry=opposite(forward);
      if(!ports.includes(entry))throw Error("Pipe ports misaligned; sneak-use an empty hand to rotate");
      forward=ports.find(d=>d!==entry);
      pipes.push(p);if(pipes.length>LIMITS.pipes)throw new Error("Pipe route exceeds 128 segments");
    } else if(stores.has(b.typeId))return {source,pipes,containers:[p]};
    else return {source,pipes,containers:[]};
  }
}
const NATURAL=new Set(["stone","cobblestone","deepslate","cobbled_deepslate","tuff","calcite","granite","diorite","andesite","dirt","grass_block","coarse_dirt","rooted_dirt","podzol","mycelium","mud","clay","sand","red_sand","gravel","sandstone","red_sandstone","terracotta","snow","snow_layer","snow_block","moss_block","dripstone_block"].map(t=>"minecraft:"+t));
const NEVER_MINE=new Set([...Object.values(MACHINE),...["bedrock","barrier","command_block","chain_command_block","repeating_command_block","structure_block","structure_void","jigsaw","end_portal","end_gateway","portal","water","flowing_water","lava","flowing_lava","mob_spawner","allow","deny","border_block"].map(t=>"minecraft:"+t)]);
export function mineable(block) {
  const tags=block.getTags?.() ?? [];
  if(NEVER_MINE.has(block.typeId) || tags.includes("living_villages:quarry_protected") || block.isWaterlogged || block.getComponent?.("minecraft:inventory"))return false;
  return NATURAL.has(block.typeId) || /^minecraft:[a-z_]+_ore$/.test(block.typeId) || tags.includes("living_villages:quarry_mineable");
}
export function plainItem(item,ItemStack) {
  if(!item)return null;
  const fresh=new ItemStack(item.typeId,1);
  if(!item.isStackableWith(fresh))throw new Error("Quarry loot needs a plain stackable item; special loot is left unmined");
  return {typeId:item.typeId,amount:item.amount};
}
export const sameItem=(a,b)=>!a && !b || !!a && !!b && a.typeId===b.typeId && a.amount===b.amount;
export function depositPlan(container,drops,ItemStack) {
  const before=Array.from({length:container.size},(_,i)=>container.getItem(i)),after=before.map(i=>i?.clone()),touched=new Set();
  for(const drop of drops) {
    plainItem(drop,ItemStack);let left=drop.amount;
    for(const empty of [false,true])for(let i=0;i<after.length && left;i++) {
      if(empty ? !!after[i] : !after[i] || !after[i].isStackableWith(drop))continue;
      const count=Math.min(left,drop.maxAmount-(after[i]?.amount ?? 0));if(count<=0)continue;
      const item=after[i]?.clone() ?? drop.clone();item.amount=(after[i]?.amount ?? 0)+count;after[i]=item;touched.add(i);left-=count;
    }
    if(left)return undefined;
  }
  return [...touched].map(slot=>({slot,before:plainItem(before[slot],ItemStack),after:plainItem(after[slot],ItemStack)}));
}
const PACKET_PHASES=new Set(["prepared","split","return","transit","moving","arrival","paused"]);
export function validatePacket(p,controller){
 if(p==null)return;
 if(p.returning!==undefined&&typeof p.returning!=="boolean")throw Error("Invalid packet return state");
 if(p.version!==1||typeof p.id!=="string"||!p.id||typeof p.carrier!=="string"||!p.carrier||!PACKET_PHASES.has(p.phase)||!Object.hasOwn(DIRECTIONS,p.direction)||!validPos(p.source)||!Array.isArray(p.path)||p.path.length<2||p.path.length>130||!samePos(p.path[0],controller)||!samePos(p.source,add(controller,DIRECTIONS[p.direction],-1))||!Number.isInteger(p.index)||p.index<0||p.index>=p.path.length||!Number.isInteger(p.count)||p.count<1||p.count>255)throw Error("Invalid native packet journal; preserve its carrier");
 if(p.path.some((cell,i)=>!validPos(cell)||i&&!stepFace(p.path[i-1],cell))||stepFace(controller,p.path[1])!==p.direction||new Set([p.source,...p.path].map(posKey)).size!==p.path.length+1)throw Error("Invalid pinned packet path");
 if(p.tier!==undefined)pumpSpeed(p.tier);
 if(p.units!==undefined&&(!Number.isInteger(p.units)||p.units<0||p.units>(p.path.length-1)*20||Math.floor(p.units/20)!==p.index))throw Error("Invalid native packet distance");
 if(p.nextUnits!==undefined&&(!Number.isInteger(p.nextUnits)||p.nextUnits<0||p.nextUnits>(p.path.length-1)*20||p.nextUnits!==Math.max(0,Math.min((p.path.length-1)*20,(p.units??p.index*20)+(p.returning?-1:1)*pumpSpeed(p.tier??1)))))throw Error("Invalid fractional movement intent");
 if(p.phase==="moving"&&p.nextUnits===undefined&&p.next!==p.index+(p.returning?-1:1))throw Error("Invalid packet movement intent");
 if(p.next!==undefined&&(!Number.isInteger(p.next)||p.next<0||p.next>=p.path.length))throw Error("Invalid packet movement position");
}
export function validateMachine(m) {
  if(!m || m.schema!==1 || !["quarry","pump"].includes(m.kind) || !validPos(m.at) || typeof m.running!=="boolean" || !Number.isSafeInteger(m.rev) || m.rev<0)throw new Error("Invalid machinery save");
  if(m.kind==="pump") {if(!Object.hasOwn(DIRECTIONS,m.direction))throw new Error("Invalid pump direction");validatePacket(m.packet,m.at);return m;}
  if(![8,16,32,64].includes(m.depth) || m.at.y-m.depth< -64 || !Number.isInteger(m.cursor) || m.cursor<0 || !Number.isInteger(m.fuelCredit) || m.fuelCredit<0 || m.fuelCredit>=MAX_FUEL || (m.frame!==null && !validFrame(m.frame,m.at)) || (m.frame && m.cursor>volume(m.frame,m.depth)) || (!m.frame && m.cursor!==0))throw new Error("Invalid quarry progress");
  if(m.pending!==null && (!m.pending || typeof m.pending!=="object" || Array.isArray(m.pending)))throw new Error("Invalid quarry journal");
  if(m.manualPaused!==undefined&&typeof m.manualPaused!=="boolean")throw Error("Invalid quarry pause");
  if(m.upgrade!==undefined && m.upgrade!==null && (!validPos(m.upgrade)||distance(m.upgrade,m.at)>LIMITS.links))throw Error("Invalid quarry upgrade link");
  for(const p of [m.fuel,m.output])if(p!==null && (!validPos(p) || distance(p,m.at)>LIMITS.links))throw new Error("Invalid quarry chest link");
  if(m.pending) {
    const t=m.pending;
    if(t.phase!==undefined&&!["prepared","removing","harvested"].includes(t.phase))throw Error("Invalid quarry debit phase");
    if(t.animate!==undefined&&typeof t.animate!=="boolean")throw Error("Invalid quarry animation state");
    if(!m.frame || !m.fuel || !m.output || m.cursor>=volume(m.frame,m.depth) || !samePos(t.at,digPosition(m.frame,m.cursor)) || t.nextCursor!==m.cursor+1 || !Number.isInteger(t.credit) || t.credit<0 || t.credit>=MAX_FUEL || !t.block || typeof t.block.typeId!=="string" || !/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(t.block.typeId) || !t.block.states || typeof t.block.states!=="object" || Array.isArray(t.block.states) || Object.keys(t.block.states).length>32 || Object.values(t.block.states).some(v=>!["string","number","boolean"].includes(typeof v) || typeof v==="number" && !Number.isFinite(v)) || !Array.isArray(t.output) || t.output.length>54 || !Array.isArray(t.fuel) || t.fuel.length>1)throw new Error("Invalid quarry operation journal");
    for(const changes of [t.output,t.fuel]) {
      if(new Set(changes.map(c=>c.slot)).size!==changes.length)throw new Error("Duplicate journal slots");
      for(const c of changes) {
        if(!Number.isInteger(c.slot) || c.slot<0 || c.slot>=54)throw new Error("Invalid journal slot");
        for(const item of [c.before,c.after])if(item!==null && (!item || typeof item.typeId!=="string" || !/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(item.typeId) || !Number.isInteger(item.amount) || item.amount<1 || item.amount>64))throw new Error("Invalid journal item");
      }
    }
    for(const c of t.output)if(!c.after || c.before && (c.before.typeId!==c.after.typeId || c.after.amount<=c.before.amount))throw new Error("Invalid quarry deposit");
    if(m.fuelCredit) {if(t.fuel.length || t.credit!==m.fuelCredit-1)throw new Error("Invalid fuel credit");}
    else {
      const c=t.fuel[0],units=FUELS[c?.before?.typeId];
      if(!units || t.credit!==units-1 || (c.before.amount===1 ? c.after!==null : !c.after || c.after.typeId!==c.before.typeId || c.after.amount!==c.before.amount-1))throw new Error("Invalid fuel consumption");
    }
  }
  return m;
}
