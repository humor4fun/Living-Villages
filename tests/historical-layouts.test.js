import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import {createHash} from "node:crypto";
import {blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
const baseline=JSON.parse(fs.readFileSync(new URL("./historical-layouts-v010.json",import.meta.url),"utf8"));
test("Historical layouts: all original v0.10 plans, decoration versions and sampled castle seeds remain byte-identical",()=>{
  assert.equal(baseline.commit,"09db2427a14e69fcd8694077b02a5cfb0865fd0d");
  for(const [key,expected] of Object.entries(baseline.hashes)) {
    const [id,variant,seed,decor]=key.split(":");
    assert.equal(createHash("sha256").update(JSON.stringify(blueprint(id,variant,null,Number(seed),Number(decor)))).digest("hex"),expected,key);
  }
});
