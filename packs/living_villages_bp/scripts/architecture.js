import {HOUSE_STYLES,MAX_PLAN_CELLS,COMMUNITY_VARIANTS,SPIRAL_CASTLES,RETIRED_CASTLES} from "./architecture-catalog.js";
import {defensiveBlueprint,DEFENSIVE_VARIANTS} from "./defensive-architecture.js";
const ID=type=>type.includes(":") ? type : "minecraft:"+type;
// Dense cells use one predictable ordering for placement and terrain journals.
export function canvas(id,variant,width,depth,height,extra={}) {
  if(width*depth*height>MAX_PLAN_CELLS)throw new Error("Architecture cell budget exceeded");
  const blocks=Array.from({length:width*depth*height},(_,i)=>({x:Math.floor(i/(height*depth)),y:Math.floor(i/depth)%height,z:i%depth,type:"minecraft:air",states:{}}));
  const plan={id,variant,width,depth,height,blocks,beds:[],workplaces:[],arrivals:[],rooms:[],stairs:[],ladders:[],viewpoints:[],passages:[],yards:[],modules:[],entry:{x:Math.floor(width/2),y:1,z:0},...extra};
  const set=(x,y,z,type,states={})=>{
    if(![x,y,z].every(Number.isInteger) || x<0 || x>=width || y<0 || y>=height || z<0 || z>=depth)throw new Error(`Architecture outside ${id}:${variant}: ${x},${y},${z}`);
    blocks[(x*height+y)*depth+z]={x,y,z,type:ID(type),states};
  };
  const get=(x,y,z)=>blocks[(x*height+y)*depth+z];
  const box=(x0,y0,z0,x1,y1,z1,type,states)=>{for(let x=x0;x<=x1;x++)for(let y=y0;y<=y1;y++)for(let z=z0;z<=z1;z++)set(x,y,z,type,states);};
  const door=(x,y,z,direction=1)=>{set(x,y,z,"wooden_door",{direction,upper_block_bit:false,open_bit:false,door_hinge_bit:false});set(x,y+1,z,"wooden_door",{direction,upper_block_bit:true,open_bit:false,door_hinge_bit:false});};
  const bed=(x,y,z)=>{set(x,y,z,"bed",{direction:0,head_piece_bit:false,occupied_bit:false});set(x,y,z+1,"bed",{direction:0,head_piece_bit:true,occupied_bit:false});plan.beds.push({x,y,z});};
  const room=(name,x0,y,z0,x1,z1,material="oak_planks",roof=true)=>{
    box(x0+1,y+1,z0+1,x1-1,y+3,z1-1,"air");
    box(x0,y,z0,x1,y,z1,"oak_planks");
    for(const x of [x0,x1])box(x,y+1,z0,x,y+3,z1,material);
    for(const z of [z0,z1])box(x0,y+1,z,x1,y+3,z,material);
    if(roof)box(x0,y+4,z0,x1,y+4,z1,"spruce_planks");
    const r={name,x0,x1,z0,z1,y:y+1,point:{x:x0+2,y:y+1,z:z0+2}};plan.rooms.push(r);return r;
  };
  const roof=(x0,y,z0,x1,z1,style="gable")=>{
    box(x0,y,z0,x1,y,z1,"spruce_planks");
    if(style==="flat") {for(const x of [x0,x1])box(x,y+1,z0,x,y+1,z1,"oak_fence");return;}
    const pitchX=(x1-x0)<=(z1-z0),levels=Math.min(8,Math.floor(Math.min(x1-x0,z1-z0)/2));
    for(let n=1;n<=levels;n++) {
      const dx=style==="hip" || pitchX ? n : 0,dz=style==="hip" || !pitchX ? n : 0;
      if(x0+dx<=x1-dx && z0+dz<=z1-dz)box(x0+dx,y+n,z0+dz,x1-dx,y+n,z1-dz,"spruce_planks");
    }
  };
  const yard=(x0,y,z0,x1,z1,kind="front_yard")=>{
    box(x0,y,z0,x1,y,z1,"grass_block");
    const pathX=Math.min(x1-1,Math.max(x0+1,plan.entry.x));box(pathX,y,z0,pathX,y,z1,"cobblestone");
    for(const x of [x0+1,x1-1])for(let z=z0+1;z<z1;z+=3) {
      if(x===pathX)continue;set(x,y+1,z,"oak_leaves",{persistent_bit:true,update_bit:false});
      if(z+1<z1)set(x,y+1,z+1,"poppy");
    }
    plan.yards.push({kind,x0,x1,z0,z1,y,foliage:true,path:true});
  };
  const stair=(x,y,z,top)=>{
    // Five supported one-block rises connect floors four blocks apart.
    // A two-block landing beside the flight keeps every level reachable.
    const steps=[];
    for(let n=0;n<4;n++) {box(x,y+1,z+n*dir,x,y+1+n,z+n*dir,"oak_planks");steps.push({x,y:y+2+n,z:z+n*dir});}
    box(x,y+4,z+4,x,y+4,z+5,"oak_planks");
    plan.stairs.push({steps,fromY:y+1,toY:top,landing:{x,y:y+5,z:z+4}});
  };
  const ladder=(x,z,fromY,toY,dz=1)=>{
    box(x,fromY,z+dz,x,toY,z+dz,"stone_bricks");box(x,fromY,z,x,toY,z,"ladder",{facing_direction:dz===1 ? 2 : 3});
    plan.ladders.push({x,z,fromY,toY,support:{dx:0,dz}});
  };
  const job=(role,profession,x,y,z,type,standing)=>{set(x,y,z,type);plan.workplaces.push({role,profession,...standing,station:{x,y,z}});};
  return {p:plan,set,get,box,door,bed,room,roof,yard,stair,ladder,job};
}

function furnishedRoom(c,r,kind,index=0) {
  const {set,bed}=c,x=r.x0+1,z=r.z0+1,y=r.y;
  if(kind==="bedroom") {bed(x,y,z);set(r.x1-1,y,z,"barrel");}
  else if(kind==="kitchen") {set(x,y,z,"smoker");set(r.x1-1,y,z,"barrel");set(r.x1-1,y,r.z1-1,"crafting_table");}
  else if(kind==="library" || kind==="classroom") {
    for(let a=r.z0+1;a<r.z1-1;a++)set(x,y,a,"bookshelf");set(r.x1-1,y,r.z1-1,"lectern");
    if(kind==="classroom")set(x+1,y,z+2,"oak_planks");
  } else if(kind==="storehouse" || kind==="treasury") {
    set(x,y,z,"barrel");set(r.x1-1,y,z,"barrel");if(kind==="treasury")set(r.x1-1,y,r.z1-1,"gold_block");
  } else if(kind==="ward") {bed(x,y,z);set(r.x1-1,y,z,"brewing_stand");}
  else if(kind==="workshop") {set(x,y,z,index%2 ? "smithing_table" : "crafting_table");set(r.x1-1,y,z,"barrel");}
  else {set(x,y,z,"oak_planks");set(r.x1-1,y,z,"barrel");}
  set(r.x0+1,y+2,r.z1-1,"lantern",{hanging:true});
}

// Two banks of actual enclosed rooms face a wide common corridor. The west
// service bay contains a real switchback stair with one flight per floor.
function residence(id,variant,{columns=1,floors=1,basement=0,yard=3,roof="gable",material="oak_planks",kind="home",style=0,roomKinds,features}={}) {
  const width=columns*5+9,depth=18+yard,entryGround=basement*4,height=floors*4+(roof==="flat" ? 5 : 10);
  const c=canvas(id,variant,width,depth,height,{floors,basementFloors:basement,terrainMode:basement ? "basement" : "flat",architecture:kind});
  const {p,box,set,room,door,roof:makeRoof}=c;
  p.entry={x:9+Math.floor(columns/2)*5,y:entryGround+1,z:0};
  box(0,0,0,width-1,0,depth-1,"cobblestone");
  if(yard)c.yard(0,entryGround,0,width-1,yard-1,style%2 ? "courtyard" : "front_yard");
  const z0=yard+1,frontEnd=z0+5,hallZ=frontEnd+1,rearStart=hallZ+3,rearEnd=rearStart+5;
  for(let floor=0;floor<floors;floor++) {
    const y=floor*4;
    // Outer service/stair bay and three-block-wide corridor.
    box(1,y,z0,width-2,y,rearEnd,"oak_planks");
    for(const z of [z0,rearEnd])box(1,y+1,z,6,y+3,z,material);
    box(1,y+1,z0,1,y+3,rearEnd,material);
    box(6,y+1,z0,6,y+3,rearEnd,material);
    box(6,y+1,hallZ,6,y+2,hallZ+1,"air");
    for(let col=0;col<columns;col++)for(let row=0;row<2;row++) {
      const x0=7+col*5,x1=x0+5,rz=row ? rearStart : z0;
      const name=roomKinds ? roomKinds[(floor*columns*2+col*2+row)%roomKinds.length] : kind==="mansion" || kind==="mini_mansion" ? (floor===basement && col===Math.floor(columns/2) && row===0 ? "foyer" : ["bedroom","library","dining_room","sitting_room","study","kitchen"][(floor*columns*2+col*2+row)%6]) :
        floor===0 && basement ? "cellar" : row ? "bedroom" : col%2 ? "kitchen" : "living_room";
      const r=room(name,x0,y,rz,x1,rz+5,material,false);r.floor=floor;r.wing=row ? "rear" : "front";
      door(x0+2,y+1,row ? rz : rz+5);
      // Each room has real windows; a bedside keeps a reachable free side.
      set(x0+2,y+2,row ? rz+5 : rz,"glass");furnishedRoom(c,r,name==="cellar" ? "storehouse" : name);
    }
    // Exterior windows and biome-matched corner framing break up large walls.
    for(const x of [1,width-2])for(const z of [z0+2,hallZ+1,rearEnd-2])box(x,y+2,z,x,y+3,z,"glass");
    for(const x of [1,width-2])for(const z of [z0,rearEnd])box(x,y+1,z,x,y+3,z,"oak_log");
    // Enclose the short ends of the common corridor, leaving access to stairs.
    box(width-2,y+1,hallZ,width-2,y+3,hallZ+2,material);
    for(const x of [2,width-3])set(x,y+3,hallZ+1,"lantern",{hanging:true});
    // Floors/ceilings cover the hall and the stair bay before carving flights.
    box(1,y+4,z0,width-2,y+4,rearEnd,"oak_planks");
  }
  if((kind==="mansion" || kind==="mini_mansion") && yard>=5) {
    for(const x of [p.entry.x-2,p.entry.x+2])box(x,entryGround+1,yard-2,x,entryGround+3,yard-2,"oak_fence");
    box(p.entry.x-3,entryGround+4,yard-3,p.entry.x+3,entryGround+4,yard+1,"spruce_planks");
  }
  // Entry passes through the front-center foyer/living room to the corridor.
  door(p.entry.x,entryGround+1,z0);
  box(p.entry.x,entryGround,0,p.entry.x,entryGround,z0,"cobblestone");
  // Supported stair flights alternate direction inside the service bay.
  for(let floor=0;floor<floors-1;floor++) {
    const y=floor*4,x=floor%2 ? 4 : 2,z=floor%2 ? hallZ+1 : hallZ-3,dir=floor%2 ? -1 : 1;
    box(2,y+1,hallZ-4,4,y+7,hallZ+3,"air");
    // Full supporting blocks, one rise at a time, and a free side landing.
    const steps=[];
    for(let n=0;n<4;n++) {box(x,y+1,z+n*dir,x,y+1+n,z+n*dir,"oak_planks");steps.push({x,y:y+2+n,z:z+n*dir});}
    box(2,y+4,Math.min(z+4*dir,z+5*dir),4,y+4,Math.max(z+4*dir,z+5*dir),"oak_planks");
    p.stairs.push({steps,fromY:y+1,toY:y+5,landing:{x:3,y:y+5,z:z+4*dir}});
  }
  // A second staircase/ladder is unnecessary: the switchback landings link all floors.
  makeRoof(0,floors*4,z0-1,width-1,rearEnd+1,roof);
  if(style===1) {box(width-1,entryGround+1,z0,width-1,entryGround+2,rearEnd,"oak_fence");}
  if(style===2) {for(const x of [1,width-2])box(x,entryGround+1,z0,x,floors*4,z0,"oak_log");}
  if(p.beds.length)for(let i=0;i<Math.min(2,Math.max(1,p.beds.length-1));i++)p.arrivals.push({x:8+i,y:entryGround+1,z:hallZ+1,type:"minecraft:villager_v2"});
  if(features)features(c,{z0,hallZ,rearEnd,entryGround});
  if(roof==="flat" && id!=="house_hillside") {
    c.ladder(3,rearEnd-2,1,floors*4,1);
    set(3,floors*4+1,rearEnd-2,"air");set(3,floors*4+2,rearEnd-2,"air");
    p.viewpoints.push({x:4,y:floors*4+1,z:rearEnd-2});
    if(kind==="mansion" || kind==="mini_mansion")c.yard(7,floors*4,z0+1,width-3,rearEnd-1,"roof_garden");
  }
  door(p.entry.x,entryGround+1,z0);
  set(p.entry.x,p.entry.y,0,"air");set(p.entry.x,p.entry.y+1,0,"air");
  return p;
}

function courtyardFeatures(c,{entryGround,z0,rearEnd}) {
  const {p,box,set}=c;
  for(const x of [0,p.width-1])box(x,entryGround+1,0,x,entryGround+1,z0-1,"oak_fence");
  for(const x of [1,p.width-2])set(x,entryGround+2,1,"lantern");
  // Chimneys and framed corners create a silhouette independent of palette.
  box(p.width-3,p.floors*4,z0+2,p.width-3,Math.min(p.height-1,p.floors*4+3),z0+2,"stone_bricks");
}
function civicExpansion(id,variant) {
  if(id==="well" || id==="town_square" || id==="market") {
    const c=canvas(id,variant,15,15,id==="market" ? 7 : 6,{floors:1,basementFloors:0,terrainMode:"flat"}),{p,box,set}=c;
    box(0,0,0,14,0,14,"cobblestone");c.yard(0,0,0,14,14,"public_garden");
    box(6,0,0,8,0,14,"stone_bricks");box(0,0,6,14,0,8,"stone_bricks");
    if(id==="market") {
      for(const x of [1,9])for(const z of [2,9]) {
        for(const dx of [0,4])for(const dz of [0,3])box(x+dx,1,z+dz,x+dx,4,z+dz,"oak_fence");
        box(x,5,z,x+4,5,z+3,"green_wool");box(x+1,1,z+1,x+3,1,z+1,"oak_planks");set(x+1,2,z+1,"barrel");
      }
      c.job("trader",undefined,2,2,3,"barrel",{x:3,y:1,z:4});
    } else if(id==="well") {box(5,1,5,9,1,9,"stone_bricks");box(6,1,6,8,1,8,"water");for(const x of [5,9])for(const z of [5,9])box(x,2,z,x,3,z,"oak_fence");c.roof(4,4,4,10,10,"flat");}
    else {set(7,1,7,"stone_bricks");set(7,2,7,"bell");for(const x of [3,11])box(x,1,5,x,1,9,"oak_planks");}
    return p;
  }
  if(id==="lookout")return tower(id,variant,4,"stone_bricks","hip");
  const workplace={blacksmith:["blacksmith","armorer","blast_furnace"],repair:["repairer","toolsmith","smithing_table"],fletcher:["fletcher","fletcher","fletching_table"],tailor:["tailor","sheperd","loom"],trader:["trader",undefined,"barrel"],enchanter:["librarian","librarian","lectern"],armory:["armorer","armorer","blast_furnace"]}[id];
  return residence(id,variant,{columns:2,floors:id==="inn" || id==="enchanter" ? 2 : 1,yard:5,roof:"hip",material:id==="armory" || id==="guard_station" ? "stone_bricks" : "oak_planks",kind:id,style:2,
    roomKinds:id==="inn" ? ["dining_room","kitchen","bedroom","bedroom"] : id==="guard_station" ? ["bedroom","storehouse","bedroom","workshop"] : ["workshop","bedroom","storehouse","living_room"],
    features(c,context){courtyardFeatures(c,context);if(workplace){const r=c.p.rooms[0];c.job(...workplace.slice(0,2),r.x1-1,r.y,r.z1-1,workplace[2],r.point);}if(id==="fletcher")for(const x of [1,3,5])c.set(x,1,2,"hay_block");}
  });
}
function tower(id,variant,floors,material,roofStyle,size=variant==="stepped" ? 13 : 11) {
  const height=floors*4+8,c=canvas(id,variant,size,size,height,{floors,basementFloors:0,terrainMode:"flat"}),{p,box,set}=c;
  box(0,0,0,size-1,0,size-1,"cobblestone");
  for(let floor=0;floor<floors;floor++) {
    const inset=variant==="stepped" ? Math.min(2,Math.floor(floor/2)) : 1,y=floor*4;
    const r=c.room(floor===floors-1 ? "observatory" : "study",inset,y,inset,size-1-inset,size-1-inset,material);
    c.door(Math.floor(size/2),y+1,inset);set(size-1-inset,y+2,Math.floor(size/2),"glass");
    set(2+inset,y+1,2+inset,"bookshelf");set(size-3-inset,y+1,2+inset,"barrel");
    r.point={x:Math.floor(size/2),y:y+1,z:Math.floor(size/2)};
  }
  c.ladder(Math.floor(size/2),size-3,1,floors*4,1);c.roof(0,floors*4,0,size-1,size-1,roofStyle);
  // Restore the supported shaft through floor slabs and its open top exit.
  c.ladder(Math.floor(size/2),size-3,1,floors*4,1);
  set(Math.floor(size/2),floors*4+1,size-3,"air");set(Math.floor(size/2),floors*4+2,size-3,"air");
  set(Math.floor(size/2),floors*4+1,size-4,"air");set(Math.floor(size/2),floors*4+2,size-4,"air");
  p.viewpoints.push({x:Math.floor(size/2),y:floors*4+1,z:size-4});
  return p;
}
function institution(id,variant,index) {
  const config={
    school:{rooms:["classroom","library","classroom","workshop"],job:["librarian","librarian","lectern"]},
    library:{rooms:["library","study","library","reading_room"],job:["librarian","librarian","lectern"]},
    tavern:{rooms:["taproom","kitchen","dining_room","bedroom"],job:["trader",undefined,"barrel"]},
    restaurant:{rooms:["dining_room","kitchen","dining_room","storehouse"],job:["trader",undefined,"barrel"]},
    doctor:{rooms:["consulting_room","ward","herb_room","storehouse"],job:["cleric","cleric","brewing_stand"]},
    pet_store:{rooms:["shop","pet_room","storehouse","bedroom"],job:["trader",undefined,"barrel"]},
    kennel:{rooms:["kennel","feed_room","kennel","storehouse"]},
    shed:{rooms:["workshop","storehouse","workshop","garden_room"]}
  }[id];
  const floors=index===1 ? 2 : 1,columns=index===0 ? 1 : 2,yard=index===0 ? 2 : 6;
  return residence(id,variant,{columns,floors,yard,roof:["gable","hip","flat"][index],kind:id,roomKinds:config.rooms,style:index,
    features(c,context){
      if(index>0)courtyardFeatures(c,context);
      if(config.job){const r=c.p.rooms[0];c.job(config.job[0],config.job[1],r.x1-1,r.y,r.z1-1,config.job[2],r.point);}
      if(id==="school")for(const r of c.p.rooms.filter(r=>r.name==="classroom"))c.set(r.x0+3,r.y,r.z0+3,"oak_planks");
      if(id==="pet_store" || id==="kennel") {
        const r=c.p.rooms.find(r=>["pet_room","kennel"].includes(r.name));
        // A built-in feeding pen: animal populations are not generated yet.
        c.set(r.x0+1,r.y,r.z0+1,"hay_block");c.set(r.x1-1,r.y,r.z0+1,"cauldron");
        for(let x=r.x0+1;x<r.x1;x++)c.set(x,r.y,r.z1-1,"oak_fence");
        c.set(r.x0+2,r.y,r.z1-1,"fence_gate",{direction:0,in_wall_bit:false,open_bit:false});
      }
    }
  });
}
function temple(id,variant,index) {
  const cathedral=id==="cathedral",w=cathedral ? 25+index*2 : 17+index*2,d=cathedral ? 31 : 23,h=cathedral ? 27 : 21;
  const c=canvas(id,variant,w,d,h,{floors:1,basementFloors:0,terrainMode:"flat"}),{p,box,set}=c,center=Math.floor(w/2);
  box(0,0,0,w-1,0,d-1,"cobblestone");
  const nave=c.room("nave",4,0,4,w-5,d-3,"stone_bricks");
  // Raise the nave's clear vaulted volume and add a higher gabled roof.
  box(5,1,5,w-6,7,d-4,"air");
  for(const x of [4,w-5])box(x,4,4,x,7,d-3,"stone_bricks");
  for(const z of [4,d-3])box(4,4,z,w-5,7,z,"stone_bricks");
  c.roof(3,8,3,w-4,d-2,index===1 ? "hip" : "gable");
  c.door(center,1,4);box(center,0,0,center,0,4,"stone_bricks");
  for(const x of [5,w-6])for(let z=7;z<d-5;z+=4){set(x,1,z,"oak_planks");set(x,2,z,"lantern");}
  for(let z=6;z<d-4;z+=4)for(const x of [4,w-5]){set(x,3,z,"glass");set(x,5,z,"glass");}
  set(center,1,d-5,"lectern");p.workplaces.push({role:"cleric",profession:"cleric",x:center,y:1,z:d-6,station:{x:center,y:1,z:d-5}});
  const towers=cathedral || index===1 ? [0,w-7] : [0];
  for(const x of towers) {
    const r=c.room("bell_tower",x,0,0,x+6,6,"stone_bricks");c.door(x+3,1,6);c.door(x===0 ? x+6 : x,1,3,0);
    box(x,4,0,x,cathedral ? 17 : 11,6,"stone_bricks");box(x+6,4,0,x+6,cathedral ? 17 : 11,6,"stone_bricks");
    for(const z of [0,6])box(x,4,z,x+6,cathedral ? 17 : 11,z,"stone_bricks");
    const top=cathedral ? 18 : 12;box(x,top,0,x+6,top,6,"oak_planks");c.ladder(x+3,3,1,top,1);c.roof(x,top+4,0,x+6,6,"hip");set(x+2,top+1,2,"bell");
    p.viewpoints.push({x:x+2,y:top+1,z:3});r.point={x:x+2,y:1,z:3};
  }
  if(index===2) {c.yard(0,0,8,3,d-1,"cloister_garden");for(let z=8;z<d;z+=3)box(2,1,z,2,3,z,"oak_fence");}
  if(cathedral && index===1) {
    // Side transept chapels extend the cross-shaped silhouette.
    for(const x of [0,w-7]){const r=c.room("transept_chapel",x,0,12,x+6,20,"stone_bricks");c.door(x===0 ? x+6 : x,1,16,0);set(x+2,1,14,"bookshelf");r.point={x:x+2,y:1,z:16};}
  }
  nave.point={x:center,y:1,z:8};return p;
}
// A five-by-five stair ring wraps a solid three-by-three core. Only the
// individual steps span the shaft; there are no intermediate floor slabs.
export function spiralStair(c,cx,cz,fromY,toY,offset=2) {
  const ring=[];
  for(let x=-2;x<=2;x++)ring.push([x,-2]);
  for(let z=-1;z<=2;z++)ring.push([2,z]);
  for(let x=1;x>=-2;x--)ring.push([x,2]);
  for(let z=1;z>=-1;z--)ring.push([-2,z]);
  c.box(cx-1,fromY,cz-1,cx+1,toY,cz+1,"oak_log");
  const steps=[];
  for(let n=0;n<=toY-fromY;n++) {
    const [dx,dz]=ring[(n+offset)%ring.length],y=fromY+n;
    c.set(cx+dx,y,cz+dz,"oak_planks");steps.push({x:cx+dx,y:y+1,z:cz+dz});
    // Three approach steps need jumping headroom through the landing slab.
    if(y<toY && y+3>=toY)c.set(cx+dx,toY,cz+dz,"air");
  }
  const landing=steps.at(-1);
  c.p.stairs.push({kind:"spiral",fromY:fromY+1,toY:toY+1,steps,landing});
  (c.p.openShafts ??= []).push({x:cx,z:cz,fromY:fromY+1,toY,clearHeight:toY-fromY-1});
  return steps[0];
}
function spiralTower(id,variant,{deck=24,mill=false}={}) {
  const width=mill ? 25 : 15,depth=mill ? 19 : 17,height=deck+14,c=canvas(id,variant,width,depth,height,{floors:2,basementFloors:0,terrainMode:"flat"}),{p,box,set}=c;
  const mid=Math.floor(width/2),x0=mill ? mid-4 : 1,x1=mill ? mid+4 : width-2,z0=mill ? 5 : 1,z1=mill ? 15 : depth-2,cz=Math.floor((z0+z1)/2);
  box(0,0,0,width-1,0,depth-1,"cobblestone");
  const lower=c.room("stair_hall",x0,0,z0,x1,z1,"stone_bricks",false);
  for(const x of [x0,x1])box(x,4,z0,x,deck-1,z1,"stone_bricks");
  for(const z of [z0,z1])box(x0,4,z,x1,deck-1,z,"stone_bricks");
  for(let y=6;y<deck;y+=6)for(const x of [x0,x1])set(x,y,cz,"glass");
  const upper=c.room(mill ? "mill_room" : id==="observatory" ? "observatory" : "watch_room",x0,deck,z0,x1,z1,"stone_bricks");
  upper.point={x:mid,y:deck+1,z:cz};furnishedRoom(c,upper,mill ? "storehouse" : "library");
  for(const x of [x0,x1])box(x,deck+2,cz,x,deck+3,cz,"glass");
  for(const z of [z0,z1])box(mid,deck+2,z,mid,deck+3,z,"glass");
  if(id==="observatory"){set(x1-1,deck+1,z1-1,"oak_fence");set(x1-1,deck+2,z1-1,"barrel");set(x1-2,deck+2,z1-1,"iron_bars");}
  c.roof(x0-1,deck+4,z0-1,x1+1,z1+1,id==="spire" ? "hip" : "flat");
  lower.point=spiralStair(c,mid,cz,0,deck);c.door(mid,1,z0);
  p.entry={x:mid,y:1,z:0};p.viewpoints.push({...upper.point});
  if(mill) {
    set(x0+1,deck+1,z0+1,"grindstone",{attachment:"standing",direction:0});set(x1-1,deck+1,z0+1,"hay_block");
    c.job("miller","farmer",x1-1,deck+1,z1-1,"composter",{x:x1-2,y:deck+1,z:z1-1});
    const hub=deck+3;for(let n=-8;n<=8;n++){set(mid+n,hub,2,"white_wool");set(mid,hub+n,2,"white_wool");}
    box(mid,hub,2,mid,hub,z0,"oak_log",{pillar_axis:"z"});
  }
  return p;
}

function castle(id,variant,seed,index,spiral=false) {
  let state=(seed>>>0)||0x9e3779b9;
  const roll=n=>{state^=state<<13;state^=state>>>17;state^=state<<5;return (state>>>0)%n;};
  const pool=["kitchen","stable","barracks","library","jail"];
  for(let i=pool.length-1;i>0;i--){const j=roll(i+1);[pool[i],pool[j]]=[pool[j],pool[i]];}
  const optional=pool.slice(0,2),basement=optional.includes("jail") ? 1 : 0,ground=basement*4;
  const width=[37,41,35,39,45][index],depth=41,height=ground+25;
  const c=canvas(id,variant,width,depth,height,{floors:basement+3,basementFloors:basement,terrainMode:basement ? "basement" : "flat",layoutSeed:seed>>>0,architecture:"modular_castle"}),{p,box,set}=c,center=Math.floor(width/2);
  p.entry={x:center,y:ground+1,z:0};box(0,0,0,width-1,0,depth-1,"cobblestone");box(0,ground,0,width-1,ground,depth-1,"cobblestone");
  const material=index===2 ? "oak_log" : "stone_bricks";
  for(const x of [1,width-4])box(x,ground+1,1,x+2,ground+4,depth-2,material);
  for(const z of [1,depth-4])box(1,ground+1,z,width-2,ground+4,z+2,material);
  for(let x=1;x<width-1;x+=2)for(const z of [1,depth-2])set(x,ground+5,z,material);
  for(let z=1;z<depth-1;z+=2)for(const x of [1,width-2])set(x,ground+5,z,material);
  box(center-1,ground+1,0,center+1,ground+3,3,"air");
  for(let x=center-1;x<=center+1;x++)set(x,ground+1,2,"fence_gate",{direction:0,in_wall_bit:false,open_bit:false});
  p.passages.push({x:center,fromZ:0,toZ:10,y:ground+1});
  p.modules.push({kind:"curtain_walls"},{kind:"parapets"},{kind:"gatehouse"});
  for(const x of [0,width-7])for(const z of [0,depth-7]) {
    const spire=roll(2)===0,levels=spire ? 3 : 2;
    const deck=spiral ? (spire ? 16 : 12) : levels*4;
    if(spiral) {
      const lower=c.room("stair_hall",x,ground,z,x+6,z+6,material,false);
      box(x+1,ground+4,z+1,x+5,ground+deck-1,z+5,"air");
      for(const px of [x,x+6])box(px,ground+4,z,px,ground+deck-1,z+6,material);
      for(const pz of [z,z+6])box(x,ground+4,pz,x+6,ground+deck-1,pz,material);
      const upper=c.room("bedroom",x,ground+deck,z,x+6,z+6,material);upper.point={x:x+2,y:upper.y,z:z+3};
      // Bed is on the upper landing, clear of the final stairwell openings.
      c.bed(x+3,upper.y,z+2);lower.point=spiralStair(c,x+3,z+3,ground,ground+deck,x===0 ? 0 : 2);
    } else {
      for(let floor=0;floor<levels;floor++) {
        const r=c.room(floor ? "bedroom" : "guard_room",x,ground+floor*4,z,x+6,z+6,material);
        if(floor)c.bed(x+1,r.y,z+1);
        r.point={x:x+2,y:r.y,z:z+3};
      }
      c.ladder(x+3,z+3,ground+1,ground+levels*4,1);
    }
    c.door(x===0 ? x+4 : x+2,ground+1,z===0 ? z+6 : z);
    c.roof(x,ground+deck+4,z,x+6,z+6,spire ? "hip" : "flat");
    for(const px of [x,x+6])for(const pz of [z,z+6])box(px,ground+deck+1,pz,px,ground+deck+3,pz,material);
    p.modules.push(spiral ? {kind:spire ? "spire" : "tower",x,z,levels:2,openShaft:true,deck} : {kind:spire ? "spire" : "tower",x,z,levels});
    p.viewpoints.push({x:x+2,y:ground+deck+1,z:z+3});
  }
  const great=c.room(index===2 ? "great_room" : "throne_room",center-7,ground,23,center+7,34,index===2 ? "oak_planks" : "stone_bricks");
  box(center-6,ground+1,24,center+6,ground+7,33,"air");
  for(const x of [center-7,center+7])box(x,ground+4,23,x,ground+7,34,material);
  for(const z of [23,34])box(center-7,ground+4,z,center+7,ground+7,z,material);
  c.roof(center-8,ground+8,22,center+8,35,index===2 ? "gable" : "hip");c.door(center,ground+1,23);
  set(center,ground+1,32,"oak_planks");set(center,ground+2,33,"oak_planks");
  great.point={x:center,y:ground+1,z:27};p.modules.push({kind:great.name,x:center-7,z:23});
  const treasury=c.room(index===2 ? "storehouse" : "treasury",center+8,ground,24,center+13,32,"stone_bricks");
  c.door(center+7,ground+1,28,0);c.door(center+8,ground+1,28,0);furnishedRoom(c,treasury,index===2 ? "storehouse" : "treasury");
  p.modules.push({kind:treasury.name,x:center+8,z:24});
  for(const [i,kind] of optional.entries()) {
    const x=i ? width-14-roll(2)*2 : 5+roll(2)*2,y=kind==="jail" ? 0 : ground,back=kind==="kitchen" ? 18 : kind==="library" ? 19 : 20;
    if(kind==="jail") {
      const a=c.room("jail_cell",x,y,12,x+4,20,"stone_bricks"),b=c.room("jail_cell",x+4,y,12,x+8,20,"stone_bricks");
      c.door(x+4,1,16,0);for(const z of [13,14,18,19])box(x+4,1,z,x+4,3,z,"iron_bars");
      c.ladder(x+2,14,1,ground,1);a.point={x:x+2,y:1,z:17};b.point={x:x+6,y:1,z:17};c.bed(x+1,1,18);c.bed(x+5,1,18);
    } else {
      const r=c.room(kind,x,y,12,x+8,back,kind==="stable" ? "oak_planks" : "stone_bricks");
      c.door(i ? x : x+8,y+1,16,0);r.point={x:x+4,y:y+1,z:16};
      furnishedRoom(c,r,kind==="barracks" ? "bedroom" : kind);
      if(kind==="library"){for(let z=13;z<19;z++)set(x+1,y+1,z,"air");for(let px=x+1;px<x+8;px++)set(px,y+1,13,"bookshelf");}
      if(kind==="stable") {for(const px of [x+1,x+6]){set(px,y+1,13,"hay_block");box(px,y+1,17,px,y+2,19,"oak_fence");}}
    }
    p.modules.push({kind,x,z:12,depth:back-12+1,basement:kind==="jail"});
  }
  // Access to the wall walk is independent of whether a corner has a spire.
  c.ladder(4,10,ground+1,ground+4,-1);set(4,ground+4,10,"ladder",{facing_direction:3});
  box(3,ground+4,9,4,ground+4,9,"stone_bricks");
  p.viewpoints.push({x:3,y:ground+5,z:10});
  p.arrivals.push({x:center,y:ground+1,z:12,type:"minecraft:villager_v2"});
  return p;
}

// Community buildings share tested room/stair primitives, with purpose-built
// yards, equipment, glazed roofs and silhouettes rather than palette-only variants.
function community(id,variant,index) {
  if(id==="windmill" && index===1)return spiralTower(id,variant,{deck:20,mill:true});
  if(id==="observatory" && index===1)return spiralTower(id,variant);
  if(id==="windmill")return windmill(id,variant,index);
  if(id==="stable")return stable(id,variant,index);
  if(id==="observatory") {
    const p=tower(id,variant,[2,5,3][index],"stone_bricks","flat",[11,15,19][index]);
    const at=(x,y,z)=>p.blocks[(x*p.height+y)*p.depth+z];
    const set=(x,y,z,type)=>Object.assign(at(x,y,z),{type:ID(type),states:{}});
    const mid=Math.floor(p.width/2),roof=p.floors*4;
    if(index!==1)for(let n=0;n<3;n++) {
      const radius=3-n,y=roof+2+n;
      for(let x=mid-radius;x<=mid+radius;x++)for(let z=mid-radius;z<=mid+radius;z++)if(n===2 || x===mid-radius || x===mid+radius || z===mid-radius || z===mid+radius)set(x,y,z,"glass");
    }
    set(2,roof+1,2,"oak_fence");set(2,roof+2,2,"barrel");set(2,roof+2,3,"iron_bars");
    for(const q of [...p.viewpoints,...p.ladders.map(l=>({x:l.x,y:roof+1,z:l.z}))])for(const dy of [0,1])set(q.x,q.y+dy,q.z,"air");
    return p;
  }
  if(id==="granary" && index===2) {
    const p=tower(id,variant,3,"oak_planks","hip",13);
    for(const r of p.rooms)r.name="grain_store";
    for(const b of p.blocks)if(b.type==="minecraft:bookshelf")b.type="minecraft:hay_block";
    return p;
  }
  const specs={
    bakery:{rooms:["bakery","kitchen","storehouse","bedroom"],job:["baker","farmer","composter"]},
    granary:{rooms:["grain_store","storehouse","weigh_room","bedroom"],job:["farmer","farmer","composter"]},
    sawmill:{rooms:["saw_room","workshop","timber_store","bedroom"],job:["carpenter","toolsmith","smithing_table"]},
    greenhouse:{rooms:["plant_nursery","potting_room","seed_room","herb_room"],job:["gardener","farmer","composter"]},
    bathhouse:{rooms:["bath_room","changing_room","bath_room","linen_room"]},
    town_hall:{rooms:["council_room","records_room","meeting_room","storehouse"],job:["clerk","librarian","lectern"]},
    post_office:{rooms:["mail_room","sorting_room","storehouse","bedroom"],job:["courier",undefined,"barrel"]}
  },spec=specs[id];
  return residence(id,variant,{columns:id==="town_hall" ? [2,3,2][index] : id==="bathhouse" ? [2,2,3][index] : index===0 ? 1 : 2,floors:id==="granary" ? [2,1,3][index] : index===1 ? 2 : 1,yard:[4,3,8][index],roof:["gable","hip","flat"][index],kind:id,roomKinds:spec.rooms,style:index,
    features(c,context) {
      const {p,set,box}=c;
      if(index===2)courtyardFeatures(c,context);
      for(const r of p.rooms) {
        const x=r.x0+1,z=r.z0+1,y=r.y;
        if(["bakery","kitchen"].includes(r.name)) {set(x,y,z,"smoker");set(r.x1-1,y,z,"hay_block");box(x,p.floors*4,context.z0,x,Math.min(p.height-1,p.floors*4+6),context.z0,"stone_bricks");}
        if(["grain_store","weigh_room"].includes(r.name)) {set(x,y,z,"hay_block");set(r.x1-1,y,z,"hay_block");set(x,y+1,z,"hay_block");}
        if(["mail_room","sorting_room","records_room"].includes(r.name)) {set(x,y,z,"bookshelf");set(r.x1-1,y,z,"barrel");set(x,y+1,z,"bookshelf");}
        if(["council_room","meeting_room"].includes(r.name)) {box(x,y,z,r.x1-1,y,z,"oak_planks");set(r.x0+2,y,z,"air");set(r.x1-1,y,r.z1-1,"lectern");}
        if(r.name==="bath_room") {set(x,y,z+2,"water");set(x+1,y,z+2,"stone_bricks");set(x,y,z+1,"stone_bricks");set(x,y,z+3,"stone_bricks");r.point={x:r.x0+3,y,z:r.z0+3};}
        if(["plant_nursery","potting_room","seed_room"].includes(r.name)) {set(x,y,z,"cauldron");set(x,y+1,z,"oak_leaves",{persistent_bit:true,update_bit:false});}
        if(["saw_room","timber_store"].includes(r.name)) {set(x,y,z,"oak_log",{pillar_axis:"x"});set(r.x1-1,y,z,"stone_bricks");}
      }
      if(id==="town_hall") {
        for(const x of [p.entry.x-2,p.entry.x+2])box(x,1,1,x,3,1,"stone_bricks");
        box(p.entry.x-2,4,1,p.entry.x+2,4,1,"stone_bricks");set(p.entry.x,5,1,"bell");
      }
      if(id==="post_office") {
        for(const x of [1,5])box(x,1,0,x,3,0,"oak_fence");box(1,4,0,5,4,2,"spruce_planks");
        set(2,1,1,"barrel");set(4,1,1,"barrel");set(1,5,0,"white_wool");
      }
      if(id==="bathhouse") {
        for(let x=3;x<p.width-3;x+=4)for(let z=context.z0+1;z<context.rearEnd;z++) {
          const b=c.get(x,p.floors*4,z);if(b?.type==="minecraft:spruce_planks")set(x,p.floors*4,z,"glass");
        }
        if(index===2){box(1,0,2,6,0,6,"stone_bricks");box(2,0,3,5,0,5,"water");for(const x of [1,6])box(x,1,2,x,1,6,"oak_planks");}
      }
      if(id==="sawmill") {
        if(index===0){const r=p.rooms[0];box(r.x0+1,r.y,context.z0,r.x1-1,r.y+2,context.z0,"air");}
        box(1,1,1,5,1,1,"oak_log",{pillar_axis:"x"});box(1,1,2,3,1,2,"oak_log",{pillar_axis:"x"});
        if(index>0){for(const x of [1,5])box(x,1,0,x,4,0,"oak_log");box(1,5,0,5,5,0,"oak_planks");}
      }
      if(id==="greenhouse")for(const b of p.blocks) {
        if(b.type==="minecraft:spruce_planks" && b.y>=p.floors*4 && b.x%4!==0)b.type="minecraft:glass";
        if(b.type==="minecraft:oak_planks" && b.y%4>1 && b.x>=7)b.type="minecraft:glass";
      }
      if(spec.job){const r=p.rooms[0];c.job(spec.job[0],spec.job[1],r.x1-1,r.y,r.z1-1,spec.job[2],{x:r.x0+3,y:r.y,z:r.z0+3});}
    }
  });
}
function windmill(id,variant,index) {
  const size=[21,25,29][index],floors=[2,3,4][index],height=floors*4+9;
  const c=canvas(id,variant,size,19,height,{floors,basementFloors:0,terrainMode:"flat"}),{p,box,set}=c,mid=Math.floor(size/2);
  p.entry={x:mid,y:1,z:0};box(0,0,0,size-1,0,18,"cobblestone");c.yard(0,0,0,size-1,3,"mill_yard");
  for(let f=0;f<floors;f++) {
    const r=c.room(f ? "grain_store" : "mill_room",mid-4,f*4,5,mid+4,15,index===1 ? "stone_bricks" : "oak_planks");
    r.point={x:mid,y:f*4+1,z:9};set(mid-3,f*4+1,6,f ? "hay_block" : "grindstone",f ? {} : {attachment:"standing",direction:0});set(mid+3,f*4+1,6,"barrel");
  }
  c.door(mid,1,5);c.roof(mid-5,floors*4,4,mid+5,16,["gable","hip","flat"][index]);
  c.ladder(mid+1,12,1,floors*4,1);set(mid+1,floors*4+1,12,"air");set(mid+1,floors*4+2,12,"air");
  set(mid,floors*4+1,12,"air");set(mid,floors*4+2,12,"air");
  p.viewpoints.push({x:mid,y:floors*4+1,z:12});
  // Four static cloth sails, clear of the walking entrance. No moving machinery.
  const hub=9+index*3,span=6+index;
  for(let n=-span;n<=span;n++) {
    if(index===2){set(mid+n,hub+n,2,"white_wool");set(mid+n,hub-n,2,"white_wool");}
    else {set(mid+n,hub,2,"white_wool");set(mid,hub+n,2,"white_wool");if(index===1 && Math.abs(n)>2)set(mid+n,hub+1,2,"white_wool");}
  }
  set(mid,hub,2,"oak_log",{pillar_axis:"z"});c.job("miller","farmer",mid+3,1,14,"composter",{x:mid+2,y:1,z:14});
  return p;
}
function stable(id,variant,index) {
  const width=[19,25,23][index],depth=[19,19,27][index],height=13,mid=Math.floor(width/2);
  const c=canvas(id,variant,width,depth,height,{floors:1,basementFloors:0,terrainMode:"flat"}),{p,box,set}=c;
  p.entry={x:mid,y:1,z:0};box(0,0,0,width-1,0,depth-1,"cobblestone");c.yard(0,0,0,width-1,2,"stable_yard");
  box(1,0,3,width-2,0,depth-2,"oak_planks");
  for(const x of [1,width-2])box(x,1,3,x,3,depth-2,"oak_planks");
  for(const z of [3,depth-2])box(1,1,z,width-2,3,z,"oak_planks");
  const bays=index===2 ? 4 : 2;
  for(let i=0;i<bays;i++)for(const side of [0,1]) {
    const z0=4+i*5,x0=side ? mid+2 : 1,x1=side ? width-2 : mid-2;
    const name=i===bays-1 && side===1 ? "feed_room" : "stable",r=c.room(name,x0,0,z0,x1,z0+5,"oak_planks",false),gate=side ? x0 : x1;
    box(gate,1,z0+2,gate,3,z0+3,"air");
    for(const z of [z0+2,z0+3])set(gate,1,z,"fence_gate",{direction:1,open_bit:false,in_wall_bit:false});
    set(x0+1,1,z0+1,"hay_block");set(x1-1,1,z0+1,"cauldron");r.point={x:x0+2,y:1,z:z0+3};
  }
  c.roof(0,4,2,width-1,depth-1,index===1 ? "hip" : index===2 ? "flat" : "gable");
  box(mid-1,1,3,mid+1,3,3,"air");for(let x=mid-1;x<=mid+1;x++)set(x,1,3,"fence_gate",{direction:0,open_bit:false,in_wall_bit:false});
  for(const x of [2,width-3])set(x,3,3,"lantern",{hanging:true});
  p.passages.push({x:mid,fromZ:0,toZ:depth-3,y:1});return p;
}

export function architectureBlueprint(id,variant,seed=0) {
  if(DEFENSIVE_VARIANTS[id])return defensiveBlueprint(id,variant,canvas);
  if(COMMUNITY_VARIANTS[id])return community(id,variant,COMMUNITY_VARIANTS[id].indexOf(variant));
  if(id==="lookout" && variant==="spiral_watch" || id==="spire" && variant==="sky_spiral")return spiralTower(id,variant);
  if(id==="castle")return castle(id,variant,seed,(SPIRAL_CASTLES.includes(variant) ? SPIRAL_CASTLES : RETIRED_CASTLES).indexOf(variant),SPIRAL_CASTLES.includes(variant));
  if(id==="mansion" || id==="mini_mansion") {
    const big=id==="mansion",index=(big ? ["grand_estate","courtyard_palace","sky_estate"] : ["garden_villa","courtyard_manor","roof_garden_manor"]).indexOf(variant);
    return residence(id,variant,{columns:(big ? [7,4,3] : [2,3,3])[index],floors:(big ? [4,7,10] : [3,5,7])[index],basement:index===2 ? 1 : 0,yard:7,kind:id,roof:["gable","hip","flat"][index],material:big ? "stone_bricks" : "oak_planks",style:index,features:courtyardFeatures});
  }
  if(HOUSE_STYLES[id] || id==="cottage" || id==="hut") {
    const styles=Object.keys(HOUSE_STYLES),style=styles.indexOf(id),index=id==="cottage" ? ["parlor","gable","terrace"].indexOf(variant) : id==="hut" ? ["round_hut","long_hut","raised_hut"].indexOf(variant) : ["low","tall","cellar"].indexOf(variant);
    const columns=id==="hut" ? (index===1 ? 2 : 1) : ["house_farmhouse"].includes(id) ? 3 : ["house_stone","house_courtyard","house_chalet","house_hillside","house_modern"].includes(id) ? 2 : 1;
    const floors=id==="cottage" ? [1,2,2][index] : id==="hut" ? [1,1,2][index] : id==="house_tower" ? [3,6,5][index] : id==="house_townhouse" ? [2,5,4][index] : id==="house_modern" ? [2,4,6][index] : [1,3,3][index];
    const basement=index===2 && id!=="hut" ? 1 : 0,yard=["house_courtyard","house_garden"].includes(id) ? 8 : id==="house_townhouse" ? 1 : id==="house_hillside" ? 1 : 3;
    const p=residence(id,variant,{columns,floors,basement,yard,kind:"home",material:id==="house_stone" ? "stone_bricks" : "oak_planks",roof:id==="house_modern" || id==="house_hillside" ? "flat" : id==="hut" || style%3===1 ? "hip" : "gable",style:Math.max(0,style)%3,
      features(c,context){
        if(id==="house_courtyard" || id==="house_garden")courtyardFeatures(c,context);
        if(id==="house_timber")for(const x of [7,c.p.width-2])for(let floor=0;floor<floors;floor++)c.box(x,floor*4+1,context.z0,x,floor*4+3,context.z0,"oak_log");
        if(id==="house_chalet" && floors>1) {
          c.box(1,4,0,c.p.width-2,4,context.z0-1,"oak_planks");c.box(1,5,0,c.p.width-2,5,0,"oak_fence");c.door(c.p.entry.x,5,context.z0);
        }
        if(id==="house_modern" || id==="house_garden")for(let f=0;f<floors;f++)for(let x=8;x<c.p.width-3;x+=5)c.box(x,f*4+2,context.z0,x+1,f*4+3,context.z0,"glass");
        if(id==="house_farmhouse")for(let x=1;x<6;x+=2)c.set(x,context.entryGround+1,1,"hay_block");
        if(id==="house_hillside") {c.box(0,floors*4,context.z0-1,c.p.width-1,floors*4,context.rearEnd+1,"grass_block");c.p.terrainMode="hillside";}
      }
    });
    return p;
  }
  if(id==="church" || id==="cathedral")return temple(id,variant,(id==="church" ? ["chapel","bell_church","cloister"] : ["basilica","cruciform","twin_spires"]).indexOf(variant));
  if(id==="spire")return tower(id,variant,[4,5,6][["wizard","astronomer","stepped"].indexOf(variant)],variant==="wizard" ? "oak_planks" : "stone_bricks",variant==="astronomer" ? "flat" : "hip");
  if(id==="apartment")return residence(id,variant,{columns:[2,3,2][["walkup","gallery","courtyard_block"].indexOf(variant)],floors:[3,4,5][["walkup","gallery","courtyard_block"].indexOf(variant)],yard:variant==="courtyard_block" ? 8 : 2,roof:variant==="walkup" ? "gable" : "flat",kind:"apartment",features:courtyardFeatures});
  const institutionVariants={school:["schoolhouse","academy","garden_school"],tavern:["taproom","beer_garden","roadside"],restaurant:["bistro","dining_hall","roof_terrace"],library:["reading_hall","stacked_archive","cloister_library"],pet_store:["pet_gallery","pet_courtyard","boarding_shop"],kennel:["kennel_row","exercise_yard","boarding_house"],doctor:["clinic","infirmary","herb_clinic"],shed:["tool_shed","work_shed","garden_shed"]};
  if(institutionVariants[id])return institution(id,variant,institutionVariants[id].indexOf(variant));
  return civicExpansion(id,variant);
}
