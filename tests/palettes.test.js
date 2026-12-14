import test from "node:test";
import assert from "node:assert/strict";
import {PALETTES,selectPalette,validatePalette,validateRules} from "../packs/living_villages_bp/scripts/palettes.js";
import {VARIANTS,blueprint,isBuildableGround} from "../packs/living_villages_bp/scripts/blueprints.js";
import {projectFor,createVillage,chooseProject,nextProject,parseState,SCHEMA,donationPlan} from "../packs/living_villages_bp/scripts/domain.js";
import {billOfMaterials,resourceForItem} from "../packs/living_villages_bp/scripts/economy.js";
import {createBiomeStyles} from "../packs/living_villages_bp/scripts/biome-runtime.js";
import {resetRuntime,world,system,BlockPermutation,permutation} from "./fixtures.mjs";
import {createStumpStore,validateStumps} from "../packs/living_villages_bp/scripts/stumps.js";

for(const palette of Object.values(PALETTES)) {
  test(`Biome palette ${palette.id}: every building retains its functional layout and affordable budget`,()=>{
    for(const [id,variants] of Object.entries(VARIANTS))for(const variant of variants) {
      const original=blueprint(id,variant),before=JSON.stringify(original),p=blueprint(id,variant,palette);
      assert.deepEqual([p.width,p.depth,p.height],[original.width,original.depth,original.height]);
      assert.deepEqual(p.beds,original.beds);assert.deepEqual(p.workplaces,original.workplaces);assert.deepEqual(p.arrivals,original.arrivals);
      p.blocks.forEach((b,i)=>{
        const previous=original.blocks[i];assert.deepEqual([b.x,b.y,b.z,b.states],[previous.x,previous.y,previous.z,previous.states]);
        if(previous.type==="minecraft:air" || previous.type==="minecraft:bed" || original.workplaces.some(w=>w.station.x===b.x && w.station.y===b.y && w.station.z===b.z))assert.equal(b.type,previous.type);
        if(previous.type.endsWith("_door"))assert(b.type.endsWith("_door"));
        if(previous.type.endsWith("_fence_gate") || previous.type==="minecraft:fence_gate")assert(b.type.endsWith("_fence_gate") || b.type==="minecraft:fence_gate");
      });
      const bill=billOfMaterials(p),cost=projectFor(id,variant,palette).needs;
      for(const [resource,n] of Object.entries(cost))assert(n<=bill[resource]*0.25+1e-8);
      assert.equal(JSON.stringify(original),before,"Canonical legacy plan is unchanged");
    }
  });
}
test("Biome matching recognizes native biomes and unknown add-on climate tags",()=>{
  for(const [biome,tags,id] of [
    ["minecraft:desert",[],"desert"],["minecraft:mesa_plateau",[],"badlands"],["minecraft:cold_taiga",[],"snowy"],
    ["minecraft:mangrove_swamp",[],"mangrove"],["minecraft:cherry_grove",[],"cherry"],["minecraft:pale_garden",[],"pale"],
    ["future:moonwood",["snowy"],"snowy"],["future:emerald_basin",["rainforest"],"jungle"],
    ["future:red_woods",["minecraft:coniferous"],"taiga"]])assert.equal(selectPalette({biomeId:biome,tags}).id,id);
});
test("Unknown biomes fall back to nearby vegetation, explicit terrain tags, then neutral materials",()=>{
  assert.equal(selectPalette({biomeId:"other:zone7",samples:[{typeId:"minecraft:cherry_leaves"}]}).id,"cherry");
  assert.equal(selectPalette({biomeId:"other:zone7",samples:[{typeId:"other:rock",tags:["living_villages:palette/volcanic"]}]}).id,"volcanic");
  assert.equal(selectPalette({biomeId:"other:zone7"}).id,"plains");
});
test("Extension rules match IDs, namespace or tags with explicit priority",()=>{
  const rules=[{namespaces:["other"],palette:"jungle"},{tags:["cold"],priority:2,palette:"snowy"},{ids:["other:special"],priority:5,palette:"volcanic"}];
  validateRules(rules);
  assert.equal(selectPalette({biomeId:"other:any"},rules).id,"jungle");
  assert.equal(selectPalette({biomeId:"other:any",tags:["cold"]},rules).id,"snowy");
  assert.equal(selectPalette({biomeId:"other:special",tags:["cold"]},rules).id,"volcanic");
  assert.throws(()=>validateRules([{palette:"desert"}]));assert.throws(()=>validateRules([{palette:"constructor",tags:["cold"]}]));assert.throws(()=>validatePalette({...PALETTES.desert,wood:"other:wood"}));
});
test("Custom materials register validated recipes and immutable project snapshots",()=>{
  const r=resetRuntime(),styles=createBiomeStyles({world,system,BlockPermutation});
  const custom={...PALETTES.desert,id:"other:limestone",wall:"other:limestone",accent:"black",costs:{"other:limestone":{"minecraft:cobblestone":1}}};
  r.scriptEvent({id:"living_villages:register_biome_palette",message:JSON.stringify(custom)});
  r.scriptEvent({id:"living_villages:register_biome_rule",message:JSON.stringify({id:"other:rule",namespaces:["other"],palette:custom.id})});
  r.biomeId="other:zone7";
  const {palette}=styles.sample(r.dimension,{x:0,y:64,z:0});assert.equal(palette.wall,"other:limestone");
  const v=createVillage({x:0,y:64,z:0});v.palette=palette;chooseProject(v,"cottage","gable");
  const cost=nextProject(v).needs;
  r.scriptEvent({id:"living_villages:register_biome_palette",message:JSON.stringify({...custom,wall:"minecraft:oak_planks",costs:undefined})});
  const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];
  assert.equal(restored.project.palette.wall,"other:limestone");assert.deepEqual(nextProject(restored).needs,cost);
  assert.equal(styles.sample(r.dimension,v.center).palette.wall,"minecraft:oak_planks");
});
test("Invalid registrations preserve existing settings and unavailable materials fall back safely",()=>{
  const r=resetRuntime(),styles=createBiomeStyles({world,system,BlockPermutation});
  r.scriptEvent({id:"living_villages:register_biome_rule",message:JSON.stringify({tags:["test"],palette:"desert"})});
  const saved=r.props.get("living_villages:biome_styles");
  r.scriptEvent({id:"living_villages:register_biome_palette",message:JSON.stringify({...PALETTES.desert,id:"other:no_recipe",wall:"other:unknown"})});
  assert.equal(r.props.get("living_villages:biome_styles"),saved);
  const limited=createBiomeStyles({world,system,BlockPermutation:{resolve(type){if(type==="minecraft:smooth_sandstone")throw new Error("Unavailable");return permutation(type);}}});
  r.biomeId="minecraft:desert";
  assert.equal(limited.sample(r.dimension,{x:0,y:64,z:0}).palette.wall,"minecraft:oak_planks");
});
test("Unknown custom ground is inferred only from repeated solid surface and subsoil",()=>{
  const r=resetRuntime(),styles=createBiomeStyles({world,system,BlockPermutation}),at={x:0,y:64,z:0};
  for(const x of [-12,-6,0,6])for(const y of [62,63])r.blocks.set(`${x},${y},0`,permutation("other:turf"));
  const local=styles.sample(r.dimension,at);assert(local.groundTypes.includes("other:turf"));
  assert(isBuildableGround(r.dimension.getBlock({x:0,y:63,z:0}),local.groundTypes));
  r.blocks.clear();r.blocks.set("0,63,0",permutation("other:isolated"));
  assert(!styles.sample(r.dimension,at).groundTypes.includes("other:isolated"));
  r.blockTags=new Map([["other:isolated",["living_villages:buildable_ground"]]]);
  assert(styles.sample(r.dimension,at).groundTypes.includes("other:isolated"));
  r.dimension.getBiome=()=>{throw new Error("Unavailable biome");};
  assert.equal(styles.sample(r.dimension,at).palette.id,"plains");
});
test("Masonry and optional item tags accept alternate common supplies without losing old credit",()=>{
  assert.equal(resourceForItem("minecraft:smooth_sandstone"),"minecraft:cobblestone");
  assert.equal(resourceForItem("other:log",["minecraft:logs"]),"logs");
  assert.equal(resourceForItem("other:brick",["living_villages:builder_masonry"]),"minecraft:cobblestone");
  const v=createVillage({x:0,y:64,z:0});v.palette=PALETTES.desert;
  const result=donationPlan(v,[{typeId:"other:brick",amount:64,tags:["living_villages:builder_masonry"]}]);
  assert.equal(result[0].resource,"minecraft:cobblestone");assert(result[0].amount<=nextProject(v).needs["minecraft:cobblestone"]);
});
test("Schema-three worlds retain canonical completed and interrupted building materials",()=>{
  const v=createVillage({x:0,y:64,z:0});v.completed=[{id:"cottage",variant:"legacy",origin:{x:30,y:63,z:0}}];
  v.project={id:"market",variant:"row"};v.pending={id:"market",variant:"row",origin:{x:0,y:63,z:30},phase:"walking",marker:{x:1,y:63,z:28},markerBefore:["minecraft:grass_block",{}]};
  const restored=parseState(JSON.stringify({schema:3,villages:[v]})).villages[0];
  assert.equal(restored.completed[0].palette,null);assert.equal(restored.pending.palette,null);
  restored.palette=PALETTES.desert;assert.equal(nextProject(restored).palette,null);
  assert(blueprint("cottage","legacy",restored.completed[0].palette).blocks.some(b=>b.type==="minecraft:oak_planks"));
});
test("Stump records distinguish species across negative section boundaries",()=>{
  resetRuntime();const store=createStumpStore(world),points=[{x:-1,y:-64,z:-17},{x:0,y:64,z:0},{x:15,y:79,z:15},{x:16,y:80,z:16}];
  points.forEach((p,i)=>store.set(p,i%2 ? "minecraft:cherry_log" : "minecraft:oak_log"));
  const reloaded=createStumpStore(world);
  points.forEach((p,i)=>assert.equal(reloaded.get(p),i%2 ? "minecraft:cherry_log" : "minecraft:oak_log"));
  store.set(points[0],null);assert.equal(store.get(points[0]),undefined);assert.equal(store.get(points[1]),"minecraft:cherry_log");
  assert.throws(()=>validateStumps([{location:points[0],typeId:"minecraft:diamond_block"}]));
});
