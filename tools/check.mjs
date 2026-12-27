import fs from "node:fs";
import path from "node:path";
import {fileURLToPath} from "node:url";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";

const args=process.argv.slice(2);
assert(args.length===0 || (args.length===1 && args[0]==="--source-only"),"Usage: node tools/check.mjs [--source-only]");
const sourceOnly=args.includes("--source-only");

function files(root) {
  return fs.readdirSync(root,{withFileTypes:true}).flatMap(e => e.isDirectory() ? files(path.join(root,e.name)) : [path.join(root,e.name)]);
}
const all=files("packs");
const version=JSON.parse(fs.readFileSync("package.json","utf8")).version.split(".").map(Number);
const json=new Map();
for(const file of all) {
  if(file.endsWith(".json")) {
    const value=JSON.parse(fs.readFileSync(file,"utf8"));json.set(file,value);
    if(file.startsWith("packs/living_villages_bp/blocks/"))for(const [name,definition] of Object.entries(value["minecraft:block"]?.description?.states ?? {})) {
      const range=definition?.values;
      const count=Array.isArray(definition) ? definition.length : Number.isInteger(range?.min)&&Number.isInteger(range?.max) ? range.max-range.min+1 : NaN;
      assert(Number.isInteger(count)&&count>=1&&count<=16,`${file}: Block state ${name} must declare 1 to 16 values`);
    }
    if(file.startsWith("packs/living_villages_bp/recipes/")) {
      const [major,minor]=String(value.format_version ?? "0.0").split(".").map(Number);
      const recipe=value["minecraft:recipe_shaped"] ?? value["minecraft:recipe_shapeless"];
      if(recipe&&(major>1||(major===1&&minor>=20)))assert(Array.isArray(recipe.unlock)&&recipe.unlock.length>0,`${file}: Modern crafting recipe requires unlock data`);
    }
  }
  if(file.endsWith(".js")) {
    execFileSync(process.execPath,["--check",file],{stdio:"pipe"});
    const source=fs.readFileSync(file,"utf8");
    for(const [,relative] of source.matchAll(/from\s+["'](\.[^"']+)["']/g)) assert(fs.existsSync(path.resolve(path.dirname(file),relative)),`Missing import ${relative}`);
  }
}
const geometryIds=new Set([...json].filter(([file])=>file.startsWith("packs/living_villages_rp/models/")).flatMap(([,value])=>(value["minecraft:geometry"] ?? []).map(g=>g.description.identifier)));
for(const [file,value] of json)if(file.startsWith("packs/living_villages_bp/blocks/")){
  const block=value["minecraft:block"],c=block.components,geometry=c["minecraft:geometry"];
  assert(geometry==="minecraft:geometry.full_block" || geometryIds.has(typeof geometry==="string" ? geometry : geometry.identifier),"Missing custom block geometry");
  if(c["minecraft:loot"])assert(json.has(path.join("packs/living_villages_bp",c["minecraft:loot"])),"Missing custom block loot");
}
const bp=json.get("packs/living_villages_bp/manifest.json");
const rp=json.get("packs/living_villages_rp/manifest.json");
assert.equal(bp.dependencies.find(d=>d.module_name==="@minecraft/server").version,"2.9.0","Mining start/cancel hooks require server API 2.9");
for(const manifest of [bp,rp])assert.deepEqual(manifest.header.min_engine_version,[1,26,40]);
const uuids=new Set();
for(const manifest of [bp,rp]) {
  assert.equal(manifest.format_version,2);
  for(const part of [manifest.header,...manifest.modules]) {
    assert.match(part.uuid,/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i);
    assert(!uuids.has(part.uuid),"Duplicate pack/module UUID"); uuids.add(part.uuid);
    assert.deepEqual(part.version,version);
  }
}
assert(bp.dependencies.some(d=>d.uuid===rp.header.uuid && JSON.stringify(d.version)===JSON.stringify(rp.header.version)));
for(const dependency of bp.dependencies.filter(d=>d.module_name)) assert(!dependency.version.includes("beta"));
const script=bp.modules.find(m=>m.type==="script");
assert(fs.existsSync(path.join("packs/living_villages_bp",script.entry)));
const entity=json.get("packs/living_villages_bp/entities/builder.json")["minecraft:entity"];
const visual=json.get("packs/living_villages_rp/entity/builder.entity.json")["minecraft:client_entity"];
assert.equal(entity.description.identifier,visual.description.identifier);
assert(entity.description.identifier.startsWith("living_villages:"));
const trades=entity.component_groups["living_villages:idle"]["minecraft:economy_trade_table"].table;
assert.equal(json.get(path.join("packs/living_villages_bp",trades)).tiers[0].trades.length,5);
const marker=json.get("packs/living_villages_bp/blocks/construction_site.json")["minecraft:block"];
assert(entity.component_groups["living_villages:traveling"]["minecraft:behavior.move_to_block"].target_blocks.includes(marker.description.identifier));
assert(json.has(path.join("packs/living_villages_bp",marker.components["minecraft:loot"])));
for(const event of ["travel","work","finish"]) assert(entity.events[`living_villages:${event}`]);
const merchant=json.get("packs/living_villages_bp/entities/merchant.json")["minecraft:entity"];
assert.equal(merchant.description.identifier,json.get("packs/living_villages_rp/entity/merchant.entity.json")["minecraft:client_entity"].description.identifier);
assert(json.has(path.join("packs/living_villages_bp",merchant.components["minecraft:economy_trade_table"].table)));
assert(!all.some(p=>p.includes("/biomes/") || p.includes("/worldgen/")),"Prototype must not override vanilla world generation");
execFileSync(process.execPath,["tools/generate_supply_graph.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_lighting.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_catalog.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_rooms.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_stumps.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_machinery.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_jobs.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_insignia.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_pillager_style.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_gravestones.mjs","--check"],{stdio:"pipe"});
execFileSync(process.execPath,["tools/generate_caravans.mjs","--check"],{stdio:"pipe"});
console.log(`Checked ${json.size} JSON files, script syntax/imports, manifests, UUIDs and resident references.`);

const guideChecker=sourceOnly?fileURLToPath(new URL("./guidebook/check.mjs",import.meta.url)):"tools/guidebook/check.mjs";
execFileSync(process.execPath,[guideChecker,...args],{stdio:"inherit"});
if(sourceOnly)console.log("DEFERRED: generated guide HTML/manifest, illustration assets/hashes and verified PDF freshness. No guide or release artifacts were written; run npm run check for the full artifact gate.");
