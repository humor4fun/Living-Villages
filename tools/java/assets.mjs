import {ELBOWS,DIRECTIONS} from '../../packs/living_villages_bp/scripts/machinery.js';
import {tailorCarrierAssets} from './tailor-carrier-assets.mjs';
import {writeGenerated,finishGenerated} from './generated-output.mjs';
import {PUMP_IDS,PUMP_MATERIALS,PUMP_SPEEDS} from "../../packs/living_villages_bp/scripts/pump-tiers.js";
import {PAVER_ROTATIONS} from '../../packs/living_villages_bp/scripts/light-paver.js';
import {MASONRY} from '../../packs/living_villages_bp/scripts/economy.js';
import fs from 'node:fs';
import path from 'node:path';
const write=(p,o)=>writeGenerated(p,JSON.stringify(o));
const lang={'block.living_villages.light_paver':'Village Light Paver','block.living_villages.pillager_standard':'Pillager Standard'};
function block(id,model,loot){write(`assets/living_villages/models/block/${id}.json`,model);write(`assets/living_villages/models/item/${id}.json`,{parent:'living_villages:block/'+id});write(`assets/living_villages/blockstates/${id}.json`,{variants:{'':{model:'living_villages:block/'+id}}});write(`data/living_villages/loot_table/blocks/${id}.json`,{type:'minecraft:block',pools:loot?[{rolls:1,entries:[{type:'minecraft:item',name:loot.id,functions:loot.count?[{function:'minecraft:set_count',count:loot.count}]:[]}],conditions:[{condition:'minecraft:survives_explosion'}]}]:[]});}
const faces=t=>Object.fromEntries(['up','down','north','south','east','west'].map(f=>[f,{texture:t}]));
const cube=(from,to,t)=>({from,to,faces:faces(t)});
block('light_paver',{textures:{stone:'minecraft:block/stone_bricks',light:'minecraft:block/glowstone',particle:'minecraft:block/stone_bricks'},elements:[cube([0,0,0],[16,15,16],'#stone'),cube([0,15,0],[16,16,2],'#stone'),cube([0,15,14],[16,16,16],'#stone'),cube([0,15,2],[2,16,14],'#stone'),cube([14,15,2],[16,16,14],'#stone'),cube([2,15,2],[14,16,14],'#light')]},{id:'living_villages:light_paver'});
write('assets/living_villages/blockstates/light_paver.json',{variants:Object.fromEntries(Object.entries(PAVER_ROTATIONS).map(([face,[x,y]])=>['facing='+face,{model:'living_villages:block/light_paver',x,y}]))});
for(const w of ['oak','spruce','birch','jungle','acacia','dark_oak','mangrove','cherry']){lang[`block.living_villages.${w}_stump`]=w.replaceAll('_',' ').replace(/\b\w/g,x=>x.toUpperCase())+' Stump';const model={textures:{side:`minecraft:block/${w}_log`,top:`minecraft:block/${w}_log_top`,particle:`minecraft:block/${w}_log`},elements:[cube([0,0,0],[16,3,16],'#side'),cube([1,3,1],[15,12,15],'#side')]};for(const c of model.elements){c.faces.up.texture='#top';c.faces.down.texture='#top';}block(w+'_stump',model,{id:`minecraft:${w}_planks`,count:2});}
for(const [id,texture,label] of [['hostile_spawn_site','crying_obsidian','Hostile Spawn Site'],['victory_monument','gold_block','Permanent Victory Monument']]){
 block(id,id==='victory_monument'?{textures:{gold:'minecraft:block/gold_block',particle:'minecraft:block/gold_block'},elements:[cube([1,0,1],[15,3,15],'#gold'),cube([5,3,5],[11,12,11],'#gold'),cube([3,12,3],[13,16,13],'#gold')]}:{parent:'minecraft:block/cube_all',textures:{all:'minecraft:block/'+texture}});
 lang['block.living_villages.'+id]=label;
}
block('pillager_standard',{textures:{wood:'minecraft:block/dark_oak_planks',cloth:'minecraft:block/gray_wool',dark:'minecraft:block/black_wool',particle:'minecraft:block/gray_wool'},elements:[cube([7,0,7],[9,16,9],'#wood'),cube([3,13,7],[13,15,9],'#wood'),cube([4,3,6],[12,13,7],'#cloth'),cube([5,9,5.9],[7,10,6],'#dark'),cube([9,9,5.9],[11,10,6],'#dark'),cube([7,5,5.9],[9,8,6],'#dark')]},{id:'living_villages:pillager_standard'});
lang['block.living_villages.gravestone']='Gravestone';
block('gravestone',{textures:{stone:'minecraft:block/stone_bricks',particle:'minecraft:block/stone_bricks'},elements:[cube([2,0,2],[14,3,14],'#stone'),cube([4,3,6],[12,15,10],'#stone')]},null);

for(const [id,label] of [['quarry','Framed Quarry'],['quarry_frame','Quarry Frame'],['item_pipe','Item Pipe'],['item_pump','Directional Item Pump']])lang['block.living_villages.'+id]=label;
block('quarry_frame',{textures:{metal:'minecraft:block/iron_block',particle:'minecraft:block/iron_block'},elements:[cube([0,0,0],[3,16,3],'#metal'),cube([13,0,0],[16,16,3],'#metal'),cube([0,0,13],[3,16,16],'#metal'),cube([13,0,13],[16,16,16],'#metal'),cube([0,13,0],[16,16,16],'#metal')]},{id:'living_villages:quarry_frame'});
const pipeElement=cube([5,0,5],[11,16,11],'#metal');pipeElement.faces.up.texture='#port';pipeElement.faces.down.texture='#port';
block('item_pipe',{textures:{metal:'minecraft:block/iron_block',port:'minecraft:block/gold_block',particle:'minecraft:block/iron_block'},elements:[pipeElement]},{id:'living_villages:item_pipe'});
const straightVariants={'axis=y':{model:'living_villages:block/item_pipe'},'axis=x':{model:'living_villages:block/item_pipe',x:90,y:90},'axis=z':{model:'living_villages:block/item_pipe',x:90}};
const pipeVariants={};
for(const [key,variant] of Object.entries(straightVariants))pipeVariants[key+',bend=0']=variant;
for(const [index,ports] of ELBOWS.entries()){
  const name='item_pipe_bend_'+(index+1);
  const elements=[cube([5,5,5],[11,11,11],'#metal')];
  for(const face of ports){
    const v=Object.values(DIRECTIONS[face]),axis=v.findIndex(n=>n!==0);
    const from=[5,5,5],to=[11,11,11];
    [from[axis],to[axis]]=v[axis]<0?[0,5]:[11,16];
    const arm=cube(from,to,'#metal');
    arm.faces[face].texture='#port';
    elements.push(arm);
  }
  write('assets/living_villages/models/block/'+name+'.json',{textures:{
    metal:'minecraft:block/iron_block',port:'minecraft:block/gold_block',particle:'minecraft:block/iron_block'
  },elements});
  pipeVariants['bend='+(index+1)]={model:'living_villages:block/'+name};
}
write('assets/living_villages/blockstates/item_pipe.json',{variants:pipeVariants});
for(const [tier,id] of PUMP_IDS.map((id,i)=>[i,id.split(':')[1]])) {
lang['block.living_villages.'+id]=`Directional Item Pump · Tier ${tier+1} · ${PUMP_SPEEDS[tier]} blocks/s`;
const pumpTextures={metal:'minecraft:block/'+PUMP_MATERIALS[tier],arrow:'minecraft:block/gold_block',shaft:'minecraft:block/stone',particle:'minecraft:block/iron_block'};
const pumpElements=[cube([3,3,3],[13,13,13],'#metal'),cube([5,5,0],[11,11,16],'#shaft'),cube([7,13,1],[9,14,15],'#arrow'),cube([5,13,3],[11,14,5],'#arrow')];
for(const [stroke,z] of [[0,7],[1,11],[2,3],[3,7]]) {
 const model={textures:pumpTextures,elements:[...pumpElements,cube([2,2,z],[14,14,z+2],'#arrow'),cube([14,stroke===3?11:6,7],[15,stroke===3?14:9,9],'#shaft')]};
 if(stroke===0)block(id,model,{id:'living_villages:'+id});
 else write(`assets/living_villages/models/block/${id}_${stroke}.json`,model);
}
write('assets/living_villages/blockstates/'+id+'.json',{variants:Object.fromEntries([['north',0,0],['east',90,0],['south',180,0],['west',270,0],['up',0,270],['down',0,90]].flatMap(([f,y,x])=>[0,1,2,3].map(stroke=>['facing='+f+',stroke='+stroke,{model:'living_villages:block/'+id+(stroke?'_'+stroke:''),x,y}])))});
}
block('quarry',{parent:'minecraft:block/cube',textures:{particle:'minecraft:block/iron_block',up:'minecraft:block/diamond_block',down:'minecraft:block/iron_block',north:'minecraft:block/furnace_front',south:'minecraft:block/furnace_side',east:'minecraft:block/furnace_side',west:'minecraft:block/furnace_side'}},{id:'living_villages:quarry'});
for(const [id,file] of [['quarry','quarry'],['quarry_frame','frame'],['item_pipe','pipe'],['item_pump','pump'],['upgrade_drill_bit','upgrade_drill_bit'],...PUMP_IDS.slice(1).map((id,i)=>[id.split(':')[1],'pump_tier'+(i+2)])]){const r=JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/'+file+'.json'))['minecraft:recipe_shaped'];write('data/living_villages/recipe/'+id+'.json',{type:'minecraft:crafting_shaped',category:'redstone',pattern:r.pattern,key:r.key,result:{id:r.result.item,count:r.result.count??1}});write('data/living_villages/advancement/recipes/'+id+'.json',{parent:'minecraft:recipes/root',criteria:{has_iron:{trigger:'minecraft:inventory_changed',conditions:{items:[{items:['minecraft:iron_ingot']}]}}},requirements:[['has_iron']],rewards:{recipes:['living_villages:'+id]}});}
lang['item.living_villages.flour']='Flour';
for(const [p,data] of Object.entries(tailorCarrierAssets(JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/tailor_carrier.json','utf8')))))write(p,data);
lang['item.living_villages.tailor_carrier']='Tailor Carrier';
writeGenerated('assets/living_villages/textures/item/tailor_carrier.png',fs.readFileSync('packs/living_villages_rp/textures/items/tailor_carrier.png'));
lang['item.living_villages.bandage']='Woven Bandage (material; no healing)';
write('assets/living_villages/models/item/bandage.json',{parent:'minecraft:item/generated',textures:{layer0:'minecraft:item/string'}});
lang['item.living_villages.upgrade_drill_bit']='Upgrade Drill Bit';
write('assets/living_villages/models/item/upgrade_drill_bit.json',{parent:'minecraft:item/generated',textures:{layer0:'minecraft:item/diamond'}});
write('assets/living_villages/lang/en_us.json',lang);
write('data/living_villages/recipe/light_paver.json',{type:'minecraft:crafting_shaped',category:'building',pattern:[' S ','SGS',' S '],key:{S:{item:'minecraft:stone_bricks'},G:{item:'minecraft:glowstone'}},result:{id:'living_villages:light_paver',count:16}});
write('data/living_villages/advancement/recipes/light_paver.json',{parent:'minecraft:recipes/root',criteria:{has_glowstone:{trigger:'minecraft:inventory_changed',conditions:{items:[{items:['minecraft:glowstone']}]}}},requirements:[['has_glowstone']],rewards:{recipes:['living_villages:light_paver']}});
write('data/minecraft/tags/block/mineable/pickaxe.json',{replace:false,values:['living_villages:light_paver','living_villages:quarry','living_villages:quarry_frame','living_villages:item_pipe',...PUMP_IDS]});
write('data/minecraft/tags/block/mineable/axe.json',{replace:false,values:['oak','spruce','birch','jungle','acacia','dark_oak','mangrove','cherry'].map(w=>'living_villages:'+w+'_stump')});
console.log('Generated native Java block models, loot, translations and 16-paver recipe.');

const workers='packs/living_villages_rp/textures/entity/workers';for(const file of fs.readdirSync(workers).filter(f=>f.endsWith('.png')))writeGenerated('assets/living_villages/textures/entity/workers/'+file,fs.readFileSync(path.join(workers,file)));

write('data/living_villages/tags/item/builder_masonry.json',{replace:false,values:MASONRY});

finishGenerated();
