import fs from "node:fs";
import test from "node:test";
import assert from "node:assert/strict";
import {PILLAGER_THEME,PILLAGER_STANDARD,paletteForFaction,pillagerDetails} from "../packs/living_villages_bp/scripts/pillager-style.js";
import {CATALOG_VARIANTS,blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {PALETTES,validatePalette} from "../packs/living_villages_bp/scripts/palettes.js";
import {designMetadata} from "../packs/living_villages_bp/scripts/design-metadata.js";
import {billOfMaterials,contributionCost} from "../packs/living_villages_bp/scripts/economy.js";
import {createVillage,chooseProject,nextProject,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {roomLoot} from "../packs/living_villages_bp/scripts/room-loot.js";
import {navigate} from "./navigation.mjs";
const palette=paletteForFaction(PALETTES.plains,"pillager");
function billEqual(a,b){assert.deepEqual(Object.keys(a).sort(),Object.keys(b).sort());for(const id in a)assert(Math.abs(a[id]-b[id])<1e-7,id);}
for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants)test(`Pillager style ${id}:${variant}: preserved access, local materials, standards and correct costs`,()=>{
 const neutral=blueprint(id,variant,null,0,1),p=blueprint(id,variant,palette,0,1),meta=designMetadata(id,variant,palette,0,1),n=navigate(p),oldNavigation=navigate(neutral);
 assert.equal(p.blocks.length,neutral.blocks.length);assert.deepEqual([p.width,p.depth,p.height],[neutral.width,neutral.depth,neutral.height]);assert.deepEqual(p.beds,neutral.beds);assert.deepEqual(p.workplaces,neutral.workplaces);assert.deepEqual(p.containers,neutral.containers);
 assert.equal(p.theme,PILLAGER_THEME);assert(p.standards.length>=1 && p.standards.length<=2);assert.deepEqual(meta.standards,p.standards);
 for(const point of [...(p.rooms ?? []).map(r=>r.point),...(p.viewpoints ?? []),...p.workplaces])assert(n.visited.has(`${point.x},${point.y},${point.z}`),JSON.stringify(point));
 for(const chest of p.containers){assert.equal(n.get(chest.x,chest.y,chest.z).type,"minecraft:chest");assert.equal(n.get(chest.x,chest.y+1,chest.z).type,"minecraft:air");const approaches=[[1,0],[-1,0],[0,1],[0,-1]].map(([x,z])=>`${chest.x+x},${chest.y},${chest.z+z}`).filter(k=>oldNavigation.visited.has(k));for(const approach of approaches)assert(n.visited.has(approach),"Existing chest approach stays reachable");}
 for(const s of p.stairs ?? [])for(const step of s.steps)if(oldNavigation.visited.has(`${step.x},${step.y},${step.z}`))assert(n.visited.has(`${step.x},${step.y},${step.z}`),"Stair step remains reachable");
 for(const bed of p.beds)assert([[1,0],[-1,0],[0,-1]].some(([dx,dz])=>n.visited.has(`${bed.x+dx},${bed.y},${bed.z+dz}`)),"Bed remains reachable");
 for(const flag of p.standards){assert.equal(n.get(flag.x,flag.y,flag.z).type,PILLAGER_STANDARD);assert.notEqual(n.get(flag.x,flag.y-1,flag.z).type,"minecraft:air");}
 for(const b of p.blocks){if(b.type.endsWith("_carpet") || b.type.endsWith("_wool"))assert(["minecraft:gray_wool","minecraft:black_wool","minecraft:gray_carpet","minecraft:black_carpet"].includes(b.type));assert.notEqual(b.type,"minecraft:poppy");}
 billEqual(billOfMaterials(meta),billOfMaterials(p));const bill=billOfMaterials(p);for(const [key,n] of Object.entries(contributionCost(meta)))assert(n<=bill[key]*.25+1e-7);
});
test("Pillager palette: all biome shells, landscaping sources and explicit custom costs remain local",()=>{
 for(const base of Object.values(PALETTES)){
  const local={version:1,timber:"minecraft:"+base.wood+"_log",ground:"minecraft:dirt",foliage:"minecraft:"+base.wood+"_leaves",flower:"minecraft:poppy"},source={biomeId:"future:local_"+base.id,at:{x:3,y:64,z:3}};
  const original={...base,local,source},before=JSON.stringify(original),p=paletteForFaction(original,"pillager");assert.doesNotThrow(()=>validatePalette(p));assert.equal(p.wall,base.wall);assert.equal(p.roof,base.stone);assert.deepEqual(p.local,local);assert.deepEqual(p.source,source);assert.equal(JSON.stringify(original),before);
  assert.equal(paletteForFaction(p,"pillager"),p);assert.equal(paletteForFaction(original,"friendly"),original);
  for(const [id,variant] of [["cottage","gable"],["mega_eiffel","mega_eiffel_heritage"]])billEqual(billOfMaterials(blueprint(id,variant,p,0,1)),billOfMaterials(designMetadata(id,variant,p,0,1)));
 }
 const custom={...PALETTES.plains,roof:"future:roof",stone:"future:stone",costs:{"future:roof":{logs:1},"future:stone":{"minecraft:cobblestone":1}}};const p=paletteForFaction(custom,"pillager");assert.doesNotThrow(()=>validatePalette(p));assert(!p.costs["future:roof"]);assert(p.costs["future:stone"]);
 assert.throws(()=>validatePalette({...PALETTES.plains,theme:"pillager_v99"}));
});
test("Pillager castles: saved modular seeds keep accurate themed geometry, supply keys and material summaries",()=>{
 for(const variant of CATALOG_VARIANTS.castle)for(const seed of [17,917]){
  const p=blueprint("castle",variant,palette,seed,1),m=designMetadata("castle",variant,palette,seed,1);billEqual(billOfMaterials(p),billOfMaterials(m));assert.deepEqual(m.standards,p.standards);assert.deepEqual(m.containers,p.containers);
 }
});
test("Pillager supplies: room purpose, biome contribution and saved theme choose reproducible raider stock",()=>{
 for(const [id,room] of [["armory","guard_room"],["mansion","treasury"],["doctor","ward"],["library","library"],["restaurant","kitchen"],["mega_eiffel","observatory"]]) {
  const b={id,variant:"example",palette},chest={key:"2_1_2",room},items=roomLoot(b,chest,"raiders");assert.deepEqual(roomLoot(b,chest,"raiders"),items);assert(items.length>=5 && items.length<=6);assert(items.every(i=>i.amount>0 && i.amount<=64));assert(items.some(i=>[PILLAGER_STANDARD,"minecraft:gray_wool","minecraft:arrow"].includes(i.typeId)));
  assert.notDeepEqual(items,roomLoot({...b,palette:PALETTES.plains},chest,"raiders"));
 }
});
test("Pillager snapshots: new commissions get a theme while older saved buildings and prepared plans remain neutral",()=>{
 const v=createVillage({x:0,y:64,z:0});v.faction="pillager";v.palette=PALETTES.desert;assert(chooseProject(v,"cottage","gable"));assert.equal(nextProject(v).palette.theme,PILLAGER_THEME);
 const old={id:"well",variant:"open",origin:{x:30,y:63,z:0},palette:PALETTES.desert};v.completed.push(old);v.project={id:"cottage",variant:"gable",decorVersion:1,palette:PALETTES.desert,site:{x:40,y:63,z:0}};const before=JSON.stringify(blueprint(old.id,old.variant,old.palette));const reloaded=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];assert.equal(nextProject(reloaded).palette.theme,undefined);assert.equal(JSON.stringify(blueprint(old.id,old.variant,reloaded.completed[0].palette)),before);
});
test("Illager standard assets: original cloth geometry fits one block, stays noncolliding, and uses native material slots",()=>{
 const read=p=>JSON.parse(fs.readFileSync(new URL("../packs/"+p,import.meta.url),"utf8"));const block=read("living_villages_bp/blocks/pillager_standard.json")["minecraft:block"],geometry=read("living_villages_rp/models/blocks/pillager_standard.geo.json")["minecraft:geometry"][0];
 assert.equal(block.description.identifier,PILLAGER_STANDARD);assert.equal(block.components["minecraft:collision_box"],false);assert.equal(block.components["minecraft:geometry"],geometry.description.identifier);
 for(const c of geometry.bones[0].cubes){for(let a=0;a<3;a++){assert(c.origin[a]>=(a===1 ? 0 : -8));assert(c.origin[a]+c.size[a]<=(a===1 ? 16 : 8));}for(const f of Object.values(c.uv))assert(block.components["minecraft:material_instances"][f.material_instance]);}
 assert.equal(read("living_villages_bp/recipes/pillager_standard.json")["minecraft:recipe_shapeless"].result.count,2);
});
