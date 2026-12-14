import test from "node:test";
import assert from "node:assert/strict";
import {VARIANTS,CATALOG_VARIANTS,blueprint,inspectSite,MAX_PLAN_CELLS} from "../packs/living_villages_bp/scripts/blueprints.js";
import {EXPANSION_VARIANTS,HOUSE_STYLES} from "../packs/living_villages_bp/scripts/architecture-catalog.js";
import {designMetadata} from "../packs/living_villages_bp/scripts/design-metadata.js";
import {PROJECTS,createVillage,chooseProject,nextProject,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";
import {PALETTES} from "../packs/living_villages_bp/scripts/palettes.js";
import {navigate} from "./navigation.mjs";
import {permutation} from "./fixtures.mjs";
function sameBill(a,b){assert.deepEqual(Object.keys(a).sort(),Object.keys(b).sort());for(const key of Object.keys(a))assert(Math.abs(a[key]-b[key])<1e-7,key);}
const finish=job=>{let step;do{step=job.next();}while(!step.done);return step.value;};
test("Catalog: every structure has three to five active, structurally distinct designs",()=>{
  assert.equal(Object.keys(HOUSE_STYLES).length,10);assert.equal(Object.keys(CATALOG_VARIANTS).length,86);
  for(const [id,variants] of Object.entries(CATALOG_VARIANTS)) {
    assert(variants.length>=3 && variants.length<=5,id);
    const shapes=variants.map(v=>{const p=blueprint(id,v);return `${p.width},${p.depth},${p.height}:`+p.blocks.filter(b=>b.type!=="minecraft:air").map(b=>`${b.x},${b.y},${b.z}`).join(";");});
    assert.equal(new Set(shapes).size,variants.length,id+" variants must change geometry, not merely color");
  }
});
for(const [id,variants] of Object.entries(EXPANSION_VARIANTS))for(const variant of variants)test(`Architecture ${id}:${variant}: connected rooms, supported floor access, usable furniture and chests`,()=>{
  const p=blueprint(id,variant,null,0,1),n=navigate(p);
  assert(p.blocks.length<=MAX_PLAN_CELLS);assert.equal(n.cells.size,p.width*p.height*p.depth);
  for(const r of p.rooms ?? [])assert(n.visited.has(Object.values(r.point).join(",")),r.name+" is reachable");
  for(const point of p.viewpoints ?? [])assert(n.visited.has(`${point.x},${point.y},${point.z}`),"Viewing terrace is reachable");
  for(const bed of p.beds) {
    assert.equal(n.get(bed.x,bed.y,bed.z).type,"minecraft:bed");assert.equal(n.get(bed.x,bed.y,bed.z+1).type,"minecraft:bed");
    assert([[1,0],[-1,0],[0,-1]].some(([dx,dz])=>n.visited.has(`${bed.x+dx},${bed.y},${bed.z+dz}`)),"Bed has an accessible side");
  }
  for(const ladder of p.ladders)for(let y=ladder.fromY;y<=ladder.toY;y++) {
    assert.equal(n.get(ladder.x,y,ladder.z).type,"minecraft:ladder");assert(![undefined,"minecraft:air","minecraft:water"].includes(n.get(ladder.x+ladder.support.dx,y,ladder.z+ladder.support.dz)?.type));
  }
  for(const job of p.workplaces)assert(n.visited.has(`${job.x},${job.y},${job.z}`),"Worker can stand near workstation");
  assert(p.containers.length>0);
  for(const chest of p.containers) {
    assert.equal(n.get(chest.x,chest.y,chest.z).type,"minecraft:chest");assert.equal(n.get(chest.x,chest.y+1,chest.z).type,"minecraft:air","Chest lid opens");
    assert([[1,0],[-1,0],[0,1],[0,-1]].some(([dx,dz])=>n.visited.has(`${chest.x+dx},${chest.y},${chest.z+dz}`)),"Chest is accessible");
  }
  const meta=designMetadata(id,variant,null,0,1);
  assert.deepEqual(meta.beds,p.beds);assert.deepEqual(meta.containers,p.containers);assert.equal(meta.roomCount,p.rooms?.length ?? 0);
  sameBill(billOfMaterials(meta),billOfMaterials(p));
});
test("Homes and estates meet physical room/floor minimums, including basements and yards",()=>{
  for(const id of [...Object.keys(HOUSE_STYLES),"cottage","hut","mansion","mini_mansion"])for(const variant of CATALOG_VARIANTS[id]) {
    const p=blueprint(id,variant),large=id==="mansion",mini=id==="mini_mansion";
    assert(p.rooms.length>=(large ? 50 : mini ? 10 : 2));
    assert(p.floors>=(large ? 4 : mini ? 3 : 1) && p.floors<=(large ? 10 : mini ? 7 : 6));
    if(mini)assert(p.rooms.length<=50);
    assert(p.basementFloors<=1);if(p.basementFloors)assert.equal(p.entry.y,5);
    if(large || mini)assert(p.yards.some(y=>y.foliage && y.path && ["front_yard","courtyard"].includes(y.kind)));
    // Count disjoint enclosed room interiors, rather than counting corridors.
    for(let i=0;i<p.rooms.length;i++)for(let j=i+1;j<p.rooms.length;j++) {
      const a=p.rooms[i],b=p.rooms[j];if(a.y===b.y)assert(a.x1<=b.x0 || b.x1<=a.x0 || a.z1<=b.z0 || b.z1<=a.z0,"Room interiors do not overlap");
    }
  }
});
test("Modular castles vary by persisted seed and always connect hall, treasury and optional wings",()=>{
  const optional=new Set();
  for(const variant of CATALOG_VARIANTS.castle) {
    const signatures=new Set();
    for(let seed=1;seed<=12;seed++) {
      const p=blueprint("castle",variant,null,seed,1),n=navigate(p);
      assert(p.rooms.some(r=>["great_room","throne_room"].includes(r.name)));assert(p.rooms.some(r=>["treasury","storehouse"].includes(r.name)));
      assert.equal(p.modules.filter(m=>["spire","tower"].includes(m.kind)).length,4);
      for(const r of p.rooms)assert(n.visited.has(Object.values(r.point).join(",")),variant+":"+seed+":"+r.name);
      for(const m of p.modules)optional.add(m.kind);
      signatures.add(JSON.stringify(p.modules));
      assert.deepEqual(designMetadata("castle",variant,null,seed,1).beds,p.beds);
    }
    assert(signatures.size>=6,variant+" has real module variation");
  }
  for(const room of ["jail","stable","kitchen","barracks","library"])assert(optional.has(room));
  const v=createVillage({x:150,y:64,z:200});assert(chooseProject(v,"castle","spiral_citadel"));
  const before=nextProject(v),restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];
  assert.equal(nextProject(restored).layoutSeed,before.layoutSeed);assert.deepEqual(nextProject(restored).needs,before.needs);
});
test("Basement and hillside excavation accepts ordinary terrain while rejecting valuables, storage and liquids",()=>{
  const hill=blueprint("house_hillside","cellar"),flat=blueprint("house_stone","cellar"),origin={x:0,y:59,z:0};
  let obstacle;
  const read=p=>({typeId:obstacle && p.x===10 && p.y===65 && p.z===10 ? obstacle : p.y<=63+(p.z>=3 ? 6 : 0) ? "minecraft:stone" : "minecraft:air",getComponent(){return undefined;}});
  assert(finish(inspectSite(read,origin,hill)));assert(!finish(inspectSite(read,origin,flat)));
  for(const type of ["minecraft:diamond_ore","minecraft:chest","minecraft:water","minecraft:oak_log","minecraft:stone_bricks"]) {obstacle=type;assert(!finish(inspectSite(read,origin,hill)),type);}
  obstacle=undefined;assert(!finish(inspectSite(read,{...origin,y:-65},hill)));
});
test("Decorations preserve historical blueprints and all fourteen biome material budgets",()=>{
  const before=JSON.stringify(blueprint("cottage","legacy"));blueprint("cottage","legacy",null,0,1);assert.equal(JSON.stringify(blueprint("cottage","legacy")),before);
  for(const id of ["mansion","castle","house_hillside","school","kennel"])for(const palette of Object.values(PALETTES)) {
    const variant=CATALOG_VARIANTS[id][0],p=blueprint(id,variant,palette,0,1),meta=designMetadata(id,variant,palette,0,1);
    sameBill(billOfMaterials(meta),billOfMaterials(p));assert(p.containers.length);
  }
});
test("Open shafts: every spiral step and elevated landing is reachable without intermediate floor slabs",()=>{
  for(const [id,variant] of [["windmill","tower_mill"],["observatory","star_tower"],["lookout","spiral_watch"],["spire","sky_spiral"],...CATALOG_VARIANTS.castle.map(v=>["castle",v])])for(const seed of id==="castle" ? [1,17,917] : [0]) {
    const p=blueprint(id,variant,null,seed,1),n=navigate(p),spirals=p.stairs.filter(s=>s.kind==="spiral");
    assert(spirals.length);assert.equal(p.openShafts.length,spirals.length);
    for(const stair of spirals)for(const step of stair.steps)assert(n.visited.has(Object.values(step).join(",")),id+":"+variant+":"+JSON.stringify(step));
    for(const shaft of p.openShafts) {
      assert(shaft.clearHeight>=11);
      for(let y=shaft.fromY+3;y<shaft.toY-3;y++) {
        let air=0;for(let x=shaft.x-2;x<=shaft.x+2;x++)for(let z=shaft.z-2;z<=shaft.z+2;z++)if(n.get(x,y,z).type==="minecraft:air")air++;
        assert(air>=10,"Shaft stays open between individual stair steps");
      }
    }
    if(id!=="castle")assert.equal(p.floors,2,"Two furnished floors separated by an open shaft");
    assert.deepEqual(designMetadata(id,variant,null,seed,1).openShafts,p.openShafts);
  }
});
