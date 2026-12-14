// Shared source of truth for the nine custom stump blocks and their model.
import fs from "node:fs";
import path from "node:path";
import {TREE_SPECIES} from "../packs/living_villages_bp/scripts/trees.js";
const output=new Map(),json=(name,value)=>output.set(name,JSON.stringify(value,null,2)+"\n");
const face=(material,size=[16,16],uv=[0,0])=>({uv,uv_size:size,material_instance:material});
const cube=(origin,size,top="bark")=>({origin,size,uv:{north:face("bark",[size[0],size[1]],[(16-size[0])/2,16-origin[1]-size[1]]),south:face("bark",[size[0],size[1]],[(16-size[0])/2,16-origin[1]-size[1]]),east:face("bark",[size[2],size[1]],[(16-size[2])/2,16-origin[1]-size[1]]),west:face("bark",[size[2],size[1]],[(16-size[2])/2,16-origin[1]-size[1]]),up:face(top),down:face("end")}});
json("packs/living_villages_rp/models/blocks/stump.geo.json",{
  format_version:"1.12.0",
  "minecraft:geometry":[{description:{identifier:"geometry.living_villages.stump",texture_width:16,texture_height:16,visible_bounds_width:2,visible_bounds_height:1,visible_bounds_offset:[0,0.375,0]},
    bones:[{name:"stump",pivot:[0,0,0],cubes:[
      cube([-8,0,-8],[16,1,16]),cube([-7.5,1,-7.5],[15,1,15]),cube([-7,2,-7],[14,1,14]),cube([-6,3,-6],[12,9,12],"end")
    ]}]}]
});
for(const wood of TREE_SPECIES) {
  const material=texture=>({texture,render_method:"opaque",ambient_occlusion:true,face_dimming:true});
  json("packs/living_villages_bp/blocks/"+wood+"_stump.json",{
    format_version:"1.21.90",
    "minecraft:block":{description:{identifier:"living_villages:"+wood+"_stump",menu_category:{category:"nature"}},components:{
      "minecraft:display_name":wood.split("_").map(w=>w[0].toUpperCase()+w.slice(1)).join(" ")+" Stump",
      "minecraft:geometry":"geometry.living_villages.stump",
      "minecraft:material_instances":{"*":material(wood+"_log_side"),bark:material(wood+"_log_side"),end:material(wood+"_log_top")},
      "minecraft:collision_box":{origin:[-8,0,-8],size:[16,12,16]},
      "minecraft:selection_box":{origin:[-8,0,-8],size:[16,12,16]},
      "minecraft:destructible_by_mining":{seconds_to_destroy:2},
      "tag:wood":{},"tag:minecraft:is_axe_item_destructible":{},
      "minecraft:destructible_by_explosion":{explosion_resistance:2},
      "minecraft:light_dampening":0,
      "minecraft:loot":"loot_tables/blocks/"+wood+"_stump.json"
    }}
  });
  json("packs/living_villages_bp/loot_tables/blocks/"+wood+"_stump.json",{pools:[{rolls:1,entries:[{type:"item",name:"minecraft:"+wood+"_planks",weight:1,functions:[{function:"set_count",count:2}]}]}]});
}
const blocks=JSON.parse(fs.readFileSync("packs/living_villages_rp/blocks.json","utf8"));
for(const wood of TREE_SPECIES)blocks["living_villages:"+wood+"_stump"]={sound:"wood"};json("packs/living_villages_rp/blocks.json",blocks);
for(const [name,value] of output) {
  if(process.argv.includes("--check")) {if(fs.readFileSync(name,"utf8")!==value)throw new Error("Stale stump asset "+name);}
  else {fs.mkdirSync(path.dirname(name),{recursive:true});fs.writeFileSync(name,value);}
}
console.log((process.argv.includes("--check") ? "Verified " : "Generated ")+TREE_SPECIES.length+" custom stump blocks, loot tables and shared geometry.");
