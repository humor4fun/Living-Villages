// This adapter models native slot moves and inventory death drops. It does NOT
// prove retail entity schemas, native drop rules, or Android/Xbox behavior.
import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {GRAVE,GRAVE_STORAGE,graveNameLines,installGravestones} from "../packs/living_villages_bp/scripts/gravestones-runtime.js";
const META="living_villages:grave_record",PREFIX="living_villages:grave_";
const key=p=>`${p.x},${p.y},${p.z}`;
const item=(type="minecraft:diamond_sword",amount=1)=>({typeId:type,amount,nameTag:"Family heirloom",data:{damage:73,enchantments:[{id:"sharpness",level:4}],lore:["Original"],dynamic:{owner:"kid"},packed:{contents:[{id:"diamond",count:7}]}},clone(){return {...this,data:structuredClone(this.data)};}});
function setup(){
  const r={worldProps:new Map(),entities:[],players:[],drops:[],deferred:[],messages:[],handlers:{},writes:0,failWrite:0,saveWrites:0,failSave:0,unloaded:new Set(),serial:0};
  function props(o,map=new Map()){o.getDynamicProperty=k=>map.get(k);o.setDynamicProperty=(k,v)=>{if(++r.saveWrites===r.failSave)throw Error("Injected journal failure");map.set(k,v);};return o;}
  function inventory(size){const slots=new Map();return {size,getItem(i){return slots.get(i)?.clone();},setItem(i,it){if(++r.writes===r.failWrite)throw Error("Injected native write failure");if(it)slots.set(i,it.clone());else slots.delete(i);},moveItem(from,to,target){const it=this.getItem(from);if(!it)return;if(target.getItem(to))throw Error("Occupied target");if(++r.writes===r.failWrite)throw Error("Injected native move failure");target.setItem(to,it);slots.delete(from);}};}
  function dimension(id,min,max){const blocks=new Map();return {id,heightRange:{min,max},blocks,getBlock(p){
    if(r.unloaded.has(id+":"+key(p)) || r.unloadAll)return undefined;
    if(p.y<min || p.y>=max)throw Error("Out of bounds");
    const d=this;return {dimension:d,location:{...p},get typeId(){return blocks.get(key(p)) ?? (p.y<64 ? "minecraft:stone" : "minecraft:air");},get isAir(){return this.typeId==="minecraft:air";},get isSolid(){return !["minecraft:air","minecraft:lava","minecraft:water","minecraft:fire"].includes(this.typeId);},setPermutation(v){if(r.failBlock)throw Error("Injected block failure");blocks.set(key(p),v.typeId);}};
  },getEntities(q){return r.entities.filter(e=>e.isValid && !r.unloadAll && e.dimension===this && e.typeId===q.type && (!q.location || Math.hypot(e.location.x-q.location.x,e.location.y-q.location.y,e.location.z-q.location.z)<=q.maxDistance));},spawnEntity(typeId,location){
    if(r.failSpawn)throw Error("Injected spawn failure");
    const inv=inventory(54),e=props({id:"e"+r.serial++,typeId,location:{...location},dimension:this,isValid:true,guarded:true,get nameTag(){return this.label ?? "";},set nameTag(v){if(r.failLabel)throw Error("Injected label failure");this.label=v;},getComponent(){return {container:inv};},inventory:inv,teleport(p,{dimension}){this.location={...p};this.dimension=dimension;},triggerEvent(event){this.guarded=event!=="living_villages:release";},kill(){
      if(r.failKill)throw Error("Injected native kill failure");if(r.refuseKill)return false;
      assert(!this.guarded);assert.equal(world.gameRules.doMobLoot,true);assert.equal(world.gameRules.doEntityDrops,true);
      for(let i=0;i<inv.size;i++){const it=inv.getItem(i);if(it)r.drops.push({item:it,location:{...this.location},dimension:this.dimension.id});}
      this.isValid=false;return true;
    }});r.entities.push(e);return e;
  }};}
  const dims=new Map([["minecraft:overworld",dimension("minecraft:overworld",-64,320)],["minecraft:nether",dimension("minecraft:nether",0,128)],["minecraft:the_end",dimension("minecraft:the_end",0,256)]]);
  const subscribe=name=>({subscribe(fn){(r.handlers[name] ??= []).push(fn);}});
  const world=props({gameRules:{keepInventory:false,doMobLoot:false,doEntityDrops:false},getDimension:id=>dims.get(id),getAllPlayers:()=>r.players,getEntity:id=>r.unloadAll ? undefined : r.entities.find(e=>e.id===id && e.isValid),getDynamicPropertyIds:()=>[...r.worldProps.keys()].filter(k=>r.worldProps.get(k)!==undefined),getDefaultSpawnLocation:()=>({x:0,y:64,z:0}),afterEvents:{entityDie:subscribe("die"),playerSpawn:subscribe("spawn")},beforeEvents:{playerBreakBlock:subscribe("break"),playerInteractWithBlock:subscribe("interact"),explosion:subscribe("blast")}},r.worldProps);
  const system={run:fn=>r.deferred.push(fn),runInterval:()=>{}},BlockPermutation={resolve:typeId=>({typeId})};
  r.world=world;r.dims=dims;
  r.install=()=>{r.handlers={};r.service=installGravestones({world,system,BlockPermutation});r.flush();};
  r.flush=()=>{while(r.deferred.length)r.deferred.shift()();};
  r.emit=(name,event)=>{for(const fn of r.handlers[name] ?? [])fn(event);};
  r.player=(name="Alex")=>{
    const inv=inventory(36),equipment=new Map();const p=props({id:name,name,typeId:"minecraft:player",location:{x:1.5,y:64.2,z:2.5},dimension:dims.get("minecraft:overworld"),isValid:true,isOnGround:true,health:20,inventory:inv,equipment,sendMessage:m=>r.messages.push(m),getComponent(name){if(name==="minecraft:inventory")return {container:inv};if(name==="minecraft:health")return {currentValue:this.health};if(name==="minecraft:equippable")return {getEquipment:s=>equipment.get(s)?.clone(),setEquipment(s,it){if(++r.writes===r.failWrite)throw Error("Injected equipment failure");if(it)equipment.set(s,it.clone());else equipment.delete(s);return true;}};}});r.players.push(p);return p;
  };
  r.die=p=>{assert.equal(world.gameRules.keepInventory,true);p.health=0;r.emit("die",{deadEntity:p});};
  r.respawn=p=>{p.health=20;r.emit("spawn",{player:p});r.flush();};
  r.break=(rec,p)=>{const event={player:p,block:dims.get(rec.dimension).getBlock(rec.at)};r.emit("break",event);assert.equal(event.cancel,true);r.flush();};
  r.records=()=>r.service.records();r.install();return r;
}
test("Gravestones: actual death moves hotbar, inventory, all armor and offhand into a sealed native grave",()=>{
  const r=setup(),p=r.player();for(const i of [0,8,9,35])p.inventory.setItem(i,item("minecraft:shulker_box",i+1));
  for(const slot of ["Head","Chest","Legs","Feet","Offhand"])p.equipment.set(slot,item("minecraft:shield"));
  r.die(p);const [g]=r.records();assert.equal(g.phase,"ready");assert.deepEqual(g.at,{x:1,y:64,z:2});assert.equal(r.drops.length,0);
  const e=r.entities[0];for(const i of [0,8,9,35]){assert.equal(p.inventory.getItem(i),undefined);assert.deepEqual(e.inventory.getItem(i).data,item().data);}assert.equal(p.equipment.size,0);
  assert.equal(r.dims.get(g.dimension).getBlock(g.at).typeId,GRAVE);r.break(g,p);
  assert.equal(r.drops.length,9);assert(r.drops.every(d=>d.item.nameTag==="Family heirloom"));assert(r.drops.every(d=>d.item.typeId!==GRAVE));assert.equal(r.records().length,0);
  assert.equal(r.world.gameRules.doMobLoot,false);assert.equal(r.world.gameRules.doEntityDrops,false);
});
test("Gravestones: totems/ordinary damage create no grave, and empty deaths still leave a marker",()=>{
  const r=setup(),p=r.player();r.service.tick();assert.equal(r.records().length,0);r.die(p);assert.equal(r.records().length,1);r.break(r.records()[0],p);assert.equal(r.drops.length,0);
});
test("Gravestones: two players at the same location get separate graves; either player can recover them",()=>{
  const r=setup(),a=r.player("Alex"),b=r.player("Steve");a.inventory.setItem(0,item("minecraft:apple",7));b.inventory.setItem(0,item("minecraft:diamond",3));r.die(a);r.die(b);
  const [g,h]=r.records();assert.notDeepEqual(g.at,h.at);assert.deepEqual(r.entities.map(e=>e.nameTag),["Alex","Steve"]);r.break(g,b);assert.equal(r.entities[0].isValid,false);assert.equal(r.entities[1].nameTag,"Steve");r.break(h,a);assert.deepEqual(r.drops.map(d=>[d.item.typeId,d.item.amount]),[["minecraft:apple",7],["minecraft:diamond",3]]);
});
for(const dim of ["minecraft:overworld","minecraft:nether","minecraft:the_end"])test(`Gravestones: death and release work in ${dim}`,()=>{
  const r=setup(),p=r.player();p.dimension=r.dims.get(dim);p.inventory.setItem(12,item());r.die(p);const [g]=r.records();assert.equal(g.dimension,dim);r.break(g,p);assert.equal(r.drops[0].dimension,dim);
});
test("Gravestones: occupied death cell is preserved, including chests",()=>{
  const r=setup(),p=r.player(),at={x:1,y:64,z:2};p.dimension.blocks.set(key(at),"minecraft:chest");r.die(p);const [g]=r.records();assert.notDeepEqual(g.at,at);assert.equal(p.dimension.getBlock(at).typeId,"minecraft:chest");
});
test("Gravestones: void death uses saved footing, with world spawn as first-death fallback",()=>{
  const r=setup(),p=r.player();r.service.tick();p.location.y=-100;r.die(p);assert.deepEqual(r.records()[0].at,{x:1,y:64,z:2});assert.equal(r.records()[0].death.y,-100);
  const q=r.player("New");q.location.y=-100;r.die(q);assert.deepEqual(r.records()[1].at,{x:0,y:64,z:0});
});
test("Gravestones: unloaded death terrain retains items until the chunk becomes available",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.unloadAll=true;r.die(p);assert.equal(p.inventory.getItem(0).typeId,"minecraft:diamond_sword");assert.equal(r.records()[0].phase,"capturing");r.unloadAll=false;r.respawn(p);assert.equal(r.records()[0].phase,"ready");assert.equal(p.inventory.getItem(0),undefined);
});
test("Gravestones: unloaded existing carrier never causes a duplicate inventory carrier",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.failWrite=r.writes+1;r.die(p);assert.equal(r.records()[0].phase,"capturing");r.failWrite=0;r.unloadAll=true;r.install();r.respawn(p);assert.equal(r.entities.length,1);assert(p.inventory.getItem(0));r.unloadAll=false;r.service.tick();assert.equal(p.inventory.getItem(0),undefined);assert.equal(r.records()[0].phase,"ready");
});
for(const failure of ["failSpawn","failBlock"])test(`Gravestones: ${failure} leaves retained inventory safe and capture resumes`,()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r[failure]=true;r.die(p);assert(p.inventory.getItem(0));assert.equal(r.drops.length,0);r[failure]=false;r.install();r.respawn(p);assert.equal(r.records()[0].phase,"ready");r.break(r.records()[0],p);assert.equal(r.drops.length,1);
});
for(let fail=1;fail<=8;fail++)test(`Gravestones: native inventory/equipment write interruption ${fail} recovers without loss or duplication`,()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());p.equipment.set("Head",item("minecraft:diamond_helmet"));const original=[p.inventory.getItem(0),p.equipment.get("Head").clone()];r.failWrite=r.writes+fail;r.die(p);r.failWrite=0;r.install();r.respawn(p);r.service.tick();const [g]=r.records();assert.equal(g.phase,"ready");r.break(g,p);assert.equal(r.drops.length,2);for(let i=0;i<2;i++){assert.equal(r.drops[i].item.typeId,original[i].typeId);assert.equal(r.drops[i].item.nameTag,original[i].nameTag);assert.deepEqual(r.drops[i].item.data,original[i].data);}assert.equal(p.inventory.getItem(0),undefined);assert.equal(p.equipment.size,0);
});
for(let fail=1;fail<=9;fail++)test(`Gravestones: journal interruption ${fail} retains recoverable native items`,()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());p.equipment.set("Offhand",item("minecraft:shield"));r.failSave=r.saveWrites+fail;r.die(p);r.failSave=0;r.install();r.respawn(p);
  if(!r.records().length){assert(p.inventory.getItem(0));assert(p.equipment.get("Offhand"));return;}
  r.service.tick();assert.equal(r.records()[0].phase,"ready");r.break(r.records()[0],p);assert.equal(r.drops.length,2);assert(r.drops.every(d=>d.item.nameTag==="Family heirloom"));
});
test("Gravestones: equipment with no custom name regains an absent name, not the journal marker",()=>{
  const r=setup(),p=r.player(),it=item("minecraft:shield");delete it.nameTag;p.equipment.set("Offhand",it);r.die(p);r.break(r.records()[0],p);assert.equal(r.drops[0].item.nameTag,undefined);
});
test("Gravestones: new items in already-transferred source slots are not cleared on capture retry",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());p.inventory.setItem(1,item("minecraft:apple",4));r.failWrite=r.writes+3;r.die(p);p.inventory.setItem(0,item("minecraft:emerald",5));r.failWrite=0;r.respawn(p);assert.equal(p.inventory.getItem(0).typeId,"minecraft:emerald");r.break(r.records()[0],p);assert.deepEqual(r.drops.map(d=>d.item.typeId),["minecraft:diamond_sword","minecraft:apple"]);
});
test("Gravestones: full/unavailable storage and changed equipment never discard a source item",()=>{
  const r=setup(),p=r.player();p.equipment.set("Head",item("minecraft:diamond_helmet"));r.failSpawn=true;r.die(p);p.equipment.set("Head",item("minecraft:golden_helmet"));r.failSpawn=false;r.respawn(p);assert.equal(r.records()[0].phase,"capturing");assert.equal(p.equipment.get("Head").typeId,"minecraft:golden_helmet");r.break(r.records()[0],p);assert.equal(r.drops.length,0);
});
test("Gravestones: break is deferred, repeat breaks release once, and ordinary mining never creates a grave item",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const g=r.records()[0],event={player:p,block:p.dimension.getBlock(g.at)};r.emit("break",event);r.emit("break",event);assert(event.cancel);assert.equal(r.drops.length,0);r.flush();assert.equal(r.drops.length,1);assert.equal(p.dimension.getBlock(g.at).typeId,"minecraft:air");
});
for(const flag of ["failKill","refuseKill"])test(`Gravestones: ${flag} keeps the marker, restores native rules, and allows retry`,()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const g=r.records()[0];r[flag]=true;r.break(g,p);assert.equal(r.drops.length,0);assert.equal(p.dimension.getBlock(g.at).typeId,GRAVE);assert.equal(r.entities[0].guarded,true);assert.equal(r.world.gameRules.doMobLoot,false);r[flag]=false;r.service.tick();assert.equal(r.drops.length,1);assert.equal(r.records().length,0);
});
test("Gravestones: release cleanup can fail after native death without spawning items twice",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const g=r.records()[0];r.failSave=r.saveWrites+3;r.break(g,p);assert.equal(r.drops.length,1);r.failSave=0;r.service.tick();assert.equal(r.drops.length,1);assert.equal(r.records().length,0);
});
test("Gravestones: lava/void require a safe platform before items are released",()=>{
  const r=setup(),p=r.player();p.location.y=80;for(let x=-5;x<=8;x++)for(let z=-5;z<=8;z++)p.dimension.blocks.set(`${x},79,${z}`,"minecraft:lava");p.inventory.setItem(0,item());r.die(p);const g=r.records()[0];r.break(g,p);assert.equal(r.drops.length,0);assert.equal(g.phase,"ready");p.dimension.blocks.set("2,79,2","minecraft:stone");r.break(g,p);assert.equal(r.drops.length,1);assert.equal(r.drops[0].location.x,2.5);
});
test("Gravestones: missing block is restored, explosions preserve markers, and right-click only displays information",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const g=r.records()[0];p.dimension.blocks.set(key(g.at),"minecraft:air");r.service.tick();const b=p.dimension.getBlock(g.at);assert.equal(b.typeId,GRAVE);const blast={blocks:[b,p.dimension.getBlock({x:9,y:64,z:9})],getImpactedBlocks(){return this.blocks;},setImpactedBlocks(a){this.blocks=a;}};r.emit("blast",blast);assert.equal(blast.blocks.length,1);const e={block:b,player:p};r.emit("interact",e);assert(e.cancel);r.flush();assert(r.messages.some(m=>m.includes("Alex's grave")));assert.equal(r.drops.length,0);
});
test("Gravestones: carrier journal recovers a missing registry entry without serializing inventory",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item("minecraft:written_book"));r.die(p);const g=r.records()[0];const raw=r.worldProps.get(PREFIX+g.id);assert(!raw.includes("Family heirloom"));assert(!raw.includes("enchantments"));assert(!raw.includes("packed"));r.worldProps.delete(PREFIX+g.id);r.install();r.service.tick();assert.equal(r.records().length,1);r.break(r.records()[0],p);assert.equal(r.drops.length,1);assert.deepEqual(r.drops[0].item.data,item().data);
});
test("Gravestones: missing storage and unrecognized records fail closed",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const g=r.records()[0];r.entities[0].isValid=false;r.break(g,p);assert.equal(r.drops.length,0);assert.equal(p.dimension.getBlock(g.at).typeId,GRAVE);assert.equal(r.records().length,1);
  r.worldProps.set(PREFIX+"foreign","{}");r.install();r.break(g,p);assert.equal(p.dimension.getBlock(g.at).typeId,GRAVE);
});
test("Gravestones: assets seal native storage, protect against quarries, and define no collectible block loot",()=>{
  const json=name=>JSON.parse(fs.readFileSync(new URL("../"+name,import.meta.url),"utf8"));
  const b=json("packs/living_villages_bp/blocks/gravestone.json")["minecraft:block"],e=json("packs/living_villages_bp/entities/grave_inventory.json")["minecraft:entity"];
  assert.equal(b.description.menu_category,undefined);assert.equal(b.components["minecraft:destructible_by_explosion"],false);assert.deepEqual(b.components["tag:living_villages:quarry_protected"],{});assert.deepEqual(json("packs/living_villages_bp/"+b.components["minecraft:loot"]).pools,[]);
  assert.equal(e.components["minecraft:inventory"].inventory_size,54);assert.equal(e.components["minecraft:inventory"].private,false);assert.equal(e.components["minecraft:inventory"].can_be_siphoned_from,false);assert(!e.components["minecraft:interact"]);assert(!e.components["minecraft:behavior.player_ride_tamed"]);assert(e.components["minecraft:persistent"]);assert.equal(e.description.is_spawnable,false);assert.equal(e.description.is_summonable,false);assert(!e.components["minecraft:physics"].has_gravity);assert(e.component_groups["living_villages:guarded"]["minecraft:damage_sensor"]);
  assert.deepEqual(e.components["minecraft:nameable"],{always_show:true,allow_name_tag_renaming:false});assert.equal(e.components["minecraft:collision_box"].width,0);assert.equal(e.components["minecraft:physics"].has_collision,false);
  const client=json("packs/living_villages_rp/entity/grave_inventory.entity.json")["minecraft:client_entity"].description;assert.equal(client.identifier,GRAVE_STORAGE);const model=json("packs/living_villages_rp/models/entity/grave_inventory.geo.json")["minecraft:geometry"][0];assert(model.bones.every(b=>!b.cubes?.length));
});
test("Gravestones: dead-player components can be unavailable until respawn",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(5,item());const original=p.getComponent;p.getComponent=function(name){if(this.health<=0)throw Error("Dead entity component unavailable");return original.call(this,name);};r.die(p);assert.equal(r.records()[0].phase,"capturing");assert(p.inventory.getItem(5));r.install();r.respawn(p);assert.equal(r.records()[0].phase,"ready");r.break(r.records()[0],p);assert.equal(r.drops.length,1);
});
for(const stage of ["before-copy","after-copy"])test(`Gravestones: marked equipment moved into inventory ${stage} is recovered once`,()=>{
  const r=setup(),p=r.player();p.equipment.set("Head",item("minecraft:diamond_helmet"));
  // Equipment writes: mark source, copy into storage, clear equipped source.
  r.failWrite=r.writes+(stage==="before-copy" ? 2 : 3);r.die(p);r.failWrite=0;
  const marked=p.equipment.get("Head");assert(marked.nameTag.startsWith("§0LV:"));p.equipment.delete("Head");p.inventory.setItem(7,marked);p.equipment.set("Head",item("minecraft:golden_helmet"));
  r.install();r.respawn(p);assert.equal(r.records()[0].phase,"ready");assert.equal(p.inventory.getItem(7),undefined);assert.equal(p.equipment.get("Head").typeId,"minecraft:golden_helmet");r.break(r.records()[0],p);assert.equal(r.drops.length,1);assert.equal(r.drops[0].item.typeId,"minecraft:diamond_helmet");assert.equal(r.drops[0].item.nameTag,"Family heirloom");
});
test("Gravestones: unknown storage data preserves the marker and native safety rule",()=>{
  const r=setup();r.worldProps.set(PREFIX+"bad","{}");r.world.gameRules.keepInventory=false;r.install();assert.equal(r.world.gameRules.keepInventory,true);const p=r.player();p.inventory.setItem(0,item());r.die(p);assert(p.inventory.getItem(0));assert.equal(r.records().length,0);
});
test("Gravestones: 512 active records retain new inventories instead of evicting older graves",()=>{
  const r=setup();for(let i=0;i<512;i++){const id="old"+i;r.worldProps.set(PREFIX+id,JSON.stringify({schema:1,id,owner:"old",phase:"ready",at:{x:1000+i,y:64,z:0},death:{dimension:"minecraft:overworld",x:1000+i,y:64,z:0},dimension:"minecraft:overworld",entity:"unloaded-"+id}));}r.install();const p=r.player();p.inventory.setItem(0,item());r.die(p);assert.equal(r.records().length,512);assert(p.inventory.getItem(0));assert(r.messages.some(m=>m.includes("limit reached")));assert.equal(r.entities.length,0);
});
test("Gravestones: an addressable native corpse stays released until the engine removes it",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const g=r.records()[0],e=r.entities[0],kill=e.kill.bind(e);e.kill=()=>{const result=kill();e.isValid=true;return result;};r.break(g,p);assert.equal(r.drops.length,1);assert.equal(r.records()[0].phase,"released");assert.equal(p.dimension.getBlock(g.at).typeId,"minecraft:air");r.install();r.service.tick();assert.equal(r.records()[0].phase,"released");assert.equal(r.drops.length,1);e.isValid=false;r.service.tick();assert.equal(r.records().length,0);assert.equal(r.drops.length,1);
});
for(const unloaded of [false,true])test(`Gravestones: native world-spawn height sentinel resolves from loaded terrain (unloaded=${unloaded})`,()=>{
  const r=setup(),p=r.player();r.world.getDefaultSpawnLocation=()=>({x:11,y:32767,z:12});const d=r.dims.get("minecraft:overworld");d.getTopmostBlock=({x,z})=>r.unloadAll ? undefined : d.getBlock({x,y:63,z});p.location.y=-100;p.inventory.setItem(0,item());r.unloadAll=unloaded;r.die(p);
  if(unloaded){assert.equal(r.records()[0].phase,"capturing");assert(p.inventory.getItem(0));assert.equal(r.entities.length,0);r.unloadAll=false;r.install();r.respawn(p);}
  const [g]=r.records();assert.equal(g.phase,"ready");assert.deepEqual(g.at,{x:11,y:64,z:12});r.break(g,p);assert.equal(r.drops.length,1);
});
test("Gravestones: visible names are plain, bounded Unicode lines without changing the recorded owner",()=>{
  for(const [name,lines] of [["§aAlex§r",["Alex"]],["1234567890123456",["12345678","90123456"]],["12345678901234567",["12345678","9012345…"]],["§k\n\u202e\u0000",["Player"]],["😀".repeat(17),["😀".repeat(8),"😀".repeat(7)+"…"]]]){
    assert.deepEqual(graveNameLines(name),lines);
    const r=setup(),p=r.player(name);r.die(p);assert.equal(r.records()[0].name,name);assert.equal(r.entities[0].nameTag,lines.join("\n"));assert.equal(r.messages.filter(m=>m.includes("'s grave")).length,0);
  }
});
test("Gravestones: old schema-1 carrier and registry migrate labels after unload/restart without new custody",()=>{
  const r=setup(),p=r.player("§bRecordedOwner");p.inventory.setItem(0,item());r.die(p);const e=r.entities[0],g=r.records()[0];e.nameTag="";p.name="RenamedNow";
  r.unloadAll=true;r.install();r.service.tick();assert.equal(r.entities.length,1);assert.equal(e.nameTag,"");r.unloadAll=false;r.service.tick();assert.equal(e.nameTag,"Recorded\nOwner");assert.equal(r.records()[0].name,"§bRecordedOwner");
  // Recover from the existing carrier journal too, with no new label entity.
  r.worldProps.delete(PREFIX+g.id);e.nameTag="";r.install();r.service.tick();assert.equal(e.nameTag,"Recorded\nOwner");assert.equal(r.entities.length,1);r.break(r.records()[0],p);assert.equal(r.drops.length,1);assert.equal(e.isValid,false);
});
test("Gravestones: interrupted native nameTag writes retry independently without orphan helpers or duplicate items",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.failLabel=true;r.die(p);const g=r.records()[0],e=r.entities[0];assert.equal(g.phase,"ready");assert.equal(e.nameTag,"");assert.equal(p.inventory.getItem(0),undefined);
  r.failLabel=false;r.install();r.service.tick();assert.equal(e.nameTag,"Alex");assert.equal(r.entities.length,1);r.break(r.records()[0],p);assert.equal(r.drops.length,1);assert.deepEqual(r.drops[0].item.data,item().data);assert.equal(r.entities.filter(e=>e.isValid).length,0);
});
test("Gravestones: missing/obstructed marker hides its label, restored marker and explosion retain identity",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const g=r.records()[0],e=r.entities[0];p.dimension.blocks.set(key(g.at),"minecraft:chest");r.service.tick();assert.equal(e.nameTag,"");assert(e.inventory.getItem(0));
  p.dimension.blocks.set(key(g.at),"minecraft:air");r.service.tick();assert.equal(e.nameTag,"Alex");const blast={blocks:[p.dimension.getBlock(g.at)],getImpactedBlocks(){return this.blocks;},setImpactedBlocks(a){this.blocks=a;}};r.emit("blast",blast);assert.equal(blast.blocks.length,0);assert.equal(e.nameTag,"Alex");r.break(g,p);r.service.tick();assert.equal(r.drops.length,1);assert.equal(r.entities.filter(e=>e.isValid).length,0);assert(!r.drops.some(d=>d.item.typeId===GRAVE));
});
test("Gravestones: native corpse label is cleared even when cleanup is interrupted",()=>{
  const r=setup(),p=r.player();p.inventory.setItem(0,item());r.die(p);const e=r.entities[0],kill=e.kill.bind(e);e.kill=()=>{const out=kill();e.isValid=true;return out;};r.failLabel=true;r.break(r.records()[0],p);assert.equal(r.drops.length,1);r.failLabel=false;r.install();r.service.tick();assert.equal(e.nameTag,"");assert.equal(r.drops.length,1);assert.equal(r.entities.length,1);
});
test("Gravestones: displaced carrier is anchored to its own marker without touching adjacent custody",()=>{
  const r=setup(),a=r.player("Alex"),b=r.player("Steve");a.inventory.setItem(0,item());b.inventory.setItem(0,item("minecraft:apple",3));r.die(a);r.die(b);const [g,h]=r.records(),[e,f]=r.entities;
  e.teleport({x:h.at.x+.5,y:h.at.y+.1,z:h.at.z+.5},{dimension:f.dimension});r.service.tick();assert.deepEqual(e.location,{x:g.at.x+.5,y:g.at.y+.1,z:g.at.z+.5});assert.equal(e.nameTag,"Alex");assert.equal(f.nameTag,"Steve");r.break(g,a);r.break(h,b);assert.equal(r.drops.length,2);assert.equal(r.entities.length,2);
});
