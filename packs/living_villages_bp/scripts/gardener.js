import {herbalStation} from './herbalist.js';
import {nativeCapacity,stockCategory} from './storekeeper.js';
import {farmerHoused} from './farmer-plan.js';
import {workplacesFor} from './jobs.js';
import {workerKey,workerDistance} from './worker-catalog.js';

// A deliberately small native species set. Flowers do not multiply on a timer;
// their native drop pays for their replacement. Trees are never felled here.
export const GARDEN_PLANTS={
 berries:{item:'sweet_berries',block:'sweet_berry_bush',growth:3},
 wheat:{item:'wheat_seeds',block:'wheat',growth:7},
 poppy:{item:'poppy',block:'poppy'},dandelion:{item:'dandelion',block:'dandelion'},
 oak:{item:'oak_sapling',block:'oak_sapling',nursery:true}
};
const id=s=>'minecraft:'+s,key=workerKey;
export function validateGarden(g){
 if(!g||g.version!==1||!Number.isInteger(g.reserve)||g.reserve<1||g.reserve>64||!Number.isInteger(g.cursor)||g.cursor<0||g.cursor>8||!Array.isArray(g.cells)||!g.cells.length||g.cells.length>9)throw Error('Invalid garden journal; preserve saved plot');
 const seen=new Set(),first=g.cells[0]?.at;
 for(const c of g.cells){if(!c||!GARDEN_PLANTS[c.plant]||!['empty','owned','replant','retired'].includes(c.phase)||!c.at||![c.at.x,c.at.y,c.at.z].every(Number.isInteger)||Math.abs(c.at.x)>30000000||Math.abs(c.at.z)>30000000||c.at.y< -63||c.at.y>319||seen.has(key(c.at))||c.at.y!==first.y||Math.abs(c.at.x-first.x)>2||Math.abs(c.at.z-first.z)>2||typeof c.soil!=='string')throw Error('Invalid garden cell; preserve saved plot');seen.add(key(c.at));}
 return g;
}
export const gardenReserves=job=>Object.fromEntries((job.garden?.cells??[]).map(c=>[GARDEN_PLANTS[c.plant].item,job.garden.reserve]));
// Explicit stock targets are ingredient/food/decoration demand. A whole native
// stack must fit both the request and the planting reserve; otherwise it waits.
export function gardenDelivery(job,report,aliases){
 const source=report.find(r=>!r.public&&!r.error&&aliases(r.at,job.store));if(!source)return;
 const keep=gardenReserves(job),products=new Set(['sweet_berries','wheat','wheat_seeds','poppy','dandelion']);
 for(const destination of report.filter(r=>r.public&&!r.error&&!aliases(r.at,source.at)))for(let slot=0;slot<source.inv.size;slot++){
  const item=source.inv.getItem(slot);if(!item)continue;const name=item.typeId.replace('minecraft:','');if(!products.has(name))continue;
  const target=destination.rule.targets.find(t=>t.item===item.typeId),count=destination.counts[item.typeId]??0;
  if(!target||count>=target.min||count+item.amount>target.max||(source.counts[item.typeId]??0)-item.amount<(keep[name]??0)||destination.rule.category!=='all'&&stockCategory(item.typeId)!==destination.rule.category||nativeCapacity(destination.inv,item)<item.amount)continue;
  return {source:source.at,destination:destination.at,slot};
 }
}
export function gardenStation(v,job,read){
 if(job.role==='herbalist')return herbalStation(v,job,read).at;
 const r=v.residents.find(r=>r.id===job.id),b=v.completed.find(b=>b.id+':'+b.variant===r?.work?.building);
 if(!farmerHoused(v,job.id,read))throw Error('Gardener needs a loaded intact assigned home bed');
 if(!b||!['house_garden','greenhouse'].includes(b.id))throw Error('Assign Gardener to a completed garden house or greenhouse');
 const s=workplacesFor(b).find(s=>s.role==='gardener'&&String(s.slot)===String(r.work.slot));
 if(!s?.station)throw Error('Assign an available Gardener workstation');
 const at={x:b.origin.x+s.station.x,y:b.origin.y+s.station.y,z:b.origin.z+s.station.z};
 if(read(at)?.typeId!==s.stationType)throw Error('Restore/load the assigned Gardener workstation');
 return at;
}
export function gardenSoil(plant,type){return plant==='wheat'?type===id('farmland'):[id('dirt'),id('grass_block')].includes(type);}
export function createGardener(api){
 const {world,read,put,stores,protect,go,stepBudget}=api;
 const approach=at=>[[1,0],[-1,0],[0,1],[0,-1]].map(([x,z])=>({x:at.x+x,y:at.y,z:at.z+z})).find(p=>read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&read({...p,y:p.y-1})?.isSolid);
 function register(job,v,site,plant,reserve=8){
  if(!['gardener','herbalist'].includes(job.role)||job.pending||job.garden||job.haul||job.infraReceipt||job.birth||job.colony)throw Error('Choose an idle Gardener with no registered garden');
  const station=gardenStation(v,job,read);if(workerDistance(site,station)>16)throw Error('Select garden cells within sixteen blocks of the assigned workstation');
  if(job.role==='herbalist'&&!['poppy','dandelion'].includes(plant))throw Error('Herbalist cultivates poppy or dandelion; supply native mushrooms and honey separately');
  if(!GARDEN_PLANTS[plant])throw Error('Choose a supported garden plant');
  if(!job.store)throw Error('Link an accessible Gardener recovery chest/barrel first');stores.container(job.store);
  const cells=[];for(let x=0;x<3;x+=2)for(let z=0;z<3;z+=2){
   const at={x:site.x+x,y:site.y,z:site.z+z},b=read(at),soil=read({...at,y:at.y-1});
   if(protect(at,job.id)||protect({...at,y:at.y-1},job.id)||!b?.isAir||!read({...at,y:at.y+1})?.isAir||!gardenSoil(plant,soil?.typeId)||soil?.getComponent?.('minecraft:inventory')||!approach(at))throw Error('Select four empty corner, loaded, accessible cells on suitable soil outside protected buildings; existing plants stay');
   cells.push({at,plant,phase:'empty',soil:soil.typeId});
  }
  return put({...job,garden:validateGarden({version:1,reserve,cursor:0,cells}),task:null});
 }
 function edited(at){
  for(const job of api.records?.values()??[]){if(!job.garden||job.pending)continue;const g=job.garden;let changed=false;
   const cells=g.cells.map(c=>{if(c.phase!=='retired'&&c.at.x===at.x&&c.at.z===at.z&&Math.abs(c.at.y-at.y)<=1){changed=true;return {...c,phase:'retired'};}return c;});
   if(changed)put({...job,garden:{...g,cells}});
  }
 }
 function step(job,v,actor,now,production){
  if(!job.garden)throw Error('Register a public garden in the Mayor worker controls first');
  const current=api.getJob?.(job.id);if(current&&JSON.stringify(current)!==JSON.stringify(job))throw Error('Garden claim changed; reload the current worker journal');
  const g=validateGarden(job.garden),station=gardenStation(v,job,read);
  if(job.pending)throw Error('Finish native garden custody first');
  if(!actor?.isValid||(actor.getComponent('minecraft:health')?.currentValue??1)<=0)throw Error('Load the living Gardener or Herbalist');
  if(workerDistance(actor.location,station)>20){go(job,actor,station,now);return;}
  const index=g.cursor%g.cells.length,c=g.cells[index],at=c.at,spec=GARDEN_PLANTS[c.plant],b=read(at),soil=read({...at,y:at.y-1});
  if(!b||!soil||!read({...at,y:at.y+1}))throw Error('Load the garden plot and original recovery store');
  if(c.phase==='retired'){put({...job,garden:{...g,cursor:(index+1)%g.cells.length}});throw Error('Player-edited garden cell preserved; choose a different Gardener/plot for new planting');}
  if(protect(at,job.id)||protect({...at,y:at.y-1},job.id)||soil.typeId!==c.soil||!gardenSoil(c.plant,soil.typeId)||!approach(at))throw Error('Restore garden soil/access outside protected sites; player edits stay');
  const addresses=[{entity:job.id}];stores.plan(addresses,{},[],s=>s.typeId.endsWith('_hoe'));
  if(api.queueGardenDelivery?.(job,v))return;
  if(!go(job,actor,approach(at),now))return;
  const next=phase=>({garden:{...g,cursor:(index+1)%g.cells.length,cells:g.cells.map((cell,n)=>n===index?{...cell,phase}:cell)}});
  function act(inputs,drops,type,states,phase){stepBudget();const plan=stores.plan(addresses,inputs,drops);return stores.commit(job,{slots:plan.slots,candidates:plan.candidates,blocks:[production.edit(at,type,states)],next:next(phase),conservative:true});}
  if(c.phase==='empty'||c.phase==='replant'){
   if(!b.isAir){put({...job,...next('retired')});throw Error('Preexisting or edited plant preserved; cell retired');}
   const states=spec.growth!==undefined?{growth:0}:{};
   act({[spec.item]:1},[],spec.block,states,'owned');return;
  }
  if(b.typeId!==id(spec.block)){put({...job,...next('retired')});throw Error('Garden plant changed; preserve player edits or grown nursery trees');}
  if(spec.nursery||spec.growth!==undefined&&b.permutation.getState('growth')<spec.growth){put({...job,...next('owned')});return;}
  // A real replacement must exist BEFORE removing a mature native plant. It is
  // held against every export, and actually consumed by the later planting.
  const counts=stores.counts(addresses);if(!(counts[id(spec.item)]>=1))throw Error('Supply '+spec.item+' replanting stock; mature garden plant preserved');
  const drops=world.getLootTableManager().generateLootFromBlock(b);if(!drops)throw Error('Native garden drops unavailable; plant preserved');
  act({},drops,'air',{},'replant');
 }
 return {register,step,edited};
}
