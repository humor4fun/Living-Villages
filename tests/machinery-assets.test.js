import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {MACHINE,DIRECTIONS} from "../packs/living_villages_bp/scripts/machinery.js";
const read=p=>JSON.parse(fs.readFileSync(new URL("../packs/"+p,import.meta.url),"utf8"));
test("Machinery assets: craftable self-dropping blocks, bounded original models and six arrow directions",()=>{
  const models=read("living_villages_rp/models/blocks/machinery.geo.json")["minecraft:geometry"],ids=new Set(models.map(m=>m.description.identifier));
  for(const [kind,id] of Object.entries(MACHINE)) {
    const name=id.split(":")[1],b=read("living_villages_bp/blocks/"+name+".json")["minecraft:block"],recipe=read("living_villages_bp/recipes/"+kind+".json")["minecraft:recipe_shaped"],loot=read("living_villages_bp/loot_tables/blocks/"+name+".json");
    assert.equal(b.description.identifier,id);assert(ids.has(b.components["minecraft:geometry"]));assert.equal(recipe.result.item,id);assert(recipe.tags.includes("crafting_table"));assert.equal(loot.pools[0].entries[0].name,id);
    assert(b.description.menu_category);for(const row of recipe.pattern)for(const token of row)if(token!==" ")assert(recipe.key[token]);
    if(kind==="pump") {
      assert.deepEqual(b.description.states["living_villages:direction"],Object.keys(DIRECTIONS));assert.equal(b.permutations.length,6);
      for(const variant of b.permutations)assert(ids.has(variant.components["minecraft:geometry"]));
    }
  }
  for(const model of models)for(const bone of model.bones)for(const c of bone.cubes) {
    assert(c.size.every(n=>n>0));for(let axis=0;axis<3;axis++){assert(c.origin[axis]>=(axis===1 ? 0 : -8));assert(c.origin[axis]+c.size[axis]<=(axis===1 ? 16 : 8));}
  }
});
