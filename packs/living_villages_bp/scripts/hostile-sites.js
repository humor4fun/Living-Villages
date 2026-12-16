import {hostile} from './factions.js';
export const SPAWN_SITE='living_villages:hostile_spawn_site',VICTORY='living_villages:victory_monument';
export const REPLACEMENT_INTERVAL=400;
const cell=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
const same=(a,b)=>a.x===b.x&&a.y===b.y&&a.z===b.z;
const hazard=id=>/lava|fire|cactus|magma|campfire|powder_snow|portal/.test(id);
/** Membership is saved identity, never the result of a loaded entity query. */
export function livingMembers(v){return new Set([v.builderId,...(v.founders??[]),...v.residents.map(r=>r.id),...(v.hostileSites?.pending?[v.hostileSites.pending.id??v.hostileSites.pending.token]:[])].filter(Boolean));}
export function validateHostileSites(v){
 const s=v.hostileSites;if(!s)return;
 if(!hostile(v)||s.version!==1||!Number.isInteger(s.slot)||s.slot<0||s.slot>127||!Array.isArray(s.sites)||s.sites.length>128)throw Error('Invalid hostile site journal');
 const ids=new Set();for(const r of s.sites){if(typeof r.id!=='string'||ids.has(r.id)||!['planned','intact','destroyed'].includes(r.phase)||!r.at||!['x','y','z'].every(k=>Number.isInteger(r.at[k])))throw Error('Invalid hostile site');ids.add(r.id);}
 if(s.reward&&!['pending','placing','placed'].includes(s.reward.phase))throw Error('Invalid hostile reward');
}
/** All callbacks are synchronous: native mutation and receipt publication share one script turn. */
export function createHostileSites({world,BlockPermutation,save,getVillages,reserved=()=>false}){
 const dimension=()=>world.getDimension('overworld');
 const block=p=>{try{return dimension().getBlock(p);}catch{return undefined;}};
 const matches=(b,type,slot)=>b?.typeId===type&&b.permutation.getState('living_villages:identity')===slot;
 const clear=p=>{const b=block(p),above=block({...p,y:p.y+1}),below=block({...p,y:p.y-1});return b?.isAir&&above?.isAir&&below?.isSolid&&!below.isWaterlogged&&!hazard(below.typeId)&&!reserved(p);};
 const put=(p,type,slot)=>{const b=block(p);if(!b)return false;b.setPermutation(BlockPermutation.resolve(type,{'living_villages:identity':slot}));return matches(block(p),type,slot);};
 function init(v){
  if(!hostile(v)||v.defeated)return;
  if(!v.hostileSites){v.hostileSites={version:1,slot:getVillages().indexOf(v),sites:[],nextSpawn:0,dead:[],vacancies:[]};save();}
  const s=v.hostileSites;
  // One founding site. New buildings never resurrect a destroyed site or create
  // an endless moving goalpost during an assault.
  if(s.sites.length)return s;
  const c=cell(v.center);
  for(let radius=3;radius<=10;radius++)for(const [x,z] of [[radius,0],[-radius,0],[0,radius],[0,-radius]]){
   const at={...c,x:c.x+x,z:c.z+z};if(!clear(at))continue;
   s.sites.push({id:v.id+':camp',at,phase:'planned'});save();return s;
  }
  return s;
 }
 function credit(v,player){if(player?.typeId==='minecraft:player'){v.hostileSites.credit={id:player.id,name:player.name};save();}}
 function transition(v){
  const s=v.hostileSites;if(!s||v.defeated||s.sites.some(r=>r.phase!=='destroyed')||livingMembers(v).size)return false;
  v.defeated=true;s.reward={id:v.id,phase:'pending',owner:s.credit?.id??null,name:s.credit?.name??null,message:false};save();return true;
 }
 function inspect(v){
  const s=init(v);if(!s)return;
  for(const r of s.sites){
   if(r.phase==='destroyed')continue;
   const b=block(r.at);if(!b)continue;
   if(r.phase==='planned'){
    save(); // retry the reservation before any native mutation
    if(matches(b,SPAWN_SITE,s.slot)){r.phase='intact';save();}
    else if(clear(r.at)&&put(r.at,SPAWN_SITE,s.slot)){r.phase='intact';save();}
    // A foreign obstruction does not become a hidden immortal spawn site.
    else if(!b.isAir){r.phase='destroyed';save();}
   }else if(!matches(b,SPAWN_SITE,s.slot)){r.phase='destroyed';save();}
  }
  // A saved death tombstone also suppresses an older independently restored
  // native actor. remove() emits no second death loot.
  for(const id of (s.dead??[])){let actor;try{actor=world.getEntity(id);}catch{}if(actor?.isValid)actor.remove();}
  recover(v);transition(v);
 }
 function point(v){
  inspect(v);const s=v.hostileSites;
  if(v.defeated||!s||world.getAbsoluteTime()<s.nextSpawn)return;
  for(const r of s.sites.filter(r=>r.phase==='intact'))if(matches(block(r.at),SPAWN_SITE,s.slot)){
   for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]]){const p={...r.at,x:r.at.x+x,z:r.at.z+z};if(clear(p))return {x:p.x+.5,y:p.y,z:p.z+.5};}
  }
 }
 function recover(v){
  const s=v.hostileSites,p=s?.pending;if(!p)return;
  let actor;try{actor=p.id?world.getEntity(p.id):undefined;}catch{}
  if(!actor?.isValid){
   const b=block(cell(p.at));if(!b)return;
   actor=dimension().getEntities({tags:[p.token]}).find(e=>e.isValid);
   if(!actor&&p.id)return; // Saved entity may be unloaded; never interpret absence as death.
   if(!actor){if(!clear(cell(p.at)))return;save();actor=dimension().spawnEntity(p.type,p.at);actor.addTag(p.token);}
   p.id=actor.id;save();
  }
  actor.addTag(`lv_home:${v.id}`);
  if(p.builder){actor.addTag(`lv_builder:${v.id}`);actor.nameTag=`${v.name} Pillager Foreman`;v.builderId=actor.id;}
  else {
   const record={...p.record,id:actor.id,kind:'custom'};
   actor.triggerEvent('living_villages:job_'+record.role);actor.setDynamicProperty('living_villages:role',record.role);
   actor.setDynamicProperty('living_villages:home',JSON.stringify(record.home??null));actor.setDynamicProperty('living_villages:work',JSON.stringify(record.work??null));
   if(!v.residents.some(r=>r.id===actor.id))v.residents.push(record);
   v.lastResidentArrival=world.getAbsoluteTime();
   s.vacancies=(s.vacancies??[]).filter(r=>r.id!==p.vacancy);
  }
  save();delete s.pending;try{save();}catch(error){s.pending=p;throw error;}return actor;
 }
 function admit(v,{builder=false,record=null,type}){
  inspect(v);const s=v.hostileSites;if(s?.pending)return recover(v);
  const at=point(v);if(!at)return;
  const vacancy=record&&(s.vacancies??[]).find(r=>JSON.stringify(r.home)===JSON.stringify(record.home));
  s.pending={token:`lv_spawn:${v.id}:${world.getAbsoluteTime()}`,at,type,builder,record:vacancy?{...vacancy,id:undefined}:record,vacancy:vacancy?.id??null,id:null};
  s.nextSpawn=world.getAbsoluteTime()+REPLACEMENT_INTERVAL;save();return recover(v);
 }
 function broken(at,player){for(const v of getVillages()){
  const reward=v.hostileSites?.reward;if(reward?.phase==='placing'&&same(reward.at,at)){reward.phase='placed';save();}
const s=v.hostileSites;if(!s||v.defeated)continue;const r=s.sites.find(r=>r.phase!=='destroyed'&&same(r.at,at));if(r){r.phase='destroyed';credit(v,player);save();transition(v);}}}
 function death(v,id,player){
  if(!hostile(v)||v.defeated)return false;init(v);
  if(!livingMembers(v).has(id))return false;
  if(v.builderId===id)v.builderId=null;
  const old=v.residents.find(r=>r.id===id);if(old)(v.hostileSites.vacancies??=[]).push({...old});
  (v.hostileSites.dead??=[]).push(id);
  v.founders=(v.founders??[]).filter(x=>x!==id);v.residents=v.residents.filter(r=>r.id!==id);
  if(v.hostileSites.pending?.id===id)delete v.hostileSites.pending;
  credit(v,player);save();inspect(v);return true;
 }
 function notice(v){
  const r=v.hostileSites?.reward;if(!r)return;
  const place=r.at?` Monument: ${r.at.x}, ${r.at.y}, ${r.at.z}.`:' Monument placement is waiting for clear loaded ground in front of the credited player.';
  return `Permanent victory! ${v.name} has no surviving people or spawn sites. Victory record: ${r.id}. Credited player: ${r.name??'unclaimed — choose Claim victory at this settlement'}.${place}`;
 }
 function claim(v,player){
  const r=v.hostileSites?.reward;
  if(!v.defeated||!r||player?.typeId!=='minecraft:player'||player.dimension.id!=='minecraft:overworld'||Math.hypot(player.location.x-v.center.x,player.location.y-v.center.y,player.location.z-v.center.z)>128)return false;
  if(r.owner)return r.owner===player.id;
  r.owner=player.id;r.name=player.name;save();return true;
 }
 function reward(v){
  const s=v.hostileSites,r=s?.reward;if(!r)return;
  const player=world.getAllPlayers().find(p=>p.id===r.owner);
  if(r.phase==='pending'&&player?.dimension.id==='minecraft:overworld'){
   const at=cell(player.location),d=player.getViewDirection(),length=Math.hypot(d.x,d.z);if(length<.01)return;
   for(let distance=3;distance<=8;distance++){
    const p={x:Math.floor(at.x+d.x/length*distance),y:at.y,z:Math.floor(at.z+d.z/length*distance)};if(!clear(p))continue;
    r.at=p;r.phase='placing';save();break;
   }
  }
  if(r.phase==='placing'){
   save();
   const b=block(r.at);if(!b)return;
   if(matches(b,VICTORY,s.slot)){r.phase='placed';save();}
   else if(clear(r.at)){
    if(!put(r.at,VICTORY,s.slot))return;r.phase='placed';save();
   }else {delete r.at;r.phase='pending';save();return;}
  }
  // This flag limits automatic attempts only. It is NOT a delivery receipt.
  // notice() remains readable after any interruption, independent of this flag.
  // Exactly-once chat needs the missing primitive documented in ISSUE_30_DURABILITY.md.
  if(r.phase==='placed'&&!r.message&&player){r.message=true;try{save();}catch(error){r.message=false;throw error;}player.sendMessage(`§6Permanent victory! ${v.name} has no surviving people or spawn sites. Your achievement monument stands at ${r.at.x}, ${r.at.y}, ${r.at.z}.`);}
 }
 return {init,inspect,point,admit,broken,death,transition,reward,credit,claim,notice};
}
