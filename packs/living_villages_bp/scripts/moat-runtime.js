import {hostile} from './factions.js';
import {parseMoatCommand} from './moat-requests.js';
import {showMoatControls} from './moat-controls.js';

// The only command actor comes from the engine event. Never resolve an owner,
// player id, paid flag or receipt from the message or invent a console player.
export function installMoatCommands({system,getVillages,paused,closestVillage,requests,forms,say,ActionFormData,ModalFormData}){
 system.afterEvents.scriptEventReceive.subscribe(event=>{
  if(event.id!=='living_villages:moat'||event.sourceEntity?.typeId!=='minecraft:player')return;
  const player=event.sourceEntity,message=event.message;
  system.run(async()=>{
   if(forms.has(player.id))return;
   forms.add(player.id);
   try{
    if(paused()||!player.isValid||player.dimension?.id!=='minecraft:overworld')throw Error('Load an active friendly village in the Overworld');
    const villages=getVillages();if(!villages)throw Error('Original village save is not loaded');
    const v=closestVillage(villages,player.location);
    if(!v||hostile(v)||v.defeated)throw Error('Find a friendly village with its original completed moat basin');
    const command=parseMoatCommand(message);
    if(command.action==='list'){
     const rows=v.completed.flatMap((b,n)=>b.id==='moated_fortress'?[`${n+1}: ${b.name}`]:[]);
     say(player,(rows.join('\n')||'No completed moated fortress here')+'\nUse /scriptevent living_villages:moat preview N (or dry, water, lava, clear). Approve your endpoint with collector N X Y Z. Exact prices appear in preview; paid requests take no supplies in this build.');return;
    }
    const building=v.completed[command.index-1];if(!building||building.id!=='moated_fortress')throw Error('Use the completed moat building number from the moat list');
    if(command.action==='preview')await showMoatControls({player,village:v,building,requests,ActionFormData,ModalFormData});
    else{
     const result=command.action==='collector'?requests.approveCollector(player,v.id,building,command.at):
      command.action==='clear'?requests.forgetCollector(player,v.id,building):requests.request(player,v.id,building,command.action);
     say(player,result.reason);
    }
   }catch(error){say(player,error.message??String(error));}
   finally{forms.delete(player.id);}
  });
 });
}
