// Civic/defense structures are bounded plots, not an automatic town perimeter.
export const CIVIC_VARIANTS={
  guard_station:["post","barracks"],lookout:["timber","stone"],
  wall:["palisade","stone","gatehouse","compound"],
  armory:["storehouse","reinforced"],town_square:["bell","fountain"]
};
export function civicBlueprint(id,variant) {
  if(!CIVIC_VARIANTS[id]?.includes(variant))throw new Error(`Unknown civic design ${id}:${variant}`);
  const blocks=new Map(),beds=[],workplaces=[],arrivals=[],ladders=[],viewpoints=[],passages=[];
  const set=(x,y,z,type,states={})=>blocks.set(`${x},${y},${z}`,{x,y,z,type:`minecraft:${type}`,states});
  const box=(a,b,c,d,e,f,type,states)=>{for(let x=a;x<=d;x++)for(let y=b;y<=e;y++)for(let z=c;z<=f;z++)set(x,y,z,type,states);};
  let width=11,depth=9,height=8;
  if(id==="guard_station") {width=variant==="post" ? 9 : 13;depth=variant==="post" ? 9 : 11;}
  if(id==="lookout") {width=7;depth=7;height=variant==="timber" ? 10 : 12;}
  if(id==="wall") {
    width=variant==="compound" ? 15 : variant==="gatehouse" ? 11 : 13;
    depth=variant==="compound" ? 15 : variant==="gatehouse" ? 7 : 5;
    height=variant==="compound" ? 5 : variant==="gatehouse" ? 8 : 6;
  }
  if(id==="armory" && variant==="reinforced") {width=13;depth=11;}
  if(id==="town_square") {width=11;depth=11;height=5;}
  box(0,0,0,width-1,height-1,depth-1,"air");
  box(0,0,0,width-1,0,depth-1,"cobblestone");
  const bed=(x,z)=>{
    set(x,1,z,"bed",{direction:0,head_piece_bit:false,occupied_bit:false});
    set(x,1,z+1,"bed",{direction:0,head_piece_bit:true,occupied_bit:false});beds.push({x,y:1,z});
  };
  const ladder=(x,z,top,dz)=>{
    box(x,1,z,x,top,z,"ladder",{facing_direction:dz===1 ? 2 : 3});
    ladders.push({x,z,fromY:1,toY:top,support:{dx:0,dz}});
  };
  const gate=(x,z)=>set(x,1,z,"fence_gate",{direction:0,in_wall_bit:false,open_bit:false});
  const room=(material)=>{
    for(let y=1;y<=3;y++) {
      box(1,y,1,width-2,y,1,material);box(1,y,depth-2,width-2,y,depth-2,material);
      box(1,y,1,1,y,depth-2,material);box(width-2,y,1,width-2,y,depth-2,material);
    }
    const x=Math.floor(width/2);
    for(const upper of [false,true])set(x,upper ? 2 : 1,1,"wooden_door",{direction:1,upper_block_bit:upper,open_bit:false,door_hinge_bit:false});
    for(const x of [1,width-2])for(const z of [3,depth-4])set(x,2,z,"iron_bars");
    for(let y=4;y<8;y++)box(y-4,y,0,width-1-(y-4),y,depth-1,"spruce_planks");
    set(x,3,2,"lantern",{hanging:true});
  };
  if(id==="guard_station") {
    room(variant==="post" ? "oak_planks" : "stone_bricks");
    for(const x of variant==="post" ? [2,width-3] : [2,3,width-4,width-3])bed(x,depth-5);
    set(2,1,2,"barrel");set(width-3,1,2,"crafting_table");
  } else if(id==="armory") {
    room("stone_bricks");
    for(const x of [2,3,width-4,width-3])set(x,1,depth-3,"barrel");
    set(2,1,2,"blast_furnace");set(width-3,1,2,"anvil");
    set(width-3,1,3,"smithing_table");
    workplaces.push({role:"armorer",profession:"armorer",x:Math.floor(width/2),y:1,z:4,station:{x:2,y:1,z:2}});
    if(variant==="reinforced")for(const x of [1,width-2])for(const z of [1,depth-2])set(x,3,z,"iron_block");
  } else if(id==="lookout") {
    const platform=variant==="timber" ? 6 : 8;
    const material=variant==="timber" ? "oak_log" : "stone_bricks";
    for(const x of [1,5])for(const z of [1,5])box(x,1,z,x,platform,z,material);
    box(0,platform,0,6,platform,6,variant==="timber" ? "oak_planks" : "stone_bricks");
    for(const x of [0,6])box(x,platform+1,0,x,platform+1,6,"oak_fence");
    for(const z of [0,6])box(0,platform+1,z,6,platform+1,z,"oak_fence");
    box(3,1,4,3,platform,4,material);ladder(3,3,platform,1);
    for(const x of [0,6])for(const z of [0,6])box(x,platform+2,z,x,height-2,z,material);
    box(0,height-1,0,6,height-1,6,"spruce_planks");
    set(1,platform+1,1,"lantern");
    viewpoints.push({x:2,y:platform+1,z:3});
  } else if(id==="town_square") {
    box(0,0,0,10,0,10,"stone_bricks");box(4,0,0,6,0,10,"cobblestone");box(0,0,4,10,0,6,"cobblestone");
    for(const x of [1,9])for(const z of [1,9]) {box(x,1,z,x,2,z,"oak_fence");set(x,3,z,"lantern");}
    for(const z of [2,8]) {box(2,1,z,3,1,z,"oak_planks");box(7,1,z,8,1,z,"oak_planks");}
    if(variant==="bell") {set(5,1,5,"stone_bricks");set(5,2,5,"bell");}
    else {
      box(3,1,3,7,1,7,"stone_bricks");box(4,1,4,6,1,6,"water");
      box(5,1,5,5,2,5,"stone_bricks");set(5,3,5,"lantern");
    }
  } else if(variant==="palisade") {
    box(0,1,2,12,3,2,"oak_log");
    for(const x of [0,3,6,9,12])set(x,4,2,"oak_log");
    for(const x of [0,12])set(x,5,2,"lantern");
  } else if(variant==="stone") {
    box(0,1,2,12,3,2,"stone_bricks");box(0,3,1,12,3,3,"stone_bricks");
    for(let x=0;x<13;x+=2)for(const z of [1,3])set(x,4,z,"stone_bricks");
    set(6,4,1,"air");ladder(6,1,3,1);viewpoints.push({x:6,y:4,z:2});
  } else if(variant==="gatehouse") {
    box(0,1,1,3,4,5,"stone_bricks");box(7,1,1,10,4,5,"stone_bricks");
    box(0,5,1,10,5,5,"stone_bricks");box(4,4,2,6,4,4,"stone_bricks");
    for(let x=0;x<11;x+=2)for(const z of [1,5])set(x,6,z,"stone_bricks");
    for(const x of [4,5,6])gate(x,3);
    set(2,6,5,"air");ladder(2,6,5,-1);viewpoints.push({x:2,y:6,z:4});
    passages.push({x:5,fromZ:0,toZ:6,y:1});
  } else if(variant==="compound") {
    for(const x of [0,14])box(x,1,0,x,3,14,"stone_bricks");
    for(const z of [0,14])box(0,1,z,14,3,z,"stone_bricks");
    for(let n=0;n<15;n+=2) {set(n,4,0,"stone_bricks");set(n,4,14,"stone_bricks");set(0,4,n,"stone_bricks");set(14,4,n,"stone_bricks");}
    box(7,1,0,7,2,0,"air");gate(7,0);passages.push({x:7,fromZ:0,toZ:13,y:1});
  }
  return {id,variant,width,depth,height,beds,workplaces,arrivals,ladders,viewpoints,passages,blocks:[...blocks.values()]};
}
