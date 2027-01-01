import {readFileSync} from 'node:fs';import {createHash} from 'node:crypto';
// Synthetic contracts only. Native source/tool/collector qualification is separate.
import test from 'node:test';import assert from 'node:assert/strict';
import {createBedrockClearingBackend,clearingStanding,clearingToolDamage,clearingToolAllowed,clearingOccupiedSupport} from '../packs/living_villages_bp/scripts/construction-clearing-native.js';
import {canonical,clearingFaceImage} from '../packs/living_villages_bp/scripts/construction-clearing.js';
function fixture(){
 const state={calls:0,dp:new Map()},at={x:1,y:1,z:1};
 const item=(type,damage=0)=>({typeId:type,amount:1,nameTag:type,getLore:()=>[],clone(){return item(type,this.damage);},damage,getComponent(k){if(k==='minecraft:durability'){const i=this;return {get damage(){return i.damage;},set damage(n){i.damage=n;},maxDurability:10,getDamageChance:()=>100};}}});
 const inv=()=>({isValid:true,size:3,slots:[],getItem(n){return this.slots[n];},setItem(n,i){this.slots[n]=i;},moveItem(n,k,to){to.slots[k]=this.slots[n];this.slots[n]=undefined;}});
 const pack=inv(),store=inv();pack.setItem(0,item('minecraft:diamond_pickaxe',7));
 const source={location:at,typeId:'minecraft:diamond_ore',permutation:{getAllStates:()=>({})},getComponent:()=>undefined,setType(t){this.typeId=t;}};
 const actor={id:'native-worker',isValid:true,dimension:{id:'minecraft:overworld',getBlockFromRay:()=>({block:source})},getHeadLocation:()=>({x:1,y:2,z:0}),getComponent:k=>k==='minecraft:health'?{currentValue:20}:{container:pack}};
 const world={getDynamicProperty:k=>state.dp.get(k),setDynamicProperty:(k,v)=>state.dp.set(k,v),getLootTableManager:()=>({generateLootFromBlock(){state.calls++;return [item('minecraft:diamond')];}})};
 const create=(options={})=>createBedrockClearingBackend({world,entity:()=>actor,block:()=>source,output:()=>({container:store,at}),authorize:()=>{},random:()=>0,...options});
 const order={id:'00000000-0000-4000-8000-000000000024',cursor:0,staff:actor.id},cell={at,kind:'terrain',tool:'pickaxe',before:canonical({typeId:source.typeId,states:{}})};return {state,pack,store,source,actor,create,order,cell};
}
test('Production native backend is enabled without injected authority and does not mutate before begin',()=>{const f=fixture();assert.equal(f.create().verified,true);assert.equal(f.state.calls,0);assert.equal(f.state.dp.size,0);});
test('Real API-shaped path stages once, removes once, wears original slot and moves actual stack',()=>{const f=fixture(),b=f.create(),id=b.begin(f.order,f.cell).id;assert.equal(f.source.typeId,'minecraft:diamond_ore');assert.equal(f.pack.getItem(0).damage,7);assert.equal(b.step(id).settled,true);assert.equal(f.source.typeId,'minecraft:air');assert.equal(f.pack.getItem(0).damage,8);assert.equal(f.store.getItem(0).typeId,'minecraft:diamond');assert.equal(f.state.calls,1);assert.equal(b.step(id).settled,true);assert.equal(f.state.calls,1);assert.equal(f.create().step(id).settled,false);});
test('Foreign source, absent worker and missing staged loot quarantine without overwrite or replay',()=>{for(const change of [f=>f.source.typeId='minecraft:glass',f=>f.actor.isValid=false,f=>f.pack.setItem(1,undefined)]){const f=fixture(),b=f.create(),id=b.begin(f.order,f.cell).id;change(f);assert.equal(b.step(id).settled,false);assert.equal(f.state.calls,1);assert.equal(f.pack.getItem(0).damage,7);}});
test('Full output after staging waits before removal and resumes without reroll',()=>{const f=fixture(),b=f.create(),id=b.begin(f.order,f.cell).id;for(let i=0;i<3;i++)f.store.setItem(i,{typeId:'foreign'});assert.equal(b.step(id).settled,false);assert.equal(f.source.typeId,'minecraft:diamond_ore');f.store.setItem(2,undefined);assert.equal(b.step(id).settled,true);assert.equal(f.state.calls,1);});

test('Stable native support uses actual feet and explicit full cubes without isSolid',()=>{
 const actor={location:{x:9.5,y:300,z:9.5}},target={x:8,y:300,z:8};
 let floor={typeId:'minecraft:stone',permutation:{getAllStates:()=>({})}},head={typeId:'minecraft:air'};
 const read=p=>p.x!==9||p.z!==9?undefined:p.y===299?floor:p.y===300?{typeId:'minecraft:air'}:p.y===301?head:undefined;
 assert.equal(clearingStanding(actor,read,target),true);
 assert.equal(clearingStanding(actor,read,{x:9,y:299,z:9}),false);
 for(const bad of [{typeId:'minecraft:stone_slab'},{typeId:'minecraft:sand'},{typeId:'minecraft:stone',isWaterlogged:true},{typeId:'minecraft:stone',hasInventory:true}]){
  floor=bad;assert.equal(clearingStanding(actor,read,target),false);
 }
 floor={typeId:'minecraft:dirt',states:{}};head=undefined;assert.equal(clearingStanding(actor,read,target),false);
 head={typeId:'minecraft:air'};actor.location={x:10.5,y:300,z:9.5};assert.equal(clearingStanding(actor,read,target),false);
});

test('Native tool readback retains the stack owner and reports custody-stage failures',()=>{
 const owner={typeId:'minecraft:diamond_pickaxe',getComponent:()=>({damage:8})};
 assert.equal(clearingToolDamage(owner,'Face ore settled slot 0'),8);
 assert.throws(()=>clearingToolDamage(undefined,'Face tree settled slot 1'),/Face tree settled slot 1: Missing original native tool/);
 assert.throws(()=>clearingToolDamage({getComponent:()=>({get damage(){throw Error('Failed to get property damage');}})},'Face ore custody'),/Face ore custody: Failed to get property damage/);
 assert.throws(()=>clearingToolDamage({typeId:'minecraft:diamond_axe',getComponent:()=>undefined},'Tool slot 1'),/Tool slot 1: Original tool durability component missing/);
});

test('Ordinary synchronous path completes before returning to an unlocked tick',()=>{
 const f=fixture(),b=f.create({commitImmediately:true}),id=b.begin(f.order,f.cell).id;
 assert.equal(f.source.typeId,'minecraft:air');assert.equal(f.pack.getItem(0).damage,8);
 assert.equal(f.store.getItem(0).typeId,'minecraft:diamond');assert.equal(b.step(id).settled,true);assert.equal(f.state.calls,1);
});
test('Synchronous face authorization failure quarantines without later source retry',()=>{
 const f=fixture();let calls=0;
 const b=f.create({commitImmediately:true,authorize:()=>{if(++calls>=3)throw Error('Role/order changed');}}),id=b.begin(f.order,f.cell).id;
 assert.equal(f.source.typeId,'minecraft:diamond_ore');assert.equal(f.pack.getItem(0).damage,7);
 assert.equal(b.step(id).settled,false);assert.equal(f.state.calls,1);
});
test('Native ore minimum tier is required before loot evaluation',()=>{
 const f=fixture();f.pack.getItem(0).typeId='minecraft:wooden_pickaxe';
 assert.equal(clearingToolAllowed(f.pack.getItem(0),f.cell),false);assert.throws(()=>f.create().begin(f.order,f.cell),/Supply intact real tool/);assert.equal(f.state.calls,0);assert.equal(f.state.dp.size,0);
 for(const type of ['stone','golden'])assert.equal(clearingToolAllowed({typeId:'minecraft:'+type+'_pickaxe'},f.cell),false);
 assert.equal(clearingToolAllowed({typeId:'minecraft:iron_pickaxe'},f.cell),true);
});

test('Controls native manifest pins its real controls/runtime closure separately from two-face probe',()=>{
 const manifest=JSON.parse(readFileSync('tools/bedrock/clearing-controls-native.json','utf8'));
 assert.equal(manifest.entry,'clearing-controls-native.js');assert.equal(manifest.stage,'restart');
 assert.deepEqual(manifest.cases,['clearing_controls_approved_native']);assert.deepEqual(manifest.restart_cases,['clearing_controls_reload_no_replay']);
 assert.ok(manifest.files.some(f=>f.path.endsWith('/construction-clearing-runtime.js')));
 for(const file of manifest.files)assert.equal(createHash('sha256').update(readFileSync(file.path)).digest('hex'),file.sha256,file.path);
});

test('Recognized natural leaf transient updates settle but persistent/player or species edits refuse',()=>{
 for(const edit of ['transient','persistent','species','protected']){
  const f=fixture();let states={old_leaf_type:'oak',persistent_bit:false,update_bit:false};
  f.source.typeId='minecraft:oak_leaves';f.source.permutation.getAllStates=()=>states;
  f.pack.getItem(0).typeId='minecraft:diamond_axe';f.cell.kind='tree';f.cell.tool='axe';f.cell.before=clearingFaceImage(f.source,'tree');
  const b=f.create({authorize:()=>{if(edit==='protected'&&states.update_bit)throw Error('Player placement protected');}}),id=b.begin(f.order,f.cell).id;
  states={...states,update_bit:true};if(edit==='persistent')states.persistent_bit=true;if(edit==='species')states.old_leaf_type='birch';
  assert.equal(b.step(id).settled,edit==='transient');
  if(edit!=='transient'){assert.equal(f.source.typeId,'minecraft:oak_leaves');assert.equal(f.pack.getItem(0).damage,7);}
 }
 const natural={typeId:'minecraft:oak_leaves',states:{persistent_bit:false,update_bit:false,old_leaf_type:'oak'}};
 assert.equal(clearingFaceImage(natural,'tree'),clearingFaceImage({...natural,states:{...natural.states,update_bit:true}},'tree'));
 assert.notEqual(clearingFaceImage(natural,'terrain'),clearingFaceImage({...natural,states:{...natural.states,update_bit:true}},'terrain'));
 assert.notEqual(clearingFaceImage({...natural,states:{persistent_bit:true,update_bit:false}},'tree'),clearingFaceImage({...natural,states:{persistent_bit:true,update_bit:true}},'tree'));
});

test('Every private controls departure is unique, supported by its platform and within native reach',()=>{
 const source=readFileSync('tools/bedrock/templates/clearing-controls-native.js','utf8');
 const rows=JSON.parse(source.match(/const DEPARTURES=(\[[^;]+\]);/)[1]);
 assert.equal(rows.length,8);assert.equal(new Set(rows.map(r=>canonical(r.at))).size,8);
 for(const {at,pose}of rows){assert(Math.hypot(pose.x-at.x,pose.y-at.y,pose.z-at.z)<=3.2,canonical({at,pose}));assert.equal(pose.y,300);assert(pose.x>=6&&pose.x<14&&pose.z>=7&&pose.z<15);}
 assert.deepEqual(rows.find(r=>r.at.z===12).pose,{x:8.5,y:300,z:13.5});
 assert.match(source,/DEPARTURES.every/);
});

test('Production support check protects other living occupants and fails closed without an entity query',()=>{
 const at={x:1,y:10,z:2},person={isValid:true,location:{x:1.5,y:11,z:2.5},getComponent:()=>({currentValue:20})};
 assert.equal(clearingOccupiedSupport({getEntities:()=>[person]},at),true);
 person.location.x=2.5;assert.equal(clearingOccupiedSupport({getEntities:()=>[person]},at),false);
 assert.throws(()=>clearingOccupiedSupport({},at),/Load living occupants/);
});

test('Headless controls fixture seeds only private saved review after proving unconfirmed refusal',()=>{
 const source=readFileSync('tools/bedrock/templates/clearing-controls-native.js','utf8');
 assert(source.indexOf('Unconfirmed natural source must refuse')<source.indexOf('PRIVATE SAVE INPUT ONLY'));
 assert.match(source,/preauthorized-fixture-review:/);assert.match(source,/getDynamicProperty\(stateKey\)/);
 assert.doesNotMatch(source,/nativeFactory|permit:|scriptEventReceive/);
 const production=readFileSync('packs/living_villages_bp/scripts/construction-clearing-runtime.js','utf8');
 assert.doesNotMatch(production,/preauthorized-fixture-review|nativeFactory|permit:/);
 assert.match(production,/world.getAllPlayers\(\)/);assert.match(production,/p.typeId==='minecraft:player'/);
});

test('Unconfirmed controls probe poses original worker before taking no-mutation snapshots',()=>{
 const source=readFileSync('tools/bedrock/templates/clearing-controls-native.js','utf8');
 const pose=source.indexOf('a.teleport(firstPose'),snapshot=source.indexOf('unconfirmedPack=observe(pack)'),step=source.indexOf("controls.approve(v,a.id,'miner');controls.step(v,project,plan)");
 assert(pose>=0&&pose<snapshot&&snapshot<step);assert.match(source,/clearingStanding\(a,block,firstFace.at\)/);
 assert.match(source,/reason:v.clearing.reason,pose:a.location,face:firstFace.at/);assert.match(source,/Unconfirmed order changed physical custody/);assert.match(source,/Unconfirmed order issued native custody/);
});
