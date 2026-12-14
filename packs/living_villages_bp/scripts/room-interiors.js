import {ROOM_TYPES,ADDITIONAL_ROOMS,roomHash,roomLayout} from "./room-catalog.js";
const key=(x,y,z)=>`${x},${y},${z}`;
const residential=id=>id.startsWith("house_") || ["cottage","hut","mansion","mini_mansion","apartment"].includes(id);
const clearable=new Set(["oak_planks","barrel","crafting_table","smoker","bookshelf","lectern","brewing_stand","hay_block","green_carpet","red_carpet","white_carpet"].map(t=>"minecraft:"+t));
export function furnishRooms(plan,seed=0){
 if(!plan.rooms?.length)return {...plan,layoutSeed:seed,roomDesigns:[],suites:[]};
 const blocks=plan.blocks.map(b=>({...b})),indices=new Map(blocks.map((b,i)=>[key(b.x,b.y,b.z),i])),rooms=plan.rooms.map(r=>({...r,point:{...r.point}})),containers=(plan.containers ?? []).map(c=>({...c})),beds=plan.beds.map(b=>({...b})),roomDesigns=[],suites=[];
 const get=(x,y,z)=>blocks[indices.get(key(x,y,z))],set=b=>{const i=indices.get(key(b.x,b.y,b.z));if(i!==undefined)blocks[i]=b;};
 const circulation=new Set();const protect=p=>{for(let y=p.y-1;y<=p.y+2;y++)circulation.add(key(p.x,y,p.z));};
 for(const p of [...(plan.viewpoints ?? []),...(plan.rooms ?? []).map(r=>r.point)])protect(p);
 for(const stair of plan.stairs ?? [])for(const p of stair.steps)protect(p);
 for(const door of plan.doorControls ?? [])for(const control of door.controls)protect(control);
 for(const l of plan.ladders ?? [])for(let y=l.fromY;y<=l.toY;y++){protect({x:l.x,y,z:l.z});protect({x:l.x+l.support.dx,y,z:l.z+l.support.dz});}
 const main=plan.basementFloors ?? 0,home=residential(plan.id),estate=["mansion","mini_mansion"].includes(plan.id),bedRooms=rooms.filter(r=>beds.some(b=>b.y===r.y && b.x>r.x0 && b.x<r.x1 && b.z>r.z0 && b.z<r.z1));
 const master=home ? bedRooms.find(r=>(r.floor ?? 0)>main) ?? bedRooms[0] : undefined;
 const suiteRooms=new Map();if(master && estate){const adjacent=rooms.filter(r=>r!==master && r.y===master.y && r.z0===master.z0 && (r.x0===master.x1 || r.x1===master.x0) && !bedRooms.includes(r) && r.name!=="foyer");for(const [i,r] of adjacent.slice(0,2).entries())suiteRooms.set(r,i ? "private_sitting_room" : "dressing_room");if(adjacent.length)suites.push({kind:"master_suite",rooms:[rooms.indexOf(master),...adjacent.slice(0,2).map(r=>rooms.indexOf(r))]});}
 for(const suite of suites){const primary=rooms[suite.rooms[0]];for(const index of suite.rooms.slice(1)){const r=rooms[index],x=r.x0===primary.x1 ? r.x0 : primary.x0,z=r.z0+3;for(const dx of [-1,0,1])protect({x:x+dx,y:r.y,z});}}
 const mainUsable=rooms.filter(r=>(r.floor ?? 0)===main && !bedRooms.includes(r) && r.name!=="foyer" && !suiteRooms.has(r));let mainIndex=0,cellarIndex=0;
 function pick(group,n){const pool=ADDITIONAL_ROOMS.filter(r=>!r.bed && r.id!=="root_cellar" && r.groups.includes(group));return pool[n%pool.length].id;}
 for(const [i,r] of rooms.entries()){
  const n=roomHash(`${seed}:${plan.id}:${plan.variant}:${i}`),original=r.name,oldBeds=beds.filter(b=>b.y===r.y && b.x>r.x0 && b.x<r.x1 && b.z>r.z0 && b.z<r.z1);let type;
  if(original==="jail_cell")continue;
  if(suiteRooms.has(r))type=suiteRooms.get(r);
  else if(oldBeds.length)type=r===master ? "master_bedroom" : ["ward","consulting_room"].includes(original) ? (n%2 ? "infirmary" : "first_aid_room") : home && (r.floor ?? 0)>=main && n%4===0 ? "nursery" : home ? "guest_bedroom" : "bedroom";
  else if(home){
   if(original==="foyer")type="foyer";
   else if((r.floor ?? 0)<main)type=["wine_cellar","storage_room","utility_closet","root_cellar","preserves_room","laundry"][cellarIndex++%6];
   else if((r.floor ?? 0)===main && mainIndex<2){type=mainUsable.length===1 ? "living_kitchen" : mainIndex===0 ? "living_room" : "kitchen";mainIndex++;}
   else type=pick(estate ? "estate" : "home",n);
  }else if(original==="exhibition_hall")type=["map_room","sculpture_gallery","trophy_room","guest_lounge"][n%4];
  else if(["library","study","reading_room"].includes(original) && ["library","school","enchanter"].includes(plan.id))type=["reading_nook","writing_room","cartography_studio","map_room"][n%4];
  else if(original==="guard_room")type="guard_break_room";
  else if(original==="workshop")type=plan.id==="tailor" ? "weaving_room" : ["blacksmith","repair","armory"].includes(plan.id) ? "smithing_workshop" : ["carpentry_workshop","pottery_studio","weaving_room"][n%3];
  else if(["mail_room","sorting_room","records_room"].includes(original))type="dispatch_room";
  else if(["storehouse","cellar"].includes(original))type=["storage_room","cold_store",r.y<(plan.entry?.y ?? 1) ? "root_cellar" : "pantry","utility_closet"][n%4];
  else if(ROOM_TYPES[original])type=original;
  // Other established special-purpose rooms retain their purpose and fittings.
  if(!type)continue;
  const relocateBeds=home,protectedAt=(x,y,z)=>circulation.has(key(x,y,z)) || containers.some(c=>c.x===x && c.z===z && y>=c.y && y<=c.y+1) || plan.workplaces.some(p=>p.station?.x===x && p.station?.z===z && p.station?.y===y || p.x===x && p.z===z && y>=p.y && y<=p.y+2);
  let layout=roomLayout(type,n%8,r,{bedCount:relocateBeds ? oldBeds.length : 0});
  if(relocateBeds && oldBeds.length)for(let offset=0;offset<8;offset++){const candidate=roomLayout(type,(n+offset)%8,r,{bedCount:oldBeds.length});if(candidate.blocks.filter(b=>b.type==="minecraft:bed").every(b=>!protectedAt(b.x,b.y,b.z))){layout=candidate;break;}}
  const interior=(b)=>b.x>r.x0 && b.x<r.x1 && b.z>r.z0 && b.z<r.z1 && b.y>=r.y && b.y<=r.y+1;
  // Preserve large ceremonial fittings and all workstations, chest lids,
  // entrances and circulation. Compact rooms get a complete new furniture set.
  const compact=r.x1-r.x0<=10 && r.z1-r.z0<=10;
  for(const b of blocks)if(interior(b) && !protectedAt(b.x,b.y,b.z) && (compact && clearable.has(b.type) || relocateBeds && oldBeds.length && b.type==="minecraft:bed"))set({...b,type:"minecraft:air",states:{}});
  const placed=[];for(const b of layout.blocks){if(protectedAt(b.x,b.y,b.z) || b.x===r.point.x && b.z===r.point.z || get(b.x,b.y,b.z)?.type!=="minecraft:air")continue;set(b);placed.push(b);}
  if(relocateBeds)for(const old of oldBeds){const index=beds.indexOf(old);if(index>=0)beds.splice(index,1);}
  for(const bed of layout.beds)if(placed.some(b=>b.type==="minecraft:bed" && b.x===bed.x && b.y===bed.y && b.z===bed.z) && placed.some(b=>b.type==="minecraft:bed" && b.x===bed.x && b.y===bed.y && b.z===bed.z+1))beds.push(bed);
  if(relocateBeds && (layout.beds.length!==oldBeds.length || beds.filter(b=>b.y===r.y && b.x>r.x0 && b.x<r.x1 && b.z>r.z0 && b.z<r.z1).length!==oldBeds.length))throw new Error("Room layout cannot preserve beds: "+plan.id+":"+plan.variant+":"+i);
  r.name=type;r.design=layout.layout;r.originalFunction=original;
  for(const c of containers)if(c.y===r.y && c.x>r.x0 && c.x<r.x1 && c.z>r.z0 && c.z<r.z1)c.room=type;
  roomDesigns.push({room:i,type,layout:layout.layout});
 }
 // A suite is a group of actual enclosed rooms with private connecting doors;
 // its label never adds an extra room to the physical room count.
 for(const suite of suites){const primary=rooms[suite.rooms[0]];for(const index of suite.rooms.slice(1)){const r=rooms[index],x=r.x0===primary.x1 ? r.x0 : primary.x0,z=r.z0+3;for(const upper of [false,true])set({x,y:r.y+(upper ? 1 : 0),z,type:"minecraft:wooden_door",states:{"minecraft:cardinal_direction":"east",upper_block_bit:upper,door_hinge_bit:false,open_bit:false}});}}
 return {...plan,layoutSeed:seed,blocks,rooms,beds,containers,roomDesigns,suites};
}
