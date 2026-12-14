// New families only: historical building footprints and door layouts stay fixed.
export const DEFENSIVE_VARIANTS={
 bunker:["buried_shelter","long_supply_bunker","deep_command_bunker"],
 survival_vault:["seed_vault","community_refuge","deep_archive_vault"],
 moated_fortress:["water_ring_hall","garden_citadel","twin_bridge_refuge"]
};
function controlledDoor(c,x,y,z,{axis="z",perimeter=true,plate=false}={}){
 const {p,set}=c,controls=[];
 for(const upper of [false,true])set(x,y+(upper?1:0),z,perimeter?"iron_door":"wooden_door",{direction:axis==="z"?1:0,upper_block_bit:upper,open_bit:false,door_hinge_bit:false});
 for(const side of [-1,1]){
  if(plate){const at={x:x+(axis==="x"?side:0),y,z:z+(axis==="z"?side:0)};set(at.x,at.y,at.z,"stone_pressure_plate",{redstone_signal:0});controls.push({...at,type:"stone_pressure_plate"});}
  else{
   // A stone button strongly powers the full wall block beside the door.
   // Buttons on both faces provide entry and exit without mob-triggerable plates.
   const at={x:x+1,y,z:z+side};set(x+1,y,z,"stone_bricks");set(at.x,at.y,at.z,"stone_button",{facing_direction:side<0?2:3,button_pressed_bit:false});controls.push({...at,type:"stone_button",facing:side<0?"north":"south",support:{x:x+1,y,z}});
  }
 }
 p.doorControls.push({door:{x,y,z},axis,perimeter,kind:plate?"interior_plate":"paired_stone_buttons",controls});
}
function planted(c,ground){
 const {p,set}=c;
 for(const x of [7,p.width-8])for(let z=3;z<p.depth-3;z+=4){set(x,ground+1,z,"oak_leaves",{persistent_bit:true,update_bit:false});set(x+1,ground+1,z,"poppy");}
 p.yards.push({kind:"planted_grounds",x0:0,x1:p.width-1,z0:0,z1:p.depth-1,y:ground,foliage:true,path:true});
}
function entrance(c,x,z,ground,rear=false){
 const {p,box,set}=c,low=z-2,high=z+2,doorZ=rear?high:low;
 c.room("entrance_lobby",x-2,ground,low,x+2,high,"stone_bricks");
 controlledDoor(c,x,ground+1,doorZ);
 // A guarded ladder shaft connects every floor; a second surface lobby is
 // independent of the first. Nothing opens directly into buried terrain.
 const shaftZ=z+(rear?-1:1),approachZ=z;
 c.ladder(x,shaftZ,1,ground+1,rear?-1:1);
 for(let f=0;f<ground;f+=4){set(x,f+1,approachZ,"air");set(x,f+2,approachZ,"air");}
 set(x,ground+1,approachZ,"fence_gate",{direction:0,open_bit:false,in_wall_bit:false});
 p.authoredGates.push({x,y:ground+1,z:approachZ,axis:"z"});
 // The lobby's solid sides and roof enclose the shaft; access gate is inside.
 box(x-1,ground,low-1,x+1,ground,high+1,"cobblestone");
 set(x,ground,shaftZ,"ladder",{facing_direction:rear?3:2});
 const edge=rear?p.depth-1:0;
 box(x,ground,Math.min(edge,doorZ),x,ground,Math.max(edge,doorZ),"cobblestone");
 return {x,y:ground+1,z:edge,side:rear?"rear":"front",primary:!rear};
}
function underground(id,variant,index,canvas){
 const vault=id==="survival_vault",levels=(vault?[3,4,4]:[2,2,3])[index],rows=index===1&&!vault||index===2&&vault?3:2;
 const width=27,depth=rows===3?33:25,ground=levels*4+1;
 const c=canvas(id,variant,width,depth,ground+6,{floors:levels+1,basementFloors:levels,terrainMode:"basement",architecture:"underground",underground:{levels,roofY:ground,buriedRooms:levels*rows*2},doorControls:[],authoredGates:[]}),{p,box,set}=c;
 box(0,0,0,width-1,0,depth-1,"stone_bricks");
 const kinds=vault?["seed_room","pantry","infirmary","bedroom","library","workshop","kitchen","storehouse"]:["guard_room","bedroom","workshop","storehouse","kitchen","ward","map_room","armory"];
 for(let f=0;f<levels;f++){
  const y=f*4;box(0,y,0,width-1,y,depth-1,"stone_bricks");
  for(const x of [0,width-1])box(x,y+1,0,x,y+3,depth-1,"stone_bricks");
  for(const z of [0,depth-1])box(0,y+1,z,width-1,y+3,z,"stone_bricks");
  for(let row=0;row<rows;row++)for(let bank=0;bank<2;bank++){
   const x0=bank?14:5,x1=bank?21:12,z0=5+row*8,kind=kinds[(f*rows*2+row*2+bank)%kinds.length];
   const r=c.room(kind,x0,y,z0,x1,z0+6,"stone_bricks");r.floor=f;
   const doorX=bank?x0:x1,doorZ=z0+3;
   controlledDoor(c,doorX,y+1,doorZ,{axis:"x",perimeter:false,plate:true});
   r.point={x:doorX+(bank?1:-1),y:y+1,z:doorZ};
   if(kind==="bedroom"||kind==="ward")c.bed(x0+2,y+1,z0+1);
   else set(x0+1,y+1,z0+1,kind==="kitchen"?"smoker":kind==="library"?"bookshelf":kind==="workshop"?"crafting_table":"barrel");
   set(x0+1,y+3,z0+5,"lantern",{hanging:true});
  }
  // Clear shared cross-corridors and light each buried level.
  for(const z of [3,depth-4]){box(1,y+1,z,width-2,y+2,z,"air");set(13,y+3,z,"lantern",{hanging:true});}
  box(0,y+4,0,width-1,y+4,depth-1,"stone_bricks");
 }
 box(0,ground,0,width-1,ground,depth-1,"grass_block");planted(c,ground);
 p.authoredExits=[entrance(c,2,3,ground),entrance(c,width-4,depth-4,ground,true)];p.entry={...p.authoredExits[0]};delete p.entry.side;delete p.entry.primary;
 p.authoredExitPaths=[[{x:width-4,y:ground+1,z:depth-1}]];
 p.passages.push({kind:"surface_lobbies_and_two_ladder_shafts",groundY:ground});
 return p;
}
function fortress(id,variant,index,canvas){
 const width=[37,41,45][index],depth=[39,43,43][index],mid=Math.floor(width/2),ground=2;
 const c=canvas(id,variant,width,depth,16,{floors:1,basementFloors:0,terrainMode:"basement",architecture:"moated_fortress",doorControls:[],moats:[],bridges:[]}),{p,box,set}=c;
 p.entry={x:mid,y:3,z:0};box(0,0,0,width-1,2,depth-1,"grass_block");
 // Lined, two-block-deep closed ring; no channel connects to exterior water.
 const trench=(x,z)=>x>=5&&x<=width-6&&z>=5&&z<=depth-6&&(x<9||x>width-10||z<9||z>depth-10);
 for(let x=4;x<=width-5;x++)for(let z=4;z<=depth-5;z++){
  if(trench(x,z)){set(x,0,z,"stone_bricks");set(x,1,z,"water");set(x,2,z,"water");}
  else if([[1,0],[-1,0],[0,1],[0,-1]].some(([dx,dz])=>trench(x+dx,z+dz))){box(x,0,z,x,2,z,"stone_bricks");set(x,3,z,"oak_fence");}
 }
 p.moats.push({x0:5,x1:width-6,z0:5,z1:depth-6,innerX0:9,innerX1:width-10,innerZ0:9,innerZ1:depth-10,bottomY:0,waterY:2,depth:2,lined:true});
 for(const [z0,z1] of [[0,10],[depth-11,depth-1]]){
  box(mid-1,2,z0,mid+1,2,z1,"oak_planks");box(mid-1,3,z0,mid+1,5,z1,"air");
  for(const x of [mid-2,mid+2])for(let z=z0;z<=z1;z++){set(x,2,z,"stone_bricks");set(x,3,z,"oak_fence");}
  p.bridges.push({x0:mid-1,x1:mid+1,z0,z1,y:2,guarded:true});
 }
 // Enclosing wall and two independently controlled entrances.
 for(const x of [9,width-10])box(x,3,9,x,7,depth-10,"stone_bricks");
 for(const z of [9,depth-10]){box(9,3,z,width-10,7,z,"stone_bricks");controlledDoor(c,mid,3,z);}
 for(const x of [9,width-10])for(const z of [9,depth-10]){box(x,8,z,x,11+index,z,"stone_bricks");set(x,12+index,z,"lantern");}
 const kinds=["great_room","treasury","kitchen",index===1?"library":"storehouse"];
 for(let row=0;row<2;row++)for(let bank=0;bank<2;bank++){
  const x0=bank?mid+2:10,x1=bank?width-11:mid-2,z0=row?21:11,z1=row?depth-12:19;
  const r=c.room(kinds[row*2+bank],x0,2,z0,x1,z1,"stone_bricks");
  const x=bank?x0:x1,z=z0+3;c.door(x,3,z,0);r.point={x:x+(bank?1:-1),y:3,z};
  set(x0+1,3,z0+1,kinds[row*2+bank]==="kitchen"?"smoker":"barrel");set(x0+1,5,z1-1,"lantern",{hanging:true});
  c.roof(x0,6,z0,x1,z1,index===1?"hip":"gable");
 }
 // Outer landscaping remains inside the surveyed footprint and uses the one
 // saved biome's ground, foliage and flower replacements.
 for(const x of [1,width-2])for(let z=2;z<depth-2;z+=3){set(x,3,z,"oak_leaves",{persistent_bit:true,update_bit:false});set(x+1,3,z,"poppy");}
 p.yards.push({kind:"moat_gardens",x0:0,x1:width-1,z0:0,z1:depth-1,y:2,foliage:true,path:true});
 p.authoredExits=[{...p.entry,side:"front",primary:true},{x:mid,y:3,z:depth-1,side:"rear"}];
 p.authoredExitPaths=[Array.from({length:depth},(_,z)=>({x:mid,y:3,z}))];
 return p;
}
export function defensiveBlueprint(id,variant,canvas){
 const index=DEFENSIVE_VARIANTS[id]?.indexOf(variant);if(index===undefined||index<0)throw new Error("Unknown defensive design");
 return id==="moated_fortress"?fortress(id,variant,index,canvas):underground(id,variant,index,canvas);
}
