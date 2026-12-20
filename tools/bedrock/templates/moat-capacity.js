import {ItemStack} from '@minecraft/server';
import {CONFIG} from './run-config.js';
import {stageMoatVessels} from './moat-vessels.js';
import {observeVessel,probeNativeVesselCapacity} from './moat-capacity-fixture.js';
function original(mode,n){const item=new ItemStack(`minecraft:${mode}_bucket`,1);item.nameTag=`LV26 ${mode} original ${n}`;item.setLore(['Native original vessel',CONFIG.identity.probe_uuid]);item.setDynamicProperty('lv26:original',CONFIG.identity.probe_uuid+':'+mode+':'+n);return item;}
export async function run(probe){
 await probe.case('capacity',()=>Object.fromEntries(['water','lava'].map(mode=>[mode,probeNativeVesselCapacity([original(mode,0),original(mode,1)],()=>new ItemStack('minecraft:bundle',1))])));
 await probe.case('native_vessel_staging',()=>{
  const rows=[];for(const mode of ['water','lava'])for(const cells of [1,20,21,40]){
   const originals=[original(mode,0),original(mode,1)],before=originals.map(observeVessel),source={size:2,isValid:true,getItem:i=>originals[i]};
   const staged=stageMoatVessels(source,mode,cells,()=>new ItemStack('minecraft:bundle',1));
   rows.push({mode,cells,cost:staged.cost,sourceBefore:before,sourceAfter:originals.map(observeVessel),privateStorage:staged.vessels.map(v=>({sourceSlot:v.sourceSlot,slot:v.slot,stored:observeVessel(v.storage.getComponent('minecraft:inventory').container.getItem(v.slot))})),scope:'Private scratch staging only, no payment/world authority'});
  }return rows;
 });
}
