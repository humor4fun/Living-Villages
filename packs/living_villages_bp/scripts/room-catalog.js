// Fifty additional room functions; each has eight authored spatial arrangements.
// Crafted fittings use vanilla blocks. Room function is separate from bed count.
const row=(id,name,profile,groups,fixtures,description,bed=false)=>({id,name,profile,groups:groups.split(" "),fixtures:fixtures.split(" "),description,bed});
export const ADDITIONAL_ROOMS=[
 row("pantry","Pantry","kitchen","home estate inn","barrel hay_block crafting_table","Dry food shelves and preparation supplies"),
 row("scullery","Scullery","bath","estate inn","cauldron barrel crafting_table","A separate washing and dish preparation room"),
 row("breakfast_room","Breakfast room","kitchen","home estate inn","oak_planks barrel bookshelf","Informal morning dining"),
 row("banquet_hall","Banquet hall","kitchen","estate castle civic","oak_planks barrel lectern","Formal feasts and receptions"),
 row("tea_room","Tea room","kitchen","home estate inn","oak_planks cauldron barrel","Small tables and refreshments"),
 row("sunroom","Sunroom","garden","home estate inn","oak_leaves oak_planks barrel","A light sitting area with indoor greenery"),
 row("conservatory","Conservatory","garden","home estate civic","cauldron oak_leaves barrel","Plant displays and gardening supplies"),
 row("reading_nook","Reading room","library","home estate inn civic","bookshelf lectern oak_planks","Quiet reading and book storage"),
 row("map_room","Map room","library","estate castle civic","cartography_table bookshelf barrel","Maps, charts and expedition planning"),
 row("cartography_studio","Cartography studio","library","trade civic","cartography_table barrel lectern","A mapmaker's work area"),
 row("writing_room","Writing room","library","home estate inn civic","lectern bookshelf barrel","Desks and writing supplies"),
 row("art_studio","Art studio","workshop","home estate civic","loom crafting_table barrel","Pigments, textiles and art worktables"),
 row("sculpture_gallery","Sculpture gallery","treasury","estate civic","stone_bricks oak_planks lectern","Pedestals and an exhibition corner"),
 row("music_room","Music room","library","home estate inn civic","noteblock bookshelf oak_planks","Playable note blocks and a music stand"),
 row("practice_room","Practice room","library","home estate civic","noteblock lectern barrel","A smaller instrument practice space"),
 row("game_room","Game room","bedroom","home estate inn","crafting_table oak_planks barrel","Game tables and recreation supplies"),
 row("trophy_room","Trophy room","treasury","estate castle civic","gold_block bookshelf lectern","Display plinths and collected keepsakes"),
 row("family_lounge","Family lounge","bedroom","home estate","oak_planks bookshelf barrel","Shared seating and family storage"),
 row("guest_lounge","Guest lounge","bedroom","estate inn civic","oak_planks lectern barrel","A reception area for visitors"),
 row("nursery","Nursery","bedroom","home estate","bed white_wool barrel","A sleeping room with soft furnishings",true),
 row("playroom","Playroom","bedroom","home estate","white_wool crafting_table barrel","A separate play and toy storage area"),
 row("dressing_room","Dressing room","bedroom","home estate inn","loom barrel white_wool","Clothing storage and a dressing area"),
 row("walk_in_wardrobe","Walk-in wardrobe","bedroom","home estate inn","barrel loom bookshelf","An enclosed wardrobe and accessory room"),
 row("bathroom","Bathroom","bath","home estate inn","cauldron barrel white_wool","A dry, contained bathing room"),
 row("washroom","Washroom","bath","home estate inn civic","cauldron white_wool barrel","Washing facilities and towel storage"),
 row("laundry","Laundry","bath","home estate inn","cauldron loom barrel","Washing tubs and fabric storage"),
 row("linen_closet","Linen closet","bath","home estate inn","white_wool barrel loom","Household sheets and towels"),
 row("boot_room","Boot room","bedroom","home estate inn","barrel oak_planks crafting_table","Boots, coats and outdoor equipment"),
 row("mudroom","Mudroom","bath","home estate inn","cauldron barrel oak_planks","A washing and equipment entry room"),
 row("cloakroom","Cloakroom","bedroom","estate inn civic","loom barrel oak_planks","Visitor coats and waiting storage"),
 row("servants_hall","Staff hall","kitchen","estate castle inn","oak_planks crafting_table barrel","Staff meals and rest between duties"),
 row("butlers_pantry","Butler's pantry","kitchen","estate inn","barrel crafting_table cauldron","Tableware and meal staging"),
 row("cold_store","Cold store","kitchen","estate inn trade","barrel cauldron hay_block","A dedicated food storage room"),
 row("root_cellar","Root cellar","grain","home estate inn","hay_block barrel crafting_table","Root vegetables and bulk harvests"),
 row("preserves_room","Preserves room","kitchen","home estate inn","barrel brewing_stand cauldron","Bottles, jars and preserved provisions"),
 row("cistern_room","Cistern room","bath","estate castle civic","cauldron stone_bricks barrel","Contained water storage; no flooding simulation"),
 row("furnace_room","Furnace room","workshop","home estate trade","smoker barrel crafting_table","A separate heat and fuel work area"),
 row("pump_room","Pump room","workshop","estate castle civic","cauldron iron_bars barrel","Water service fittings; no scripted fluid network"),
 row("carpentry_workshop","Carpentry workshop","workshop","home estate trade castle","crafting_table barrel oak_log","Joinery benches and timber supplies"),
 row("smithing_workshop","Smithing workshop","workshop","estate trade castle","smithing_table barrel anvil","Tool fitting and metal repair benches"),
 row("weaving_room","Weaving room","workshop","home estate trade","loom white_wool barrel","A textile workshop"),
 row("pottery_studio","Pottery studio","workshop","home estate trade","cauldron crafting_table barrel","Clay worktables and storage"),
 row("enchanting_study","Enchanting study","library","estate castle trade","enchanting_table bookshelf lectern","An enchanting station and reference books"),
 row("alchemy_lab","Alchemy laboratory","ward","estate castle trade","brewing_stand cauldron barrel","Brewing and ingredient preparation"),
 row("infirmary","Infirmary","ward","estate castle medical","bed brewing_stand barrel","A resting patient area with medical supplies",true),
 row("first_aid_room","First-aid room","ward","estate civic medical","bed cauldron barrel","A small treatment and recovery room",true),
 row("private_chapel","Private chapel","church","estate castle religious","lectern bookshelf oak_planks","A quiet household worship space"),
 row("meditation_room","Meditation room","church","home estate religious","oak_planks bookshelf lectern","A quiet reflective room"),
 row("guard_break_room","Guard break room","armory","castle civic","oak_planks barrel crafting_table","Off-duty guards' seating and equipment"),
 row("dispatch_room","Dispatch room","mail","castle civic trade","cartography_table lectern barrel","Messages, route plans and supply records")
];
const core=(id,profile,fixtures,bed=false)=>row(id,id==="wine_cellar"?"Juice cellar":id.replaceAll("_"," "),profile,"",fixtures,"Established room function",bed);
export const CORE_ROOMS=[core("bedroom","bedroom","bed barrel bookshelf",true),core("master_bedroom","bedroom","bed barrel loom",true),core("guest_bedroom","bedroom","bed barrel lectern",true),core("living_room","bedroom","oak_planks bookshelf barrel"),core("living_kitchen","kitchen","smoker oak_planks barrel"),core("kitchen","kitchen","smoker cauldron crafting_table"),core("sitting_room","bedroom","oak_planks bookshelf barrel"),core("dining_room","kitchen","oak_planks barrel crafting_table"),core("library","library","bookshelf lectern barrel"),core("study","library","lectern bookshelf barrel"),core("foyer","bedroom","oak_planks barrel bookshelf"),core("storage_room","storehouse","barrel crafting_table oak_planks"),core("wine_cellar","kitchen","barrel brewing_stand cauldron"),core("utility_closet","workshop","crafting_table barrel cauldron"),core("private_sitting_room","bedroom","oak_planks bookshelf barrel")];
export const ROOM_TYPES=Object.fromEntries([...CORE_ROOMS,...ADDITIONAL_ROOMS].map(r=>[r.id,r]));
// Different fixture relationships, not palette swaps or rotations of one plan.
export const ROOM_LAYOUTS=[
 {id:"paired_front",name:"Paired front stations",slots:[[1,1],[4,1],[4,2]]},
 {id:"west_workwall",name:"West work wall",slots:[[4,1],[1,1],[1,2]]},
 {id:"rear_retreat",name:"Rear retreat",slots:[[1,3],[4,1],[4,2]]},
 {id:"east_workwall",name:"East work wall",slots:[[4,3],[1,1],[1,2]]},
 {id:"diagonal_corners",name:"Diagonal corners",slots:[[1,1],[4,3],[4,2]]},
 {id:"opposed_corners",name:"Opposed corners",slots:[[4,1],[1,3],[1,2]]},
 {id:"west_alcove",name:"West alcove",slots:[[1,2],[4,2],[1,1]]},
 {id:"east_alcove",name:"East alcove",slots:[[4,2],[1,2],[4,1]]}
];
export function roomHash(text){let n=2166136261;for(const c of text)n=Math.imul(n^c.charCodeAt(0),16777619);return n>>>0;}
export function roomLayout(type,index,room,{bedCount=ROOM_TYPES[type]?.bed ? 1 : 0}={}){
 const definition=ROOM_TYPES[type];if(!definition || !Number.isInteger(index) || index<0 || index>=8)throw new Error("Invalid room design");
 const layout=ROOM_LAYOUTS[index],blocks=[],beds=[],occupied=new Set();
 const xAt=x=>room.x0+(x===4 ? room.x1-room.x0-1 : x),zAt=z=>room.z0+Math.min(z,room.z1-room.z0-1);
 const all=[...layout.slots,...ROOM_LAYOUTS.flatMap(l=>l.slots)],put=(x,z,block,states={})=>{occupied.add(`${x},${z}`);blocks.push({x,y:room.y,z,type:"minecraft:"+block,states});};
 if(bedCount)for(const [sx,sz] of all){const x=xAt(sx),z=Math.min(zAt(sz),room.z0+2,room.z1-2);if(beds.length>=bedCount)break;if(x===room.x0+2 || occupied.has(`${x},${z}`) || occupied.has(`${x},${z+1}`))continue;
  put(x,z,"bed",{direction:0,head_piece_bit:false,occupied_bit:false});put(x,z+1,"bed",{direction:0,head_piece_bit:true,occupied_bit:false});beds.push({x,y:room.y,z});
 }
 let cursor=0;for(const fixture of definition.fixtures.filter(f=>f!=="bed")){
  for(;cursor<all.length;cursor++){const [sx,sz]=all[cursor],x=xAt(sx),z=zAt(sz);if(x===room.x0+2 || occupied.has(`${x},${z}`))continue;put(x,z,fixture);cursor++;break;}
 }
 return {type,layout:layout.id,index,blocks,beds};
}
// Standalone samples use the same fitted layouts as full buildings. They are
// useful for previews and tests; structural room counts still come from walls.
export function roomBlueprint(type,index){
 const room={name:type,x0:0,x1:6,z0:0,z1:6,y:1,point:{x:2,y:1,z:2}},width=7,depth=7,height=5,blocks=[];
 for(let x=0;x<width;x++)for(let y=0;y<height;y++)for(let z=0;z<depth;z++)blocks.push({x,y,z,type:"minecraft:"+(y===0 ? "oak_planks" : y===4 ? "spruce_planks" : x===0 || x===6 || z===0 || z===6 ? "oak_planks" : "air"),states:{}});
 const set=b=>{blocks[(b.x*height+b.y)*depth+b.z]=b;};
 for(const z of [0,6])for(const upper of [false,true])set({x:2,y:upper ? 2 : 1,z,type:"minecraft:wooden_door",states:{"minecraft:cardinal_direction":"south",upper_block_bit:upper,open_bit:false,door_hinge_bit:false}});
 const layout=roomLayout(type,index,room);for(const b of layout.blocks)set(b);
 set({x:5,y:1,z:5,type:"minecraft:chest",states:{"minecraft:cardinal_direction":"north"}});
 return {id:type,variant:layout.layout,width,depth,height,entry:{x:2,y:1,z:0},rooms:[room],beds:layout.beds,workplaces:[],containers:[{x:5,y:1,z:5,room:type,key:"5_1_5"}],blocks};
}
