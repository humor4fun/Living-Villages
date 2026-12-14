import fs from "node:fs";
import path from "node:path";
import {PILLAGER_STANDARD} from "../packs/living_villages_bp/scripts/pillager-style.js";
const output=new Map(),json=(name,value)=>output.set(name,JSON.stringify(value,null,2)+"\n");
const face=material=>({uv:[0,0],uv_size:[16,16],material_instance:material});
const cube=(origin,size,material)=>({origin,size,uv:Object.fromEntries(["north","south","east","west","up","down"].map(dir=>[dir,face(material)]))});
const cubes=[cube([-.5,0,.5],[1,16,1],"pole"),cube([-6,4,-.5],[12,11,1],"cloth"),cube([-4,6,-.7],[8,7,.2],"face"),cube([-3,10,-.9],[2,1,.2],"ink"),cube([1,10,-.9],[2,1,.2],"ink"),cube([-.5,7,-.9],[1,3,.2],"ink"),cube([-2,6,-.9],[4,1,.2],"ink")];
json("packs/living_villages_rp/models/blocks/pillager_standard.geo.json",{format_version:"1.12.0","minecraft:geometry":[{description:{identifier:"geometry.living_villages.pillager_standard",texture_width:16,texture_height:16,visible_bounds_width:1,visible_bounds_height:1,visible_bounds_offset:[0,.5,0]},bones:[{name:"standard",pivot:[0,0,0],cubes}]}]});
const material=texture=>({texture,render_method:"opaque",ambient_occlusion:true,face_dimming:true});
json("packs/living_villages_bp/blocks/pillager_standard.json",{format_version:"1.21.90","minecraft:block":{description:{identifier:PILLAGER_STANDARD,menu_category:{category:"construction"}},components:{
 "minecraft:display_name":"Illager Standard","minecraft:geometry":"geometry.living_villages.pillager_standard",
 "minecraft:material_instances":{"*":material("wool_colored_gray"),pole:material("dark_oak_log_side"),cloth:material("wool_colored_gray"),face:material("wool_colored_silver"),ink:material("wool_colored_black")},
 "minecraft:collision_box":false,"minecraft:selection_box":{origin:[-6,0,-1],size:[12,16,3]},"minecraft:destructible_by_mining":{seconds_to_destroy:.5},"minecraft:destructible_by_explosion":{explosion_resistance:1},"minecraft:light_dampening":0,"minecraft:loot":"loot_tables/blocks/pillager_standard.json","tag:wood":{},"tag:minecraft:is_axe_item_destructible":{}
}}});
json("packs/living_villages_bp/loot_tables/blocks/pillager_standard.json",{pools:[{rolls:1,entries:[{type:"item",name:PILLAGER_STANDARD,weight:1}]}]});
json("packs/living_villages_bp/recipes/pillager_standard.json",{format_version:"1.20.10","minecraft:recipe_shapeless":{description:{identifier:PILLAGER_STANDARD},tags:["crafting_table"],ingredients:[{item:"minecraft:gray_wool"},{item:"minecraft:stick"}],result:{item:PILLAGER_STANDARD,count:2},unlock:[{item:"minecraft:gray_wool"}]}});
const blocks=JSON.parse(fs.readFileSync("packs/living_villages_rp/blocks.json","utf8"));blocks[PILLAGER_STANDARD]={sound:"cloth"};json("packs/living_villages_rp/blocks.json",blocks);
for(const [name,value] of output){if(process.argv.includes("--check")){if(fs.readFileSync(name,"utf8")!==value)throw new Error("Stale pillager style asset "+name);}else{fs.mkdirSync(path.dirname(name),{recursive:true});fs.writeFileSync(name,value);}}
console.log((process.argv.includes("--check") ? "Verified " : "Generated ")+"original illager standard, geometry, native materials, loot and recipe.");
