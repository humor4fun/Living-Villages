// Engine-port fixtures test custody/control logic only. They do NOT prove that
// a Bedrock action/event/AI exists or behaves this way; native probes are separate.
import test from 'node:test';
import assert from 'node:assert/strict';
import {createRancher,RANCHER,holdLegacyRancher} from '../packs/living_villages_bp/scripts/rancher.js';
import {createWorkforceUI} from '../packs/living_villages_bp/scripts/workforce-ui.js';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';

function fixture(species='chicken'){
 const all=new Map(),properties=new Map(),blocks=new Map();let next=0,hook=()=>{};
 const signal=()=>({callbacks:[],subscribe(fn){this.callbacks.push(fn);},emit(e){for(const fn of this.callbacks)fn(e);}});
 const after=Object.fromEntries(['entityItemDrop','entityItemPickup','entityDie'].map(k=>[k,signal()])),before=Object.fromEntries(['entityItemPickup','playerBreakBlock','playerInteractWithBlock','explosion','playerInteractWithEntity'].map(k=>[k,signal()]));
 const inv=label=>({slots:new Map(),size:27,getItem(n){const s=this.slots.get(n);return s&&{...s};},moveItem(n,target,to){hook('move',label,false);if(to.slots.has(target))throw Error('occupied native target');const actual=this.slots.get(n);if(actual){to.slots.set(target,actual);this.slots.delete(n);}hook('move',label,true);}});
 const dimension={id:'minecraft:overworld',spawnEntity(typeId,location){const e={id:'opaque:'+ ++next,typeId,dimension,location:{...location},nameTag:'',isValid:true,flags:new Set(),dp:new Map(),health:20,inventory:inv(typeId),getVelocity:()=>({x:0,y:0,z:0}),hasComponent(k){return this.flags.has(k);},getComponent(k){if(k==='minecraft:health')return {currentValue:this.health};if(k==='minecraft:inventory')return {container:this.inventory,private:this.typeId===RANCHER.carrier,canBeSiphonedFrom:this.typeId!==RANCHER.carrier};if(k==='minecraft:item')return {itemStack:{...this.stack}};if(k==='minecraft:leashable')return {isLeashed:this.leashed??false};if(k==='minecraft:tameable'&&this.tame)return this.tame;},getDynamicProperty(k){return this.dp.get(k);},setDynamicProperty(k,v){if(k===RANCHER.journal)hook('entity-journal',this.id,false);this.dp.set(k,v);if(k===RANCHER.journal)hook('entity-journal',this.id,true);},teleport(p){hook('teleport',this.id,false);this.location={...p};hook('teleport',this.id,true);}};all.set(e.id,e);return e;},getEntities(q){return [...all.values()].filter(e=>e.isValid&&(!q.type||e.typeId===q.type)&&(!q.location||Math.hypot(e.location.x-q.location.x,e.location.y-q.location.y,e.location.z-q.location.z)<=(q.maxDistance??Infinity)));}};
 const world={afterEvents:after,beforeEvents:before,getDimension:()=>dimension,getEntity:id=>{const e=all.get(id);return e?.isValid?e:undefined;},getDynamicProperty:k=>properties.get(k),getDynamicPropertyIds:()=>[...properties.keys()],setDynamicProperty(k,v){hook('journal',k,false);properties.set(k,v);hook('journal',k,true);}};
 const min={x:2,y:64,z:2},max={x:8,y:64,z:8},key=p=>`${p.x},${p.y},${p.z}`;
 const read=p=>{if(!p)return;const old=blocks.get(key(p));if(old===null)return;if(old)return old;const type=p.y===63?'minecraft:grass_block':p.x===1||p.x===9||p.z===1||p.z===9?'minecraft:oak_fence':'minecraft:air';return block(p,type);};
 function block(p,type,states={}){const b={location:{...p},typeId:type,get isAir(){return this.typeId==='minecraft:air';},get isSolid(){return !this.isAir;},isWaterlogged:false,permutation:{getAllStates:()=>states,getState:k=>states[k]},setType(t){hook('block',key(p),false);this.typeId=t;blocks.set(key(p),this);hook('block',key(p),true);},getComponent:k=>k==='minecraft:inventory'?{container:b.inventory}:undefined,inventory:inv('dispenser')};return b;}
 const station={x:3,y:64,z:11};blocks.set(key(station),block(station,'minecraft:hay_block'));
 const actor=dimension.spawnEntity('living_villages:resident',{x:4,y:64,z:4}),player=dimension.spawnEntity('minecraft:player',{x:4,y:64,z:4});
 actor.setDynamicProperty('living_villages:role','rancher');
 const v={id:'town',completed:[{id:'cottage',variant:'legacy',origin:{x:32,y:64,z:32}}],residents:[]};
 const home=housingSlots(v.completed)[0];assert(home);const resident={id:actor.id,kind:'custom',role:'rancher',home:{building:home.building,bed:home.bed}};v.residents.push(resident);
 for(const z of [0,1]){const p={x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z};blocks.set(key(p),block(p,'minecraft:bed'));}
 const animals=[3,5].map(x=>dimension.spawnEntity('minecraft:'+species,{x,y:64,z:4})),cart=dimension.spawnEntity('minecraft:chest_minecart',{x:4,y:64,z:5});
 const api={world,system:{},entity:world.getEntity,read,getVillages:()=>[v],getJob:()=>null,go:(job,e,p)=>{e.location={x:p.x+(Number.isInteger(p.x)?.5:0),y:p.y,z:p.z+(Number.isInteger(p.z)?.5:0)};return true;},stepBudget:()=>{}};
 let rancher=createRancher(api);rancher.init();
 const options={species,min,max,station,limit:species==='chicken'?16:12,breedingReserve:2,feedReserve:2};
 const register=()=>rancher.register(player,v,resident,options);
 const drop=(id,type=species==='sheep'?'minecraft:white_wool':'minecraft:egg',amount=1)=>{const e=dimension.spawnEntity('minecraft:item',{x:4,y:64.2,z:4});e.stack={typeId:type,amount,opaque:Symbol('unexposed-native-components')};after.entityItemDrop.emit({entity:all.get(id),items:{0:e,length:1}});return e;};
 const owner=id=>all.get(rancher.records.get(id).carrier);
 function pickup(id,item,{emitAfter=true}={}){const c=owner(id),event={entity:c,item,cancel:false};before.entityItemPickup.emit(event);if(event.cancel)return false;assert.equal(c.inventory.slots.size,0);c.inventory.slots.set(0,item.stack);item.isValid=false;if(emitAfter)after.entityItemPickup.emit({entity:c,items:[{...item.stack}]});return true;}
 const reload=()=>{rancher=createRancher(api);rancher.init();return rancher;};
 return {world,api,all,properties,blocks,read,block,key,min,max,station,actor,player,resident,v,animals,cart,options,register,drop,owner,pickup,reload,after,before,dimension,setHook:fn=>hook=fn,get rancher(){return rancher;}};
}
test('Rancher native port: explicit registration, named/owned/leashed protection, duplicate authority and untouched metadata',()=>{
 const s=fixture();s.animals[1].nameTag='Player bird';const extra=s.dimension.spawnEntity('minecraft:chicken',{x:6,y:64,z:4});extra.leashed=true;const owned=s.dimension.spawnEntity('minecraft:chicken',{x:7,y:64,z:4});owned.tame={isTamed:true,tamedToPlayerId:'player'};
 const id=s.register(),r=s.rancher.records.get(id);assert.deepEqual(r.herd.animals,[s.animals[0].id]);assert.equal(s.animals[1].nameTag,'Player bird');assert.equal(extra.leashed,true);assert.throws(s.register,/Retire/);assert.throws(()=>s.rancher.order(owned,id,'eggs',1),/authorizing/);
});
test('Rancher native port: egg provenance requires exact native source event, not a nearby loose egg',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const outsider=s.dimension.spawnEntity('minecraft:chicken',{x:4,y:64,z:4}),wrong=s.drop(outsider.id);assert.equal(wrong.getDynamicProperty(RANCHER.proof),undefined);
 const item=s.drop(s.animals[0].id);assert.equal(JSON.parse(item.getDynamicProperty(RANCHER.proof)).animal,s.animals[0].id);assert.equal(s.cart.inventory.slots.size,0);s.rancher.step({id:s.actor.id},s.v,s.actor,0); // before native pickup the recipient remains empty
 assert.equal(s.rancher.records.get(id).remaining,1);
});
test('Rancher native port: native pickup and whole-stack delivery preserve unexposed components without codec',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id),opaque=item.stack.opaque;
 s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item));s.rancher.reconcile();s.rancher.reconcile();assert.equal(s.cart.inventory.getItem(0).opaque,opaque);assert.equal(s.owner(id).inventory.slots.size,0);assert.equal(s.rancher.records.get(id).remaining,0);
 s.cart.inventory.slots.clear();s.reload().reconcile();assert.equal(s.cart.inventory.slots.size,0);
});
test('Rancher native port: interrupted pickup adopts only the exact saved intent and physical private owner',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id),opaque=item.stack.opaque;s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item,{emitAfter:false}));
 s.reload().reconcile();assert.equal(s.cart.inventory.getItem(0).opaque,opaque);assert.equal(s.rancher.records.get(id).remaining,0);assert.deepEqual(s.rancher.records.get(id).claims,{});
});
for(const after of [false,true])test('Rancher native port: native move failure '+(after?'after':'before')+' transfer retains one physical owner across reload',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item));s.setHook((name,label,isAfter)=>{if(name==='move'&&isAfter===after)throw Error('injected move');});s.rancher.reconcile();assert.equal(s.cart.inventory.slots.size+s.owner(id).inventory.slots.size,1);
 s.setHook(()=>{});s.reload().reconcile();assert.equal(s.cart.inventory.slots.size,1);assert.equal(s.owner(id).inventory.slots.size,0);assert.equal(s.rancher.records.get(id).remaining,0);
});
test('Rancher native port: full/missing recipient and dead staff retain actual cargo; explicit replacement delivers once',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item));for(let i=0;i<27;i++)s.cart.inventory.slots.set(i,{typeId:'minecraft:stone',amount:64});s.rancher.reconcile();assert.equal(s.owner(id).inventory.slots.size,1);
 s.cart.isValid=false;s.actor.isValid=false;s.after.entityDie.emit({deadEntity:s.actor});s.rancher.reconcile();assert.equal(s.owner(id).inventory.slots.size,1);
 const replacement=s.dimension.spawnEntity('minecraft:chest_minecart',{x:4,y:64,z:5});s.rancher.bindRecipient(s.player,id);s.rancher.reconcile();assert.equal(replacement.inventory.slots.size,1);assert.equal(s.owner(id).inventory.slots.size,0);s.reload().reconcile();assert.equal(replacement.inventory.slots.size,1);
});
test('Rancher native port: merged/interfered drop, player pickup and unproven carrier input are refused',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);item.stack.amount=2;assert.equal(s.pickup(id,item),false);assert.throws(()=>s.rancher.step({id:s.actor.id},s.v,s.actor,0),/changed or merged/);
 const event={entity:s.player,item,cancel:false};s.before.entityItemPickup.emit(event);assert.equal(event.cancel,true);const arbitrary=s.dimension.spawnEntity('minecraft:item',item.location);arbitrary.stack={typeId:'minecraft:egg',amount:1};assert.equal(s.pickup(id,arbitrary),false);assert.equal(s.cart.inventory.slots.size,0);
});
test('Rancher native port: legacy reserved/spawning and pending food receipts remain byte-equivalent, never refunded/replayed',()=>{
 for(const phase of ['reserved','spawning'])for(const pending of [false,true]){const birth={kind:'cow',phase,token:'old-token',parents:['first','second'],at:{x:4,y:64,z:4}},job=pending?{pending:{next:{birth},slots:[{opaque:'original'}]}}:{birth};const before=JSON.stringify(job);assert.throws(()=>holdLegacyRancher(job),/quarantined unchanged/);assert.equal(JSON.stringify(job),before);}
});
test('Rancher native port: no native feed/milk route is impersonated, and retirement preserves old generation',()=>{
 const s=fixture(),id=s.register();for(const action of ['milk','breed'])assert.throws(()=>s.rancher.order(s.player,id,action,1),/not available yet/);assert.equal(s.cart.inventory.slots.size,0);s.rancher.retire(s.player,id);const next=s.register();assert.notEqual(next,id);assert.equal(s.rancher.records.get(id).state,'retired');assert.equal(s.rancher.forStaff(s.actor.id).herd.id,next);
});

test('Rancher native port: shearing invokes a real dispenser pulse, awaits exact native wool and never scripts tool damage',()=>{
 const s=fixture('sheep');s.options.shear={dispenser:{x:1,y:64,z:4},power:{x:0,y:64,z:4}};
 const dispenser=s.block(s.options.shear.dispenser,'minecraft:dispenser',{facing_direction:5});s.blocks.set(s.key(s.options.shear.dispenser),dispenser);
 for(const p of [{x:3,y:64,z:4},{x:2,y:64,z:3},{x:2,y:64,z:5}])s.blocks.set(s.key(p),s.block(p,'minecraft:oak_fence'));
 const opaque=Symbol('unknown-tool-component'),tool={typeId:'minecraft:shears',amount:1,damage:17,opaque,getComponent(name){return name==='minecraft:durability'?{damage:this.damage}:undefined;}};dispenser.inventory.slots.set(0,tool);s.animals[0].location={x:2.5,y:64,z:4.5};s.animals[1].location={x:6,y:64,z:6};
 const id=s.register();s.rancher.order(s.player,id,'wool',1);s.rancher.step({id:s.actor.id},s.v,s.actor,0);
 assert.equal(s.read(s.options.shear.power).typeId,'minecraft:redstone_block');assert.equal(tool.damage,17);assert.equal(s.cart.inventory.slots.size,0);assert(s.rancher.records.get(id).operation);
 // Explicitly emulate the engine response in this fixture; this is NOT
 // evidence that the real dispenser/action/event route passed on BDS.
 s.animals[0].flags.add('minecraft:is_sheared');tool.damage++;const item=s.drop(s.animals[0].id,'minecraft:white_wool');s.rancher.step({id:s.actor.id},s.v,s.actor,20);assert(s.pickup(id,item));s.rancher.reconcile();
 assert.equal(s.read(s.options.shear.power).typeId,'minecraft:air');assert.equal(dispenser.inventory.getItem(0).opaque,opaque);assert.equal(dispenser.inventory.getItem(0).damage,18);assert.equal(s.cart.inventory.getItem(0).typeId,'minecraft:white_wool');assert.equal(s.rancher.records.get(id).remaining,0);
});
test('Rancher native port: real-looking fleece/tool/wool without native source event holds original pulse across reload/regrowth',()=>{
 const s=fixture('sheep');s.options.shear={dispenser:{x:1,y:64,z:4},power:{x:0,y:64,z:4}};
 const dispenser=s.block(s.options.shear.dispenser,'minecraft:dispenser',{facing_direction:5});s.blocks.set(s.key(s.options.shear.dispenser),dispenser);
 for(const p of [{x:3,y:64,z:4},{x:2,y:64,z:3},{x:2,y:64,z:5}])s.blocks.set(s.key(p),s.block(p,'minecraft:oak_fence'));
 const opaque=Symbol('unknown-tool-component'),tool={typeId:'minecraft:shears',amount:1,damage:17,opaque,getComponent(name){return name==='minecraft:durability'?{damage:this.damage}:undefined;}};dispenser.inventory.slots.set(0,tool);s.animals[0].location={x:2.5,y:64,z:4.5};s.animals[1].location={x:6,y:64,z:6};
 const id=s.register();s.rancher.order(s.player,id,'wool',1);
 s.rancher.step({id:s.actor.id},s.v,s.actor,0);const sequence=s.rancher.records.get(id).operation.sequence;
 s.animals[0].flags.add('minecraft:is_sheared');tool.damage++;
 const loose=s.dimension.spawnEntity('minecraft:item',{x:2.5,y:64,z:4.5});loose.stack={typeId:'minecraft:white_wool',amount:1,opaque:Symbol('original-native-candidate')};
 assert.throws(()=>s.rancher.step({id:s.actor.id},s.v,s.actor,20),/source\/drop proof/);assert.equal(s.read(s.options.shear.power).typeId,'minecraft:air');assert.equal(s.rancher.records.get(id).operation.sequence,sequence);assert.equal(s.rancher.records.get(id).operation.nativeShearedObserved,true);assert.equal(loose.getDynamicProperty(RANCHER.proof),undefined);
 s.reload();s.rancher.reconcile();assert.equal(s.owner(id).inventory.slots.size,0);assert.equal(s.cart.inventory.slots.size,0);assert.equal(s.rancher.records.get(id).remaining,1);assert.equal(tool.damage,18);assert.equal(dispenser.inventory.getItem(0).opaque,opaque);
 s.animals[0].flags.delete('minecraft:is_sheared');assert.throws(()=>s.rancher.step({id:s.actor.id},s.v,s.actor,40),/regrowth never/);assert.equal(s.rancher.records.get(id).operation.sequence,sequence);assert.equal(s.read(s.options.shear.power).typeId,'minecraft:air');assert(loose.isValid);assert.throws(()=>s.rancher.order(s.player,id,'wool',1),/Settle original/);
});
test('Rancher native port: loose-cell contamination refuses before real pulse/tool mutation',()=>{
 const s=fixture('sheep');s.options.shear={dispenser:{x:1,y:64,z:4},power:{x:0,y:64,z:4}};
 const dispenser=s.block(s.options.shear.dispenser,'minecraft:dispenser',{facing_direction:5});s.blocks.set(s.key(s.options.shear.dispenser),dispenser);
 for(const p of [{x:3,y:64,z:4},{x:2,y:64,z:3},{x:2,y:64,z:5}])s.blocks.set(s.key(p),s.block(p,'minecraft:oak_fence'));
 const opaque=Symbol('unknown-tool-component'),tool={typeId:'minecraft:shears',amount:1,damage:17,opaque,getComponent(name){return name==='minecraft:durability'?{damage:this.damage}:undefined;}};dispenser.inventory.slots.set(0,tool);s.animals[0].location={x:2.5,y:64,z:4.5};s.animals[1].location={x:6,y:64,z:6};
 const id=s.register();s.rancher.order(s.player,id,'wool',1);
 const loose=s.dimension.spawnEntity('minecraft:item',{x:2.5,y:64,z:4.5});loose.stack={typeId:'minecraft:white_wool',amount:1};assert.throws(()=>s.rancher.step({id:s.actor.id},s.v,s.actor,0),/contamination/);assert.equal(s.rancher.records.get(id).operation,undefined);assert.equal(tool.damage,17);assert.equal(s.read(s.options.shear.power).typeId,'minecraft:air');assert(loose.isValid);
});
test('Rancher native port: home/station/death and changed native drop identities pause rather than create substitutes',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);
 s.blocks.set(s.key(s.station),s.block(s.station,'minecraft:air'));assert.equal(s.pickup(id,item),false);assert.equal(s.owner(id).inventory.slots.size,0);
 s.blocks.set(s.key(s.station),s.block(s.station,'minecraft:hay_block'));s.animals[0].isValid=false;s.after.entityDie.emit({deadEntity:s.animals[0]});assert(!s.rancher.records.get(id).herd.animals.includes(s.animals[0].id));assert(s.rancher.records.get(id).deaths[s.animals[0].id]);
 assert(s.pickup(id,item));s.rancher.reconcile();assert.equal(s.cart.inventory.slots.size,1);assert.equal(s.rancher.records.get(id).remaining,0);
});

test('Rancher native port: original authorizer can release missing drop claims without replacement items or late credit',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);item.isValid=false;assert.throws(()=>s.rancher.step({id:s.actor.id},s.v,s.actor,0),/unloaded\/missing/);
 s.rancher.settleDrops(s.player,id);item.isValid=true;const e={entity:s.player,item,cancel:false};s.before.entityItemPickup.emit(e);assert.equal(e.cancel,false);assert.equal(s.cart.inventory.slots.size,0);assert.equal(s.rancher.records.get(id).remaining,0);s.rancher.retire(s.player,id);
});

test('Rancher UI port: original herd recovery survives removal of dead staff from the living roster',async()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item));s.cart.isValid=false;s.actor.isValid=false;s.after.entityDie.emit({deadEntity:s.actor});s.v.residents=[];
 const replacement=s.dimension.spawnEntity('minecraft:chest_minecart',{x:4,y:64,z:5}),answers=['Rancher herds / recovery after staff loss',0,2],titles=[],menus=[];
 class Form{constructor(){this.buttons=[];}title(t){titles.push(t);return this;}body(){return this;}button(label){this.buttons.push(label);return this;}async show(){menus.push([...this.buttons]);const answer=answers.shift(),selection=typeof answer==='string'?this.buttons.indexOf(answer):answer;assert(selection>=0,'Requested recovery control is present');return {canceled:false,selection};}}
 s.player.sendMessage=()=>{};const workforce={rancher:s.rancher,refreshBudget:()=>{},isDisabled:()=>false,config:()=>({enabled:true,automatic:false,quarryLicense:false})};
 const ui=createWorkforceUI({world:s.world,system:{},ActionFormData:Form,ModalFormData:Form,workforce,getVillages:()=>[s.v]});await ui.menu(s.player,s.v);assert.equal(answers.length,0);assert(menus[0].includes('Household pantries / food orders'));assert(menus[0].includes('Town Clerk ledger and shortages'));assert(titles.some(t=>t.includes('retained cargo')));s.rancher.reconcile();assert.equal(replacement.inventory.slots.size,1);assert.equal(s.rancher.records.get(id).recipient,replacement.id);
});

for(const after of [false,true])test('Rancher native port: authoritative owner journal tolerates '+(after?'after':'before')+' native property-write failure without recreating cargo',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item));
 s.setHook((name,label,isAfter)=>{if(name==='entity-journal'&&isAfter===after)throw Error('injected native journal');});s.rancher.reconcile();assert.equal(s.cart.inventory.slots.size+s.owner(id).inventory.slots.size,1);s.setHook(()=>{});s.reload().reconcile();assert.equal(s.cart.inventory.slots.size,1);assert.equal(s.owner(id).inventory.slots.size,0);assert.equal(s.rancher.records.get(id).remaining,0);
});
test('Rancher native port: stale world index cannot re-credit a completed native-owner delivery',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item));const old=s.properties.get(RANCHER.index+id);
 s.setHook((name,label,after)=>{const raw=s.owner(id).getDynamicProperty(RANCHER.journal);if(name==='journal'&&!after&&raw&&JSON.parse(raw).lastDelivery)throw Error('injected index acknowledgment');});assert.throws(()=>s.rancher.reconcile(),/injected index/);assert.equal(s.cart.inventory.slots.size,1);assert.equal(s.owner(id).inventory.slots.size,0);
 s.setHook(()=>{});s.properties.set(RANCHER.index+id,old);const actors=s.all.size;s.reload().reconcile();assert.equal(s.all.size,actors);assert.equal(s.rancher.records.get(id).remaining,0);assert.equal(s.cart.inventory.slots.size,1);s.cart.inventory.slots.clear();s.reload().reconcile();assert.equal(s.cart.inventory.slots.size,0);
});
test('Rancher native port: missing index restores metadata only from the loaded original journal and preserves actual native cargo',()=>{
 const s=fixture(),id=s.register();s.rancher.order(s.player,id,'eggs',1);const item=s.drop(s.animals[0].id);s.rancher.step({id:s.actor.id},s.v,s.actor,0);assert(s.pickup(id,item,{emitAfter:false}));const owner=s.owner(id),opaque=owner.inventory.getItem(0).opaque,count=s.all.size;
 s.properties.delete(RANCHER.index+id);owner.isValid=false;s.reload();assert.throws(s.register,/original native Rancher owner/);assert.equal(owner.inventory.slots.size,1);assert.equal(s.all.size,count);
 owner.isValid=true;s.reload().reconcile();assert.equal(s.all.size,count);assert.equal(s.cart.inventory.getItem(0).opaque,opaque);assert.equal(s.rancher.records.get(id).remaining,0);
});
test('Rancher native port: death facts recorded with an unloaded owner merge into native authority before another action',()=>{
 const s=fixture(),id=s.register(),owner=s.owner(id);owner.isValid=false;s.animals[0].isValid=false;s.after.entityDie.emit({deadEntity:s.animals[0]});s.actor.isValid=false;s.after.entityDie.emit({deadEntity:s.actor});
 owner.isValid=true;s.reload();const row=s.rancher.records.get(id);assert(!row.herd.animals.includes(s.animals[0].id));assert.equal(row.staffDied,true);assert.equal(row.remaining,0);assert.equal(row.deaths[s.animals[0].id].native,'entityDie');assert.equal(s.cart.inventory.slots.size,0);
});
test('Rancher native port: a stale active index cannot revive an actually retired native journal',()=>{
 const s=fixture(),id=s.register(),old=s.properties.get(RANCHER.index+id);s.rancher.retire(s.player,id);s.properties.set(RANCHER.index+id,old);s.reload();assert.equal(s.rancher.records.get(id).state,'retired');assert.throws(()=>s.rancher.order(s.player,id,'eggs',1),/current active/);assert.notEqual(s.register(),id);
});

test('Rancher native port: retired journal with contradictory actual private cargo cannot authorize a new generation',()=>{
 const s=fixture(),id=s.register();s.rancher.retire(s.player,id);s.owner(id).inventory.slots.set(0,{typeId:'minecraft:egg',amount:1,opaque:Symbol('unresolved original')});s.reload();const count=s.all.size;assert.throws(s.register,/contradicts actual retained cargo/);assert.equal(s.all.size,count);assert.equal(s.owner(id).inventory.slots.size,1);
});
