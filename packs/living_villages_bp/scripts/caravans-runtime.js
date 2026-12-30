import {GRAVE_STORAGE} from "./gravestones-runtime.js";
import {CARAVAN,CREW,PACK,GUIDE,ROSTER,memberFamily,aggressorTag,seedFor,chestCount,cargoPool,cargoSlot,physicalCargoTotals,routePath,validateCaravan} from "./caravans.js";
import {MAX_BUILDINGS,distance2} from "./domain.js";
const PREFIX="living_villages:convoy_",ROUTES="living_villages:commerce_",META="living_villages:convoy_part";
const active=v=>v?.initialized && !v.defeated && v.autonomy?.enabled!==false;
const distance=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y,a.z-b.z);
const atKey=p=>`${p.x},${p.y},${p.z}`,center=p=>({x:p.x+.5,y:p.y,z:p.z+.5});
const inventory=e=>e.getComponent("minecraft:inventory")?.container;
const read=(o,k)=>{const raw=o.getDynamicProperty(k);return typeof raw==="string" ? JSON.parse(raw) : undefined;};
const hazard=id=>/lava|fire|magma|cactus|campfire|portal|powder_snow/.test(id);
export function createCaravans({world,system,ItemStack,BlockPermutation,SignSide,getVillages,roads,save,sourcePalette,observeWork=()=>{}}) {
 const records=new Map(),routes=new Map(),paths=new Map();let disabled=false,initialized=false,reads=0;
 const dim=()=>world.getDimension("overworld");
 const put=r=>{validateCaravan(r);const raw=JSON.stringify(r);if(raw.length>30000)throw new Error("Caravan record too large");world.setDynamicProperty(PREFIX+r.id,raw);records.set(r.id,r);try{if(r.phase==='delivered'&&r.bags.every(b=>b.removed)){const ledger=routes.get(r.legs[0]);if(ledger){const next={...ledger,clerkLast:{id:r.id,sequence:r.sequence,origin:r.origin,target:r.target,legs:r.legs,bags:r.bags.map(b=>({removed:b.removed})),phase:r.phase}};if(JSON.stringify(next).length<30000)putRoute(next);}}observeWork(r);}catch{}return r;};
 const putRoute=r=>{world.setDynamicProperty(ROUTES+r.id,JSON.stringify(r));routes.set(r.id,r);return r;};
 const warn=e=>console.warn("[Living Villages] Caravans: "+e);
 const attempt=fn=>{try{return fn();}catch(e){warn(e);}};
 const block=p=>{if(++reads>4096)return undefined;try{return dim().getBlock(p);}catch{return undefined;}};
 function init(){if(initialized)return;try{
  for(const key of world.getDynamicPropertyIds().filter(k=>k.startsWith(PREFIX))){const r=validateCaravan(JSON.parse(world.getDynamicProperty(key)));if(key!==PREFIX+r.id || records.size>=CARAVAN.maxRecords)throw new Error("Invalid caravan key/count");records.set(r.id,r);try{observeWork(r);}catch{}}
  for(const key of world.getDynamicPropertyIds().filter(k=>k.startsWith(ROUTES))){const r=JSON.parse(world.getDynamicProperty(key));if(!r || r.version!==1 || typeof r.id!=="string" || key!==ROUTES+r.id || !Number.isSafeInteger(r.sequence) || r.sequence<0 || !Number.isSafeInteger(r.last) || r.last<0 || routes.size>=276)throw new Error("Invalid commerce record");routes.set(r.id,r);if(r.clerkLast)try{observeWork(r.clerkLast);}catch{}}
  const channels=[...records.values()].filter(r=>!r.cleaned).map(r=>r.channel);if(new Set(channels).size!==channels.length)throw new Error("Overlapping caravan channels");initialized=true;
  for(const r of records.values()){if(!routes.has(r.legs[0]) || routes.get(r.legs[0]).sequence<r.sequence)throw new Error("Missing caravan route allocation");r.chainMask=-1;}
 }catch(e){disabled=true;console.error("[Living Villages] Caravan data paused: "+e);}}
 function path(r){if(!paths.has(r.id)){const legs=r.legs.map(id=>roads.get(id));const p=routePath(legs.map(x=>x && {...x,ready:true,dirty:false,pending:null}),r.origin);if(!p)throw new Error("Caravan itinerary unavailable");paths.set(r.id,p);}return paths.get(r.id);}
 function linked(r){return r.legs.every(id=>{const road=roads.get(id);return road?.ready && !road.dirty && !road.pending;});}
 function walkable(p){const b=block(p),head=block({...p,y:p.y+1}),floor=block({...p,y:p.y-1});return b && head && floor && b.isAir && head.isAir && (floor.isSolid || floor.typeId==="minecraft:grass_path") && !hazard(floor.typeId);}
 function part(r,entry,key,type){
  let e=entry.entity && world.getEntity(entry.entity);if(e?.isValid && e.typeId===type){const m=read(e,META);if(!m){e.addTag("living_villages:convoy");e.setDynamicProperty(META,JSON.stringify({id:r.id,key}));return e;}if(m.id===r.id && m.key===key)return e;throw new Error("Foreign caravan entity reference");}
  e=dim().getEntities({type,tags:["living_villages:convoy"]}).find(e=>{const m=read(e,META);return m?.id===r.id && m.key===key;});
  if(e){entry.entity=e.id;put(r);}return e;
 }
 function spawnPart(r,entry,key,type,at){let e=part(r,entry,key,type);if(e || entry.entity)return e;
  e=dim().spawnEntity(type,center(at));entry.entity=e.id;put(r);e.addTag("living_villages:convoy");e.setDynamicProperty(META,JSON.stringify({id:r.id,key}));return e;
 }
 function retire(r,entry,key,type){if(entry.removed)return true;const e=part(r,entry,key,type);if(!e && !entry.retiring)return false;
  // Native retirement flags survive unloaded actors and a failed final world
  // acknowledgement. Loaded maintenance removes them before channels are reused.
  if(e)e.setDynamicProperty(META,JSON.stringify({id:r.id,key,retiring:true}));entry.retiring=true;put(r);if(e)e.remove();entry.removed=true;put(r);return true;
 }
 function retiredParts(){for(const type of [CREW,PACK,GUIDE,GRAVE_STORAGE])for(const e of dim().getEntities({type,tags:["living_villages:convoy"]})){
  const meta=read(e,META);if(!meta?.retiring)continue;const r=records.get(meta.id),entry=r && (meta.key==="guide" ? r.guide : meta.key.startsWith("bag") ? r.bags[Number(meta.key.slice(3))] : r.members[Number(meta.key.slice(6))]);
  if(r && entry){entry.retiring=true;put(r);}e.remove();if(r && entry){entry.removed=true;put(r);}
 }}
 function capacity(){return [...records.values()].filter(r=>!r.cleaned).length<CARAVAN.maxActive && records.size<CARAVAN.maxRecords;}
 function canDispatch(roadId,now){const ledger=routes.get(roadId);return !disabled && initialized && !roads.isDisabled() && capacity() && !ledger?.pending && (!ledger || now-ledger.last>=CARAVAN.interval) && ![...records.values()].some(r=>!r.cleaned && r.legs.includes(roadId));}
 function make(pending,ledger){
  if(records.has(pending.id))return records.get(pending.id);
  const villages=getVillages() ?? [],origin=villages.find(v=>v.id===pending.origin),target=villages.find(v=>v.id===pending.target),legs=pending.legs.map(id=>roads.get(id));
  if(!origin || !target)throw new Error("Caravan settlement missing");const points=routePath(legs,pending.origin);if(!points || !points.length)throw new Error("Caravan road not connected");
  const channel=Array.from({length:CARAVAN.maxActive},(_,i)=>i).find(i=>![...records.values()].some(r=>!r.cleaned && r.channel===i));if(channel===undefined)return;
  const seed=seedFor(pending.id),palette=structuredPalette(origin.palette ?? legs[0].palette),r={version:1,id:pending.id,sequence:ledger.sequence,channel,origin:origin.id,target:target.id,originName:origin.name,targetName:target.name,legs:pending.legs,seed,palette,raider:origin.faction==="pillager",pool:cargoPool(palette),phase:"forming",supply:pending.supply,started:pending.now,at:points[0],cursor:0,cleaned:false,name:`${origin.faction==="pillager" ? "Ash" : "Amber"} Road Company ${1+seed%99}`,members:ROSTER.map(role=>({role,dead:false})),guide:{},bags:Array.from({length:chestCount(seed)},()=>({filled:0,published:false})),attackers:[]};
  put(r);paths.set(r.id,points);return r;
 }
 function structuredPalette(p){if(!p)throw new Error("Missing caravan source palette");return JSON.parse(JSON.stringify(p));}
 function request(spec){
  if(disabled || !initialized)return false;if(records.has(spec.id))return true;
  let ledger=routes.get(spec.legs[0]);
  if(ledger?.pending){if(ledger.pending.id!==spec.id)return false;const r=make(ledger.pending,ledger);if(r)putRoute({...ledger,pending:null});return !!r;}
  if(!canDispatch(spec.legs[0],spec.now) || spec.legs.some(id=>![...records.values()].every(r=>r.cleaned || !r.legs.includes(id))))return false;
  const departure=routePath(spec.legs.map(id=>roads.get(id)),spec.origin);
  if(!departure || !walkable(departure[0]) || !walkable(departure[Math.min(16,departure.length-1)]))return false;
  ledger=putRoute({version:1,id:spec.legs[0],sequence:(ledger?.sequence ?? 0)+1,last:spec.now,direction:spec.origin,pending:{...spec}});
  const r=make(spec,ledger);if(r)putRoute({...ledger,pending:null});return !!r;
 }
 function plan(now){if(!initialized || disabled || roads.isDisabled())return [];const villages=(getVillages() ?? []).filter(v=>active(v) && v.completed.length>=CARAVAN.tradeBuildings),needed=new Set();
  for(const v of villages)for(const faction of ["friendly","pillager"]){const other=villages.filter(t=>t.id!==v.id && (t.faction==="pillager" ? "pillager" : "friendly")===faction).sort((a,b)=>distance2(v.center,a.center)-distance2(v.center,b.center) || a.id.localeCompare(b.id))[0];if(other && distance2(v.center,other.center)<=8192**2){const road=roads.ensure(v,other,now);if(road)needed.add(road.id);}}
  for(const r of records.values())if(!r.cleaned)for(const id of r.legs)needed.add(id);
  return [...needed];
 }
 function form(r){
  if(!linked(r))return;const points=path(r);if(!walkable(points[0]))return;
  const start=Math.min(points.length-1,16);
  for(let i=0;i<r.members.length;i++){const m=r.members[i],p=points[Math.max(0,start-Math.floor(i*1.5))];if(!walkable(p))return;const e=spawnPart(r,m,"member"+i,m.role==="pack" ? PACK : CREW,p);if(!e)return;
   e.nameTag=`${r.name} · ${m.role==="pack" ? "Pack Llama" : m.role[0].toUpperCase()+m.role.slice(1)}`;e.triggerEvent(`living_villages:route_${r.channel}_${i}`);e.setProperty("living_villages:raider",r.raider);
   if(m.role==="pack")e.setProperty("living_villages:chests",r.bags.filter((_,n)=>n%2===i-8).length);
  }
  const guide=spawnPart(r,r.guide,"guide",GUIDE,points[start]);if(!guide)return;guide.triggerEvent(`living_villages:guide_${r.channel}`);
  if(!loadCargo(r))return;
  r.phase="travelling";r.cursor=start;r.at=points[start];put(r);
 }
 function loadCargo(r){
  for(let i=0;i<r.bags.length;i++){
   const bag=r.bags[i];if(bag.removed || bag.published || bag.retiring)continue;
   const e=spawnPart(r,bag,"bag"+i,GRAVE_STORAGE,r.at);if(!e)return false;const inv=inventory(e);if(!inv || inv.size<27)throw new Error("Cargo inventory unavailable");
   for(let slot=bag.filled;slot<27;slot++){if(!inv.getItem(slot)){const spec=cargoSlot(r,i,slot);inv.setItem(slot,new ItemStack(spec.type,spec.amount));}bag.filled=slot+1;put(r);}
  }
  return true;
 }
 function deliver(r){
  const target=(getVillages() ?? []).find(v=>v.id===r.target);if(!target)return;
  if(r.phase!=="delivering"){if(target.defeated){wreck(r);return;}if(!active(target))return;r.phase="delivering";put(r);}
  const receiptKey=r.legs[0],previous=target.caravanReceived?.[receiptKey] ?? 0;
  if(previous<r.sequence){
   // Only loaded original native bags can be consumed. Recipe expectations never refund a missing
   // or changed stack. Delivery already owns this shipment, so cleanup cannot publish a wreck.
   const stacks=[];
   for(let i=0;i<r.bags.length;i++){const e=part(r,r.bags[i],"bag"+i,GRAVE_STORAGE),inv=e && inventory(e);if(!inv)return;for(let slot=0;slot<27;slot++)stacks.push(inv.getItem(slot));}
   const totals=physicalCargoTotals(r.palette,stacks);if(Object.entries(totals).some(([id,n])=>!Number.isSafeInteger((target.donations[id] ?? 0)+n)))throw new Error("Settlement resource store is full");for(const [id,n] of Object.entries(totals))target.donations[id]=(target.donations[id] ?? 0)+n;target.caravanReceived={...target.caravanReceived,[receiptKey]:r.sequence};}
  // Receipt + resources share the destination's saved village record. If save
  // throws, retain this in-memory receipt and retry persistence before cleanup.
  save();
  for(let i=0;i<r.bags.length;i++)if(!retire(r,r.bags[i],"bag"+i,GRAVE_STORAGE))return;
  r.phase="delivered";put(r);cleanup(r);
 }
 function clearAttackers(r,now,all=false){let changed=false;for(const a of r.attackers){if(!a.cleared && (all || a.until<=now)){const e=world.getEntity(a.id);if(e?.isValid)e.removeTag(aggressorTag(r.channel));a.cleared=true;changed=true;}}if(changed){r.attackers=r.attackers.filter(a=>!a.cleared);put(r);}}
 function cleanup(r){
  clearAttackers(r,world.getAbsoluteTime(),true);
  for(let i=0;i<r.members.length;i++){const m=r.members[i];if(m.dead || !m.entity)continue;if(!retire(r,m,"member"+i,m.role==="pack" ? PACK : CREW))return;}
  if(r.guide.entity && !retire(r,r.guide,"guide",GUIDE))return;
  r.cleaned=true;put(r);paths.delete(r.id);if(!r.supply)ack(r.id);
 }
 function ack(id){const r=records.get(id);if(!r?.cleaned)return false;world.setDynamicProperty(PREFIX+id,undefined);records.delete(id);paths.delete(id);return true;}
 function wreck(r){if(["delivering","delivered","lost","wreck"].includes(r.phase))return;r.phase="wreck";r.wreckTick=world.getAbsoluteTime();put(r);
  for(let i=0;i<r.members.length;i++){const m=r.members[i];if(!m.dead)part(r,m,"member"+i,m.role==="pack" ? PACK : CREW)?.triggerEvent("living_villages:disband");}
 }
 function freeSite(p,r){if(roads.protectedAt(p) || roads.isReserved?.(p) || [...records.values()].some(c=>c.bags.some(b=>b.spot && atKey(b.spot)===atKey(p))))return false;const b=block(p),head=block({...p,y:p.y+1}),floor=block({...p,y:p.y-1});if(!b?.isAir || !head?.isAir || !floor?.isSolid || hazard(floor.typeId))return false;
  // Keep single chests separate; never merge with or overwrite player storage.
  for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]])if(block({x:p.x+x,y:p.y,z:p.z+z})?.getComponent("minecraft:inventory"))return false;
  return !r.bags.some(b=>b.spot && Math.abs(b.spot.x-p.x)+Math.abs(b.spot.z-p.z)<=1);
 }
 function wreckSites(r){const points=path(r),indices=Array.from({length:Math.min(129,points.length*2)},(_,n)=>r.cursor+(n%2 ? (n+1)/2 : -n/2)).filter(i=>i>=0 && i<points.length);
  for(const bag of r.bags){if(bag.spot)continue;let found;
   const start=bag.search ?? 0;
   for(let n=0;n<Math.min(8,indices.length);n++){const index=indices[(start+n)%indices.length],p=points[index],next=points[index+1] ?? points[index-1] ?? {...p,x:p.x+1},dx=next.x-p.x,dz=next.z-p.z;for(const side of [1,-1]){for(const offset of [3,5]){for(const dy of [0,1,-1]){const at={x:p.x+(dz || (!dx ? 1 : 0))*offset*side,y:p.y+dy,z:p.z-(dx || (!dz ? 1 : 0))*offset*side};if(freeSite(at,r)){found=at;break;}}if(found)break;}if(found)break;}if(found)break;if(reads>3500)break;}
   if(!found){bag.search=(start+8)%indices.length;put(r);return false;}bag.spot=found;put(r);
  }return true;
 }
 function publishWreck(r,now){if(!loadCargo(r) || !wreckSites(r))return;
  for(let i=0;i<r.bags.length;i++){const bag=r.bags[i];if(bag.published){if(!retire(r,bag,"bag"+i,GRAVE_STORAGE))return;continue;}const e=part(r,bag,"bag"+i,GRAVE_STORAGE);if(!e)return;const source=inventory(e),b=block(bag.spot);if(!b)return;
   if(!bag.placed){if(b.typeId==="minecraft:chest" && bag.placing){const existing=b.getComponent("minecraft:inventory")?.container;if(!existing || Array.from({length:existing.size},(_,n)=>existing.getItem(n)).some(Boolean))return;}else {if(!b.isAir)return;bag.placing=true;put(r);b.setPermutation(BlockPermutation.resolve("minecraft:chest"));}bag.placed=true;put(r);}
   if(b.typeId!=="minecraft:chest")return;const target=b.getComponent("minecraft:inventory")?.container;if(!target || !source)return;
   for(let slot=0;slot<27;slot++)if(source.getItem(slot)){if(target.getItem(slot))return;source.moveItem(slot,slot,target);}
   bag.published=true;put(r);if(!retire(r,bag,"bag"+i,GRAVE_STORAGE))return;
  }
  if(!r.marker){const p=r.bags[0].spot;
   // A sign, lit local fence post and no fire distinguish a wreck from player storage.
   for(const [dx,dz] of [[2,0],[-2,0],[0,2],[0,-2]]){const at={x:p.x+dx,y:p.y,z:p.z+dz};if(!freeSite(at,r))continue;const above={...at,y:at.y+1},a=block(at),b=block(above);if(!a || !b?.isAir)continue;
    const palette=sourcePalette(at).palette;const wood=palette.wood,sign={...at,x:at.x+(dz ? 1 : 0),z:at.z+(dx ? 1 : 0)};
    if(!freeSite(sign,r))continue;r.marker={post:at,sign,wood};put(r);break;}
   if(!r.marker)return;
  }
  const {post,sign,wood}=r.marker,postBlock=block(post),light=block({...post,y:post.y+1}),signBlock=block(sign);if(!postBlock || !light || !signBlock)return;
  const fence=`minecraft:${wood}_fence`,signType=wood==="oak" ? "minecraft:standing_sign" : `minecraft:${wood}_standing_sign`;
  if(!postBlock.isAir && postBlock.typeId!==fence || !light.isAir && light.typeId!=="minecraft:lantern" || !signBlock.isAir && signBlock.typeId!==signType){r.marker=null;put(r);return;}
  if(postBlock.isAir)postBlock.setPermutation(BlockPermutation.resolve(fence));if(postBlock.typeId!==fence)return;
  if(light.isAir)light.setPermutation(BlockPermutation.resolve("minecraft:lantern",{hanging:false}));
  if(signBlock.isAir)signBlock.setPermutation(BlockPermutation.resolve(signType,{ground_sign_direction:0}));
  const component=signBlock.getComponent("minecraft:sign");if(component){component.setText(`Fallen caravan\n${r.name}\nCargo salvage\nOpen the chests`,SignSide.Front);component.setWaxed(true);}
  r.phase="lost";put(r);if(now-r.wreckTick>=CARAVAN.disperseTicks)cleanup(r);
 }
 function travel(r){
  if(!linked(r))return;const points=path(r),actors=[];
  for(let i=0;i<r.members.length;i++){const m=r.members[i];if(m.dead)continue;const e=part(r,m,"member"+i,m.role==="pack" ? PACK : CREW);if(!e)return;actors.push(e);}
  const guide=part(r,r.guide,"guide",GUIDE);if(!guide)return;
  const mask=r.members.reduce((n,m,i)=>n+(m.dead ? 2**i : 0),0);
  if(r.chainMask!==mask){let previous=-1;for(let i=0;i<r.members.length;i++){const m=r.members[i];if(m.dead)continue;const e=part(r,m,"member"+i,m.role==="pack" ? PACK : CREW);if(!e)return;e.triggerEvent(`living_villages:follow_${r.channel}_${previous+1}`);previous=i;}r.chainMask=mask;put(r);}
  for(let i=0;i<r.bags.length;i++){const bag=r.bags[i],e=part(r,bag,"bag"+i,GRAVE_STORAGE),animal=part(r,r.members[8+i%2],"member"+(8+i%2),PACK);if(!e || !animal)return;e.teleport(animal.location,{dimension:dim()});}
  const head=actors[0];if(!head || actors.some(e=>distance(e.location,head.location)>CARAVAN.tailDistance))return;
  roads.observe?.(head.id,head.location);
  if(distance(head.location,center(points[r.cursor]))<=1.5){const next=Math.min(points.length-1,r.cursor+CARAVAN.stepAhead);for(let i=r.cursor;i<=next;i++)if(!walkable(points[i]))return;r.cursor=next;r.at=points[next];put(r);}
  if(!walkable(points[r.cursor]))return;guide.teleport(center(points[r.cursor]),{dimension:dim()});
  if(r.cursor===points.length-1 && actors.every(e=>distance(e.location,center(points.at(-1)))<=16))deliver(r);
 }
 function tick(){if(!initialized || disabled || roads.isDisabled())return;reads=0;const now=world.getAbsoluteTime();
  attempt(retiredParts);
  for(let channel=0;channel<CARAVAN.maxActive;channel++)for(const e of dim().getEntities({tags:[aggressorTag(channel)]})){
   if(![...records.values()].some(r=>!r.cleaned && r.channel===channel && r.attackers.some(a=>a.id===e.id && a.until>now)))e.removeTag(aggressorTag(channel));
  }
  for(const ledger of routes.values())if(ledger.pending)attempt(()=>{const r=make(ledger.pending,ledger);if(r)putRoute({...ledger,pending:null});});
  for(const r of [...records.values()])attempt(()=>{if(routes.get(r.legs[0])?.pending?.id===r.id)return;clearAttackers(r,now);if(["forming","travelling"].includes(r.phase) && (r.members.some(m=>m.role==="pack" && m.dead) || r.members.filter(m=>m.role==="guard").every(m=>m.dead) || r.members.filter(m=>m.dead).length>=4 || r.phase==="forming" && r.members.some(m=>m.dead)))wreck(r);if(r.phase==="forming")form(r);else if(r.phase==="travelling")travel(r);else if(r.phase==="delivering")deliver(r);else if(r.phase==="wreck")publishWreck(r,now);else if(r.phase==="delivered" || r.phase==="lost" && now-r.wreckTick>=CARAVAN.disperseTicks)cleanup(r);});
  // Alternate direction on each commercial route. Supply requests have their
  // own durable debit, while ordinary merchants export slow local production.
  for(const road of roads.all()){if(!canDispatch(road.id,now) || !road.ready || road.dirty || road.pending)continue;const villages=getVillages() ?? [],ledger=routes.get(road.id),origin=ledger?.direction===road.from ? road.to : road.from,target=origin===road.from ? road.to : road.from;
   if(![origin,target].every(id=>villages.some(v=>v.id===id && active(v) && v.completed.length>=CARAVAN.tradeBuildings)))continue;
   const id=`t_${road.id}_${(ledger?.sequence ?? 0)+1}`;attempt(()=>request({id,origin,target,legs:[road.id],supply:false,now}));if(!capacity())break;
  }
 }
 world.afterEvents.entityDie.subscribe(({deadEntity})=>attempt(()=>{
  if(disabled || !initialized)return;
  for(const r of records.values()){const index=r.members.findIndex(m=>m.entity===deadEntity.id);if(index<0)continue;const m=r.members[index];m.dead=true;put(r);
   if(r.phase==="forming" || m.role==="pack" || r.members.filter(m=>m.role==="guard").every(m=>m.dead) || r.members.filter(m=>m.dead && m.role!=="pack").length>=4)wreck(r);
  }
 }));
 world.afterEvents.entityHurt.subscribe(({hurtEntity,damageSource})=>attempt(()=>{
  if(disabled || !initialized)return;
  const r=[...records.values()].find(r=>r.members.some(m=>m.entity===hurtEntity.id));const attacker=damageSource.damagingEntity;if(!r || !["forming","travelling"].includes(r.phase) || !attacker?.isValid || r.members.some(m=>m.entity===attacker.id))return;
  let a=r.attackers.find(a=>a.id===attacker.id);if(!a){if(r.attackers.length>=32)return;r.attackers.push(a={id:attacker.id});}a.until=world.getAbsoluteTime()+1200;a.cleared=false;put(r);attacker.addTag(aggressorTag(r.channel));
 }));
 world.beforeEvents.playerBreakBlock.subscribe(event=>{
  if(event.block.dimension.id!=="minecraft:overworld")return;
  if([...records.values()].some(r=>r.bags.some(b=>b.spot && !b.published && atKey(b.spot)===atKey(event.block.location)))){event.cancel=true;system.run(()=>event.player.sendMessage("Caravan cargo is still being secured. Wait before breaking this chest."));}
 });
 world.beforeEvents.explosion.subscribe(event=>{
  if(event.dimension.id!=="minecraft:overworld")return;
  const sealed=new Set([...records.values()].flatMap(r=>r.bags.filter(b=>b.spot && !b.published).map(b=>atKey(b.spot))));
  if(sealed.size)event.setImpactedBlocks(event.getImpactedBlocks().filter(b=>!sealed.has(atKey(b.location))));
 });
 world.afterEvents.playerSpawn.subscribe(({player})=>attempt(()=>{
  for(let channel=0;channel<CARAVAN.maxActive;channel++)if(![...records.values()].some(r=>!r.cleaned && r.channel===channel && r.attackers.some(a=>a.id===player.id && a.until>world.getAbsoluteTime())))player.removeTag(aggressorTag(channel));
 }));
 const protectedAt=p=>[...records.values()].some(r=>!r.cleaned && (r.bags.some(b=>b.spot && atKey(b.spot)===atKey(p)) || r.marker && [r.marker.post,r.marker.sign,{...r.marker.post,y:r.marker.post.y+1}].some(at=>atKey(at)===atKey(p))));
 const collides=(origin,plan)=>[...records.values()].some(r=>r.bags.some(b=>b.spot && b.spot.x>=origin.x && b.spot.x<origin.x+plan.width && b.spot.z>=origin.z && b.spot.z<origin.z+plan.depth && b.spot.y>=origin.y && b.spot.y<origin.y+plan.height));
 return {init,plan,tick,start:()=>system.runInterval(tick,20),request,canDispatch,ack,canAck:id=>records.get(id)?.cleaned===true,status:id=>records.get(id)?.phase,describe:()=>`${[...records.values()].filter(r=>!r.cleaned).length}/${CARAVAN.maxActive} active caravans. Neutral merchant crews trade across factions; lost cargo becomes roadside chests.`,records:()=>[...records.values()],protectedAt,collides,isDisabled:()=>disabled};
}
