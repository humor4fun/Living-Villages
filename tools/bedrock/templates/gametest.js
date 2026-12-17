import {registerAsync} from '@minecraft/server-gametest';
import {GameMode,Direction,BlockPermutation,ItemStack} from '@minecraft/server';
import {CONFIG} from './run-config.js';
import {observeVessel} from './moat-capacity-fixture.js';
import {emit,required,runCase,end,fatal,observeEvents,vessel} from './stable.js';

// This file is imported ONLY when manager supplies an exact compatible module
// version and an attested legitimately Beta-enabled disposable world fixture.
registerAsync('lv26','qualified',async test=>{
 try{
  await runCase('simulated_bucket_actions',async()=>{
   const methods=[required(test,'spawnSimulatedPlayer','Test.spawnSimulatedPlayer(Vector3,name,GameMode)'),required(test,'idle','Test.idle(ticks):Promise<void>')];
   const player=test.spawnSimulatedPlayer({x:2,y:2,z:2},'LV26 native actor',GameMode.Survival);
   methods.push(required(player,'useItemInSlotOnBlock','SimulatedPlayer.useItemInSlotOnBlock(slot,relativeBlock,Direction,face):boolean'));
   for(let x=0;x<8;x++)for(let z=0;z<8;z++){
    test.getBlock({x,y:0,z}).setPermutation(BlockPermutation.resolve('minecraft:stone_bricks'));
    for(let y=1;y<6;y++)test.getBlock({x,y,z}).setPermutation(BlockPermutation.resolve('minecraft:air'));
   }
   const clicked={x:4,y:2,z:4};const block=test.getBlock(clicked);block.setPermutation(BlockPermutation.resolve('minecraft:stone_bricks'));
   const inventory=player.getComponent('minecraft:inventory')?.container;if(!inventory)throw Error('UNSUPPORTED_REQUIRED_API simulated inventory');
   const done=observeEvents(),actions=[];
   const cells=()=>{const rows=[];for(let x=3;x<=5;x++)for(let y=1;y<=3;y++)for(let z=3;z<=5;z++){
    const p={x,y,z},b=test.getBlock(p);rows.push({relative:p,world:b.location,type:b.typeId,states:b.permutation.getAllStates()});
   }return rows;};
   const slots=()=>Array.from({length:inventory.size},(_,i)=>({slot:i,item:observeVessel(inventory.getItem(i))})).filter(x=>x.item);

   try{
    for(const mode of ['water','lava'])for(const face of [Direction.Down,Direction.Up,Direction.North,Direction.South,Direction.East,Direction.West]){
     const original=vessel(mode,face);inventory.setItem(0,original);player.selectedSlotIndex=0;
     const facePoint=face===Direction.Down?{x:.5,y:0,z:.5}:face===Direction.Up?{x:.5,y:1,z:.5}:face===Direction.North?{x:.5,y:.5,z:0}:face===Direction.South?{x:.5,y:.5,z:1}:face===Direction.East?{x:1,y:.5,z:.5}:{x:0,y:.5,z:.5};
     const before=slots(),cellsBefore=cells();const accepted=player.useItemInSlotOnBlock(0,clicked,face,facePoint);await test.idle(4);
     const after=inventory.getItem(0);actions.push({mode,face,facePoint,accepted,inputBlock:clicked,clickedWorld:block.location,before,after:slots(),cellsBefore,cellsAfter:cells(),clicked:block.typeId});
    }
    // Use the real native empty vessel path as well; its result is an observation.
    inventory.setItem(0,new ItemStack('minecraft:bucket',1));
    const accepted=player.useItemInSlotOnBlock(0,clicked,Direction.Up,{x:.5,y:1,z:.5});await test.idle(4);
    actions.push({mode:'empty',accepted,after:slots(),cellsAfter:cells()});
    // Real actor attempts against the same source before/after a native empty
    // vessel action. Preserve failures/events as facts; do not infer a universal
    // player ABA hook from one simulated actor or from the final state alone.
    const adjacent={x:4,y:3,z:4};test.getBlock(adjacent).setPermutation(BlockPermutation.resolve('minecraft:water'));
    for(const mode of ['water','empty','water']){
     inventory.setItem(0,mode==='empty'?new ItemStack('minecraft:bucket',1):vessel(mode,'actor-aba'));
     const before=slots(),cellsBefore=cells();
     const accepted=player.useItemInSlotOnBlock(0,clicked,Direction.Up,{x:.5,y:1,z:.5});await test.idle(4);
     actions.push({mode:'player_aba_'+mode,accepted,before,after:slots(),cellsBefore,cellsAfter:cells()});
    }
    return {requestedBinding:CONFIG.gametest_version,methods,actions,events:done(),scope:'Actual SimulatedPlayer calls; event/input behavior is NOT assumed equal to a physical client'};
   }finally{player.disconnect();}
  });
  test.succeed();end();
 }catch(error){fatal(error);test.fail(String(error));}
}).structureName('lv26:empty').maxTicks(400).required(true).maxAttempts(1).structureLocation({x:0,y:100,z:0});
