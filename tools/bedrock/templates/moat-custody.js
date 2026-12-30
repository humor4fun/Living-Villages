import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {CONFIG} from './run-config.js';
import {loadFixtureArea} from './fixture-area.js';
import {movePrivateMoatVessel} from './moat-native-custody.js';
import {observeVessel} from './moat-capacity-fixture.js';
const key='lv26:moat_custody_checkpoint',wait=()=>new Promise(r=>system.runTimeout(r,1));
const sourceAt={x:8,y:84,z:48},escrowAt={x:40,y:84,z:48},collectorAt={x:8,y:84,z:8},sentinel={x:20,y:81,z:20};
const dim=()=>world.getDimension('overworld');
function block(p){const b=dim().getBlock(p);if(!b)throw Error('Required physical custody fixture unloaded');return b;}
function inventory(p){const inv=block(p).getComponent('minecraft:inventory')?.container;if(!inv||inv.size!==27)throw Error('Required physical27slot native inventory unavailable');return inv;}
function empty(inv){for(let n=0;n<inv.size;n++)if(inv.getItem(n))throw Error('Required empty physical fixture inventory changed');}
function shape(p){const b=block(p);return {type:b.typeId,states:b.permutation.getAllStates()};}
function original(mode,n){
 const item=new ItemStack(`minecraft:${mode}_bucket`,1);item.nameTag=`LV26 ${mode} original ${n}`;
 item.setLore(['Native original vessel',CONFIG.identity.probe_uuid]);item.setDynamicProperty('lv26:original',CONFIG.identity.probe_uuid+':'+mode+':'+n);return item;
}
// Keep both native owners live until every child-container access is finished.
function withPackage(shell,context,visit){
 if(!shell||shell.amount!==1||shell.typeId!=='minecraft:bundle')throw Error(context+': original native shell missing');
 const component=shell.getComponent('minecraft:inventory');
 const inv=component?.container;
 try{
  if(!inv||inv.isValid!==true)throw Error(context+': native nested inventory invalid');
  const size=inv.size;
  if(!Number.isSafeInteger(size)||size<1||size>256)throw Error(context+': invalid native nested size');
  return visit(inv,size);
 }finally{
  // These post-access reads retain the owning stack AND component through visit.
  void component?.typeId;
  if(shell.typeId!=='minecraft:bundle'||inv?.isValid!==true)
   throw Error(context+': native package ownership/handle changed');
 }
}
function sole(shell,context='custody observation'){
 return withPackage(shell,context,(inv,size)=>{let found;
  for(let n=0;n<size;n++){const item=inv.getItem(n);if(item){if(found!==undefined||n!==0)throw Error('Unexpected extra native vessel in private shell');found=observeVessel(item);}}
  if(!found)throw Error('Original native vessel missing');return found;
 });
}
function emptyPackage(shell,context){return withPackage(shell,context,inv=>empty(inv));}
export async function run(probe){
 const area=await loadFixtureArea({world,dimension:dim(),probe:CONFIG.identity.probe_uuid,stage:CONFIG.identity.stage,phase:probe.phase,idle:wait});
 if(probe.phase==='initial')await probe.case('native_custody_checkpoint',()=>{
  if(world.getDynamicProperty(key)!==undefined)throw Error('Refusing overwrite of existing native custody checkpoint');
  for(const p of [sourceAt,escrowAt,collectorAt])block(p).setPermutation(BlockPermutation.resolve('minecraft:barrel'));
  const source=inventory(sourceAt),escrow=inventory(escrowAt),collector=inventory(collectorAt);for(const inv of [source,escrow,collector])empty(inv);
  const originals=[],cases=[];let slot=0;
  for(const mode of ['water','lava'])for(const cells of [1,20,21,40]){
   const count=mode==='water'?2:Math.ceil(cells/20),slots=[];
   for(let i=0;i<count;i++){const item=original(mode,slot);source.setItem(slot,item);originals.push(observeVessel(item));slots.push(slot++);}
   cases.push({mode,cells,count,slots});
  }
  for(let i=0;i<slot;i++){
   const shell=new ItemStack('minecraft:bundle',1);
   withPackage(shell,'checkpoint stage '+i,bag=>{empty(bag);movePrivateMoatVessel(source,i,bag,0,originals[i].typeId==='minecraft:water_bucket'?'water':'lava');});escrow.setItem(i,shell);
  }
  empty(source);empty(collector);
  const retained=originals.map((_,i)=>sole(escrow.getItem(i),'retained original '+i));
  if(JSON.stringify(retained)!==JSON.stringify(originals))throw Error('Native physical custody metadata mismatch');
  for(let i=slot;i<escrow.size;i++)if(escrow.getItem(i))throw Error('Unexpected escrow sibling');
  block(sentinel).setPermutation(BlockPermutation.resolve('minecraft:stone_bricks'));
  const saved={version:1,probe:CONFIG.identity.probe_uuid,sourceAt,escrowAt,collectorAt,cases,originals,sentinel:shape(sentinel),area:area.definition};
  const raw=JSON.stringify(saved);world.setDynamicProperty(key,raw);if(world.getDynamicProperty(key)!==raw)throw Error('Native checkpoint metadata writeback failed');
  return {...saved,retained,scope:'Native live custody plus ordinary checkpoint request; no checked production save/payment authority'};
 });
 else await probe.case('native_custody_reload',()=>{
  const raw=world.getDynamicProperty(key);if(typeof raw!=='string')throw Error('Native checkpoint missing');const saved=JSON.parse(raw);
  if(saved.version!==1||saved.probe!==CONFIG.identity.probe_uuid||JSON.stringify(saved.area)!==JSON.stringify(area.definition)||
   JSON.stringify(saved.sourceAt)!==JSON.stringify(sourceAt)||JSON.stringify(saved.escrowAt)!==JSON.stringify(escrowAt)||JSON.stringify(saved.collectorAt)!==JSON.stringify(collectorAt)||saved.originals.length!==14)
   throw Error('Wrong whole-world native custody identity/coordinates');
  const source=inventory(sourceAt),escrow=inventory(escrowAt),collector=inventory(collectorAt);empty(source);empty(collector);
  const retained=saved.originals.map((_,i)=>sole(escrow.getItem(i),'retained original '+i));
  if(JSON.stringify(retained)!==JSON.stringify(saved.originals)||JSON.stringify(shape(sentinel))!==JSON.stringify(saved.sentinel))throw Error('Ordinary restart changed native original/world observations');
  for(let i=saved.originals.length;i<escrow.size;i++)if(escrow.getItem(i))throw Error('Unexpected reloaded escrow sibling');
  for(let i=0;i<saved.originals.length;i++){
   const shell=escrow.getItem(i);withPackage(shell,'restart extraction '+i,bag=>movePrivateMoatVessel(bag,0,collector,i,saved.originals[i].typeId==='minecraft:water_bucket'?'water':'lava'));escrow.setItem(i,shell);
   emptyPackage(escrow.getItem(i),'restart emptied shell '+i);
  }
  const collected=saved.originals.map((_,i)=>observeVessel(collector.getItem(i)));empty(source);
  if(JSON.stringify(collected)!==JSON.stringify(saved.originals))throw Error('Native collected original metadata differs');
  let repeatRejected=false;try{withPackage(escrow.getItem(0),'repeat extraction',bag=>movePrivateMoatVessel(bag,0,collector,14,'water'));}catch(error){if(!String(error).includes('not one original filled vessel'))throw error;repeatRejected=true;}
  if(!repeatRejected||collector.getItem(14))throw Error('Repeat extraction created a vessel');
  return {saved,retained,collected,repeatRejected,area,scope:'Same-whole-world ordinary restart and live native extraction; no independent-save, post-extraction collector restart, crash or public refund proof'};
 });
}
