// Proposed real native observation of the production vessel/container half only.
// No public paid fluid or synthetic independent-file restore; no replay proof inferred.
import {world,system,ItemStack,BlockPermutation} from '@minecraft/server';
import {CONFIG} from './run-config.js';
import {loadFixtureArea} from './fixture-area.js';
import {observeVessel} from './moat-capacity-fixture.js';
import {prepareMoatNativePayment,stageMoatNativePayment,retainMoatNativePayment,returnMoatNativePayment,inspectMoatNativePayment} from './moat-native-payments.js';
const KEY='lv26:payment_checkpoint',pause=()=>new Promise(r=>system.runTimeout(r,1));
const locations={source:{x:8,y:84,z:48},escrow:{x:40,y:84,z:48},collector:{x:8,y:84,z:8},recipient:{x:40,y:84,z:8}};
const dimension=()=>world.getDimension('overworld');
function container(name){const at=locations[name],b=dimension().getBlock(at);if(!b||b.typeId!=='minecraft:barrel')throw Error('Original native payment barrel unavailable: '+name);const c=b.getComponent('minecraft:inventory')?.container;if(!c||c.size!==27)throw Error('Original27slot native payment inventory required');return c;}
function empty(c){for(let n=0;n<c.size;n++)if(c.getItem(n))throw Error('Unexpected native fixture item');}
function observePackage(item){
 if(!item)throw Error('Original native payment package missing');
 const inv=item.getComponent('minecraft:inventory')?.container;if(!inv)throw Error('Original native storage unavailable');
 const contents=[];for(let n=0;n<inv.size;n++){const b=inv.getItem(n);if(b)contents.push({slot:n,bucket:observeVessel(b)});}
 return {wrapper:observeVessel(item),contents};
}
function vessel(mode,n){const bucket=new ItemStack(`minecraft:${mode}_bucket`,1);bucket.nameTag=`LV26 payment ${n}`;bucket.setLore(['Original native vessel',CONFIG.identity.probe_uuid]);bucket.setDynamicProperty('lv26:original',`${CONFIG.identity.probe_uuid}/${n}`);return bucket;}
function rawVessel(item){return observePackage(item).contents.map(x=>x.bucket);}
const equal=(a,b,reason)=>{if(JSON.stringify(a)!==JSON.stringify(b))throw Error(reason);};
export async function run(probe){
 const area=await loadFixtureArea({world,dimension:dimension(),probe:CONFIG.identity.probe_uuid,stage:CONFIG.identity.stage,phase:probe.phase,idle:pause});
 if(probe.phase==='initial'){
  let checkpoint;
  await probe.case('native_payment_actual_source_escrow_and_collector',()=>{
   if(world.getDynamicProperty(KEY)!==undefined)throw Error('Refusing existing payment checkpoint');
   for(const at of Object.values(locations)){const b=dimension().getBlock(at);if(!b)throw Error('Payment fixture unloaded');b.setPermutation(BlockPermutation.resolve('minecraft:barrel'));}
   for(const name of Object.keys(locations))empty(container(name));
   const rows=[];let start=0,index=0;
   for(const mode of ['water','lava'])for(const cells of [1,20,21,40]){
    const cost=mode==='water'?2:Math.ceil(cells/20),slots=Array.from({length:cost},(_,n)=>({source:start+n,escrow:start+n,collector:start+n}));
    const intent={version:1,id:`moat:${CONFIG.identity.probe_uuid}:${index}`,mode,cells,cost,source:'source',escrow:'escrow',collector:'collector',slots};
    const originals=[];
    for(const {source} of slots){const bundle=new ItemStack('minecraft:bundle',1);bundle.nameTag=`Original reusable package ${source}`;const bag=bundle.getComponent('minecraft:inventory')?.container;if(!bag)throw Error('Native bundle API unavailable');if(bag.addItem(vessel(mode,source)))throw Error('One filled vessel does not fit');container('source').setItem(source,bundle);originals.push(rawVessel(container('source').getItem(source)));}
    const permit=prepareMoatNativePayment(intent,container);stageMoatNativePayment(permit);retainMoatNativePayment(intent,container);
    const retained=slots.map(s=>rawVessel(container('escrow').getItem(s.escrow)));equal(retained,originals,'Actual native escrow changed original vessel metadata');
    // Alternating rows retain originals; the other rows refund and are collected
    // into a separate real native inventory BEFORE this ordinary save checkpoint.
    const collected=index%2===1;
    if(collected){
     returnMoatNativePayment(intent,container,{published:Array(cost).fill(false)});
     equal(slots.map(s=>rawVessel(container('collector').getItem(s.collector))),originals,'Live native refund changed original metadata');
     for(const s of slots)container('collector').moveItem(s.collector,s.collector,container('recipient'));
    }
    rows.push({intent,originals,collected,observed:inspectMoatNativePayment(intent,container)});start+=cost;index++;
   }
   empty(container('source'));empty(container('collector'));
   checkpoint={version:1,probe:CONFIG.identity.probe_uuid,area:area.definition,locations,rows,originalVesselCount:start};
   return {...checkpoint,scope:'Actual native source/escrow/refund/third-recipient movements ONLY; no checked public payment/world authority'};
  });
  await probe.case('native_payment_checkpoint_identity',()=>{
   if(!checkpoint||checkpoint.originalVesselCount!==14)throw Error('All eight payment price rows must finish before checkpoint');
   const raw=JSON.stringify(checkpoint);world.setDynamicProperty(KEY,raw);if(world.getDynamicProperty(KEY)!==raw)throw Error('Native checkpoint identity readback failed');
   return {probe:CONFIG.identity.probe_uuid,originalVesselCount:14,checkpointBytes:raw.length,scope:'Ordinary whole-world clean stop required; this live property readback is not a checked flush acknowledgement'};
  });
 }else await probe.case('native_payment_same_whole_world_reload',()=>{
  const raw=world.getDynamicProperty(KEY);if(typeof raw!=='string')throw Error('Expected ordinary payment checkpoint absent');const saved=JSON.parse(raw);
  if(saved.version!==1||saved.probe!==CONFIG.identity.probe_uuid||saved.originalVesselCount!==14||saved.rows.length!==8)throw Error('Wrong native payment world/checkpoint');
  equal(saved.locations,locations,'Wrong physical participant coordinates');equal(saved.area,area.definition,'Wrong ticking area identity');
  empty(container('source'));empty(container('collector'));
  const observations=[];
  for(const row of saved.rows){
   const {intent,originals,collected}=row;
   const actual=intent.slots.map(s=>rawVessel(container(collected?'recipient':'escrow').getItem(s.escrow)));
   equal(actual,originals,'Whole-world restart lost/changed original native components');
   if(collected){
    // No fake checked-publication certificate: missing original + no checked
    // destination receipt must reject. The actual recipient retains originals.
    let rejected=false;try{returnMoatNativePayment(intent,container,{published:Array(intent.cost).fill(false)});}catch(error){if(!String(error).includes('missing with no checked'))throw error;rejected=true;}
    if(!rejected)throw Error('Missing package admitted a guessed refund');
    equal(intent.slots.map(s=>rawVessel(container('recipient').getItem(s.collector))),originals,'Repeated missing-original request changed recipient');
   }else{
    returnMoatNativePayment(intent,container,{published:Array(intent.cost).fill(false)});
    equal(intent.slots.map(s=>rawVessel(container('collector').getItem(s.collector))),originals,'Post-restart return changed originals');
   }
   observations.push({mode:intent.mode,cells:intent.cells,cost:intent.cost,collectedBeforeRestart:collected,actual});
  }
  return {observations,scope:'Same whole-world ordinary reload, actual escrow/collector/recipient metadata and fail-closed missing originals. NOT independent crash-prefix/world ownership/public paid authority or device acceptance'};
 });
}
