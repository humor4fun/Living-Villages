import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {installLightPaver} from '../../packs/living_villages_bp/scripts/light-paver.js';
import {createWorkforce} from '../../packs/living_villages_bp/scripts/workforce-runtime.js';
import {tailorDestinations,sealTailorDestination} from '../../packs/living_villages_bp/scripts/tailor-delivery.js';
import {workplacesFor} from '../../packs/living_villages_bp/scripts/jobs.js';
import {housingSlots} from '../../packs/living_villages_bp/scripts/housing.js';
import {waitForLoadedBlocks} from './loaded-blocks.js';
import {hasStandingSupport} from '../../packs/living_villages_bp/scripts/block-support.js';
// Register the real production custom block component before native pack startup.
installLightPaver({world,system});
export const check=(value,text)=>{if(!value)throw Error(text);};
export const tick=()=>new Promise(resolve=>system.runTimeout(resolve,1));
export const inventory=item=>item.getComponent('minecraft:inventory')?.container;
export function logNativeCarrier(label,item,native){
  try{
    if(!item){console.warn('[Tailor native carrier boundary] '+JSON.stringify({label,absent:true}));return;}
    const c=native??inventory(item);check(c&&Number.isInteger(c.size)&&c.size<=64,'Bounded native carrier snapshot required');
    const items=[];for(let slot=0;slot<c.size;slot++){const stack=c.getItem(slot);if(stack)items.push({slot,type:stack.typeId,amount:stack.amount,nameTag:String(stack.nameTag??'').slice(0,100)});}
    console.warn('[Tailor native carrier boundary] '+JSON.stringify({label,type:item.typeId,items}));
  }catch(error){console.warn('[Tailor native carrier boundary] '+JSON.stringify({label,error:String(error).slice(0,300)}));}
}
async function diagnoseNativePublication(from){
  const rows=[],contents=(item,native)=>{
    if(!item)return {absent:true};const c=native??inventory(item);check(c&&Number.isInteger(c.size)&&c.size<=64,'Bounded publication diagnostic required');
    const items=[];for(let slot=0;slot<c.size;slot++){const value=c.getItem(slot);if(value)items.push({slot,type:value.typeId,amount:value.amount});}return items;
  };
  let slot=0;
  for(const type of ['living_villages:tailor_carrier','minecraft:bundle'])for(const method of ['add','set','add-clone','set-clone']){
    const at=++slot,row={type,method,slot:at};
    try{
      check(!from.getItem(at),'Diagnostic may only use its empty private fixture slot');
      const item=new ItemStack(type);item.nameTag=`Native publication ${type}/${method}`;const c=inventory(item),input=new ItemStack('minecraft:blue_wool',6);
      if(method.startsWith('add'))check(!c.addItem(input),'Diagnostic native input must fit');else c.setItem(0,input);
      row.cachedBefore=contents(item,c);row.freshBefore=contents(item);
      const candidate=method.endsWith('clone')?item.clone():item;row.candidate=contents(candidate);from.setItem(at,candidate);row.after=contents(from.getItem(at));
    }catch(error){row.error=String(error).slice(0,300);}
    rows.push(row);
  }
  for(const type of ['living_villages:tailor_carrier','minecraft:bundle']){
    const at=++slot,row={type,method:'world-first-set',slot:at};
    try{
      check(!from.getItem(at),'Diagnostic may only use its empty private fixture slot');
      const empty=new ItemStack(type);empty.nameTag=`Native publication ${type}/world-first`;from.setItem(at,empty);await tick();
      const item=from.getItem(at),c=inventory(item);c.setItem(0,new ItemStack('minecraft:blue_wool',6));row.local=contents(item,c);row.beforeWriteback=contents(from.getItem(at));from.setItem(at,item);row.after=contents(from.getItem(at));
    }catch(error){row.error=String(error).slice(0,300);}
    rows.push(row);
  }
  console.warn('[Tailor native publication matrix] '+JSON.stringify(rows));
}
async function diagnoseEmptyItemInventories(from){
  check(!from.getItem(1),'Native diagnostic needs an empty private fixture slot');
  const rows=[],sample=(type,stage,item)=>{
    try{const c=inventory(item);rows.push({type,stage,component:!!c,size:c?.size,emptySlots:c?.emptySlotsCount});}
    catch(error){rows.push({type,stage,error:String(error).slice(0,300)});}
  };
  // Observe only newly created, empty disposable fixture items. A diagnostic
  // never converts an API failure into acceptance or changes production inputs.
  for(const type of ['living_villages:tailor_carrier','minecraft:bundle']){
    const item=new ItemStack(type);sample(type,'new',item);sample(type,'clone',item.clone());
    from.setItem(1,item);sample(type,'native-source-slot',from.getItem(1));
    await tick();sample(type,'native-source-slot-after-tick',from.getItem(1));
  }
  console.warn('[Tailor item-inventory diagnostic] '+JSON.stringify(rows));
}
function diagnoseStandingSpaces(dimension,stores){
  const describe=p=>{const b=dimension.getBlock(p);return b?{type:b.typeId,isAir:b.isAir,solidProperty:typeof b.isSolid,...(typeof b.isSolid==='boolean'?{isSolid:b.isSolid}:{})}:null;};
  const rows=[];
  for(const store of stores)for(const [dx,dz]of [[1,0],[-1,0],[0,1],[0,-1]]){
    const feet={x:store.x+dx,y:store.y,z:store.z+dz},support={...feet,y:feet.y-1},rays=[];
    for(const [x,z]of [[.5,.5],[.21,.21],[.21,.79],[.79,.21],[.79,.79]]){
      try{const hit=dimension.getBlockFromRay({x:feet.x+x,y:feet.y+.25,z:feet.z+z},{x:0,y:-1,z:0},{maxDistance:2,includeLiquidBlocks:false,includePassableBlocks:false});rays.push(hit?{block:hit.block.location,type:hit.block.typeId,face:hit.face,faceLocation:hit.faceLocation}:null);}
      catch(error){rays.push({error:String(error).slice(0,200)});}
    }
    rows.push({store,feet,foot:describe(feet),head:describe({...feet,y:feet.y+1}),support:describe(support),rays});
  }
  console.warn('[Tailor native standing diagnostic] '+JSON.stringify(rows));
}
export async function createFixture(probe,mode,offset=0,{local=false,queue=true}={}){
  let phase='plan and load complete block footprint';
  try{
  const dimension=world.getDimension('overworld'),origin={x:offset,y:100,z:0};
  if(mode==='arrival')for(const id of ['living_villages:hostile_spawn_site','living_villages:victory_monument'])for(let slot=0;slot<128;slot++){
    const states=BlockPermutation.resolve(id,{'living_villages:identity':slot%16,'living_villages:identity_high':Math.floor(slot/16)}).getAllStates();
    check(states['living_villages:identity']+16*states['living_villages:identity_high']===slot,'All 128 legacy marker palette values must be native-representable');
  }
  const at=(p,x=0,y=0,z=0)=>({x:p.x+x,y:p.y+y,z:p.z+z});
  const set=(p,id)=>{const block=dimension.getBlock(p);check(block,`Native fixture block became unavailable: ${p.x},${p.y},${p.z}`);block.setPermutation(BlockPermutation.resolve(id));};
  // Private, separately admitted disposable world only. Never a player world.
  const buildings=[{id:'tailor',variant:'workshop_home',origin,decorVersion:0},{id:'doctor',variant:'clinic',origin:at(origin,30),decorVersion:3}];
  const v={id:'tailor-native-delivery-'+mode,name:'Native route fixture',palette:{wood:'oak'},center:origin,completed:buildings,residents:[]};
  const site=workplacesFor(buildings[0]).find(s=>s.role==='tailor'),stand=at(origin,site.x,site.y,site.z),loom=at(origin,site.station.x,site.station.y,site.station.z);
  const nearby=at(stand,2,0,0);const target=local?tailorDestinations(v,[nearby]).find(d=>d.kind==='housing'&&d.at.x===nearby.x&&d.at.y===nearby.y&&d.at.z===nearby.z):tailorDestinations(v).find(d=>d.kind==='clinic');check(target,'Real clinic catalog container required');
  const source=at(stand,-2,0,0);
  const writes=[],plan=(p,id)=>writes.push({p,id});
  for(let x=-2;x<=60;x++)for(let z=-5;z<=30;z++){plan(at(origin,x,site.y-1,z),'minecraft:stone');plan(at(origin,x,site.y,z),'minecraft:air');plan(at(origin,x,site.y+1,z),'minecraft:air');}
  plan(loom,'minecraft:loom');const home=housingSlots(buildings)[0];const bed={x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)};plan(bed,'minecraft:bed');plan(at(bed,0,0,1),'minecraft:bed');
  for(const p of [source,target.at]){plan(p,'minecraft:barrel');for(const [x,z]of [[1,0],[-1,0],[0,1],[0,-1]]){plan(at(p,x,-1,z),'minecraft:stone');plan(at(p,x,0,z),'minecraft:air');plan(at(p,x,1,z),'minecraft:air');}}
  const locations=writes.map(w=>w.p),xs=locations.map(p=>p.x),zs=locations.map(p=>p.z);
  // A rectangle includes negative edges and interior chunks that a corner-only
  // readiness check and a circular ticking area do not establish as available.
  dimension.runCommand(`tickingarea add ${Math.min(...xs)} 100 ${Math.min(...zs)} ${Math.max(...xs)} 100 ${Math.max(...zs)} lv_tailor_${mode} true`);
  await waitForLoadedBlocks(dimension,locations,tick);
  for(const {p,id}of writes)set(p,id);
  if(mode==='arrival'){
    phase='stable native support geometry regressions';
    const p=at(origin,60,site.y-1,30),block=dimension.getBlock(p),base=dimension.getBlock(at(p,0,-1)),before=block.permutation,baseBefore=base.permutation;
    try{
      base.setPermutation(BlockPermutation.resolve('minecraft:stone'));
      for(const [id,expected]of [['minecraft:stone',true],['minecraft:air',false],['minecraft:farmland',false],['minecraft:oak_fence',false],['minecraft:water',false]]){
        block.setPermutation(BlockPermutation.resolve(id));check(block.typeId===id,'Native support regression must retain its actual block');
        const actual=hasStandingSupport(block);
        if(actual!==expected){
          console.warn('[Tailor native support failure] '+JSON.stringify({id,expected,actual,location:block.location,dimension:block.dimension?.id,rayAPI:typeof block.dimension?.getBlockFromRay,phase:'same-tick'}));
          diagnoseStandingSpaces(dimension,[{x:p.x-1,y:p.y+1,z:p.z}]);
          await tick();
          console.warn('[Tailor native support failure] '+JSON.stringify({id,expected,actual:hasStandingSupport(block),location:block.location,dimension:block.dimension?.id,phase:'next-tick-diagnostic-only'}));
          diagnoseStandingSpaces(dimension,[{x:p.x-1,y:p.y+1,z:p.z}]);
        }
        check(actual===expected,`Actual native support classification failed: ${id}`);
      }
    }finally{try{block.setPermutation(before);}finally{base.setPermutation(baseBefore);}}
  }
  phase='spawn and configure native worker';
  const actor=dimension.spawnEntity('living_villages:resident',{x:stand.x+.5,y:stand.y,z:stand.z+.5});actor.triggerEvent('living_villages:job_tailor');
  v.residents.push({id:actor.id,kind:'custom',role:'tailor',manualRole:true,home:{building:'tailor:workshop_home',bed:home.bed},work:{building:'tailor:workshop_home',slot:site.slot}});
  const make=()=>createWorkforce({world,system,ItemStack,BlockPermutation,getVillages:()=>[v],save:()=>{},roads:{all:()=>[]},protectedAt:()=>false});let workforce=make();workforce.init();workforce.configure(v,{enabled:true,automatic:false,...(local?{public:[target.at]}:{})});const job=workforce.getJob(v,v.residents[0]);workforce.api.put({...job,store:source});
  phase='original source block inventory';const from=workforce.stores.container(source);
  phase='selected target block inventory';let to=workforce.stores.container(target.at);
  phase='construct original native carrier and metadata';
  if(queue){const carrier=new ItemStack('living_villages:tailor_carrier');carrier.nameTag='Native route owner';carrier.setDynamicProperty('foreign:opaque','retained');
  phase='original native carrier inventory';let cargo;
  try{
    cargo=inventory(carrier);check(cargo,'Real native carrier inventory API required');
    phase='original native carrier capacity';check(cargo.size===64,'Native original carrier requires the declared 64 slots');
    phase='detached native carrier clone capacity';const clone=carrier.clone();
    check(inventory(clone)?.size===64,'Detached native carrier clone requires the declared 64 slots');
  }catch(error){await diagnoseEmptyItemInventories(from);throw error;}
  // Inspecting the clone must finish before acquiring the mutable original view.
  cargo=inventory(carrier);check(cargo,'Fresh original native carrier view required');
  phase='populate original native carrier';check(Array.from({length:cargo.size},(_,slot)=>cargo.getItem(slot)).every(i=>!i),'New private fixture carrier must be empty');cargo.setItem(0,new ItemStack('minecraft:blue_wool',6));cargo.setItem(1,new ItemStack('minecraft:stick'));cargo.setItem(2,new ItemStack('minecraft:black_dye'));const keepsake=new ItemStack('minecraft:blue_wool',2);keepsake.nameTag='Unspent native wool';cargo.setItem(3,keepsake);logNativeCarrier('before-source-write',carrier,cargo);logNativeCarrier('fresh-original-before-source-write',carrier);from.setItem(0,carrier);const stored=from.getItem(0);logNativeCarrier('after-source-write',stored);
  phase='verify published native fixture supplies';const storedInventory=inventory(stored),items=Array.from({length:storedInventory.size},(_,slot)=>storedInventory.getItem(slot)).filter(Boolean);
  const retained=items.length===4&&items.some(i=>i.typeId==='minecraft:blue_wool'&&i.amount===6&&!i.nameTag)&&items.some(i=>i.typeId==='minecraft:stick'&&i.amount===1&&!i.nameTag)&&items.some(i=>i.typeId==='minecraft:black_dye'&&i.amount===1&&!i.nameTag)&&items.some(i=>i.typeId==='minecraft:blue_wool'&&i.amount===2&&i.nameTag==='Unspent native wool');
  if(!retained)await diagnoseNativePublication(from);
  check(retained,'Actual source must retain all four native supplied stacks before any service step');}
  phase='native endpoint seal';
  to.setItem(26,new ItemStack('living_villages:tailor_carrier'));const seal=sealTailorDestination(to,26,'seal:'+mode+':'+probe.identity.probe_uuid);
  if(queue)logNativeCarrier('after-empty-endpoint-seal-write',from.getItem(0));
  phase='enqueue and explicitly approve native route';
  const id='tailor:'+mode+':'+probe.identity.probe_uuid;if(queue){workforce.services.enqueue({id,village:v.id,staff:actor.id,role:'tailor',service:'tailor_commission',definition:1,source,destination:target.at,slot:0,commission:{kind:'banner',color:'blue',pattern:'black_border'},delivery:{...target,seal}});try{workforce.services.approveDelivery(id);}catch(error){diagnoseStandingSpaces(dimension,[source,target.at]);throw error;}}

  return {dimension,origin,at,set,v,source,target,actor,make,workforce,from,to,id,seal,stand,loom};
  }catch(error){throw Error(`Native Tailor fixture ${mode}/${phase}: ${error}`);}
}
