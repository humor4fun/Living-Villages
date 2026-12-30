import {workplacesFor} from './jobs.js';
import {hostile} from './factions.js';

export const CLINIC={health:8,cooldown:600,range:8};
const TIMER='living_villages:clinic_until';
const near=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y,a.z-b.z)<=CLINIC.range;
// Resolve against the live settlement and station again after any open form.
export function createClinic({world,system,ActionFormData,getVillages,read,disabled=()=>false,requestSupplies}){
 const forms=new Set();
 function context(player,id){
  if(disabled()||!player?.isValid||player.dimension.id!=='minecraft:overworld')throw Error('Clinic service is unavailable.');
  const village=getVillages()?.find(v=>v.residents.some(r=>r.id===id&&r.role==='healer'));
  if(!village||hostile(village)||village.defeated)throw Error('A friendly resident Healer is needed.');
  const healer=world.getEntity(id);
  if(!healer?.isValid||healer.dimension.id!==player.dimension.id||!near(player.location,healer.location))throw Error('Stay near the Healer.');
  if(healer.getComponent?.('minecraft:health')?.currentValue<=0)throw Error('A living Healer is needed.');
  for(const building of village.completed.filter(b=>b.id==='doctor'))for(const slot of workplacesFor(building).filter(s=>s.role==='healer')){
   const p=slot.station,at={x:building.origin.x+p.x,y:building.origin.y+p.y,z:building.origin.z+p.z};
   if(read(at)?.typeId===slot.stationType&&near(player.location,at)&&near(healer.location,at))return {healer,at,village};
  }
  throw Error('The Healer must attend an intact clinic treatment station.');
 }
 function treat(player,id){
  context(player,id);
  const health=player.getComponent('minecraft:health'),maximum=health?.effectiveMax??health?.defaultValue,current=health?.currentValue;
  if(!Number.isFinite(current)||!Number.isFinite(maximum)||current<=0)throw Error('A living patient is needed.');
  if(current>=maximum)throw Error('You are already at full health.');
  const now=world.getAbsoluteTime(),until=player.getDynamicProperty(TIMER)??0;
  if(until>now)throw Error(`Rest for ${Math.ceil((until-now)/20)} more seconds before treatment.`);
  const next=Math.min(maximum,current+CLINIC.health);
  // No inventory changes or delayed healing: ordinary damage after treatment stays real.
  if(health.setCurrentValue(next)===false)throw Error('Treatment could not be applied.');player.setDynamicProperty(TIMER,now+CLINIC.cooldown);
  player.sendMessage(`§6[Living Villages]§r Clinic treatment restored ${(next-current)/2} hearts. Rest 30 seconds before another visit.`);
  return next-current;
 }
 function entityInteraction(event){
  if(!event.player.isSneaking||!getVillages()?.some(v=>!hostile(v)&&!v.defeated&&v.residents.some(r=>r.id===event.target.id&&r.role==='healer')))return false;
  event.cancel=true;if(event.isFirstEvent===false)return true;
  const player=event.player,id=event.target.id;
  system.run(async()=>{if(forms.has(player.id)||!player.isValid)return;forms.add(player.id);try{
   const result=await new ActionFormData().title('Clinic treatment').body('The Healer restores up to four hearts at an intact clinic station. Treatment is free, with a 30-second cooldown. It restores health only; existing status effects remain. Interact without sneaking for normal trades.').button('Request free treatment').button('Request Herbalist clinic supplies').button('Close').show(player);
   if(!result.canceled&&result.selection===0)treat(player,id);
   else if(!result.canceled&&result.selection===1){const {village}=context(player,id);if(!requestSupplies)throw Error('Use Mayor Service orders for Herbalist clinic supplies');await requestSupplies(player,village);}
  }catch(error){if(player.isValid)player.sendMessage('§6[Living Villages]§r '+error.message);}finally{forms.delete(player.id);}});
  return true;
 }
 return {treat,context,entityInteraction};
}
