import fs from "node:fs";
import path from "node:path";
import {JOBS,SPECIALISTS,JOB_ORDER,CUSTOM_RESIDENT,workplacesFor} from "../packs/living_villages_bp/scripts/jobs.js";
import {CATALOG_VARIANTS} from "../packs/living_villages_bp/scripts/blueprints.js";
import {PROJECTS} from "../packs/living_villages_bp/scripts/domain.js";
const output=new Map(),json=(name,value)=>output.set(name,JSON.stringify(value,null,2)+"\n");
const roles=["citizen",...JOB_ORDER],groups={},events={};
for(const [i,role] of roles.entries()) {
  groups["living_villages:job_"+role]={"minecraft:variant":{value:i},...(role==="citizen" ? {} : {"minecraft:economy_trade_table":{display_name:"living_villages.job."+role,table:"trading/jobs/"+role+".json",new_screen:true,persist_trades:true}})};
  events["living_villages:job_"+role]={remove:{component_groups:roles.map(r=>"living_villages:job_"+r)},add:{component_groups:["living_villages:job_"+role]}};
  if(role!=="citizen")json("packs/living_villages_bp/trading/jobs/"+role+".json",{tiers:[{trades:JOBS[role].offers.map(o=>{
    const item=o.item.includes(":") ? o.item : "minecraft:"+o.item,emerald={item:"minecraft:emerald",quantity:o.buy ? 1 : o.price ?? 1},goods={item,quantity:o.n};
    return {wants:[o.buy ? goods : emerald],gives:[o.buy ? emerald : goods],max_uses:16,reward_exp:false};
  })}]});
}
for(let i=0;i<7;i++){groups["living_villages:style_"+i]={"minecraft:mark_variant":{value:i}};events["living_villages:style_"+i]={remove:{component_groups:Array.from({length:7},(_,n)=>"living_villages:style_"+n)},add:{component_groups:["living_villages:style_"+i]}};}
const movement=(targets,stay)=>({priority:4,speed_multiplier:1,search_range:96,search_height:48,goal_radius:2,target_offset:[.5,1,.5],target_selection_method:"nearest",tick_interval:80,stay_duration:stay,target_blocks:targets});
const allStations=[...new Set(Object.values(JOBS).flatMap(j=>j.stations))];
groups["living_villages:work"]={"minecraft:behavior.move_to_block":movement(allStations,120)};
groups["living_villages:home"]={"minecraft:behavior.move_to_block":movement(["minecraft:bed"],1000)};
groups["living_villages:gather"]={"minecraft:behavior.move_to_block":movement(["minecraft:bell","minecraft:composter"],120)};
groups["living_villages:resupply"]={"minecraft:trade_resupply":{}};
// Each specialist searches for their relevant fixtures during the work phase.
// Group order doesn't select a job: explicit script events select one work goal.
for(const role of Object.keys(JOBS))groups["living_villages:work_"+role]={"minecraft:behavior.move_to_block":movement(JOBS[role].stations,120)};
const schedules=["living_villages:work","living_villages:home","living_villages:gather","living_villages:resupply",...Object.keys(JOBS).map(r=>"living_villages:work_"+r)];
for(const phase of ["home","gather","work"])events["living_villages:"+phase]={remove:{component_groups:schedules},add:{component_groups:["living_villages:"+phase]}};
for(const role of Object.keys(JOBS))events["living_villages:work_"+role]={remove:{component_groups:schedules},add:{component_groups:["living_villages:work_"+role]}};
events["living_villages:prepare_resupply"]={remove:{component_groups:["living_villages:resupply"]}};
events["living_villages:resupply"]={add:{component_groups:["living_villages:resupply"]}};
events["minecraft:entity_spawned"]={add:{component_groups:["living_villages:job_citizen","living_villages:style_0","living_villages:gather"]}};
json("packs/living_villages_bp/entities/resident.json",{format_version:"1.21.90","minecraft:entity":{
  description:{identifier:CUSTOM_RESIDENT,is_spawnable:true,is_summonable:true},component_groups:groups,
  components:{"minecraft:annotation.open_door":{},"minecraft:behavior.avoid_mob_type":{priority:1,entity_types:[{filters:{any_of:[{test:"is_family",subject:"other",value:"zombie"},{test:"is_family",subject:"other",value:"illager"}]},max_dist:8,walk_speed_multiplier:1,sprint_speed_multiplier:1.4}]},"minecraft:type_family":{family:["living_villages_resident","villager","mob"]},"minecraft:health":{value:20,max:20},"minecraft:collision_box":{width:.6,height:1.9},"minecraft:physics":{},"minecraft:persistent":{},"minecraft:nameable":{},"minecraft:movement":{value:.3},"minecraft:movement.basic":{},"minecraft:jump.static":{},"minecraft:navigation.walk":{avoid_water:true,can_open_doors:true,can_pass_doors:true,can_path_over_water:false},"minecraft:home":{restriction_radius:12,restriction_type:"random_movement"},"minecraft:breathable":{total_supply:15,suffocate_time:0},"minecraft:pushable":{is_pushable:true,is_pushable_by_piston:true},"minecraft:behavior.float":{priority:0},"minecraft:behavior.panic":{priority:1,speed_multiplier:1.4},"minecraft:behavior.trade_with_player":{priority:2},"minecraft:behavior.look_at_trading_player":{priority:3},"minecraft:behavior.random_stroll":{priority:6,speed_multiplier:.6},"minecraft:behavior.look_at_player":{priority:7,look_distance:6},"minecraft:behavior.random_look_around":{priority:8}},events
}});
// Rival settlers share role schedules but use hostile illager AI and no trade UI.
const rival=structuredClone(JSON.parse(output.get("packs/living_villages_bp/entities/resident.json")));
const re=rival["minecraft:entity"];re.description.identifier="living_villages:pillager_resident";
for(const group of Object.values(re.component_groups))delete group["minecraft:economy_trade_table"];
const combat={"minecraft:attack":{damage:3},"minecraft:behavior.melee_attack":{priority:3,speed_multiplier:1.1,track_target:true},"minecraft:behavior.nearest_attackable_target":{priority:2,must_see:true,reselect_targets:true,within_radius:16,entity_types:[{filters:{any_of:[{test:"is_family",subject:"other",value:"player"},{test:"is_family",subject:"other",value:"villager"},{test:"is_family",subject:"other",value:"irongolem"}]},max_dist:16}]},"minecraft:behavior.hurt_by_target":{priority:1,entity_types:[{filters:{test:"is_family",subject:"other",operator:"!=",value:"illager"}}]}};
for(const id of ["minecraft:behavior.avoid_mob_type","minecraft:behavior.panic","minecraft:behavior.trade_with_player","minecraft:behavior.look_at_trading_player"])delete re.components[id];
Object.assign(re.components,combat,{"minecraft:type_family":{family:["living_villages_resident","illager","pillager","monster","mob"]}});
json("packs/living_villages_bp/entities/pillager_resident.json",rival);
const foreman=JSON.parse(fs.readFileSync("packs/living_villages_bp/entities/builder.json","utf8")),fe=foreman["minecraft:entity"];
fe.description.identifier="living_villages:pillager_builder";delete fe.component_groups["living_villages:idle"]["minecraft:economy_trade_table"];
for(const id of ["minecraft:behavior.trade_with_player","minecraft:behavior.look_at_trading_player"])delete fe.component_groups["living_villages:idle"][id];
Object.assign(fe.component_groups["living_villages:idle"],combat);delete fe.components["minecraft:behavior.panic"];delete fe.components["minecraft:interact"];
fe.components["minecraft:type_family"]={family:["living_villages_resident","illager","pillager","monster","mob"]};
json("packs/living_villages_bp/entities/pillager_builder.json",foreman);
for(const role of ["pillager_builder","pillager_resident"])json("packs/living_villages_rp/entity/"+role+".entity.json",{format_version:"1.10.0","minecraft:client_entity":{description:{identifier:"living_villages:"+role,materials:{default:"pillager"},textures:{default:"textures/entity/pillager"},geometry:{default:"geometry.pillager"},animations:{pose:"animation.humanoid.base_pose",move:"animation.humanoid.move",look:"animation.humanoid.look_at_target.default"},scripts:{pre_animation:["variable.tcos0 = math.cos(query.modified_distance_moved * 38.17) * query.modified_move_speed * 57.3;"],animate:["pose","move","look"]},render_controllers:["controller.render.living_villages.pillager"],spawn_egg:{base_color:"#56504b",overlay_color:role==="pillager_builder" ? "#b5a477" : "#794f4a"}}}});
json("packs/living_villages_rp/render_controllers/pillager.render_controllers.json",{format_version:"1.8.0",render_controllers:{"controller.render.living_villages.pillager":{geometry:"Geometry.default",materials:[{"*":"Material.default"}],textures:["Texture.default"]}}});
const biomeTextures=["plains","desert","jungle","savanna","snow","swamp","taiga"];
const textures={base:"textures/entity/villager2/villager",...Object.fromEntries(biomeTextures.map(b=>[b,"textures/entity/villager2/biomes/biome_"+b])),citizen:"textures/entity/villager2/professions/unskilled",...Object.fromEntries(Object.entries(JOBS).map(([role,j])=>[role,"textures/entity/villager2/professions/"+j.skin]))};
json("packs/living_villages_rp/entity/resident.entity.json",{format_version:"1.10.0","minecraft:client_entity":{description:{identifier:CUSTOM_RESIDENT,materials:{default:"villager_v2",masked:"villager_v2_masked"},textures,geometry:{default:"geometry.villager_v2"},animations:{move:"animation.villager.move",look:"animation.common.look_at_target"},scripts:{scale:"0.9375",animate:["move","look"]},render_controllers:["controller.render.living_villages.resident_base","controller.render.living_villages.resident_clothes"],spawn_egg:{base_color:"#8d6e4a",overlay_color:"#75a46a"}}}});
json("packs/living_villages_rp/render_controllers/resident.render_controllers.json",{format_version:"1.8.0",render_controllers:{
  "controller.render.living_villages.resident_base":{geometry:"Geometry.default",materials:[{"*":"Material.default"}],textures:["Texture.base"]},
  "controller.render.living_villages.resident_clothes":{arrays:{textures:{"Array.biomes":biomeTextures.map(b=>"Texture."+b),"Array.jobs":roles.map(r=>"Texture."+r)}},geometry:"Geometry.default",materials:[{"*":"query.variant == 0 ? Material.default : Material.masked"}],textures:["Array.biomes[query.mark_variant]","Array.jobs[query.variant]"]}
}});
let lang=fs.readFileSync("packs/living_villages_rp/texts/en_US.lang","utf8").split("\n").filter(line=>!line.startsWith("entity.living_villages:resident.name=") && !line.startsWith("item.spawn_egg.entity.living_villages:resident.name=") && !line.startsWith("living_villages.job.") && !line.includes("living_villages:pillager_") && !line.startsWith("entity.living_villages:caravan_")).join("\n").trimEnd()+"\n";
lang+="entity.living_villages:resident.name=Village Resident\nitem.spawn_egg.entity.living_villages:resident.name=Village Resident Spawn Egg\n";
for(const [role,j] of Object.entries(JOBS))lang+="living_villages.job."+role+"="+j.name+"\n";
for(const role of ["pillager_builder","pillager_resident"]){const name=role==="pillager_builder" ? "Pillager Foreman" : "Pillager Settler";lang+="entity.living_villages:"+role+".name="+name+"\nitem.spawn_egg.entity.living_villages:"+role+".name="+name+" Spawn Egg\n";}
for(const [id,name] of [["caravan_crew","Caravan Trader"],["caravan_llama","Pack Llama"],["caravan_guide","Caravan Waypoint"]])lang+="entity.living_villages:"+id+".name="+name+"\n";
output.set("packs/living_villages_rp/texts/en_US.lang",lang);
const places=new Map();
for(const [id,variants] of Object.entries(CATALOG_VARIANTS))for(const variant of variants)for(const j of workplacesFor({id,variant,decorVersion:1})) {
  if(!places.has(j.role))places.set(j.role,new Set());places.get(j.role).add(PROJECTS.find(p=>p.id===id).name);
}
const itemName=id=>id.replace(/^minecraft:|^living_villages:/,"").replaceAll("_"," ");
let guide="# Residents and village jobs\n\nVersion 0.13 introduced **20 specialist trading jobs**, backed by native trading screens and original trade tables. They use vanilla villager body, biome clothing and profession overlays. Existing villagers keep their IDs, names, native trades and inventories. New citizens can take jobs without replacing their entity.\n\n## Growing a village\n\nBuild houses, apartments or other designs with beds. While players remain nearby, an intact unreserved bed attracts one new citizen about every 20 seconds. Vacant workplaces recruit housed workers first and may hire up to two new workers per survey. Added residents start with a default target of **32 per village**. Without an explicit player setting, this grows to 48 at ten completed additions and 64 at twenty; pillager settlements default to 64. An explicit target always wins; the builder’s **Population and jobs** menu offers 16, 32, 48 or 64. Targets count addon-managed residents in addition to the original vanilla population. Lowering a target never removes existing people.\n\nThere is a budget of **128 loaded managed residents** across the world. Full targets, occupied/broken/unloaded beds, unavailable spawn space and large town save records defer recruitment. Old unloaded resident IDs keep their reserved homes/jobs and are not replaced as dead. Actual observed deaths release their records for later recruitment. A loaded tagged resident missing from the save is adopted before new people arrive.\n\n## Specialist trade catalog\n\nEach offer has 16 uses before restocking. Buying an item row pays one emerald; sales show quantities and emerald prices. Trading uses abstract shop supplies, leaving player chests and one-time structure loot untouched.\n\n| Job | Buildings | Buys | Sells |\n| --- | --- | --- | --- |\n";
for(const [role,j] of Object.entries(SPECIALISTS)) {
  const buys=j.offers.filter(o=>o.buy).map(o=>o.n+" "+itemName(o.item)).join("; ");
  const sells=j.offers.filter(o=>!o.buy).map(o=>o.n+" "+itemName(o.item)+" ("+(o.price ?? 1)+" emeralds)").join("; ");
  guide+="| "+j.name+" | "+[...(places.get(role) ?? [])].join(", ")+" | "+buys+" | "+sells+" |\n";
}
guide+="\nCitizens can also take familiar blacksmith, repairer, fletcher, tailor, librarian, farmer, cleric, armorer and trader jobs through nine additional trade profiles. Fresh ordinary workers still use their established native/merchant behavior; existing villagers are not converted into a new entity or given replacement trades. Vacancy and housing determine who can be hired.\n\n## Daily life and limits\n\nSpecialists seek role fixtures during the day, gathering points in the evening and nearby beds at night. Their native navigation searches for nearby block types; planning addresses do not force exact bed ownership or exact path destinations. Custom specialists approach beds but do not use the vanilla-only sleep goal. Ordinary villagers retain native sleeping/breeding/POI behavior. No teleport commuting is used.\n\nA specialist can restock once per Minecraft day during work hours when their assigned work fixture is intact and loaded. The restock day is saved on the entity before resupply. Profession tables persist across reload; repeated surveys never deliberately reset trades. Stock availability depends on an intact loaded worksite, independently of approximate native path selection. Blocked doors/paths can still prevent visible commuting. Individual travel, masks, native stock behavior and performance require real Minecraft, Android and Xbox acceptance.\n\nNew logical job slots are appended alongside existing numeric slots using stable `role:<job>` IDs. No structure blocks, rooms, loot claims or existing home/work addresses are replaced. Bed reservations and resident admission are planning records, not Minecraft POI ownership. Personal generated names follow job changes; player names are preserved.\n\nThese jobs provide trading and daily movement. Automated healing, teaching classes, pet sales as spawned animals, combat guards, chest-driven production and quarry operation by NPCs remain separate gameplay systems.\n";
output.set("docs/JOBS.md",guide);
for(const [name,value] of output) {
  if(process.argv.includes("--check")){if(fs.readFileSync(name,"utf8")!==value)throw new Error("Stale resident asset "+name);}
  else{fs.mkdirSync(path.dirname(name),{recursive:true});fs.writeFileSync(name,value);}
}
console.log((process.argv.includes("--check") ? "Verified " : "Generated ")+Object.keys(JOBS).length+" resident job tables, role/biome visuals and daily movement groups.");
