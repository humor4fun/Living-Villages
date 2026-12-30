// Original code-built machinery models using existing vanilla material slots.
import fs from "node:fs";
import path from "node:path";
import {DIRECTIONS,MACHINE,PIPE_AXES,ELBOWS,BEND} from "../packs/living_villages_bp/scripts/machinery.js";
import {PUMP_IDS,PUMP_MATERIALS,pumpRecipes,pumpTier,pumpSpeed} from "../packs/living_villages_bp/scripts/pump-tiers.js";
const output=new Map(),json=(name,value)=>output.set(name,JSON.stringify(value,null,2)+"\n");
const cube=(origin,size,material="body")=>({origin,size,uv:Object.fromEntries(["north","south","east","west","up","down"].map(face=>[face,{uv:[0,0],uv_size:[16,16],material_instance:material}]))});
const model=(name,cubes)=>({description:{identifier:"geometry.living_villages."+name,texture_width:16,texture_height:16,visible_bounds_width:2,visible_bounds_height:2,visible_bounds_offset:[0,0.5,0]},bones:[{name:"body",pivot:[0,0,0],cubes}]});
const frame=[];
for(const x of [-8,6])for(const z of [-8,6])frame.push(cube([x,0,z],[2,16,2],"accent"));
for(const y of [0,14])for(const z of [-8,6])frame.push(cube([-8,y,z],[16,2,2],"accent"));
for(const y of [0,14])for(const x of [-8,6])frame.push(cube([x,y,-8],[2,2,16],"accent"));
const pipeBoxes={y:{origin:[-3,0,-3],size:[6,16,6]},x:{origin:[-8,5,-3],size:[16,6,6]},z:{origin:[-3,5,-8],size:[6,6,16]}};
const pipeModel=axis=>{const box=pipeBoxes[axis],part=cube(box.origin,box.size);for(const face of PIPE_AXES[axis])part.uv[face].material_instance="accent";return model(axis==="y"?"item_pipe":"item_pipe_"+axis,[part]);};
const geometries=[model("quarry_frame",frame),...Object.keys(PIPE_AXES).map(pipeModel),model("quarry",[cube([-8,0,-8],[16,10,16]),cube([-6,10,-6],[12,2,12],"accent"),cube([-2,12,-2],[4,4,4],"shaft"),...[-6,4].flatMap(x=>[-6,4].map(z=>cube([x,12,z],[2,4,2])))] )];
function rotate(origin,size,direction) {
  const transform=([x,y,z])=>{
    y-=8;
    const p=direction==="south" ? [x,y,z] : direction==="north" ? [-x,y,-z] : direction==="east" ? [z,y,-x] : direction==="west" ? [-z,y,x] : direction==="up" ? [x,z,-y] : [x,-z,y];
    return [p[0],p[1]+8,p[2]];
  };
  const points=[];for(const dx of [0,size[0]])for(const dy of [0,size[1]])for(const dz of [0,size[2]])points.push(transform([origin[0]+dx,origin[1]+dy,origin[2]+dz]));
  const min=[0,1,2].map(i=>Math.min(...points.map(p=>p[i]))),max=[0,1,2].map(i=>Math.max(...points.map(p=>p[i])));
  return {origin:min,size:max.map((n,i)=>n-min[i])};
}
for(const direction of Object.keys(DIRECTIONS)) {
  const parts=[cube([-5,3,-5],[10,10,10]),cube([-3,5,-8],[6,6,16],"shaft"),cube([-1,13,-3],[2,1,7],"accent"),cube([-3,13,1],[6,1,2],"accent"),cube([-2,13,3],[4,1,2],"accent"),cube([-1,13,5],[2,1,2],"accent")];
  for(const [state,z] of [["idle",-1],["extracting",-5],["pushing",3],["waiting",-1]]) {
    // External gold collar slides on the shaft; raised latch marks stopped waiting.
    const mechanism=[cube([-6,2,z],[12,12,2],"accent"),cube([6,state==="waiting"?11:6,-1],[1,3,2],"shaft")];
    geometries.push(model("item_pump_"+direction+(state==="idle"?"":"_"+state),[...parts,...mechanism].map(c=>({...c,...rotate(c.origin,c.size,direction)}))));
  }
}
// Small tracer beside the opaque pipe, driven by the actual custody carrier's position.
json("packs/living_villages_rp/models/entity/pump_packet.geo.json",{format_version:"1.12.0","minecraft:geometry":[{description:{identifier:"geometry.living_villages.pump_packet",texture_width:16,texture_height:16,visible_bounds_width:2,visible_bounds_height:2,visible_bounds_offset:[0,.5,0]},bones:[{name:"tracer",pivot:[0,0,0],cubes:[{origin:[4,4,4],size:[2,2,2],uv:[0,0]}]}]}]});
const material=texture=>({texture,render_method:"opaque",ambient_occlusion:true,face_dimming:true});
for(const [kind,id] of [...Object.entries(MACHINE),...PUMP_IDS.slice(1).map(id=>["pump",id])]) {
  const name=id.split(":")[1],pump=kind==="pump";
  const block={description:{identifier:id,menu_category:{category:"construction"},...(pump ? {states:{"living_villages:direction":Object.keys(DIRECTIONS),"living_villages:motion":["idle","extracting","pushing","waiting"]}} : {})},components:{
    "minecraft:display_name":({quarry:"Framed Quarry",frame:"Quarry Frame",pipe:"Item Pipe",pump:"Directional Item Pump"})[kind]+(pump?` · Tier ${pumpTier(id)} · ${pumpSpeed(pumpTier(id))} blocks/s`:""),
    "minecraft:geometry":"geometry.living_villages."+(pump ? "item_pump_north" : name),
    "minecraft:material_instances":{"*":material("iron_block"),body:material(pump?PUMP_MATERIALS[pumpTier(id)-1]:"iron_block"),accent:material("gold_block"),shaft:material("stone")},
    "minecraft:destructible_by_mining":{seconds_to_destroy:kind==="quarry" ? 3 : 1},"tag:minecraft:is_pickaxe_item_destructible":{},
    "minecraft:destructible_by_explosion":{explosion_resistance:6},"minecraft:light_dampening":0,
    "minecraft:loot":"loot_tables/blocks/"+name+".json"
  }};
  if(kind==="pipe") {
    block.description.traits={"minecraft:placement_position":{enabled_states:["minecraft:block_face"]}};
    for(const name of ["minecraft:collision_box","minecraft:selection_box"])block.components[name]=pipeBoxes.y;
    block.description.states={[BEND]:Array.from({length:13},(_,i)=>i)};
    block.permutations=Object.entries(PIPE_AXES).map(([axis,faces])=>({condition:`q.block_state('${BEND}') == 0 && (`+faces.map(face=>`q.block_state('minecraft:block_face') == '${face}'`).join(" || ")+")",components:{"minecraft:geometry":"geometry.living_villages."+(axis==="y"?"item_pipe":"item_pipe_"+axis),"minecraft:collision_box":pipeBoxes[axis],"minecraft:selection_box":pipeBoxes[axis]}}));
    for(const [i,ports] of ELBOWS.entries()){
      const name="item_pipe_bend_"+(i+1);
      const origin=[-3,5,-3],size=[6,6,6],parts=[cube([...origin],[...size])];
      for(const port of ports){
        const vector=Object.values(DIRECTIONS[port]),axis=vector.findIndex(n=>n!==0);
        const start=[-3,5,-3],arm=[6,6,6];
        start[axis]+=vector[axis]<0?-5:6;
        arm[axis]=5;
        const part=cube(start,arm);
        part.uv[port].material_instance="accent";
        parts.push(part);
        if(vector[axis]<0)origin[axis]-=5;
        size[axis]+=5;
      }
      geometries.push(model(name,parts));
      // Bedrock exposes a single axis-aligned box per permutation.
      const bounds={origin,size};
      block.permutations.push({condition:`q.block_state('${BEND}') == ${i+1}`,components:{
        "minecraft:geometry":"geometry.living_villages."+name,
        "minecraft:collision_box":bounds,"minecraft:selection_box":bounds
      }});
    }
  }
  if(pump)block.permutations=Object.keys(DIRECTIONS).flatMap(d=>["idle","extracting","pushing","waiting"].map(state=>({condition:`q.block_state('living_villages:direction') == '${d}' && q.block_state('living_villages:motion') == '${state}'`,components:{"minecraft:geometry":"geometry.living_villages.item_pump_"+d+(state==="idle"?"":"_"+state)}})));
  json("packs/living_villages_bp/blocks/"+name+".json",{format_version:"1.21.90","minecraft:block":block});
  json("packs/living_villages_bp/loot_tables/blocks/"+name+".json",{pools:[{rolls:1,entries:[{type:"item",name:id,weight:1}]}]});
}
json("packs/living_villages_rp/models/blocks/machinery.geo.json",{format_version:"1.12.0","minecraft:geometry":geometries});
const recipes={quarry:{pattern:["IRI","IPI","IFI"],key:{I:"iron_ingot",R:"redstone",P:"diamond_pickaxe",F:"furnace"},count:1},frame:{pattern:["NNN","NSN","NNN"],key:{N:"iron_nugget",S:"stick"},count:8},pipe:{pattern:["IGI","G G","IGI"],key:{I:"iron_ingot",G:"glass"},count:16},pump:{pattern:["IRI","IPI","IRI"],key:{I:"iron_ingot",R:"redstone",P:"piston"},count:1}};
for(const [kind,r] of Object.entries(recipes))json("packs/living_villages_bp/recipes/"+kind+".json",{format_version:"1.21.90","minecraft:recipe_shaped":{description:{identifier:MACHINE[kind]},tags:["crafting_table"],pattern:r.pattern,key:Object.fromEntries(Object.entries(r.key).map(([k,item])=>[k,{item:"minecraft:"+item}])),unlock:[{item:"minecraft:iron_ingot"}],result:{item:MACHINE[kind],count:r.count}}});
for(const r of pumpRecipes.slice(1))json("packs/living_villages_bp/recipes/pump_tier"+r.tier+".json",{format_version:"1.21.90","minecraft:recipe_shaped":{description:{identifier:r.id},tags:["crafting_table"],pattern:r.pattern,key:Object.fromEntries(Object.entries(r.key).map(([k,item])=>[k,{item}])),unlock:[{item:r.key.P}],result:{item:r.id,count:1}}});
const blocks=JSON.parse(fs.readFileSync("packs/living_villages_rp/blocks.json","utf8"));for(const id of [...Object.values(MACHINE),...PUMP_IDS.slice(1)])blocks[id]={sound:"metal"};json("packs/living_villages_rp/blocks.json",blocks);
for(const [name,value] of output) {
  if(process.argv.includes("--check")){if(fs.readFileSync(name,"utf8")!==value)throw new Error("Stale machinery asset "+name);}
  else {fs.mkdirSync(path.dirname(name),{recursive:true});fs.writeFileSync(name,value);}
}
console.log((process.argv.includes("--check") ? "Verified" : "Generated")+" quarry, frame, six-direction pump, pipes, recipes and loot.");
