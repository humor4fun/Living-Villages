import test from "node:test";
import assert from "node:assert/strict";
import {COMMUNITY_TYPES,COMMUNITY_VARIANTS} from "../packs/living_villages_bp/scripts/architecture-catalog.js";
import {CATALOG_VARIANTS,blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {designMetadata} from "../packs/living_villages_bp/scripts/design-metadata.js";
import {PALETTES,validatePalette} from "../packs/living_villages_bp/scripts/palettes.js";
import {localPalette} from "../packs/living_villages_bp/scripts/local-materials.js";
import {createBiomeStyles} from "../packs/living_villages_bp/scripts/biome-runtime.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";
import {newReinforcement,reinforcementInfo} from "../packs/living_villages_bp/scripts/reinforcement.js";
import {roomLoot,lootProfile} from "../packs/living_villages_bp/scripts/room-loot.js";
import {createVillage,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {resetRuntime,world,system,BlockPermutation,permutation} from "./fixtures.mjs";
import {navigate} from "./navigation.mjs";

test("Community catalog: ten new types provide thirty selectable, furnished layouts",()=>{
  assert.equal(Object.keys(COMMUNITY_TYPES).length,10);
  assert.equal(Object.values(COMMUNITY_VARIANTS).flat().length,30);
  assert.equal(Object.values(CATALOG_VARIANTS).flat().length,264);
  for(const [id,variants] of Object.entries(COMMUNITY_VARIANTS))for(const variant of variants) {
    assert(CATALOG_VARIANTS[id].includes(variant));const p=blueprint(id,variant,null,0,1);
    assert(p.rooms.length>=2);assert(p.containers.length>=p.rooms.length);
    for(const c of p.containers)assert(roomLoot({id,variant},c,"v").length>=4);
    for(const job of p.workplaces) {
      const cell=p.blocks.find(b=>b.x===job.x && b.y===job.y && b.z===job.z);assert.equal(cell.type,"minecraft:air","New worker spawn positions are unobstructed");
    }
  }
});
test("Local materials: every structure type uses the source shell and landscape, with matching metadata and reinforcement budgets",()=>{
  for(const [profile,biomeId] of [["desert","minecraft:desert"],["taiga","minecraft:taiga"],["snowy","minecraft:ice_plains"],["jungle","minecraft:jungle"]]) {
    const palette=localPalette(PALETTES[profile],{biomeId,at:{x:0,y:64,z:0},samples:[{typeId:profile==="desert" ? "minecraft:sand" : profile==="snowy" ? "minecraft:snow_block" : "minecraft:grass_block",surface:true,isSolid:true}]});
    validatePalette(palette);
    for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants) {
      const plain=blueprint(id,variant,null,0,1),p=blueprint(id,variant,palette,0,1),meta=designMetadata(id,variant,palette,0,1);
      const bill=billOfMaterials(p),compact=billOfMaterials(meta);
      assert.deepEqual(Object.keys(bill).sort(),Object.keys(compact).sort());
      for(const key of Object.keys(bill))assert(Math.abs(bill[key]-compact[key])<1e-7);
      for(let i=0;i<plain.blocks.length;i++) {
        const before=plain.blocks[i],after=p.blocks[i];
        if(before.type==="minecraft:oak_log")assert.equal(after.type,palette.local.timber);
        if(before.type==="minecraft:spruce_planks")assert.equal(after.type,palette.roof);
        if(before.type==="minecraft:grass_block")assert.equal(after.type,palette.local.ground);
        if(before.type==="minecraft:poppy")assert.equal(after.type,"minecraft:air");
        if(before.type==="minecraft:bed" || before.type==="minecraft:chest")assert.equal(after.type,before.type);
        if(before.type==="minecraft:oak_log" && !after.type.endsWith("_log"))assert.deepEqual(after.states,{});
      }
      assert(reinforcementInfo({id,variant,palette,decorVersion:1,reinforcement:newReinforcement()}).points>0);
      if(COMMUNITY_TYPES[id]) {
        const n=navigate(p);for(const room of p.rooms)assert(n.visited.has(Object.values(room.point).join(",")),id+":"+variant+":"+profile+":"+room.name);
      }
    }
  }
});
test("Biome borders: one point inside the footprint selects the source and foreign samples never contribute materials",()=>{
  const r=resetRuntime(),styles=createBiomeStyles({world,system,BlockPermutation}),plan=blueprint("greenhouse","glasshouse"),origin={x:-Math.floor(plan.width/2),y:63,z:-Math.floor(plan.depth/2)};
  r.dimension.getBiome=p=>({id:p.x>=0 ? "future:silver_wood" : "other:cherry_grove",getTags(){return [];}});
  for(const x of [-12,-6])for(const z of [-12,-6,0,6,12])for(const y of [62,63,64,67,71])r.blocks.set(`${x},${y},${z}`,permutation("minecraft:cherry_leaves"));
  r.blocks.set("6,67,6",permutation("minecraft:spruce_log"));r.blocks.set("0,62,0",permutation("minecraft:stone"));
  const {palette}=styles.samplePlot(r.dimension,origin,plan);
  assert.deepEqual(palette.source,{biomeId:"future:silver_wood",at:{x:0,y:64,z:0}});
  assert.equal(palette.wood,"spruce");assert.equal(palette.wall,"minecraft:spruce_planks");assert.equal(palette.roof,"minecraft:spruce_planks");assert.equal(palette.local.foliage,null);
  assert(!JSON.stringify(palette).includes("cherry"));
  assert(palette.source.at.x>=origin.x && palette.source.at.x<origin.x+plan.width);
});
test("Unknown biomes: tag/ID/namespace registrations declare local materials without a fixed biome allowlist",()=>{
  const r=resetRuntime(),styles=createBiomeStyles({world,system,BlockPermutation});
  const palette={...PALETTES.desert,id:"future:limestone",wall:"future:limestone_bricks",roof:"future:limestone_bricks",base:"future:limestone_bricks",stone:"future:limestone_bricks",frame:"future:chalk_log",costs:{"future:limestone_bricks":{"minecraft:cobblestone":1},"future:chalk_log":{logs:1}}};
  r.scriptEvent({id:"living_villages:register_biome_palette",message:JSON.stringify(palette)});
  r.scriptEvent({id:"living_villages:register_biome_rule",message:JSON.stringify({tags:["future:chalk"],palette:palette.id})});
  r.biomeId="future:zone_without_known_words";r.biomeTags=["future:chalk"];
  r.blockTags=new Map([["future:ground",["living_villages:buildable_ground"]],["future:shrub",["living_villages:local_foliage"]]]);
  for(const x of [-12,-6,0,6,12])for(const z of [-12,-6,0,6,12])r.blocks.set(`${x},63,${z}`,permutation("future:ground"));
  r.blocks.set("0,67,0",permutation("future:shrub"));
  const p=styles.samplePlot(r.dimension,{x:0,y:63,z:0},{width:1,depth:1}).palette;
  assert.equal(p.local.timber,"future:chalk_log");assert.equal(p.source.biomeId,r.biomeId);assert.equal(p.wall,palette.wall);assert.equal(p.local.ground,"future:ground");assert.equal(p.local.foliage,"future:shrub");validatePalette(p);
  const b=blueprint("town_hall","assembly_court",p,0,1);assert.doesNotThrow(()=>billOfMaterials(b));
  for(const cell of b.blocks.filter(b=>["future:shrub","future:chalk_log"].includes(b.type)))assert.deepEqual(cell.states,{});
});
test("Source decisions: unsupported/unloaded sources fail before construction instead of importing unrelated materials",()=>{
  const r=resetRuntime(),styles=createBiomeStyles({world,system,BlockPermutation}),plan=blueprint("bakery","hearth_bakery");r.biomeId="future:opaque";
  assert.throws(()=>styles.samplePlot(r.dimension,{x:0,y:63,z:0},plan),/register its local palette/);assert.equal(r.edits,0);
  r.dimension.getBiome=()=>{throw new Error("Unloaded");};assert.throws(()=>styles.samplePlot(r.dimension,{x:0,y:63,z:0},plan),/source biome is unavailable/);
});
test("Source snapshots: save/reload preserves materials and rejects out-of-footprint source coordinates",()=>{
  const v=createVillage({x:0,y:64,z:0}),palette=localPalette(PALETTES.taiga,{biomeId:"minecraft:taiga",at:{x:4,y:64,z:4},samples:[]});
  v.completed=[{id:"bakery",variant:"hearth_bakery",origin:{x:0,y:63,z:0},decorVersion:1,palette,reinforcement:newReinforcement()}];
  const raw=JSON.stringify({schema:SCHEMA,villages:[v]});assert.deepEqual(parseState(raw).villages[0].completed[0].palette,palette);
  palette.source.at.x=999;assert.throws(()=>parseState(JSON.stringify({schema:SCHEMA,villages:[v]})),/outside building footprint/);
  palette.source.at.x=4;palette.local.version=99;assert.throws(()=>validatePalette(palette),/source biome snapshot/);
});
test("Community supplies: grain, post, plant, bath and stable rooms get purpose-specific supplies",()=>{
  for(const [id,room,profile] of [["granary","grain_store","grain"],["post_office","mail_room","mail"],["greenhouse","potting_room","garden"],["bathhouse","bath_room","bath"],["stable","stable","stable"],["bakery","bakery","kitchen"],["sawmill","saw_room","workshop"]])assert.equal(lootProfile(id,room),profile);
});
