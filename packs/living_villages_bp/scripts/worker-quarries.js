import {MACHINE,FUELS,framePositions,volume} from "./machinery.js";
import {workerKey,WORKER} from "./worker-catalog.js";
export function createWorkerQuarries({production,machinery,read,put,go,stores,supplyAddresses,protect}){
 function step(job,v,actor,now,settings){
  if(!settings.quarryLicense)throw Error("Mayor must unlock Quarry Operator: 10 buildings, 24 housed residents, 32 emeralds and 32 iron ingots");
  if(!job.task){const site=production.findSite(v,job,9,9,{radius:52});put({...job,task:{kind:"quarry",site,cursor:0,built:false}});return;}
  const t=job.task,at=t.site,frame={minX:at.x,maxX:at.x+6,minZ:at.z,maxZ:at.z+6,y:at.y},fuel={x:at.x-2,y:at.y,z:at.z+1},output={x:at.x-2,y:at.y,z:at.z+3};
  if(!t.built){
   const cells=framePositions(frame).map(p=>({at:p,type:workerKey(p)===workerKey(at)?MACHINE.quarry:MACHINE.frame}));cells.push({at:fuel,type:"minecraft:chest"},{at:output,type:"minecraft:chest"});
   const c=cells[t.cursor];if(!c){const m=machinery.get("quarry",at,true);if(!m.frame)machinery.detect(m);machinery.put(m,{fuel,output,depth:8,running:true,clerkVillage:v.id,clerkWorker:job.id},true);put({...job,task:{...t,built:true,fuel,output}});return;}
   const stand={x:c.at.x-1,y:c.at.y,z:c.at.z-1};if(!go(job,actor,stand,now))return;
   const b=read(c.at);if(!b||!["minecraft:air","minecraft:short_grass","minecraft:tall_grass","minecraft:fern","minecraft:snow_layer"].includes(b.typeId)||!read({...c.at,y:c.at.y-1})?.isSolid||protect(c.at,job.id))throw Error("Quarry frame or chest site must stay clear and supported");
   production.act(job,{[c.type]:1},[],[production.edit(c.at,c.type)],{task:{...t,cursor:t.cursor+1}});return;
  }
  const m=machinery.get("quarry",at);if(!m)throw Error("Quarry controller is missing; inspect the site");if(m.pending)throw Error("Quarry is recovering a saved operation");if(m.manualPaused)throw Error("Quarry paused by player; use Start / retry on its controller to resume");
  if(read(at)?.typeId!==MACHINE.quarry)throw Error("Quarry controller was removed");
  if(!go(job,actor,{...fuel,x:fuel.x-1},now))return;
  const input=stores.counts([fuel]);if(!Object.keys(input).some(id=>FUELS[id])){
   const source=supplyAddresses(job).find(s=>stores.counts([s])["minecraft:coal"]>0);if(!source)throw Error("Quarry needs real coal in a worker or communal store");
   stores.transfer(job,source,fuel,"minecraft:coal",1);return;
  }
  const outputItems=stores.counts([output]),goods=Object.entries(outputItems).find(([,n])=>n>0);
  if(goods){const dest=supplyAddresses(job)[0];if(!dest)throw Error("Needs an output material store");stores.transfer(job,output,dest,goods[0],Math.min(16,goods[1]));return;}
  if(!m.running&&m.cursor<volume(m.frame,m.depth))machinery.put(m,{running:true},true);
 }
 return {step};
}
