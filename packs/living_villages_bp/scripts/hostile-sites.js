import {createHostileMarkers,HOSTILE_MARKER} from './hostile-markers.js';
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
 const markers=createHostileMarkers({world});
 const available=p=>!!block(p)&&!!block({...p,y:p.y+1});
 const block=p=>{try{return dimension().getBlock(p);}catch{return undefined;}};
 const clear=p=>{const b=block(p),above=block({...p,y:p.y+1}),below=block({...p,y:p.y-1});return b?.isAir&&above?.isAir&&below?.isSolid&&!below.getComponent("minecraft:inventory")&&!below.isWaterlogged&&!hazard(below.typeId)&&!reserved(p)&&!dimension().getEntities({location:{x:p.x+.5,y:p.y,z:p.z+.5},maxDistance:.8}).some(e=>e.isValid&&e.typeId!=='minecraft:item'&&!(e.typeId===HOSTILE_MARKER&&e.getProperty('living_villages:retired')));};
 function newJournal(v){return v.hostileSites={version:1,slot:getVillages().indexOf(v),sites:[],nextSpawn:0,dead:[],vacancies:[]};}
 function init(v){
  if(!hostile(v)||v.defeated)return;
  if(!v.hostileSites){newJournal(v);save();}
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
   if(!available(r.at))continue;
   const pub=markers.publication(r),record={version:1,kind:'site',id:r.id,town:v.id,at:r.at,inscription:'Hostile Spawn Site\n'+String(v.name).slice(0,48)};
   if(pub.stage==='unissued'&&!markers.locate(record,pub)&&!clear(r.at)){
    // A positively unissued reservation can be cancelled before any actor is
    // attempted. A known/attempted publication never follows this branch.
    r.removalProof={kind:'cancelled-unissued',operation:pub.operation};r.phase='destroyed';save();continue;
   }
   const own=markers.publish(record,pub,save,pub.stage==='unissued'&&clear(r.at));
   if(own){r.entity=own.id;r.phase=markers.retired(own)?'destroyed':'intact';
    if(r.phase==='destroyed')r.removalProof={kind:'native-retired',entity:own.id,operation:pub.operation};
    delete r.status;save();
   }else{r.status=`Waiting for native site ${pub.id??pub.operation}; load its recorded position to resume ownership recovery.`;}
  }
  // A saved death tombstone also suppresses an older independently restored
  // native actor. remove() emits no second death loot.
  for(const id of (s.dead??[])){let actor;try{actor=world.getEntity(id);}catch{}if(actor?.isValid)actor.remove();}
  recover(v);transition(v);
 }
 function point(v){
  inspect(v);const s=v.hostileSites;
  if(v.defeated||!s||world.getAbsoluteTime()<s.nextSpawn)return;
  for(const r of s.sites.filter(r=>r.phase==='intact')){
   const own=markers.locate({kind:'site',id:r.id,town:v.id},markers.publication(r)),proof=markers.read(own);
   if(proof?.kind!=='site'||proof.id!==r.id||proof.town!==v.id||markers.retired(own))continue;
   for(const [x,z] of [[1,0],[-1,0],[0,1],[0,-1]]){const p={...r.at,x:r.at.x+x,z:r.at.z+z};if(clear(p))return {x:p.x+.5,y:p.y,z:p.z+.5};}
  }
 }
 function recover(v){
  const s=v.hostileSites,p=s?.pending;if(!p)return;
  // Old saved known IDs retain authority. An old ID-less attempted operation
  // cannot be declared unissued from an empty query.
  if(!p.creation)p.creation=p.id?'created':'uncertain';
  if(!p.id&&p.creation==='unissued'&&s.sites.every(r=>r.phase==='destroyed')){s.cancelledSpawn={operation:p.token,proof:'cancelled-before-native-create'};delete s.pending;save();transition(v);return;}
  let actor;try{actor=p.id?world.getEntity(p.id):undefined;}catch{}
  if(!actor?.isValid){
   if(p.id){p.status=`Waiting for native worker ${p.id}; load it to resume initialization.`;return;}
   actor=dimension().getEntities({type:p.type}).find(e=>{
    try{const proof=JSON.parse(e.getDynamicProperty('living_villages:spawn_identity')??'null');return proof?.version===1&&proof.operation===p.token&&proof.town===v.id;}catch{return false;}
   });
   if(actor){p.id=actor.id;p.creation='created';save();}
   else{
    if(p.creation!=='unissued'){p.status=`Publication ${p.token} is uncertain; retain its native intent until an owned identity returns.`;return;}
    if(!block(cell(p.at))||!clear(cell(p.at)))return;
    p.creation='creating';try{save();}catch(error){p.creation='unissued';throw error;}
    try{actor=dimension().spawnEntity(p.type,p.at);}catch(error){p.creation='uncertain';p.status='Native creation returned no worker identity; retain this operation for positive recovery';save();throw error;}
    p.id=actor.id;p.creation='created';save();
   }
  }
  if(actor.typeId!==p.type)throw Error('Reserved worker UUID has a foreign native type; preserved');
  // Also retry this checkpoint when an earlier captured-ID save failed. No
  // fallible initialization occurs before the actual returned UUID is retained.
  try {
  save();
  actor.setDynamicProperty('living_villages:spawn_identity',JSON.stringify({version:1,operation:p.token,town:v.id}));
  actor.addTag(p.token);actor.addTag(`lv_home:${v.id}`);
  if(p.builder){actor.addTag(`lv_builder:${v.id}`);actor.nameTag=`${v.name} Pillager Foreman`;v.builderId=actor.id;}
  else {
   const record={...p.record,id:actor.id,kind:'custom'};
   if(actor.getDynamicProperty('living_villages:role')!==record.role){actor.triggerEvent('living_villages:job_'+record.role);actor.setDynamicProperty('living_villages:role',record.role);}
   actor.setDynamicProperty('living_villages:home',JSON.stringify(record.home??null));actor.setDynamicProperty('living_villages:work',JSON.stringify(record.work??null));
   if(!v.residents.some(r=>r.id===actor.id))v.residents.push(record);
   v.lastResidentArrival=world.getAbsoluteTime();s.vacancies=(s.vacancies??[]).filter(r=>r.id!==p.vacancy);
  }
  delete p.status;save();delete s.pending;try{save();}catch(error){s.pending=p;throw error;}return actor;
  }catch(error){p.status=`Native worker ${p.id} needs initialization retry at ${Math.floor(p.at.x)}, ${p.at.y}, ${Math.floor(p.at.z)}: ${error.message}`;throw error;}
 }
 function admit(v,{builder=false,record=null,type}){
  inspect(v);const s=v.hostileSites;if(s?.pending)return recover(v);
  const at=point(v);if(!at)return;
  const vacancy=record&&((s.vacancies??[]).find(r=>JSON.stringify(r.home)===JSON.stringify(record.home))??(s.vacancies??[]).find(r=>r.home===null));
  s.pending={token:`lv_spawn:${v.id}:${world.getAbsoluteTime()}`,at,type,builder,record:vacancy?{...vacancy,id:undefined,...(vacancy.home===null?{home:record.home,work:null}:{})}:record,vacancy:vacancy?.id??null,id:null,creation:'unissued'};
  s.nextSpawn=world.getAbsoluteTime()+REPLACEMENT_INTERVAL;save();return recover(v);
 }
 function broken(at,player,actual){for(const v of getVillages()){
  const s=v.hostileSites;if(!s||v.defeated)continue;
  const r=s.sites.find(r=>r.phase!=='destroyed'&&same(r.at,at));if(!r)continue;
  const pub=markers.publication(r),e=actual??markers.locate({kind:'site',id:r.id,town:v.id},pub),proof=markers.read(e);
  if(!proof||proof.kind!=='site'||proof.id!==r.id||proof.town!==v.id||pub.id&&pub.id!==e.id)continue;
  markers.retire(e);pub.id=e.id;r.entity=e.id;r.removalProof={kind:'native-retired',entity:e.id,operation:pub.operation};
  r.phase='destroyed';credit(v,player);save();transition(v);
 }}
 function struck(e,player){const proof=markers.read(e);if(!proof)return false;
  const v=getVillages().find(v=>v.id===proof.town);if(!v)return false;
  const record=proof.kind==='site'?v.hostileSites?.sites.find(r=>r.id===proof.id):v.hostileSites?.reward;
  if(!record||record.id!==proof.id)return false;const pub=markers.publication(record);
  if(pub.id&&pub.id!==e.id)return false;
  if(proof.kind==='site'){markers.retire(e);credit(v,player);broken(proof.at,player,e);}
  else markers.retire(e);
  return true;
 }
 function death(v,id,player){
  if(!hostile(v)||v.defeated)return false;if(!v.hostileSites)newJournal(v);
  if(!livingMembers(v).has(id))return false;
  if(v.builderId===id)v.builderId=null;
  const old=v.residents.find(r=>r.id===id);if(old)(v.hostileSites.vacancies??=[]).push({...old});
  (v.hostileSites.dead??=[]).push(id);
  v.founders=(v.founders??[]).filter(x=>x!==id);v.residents=v.residents.filter(r=>r.id!==id);
  if(v.hostileSites.pending?.id===id)delete v.hostileSites.pending;
  credit(v,player);save();inspect(v);return true;
 }
 function recoveryStatus(v){return [v.hostileSites?.pending?.status,...(v.hostileSites?.sites??[]).filter(r=>r.status).map(r=>`${r.status} Position: ${r.at.x}, ${r.at.y}, ${r.at.z}.`)].filter(Boolean).join('\n');}
 function notice(v){
  const r=v.hostileSites?.reward;if(!r)return;
  const place=r.status?` ${r.status}${r.at?` Position: ${r.at.x}, ${r.at.y}, ${r.at.z}.`:''}`:r.at?` Monument: ${r.at.x}, ${r.at.y}, ${r.at.z}.`:' Monument placement is waiting for clear loaded ground in front of the credited player.';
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
  const pub=markers.publication(r);
  if(!pub.id&&r.entity)pub.id=r.entity;
  const record=()=>({version:1,kind:'reward',id:r.id,town:v.id,owner:r.owner,name:r.name,at:r.at,
   inscription:`Permanent victory!\n${String(v.name).slice(0,48)}\n${String(r.name).slice(0,32)}`});
  // A retained UUID is authority even when neither entity query can return it.
  // Only matching positive identity can advance completion, never loaded terrain
  // or elapsed samples. Returning actors resume their exact publication.
  if(pub.id||pub.stage!=='unissued'||markers.locate(record(),pub)){
   const e=markers.publish(record(),pub,save,false);
   if(!e){r.status=`Waiting for native achievement ${pub.id??pub.operation}; load its recorded position to resume publication.`;return;}
   const proof=markers.read(e);r.at=proof.at;r.entity=e.id;r.owner=proof.owner;r.name=proof.name;r.phase='placed';r.message=true;delete r.status;save();return;
  }
  const player=world.getAllPlayers().find(p=>p.id===r.owner);
  if(!player||player.dimension.id!=='minecraft:overworld')return;
  if(r.at&&!available(r.at))return;
  const origin=cell(player.location),d=player.getViewDirection(),length=Math.hypot(d.x,d.z);if(length<.01)return;
  let target=r.at&&clear(r.at)?r.at:undefined;
  if(!target)for(let distance=3;distance<=8;distance++){
   const p={x:Math.floor(origin.x+d.x/length*distance),y:origin.y,z:Math.floor(origin.z+d.z/length*distance)};
   if(clear(p)){target=p;break;}
  }
  if(!target)return;
  r.at=target;r.phase='placing';save();
  const e=markers.publish(record(),pub,save,clear(target));if(!e)return;
  r.entity=e.id;r.phase='placed';r.message=true;delete r.status;save();
 }
 return {init,inspect,point,admit,broken,struck,death,transition,reward,credit,claim,notice,recoveryStatus,markers};
}
