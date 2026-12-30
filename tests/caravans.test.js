import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {createCaravans} from "../packs/living_villages_bp/scripts/caravans-runtime.js";
import {CARAVAN,CREW,PACK,GUIDE,ROSTER,chestCount,cargoSlot,cargoTotals,routePath,validateCaravan,aggressorTag} from "../packs/living_villages_bp/scripts/caravans.js";
import {GRAVE_STORAGE} from "../packs/living_villages_bp/scripts/gravestones-runtime.js";
import {createNetworks} from "../packs/living_villages_bp/scripts/networks.js";
import {createVillage,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {roadId,roadPoints} from "../packs/living_villages_bp/scripts/roads.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {resetRuntime,world,system,ItemStack,BlockPermutation,SignSide,permutation} from "./fixtures.mjs";
const key=p=>`${p.x},${p.y},${p.z}`;
function setup({length=80,sourceFaction="friendly",targetFaction="pillager",start=true,id="test_convoy",bags}={}){
 const r=resetRuntime();r.absoluteTime=100000;
 const villages=[0,length].map((x,i)=>({...createVillage({x,y:64,z:0}),initialized:true,initialTarget:0,faction:i ? targetFaction : sourceFaction,palette:{...PALETTES.plains},completed:Array.from({length:4},()=>({id:"cottage"}))}));
 const routes=new Map(),roads={init(){},get:id=>routes.get(id),all:()=>[...routes.values()],isDisabled:()=>false,protectedAt:p=>p.x>=0 && p.x<=length && Math.abs(p.z)<=1,ensure(a,b){const id=roadId(a.id,b.id);if(!routes.has(id))routes.set(id,{id,from:a.id,to:b.id,ready:true,dirty:false,pending:null,palette:{...PALETTES.plains},start:{x:a.center.x,y:64,z:0},path:(b.center.x>a.center.x ? "E" : "K").repeat(Math.abs(b.center.x-a.center.x))});return routes.get(id);}};
 const route=roads.ensure(villages[0],villages[1]);let saves=0;
 const build=()=>createCaravans({world,system,ItemStack,BlockPermutation,SignSide,getVillages:()=>villages,roads,save(){saves++;if(r.failVillageSave)throw Error("Injected destination save failure");r.villageSnapshot=structuredClone(villages);},sourcePalette:()=>({palette:PALETTES.taiga})});
 let api=build();api.init();
 const spec={id,origin:villages[0].id,target:villages[1].id,legs:[route.id],now:r.absoluteTime,supply:true};
 if(start){assert(api.request(spec));if(bags){const g=api.records()[0];g.bags=Array.from({length:bags},()=>({filled:0,published:false}));world.setDynamicProperty("living_villages:convoy_"+g.id,JSON.stringify(g));}api.tick();}
 const reload=()=>{r.handlers={};api=build();api.init();return api;};
 const follow=()=>{for(const g of api.records()){if(g.phase!=="travelling")continue;const points=routePath(g.legs.map(id=>roads.get(id)),g.origin);for(let i=0;i<g.members.length;i++){const m=g.members[i],e=r.entities.find(e=>e.id===m.entity && e.isValid);if(e){const p=points[Math.max(0,g.cursor-i)];e.location={x:p.x+.5,y:p.y,z:p.z+.5};}}}};
 const tick=({move=false,advance=20}={})=>{r.absoluteTime+=advance;if(move)follow();api.tick();};
 const arrive=()=>{for(let i=0;i<200 && !["delivered","lost"].includes(api.status(id));i++)tick({move:true});assert.equal(api.status(id),"delivered");};
 const die=index=>{const g=api.records()[0],e=r.entities.find(e=>e.id===g.members[index].entity);r.entityDie({deadEntity:e});e.isValid=false;};
 const chests=()=>[...r.blocks].filter(([,b])=>b.typeId==="minecraft:chest").map(([k])=>{const [x,y,z]=k.split(",").map(Number);return {at:{x,y,z},inv:r.dimension.getBlock({x,y,z}).getComponent("minecraft:inventory").container};});
 return {r,villages,route,roads,routes,spec,get api(){return api;},reload,tick,arrive,die,chests,get saves(){return saves;}};
}
test("Caravans: depart with two workers/traders/guards/professionals/llamas and every chest slot occupied",()=>{
 const s=setup({bags:5}),g=s.api.records()[0];assert.equal(g.phase,"travelling");assert.deepEqual(g.members.map(m=>m.role),ROSTER);assert.equal(s.r.entities.filter(e=>e.typeId===CREW).length,8);assert.equal(s.r.entities.filter(e=>e.typeId===PACK).length,2);assert.equal(s.r.entities.filter(e=>e.typeId===GUIDE).length,1);
 for(const bag of g.bags){const inv=s.r.entities.find(e=>e.id===bag.entity).inventory;for(let i=0;i<27;i++){const it=inv.getItem(i);assert(it);assert(it.amount>=1 && it.amount<=8);}}
 const animals=g.members.slice(8).map(m=>s.r.entities.find(e=>e.id===m.entity));assert.deepEqual(animals.map(e=>e.properties["living_villages:chests"]),[3,2]);assert.equal(s.saves,0);
});
test("Caravans: one through five chests, deterministic local exports and recipe validation",()=>{
 assert.deepEqual(new Set(Array.from({length:5},(_,i)=>chestCount(i))),new Set([1,2,3,4,5]));const s=setup(),g=s.api.records()[0];assert.equal(cargoSlot(g,0,0).type,cargoSlot(g,0,0).type);assert(g.pool.includes("minecraft:oak_log"));assert.throws(()=>cargoSlot({...g,version:99},0,0));assert.throws(()=>validateCaravan({...g,channel:4}));assert.throws(()=>validateCaravan({...g,bags:[]}));assert.throws(()=>validateCaravan({...g,members:[]}));
});
test("Caravans: native walkers follow the road; script teleports only guides and sealed cargo",()=>{
 const s=setup(),g=s.api.records()[0];for(const m of g.members)s.r.entities.find(e=>e.id===m.entity).teleport=()=>{throw Error("Actor must walk natively");};const cursor=g.cursor;s.tick({move:true});assert(g.cursor>cursor);assert.equal(s.saves,0);s.arrive();assert.equal(s.saves,1);assert.equal(g.cleaned,true);assert.equal(s.chests().length,0);
});
test("Caravans: cross-faction delivery credits the actual resource manifest once without making an alliance",()=>{
 const s=setup({bags:5}),g=s.api.records()[0],expected=cargoTotals(g);s.arrive();assert.deepEqual(s.villages[1].donations,expected);assert.equal(s.villages[1].faction,"pillager");assert.equal(s.villages[0].faction,"friendly");s.reload();s.tick();assert.deepEqual(s.villages[1].donations,expected);assert(s.api.ack(g.id));assert.equal(s.api.records().length,0);
});
test("Caravans: departure from pillager territory uses the raider livery",()=>{
 const s=setup({sourceFaction:"pillager",targetFaction:"friendly"}),g=s.api.records()[0];assert(g.raider);assert(g.members.every(m=>s.r.entities.find(e=>e.id===m.entity).properties["living_villages:raider"]));
});
test("Caravans: dirty, obstructed and unloaded routes pause movement and never grant supplies",()=>{
 const s=setup(),g=s.api.records()[0],before=g.cursor;s.route.dirty=true;s.tick();assert.equal(g.cursor,before);s.route.dirty=false;s.r.unloaded=new Set([key(g.at)]);s.tick({move:true});assert.equal(g.cursor,before);s.r.unloaded.clear();s.r.dimension.getBlock(g.at).setType("minecraft:chest");s.tick({move:true});assert.equal(g.cursor,before);assert.deepEqual(s.villages[1].donations,{});s.r.dimension.getBlock(g.at).setType("minecraft:air");s.tick({move:true});assert(g.cursor>before);
});
test("Caravans: unloaded actors and cargo never respawn or duplicate after reloading scripts",()=>{
 const s=setup(),g=s.api.records()[0],count=s.r.entities.length,at=g.cursor;s.r.unloadedEntities=new Set([g.members[8].entity]);s.reload();s.tick({move:true});assert.equal(s.api.records()[0].cursor,at);assert.equal(s.r.entities.length,count);s.r.unloadedEntities.clear();s.tick({move:true});assert(s.api.records()[0].cursor>at);
});
test("Caravans: a pack-animal death disbands into full roadside chests with a lit sign marker",()=>{
 const s=setup({bags:5}),g=s.api.records()[0],manifest=cargoTotals(g);s.die(8);assert.equal(g.phase,"wreck");for(let i=0;i<10 && g.phase==="wreck";i++)s.tick();assert.equal(g.phase,"lost");assert.equal(s.chests().length,5);for(const c of s.chests()){assert(!s.roads.protectedAt(c.at));for(let i=0;i<27;i++)assert(c.inv.getItem(i));}assert(g.marker);assert.equal(s.r.dimension.getBlock({...g.marker.post,y:g.marker.post.y+1}).typeId,"minecraft:lantern");assert(s.r.signs.get(key(g.marker.sign)).getText().includes("Fallen caravan"));assert.deepEqual(s.villages[1].donations,{});assert(Object.values(manifest).some(n=>n>0));
});
test("Caravans: one casualty does not disband, two defeated guards do",()=>{
 const s=setup();s.die(0);assert.equal(s.api.records()[0].phase,"travelling");s.die(4);assert.equal(s.api.records()[0].phase,"travelling");s.die(5);assert.equal(s.api.records()[0].phase,"wreck");
});
test("Caravans: four human losses disband even when one guard survives",()=>{const s=setup();for(const i of [0,1,2,3])s.die(i);assert.equal(s.api.records()[0].phase,"wreck");});
test("Caravans: attacking a worker marks only that attacker for the convoy guards; expiry clears it",()=>{
 const s=setup(),g=s.api.records()[0],attacker=s.r.dimension.spawnEntity("minecraft:zombie",{x:2,y:64,z:2}),worker=s.r.entities.find(e=>e.id===g.members[0].entity);s.r.entityHurt({hurtEntity:worker,damageSource:{damagingEntity:attacker}});assert(attacker.tags.has(aggressorTag(g.channel)));s.tick({advance:1201});assert(!attacker.tags.has(aggressorTag(g.channel)));
});
test("Caravans: wrecks preserve existing chests and wait at a bridge until roadside ground loads",()=>{
 const s=setup({bags:5}),g=s.api.records()[0];s.r.terrain=p=>Math.abs(p.z)>1 ? "minecraft:air" : p.y<64 ? "minecraft:stone" : "minecraft:air";s.die(8);s.tick();assert.equal(g.phase,"wreck");assert.equal(s.chests().length,0);assert(g.bags.every(b=>s.r.entities.find(e=>e.id===b.entity).inventory.getItem(0)));s.r.terrain=undefined;const existing={x:16,y:64,z:-3};s.r.dimension.getBlock(existing).setType("minecraft:chest");const inv=s.r.dimension.getBlock(existing).getComponent("minecraft:inventory").container;inv.setItem(0,new ItemStack("minecraft:diamond",9));for(let i=0;i<20 && g.phase==="wreck";i++)s.tick();assert.equal(g.phase,"lost");assert.equal(inv.getItem(0).amount,9);assert(!g.bags.some(b=>key(b.spot)===key(existing)));
});
test("Caravans: a failed native cargo move retries without a loot refill",()=>{
 const s=setup({bags:2});s.die(8);s.r.failTransfer=true;s.tick();let g=s.api.records()[0];assert.equal(g.phase,"wreck");const bag=g.bags[0];assert.equal(bag.placed,true);const c=s.chests()[0];assert.equal(c.inv.getItem(0),undefined);s.r.failTransfer=false;s.reload();s.tick();g=s.api.records()[0];assert.equal(g.phase,"lost");const chest=s.chests()[0];const initial=chest.inv.getItem(0).amount;chest.inv.setItem(0,undefined);s.reload();s.tick();assert.equal(chest.inv.getItem(0),undefined);assert(initial>0);
});
for(const slot of [1,8,27,28,54])test(`Caravans: loading write failure ${slot} recovers the same manifest once`,()=>{
 const s=setup({start:false});s.r.failContainerAt=slot;assert(s.api.request(s.spec));s.tick();s.r.failContainerAt=-1;s.reload();s.tick();const g=s.api.records()[0];assert.equal(g.phase,"travelling");for(let b=0;b<g.bags.length;b++){const inv=s.r.entities.find(e=>e.id===g.bags[b].entity).inventory;for(let i=0;i<27;i++){const expected=cargoSlot(g,b,i),actual=inv.getItem(i);assert.equal(actual.typeId,expected.type);assert.equal(actual.amount,expected.amount);}}assert.equal(s.r.entities.filter(e=>e.typeId===GRAVE_STORAGE).length,g.bags.length);
});
test("Caravans: destination save failure keeps cargo sealed and retries without double credit",()=>{
 const s=setup(),g=s.api.records()[0],expected=cargoTotals(g);s.r.failVillageSave=true;for(let i=0;i<80 && g.phase!=="delivering";i++)s.tick({move:true});assert.equal(g.phase,"delivering");assert.deepEqual(s.villages[1].donations,expected);assert(g.bags.every(b=>s.r.entities.find(e=>e.id===b.entity).isValid));s.r.failVillageSave=false;s.reload();s.tick();assert.deepEqual(s.villages[1].donations,expected);assert.equal(s.api.status(g.id),"delivered");
});
test("Caravans: attacks after arrival commit cannot also create wreck loot",()=>{
 const s=setup(),g=s.api.records()[0];s.r.failVillageSave=true;for(let i=0;i<80 && g.phase!=="delivering";i++)s.tick({move:true});s.die(8);assert.equal(g.phase,"delivering");s.r.failVillageSave=false;s.tick();assert.equal(g.phase,"delivered");assert.equal(s.chests().length,0);
});
test("Caravans: early formation deaths still salvage complete paid-for cargo",()=>{
 const s=setup({start:false});s.api.request(s.spec);s.r.failSpawnAt=3;s.tick();assert.equal(s.api.records()[0].phase,"forming");s.r.failSpawnAt=-1;s.die(0);for(let i=0;i<10 && s.api.status(s.spec.id)==="wreck";i++)s.tick();assert.equal(s.api.status(s.spec.id),"lost");for(const c of s.chests())for(let i=0;i<27;i++)assert(c.inv.getItem(i));
});
test("Caravans: pending wreck chest cannot be mined until native transfer completes",()=>{
 const s=setup();s.die(8);s.r.failTransfer=true;s.tick();const g=s.api.records()[0],event={block:s.r.dimension.getBlock(g.bags[0].spot),player:s.r.player()};s.r.treeBefore(event);assert(event.cancel);s.r.failTransfer=false;s.tick();const open={block:s.r.dimension.getBlock(g.bags[0].spot),player:s.r.player("Other")};s.r.treeBefore(open);assert(!open.cancel);
});
test("Caravans: trade plans choose both factions, obey development gates, and cap active crews",()=>{
 const s=setup({start:false});const c={...createVillage({x:160,y:64,z:0}),initialized:true,completed:Array.from({length:4},()=>({})),palette:PALETTES.plains};s.villages.push(c);const needed=s.api.plan(s.r.absoluteTime);assert(needed.includes(s.route.id));assert(needed.length>=2);for(const road of s.roads.all())assert([road.from,road.to].some(id=>s.villages.find(v=>v.id===id)?.faction==="pillager") || road.from!==road.to);
 for(let i=0;i<8;i++)s.tick();assert(s.api.records().filter(g=>!g.cleaned).length<=CARAVAN.maxActive);
 const n=setup({start:false});n.villages[0].completed=[];n.villages[1].completed=[];assert.deepEqual(n.api.plan(n.r.absoluteTime),[]);n.tick();assert.equal(n.api.records().length,0);
});
test("Caravans: commercial routes alternate direction and cannot mint another load before cooldown",()=>{
 const s=setup({start:false});s.tick();let g=s.api.records()[0];assert(g);const first=g.origin,seed=g.seed;for(let i=0;i<100 && s.api.records().length;i++)s.tick({move:true});assert.equal(s.api.records().length,0);s.tick();assert.equal(s.api.records().length,0);s.tick({advance:CARAVAN.interval});g=s.api.records()[0];assert(g);assert.notEqual(g.origin,first);assert.notEqual(g.seed,seed);
});
test("Caravans: reversed and chained road paths preserve corners and reject disconnected/dirty legs",()=>{
 const s=setup({start:false}),p=routePath([s.route],s.villages[1].id);assert.equal(p[0].x,80);assert.equal(p.at(-1).x,0);assert.equal(routePath([{...s.route,dirty:true}],s.villages[0].id),undefined);const next={...s.route,from:s.villages[1].id,to:"120_0",start:{x:84,y:64,z:0},path:"E".repeat(36)};const chain=routePath([s.route,next],s.villages[0].id);assert.equal(chain.at(-1).x,120);assert(chain.some(p=>p.x===82));
});
test("Caravans: corrupt saved records pause without erasing inventories or old saves",()=>{
 const s=setup(),g=s.api.records()[0],cargo=s.r.entities.find(e=>e.id===g.bags[0].entity);world.setDynamicProperty("living_villages:convoy_bad","{}");s.reload();assert(s.api.isDisabled());s.tick();assert(cargo.inventory.getItem(0));assert(world.getDynamicProperty("living_villages:convoy_"+g.id));
});
test("Caravans: saved receipt validation preserves older village schemas and rejects corrupt acknowledgements",()=>{
 const v=createVillage({x:0,y:64,z:0});v.caravanReceived={abc_123:7};assert.deepEqual(parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0].caravanReceived,{abc_123:7});v.caravanReceived.abc_123=-1;assert.throws(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})));
});
test("Caravans: assets use neutral native families, distinct professions, retaliation-only guards and chest-count models",()=>{
 const json=name=>JSON.parse(fs.readFileSync(new URL("../"+name,import.meta.url),"utf8")),crew=json("packs/living_villages_bp/entities/caravan_crew.json")["minecraft:entity"],pack=json("packs/living_villages_bp/entities/caravan_llama.json")["minecraft:entity"];
 for(const entity of [crew,pack]){assert(!entity.components["minecraft:type_family"].family.includes("villager"));assert(!entity.components["minecraft:type_family"].family.includes("illager"));assert(entity.components["minecraft:persistent"]);}
 for(let c=0;c<4;c++)for(let i=0;i<8;i++){const group=crew.component_groups[`living_villages:route_${c}_${i}`];assert.equal(crew.component_groups[`living_villages:follow_${c}_${i}`]["minecraft:behavior.follow_mob"].filters.value,i ? `living_villages_caravan_${c}_${i-1}` : `living_villages_caravan_guide_${c}`);if(ROSTER[i]==="guard")assert(group["minecraft:behavior.nearest_attackable_target"].entity_types[0].filters.all_of.some(f=>f.value===aggressorTag(c)));else assert(!group["minecraft:behavior.nearest_attackable_target"]);}
 assert(crew.component_groups["living_villages:route_0_2"]["minecraft:economy_trade_table"]);assert.notEqual(crew.component_groups["living_villages:route_0_6"]["minecraft:variant"].value,crew.component_groups["living_villages:route_0_7"]["minecraft:variant"].value);assert.equal(pack.description.properties["living_villages:chests"].range[1],3);
 const model=json("packs/living_villages_rp/models/entity/caravan_cargo.geo.json")["minecraft:geometry"][0];assert.equal(model.bones.length,3);
});
function supplySetup(){const s=setup({start:false,targetFaction:"friendly"});s.villages[0].completed=Array.from({length:64},()=>({id:"cottage"}));s.r.absoluteTime=0;
 const create=()=>createNetworks({world,getVillages:()=>s.villages,roads:s.roads,transport:s.api});let network=create();network.init();network.tick(0);
 return {...s,get api(){return s.api;},network,reloadNetwork(){network=create();network.init();this.network=network;return network;},send(){s.r.absoluteTime=12000;network.tick(12000);return s.api.records()[0];},arriveCargo(){for(let i=0;i<150 && !s.api.records().some(g=>g.phase==="delivered");i++)s.tick({move:true});assert(s.api.records().some(g=>g.phase==="delivered"));}};
}
test("Caravan supplies: full donors reserve their production and actual arrival replaces instant grants",()=>{
 const s=supplySetup(),g=s.send();assert(g.supply);assert.equal(s.network.records()[0].bank,0);assert(s.network.records()[0].shipment);assert.deepEqual(s.network.records()[0].grants,{});assert.deepEqual(s.villages[1].donations,{});const expected=cargoTotals(g);s.arriveCargo();assert.deepEqual(s.villages[1].donations,expected);s.network.tick(s.r.absoluteTime);assert.equal(s.api.status(g.id),undefined);assert.equal(s.network.records()[0].shipment,null);assert.equal(s.network.records()[0].retiredShipment,null);
});
test("Caravan supplies: saved legacy credits remain claimable after transport is enabled",()=>{
 const s=supplySetup(),source=s.network.records()[0];source.grants[s.villages[1].id]=1800;world.setDynamicProperty("living_villages:supply_"+source.id,JSON.stringify(source));assert.deepEqual(s.network.getSupport(s.villages[1]),[{origin:source.id,total:1800}]);
});
test("Caravan supplies: source debit failure creates no cargo, then retries one paid shipment",()=>{
 const s=supplySetup(),set=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(k,v)=>{if(fail && k.startsWith("living_villages:supply_") && JSON.parse(v).shipment){fail=false;throw Error("Injected source debit failure");}set(k,v);};
 try{assert.throws(()=>s.send());assert.equal(s.api.records().length,0);s.network.tick(12000);assert.equal(s.api.records().length,1);assert.equal(s.network.records()[0].bank,0);assert.equal(s.network.records()[0].shipmentCounter,1);}finally{world.setDynamicProperty=set;}
});
test("Caravan supplies: a failed convoy publication resumes the durable request without charging twice",()=>{
 const s=supplySetup(),set=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(k,v)=>{if(fail && k.startsWith("living_villages:convoy_")){fail=false;throw Error("Injected caravan publication failure");}set(k,v);};
 try{assert.throws(()=>s.send());assert.equal(s.network.records()[0].bank,0);assert.equal(s.api.records().length,0);s.api.tick();assert.equal(s.api.records().length,1);s.network.tick(12000);assert.equal(s.network.records()[0].bank,0);assert.equal(s.network.records()[0].shipmentCounter,1);}finally{world.setDynamicProperty=set;}
});
test("Caravan supplies: failed reservation retirement cannot delete the delivery evidence",()=>{
 const s=supplySetup(),g=s.send();s.arriveCargo();const set=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(k,v)=>{if(fail && k.startsWith("living_villages:supply_") && JSON.parse(v).retiredShipment){fail=false;throw Error("Injected reservation retirement failure");}set(k,v);};
 try{assert.throws(()=>s.network.tick(s.r.absoluteTime));assert.equal(s.api.status(g.id),"delivered");s.reloadNetwork().tick(s.r.absoluteTime);assert.equal(s.api.status(g.id),undefined);assert.equal(s.network.records()[0].shipmentCounter,1);}finally{world.setDynamicProperty=set;}
});
test("Caravan supplies: cleanup failure after delivery deletion never resends the old shipment",()=>{
 const s=supplySetup(),g=s.send();s.arriveCargo();const donations={...s.villages[1].donations},ack=s.api.ack;let fail=true;s.api.ack=id=>{const result=ack(id);if(fail){fail=false;throw Error("Injected post-ack failure");}return result;};
 assert.throws(()=>s.network.tick(s.r.absoluteTime));assert.equal(s.api.status(g.id),undefined);assert.equal(s.network.records()[0].shipment,null);assert.equal(s.network.records()[0].retiredShipment,g.id);s.reloadNetwork().tick(s.r.absoluteTime);assert.equal(s.network.records()[0].retiredShipment,null);assert.equal(s.network.records()[0].shipmentCounter,1);assert.deepEqual(s.villages[1].donations,donations);assert.equal(s.api.records().length,0);
});
test("Caravan supplies: full relays produce a connected multi-road itinerary to the next growing settlement",()=>{
 const s=setup({start:false,targetFaction:"friendly"});for(const v of s.villages)v.completed=Array.from({length:64},()=>({}));const c={...createVillage({x:160,y:64,z:0}),initialized:true,completed:[],palette:PALETTES.plains};s.villages.push(c);s.r.absoluteTime=0;
 const source={version:1,id:s.villages[0].id,target:s.villages[1].id,road:s.route.id,lastTick:0,bank:6000,fraction:0,grants:{},forwardReceived:{}};world.setDynamicProperty("living_villages:supply_"+source.id,JSON.stringify(source));const n=createNetworks({world,getVillages:()=>s.villages,roads:s.roads,transport:s.api});n.init();n.tick(0);const g=s.api.records()[0];assert.equal(g.target,c.id);assert.equal(g.legs.length,2);for(let i=0;i<150 && g.phase!=="delivered";i++)s.tick({move:true});assert.equal(g.phase,"delivered");assert(Object.values(c.donations).some(n=>n>0));assert.deepEqual(s.villages[1].donations,{});
});
test("Caravans: departures wait for loaded origin terrain without occupying every fleet slot",()=>{
 const s=setup({start:false});s.r.unloaded=new Set(["0,64,0"]);assert.equal(s.api.request(s.spec),false);s.tick();assert.equal(s.api.records().length,0);s.r.unloaded.clear();assert(s.api.request(s.spec));s.tick();assert.equal(s.api.records()[0].phase,"travelling");
});
test("Caravans: named cargo keeps native item data through a wreck transfer",()=>{
 const s=setup(),g=s.api.records()[0],e=s.r.entities.find(e=>e.id===g.bags[0].entity),item=e.inventory.getItem(0);item.nameTag="Town Reserve";item.lore=["Keep this provenance"];item.enchantments=[{id:"unbreaking",level:2}];e.inventory.setItem(0,item);s.die(8);s.tick();const chest=s.chests().find(c=>key(c.at)===key(g.bags[0].spot));const actual=chest.inv.getItem(0);assert.equal(actual.nameTag,item.nameTag);assert.deepEqual(actual.lore,item.lore);assert.deepEqual(actual.enchantments,item.enchantments);
});
test("Caravans: a placed-chest checkpoint failure adopts only its empty reserved chest",()=>{
 const s=setup(),g=s.api.records()[0];s.die(8);const set=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(k,v)=>{if(fail && k.startsWith("living_villages:convoy_") && JSON.parse(v).bags[0].placed){fail=false;throw Error("Injected chest placement checkpoint failure");}set(k,v);};
 try{s.tick();assert.equal(s.chests().length,1);s.reload();for(let i=0;i<10 && s.api.status(g.id)==="wreck";i++)s.tick();assert.equal(s.api.status(g.id),"lost");for(const c of s.chests())for(let i=0;i<27;i++)assert(c.inv.getItem(i));}finally{world.setDynamicProperty=set;}
});
test("Caravans: delivery cleanup resumes after a native removal succeeded but its journal write failed",()=>{
 const s=setup(),g=s.api.records()[0],set=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(k,v)=>{if(fail && k.startsWith("living_villages:convoy_") && JSON.parse(v).phase==="delivering" && JSON.parse(v).bags.some(b=>b.removed)){fail=false;throw Error("Injected removal acknowledgement failure");}set(k,v);};
 try{for(let i=0;i<100 && fail;i++)s.tick({move:true});assert.equal(fail,false);const expected={...s.villages[1].donations};s.reload();for(let i=0;i<5 && s.api.status(g.id)!=="delivered";i++)s.tick();assert.equal(s.api.status(g.id),"delivered");assert.deepEqual(s.villages[1].donations,expected);}finally{world.setDynamicProperty=set;}
});
for(const failure of [1,2,3,8,15,25,40,55,80])test(`Caravans: publication interruption ${failure} preserves one native cargo manifest`,()=>{
 const s=setup({start:false}),set=world.setDynamicProperty;let n=0,failed=false;world.setDynamicProperty=(k,v)=>{if((k.startsWith("living_villages:convoy_") || k.startsWith("living_villages:commerce_")) && ++n===failure){failed=true;throw Error("Injected caravan journal failure");}set(k,v);};
 try{try{s.api.request(s.spec);s.tick();}catch{}s.reload();s.api.request(s.spec);for(let i=0;i<4 && s.api.status(s.spec.id)!=="travelling";i++)s.tick();const g=s.api.records().find(g=>g.id===s.spec.id);assert.equal(g.phase,"travelling");const actual={};for(const e of s.r.entities.filter(e=>e.typeId===GRAVE_STORAGE && e.isValid))for(let i=0;i<27;i++){const it=e.inventory.getItem(i);if(it)actual[it.typeId]=(actual[it.typeId] ?? 0)+it.amount;}const expected={};for(let b=0;b<g.bags.length;b++)for(let i=0;i<27;i++){const it=cargoSlot(g,b,i);expected[it.type]=(expected[it.type] ?? 0)+it.amount;}assert.deepEqual(actual,expected);assert(failed || n<failure);}finally{world.setDynamicProperty=set;}
});
test("Caravans: a route allocation awaiting publication cannot start an unacknowledged convoy",()=>{
 const s=setup({start:false}),set=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(k,v)=>{if(fail && k.startsWith("living_villages:commerce_") && !JSON.parse(v).pending)throw Error("Injected route allocation acknowledgement failure");set(k,v);};
 try{assert.throws(()=>s.api.request(s.spec));s.tick();assert.equal(s.api.records()[0].phase,"forming");assert.equal(s.r.entities.length,0);fail=false;s.reload();s.tick();assert.equal(s.api.status(s.spec.id),"travelling");assert.equal(s.r.entities.filter(e=>e.typeId===CREW).length,8);}finally{world.setDynamicProperty=set;}
});
test("Caravans: a crash before destination persistence replays the saved manifest against the old village record",()=>{
 const s=setup(),g=s.api.records()[0],expected=cargoTotals(g);s.r.failVillageSave=true;for(let i=0;i<100 && g.phase!=="delivering";i++)s.tick({move:true});s.villages[1].donations={};delete s.villages[1].caravanReceived;s.r.failVillageSave=false;s.reload();s.tick();assert.deepEqual(s.villages[1].donations,expected);assert.equal(s.api.status(g.id),"delivered");
});
test("Caravans: wreck loot and decoration survive record cleanup without refilling or reaching the destination",()=>{
 const s=setup(),g=s.api.records()[0];s.die(8);s.tick();const chest=s.chests()[0];chest.inv.setItem(0,undefined);s.tick({advance:CARAVAN.disperseTicks+1});assert(s.api.canAck(g.id));s.api.ack(g.id);s.reload();s.tick();assert.equal(chest.inv.getItem(0),undefined);assert.deepEqual(s.villages[1].donations,{});assert.equal(s.r.dimension.getBlock(g.marker.post).typeId,"minecraft:spruce_fence");
});
test("Caravans: native retirement flags recover a failed remove-intent publication",()=>{
 const s=setup(),g=s.api.records()[0],set=world.setDynamicProperty;let fail=true;world.setDynamicProperty=(k,v)=>{if(fail && k.startsWith("living_villages:convoy_") && JSON.parse(v).phase==="delivering" && JSON.parse(v).bags.some(b=>b.retiring)){fail=false;throw Error("Injected retirement intent failure");}set(k,v);};
 try{for(let i=0;i<100 && fail;i++)s.tick({move:true});assert.equal(fail,false);const expected={...s.villages[1].donations};s.reload();for(let i=0;i<5 && s.api.status(g.id)!=="delivered";i++)s.tick();assert.equal(s.api.status(g.id),"delivered");assert.deepEqual(s.villages[1].donations,expected);assert(s.r.entities.filter(e=>e.typeId===GRAVE_STORAGE).every(e=>!e.isValid));}finally{world.setDynamicProperty=set;}
});
test("Caravans: pausing destination development waits instead of creating an unprovoked wreck",()=>{
 const s=setup(),g=s.api.records()[0];s.villages[1].autonomy={enabled:false};for(let i=0;i<100;i++)s.tick({move:true});assert.equal(g.phase,"travelling");assert.deepEqual(s.villages[1].donations,{});assert.equal(s.chests().length,0);s.villages[1].autonomy.enabled=true;s.tick({move:true});assert.equal(g.phase,"delivered");
});
test("Caravans: a destination defeated after delivery commit does not trap already credited cargo",()=>{
 const s=setup(),g=s.api.records()[0];s.r.failVillageSave=true;for(let i=0;i<100 && g.phase!=="delivering";i++)s.tick({move:true});const expected={...s.villages[1].donations};s.villages[1].defeated=true;s.r.failVillageSave=false;s.tick();assert.equal(g.phase,"delivered");assert.deepEqual(s.villages[1].donations,expected);assert.equal(s.chests().length,0);
});
test("Caravans: a missing route allocation pauses instead of reusing acknowledged shipment numbers",()=>{
 const s=setup(),g=s.api.records()[0];world.setDynamicProperty("living_villages:commerce_"+g.legs[0],undefined);s.reload();assert(s.api.isDisabled());assert(s.r.entities.find(e=>e.id===g.bags[0].entity).inventory.getItem(0));
});
test("Caravans: pending chest protection is local to its dimension and filters explosions",()=>{
 const s=setup();s.die(8);s.r.failTransfer=true;s.tick();const g=s.api.records()[0],b=s.r.dimension.getBlock(g.bags[0].spot),foreign={block:{...b,dimension:{id:"minecraft:nether"}},player:s.r.player()};s.r.treeBefore(foreign);assert(!foreign.cancel);const blast={dimension:s.r.dimension,blocks:[b],getImpactedBlocks(){return this.blocks;},setImpactedBlocks(value){this.blocks=value;}};s.r.explosion(blast);assert.equal(blast.blocks.length,0);s.r.failTransfer=false;s.tick();blast.blocks=[b];s.r.explosion(blast);assert.equal(blast.blocks.length,1);
});
test("Caravans: survivors regroup behind the next living leader without resetting their professions",()=>{
 const s=setup(),g=s.api.records()[0];s.die(0);s.die(4);s.tick({move:true});const leader=s.r.entities.find(e=>e.id===g.members[1].entity),afterGuard=s.r.entities.find(e=>e.id===g.members[5].entity);assert.equal(leader.events.at(-1),`living_villages:follow_${g.channel}_0`);assert.equal(afterGuard.events.at(-1),`living_villages:follow_${g.channel}_4`);const before=leader.events.filter(e=>e.includes(":route_")).length;s.reload();s.tick({move:true});assert.equal(leader.events.filter(e=>e.includes(":route_")).length,before);s.arrive();assert.equal(s.api.status(g.id),"delivered");
});


test("Caravans: changed or missing physical cargo is never refunded from nominal recipe totals",()=>{
 const s=setup(),g=s.api.records()[0],bag=s.r.entities.find(e=>e.id===g.bags[0].entity);
 const before=cargoTotals(g),removed=bag.inventory.getItem(0),changed=bag.inventory.getItem(1);
 bag.inventory.setItem(0,undefined);bag.inventory.setItem(1,new ItemStack("minecraft:diamond",3));
 const expected={...before};
 const normalize=type=>type.endsWith("_log") ? "logs" : ["minecraft:cobblestone","minecraft:stone_bricks"].includes(type) ? "minecraft:cobblestone" : type==="minecraft:white_wool" ? "wool" : type;
 for(const stack of [removed,changed]){const key=normalize(stack.typeId);expected[key]-=stack.amount;if(expected[key]===0)delete expected[key];}
 expected["minecraft:diamond"]=(expected["minecraft:diamond"]??0)+3;
 s.arrive();assert.deepEqual(s.villages[1].donations,expected);
 assert.notDeepEqual(s.villages[1].donations,before);s.reload();s.tick();assert.deepEqual(s.villages[1].donations,expected);
});

test("Caravans: ordinary recipe production needs no source depot and never takes room loot",()=>{
 const s=setup({start:false});s.villages[0].stores=[];s.villages[1].stores=[];
 const loot=s.r.dimension.getBlock({x:1,y:64,z:8});loot.setType("minecraft:chest");
 const inv=loot.getComponent("minecraft:inventory").container;inv.setItem(0,new ItemStack("minecraft:diamond",7));
 s.tick();const g=s.api.records()[0];assert(g);s.tick();assert.equal(g.phase,"travelling");
 assert.equal(inv.getItem(0).amount,7);assert.equal(g.bags.length,chestCount(g.seed));
 for(let b=0;b<g.bags.length;b++)for(let slot=0;slot<27;slot++){
  const actual=s.r.entities.find(e=>e.id===g.bags[b].entity).inventory.getItem(slot),expected=cargoSlot(g,b,slot);
  assert.equal(actual.typeId,expected.type);assert.equal(actual.amount,expected.amount);
 }
});
