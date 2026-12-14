// Small original, block-built structures. No copied structure files or art.
export function blueprint(id) {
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
  return {id,width,depth,height,blocks:[...blocks.values()],arrivals};
}
export const NATURAL_GROUND = new Set(["minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol","minecraft:sand","minecraft:red_sand","minecraft:stone"]);
export const REPLACEABLE = new Set(["minecraft:air","minecraft:short_grass","minecraft:tall_grass","minecraft:fern","minecraft:large_fern","minecraft:dandelion","minecraft:poppy","minecraft:snow_layer"]);

export function* inspectSite(getBlock, origin, plan) {
  let columns=0;
  for(let x=0;x<plan.width;x++) for(let z=0;z<plan.depth;z++) {
    for(let y=0;y<plan.height;y++) {
      const block=getBlock({x:origin.x+x,y:origin.y+y,z:origin.z+z});
      if(!block || !(y===0 ? NATURAL_GROUND : REPLACEABLE).has(block.typeId)) return false;
    }
    if(++columns % 12 === 0) yield;
  }
  return true;
}
export function overlaps(a, ap, b, bp, margin=3) {
  return a.x < b.x+bp.width+margin && a.x+ap.width+margin > b.x &&
    a.z < b.z+bp.depth+margin && a.z+ap.depth+margin > b.z;
}
export function candidateSites(center, plan) {
  const sites=[];
  for(const r of [24,36,48]) for(let i=0;i<8;i++) {
    const angle=i*Math.PI/4;
    sites.push({x:Math.round(center.x+Math.cos(angle)*r)-Math.floor(plan.width/2),
      z:Math.round(center.z+Math.sin(angle)*r)-Math.floor(plan.depth/2)});
  }
  return sites;
}
