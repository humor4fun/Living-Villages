// Opt-in Bedrock native probe; NEVER imported by the shipped main script.
// Run only in a disposable native world. /scriptevent living_villages:moat_probe
// Stand in clear terrain. The probe writes ONE cell two blocks east of you and
// restores its original permutation, so keep that cell empty before starting.
// This probes command ABA observations, not native disk-save ordering.
import {world,system} from '@minecraft/server';
system.afterEvents.scriptEventReceive.subscribe(e=>{
 if(e.id!=='living_villages:moat_probe'||!e.sourceEntity)return;
 const player=e.sourceEntity,dimension=player.dimension;
 const at={x:Math.floor(player.location.x)+2,y:Math.floor(player.location.y),z:Math.floor(player.location.z)};
 const block=dimension.getBlock(at);if(!block?.isAir){player.sendMessage('Probe refused: the cell two blocks east must be empty');return;}
 const prior=block.permutation,events=[];
 const broken=x=>events.push(['playerBreakBlock',x.block.location]);
 const placed=x=>events.push(['playerPlaceBlock',x.block.location]);
 world.afterEvents.playerBreakBlock.subscribe(broken);world.afterEvents.playerPlaceBlock.subscribe(placed);
 try{
  dimension.runCommand(`setblock ${at.x} ${at.y} ${at.z} water`);
  const before=block.permutation;
  dimension.runCommand(`setblock ${at.x} ${at.y} ${at.z} air`);
  dimension.runCommand(`setblock ${at.x} ${at.y} ${at.z} water`);
  const after=block.permutation;
  player.sendMessage(JSON.stringify({probe:'command-water-ABA',before:before.getAllStates(),after:after.getAllStates(),same:before.matches(after.type.id,after.getAllStates()),events}));
 }finally{
  block.setPermutation(prior);
  world.afterEvents.playerBreakBlock.unsubscribe(broken);world.afterEvents.playerPlaceBlock.unsubscribe(placed);
 }
});
