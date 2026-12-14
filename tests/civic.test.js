import test from "node:test";
import assert from "node:assert/strict";
import {blueprint} from "../packs/living_villages_bp/scripts/blueprints.js";
import {CIVIC_VARIANTS} from "../packs/living_villages_bp/scripts/civic.js";
import {projectFor,createVillage,chooseProject,parseState,SCHEMA} from "../packs/living_villages_bp/scripts/domain.js";
import {billOfMaterials} from "../packs/living_villages_bp/scripts/economy.js";

// Conservative voxel access check, not a substitute for Bedrock collision tests.
function navigation(plan,openGates=true) {
  const cells=new Map(plan.blocks.map(b=>[`${b.x},${b.y},${b.z}`,b]));
  const get=(x,y,z)=>cells.get(`${x},${y},${z}`);
  const free=(x,y,z)=>y>=plan.height || ["minecraft:air","minecraft:ladder","minecraft:wooden_door"].includes(get(x,y,z)?.type) || (openGates && get(x,y,z)?.type==="minecraft:fence_gate");
  const viable=(x,y,z)=>{
    if(x<0 || x>=plan.width || z<0 || z>=plan.depth || y<1 || y>=plan.height || !free(x,y,z) || !free(x,y+1,z))return false;
    const feet=get(x,y,z)?.type,below=get(x,y-1,z)?.type;
    return feet==="minecraft:ladder" || ![undefined,"minecraft:air","minecraft:ladder","minecraft:water"].includes(below);
  };
  const visited=new Set(),queue=[];
  for(let x=0;x<plan.width;x++)for(const z of [0,plan.depth-1])if(viable(x,1,z))queue.push([x,1,z]);
  for(let z=0;z<plan.depth;z++)for(const x of [0,plan.width-1])if(viable(x,1,z))queue.push([x,1,z]);
  while(queue.length) {
    const [x,y,z]=queue.shift(),key=`${x},${y},${z}`;if(visited.has(key))continue;visited.add(key);
    for(const [dx,dz] of [[1,0],[-1,0],[0,1],[0,-1]])for(const dy of [0,1,-1]) {
      if(dy===1 && !free(x,y+2,z))continue;
      const next=[x+dx,y+dy,z+dz];
      if(viable(...next) && !visited.has(next.join(",")))queue.push(next);
    }
    for(const dy of [1,-1])if((get(x,y,z)?.type==="minecraft:ladder" || get(x,y+dy,z)?.type==="minecraft:ladder") && viable(x,y+dy,z) && !visited.has(`${x},${y+dy},${z}`))queue.push([x,y+dy,z]);
  }
  return {get,visited};
}
for(const [id,variants] of Object.entries(CIVIC_VARIANTS))for(const variant of variants) {
  test(`${id}:${variant}: supported access, clear gate passages and low material cost`,()=>{
    const p=blueprint(id,variant),nav=navigation(p);
    for(const ladder of p.ladders)for(let y=ladder.fromY;y<=ladder.toY;y++) {
      assert.equal(nav.get(ladder.x,y,ladder.z).type,"minecraft:ladder");
      assert(![undefined,"minecraft:air","minecraft:water"].includes(nav.get(ladder.x+ladder.support.dx,y,ladder.z+ladder.support.dz)?.type),"Ladder has backing at every level");
    }
    for(const point of p.viewpoints)assert(nav.visited.has(`${point.x},${point.y},${point.z}`),"A player can climb to the viewing platform");
    for(const passage of p.passages)for(let z=passage.fromZ;z<=passage.toZ;z++)assert(nav.visited.has(`${passage.x},${passage.y},${z}`),"Opening the gate leaves a complete passage");
    const bill=billOfMaterials(p),project=projectFor(id,variant);
    for(const [material,n] of Object.entries(project.needs))assert(n/bill[material]<0.30);
    assert(p.blocks.length<=1200);
  });
}
test("A walled courtyard blocks the ground entrance until its gate is opened",()=>{
  const p=blueprint("wall","compound");
  assert(!navigation(p,false).visited.has("7,1,7"));
  assert(navigation(p,true).visited.has("7,1,7"));
});
test("Reinforced armory has a small optional iron-block contribution",()=>{
  assert.equal(projectFor("armory","reinforced").needs["minecraft:iron_block"],1);
  assert(!projectFor("armory","storehouse").needs["minecraft:iron_block"]);
});
test("New civic projects preserve existing schema-3 villages and selected variants",()=>{
  const v=createVillage({x:5,y:64,z:6});v.completed=[{id:"cottage",variant:"legacy",origin:{x:30,y:63,z:6}}];
  assert(chooseProject(v,"lookout","stone"));
  const restored=parseState(JSON.stringify({schema:SCHEMA,villages:[v]})).villages[0];
  assert.equal(restored.project.variant,"stone");assert.equal(restored.completed[0].id,"cottage");
});
