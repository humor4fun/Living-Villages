import {workplacesFor} from './jobs.js';
import {housingSlots} from './housing.js';
import {hostile} from './factions.js';
import {workerItem} from './worker-stores.js';

export const BATH=Object.freeze({health:4,duration:200,cooldown:6000,range:4});
const TIMER='living_villages:bath_until';
const point=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
const key=p=>`${p.x},${p.y},${p.z}`;
const distance=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y,a.z-b.z);
const floor=b=>!!b&&/^(minecraft:)(stone|cobblestone|smooth_stone|stone_bricks|bricks|sandstone|deepslate_tiles|.*_planks)$/.test(b.typeId);
const hazard=b=>/lava|fire|campfire|magma|cactus|berry_bush|wither_rose|powder_snow|portal|cobweb/.test(b.typeId)||b.permutation.getState('cauldron_liquid')==='lava';

// A conservative one-cell shallow bath beside a dry changing space. This checks
// live blocks, not a new layout version, so existing bathhouse layouts stay intact.
export function safeBath(read,at,changing){
 for(let x=-1;x<=1;x++)for(let y=-1;y<=2;y++)for(let z=-1;z<=1;z++){
  const b=read({x:at.x+x,y:at.y+y,z:at.z+z});
  if(!b||hazard(b))throw Error('Load and clear the bath: no lava, fire or hazardous bathing cells');
 }
 const water=read(at);
 if(water?.typeId!=='minecraft:water'||water.permutation.getState('liquid_depth')!==0||!read({...at,y:at.y+1})?.isAir||!floor(read({...at,y:at.y-1})))throw Error('Use a shallow source-water bath, solid safe floor and clear headroom');
 if(at.y+1!==changing.y||Math.abs(at.x-changing.x)+Math.abs(at.z-changing.z)!==1||!read(changing)?.isAir||!read({...changing,y:changing.y+1})?.isAir||!floor(read({...changing,y:changing.y-1})))throw Error('Restore the adjacent dry changing floor one block above the water cell, with safe floor and headroom');
}

export function createBathhouse({world,system,ActionFormData,ItemStack,getVillages,read,disabled=()=>false}){
 const sessions=new Map(),forms=new Set();
 const inventory=p=>p.getComponent('minecraft:inventory')?.container;
 function health(p){const h=p.getComponent('minecraft:health');if(!h||!(h.currentValue>0)||!(h.effectiveMax>h.currentValue))throw Error('A living injured guest is needed');return h;}
 function supplies(p,s){
  const inv=inventory(p);if(!inv)throw Error('Guest inventory unavailable');
  const plain=(n,type)=>{const item=inv.getItem(n);try{return item?.typeId===type&&workerItem(item,ItemStack)?.amount>0;}catch{return false;}};
  if(!s){let water=-1,towel=-1;for(let n=0;n<inv.size;n++){if(water<0&&plain(n,'minecraft:water_bucket'))water=n;if(towel<0&&plain(n,'minecraft:white_wool'))towel=n;}
   if(water<0)throw Error('Refill request: carry one plain water bucket (empty bucket returned)');
   if(towel<0)throw Error('Laundry request: carry plain white wool as a reusable towel; bath water includes rinsing');
   return {water,towel,towelCount:inv.getItem(towel).amount};
  }
  if(!plain(s.water,'minecraft:water_bucket')||inv.getItem(s.water).amount!==1||!plain(s.towel,'minecraft:white_wool')||inv.getItem(s.towel).amount!==s.towelCount)throw Error('Reserved water/towel moved or changed; request a new session');
  return inv;
 }
 function context(p,id,at=point(p.location)){
  if(disabled()||!p?.isValid||p.dimension.id!=='minecraft:overworld'||!['survival','adventure'].includes(String(p.getGameMode()).toLowerCase()))throw Error('Use a living Survival/Adventure guest in the loaded Overworld');
  health(p);
  const v=getVillages()?.find(v=>v.residents.some(r=>r.id===id&&r.role==='bath_attendant'));
  const r=v?.residents.find(r=>r.id===id),staff=world.getEntity(id);
  if(!v||hostile(v)||v.defeated||v.workersPaused||!r.home||!r.work||!staff?.isValid||staff.dimension.id!==p.dimension.id||!(staff.getComponent('minecraft:health')?.currentValue>0))throw Error('A living housed friendly Bath Attendant must attend an intact bathhouse');
  const home=housingSlots(v.completed).find(h=>h.building===r.home.building&&String(h.bed)===String(r.home.bed));
  if(!home||read(point(home.location))?.typeId!=='minecraft:bed'||read({...point(home.location),z:Math.floor(home.location.z)+1})?.typeId!=='minecraft:bed')throw Error('Restore/load the attendant home bed');
  const b=v.completed.find(b=>b.id==='bathhouse'&&`${b.id}:${b.variant}`===r.work.building),slot=b&&workplacesFor(b).find(s=>s.role==='bath_attendant'&&String(s.slot)===String(r.work.slot));
  if(!slot)throw Error('Assign the attendant to a completed bathhouse changing fixture');
  const station={x:b.origin.x+slot.station.x,y:b.origin.y+slot.station.y,z:b.origin.z+slot.station.z},changing={x:b.origin.x+slot.x,y:b.origin.y+slot.y,z:b.origin.z+slot.z};
  if(!read(station)||hazard(read(station))||read(station).typeId!==slot.stationType||distance(staff.location,changing)>3||distance(p.location,staff.location)>BATH.range||key(point(p.location))!==key(at))throw Error('Remain in the bath beside the attended intact changing fixture');
  safeBath(read,at,changing);
  return {staff,changing};
 }
 function request(p,id){
  const {changing}=context(p,id);const now=world.getAbsoluteTime();
  if((p.getDynamicProperty(TIMER)??0)>now)throw Error('Bath recovery cooldown: rest five minutes between completed sessions');
  if(sessions.size>=128)throw Error('Bath session capacity busy; wait for a guest to finish');
  const at=point(p.location),stock=supplies(p);
  if(inventory(p).getItem(stock.water).amount!==1)throw Error('Use one plain water bucket');
  if([...sessions.values()].some(s=>s.player.id===p.id||s.staff===id||key(s.at)===key(at)||key(s.changing)===key(changing)))throw Error('Guest, attendant or bath is already reserved');
  const session={player:p,staff:id,at,changing,...stock,started:now,last:now};sessions.set(p.id,session);
  p.sendMessage('Bath reserved: remain in the shallow water for 10 seconds. One bucket supplies bathing and towel rinsing; white-wool towel is retained.');
  return session;
 }
 function tick(){
  for(const [id,s]of sessions){const p=s.player;try{
   const now=world.getAbsoluteTime();if(now<s.last||now-s.last>1)throw Error('Bath attendance interrupted; request a new session');s.last=now;
   if(key(context(p,s.staff,s.at).changing)!==key(s.changing))throw Error('Changing assignment changed; request again');const inv=supplies(p,s);
   if(now-s.started<BATH.duration)continue;
   // Consume only after the attended use. Retire the live reservation and fence
   // completion BEFORE any native mutation. No reload/retry path can replay it.
   sessions.delete(id);p.setDynamicProperty(TIMER,now+BATH.cooldown);
   p.setDynamicProperty('living_villages:bath_receipt',JSON.stringify({at:s.at,time:now,state:'committing',until:now+BATH.cooldown}));
   inv.setItem(s.water,new ItemStack('minecraft:bucket',1));
   const h=health(p),before=h.currentValue;
   if(h.setCurrentValue(Math.min(h.effectiveMax,before+BATH.health))===false)throw Error('Recovery write refused; poured bath water is spent; no automatic replay');
   p.setDynamicProperty('living_villages:bath_receipt',JSON.stringify({at:s.at,time:now,state:'completed',until:now+BATH.cooldown,health:h.currentValue-before}));
   p.sendMessage(`Bath complete: restored up to two hearts. Refill request: fill the returned bucket. Laundry: retained white-wool towel rinsed in this session. Rest five minutes.`);
  }catch(error){sessions.delete(id);if(p.isValid)p.sendMessage('Bath stopped: '+error.message);}}
 }
 function observed(id){for(const s of sessions.values())if(s.staff===id)try{context(s.player,s.staff,s.at);supplies(s.player,s);return true;}catch{}return false;}
 function stop(id){for(const [guest,s]of sessions)if(guest===id||s.staff===id)sessions.delete(guest);}
 function entityInteraction(event){
  if(!event.player.isSneaking||!getVillages()?.some(v=>v.residents.some(r=>r.id===event.target.id&&r.role==='bath_attendant')))return false;
  event.cancel=true;if(event.isFirstEvent===false)return true;const p=event.player,id=event.target.id;
  system.run(async()=>{if(forms.has(p.id)||!p.isValid)return;forms.add(p.id);try{
   const result=await new ActionFormData().title('Supplied bath recovery').body('Enter a shallow source-water cell directly beside and one block below the assigned dry changing space. Carry one plain water bucket and white wool towel. Stay near the housed attendant for 10 seconds: up to two hearts, five-minute cooldown. Water is spent; empty bucket and rinsed towel are reusable. Interrupted sessions never resume; unused supplies stay with you. Free clinic treatment remains available.').button('Request bath').button('Cancel my bath').button('Close').show(p);
   if(!result.canceled&&result.selection===0)request(p,id);else if(!result.canceled&&result.selection===1)stop(p.id);
  }catch(e){if(p.isValid)p.sendMessage('Bath: '+e.message);}finally{forms.delete(p.id);}});return true;
 }
 return {request,tick,stop,context,entityInteraction,sessions,observed};
}
