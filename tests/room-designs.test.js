import test from "node:test";
import assert from "node:assert/strict";
import {ADDITIONAL_ROOMS,CORE_ROOMS,ROOM_TYPES,ROOM_LAYOUTS,roomBlueprint} from "../packs/living_villages_bp/scripts/room-catalog.js";
import {blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {createVillage,chooseProject,nextProject,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {designMetadata} from "../packs/living_villages_bp/scripts/design-metadata.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";
import {lootProfile,roomLoot} from "../packs/living_villages_bp/scripts/room-loot.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {paletteForFaction} from "../packs/living_villages_bp/scripts/pillager-style.js";
import {navigate} from "./navigation.mjs";
const sameBill=(a,b)=>{assert.deepEqual(Object.keys(a).sort(),Object.keys(b).sort());for(const k in a)assert(Math.abs(a[k]-b[k])<1e-7,k);};
test("Room catalog: fifty additional functions provide eight authored layouts each",()=>{
 assert.equal(ADDITIONAL_ROOMS.length,50);assert.equal(ROOM_LAYOUTS.length,8);assert.equal(CORE_ROOMS.length,15);assert.equal(new Set(ADDITIONAL_ROOMS.map(r=>r.id)).size,50);
 for(const type of Object.values(ROOM_TYPES)){const signatures=new Set(ROOM_LAYOUTS.map((_,i)=>JSON.stringify(roomBlueprint(type.id,i).blocks)));assert.equal(signatures.size,8,type.id+" changes geometry rather than just colors");}
});
for(const type of ADDITIONAL_ROOMS)for(const [i,layout] of ROOM_LAYOUTS.entries())test(`Room ${type.id}:${layout.id}: physical furnishings, circulation, supplies and beds`,()=>{
 const p=roomBlueprint(type.id,i),n=navigate(p);assert(n.visited.has("2,1,6"),"Both doorways connect");assert(n.visited.has("2,1,2"),"Central circulation is clear");assert(p.blocks.some(b=>b.type==="minecraft:"+type.fixtures.find(f=>f!=="bed")));assert.equal(p.beds.length,type.bed ? 1 : 0);
 for(const b of p.beds){assert.equal(n.get(b.x,b.y,b.z).type,"minecraft:bed");assert.equal(n.get(b.x,b.y,b.z+1).type,"minecraft:bed");assert([[1,0],[-1,0],[0,1],[0,-1]].some(([x,z])=>n.visited.has(`${b.x+x},${b.y},${b.z+z}`)));}
 assert.equal(n.get(5,2,5).type,"minecraft:air");assert(["4,1,5","5,1,4"].some(k=>n.visited.has(k)));assert.equal(lootProfile("home",type.id),type.profile);assert(roomLoot({id:"home",variant:"example",palette:PALETTES.plains},p.containers[0],"town").length>=4);assert(Object.keys(billOfMaterials(p)).length>0);
});
test("Room creation: saved seeds choose different interiors without changing room totals or rerolling on reload",()=>{
 const a=createVillage({x:0,y:64,z:0}),b=createVillage({x:300,y:64,z:0});assert(chooseProject(a,"mansion","grand_estate"));assert(chooseProject(b,"mansion","grand_estate"));const seed=a.project.layoutSeed;
 assert.equal(a.project.decorVersion,3);assert(chooseProject(a,"mansion","grand_estate"));assert.equal(a.project.layoutSeed,seed,"Re-selecting the current request cannot reroll it");
 const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[a]})).villages[0];assert.equal(restored.project.layoutSeed,seed);assert.deepEqual(nextProject(restored).needs,nextProject(a).needs);
 const first=blueprint("mansion","grand_estate",null,17,2),second=blueprint("mansion","grand_estate",null,917,2);assert.equal(first.rooms.length,56);assert.equal(first.rooms.length,second.rooms.length);assert.notDeepEqual(first.roomDesigns,second.roomDesigns);assert.deepEqual(blueprint("mansion","grand_estate",null,17,2).blocks,first.blocks);
});
test("Estates: rooms are functional areas, with real master suites and basement service rooms",()=>{
 for(const [id,v] of [["mansion","grand_estate"],["mansion","sky_estate"],["mini_mansion","garden_villa"],["mini_mansion","roof_garden_manor"]]){
  const p=blueprint(id,v,null,917,2);assert(p.rooms.length>= (id==="mansion" ? 50 : 10));assert(p.beds.length<p.rooms.length/2);assert(p.rooms.some(r=>r.name==="kitchen"));assert(p.rooms.some(r=>r.name==="living_room"));assert(p.suites.length>0);assert(new Set(p.rooms.map(r=>r.name)).size>=6);
  for(const suite of p.suites){assert(suite.rooms.length>=2);assert.equal(p.rooms[suite.rooms[0]].name,"master_bedroom");for(const i of suite.rooms.slice(1)){const a=p.rooms[suite.rooms[0]],b=p.rooms[i],x=b.x0===a.x1 ? b.x0 : a.x0,z=b.z0+3,n=navigate(p);assert(["dressing_room","private_sitting_room"].includes(b.name));assert.equal(n.get(x,b.y,z).type,"minecraft:wooden_door");assert(n.visited.has(`${x-1},${b.y},${z}`));assert(n.visited.has(`${x+1},${b.y},${z}`));}}
  for(const r of p.rooms)if(["wine_cellar","root_cellar"].includes(r.name))assert(r.y<p.entry.y,"Cellars remain below the entry floor");
  if(p.basementFloors)assert(p.rooms.some(r=>r.floor===0 && ["wine_cellar","storage_room","utility_closet","root_cellar","preserves_room","laundry"].includes(r.name)));
 }
});
test("Seeded room bills, bed reservations, supply keys and faction palettes match the actual build",()=>{
 for(const [id,v] of [["cottage","gable"],["mansion","sky_estate"],["castle","spiral_citadel"],["doctor","herb_clinic"],["mega_eiffel","mega_eiffel_grand"],["well","open"]])for(const seed of [17,917])for(const faction of ["friendly","pillager"]){
  const palette=paletteForFaction(PALETTES.desert,faction),p=blueprint(id,v,palette,seed,2),m=designMetadata(id,v,palette,seed,2);assert.deepEqual(m.beds,p.beds);assert.deepEqual(m.containers,p.containers);assert.deepEqual(m.roomDesigns,p.roomDesigns);assert.deepEqual(m.suites,p.suites);sameBill(billOfMaterials(m),billOfMaterials(p));
 }
});
