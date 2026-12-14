import {HOUSE_STYLES,MAX_PLAN_CELLS} from "./architecture-catalog.js";
const ID=type=>type.includes(":") ? type : "minecraft:"+type;
// Dense cells use one predictable ordering for placement and terrain journals.
function canvas(id,variant,width,depth,height,extra={}) {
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
function tower(id,variant,floors,material,roofStyle) {
  const size=variant==="stepped" ? 13 : 11,height=floors*4+8,c=canvas(id,variant,size,size,height,{floors,basementFloors:0,terrainMode:"flat"}),{p,box,set}=c;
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
function castle(id,variant,seed,index) {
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
    for(let floor=0;floor<levels;floor++) {
      const r=c.room(floor ? "bedroom" : "guard_room",x,ground+floor*4,z,x+6,z+6,material);
      if(floor)c.bed(x+1,r.y,z+1);
      r.point={x:x+2,y:r.y,z:z+3};
    }
    c.door(x===0 ? x+4 : x+2,ground+1,z===0 ? z+6 : z);
    c.ladder(x+3,z+3,ground+1,ground+levels*4,1);
    c.roof(x,ground+levels*4+4,z,x+6,z+6,spire ? "hip" : "flat");
    for(const px of [x,x+6])for(const pz of [z,z+6])box(px,ground+levels*4+1,pz,px,ground+levels*4+3,pz,material);
    p.modules.push({kind:spire ? "spire" : "tower",x,z,levels});
    p.viewpoints.push({x:x+2,y:ground+levels*4+1,z:z+3});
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

export function architectureBlueprint(id,variant,seed=0) {
  if(id==="castle")return castle(id,variant,seed,["courtyard_keep","citadel","viking_hold","border_castle","palace_fort"].indexOf(variant));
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
