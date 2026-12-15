import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {createHash} from "node:crypto";
import {blueprint,CATALOG_VARIANTS,inspectSite} from "../packs/living_villages_bp/scripts/blueprints.js";
import {needsMultipleExits,safetyNavigation} from "../packs/living_villages_bp/scripts/building-safety.js";
import {designMetadata} from "../packs/living_villages_bp/scripts/design-metadata.js";
import {createVillage,chooseProject,nextProject,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {paletteForFaction} from "../packs/living_villages_bp/scripts/pillager-style.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";
import {navigate} from "./navigation.mjs";
const key=p=>`${p.x},${p.y},${p.z}`,dirs=[[1,0],[-1,0],[0,1],[0,-1]],air=t=>t==="minecraft:air" || t?.endsWith("_carpet");
const solid=t=>/^(?:oak_log|oak_planks|spruce_planks|cobblestone|stone_bricks|grass_block|dirt|glass|.*_wool)$/.test(t?.replace("minecraft:",""));
const sameBill=(a,b)=>{assert.deepEqual(Object.keys(a).sort(),Object.keys(b).sort());for(const k in a)assert(Math.abs(a[k]-b[k])<1e-7,k);};
const finish=job=>{let n;do{n=job.next();}while(!n.done);return n.value;};
for(const [id,vs] of Object.entries(CATALOG_VARIANTS))for(const variant of vs)test(`Building safety ${id}:${variant}: guarded drops, reachable rooms and multiple exits`,()=>{
 const p=blueprint(id,variant,null,0,2),old=blueprint(id,variant,null,0,1),n=navigate(p),m=designMetadata(id,variant,null,0,2);
 assert.equal(p.decorVersion,2);assert.equal(p.blocks.length,old.blocks.length);assert.deepEqual([p.width,p.height,p.depth],[old.width,old.height,old.depth]);assert.equal(p.beds.length,old.beds.length);assert.deepEqual(p.workplaces,old.workplaces);assert.deepEqual(p.containers.map(({room,...c})=>c),old.containers.map(({room,...c})=>c));
 for(const q of [...(p.rooms ?? []).map(r=>r.point),...(p.viewpoints ?? []),...p.workplaces,...p.exits,...(p.stairs ?? []).flatMap(s=>s.steps)])assert(n.visited.has(key(q)),"Usable route to "+JSON.stringify(q));
 for(const b of p.beds)assert(dirs.some(([x,z])=>n.visited.has(`${b.x+x},${b.y},${b.z+z}`)),"Usable bed side");
 for(const b of p.containers){assert.equal(n.get(b.x,b.y,b.z).type,"minecraft:chest");assert.equal(n.get(b.x,b.y+1,b.z).type,"minecraft:air");assert(dirs.some(([x,z])=>n.visited.has(`${b.x+x},${b.y},${b.z+z}`)),"Chest access");}
 if(needsMultipleExits(p)){assert(p.exits.length>=2);assert.equal(new Set(p.exits.map(key)).size,p.exits.length);assert(p.exitPaths.length>=1);}
 // Examine actual walkable full-block surfaces. A two-block drop needs a
 // barrier; operable gates are barriers when closed, just like native fences.
 for(const point of safetyNavigation(p).visited.keys()){const [x,y,z]=point.split(",").map(Number);if(y<p.entry.y+2 || !air(n.get(x,y,z)?.type) || !solid(n.get(x,y-1,z)?.type))continue;
  for(const [dx,dz] of dirs){const a=x+dx,b=z+dz,out=a<0 || b<0 || a>=p.width || b>=p.depth;
   const exposed=out || air(n.get(a,y,b)?.type) && air(n.get(a,y+1,b)?.type) && !solid(n.get(a,y-1,b)?.type) && !solid(n.get(a,y-2,b)?.type) && n.get(a,y-1,b)?.type!=="minecraft:ladder";
   assert(!exposed,`Unprotected drop ${x},${y},${z} toward ${dx},${dz}`);
  }
 }
 for(const g of p.safetyGates){const b=n.get(g.x,g.y,g.z);assert(b.type==="minecraft:fence_gate");assert.equal(b.states.open_bit,false);assert.equal(b.states["minecraft:cardinal_direction"],g.axis==="x" ? "west" : "south");}
 assert.deepEqual(m.exits,p.exits);assert.deepEqual(m.safetyGates,p.safetyGates);assert.equal(m.guardrailCount,p.guardrails.length);sameBill(billOfMaterials(m),billOfMaterials(p));
});
test("Building safety: old v0.17 geometry, faction appearances and saved castle seeds remain byte-identical",()=>{
 const baseline=JSON.parse(fs.readFileSync(new URL("./historical-layouts-v017.json",import.meta.url),"utf8"));assert.equal(baseline.commit,"3b1220aeda4be7f6ea502f482e88167a270caf95");
 for(const [key,hash] of Object.entries(baseline.hashes)){const [id,v,seed,decor,faction]=key.split(":"),palette=faction==="pillager" ? paletteForFaction(PALETTES.plains,"pillager") : null;assert.equal(createHash("sha256").update(JSON.stringify(blueprint(id,v,palette,Number(seed),Number(decor)))).digest("hex"),hash,key);}
});
test("Building safety: new selections use version 3 while old requests and saves retain their version",()=>{
 const v=createVillage({x:0,y:64,z:0});v.initialized=true;assert(chooseProject(v,"mansion","grand_estate"));assert.equal(nextProject(v).decorVersion,3);let saved=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];assert.equal(nextProject(saved).decorVersion,3);
 for(const decorVersion of [0,1,2]){saved.project.decorVersion=decorVersion;const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[saved]})).villages[0];assert.equal(nextProject(restored).decorVersion,decorVersion);}
 saved.project.decorVersion=4;assert.throws(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[saved]})));
});
test("Building safety: all biome fences and gates match, including pillager and seeded castle layouts",()=>{
 for(const palette of Object.values(PALETTES))for(const faction of ["friendly","pillager"])for(const [id,v,seed] of [["house_modern","cellar",0],["castle","spiral_citadel",917],["mega_eiffel","mega_eiffel_grand",0]]){
  const style=paletteForFaction(palette,faction),p=blueprint(id,v,style,seed,2),m=designMetadata(id,v,style,seed,2),n=navigate(p);
  for(const q of [...p.exits,...p.viewpoints,...p.workplaces])assert(n.visited.has(key(q)),id+":"+faction);
  for(const q of p.safetyGates)assert.equal(n.get(q.x,q.y,q.z).type,style.wood==="oak" ? "minecraft:fence_gate" : `minecraft:${style.wood}_fence_gate`);
  assert.deepEqual(m.exits,p.exits);sameBill(billOfMaterials(m),billOfMaterials(p));
 }
});
test("Building safety: raised roofs, chalet balconies and castle walks get rails and usable access gates",()=>{
 for(const [id,v] of [["house_chalet","tall"],["restaurant","roof_terrace"],["mansion","sky_estate"],["castle","spiral_citadel"]]){const p=blueprint(id,v,null,0,2);assert(p.guardrails.length>0,id);}
 const lookout=blueprint("lookout","stone",null,0,2);assert(lookout.blocks.filter(b=>b.type==="minecraft:oak_fence").length>=24,"An already fenced platform retains its rails");
 const tower=blueprint("mansion","sky_estate",null,0,2);assert(tower.safetyGates.some(g=>g.kind==="landing"));
});
test("Building safety: exit surveys reject cliffs, storage, blocked or unloaded approaches without changing old survey rules",()=>{
 const p=blueprint("apartment","gallery",null,0,2),origin={x:0,y:63,z:0},exit=p.exits[1];let mode="clear";
 const read=at=>{const near=at.x>=origin.x+p.width && at.z===exit.z;return mode==="unloaded" && near ? undefined : {typeId:near && mode==="blocked" && at.y>=64 ? "minecraft:chest" : at.y===63 && !(near && mode==="cliff") ? "minecraft:grass_block" : at.y<63 && !(near && mode==="cliff") ? "minecraft:dirt" : "minecraft:air",getComponent(){}};};
 assert(finish(inspectSite(read,origin,p)));for(const state of ["cliff","blocked","unloaded"]){mode=state;assert(!finish(inspectSite(read,origin,p)),state);}
 mode="blocked";assert(finish(inspectSite(read,origin,blueprint("apartment","gallery",null,0,1))),"Historical footprint checks are unchanged");
});
