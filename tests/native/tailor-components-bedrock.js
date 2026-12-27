import {world,ItemStack,StructureSaveMode} from '@minecraft/server';
import {TEXTILE_COLORS,TEXTILE_PATTERNS,textileRecipe} from '../../packs/living_villages_bp/scripts/tailor.js';
import {createFixture,check,tick,inventory} from './tailor-bedrock-fixture.js';
export async function run(probe){
 await probe.case('tailor_all_native_beds_and_banner_layers_saved_for_independent_inspection',async()=>{
  const f=await createFixture(probe,'components',0,{local:true,queue:false}),buffers=[];
  for(let n=0;n<3;n++){const at=f.at(f.origin,n,f.stand.y-f.origin.y,15);f.set(at,'minecraft:barrel');buffers.push(f.workforce.stores.container(at));}
  let count=0;
  for(const color of TEXTILE_COLORS)for(const kind of ['bed','banner'])for(const pattern of kind==='bed'?['plain']:TEXTILE_PATTERNS){
   const commission={kind,color,pattern},carrier=new ItemStack('living_villages:tailor_carrier');carrier.nameTag=`${probe.identity.probe_uuid}:${kind}:${color}:${pattern}`;
   const native=inventory(carrier);check(native,'Real native carrier API required');for(const [item,amount]of Object.entries(textileRecipe(commission).inputs))check(!native.addItem(new ItemStack(item,amount)),'Real inputs must fit');f.from.setItem(0,carrier);
   const id=`components:${count}:${probe.identity.probe_uuid}`;f.workforce.services.enqueue({id,village:f.v.id,staff:f.actor.id,role:'tailor',service:'tailor_commission',definition:1,source:f.source,destination:f.target.at,slot:0,commission,delivery:{...f.target,seal:f.seal}});f.workforce.services.approveDelivery(id);
   let done=false;for(let n=0;n<80;n++){f.workforce.tick();if(f.workforce.services.records.get(id).state==='completed'){done=true;break;}await tick();}const order=f.workforce.services.records.get(id);check(done,'Each native design must actually finish production: '+JSON.stringify({index:count,commission,at:f.actor.location,state:order?.state,reason:order?.reason}));check(!f.from.getItem(0),'Real ingredients debited once');
   // Transfer the actual produced whole native carrier, never a recreated item.
   let slot=-1;for(let n=0;n<f.to.size;n++)if(f.to.getItem(n)?.getDynamicProperty('living_villages:tailor_batch')===id)slot=n;check(slot>=0,'Actual paid output required');f.to.moveItem(slot,count%27,buffers[Math.floor(count/27)]);f.workforce.services.archive(id);count++;
  }
  check(count===64,'All sixteen native beds and forty-eight banner designs required');
  const from=f.at(f.origin,0,f.stand.y-f.origin.y,15),to=f.at(from,2);
  world.structureManager.createFromWorld('living_villages:tailor_native_components',f.dimension,from,to,{includeBlocks:true,includeEntities:false,saveMode:StructureSaveMode.World});
  check(world.structureManager.getWorldStructureIds().includes('living_villages:tailor_native_components'),'Actual native world structure saved');
  f.actor.remove();return {actually_produced:64,structure:'living_villages:tailor_native_components',scope:'Not component proof: independent stopped-world native NBT inspection is mandatory'};
 });
}
