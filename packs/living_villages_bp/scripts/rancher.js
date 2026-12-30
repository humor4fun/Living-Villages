import {RANCH_SPECIES,validateHerd,proposeHerd,inspectPaddock,insidePaddock,protectedAnimal,requireAuthorizedAnimal} from './rancher-policy.js';
import {farmerHoused} from './farmer-plan.js';

// Native stacks never enter this JSON journal. The only delivery operation is
// Container.moveItem from a private native inventory into an empty native slot.
export const RANCHER={index:'living_villages:rancher_index_',proof:'living_villages:rancher_drop',carrier:'living_villages:rancher_custody',owner:'living_villages:rancher_owner',journal:'living_villages:rancher_journal',authority:'living_villages:rancher_authority'};
const has=(o,k)=>!!o&&Object.hasOwn(o,k),own=(o,k,v)=>Object.defineProperty(o,k,{value:v,enumerable:true,configurable:true,writable:true});
const clone=v=>JSON.parse(JSON.stringify(v)),same=(a,b)=>JSON.stringify(a)===JSON.stringify(b);
const cell=p=>`${p.x},${p.y},${p.z}`,distance=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y,a.z-b.z);
const eggs=new Set(['minecraft:egg','minecraft:brown_egg','minecraft:blue_egg']);
export const legacyRancherIntent=job=>!!(job?.birth||job?.pending?.next?.birth);
export function holdLegacyRancher(job){if(legacyRancherIntent(job))throw Error('Legacy Rancher birth is quarantined unchanged: its food/parent/token receipts need inspection. No child, cooldown, refund or replay is invented.');return job;}

export function createRancher(api){
 const {world,system,entity,read,go,stepBudget,getVillages}=api,rows=new Map(),pickup=new Map();let disabled=false,cursor=0;
 const dim=()=>world.getDimension('overworld');
 const valid=e=>!!e?.isValid;
 function decode(raw){const r=JSON.parse(raw);validateHerd(r?.herd);const object=x=>x&&typeof x==='object'&&!Array.isArray(x),text=x=>typeof x==='string'&&x.length>0&&x.length<=200;
  if(r.version!==2||!Number.isSafeInteger(r.revision)||r.revision<0||!['active','retired','preparing'].includes(r.state)||!Number.isSafeInteger(r.sequence)||r.sequence<0||!object(r.drops)||!object(r.deaths)||!object(r.claims)||Object.keys(r.drops).length>64||Object.keys(r.claims).length>27||Object.keys(r.deaths).length>128||!Number.isSafeInteger(r.remaining)||r.remaining<0||r.remaining>4096||r.state!=='preparing'&&(!text(r.carrier)||!text(r.recipient)))throw Error('Unsupported Rancher authority; preserve native saves');
  for(const [id,p] of Object.entries({...r.drops,...r.claims})){if(!p||p.item!==id||p.herd!==r.herd.id||!text(p.animal)||!text(p.type)||!Number.isSafeInteger(p.amount)||p.amount<1||p.amount>64||!Number.isSafeInteger(p.sequence)||!['eggs','wool'].includes(p.action))throw Error('Unsupported native Rancher produce proof; preserve original items');}
  return r;
 }
 function rawRecord(r){decode(JSON.stringify(r));const raw=JSON.stringify(r);if(raw.length>30000)throw Error('Rancher receipt budget reached; preserve native cargo');return raw;}
 function checkedWrite(target,key,raw){try{target.setDynamicProperty(key,raw);}catch(error){if(target.getDynamicProperty(key)!==raw)throw error;}if(target.getDynamicProperty(key)!==raw)throw Error('Native Rancher receipt readback differs');}
 function index(r){const raw=rawRecord(r);checkedWrite(world,RANCHER.index+r.herd.id,raw);rows.set(r.herd.id,clone(r));return clone(r);}
 function notes(native,pointer){
  for(const [id,proof] of Object.entries(pointer.deaths??{})){if(proof.native!=='entityDie'||proof.animal!==id)throw Error('Unsupported native death note; preserve original records');own(native.deaths,id,clone(proof));}
  native.herd.animals=native.herd.animals.filter(id=>!has(native.deaths,id));
  if(pointer.staffDeathProof?.native==='entityDie'&&pointer.staffDeathProof.staff===native.herd.staff){native.staffDied=true;native.staffDeathProof=clone(pointer.staffDeathProof);native.remaining=0;}
  native.indexReason=pointer.indexReason??'';return native;
 }
 function current(id){
  const cached=rows.get(id);if(!cached)throw Error('Load the original Rancher authority');const encoded=world.getDynamicProperty(RANCHER.index+id),pointer=encoded===undefined?cached:decode(encoded),e=entity(pointer.carrier);
  if(!valid(e))return clone(pointer);const raw=e.getDynamicProperty(RANCHER.journal);
  if(raw===undefined){if(pointer.state==='preparing')return clone(pointer);throw Error('Original native Rancher journal is missing; preserve matching actor/index saves, never reconstruct cargo');}
  const native=decode(raw);if(native.herd.id!==id||native.carrier!==e.id||e.typeId!==RANCHER.carrier||e.getDynamicProperty(RANCHER.owner)!==id||native.herd.world!==pointer.herd.world||native.herd.world!==world.getDynamicProperty('living_villages:rancher_world'))throw Error('Native Rancher journal/owner/world identities differ');
  if(native.state==='retired'){
   const inv=inventory(e);if(native.operation||native.delivery||native.pickup||Object.keys(native.drops).length||Object.keys(native.claims).length||Array.from({length:inv.size},(_,i)=>inv.getItem(i)).some(Boolean))throw Error('Retired native authority contradicts actual retained cargo; preserve original owners');
  }
  const actual=notes(native,pointer);rows.set(id,clone(actual));return clone(actual);
 }
 function save(r,{indexOnly=false}={}){
  // Lifecycle facts may arrive while the original owner is UNLOADED. They
  // become conservative index notes; they never authorize action/delivery credit.
  if(r.state==='preparing'||indexOnly)return index(r);
  r=clone(r);const c=carrier(r),latest=c.getDynamicProperty(RANCHER.journal);if(latest!==undefined){const previous=decode(latest);if(previous.herd.id!==r.herd.id||previous.carrier!==c.id)throw Error('Original native journal identity differs');r=notes(r,previous);r.revision=Math.max(r.revision,previous.revision);}r.revision++;r.indexReason='';checkedWrite(c,RANCHER.journal,rawRecord(r));rows.set(r.herd.id,clone(r));
  // Native inventory and authoritative progress live on the SAME saved actor.
  // A failed/stale index cannot replay a successful native handoff.
  return index(r);
 }
 function active(){return [...rows.keys()].map(id=>{try{return current(id);}catch(error){return {...clone(rows.get(id)),authorityError:String(error.message??error)};}}).filter(r=>r.state!=='retired');}
 function marked(e){const id=e?.getDynamicProperty(RANCHER.authority);if(!id)return;const p=rows.get(id);if(!p||!valid(entity(p.carrier)))throw Error('Load the original native Rancher owner to resolve its authority marker; no replacement is inferred');return current(id);}
 function forStaff(staff){const r=active().find(r=>r.herd.staff===staff);if(r)return r;marked(entity(staff));}
 function availableCart(e,except){const prior=marked(e);return (!prior||prior.state==='retired'||prior.recipient!==e.id||prior.herd.id===except)&&!active().some(r=>r.herd.id!==except&&r.recipient===e.id);}
 function forAnimal(id){return active().find(r=>r.herd.animals.includes(id));}
 function inventory(e){const inv=valid(e)&&e.getComponent('minecraft:inventory')?.container;if(!inv)throw Error('Load the original native inventory owner');return inv;}
 function carrier(r){const e=entity(r.carrier);if(!valid(e)||e.typeId!==RANCHER.carrier||e.dimension.id!==r.herd.dimension||!insidePaddock(r.herd,e.location)||e.getDynamicProperty(RANCHER.owner)!==r.herd.id)throw Error('Original native Rancher custody is dead/unloaded/missing; never create replacement cargo');const native=e.getComponent('minecraft:inventory');if(native?.private!==true||native.canBeSiphonedFrom!==false||native.container?.size!==27)throw Error('Native custody privacy/size contract differs; original items remain held');return e;}
 function cart(r){const e=entity(r.recipient);if(!valid(e)||e.typeId!=='minecraft:chest_minecart'||e.dimension.id!==r.herd.dimension||!insidePaddock(r.herd,e.location))throw Error('Original produce cart is dead/unloaded/outside the paddock; bind an existing replacement recipient');const speed=e.getVelocity();if(speed.x*speed.x+speed.y*speed.y+speed.z*speed.z>.001)throw Error('Stop the original native produce cart before delivery');return e;}
 function facts(e,r){
  let tame,leash;try{tame=e.getComponent('minecraft:tameable');leash=e.getComponent('minecraft:leashable');}catch{return {id:e.id,ownershipKnown:false};}
  const tamed=e.hasComponent('minecraft:is_tamed')||tame?.isTamed===true,owned=tamed||!!tame?.tamedToPlayerId;
  return {id:e.id,world:r.herd.world,dimension:e.dimension.id,species:e.typeId.replace('minecraft:',''),position:e.location,alive:valid(e)&&(e.getComponent('minecraft:health')?.currentValue??0)>0,loaded:valid(e),name:e.nameTag??'',ownershipKnown:(!tame||typeof tame.isTamed==='boolean')&&(!leash||typeof leash.isLeashed==='boolean'),tamed,owned,leashed:leash?leash.isLeashed===true:false,adult:!e.hasComponent('minecraft:is_baby'),nativeCanBreed:null,inLove:null};
 }
 function stall(r){
  if(!r.shear)return null;const s=r.shear,b=read(s.dispenser),directions={2:{x:0,z:-1},3:{x:0,z:1},4:{x:-1,z:0},5:{x:1,z:0}},d=b&&directions[b.permutation.getState('facing_direction')];
  if(!b||b.typeId!=='minecraft:dispenser'||!d||s.power.x!==s.dispenser.x-d.x||s.power.z!==s.dispenser.z-d.z||s.power.y!==s.dispenser.y)throw Error('Restore authorized horizontal dispenser, original facing and directly-behind power cell');
  const front={x:s.dispenser.x+d.x,y:s.dispenser.y,z:s.dispenser.z+d.z};
  if(!insidePaddock(r.herd,{x:front.x+.5,y:front.y,z:front.z+.5})||insidePaddock(r.herd,s.dispenser))throw Error('Dispenser must replace a perimeter cell and face into the original paddock');
  const walls=[{x:front.x+d.x,y:front.y,z:front.z+d.z},{x:front.x+d.z,y:front.y,z:front.z-d.x},{x:front.x-d.z,y:front.y,z:front.z+d.x}];
  if(walls.some(p=>!insidePaddock(r.herd,{x:p.x+.5,y:p.y,z:p.z+.5})))throw Error('Authorize a fully enclosed one-cell shearing stall inside the paddock');
  return {front:{x:front.x+.5,y:front.y,z:front.z+.5},walls};
 }
 function enclosure(r){inspectPaddock(r.herd,p=>{const b=read(p);if(!b)return;const states=b.permutation.getAllStates();return {loaded:true,solid:b.isSolid===true,fluid:b.isWaterlogged===true||/^(minecraft:)?(flowing_)?(water|lava)$/.test(b.typeId),passable:b.isAir===true,closedAnimalBarrier:/(?:_fence|_wall)$/.test(b.typeId)||b.typeId==='minecraft:nether_brick_fence'||b.typeId.endsWith('_fence_gate')&&states.open_bit===false};},{interiorBarriers:stall(r)?.walls??[]});}
 function ready(r){
  if(disabled)throw Error('Rancher native hooks unavailable; original saves retained');
  const v=getVillages()?.find(v=>v.id===r.herd.village),resident=v?.residents.find(x=>x.id===r.herd.staff),actor=entity(r.herd.staff);
  if(!v||v.pending||v.defeated||!resident||resident.kind!=='custom'||resident.role!=='rancher'||!valid(actor)||actor.dimension.id!==r.herd.dimension||actor.getDynamicProperty('living_villages:role')!=='rancher'||(actor.getComponent('minecraft:health')?.currentValue??0)<=0)throw Error('Rancher needs its original living loaded settlement staff');
  if(!farmerHoused(v,resident.id,read))throw Error('Rancher needs a loaded intact assigned home bed');
  const b=read(r.station);if(!b||!['minecraft:hay_block','minecraft:cauldron','minecraft:water_cauldron','minecraft:lava_cauldron','minecraft:powder_snow_cauldron','minecraft:barrel'].includes(b.typeId))throw Error('Restore the assigned Rancher hay block, cauldron or barrel station');
  enclosure(r);return {v,actor};
 }
 function authorized(player,r){if(!valid(player)||player.id!==r.herd.authorizedBy||player.dimension.id!==r.herd.dimension)throw Error('Only the original authorizing player may change this herd');}
 function empty(r){const inv=inventory(carrier(r));for(let i=0;i<inv.size;i++)if(inv.getItem(i))return false;return true;}
 function assertSettled(r){if(r.operation||r.delivery||r.pickup||Object.keys(r.drops).length||!empty(r))throw Error('Settle original native action, real drops and retained cargo first');}
 function register(player,v,resident,options){
  if(!valid(player)||player.dimension.id!=='minecraft:overworld')throw Error('Authorize a loaded herd from its original Overworld settlement');holdLegacyRancher(api.getJob?.(resident.id));if(forStaff(resident.id))throw Error('Retire the original settled herd before reauthorization');
  const sequence=Number(world.getDynamicProperty('living_villages:rancher_sequence')??0)+1;if(!Number.isSafeInteger(sequence))throw Error('Rancher identity counter unavailable');
  if(rows.size&&world.getDynamicProperty('living_villages:rancher_world')===undefined)throw Error('Original Rancher world binding is missing; preserve existing authorities');
  const id='herd:'+sequence,worldId=world.getDynamicProperty('living_villages:rancher_world')??('world:'+Array.from({length:4},()=>Math.floor(Math.random()*0x100000000).toString(16).padStart(8,'0')).join(''));
  const h={version:1,id,world:worldId,dimension:'minecraft:overworld',village:v.id,staff:resident.id,authorizedBy:player.id,species:options.species,min:options.min,max:options.max,limit:options.limit,breedingReserve:options.breedingReserve,feedReserve:options.feedReserve,animals:[]};
  const draft={version:2,revision:0,herd:h,state:'preparing',sequence:0,remaining:0,action:'none',station:options.station,shear:options.shear??null,drops:{},claims:{},deaths:{},history:[]};
  const observed=dim().getEntities({location:h.min,maxDistance:24}).filter(e=>Object.hasOwn(RANCH_SPECIES,e.typeId.replace('minecraft:',''))&&insidePaddock(h,e.location)).map(e=>facts(e,draft));
  for(const a of observed){marked(entity(a.id));}
  h.animals=observed.filter(a=>a.species===h.species&&!protectedAnimal(a)).map(a=>a.id);if(h.animals.some(id=>[...rows.values()].some(r=>has(r.deaths,id))))throw Error('A known native death identity cannot be reauthorized');if(rows.has(id))throw Error('Rancher generation counter conflicts with retained history');proposeHerd(h,observed,active().map(r=>r.herd));ready(draft);
  const recipients=dim().getEntities({type:'minecraft:chest_minecart',location:player.location,maxDistance:4}).filter(e=>valid(e)&&insidePaddock(h,e.location)&&availableCart(e));
  if(recipients.length!==1)throw Error('Stand near exactly one existing unassigned chest minecart inside the paddock');inventory(recipients[0]);draft.recipient=recipients[0].id;
  world.setDynamicProperty('living_villages:rancher_sequence',sequence);world.setDynamicProperty('living_villages:rancher_world',worldId);
  // Reserve identities before creating ANY private native owner. Interrupted
  // registration stays preparing; it cannot infer that an unloaded owner is empty.
  save(draft);const c=dim().spawnEntity(RANCHER.carrier,{x:h.min.x+.5,y:h.min.y,z:h.min.z+.5});c.setDynamicProperty(RANCHER.owner,id);inventory(c);draft.carrier=c.id;draft.state='active';for(const animal of h.animals)entity(animal).setDynamicProperty(RANCHER.authority,id);entity(h.staff).setDynamicProperty(RANCHER.authority,id);recipients[0].setDynamicProperty(RANCHER.authority,id);save(draft);return id;
 }
 function order(player,id,action,count){let r=current(id);authorized(player,r);if(r.state!=='active')throw Error('Only the current active herd may accept a new order');ready(r);assertSettled(r);if(!['wool','eggs','milk','breed'].includes(action)||!Number.isSafeInteger(count)||count<1||count>4096)throw Error('Choose a native produce/breed order, quantity 1–4096');
  if(action==='milk'||action==='breed')throw Error('Milk and breeding orders are not available yet; no supplies were consumed. Existing livestock keeps its natural behavior.');
  if(action==='wool'&&r.herd.species!=='sheep'||action==='eggs'&&r.herd.species!=='chicken')throw Error('Choose the registered species produce');r.action=action;r.remaining=count;r.reason='';save(r);
 }
 function status(staff){const r=forStaff(staff);return r?`${r.herd.id}: ${r.action}, ${r.remaining} remaining; ${r.herd.animals.length} authorized identities. ${r.authorityError||r.indexReason||r.reason||''}`:'Register an existing herd and paddock first. Milk and breeding orders are not available yet.';}
 function isolation(r,except){
  for(let x=r.herd.min.x+.5;x<r.herd.max.x+1;x++)for(let z=r.herd.min.z+.5;z<r.herd.max.z+1;z++){const p={x,y:r.herd.min.y+.2,z},at={x:Math.floor(x),y:r.herd.min.y,z:Math.floor(z)};if(!read(at)?.isAir||!read({...at,y:at.y+1})?.isAir||!read({...at,y:at.y-1})?.isSolid)continue;if(!dim().getEntities({type:'minecraft:item',location:p,maxDistance:1.8}).some(e=>e.id!==except))return p;}
  throw Error('Make room for separated actual native drops; no item is copied or recreated');
 }
 function dropped(event){
  if(disabled)return;const source=event.entity,base=forAnimal(source.id);if(!base||base.state!=='active'||base.remaining<=0||!valid(source))return;
  let r=current(base.herd.id);ready(r);const f=facts(source,r);requireAuthorizedAnimal(r.herd,f);if(!f.adult)return;
  const items=event.items,count=items?.length;
  if(!Number.isSafeInteger(count)||count<1||count>64)throw Error('Invalid native Rancher drop list');
  for(let index=0;index<count;index++){
   const item=items[index];
   const stack=valid(item)&&item.getComponent('minecraft:item')?.itemStack;if(!stack||has(r.drops,item.id))continue;
   const nativeEgg=r.action==='eggs'&&r.herd.species==='chicken'&&eggs.has(stack.typeId);
   const nativeWool=r.action==='wool'&&r.operation?.animal===source.id&&r.operation.phase==='entered'&&stack.typeId.endsWith('_wool');
   if(!nativeEgg&&!nativeWool)continue;if(nativeEgg&&Object.values(r.drops).concat(Object.values(r.claims)).reduce((n,p)=>n+p.amount,0)>=r.remaining)continue;
   const proof={herd:r.herd.id,animal:source.id,item:item.id,action:nativeEgg?'eggs':'wool',sequence:r.operation?.sequence??++r.sequence,type:stack.typeId,amount:stack.amount};
   // Exact source and exact item entities come from the native event, not a
   // spatial guess. Isolate the REAL entity to avoid native merging; changed
   // identities/counts remain ambiguous and are never turned into replacement loot.
   own(r.drops,item.id,proof);save(r);item.setDynamicProperty(RANCHER.proof,JSON.stringify(proof));item.teleport(isolation(r,item.id));r=current(r.herd.id);
  }
 }
 function beforePickup(event){
  const e=event.entity,item=event.item;let proof;try{proof=JSON.parse(item.getDynamicProperty(RANCHER.proof)??'null');}catch{event.cancel=true;return;}
  const owner=active().find(r=>r.carrier===e.id);if(e.typeId===RANCHER.carrier&&!owner){event.cancel=true;return;}
  if(!proof){if(owner)event.cancel=true;return;}
  const r=rows.has(proof.herd)?current(proof.herd):undefined;if(has(r?.releasedDrops,item.id)){if(e.typeId===RANCHER.carrier)event.cancel=true;return;}const stack=item.getComponent('minecraft:item')?.itemStack;
  // Private carrier collects only one exact item at a time. Arbitrary/player
  // drops and changed/merged native entities are not manufacture receipts.
  if(!r||r.state!=='active'||r.carrier!==e.id||!same(r.drops[item.id],proof)||item.id!==proof.item||!stack||stack.typeId!==proof.type||stack.amount!==proof.amount||r.delivery||r.operation||proof.action==='wool'&&!(r.lastAction?.nativeSheared===true&&r.lastAction.animal===proof.animal&&r.lastAction.sequence===proof.sequence)||r.pickup?.item!==item.id||!empty(r)||pickup.has(e.id)&&pickup.get(e.id).item!==item.id){event.cancel=true;return;}
  ready(r);const actor=entity(r.herd.staff);if(!valid(actor)||(actor.getComponent('minecraft:health')?.currentValue??0)<=0||distance(actor.location,item.location)>3.2){event.cancel=true;return;}
  pickup.set(e.id,clone(proof));
 }
 function picked(event){
  const proof=pickup.get(event.entity.id);pickup.delete(event.entity.id);if(!proof)return;
  let r=current(proof.herd);const stacks=event.items;
  if(stacks.length!==1||stacks[0].typeId!==proof.type||stacks[0].amount!==proof.amount)throw Error('Native pickup result differs; actual private cargo retained without credit');
  if(!same(r.pickup,proof))throw Error('Native pickup no longer matches its exact saved intent');own(r.claims,proof.item,proof);delete r.drops[proof.item];delete r.pickup;save(r);
 }
 function recoverPickup(r){
  if(!r.pickup)return r;const inv=inventory(carrier(r)),proof=r.pickup,stacks=[];for(let slot=0;slot<inv.size;slot++){const s=inv.getItem(slot);if(s)stacks.push(s);}
  if(!stacks.length)return r;
  // The saved exact-item intent preceded native pickup; before-events admit
  // only that item into an empty private owner. No other producer/store can
  // insert cargo. A live source plus private cargo is a contradiction, not a
  // license to duplicate or infer that an unloaded public source was consumed.
  if(valid(entity(proof.item))||stacks.length!==1||stacks[0].typeId!==proof.type||stacks[0].amount!==proof.amount)throw Error('Interrupted native pickup contradicts physical custody; retain all originals');
  own(r.claims,proof.item,proof);delete r.drops[proof.item];delete r.pickup;return save(r);
 }
 function deliver(r){
  r=recoverPickup(r);const c=carrier(r),inv=inventory(c);if(!r.delivery){
   const claims=Object.values(r.claims);if(!claims.length){if(!empty(r))throw Error('Unproven native Rancher cargo retained for original-authorizer inspection; no output copied');return r;}
   const slots=[];let total=0;for(let slot=0;slot<inv.size;slot++){const s=inv.getItem(slot);if(s){slots.push({slot,type:s.typeId,amount:s.amount});total+=s.amount;}}
   if(total!==claims.reduce((n,p)=>n+p.amount,0)||slots.some(s=>!claims.some(p=>p.type===s.type)))throw Error('Actual native custody differs from pickup proofs; retain originals');
   r.delivery={phase:'moving',claims:clone(r.claims),slots,recipients:[],actualProduce:total};r=save(r);
  }
  const target=cart(r),to=inventory(target);for(const entry of r.delivery.slots){
   const actual=inv.getItem(entry.slot);if(!actual)continue;if(actual.typeId!==entry.type||actual.amount!==entry.amount)throw Error('Original private delivery slot changed; retain real cargo without reconstruction');
   let free=-1;for(let i=0;i<to.size;i++)if(!to.getItem(i)){free=i;break;}if(free<0)throw Error('Make one empty recipient slot; real Rancher cargo stays in native custody');
   stepBudget();r.delivery.recipients.push({sourceSlot:entry.slot,recipient:target.id,slot:free});r=save(r);
   // One native ownership transfer. An exception AFTER transfer is recovered
   // from this private source being empty, never from an old public snapshot.
   inv.moveItem(entry.slot,free,to);if(inv.getItem(entry.slot))throw Error('Native whole-stack delivery did not leave private custody');
  }
  r.remaining=Math.max(0,r.remaining-r.delivery.actualProduce);r.lastDelivery=r.delivery;r.claims={};delete r.delivery;r.reason='';return save(r);
 }
 function settlePulse(r){
  if(!r.operation)return r;carrier(r);const op=r.operation,b=read(op.power);if(!b)throw Error('Load original dispenser power cell; never replay a pending pulse');
  if(b.typeId==='minecraft:redstone_block')b.setType('minecraft:air');else if(!b.isAir)throw Error('Power cell changed; preserve player interference and original receipt');
  if(has(r.deaths,op.animal)){r.remaining=0;r.lastAction={...clone(op),outcome:'native parent death; no replay/refund'};delete r.operation;return save(r);}
  const a=entity(op.animal);if(!valid(a))throw Error('Load the original sheep; no missing identity is substituted');
  if(!a.hasComponent('minecraft:is_sheared'))throw Error(op.nativeShearedObserved?'Original native fleece changed, but source proof is still missing; regrowth never authorizes replay or credit':'Interrupted/rejected native shear remains uncertain: inspect original dispenser/sheep; no second pulse, loot or tool refund is issued');
  if(!op.nativeShearedObserved){r.operation.nativeShearedObserved=true;r=save(r);}
  const proofs=Object.values(r.drops).filter(p=>p.herd===r.herd.id&&p.animal===op.animal&&p.sequence===op.sequence&&p.action==='wool'&&/^minecraft:(?:white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black)_wool$/.test(p.type));
  const amount=proofs.reduce((n,p)=>n+p.amount,0);
  // be99 BDS observed native fleece/tool/wool but NO entityItemDrop proof.
  // Keep the original pulse journal across reload/regrowth; a nearby item or
  // a hopper after-image is not a producer receipt. Never repeat or invent loot.
  if(amount<1||amount>3)throw Error('Native shear changed fleece but exact source/drop proof is missing or ambiguous; original pulse held without replay, pickup or credit');
  r.lastAction={...clone(op),nativeSheared:true};delete r.operation;return save(r);
 }
 function shear(r,job,actor,now){
  const s=r.shear;if(!s)throw Error('Authorize an existing boundary dispenser and its outside empty power cell');
  const b=read(s.dispenser),power=read(s.power);if(!b||b.typeId!=='minecraft:dispenser'||!power?.isAir)throw Error('Restore original unpowered dispenser and empty power cell');
  const setup=stall(r),front=setup.front;
  const inv=b.getComponent('minecraft:inventory')?.container;if(!inv)throw Error('Load native dispenser inventory');let tool;
  for(let i=0;i<inv.size;i++){const item=inv.getItem(i);if(!item)continue;if(tool||item.typeId!=='minecraft:shears'||!item.getComponent('minecraft:durability'))throw Error('Supply exactly one real native shears stack and no other dispenser items');tool={slot:i,type:item.typeId,damage:item.getComponent('minecraft:durability').damage};}if(!tool)throw Error('Supply actual shears in the authorized native dispenser');
  const sheep=r.herd.animals.map(entity).find(e=>valid(e)&&e.typeId==='minecraft:sheep'&&!protectedAnimal(facts(e,r))&&!e.hasComponent('minecraft:is_baby')&&!e.hasComponent('minecraft:is_sheared')&&distance(e.location,front)<.9);
  if(!sheep)throw Error('Bring an eligible original unnamed/unowned adult sheep in front of the real dispenser; fleece regrows naturally');requireAuthorizedAnimal(r.herd,facts(sheep,r));
  const occupants=dim().getEntities({location:front,maxDistance:.9}).filter(e=>Object.hasOwn(RANCH_SPECIES,e.typeId.replace('minecraft:','')));if(occupants.length!==1||occupants[0].id!==sheep.id)throw Error('The closed native shear cell must contain only the one original eligible sheep');
  const approach=[[1,0],[-1,0],[0,1],[0,-1]].map(([x,z])=>({x:s.power.x+x,y:s.power.y,z:s.power.z+z})).sort((a,b)=>distance(a,sheep.location)-distance(b,sheep.location)).find(p=>read(p)?.isAir&&read({...p,y:p.y+1})?.isAir&&read({...p,y:p.y-1})?.isSolid&&distance({x:p.x+.5,y:p.y,z:p.z+.5},sheep.location)<=3.2);if(!approach)throw Error('Provide a clear dry standing place behind/beside the shearing unit');
  if(!go(job,actor,approach,now))return;if(distance(actor.location,sheep.location)>3.2)throw Error('Bring the living Rancher within native working reach of the isolated sheep');
  if(dim().getEntities({type:'minecraft:item',location:front,maxDistance:1.8}).length)throw Error('Clear loose items from the native shear cell before a new action; contamination cannot become produce');
  stepBudget();r.operation={phase:'entered',sequence:++r.sequence,animal:sheep.id,action:'wool',dispenser:clone(s.dispenser),power:clone(s.power),suppliedTool:tool,protectedCells:[...setup.walls,{x:Math.floor(front.x),y:front.y,z:Math.floor(front.z)}],recipient:r.recipient};save(r);
  // This is a real native redstone/dispenser action, not an on_sheared event,
  // script durability mutation, loot-table call or harvested ItemStack grant.
  power.setType('minecraft:redstone_block');
 }
 function step(job,v,actor,now){holdLegacyRancher(job);let r=forStaff(job.id);if(!r)throw Error('Explicitly register existing livestock/paddock in Rancher controls first');r=current(r.herd.id);ready(r);r=settlePulse(r);r=deliver(r);if(r.remaining===0)throw Error('Rancher produce order complete/cancelled; choose another order');
  const id=Object.keys(r.drops)[0];if(id){const item=entity(id),proof=r.drops[id];if(!valid(item))throw Error('Original native drop is unloaded/missing/merged; retain its identity for inspection');if(item.dimension.id!==r.herd.dimension||!insidePaddock(r.herd,item.location))throw Error('Restore the original native drop inside its authorized paddock');const tag=item.getDynamicProperty(RANCHER.proof);if(tag===undefined)item.setDynamicProperty(RANCHER.proof,JSON.stringify(proof));else if(!same(JSON.parse(tag),proof))throw Error('Original native drop proof changed; preserve interference');const s=item.getComponent('minecraft:item')?.itemStack;if(!s||s.typeId!==proof.type||s.amount!==proof.amount)throw Error('Native drop changed or merged; no substitute item credited');if(go(job,actor,item.location,now)&&distance(actor.location,item.location)<=3.2){if(!empty(r))throw Error('Deliver original private cargo before another native pickup');r.pickup=clone(proof);save(r);carrier(r).teleport(item.location);}return;}
  if(r.action==='wool')shear(r,job,actor,now);else if(r.action==='eggs')throw Error('Waiting for the registered chicken’s real native egg-drop event; no worker timer or loose egg substitutes');else throw Error('Choose wool or naturally laid eggs; milk and breeding orders are not available yet and no supplies were consumed');
 }
 function settleDrops(player,id){let r=current(id);authorized(player,r);r=recoverPickup(r);if(r.operation||r.delivery||!empty(r))throw Error('Settle original native action and deliver all actual private cargo before releasing external claims');r.releasedDrops={...(r.releasedDrops??{}),...clone(r.drops)};r.drops={};delete r.pickup;r.remaining=0;r.reason='Original authorizer released external/missing drop claims; no item or refund recreated';save(r);}
 function retire(player,id){let r=current(id);authorized(player,r);assertSettled(r);r.state='retired';r.remaining=0;save(r);}
 function bindRecipient(player,id){let r=current(id);authorized(player,r);if(r.state!=='active')throw Error('Retired herd cannot receive output');const list=dim().getEntities({type:'minecraft:chest_minecart',location:player.location,maxDistance:4}).filter(e=>valid(e)&&insidePaddock(r.herd,e.location)&&availableCart(e,id));if(list.length!==1)throw Error('Stand near exactly one existing unassigned replacement cart');inventory(list[0]);r.history.push({previousRecipient:r.recipient,recipient:list[0].id,authorizedBy:player.id});r.recipient=list[0].id;list[0].setDynamicProperty(RANCHER.authority,id);save(r);}
 function reassign(player,id,v,resident){let r=current(id);authorized(player,r);if(r.state!=='active'||r.operation)throw Error('Settle original native pulse before staff replacement');if(v.id!==r.herd.village||forStaff(resident.id))throw Error('Choose an unassigned Rancher in the original settlement');const previous=r.herd.staff;r.herd.staff=resident.id;ready(r);r.history.push({previousStaff:previous,staff:resident.id,authorizedBy:player.id});delete r.staffDied;delete r.staffDeathProof;entity(resident.id).setDynamicProperty(RANCHER.authority,id);save(r);}
 function cancel(player,id){const r=current(id);authorized(player,r);r.remaining=0;save(r);}
 function reconcile(){const list=active();for(let i=0;i<Math.min(2,list.length);i++){let r=current(list[(cursor+i)%list.length].herd.id);try{r=settlePulse(r);deliver(r);}catch(error){r=current(r.herd.id);r.indexReason=String(error.message??error);index(r);}}cursor=list.length?(cursor+2)%list.length:0;}
 function init(){try{
  rows.clear();for(const key of world.getDynamicPropertyIds().filter(k=>k.startsWith(RANCHER.index))){const r=decode(world.getDynamicProperty(key));if(key!==RANCHER.index+r.herd.id)throw Error('Rancher index key differs');rows.set(r.herd.id,r);}
  const worldId=world.getDynamicProperty('living_villages:rancher_world');if([...rows.values()].some(r=>r.herd.world!==worldId))throw Error('Original Rancher world binding differs; preserve all authorities');
  for(const e of dim().getEntities({type:RANCHER.carrier})){
   const raw=e.getDynamicProperty(RANCHER.journal);if(raw===undefined)continue;const native=decode(raw),old=rows.get(native.herd.id);
   if(native.carrier!==e.id||e.getDynamicProperty(RANCHER.owner)!==native.herd.id||native.herd.world!==worldId||old?.carrier&&old.carrier!==e.id)throw Error('Conflicting original native Rancher owner; preserve all entities');
   // This repairs METADATA ONLY from the actual saved owner. No stack is
   // decoded, spawned, copied, refunded or adopted from an absent owner.
   index(notes(native,old??native));
  }
  const animals=new Set(),staff=new Set(),owners=new Set(),recipients=new Set();for(const r of active()){if(r.carrier&&owners.has(r.carrier)||r.recipient&&recipients.has(r.recipient))throw Error('Duplicate native Rancher owner or recipient');owners.add(r.carrier);recipients.add(r.recipient);if(staff.has(r.herd.staff))throw Error('Duplicate Rancher staff authority');staff.add(r.herd.staff);for(const id of r.herd.animals){if(animals.has(id))throw Error('Duplicate Rancher animal authority');animals.add(id);}}
  if(!world.afterEvents.entityItemDrop||!world.beforeEvents.entityItemPickup||!world.afterEvents.entityItemPickup)throw Error('Pinned 2.9 native drop/pickup hooks unavailable');
 }catch(error){disabled=true;throw error;}}
 function protectedCell(at,adjacent=false){return active().some(r=>r.operation&&[r.operation.power,r.operation.dispenser,...(r.operation.protectedCells??[])].some(p=>Math.abs(p.x-at.x)+Math.abs(p.y-at.y)+Math.abs(p.z-at.z)<=(adjacent?1:0)));}
 function boundary(event){if(protectedCell(event.block.location))event.cancel=true;}
 const guarded=callback=>event=>{try{callback(event);}catch(error){console.warn('[Living Villages] Rancher native receipt held: '+error);}};
 world.afterEvents.entityItemDrop?.subscribe(guarded(dropped));world.beforeEvents.entityItemPickup?.subscribe(event=>{try{beforePickup(event);}catch(error){event.cancel=true;console.warn('[Living Villages] Rancher pickup refused: '+error);}});world.afterEvents.entityItemPickup?.subscribe(guarded(picked));
 world.beforeEvents.playerBreakBlock?.subscribe(boundary);world.beforeEvents.playerInteractWithBlock?.subscribe(event=>{if(protectedCell(event.block.location,true))event.cancel=true;});
 world.beforeEvents.explosion?.subscribe(event=>{if(event.getImpactedBlocks().some(b=>protectedCell(b.location,true)))event.cancel=true;});
 world.beforeEvents.itemUse?.subscribe(event=>{if(event.itemStack?.typeId.endsWith('_spawn_egg')&&active().some(r=>r.operation&&distance(event.source.location,r.operation.dispenser)<8))event.cancel=true;});
 world.beforeEvents.playerInteractWithEntity?.subscribe(event=>{if(event.target.typeId===RANCHER.carrier||active().some(r=>r.operation?.animal===event.target.id))event.cancel=true;});
 world.afterEvents.entityDie?.subscribe(guarded(event=>{const id=event.deadEntity.id;for(const old of active()){const r=current(old.herd.id);if(r.herd.animals.includes(id)){own(r.deaths,id,{native:'entityDie',animal:id});r.herd.animals=r.herd.animals.filter(x=>x!==id);save(r,{indexOnly:!valid(entity(r.carrier))});}else if(r.herd.staff===id){r.staffDied=true;r.staffDeathProof={native:'entityDie',staff:id};r.remaining=0;save(r,{indexOnly:!valid(entity(r.carrier))});}}}));
 return {init,reconcile,step,register,order,status,retire,bindRecipient,reassign,settleDrops,cancel,forStaff,records:rows,isDisabled:()=>disabled};
}
