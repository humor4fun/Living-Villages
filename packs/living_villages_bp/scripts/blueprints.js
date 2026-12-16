import {furnishRooms} from "./room-interiors.js";
import {addBuildingSafety} from "./building-safety.js";
import {addArchitecturalDetails} from "./architectural-details.js";
import {addBuildingLighting,LIGHT_PAVER} from "./lighting.js";
import {pillagerStyle,pillagerDetails} from "./pillager-style.js";
import {MEGAS,HISTORICAL_MEGA_VARIANTS} from "./mega-catalog.js";
import {megaBlueprint} from "./mega-structures.js";
// Small original, block-built structures. No copied structure files or art.
import {CIVIC_VARIANTS,civicBlueprint} from "./civic.js";
import {EXPANSION_VARIANTS,MAX_PLAN_CELLS,RETIRED_CASTLES} from "./architecture-catalog.js";
import {architectureBlueprint} from "./architecture.js";
import {decorateBlueprint} from "./decorations.js";
import {transformPalette} from "./palettes.js";
const plans=new Map();
const themed=new Map();
function trim(cache,budget,entries) {
  let cells=[...cache.values()].reduce((n,p)=>n+p.blocks.length,0);
  while(cache.size>1 && (cache.size>entries || cells>budget)){
    const key=cache.keys().next().value;cells-=cache.get(key).blocks.length;cache.delete(key);
  }
}
export function blueprint(id,variant="legacy",palette,layoutSeed=0,decorVersion=0) {
  const style=pillagerStyle(palette);
  const key=`${id}:${variant}:${id==="castle" || decorVersion>=2 ? layoutSeed : 0}:${decorVersion}:${style ? "pillager_v1" : "neutral"}`;
  if(!plans.has(key)) {
    if(plans.size>=24)plans.delete(plans.keys().next().value);
    let plan=MEGAS[id] ? megaBlueprint(id,variant) : EXPANSION_VARIANTS[id]?.includes(variant) ? architectureBlueprint(id,variant,layoutSeed) : buildBlueprint(id,variant);
    if(decorVersion>=1)plan=decorateBlueprint(plan);
    if(decorVersion>=2)plan=addBuildingSafety(furnishRooms(plan,layoutSeed));
    if(decorVersion>=3)plan=addBuildingLighting(addArchitecturalDetails(plan));
    if(style)plan=pillagerDetails(plan);
    plans.set(key,plan);trim(plans,120000,24);
  }
  if(!palette)return plans.get(key);
  const themeKey=key+":"+JSON.stringify(palette);
  if(!themed.has(themeKey)) {
    if(themed.size>=6)themed.delete(themed.keys().next().value);
    themed.set(themeKey,transformPalette(plans.get(key),palette));trim(themed,100000,6);
  }
  return themed.get(themeKey);
}
function buildBlueprint(id,variant) {
  if(variant!=="legacy" || !["cottage","market","inn","enchanter"].includes(id)) return catalogBlueprint(id,variant);
  const blocks = new Map();
  const set = (x,y,z,type,states = {}) => blocks.set(`${x},${y},${z}`, {x,y,z,type: `minecraft:${type}`,states});
  const box = (x0,y0,z0,x1,y1,z1,type,states) => {
    for(let x=x0;x<=x1;x++) for(let y=y0;y<=y1;y++) for(let z=z0;z<=z1;z++) set(x,y,z,type,states);
  };
  const bed = (x,z) => {
    set(x,1,z,"bed",{direction:0,head_piece_bit:false,occupied_bit:false});
    set(x,1,z+1,"bed",{direction:0,head_piece_bit:true,occupied_bit:false});
  };
  let width, depth, height, arrivals;
  if (id === "market") {
    width=11; depth=7; height=5; arrivals=[{x:5,y:1,z:4,type:"minecraft:villager_v2"}];
    box(0,0,0,width-1,height-1,depth-1,"air");
    box(0,0,0,10,0,6,"cobblestone");
    for (const offset of [0,6]) {
      for (const x of [offset,offset+4]) for(const z of [0,3]) box(x,1,z,x,3,z,"oak_fence");
      box(offset,4,0,offset+4,4,3,"white_wool");
      box(offset+1,4,0,offset+1,4,3,"green_wool");
      box(offset+3,4,0,offset+3,4,3,"green_wool");
      box(offset+1,1,1,offset+3,1,1,"oak_planks");
    }
    set(1,2,1,"lantern"); set(7,2,1,"lantern");
    set(3,1,2,"composter"); set(9,1,2,"fletching_table");
  } else if (["cottage","inn","enchanter"].includes(id)) {
    const inn = id === "inn";
    const special = id === "enchanter";
    width=inn ? 11 : 9; depth=inn ? 11 : 9; height=8;
    box(0,0,0,width-1,height-1,depth-1,"air");
    box(0,0,0,width-1,0,depth-1,"cobblestone");
    box(1,0,1,width-2,0,depth-2,"oak_planks");
    for(let y=1;y<=3;y++) {
      box(1,y,1,width-2,y,1,"oak_planks");
      box(1,y,depth-2,width-2,y,depth-2,"oak_planks");
      box(1,y,1,1,y,depth-2,"oak_planks");
      box(width-2,y,1,width-2,y,depth-2,"oak_planks");
    }
    for(const x of [1,width-2]) for(const z of [1,depth-2]) box(x,1,z,x,3,z,"oak_log");
    const doorX=Math.floor(width/2);
    set(doorX,1,1,"wooden_door",{direction:1,upper_block_bit:false,open_bit:false,door_hinge_bit:false});
    set(doorX,2,1,"wooden_door",{direction:1,upper_block_bit:true,open_bit:false,door_hinge_bit:false});
    set(doorX,0,0,"oak_planks");
    for(const x of [1,width-2]) for(const z of [3,depth-4]) set(x,2,z,"glass");
    // Three stepped roof layers, with an overhang and a solid weatherproof ceiling.
    box(0,4,0,width-1,4,depth-1,"spruce_planks");
    box(1,5,0,width-2,5,depth-1,"spruce_planks");
    box(2,6,0,width-3,6,depth-1,"spruce_planks");
    box(3,7,0,width-4,7,depth-1,"spruce_planks");
    bed(2,depth-5); bed(width-3,depth-5);
    if(inn) {bed(3,depth-5); bed(width-4,depth-5);}
    set(2,1,2,inn ? "smoker" : "crafting_table");
    set(width-3,1,2,inn ? "barrel" : "loom");
    set(doorX-1,3,2,"lantern",{hanging:true});
    arrivals=[{x:3,y:1,z:3,type:"minecraft:villager_v2"}, {x:width-4,y:1,z:3,type:"minecraft:villager_v2"}];
    if(special) {
      for(const x of [0,width-1]) for(const z of [0,depth-1]) set(x,0,z,"obsidian");
      for(const x of [1,width-2]) for(const z of [1,depth-2]) set(x,3,z,"amethyst_block");
      for(const x of [2,width-3]) {set(x,1,2,"bookshelf");set(x,2,2,"bookshelf");}
      set(4,1,5,"enchanting_table");
      set(4,1,depth-2,"lectern");
      arrivals=[{x:4,y:1,z:3,type:"minecraft:villager_v2"}];
    }
  } else throw new Error(`Unknown blueprint: ${id}`);
  const result={id,variant,width,depth,height,blocks:[...blocks.values()],arrivals};
  return {...result,beds:result.blocks.filter(b=>b.type==="minecraft:bed" && !b.states.head_piece_bit).map(({x,y,z})=>({x,y,z})),workplaces:id==="market" ? [{role:"trader",x:5,y:1,z:4,station:{x:9,y:1,z:2}}] : []};
}

// The original four designs stay byte-for-byte stable for existing worlds and
// interrupted jobs. New variants have separate identifiers and geometry.
export const VARIANTS = {
  cottage:["legacy","longhouse"],market:["legacy","row"],inn:["legacy","courtyard"],enchanter:["legacy","study"],
  trader:["stall","store","shop_home"],blacksmith:["forge","forge_home"],repair:["workshop","workshop_home"],
  fletcher:["workshop","workshop_home"],tailor:["workshop","workshop_home"],well:["open","covered"],...CIVIC_VARIANTS
};
for(const [id,variants] of Object.entries(EXPANSION_VARIANTS))VARIANTS[id]=[...(VARIANTS[id] ?? []),...variants];
// Preserve the original default for absent legacy save fields, not the new menu default.
for(const [id,variants] of Object.entries(HISTORICAL_MEGA_VARIANTS))VARIANTS[id]=[...variants,...VARIANTS[id]];
export const CATALOG_VARIANTS=Object.fromEntries(Object.entries(VARIANTS).map(([id,variants])=>[id,HISTORICAL_MEGA_VARIANTS[id] ? variants.filter(v=>!HISTORICAL_MEGA_VARIANTS[id].includes(v)) : id==="cottage" ? EXPANSION_VARIANTS.cottage : id==="castle" ? variants.filter(v=>!RETIRED_CASTLES.includes(v)) : variants]));
export {MAX_PLAN_CELLS};
export const DEFAULT_VARIANT = Object.fromEntries(Object.entries(VARIANTS).map(([id,list])=>[id,list[0]]));
export function catalogBlueprint(id,requested) {
  const variant=requested==="legacy" ? DEFAULT_VARIANT[id] : requested;
  if(!VARIANTS[id]?.includes(variant)) throw new Error(`Unknown building variant ${id}:${variant}`);
  if(CIVIC_VARIANTS[id])return civicBlueprint(id,variant);
  const blocks=new Map(),beds=[],workplaces=[],arrivals=[];
  const set=(x,y,z,type,states={})=>blocks.set(`${x},${y},${z}`,{x,y,z,type:`minecraft:${type}`,states});
  const box=(x0,y0,z0,x1,y1,z1,type,states)=>{for(let x=x0;x<=x1;x++)for(let y=y0;y<=y1;y++)for(let z=z0;z<=z1;z++)set(x,y,z,type,states);};
  const bed=(x,z)=>{
    set(x,1,z,"bed",{direction:0,head_piece_bit:false,occupied_bit:false});
    set(x,1,z+1,"bed",{direction:0,head_piece_bit:true,occupied_bit:false});beds.push({x,y:1,z});
  };
  const attached=variant.endsWith("_home");
  const stall=id==="trader" && variant==="stall";
  const open=id==="market" || stall || id==="well";
  let width=id==="market" ? 13 : attached ? 13 : id==="inn" ? 13 : id==="cottage" ? 11 : 9;
  let depth=attached || id==="inn" ? 11 : 9;
  let height=open ? 5 : 8;
  if(stall || id==="well") {width=7;depth=7;}
  box(0,0,0,width-1,height-1,depth-1,"air");
  box(0,0,0,width-1,0,depth-1,"cobblestone");
  if(!open) {
    box(1,0,1,width-2,0,depth-2,"oak_planks");
    for(let y=1;y<=3;y++) {
      box(1,y,1,width-2,y,1,"oak_planks");box(1,y,depth-2,width-2,y,depth-2,"oak_planks");
      box(1,y,1,1,y,depth-2,"oak_planks");box(width-2,y,1,width-2,y,depth-2,"oak_planks");
    }
    for(const x of [1,width-2])for(const z of [1,depth-2])box(x,1,z,x,3,z,"oak_log");
    const doorX=Math.floor(width/2);
    for(const upper of [false,true])set(doorX,upper ? 2 : 1,1,"wooden_door",{direction:1,upper_block_bit:upper,open_bit:false,door_hinge_bit:false});
    set(doorX,0,0,"oak_planks");
    for(const x of [1,width-2])for(const z of [3,depth-4])set(x,2,z,"glass");
    for(let layer=0;layer<4;layer++)box(layer,4+layer,0,width-1-layer,4+layer,depth-1,"spruce_planks");
    set(doorX,3,2,"lantern",{hanging:true});
  }
  const stallAt=(x,z,color="orange_wool")=>{
    for(const dx of [0,4])for(const dz of [0,3])box(x+dx,1,z+dz,x+dx,3,z+dz,"oak_fence");
    box(x,4,z,x+4,4,z+3,color);box(x+2,4,z,x+2,4,z+3,"white_wool");
    box(x+1,1,z+1,x+3,1,z+1,"oak_planks");set(x+1,2,z+1,"lantern");
  };
  const job=(role,x,z,station,profession)=>{
    set(x,1,z,station);workplaces.push({role,profession,x:Math.floor(width/2),y:1,z:Math.min(depth-3,4),station:{x,y:1,z}});
  };
  if(id==="well") {
    box(1,1,1,5,1,5,"stone_bricks");box(2,1,2,4,1,4,"water");
    if(variant==="covered") {
      for(const x of [1,5])for(const z of [1,5])box(x,2,z,x,3,z,"oak_fence");
      box(0,4,0,6,4,6,"spruce_planks");
    } else {set(1,2,1,"lantern");set(5,2,5,"lantern");}
  } else if(id==="market") {
    stallAt(0,1,"blue_wool");stallAt(7,1,"yellow_wool");
    job("trader",3,6,"barrel");job("trader",9,6,"barrel");
  } else if(stall) {
    stallAt(1,1);job("trader",4,5,"barrel");
  } else if(id==="cottage" || id==="inn") {
    for(const x of [2,3,width-4,width-3])bed(x,depth-5);
    set(2,1,2,id==="inn" ? "smoker" : "crafting_table");set(width-3,1,2,"barrel");
    if(id==="inn") {box(5,1,4,7,1,4,"oak_planks");set(5,2,4,"lantern");}
    arrivals.push({x:4,y:1,z:3,type:"minecraft:villager_v2"},{x:width-4,y:1,z:3,type:"minecraft:villager_v2"});
  } else {
    if(attached) {
      // A rear living area with its own windows, storage and two beds.
      bed(2,depth-5);bed(width-3,depth-5);
      box(2,1,depth-6,width-3,2,depth-6,"oak_planks");
      box(Math.floor(width/2),1,depth-6,Math.floor(width/2),2,depth-6,"air");
      set(width-4,1,depth-3,"barrel");
    }
    if(id==="trader") {
      box(2,1,3,3,1,3,"oak_planks");set(2,2,3,"lantern");job("trader",width-3,3,"barrel");
    } else if(id==="blacksmith") {
      // Enclosed forge, chimney and an anvil; no exposed lava/fire near homes.
      job("blacksmith",2,3,"blast_furnace","armorer");set(3,1,3,"anvil");
      box(2,2,3,2,6,3,"stone_bricks");set(width-3,1,3,"grindstone",{attachment:"standing",direction:0});
    } else if(id==="repair") {
      job("repairer",2,3,"smithing_table","toolsmith");set(3,1,3,"anvil");
      set(width-3,1,3,"grindstone",{attachment:"standing",direction:0});set(width-3,1,depth-3,"barrel");
    } else if(id==="fletcher") {
      job("fletcher",2,3,"fletching_table","fletcher");set(width-3,1,3,"crafting_table");set(2,1,depth-3,"barrel");
    } else if(id==="tailor") {
      job("tailor",2,3,"loom","sheperd");box(width-3,1,3,width-3,2,3,"red_wool");set(2,1,depth-3,"barrel");
    } else if(id==="enchanter") {
      for(const x of [1,width-2])for(const z of [1,depth-2])set(x,3,z,"amethyst_block");
      for(const x of [0,width-1])for(const z of [0,depth-1])set(x,0,z,"obsidian");
      for(const x of [2,width-3])box(x,1,2,x,2,2,"bookshelf");
      set(4,1,5,"enchanting_table");job("librarian",2,depth-3,"lectern","librarian");
    }
  }
  return {id,variant,width,depth,height,beds,workplaces,arrivals,blocks:[...blocks.values()]};
}
export const NATURAL_GROUND = new Set([LIGHT_PAVER,"minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol","minecraft:sand","minecraft:red_sand","minecraft:stone","minecraft:mud","minecraft:snow_block","minecraft:moss_block","minecraft:mycelium","minecraft:terracotta"]);
export const EXCAVATABLE=new Set([...NATURAL_GROUND,"minecraft:granite","minecraft:diorite","minecraft:andesite","minecraft:deepslate","minecraft:tuff","minecraft:calcite","minecraft:sandstone","minecraft:red_sandstone","minecraft:rooted_dirt"]);
export const REPLACEABLE = new Set(["minecraft:air","minecraft:short_grass","minecraft:tall_grass","minecraft:fern","minecraft:large_fern","minecraft:dandelion","minecraft:poppy","minecraft:snow_layer"]);

// Supports precede attached fixtures; a completed basin precedes its water.
// Recovery still addresses each edit by its original cell coordinates.
export function constructionOrder(edits){
 return constructionBatches(edits).flat();
}
export function constructionBatches(edits,height=edits.reduce((n,e)=>Math.max(n,e.y+1),0)){
 const fluid=e=>["minecraft:water","minecraft:flowing_water","minecraft:lava","minecraft:flowing_lava"].includes(e.type);
 const fixture=e=>["minecraft:bed","minecraft:lantern","minecraft:ladder","minecraft:bell","living_villages:pillager_standard","minecraft:fence_gate"].includes(e.type)||e.type.endsWith("_door")||e.type.endsWith("_fence_gate")||e.type.endsWith("_button")||e.type.endsWith("_pressure_plate");
 const empty=[],layers=Array.from({length:height},()=>[]),fixtures=[],liquids=[];
 for(const e of edits){if(fluid(e))liquids.push(e);else if(fixture(e))fixtures.push(e);else if(e.type==="minecraft:air")empty.push(e);else layers[e.y].push(e);}
 // Finish the bounded liquid pass in one script turn, before fluid ticks can
 // occupy cells that the placement journal still expects to contain air.
 if(liquids.length>1024)throw new Error("Construction liquid batch exceeds safe cell budget");
 return [empty,...layers,fixtures.sort((a,b)=>a.y-b.y),...(liquids.length?[liquids.sort((a,b)=>a.y-b.y)]:[])];
}

export function isBuildableGround(block,extra=[]) {
  return !!block && (NATURAL_GROUND.has(block.typeId) || extra.includes(block.typeId) || block.getTags?.().includes("living_villages:buildable_ground"));
}
export function siteBlockAllowed(block,plan,position,groundTypes=[]) {
  if(!block || block.getComponent?.("minecraft:inventory"))return false;
  const ground=(plan.entry?.y ?? 1)-1,carve=plan.terrainMode==="basement" || plan.terrainMode==="hillside";
  const natural=EXCAVATABLE.has(block.typeId) || isBuildableGround(block,groundTypes);
  return position.y===0 ? natural : REPLACEABLE.has(block.typeId) || (carve && natural && (position.y<=ground || (plan.terrainMode==="hillside" && position.z>=2)));
}
export function* inspectSite(getBlock, origin, plan,groundTypes=[]) {
  if(origin.y< -64 || origin.y+plan.height>320)return false;
  let columns=0,reads=0;
  for(let x=0;x<plan.width;x++) for(let z=0;z<plan.depth;z++) {
    for(let y=0;y<plan.height;y++) {
      const block=getBlock({x:origin.x+x,y:origin.y+y,z:origin.z+z});
      if(!siteBlockAllowed(block,plan,{x,y,z},groundTypes))return false;
      if(++reads%128===0)yield;
    }
    if(++columns % 12 === 0) yield;
  }
  // New layouts need a real walk-out approach beyond every advertised exit.
  // Never pave outside the saved footprint or open a door over a cliff.
  const exitSupport=block=>isBuildableGround(block,groundTypes) || block?.typeId==="minecraft:grass_path" || !!block?.isSolid && !block.isWaterlogged && !block.getComponent?.("minecraft:inventory");
  for(const exit of plan.exits ?? []) {
    const dx=exit.side==="west" ? -1 : exit.side==="east" ? 1 : 0;
    const dz=exit.side==="front" ? -1 : exit.side==="rear" ? 1 : 0;
    for(let n=1;n<=2;n++) {
      const at={x:origin.x+exit.x+dx*n,y:origin.y+exit.y,z:origin.z+exit.z+dz*n};
      const foot=getBlock(at),head=getBlock({...at,y:at.y+1}),ground=getBlock({...at,y:at.y-1});
      if(!foot || !head || !ground || !REPLACEABLE.has(foot.typeId) || !REPLACEABLE.has(head.typeId))return false;
      if(!exitSupport(ground) && !(exit.primary && n===2 && ground.typeId==="living_villages:construction_site")) {
        const lower=getBlock({...at,y:at.y-2});
        if(!REPLACEABLE.has(ground.typeId) || !exitSupport(lower))return false;
      }
    }
    yield;
  }
  return true;
}
export function overlaps(a, ap, b, bp, margin=3) {
  return a.x < b.x+bp.width+margin && a.x+ap.width+margin > b.x &&
    a.z < b.z+bp.depth+margin && a.z+ap.depth+margin > b.z;
}
export function candidateSites(center, plan) {
  const sites=[];
  for(const r of plan.blocks.length>8000 ? [36,48,64,80] : [24,36,48]) for(let i=0;i<8;i++) {
    const angle=i*Math.PI/4;
    sites.push({x:Math.round(center.x+Math.cos(angle)*r)-Math.floor(plan.width/2),
      z:Math.round(center.z+Math.sin(angle)*r)-Math.floor(plan.depth/2)});
  }
  return sites;
}
