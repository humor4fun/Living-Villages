import {LIGHT_PAVER} from './lighting.js';

// The first value is the saved/state-less default. Never reorder it: old
// pavers and generated floors must keep their original upward-facing inset.
export const PAVER_FACE='living_villages:light_face';
export const PAVER_ROTATIONS={up:[0,0,0],down:[180,0,0],north:[90,0,0],south:[90,180,0],west:[90,270,0],east:[90,90,0]};
export const paverFace=face=>Object.hasOwn(PAVER_ROTATIONS,String(face).toLowerCase())?String(face).toLowerCase():'up';

export function installLightPaver({system,world}) {
 system.beforeEvents.startup.subscribe(({blockComponentRegistry})=>{
  blockComponentRegistry.registerCustomComponent('living_villages:orient_light_paver',{
   beforeOnPlayerPlace(event){
    // Change the impending native placement, never place a second block or
    // manipulate the item stack. Native placement owns consumption/cancel.
    event.permutationToPlace=event.permutationToPlace.withState(PAVER_FACE,paverFace(event.face));
   }
  });
 });
 world.beforeEvents.playerInteractWithBlock.subscribe(event=>{
  if(event.cancel || event.block.typeId!==LIGHT_PAVER || !event.player.isSneaking || event.itemStack)return;
  event.cancel=true;
  if(event.isFirstEvent===false)return;
  const block=event.block,before=block.permutation,face=paverFace(event.blockFace);
  system.run(()=>{
   try {
    // A delayed interaction must not overwrite a replacement or another edit.
    if(!block.permutation.matches(LIGHT_PAVER,before.getAllStates()))return;
    block.setPermutation(before.withState(PAVER_FACE,face));
   } catch { /* The chunk may have unloaded between interaction and this tick. */ }
  });
 });
}
