import {postBlocks} from '../../packs/living_villages_bp/scripts/infrastructure.js';
import {pavingMaterials} from '../../packs/living_villages_bp/scripts/road-materials.js';
import {STREET_DESIGNS,streetDecoration} from '../../packs/living_villages_bp/scripts/streetscape.js';
import {blueprint} from '../../packs/living_villages_bp/scripts/blueprints.js';
import {paletteForFaction} from '../../packs/living_villages_bp/scripts/pillager-style.js';
import {RENDER_THEMES,themePalette} from './render-themes.mjs';
function scene(key,w,d,theme){const blocks=new Map(),entities=[],set=(x,y,z,type,states={})=>blocks.set(`${x},${y},${z}`,[x,y,z,type.includes(':')?type:'minecraft:'+type,states]);return {key,width:w,depth:d,height:18,theme:theme.id,entities,set,add(p,ox,oz){for(const b of p.blocks)if(b.type!=='minecraft:air')set(b.x+ox,b.y,b.z+oz,b.type,b.states??{});},finish(){return {key,width:w,depth:d,height:18,theme:theme.id,blocks:[...blocks.values()],entities};}};}
function lamp(id,palette,level=2){return {blocks:postBlocks({design:id,palette,origin:{x:0,y:0,z:0},rotation:0,level}).map(b=>({...b.at,type:b.type,states:b.states}))};}
export function* showcaseModels(){
 for(const t of RENDER_THEMES){const p=blueprint('cottage','parlor',themePalette(t),0,3);yield {key:'biome--'+t.id,width:p.width,depth:p.depth,height:p.height,theme:t.id,blocks:p.blocks.filter(b=>b.type!=='minecraft:air').map(b=>[b.x,b.y,b.z,b.type,b.states??{}])};}
 // Fit the complete furnishing, including its native footing, rather than a
 // surrounding presentation lawn. The rasterizer frames all emitted faces.
 for(const [i,d] of STREET_DESIGNS.entries()){const t=RENDER_THEMES[i%RENDER_THEMES.length],p=themePalette(t),s=scene('streetscape--'+d.id,7,7,t);s.add(d.group==='lamp'?lamp(d.id,p):streetDecoration(d.id,p),0,0);yield s.finish();}
 const hostileTheme=RENDER_THEMES[10],hostilePalette=paletteForFaction(themePalette(hostileTheme),'pillager'),hostile=scene('streetscape--pillager',24,10,hostileTheme);for(let x=0;x<24;x++)for(let z=0;z<10;z++)hostile.set(x,0,z,hostilePalette.local.ground);for(const [i,id] of ['pennant','beacon','noticeboard'].entries())hostile.add(id==='noticeboard'?streetDecoration(id,hostilePalette):lamp(id,hostilePalette),i*8,1);yield hostile.finish();
 const t=RENDER_THEMES[0],palette=themePalette(t),v=scene('scene--village',47,38,t);
 for(let x=0;x<47;x++)for(let z=0;z<38;z++)if(((x-23)/24)**2+((z-18)/20)**2<1.05){v.set(x,-1,z,'dirt');v.set(x,0,z,'grass_block');if(x>=19&&x<=24||z>=22&&z<=25)v.set(x,0,z,'cobblestone');}
 v.add(blueprint('cottage','parlor',palette,0,3),1,2);v.add(blueprint('market','row',palette,0,3),27,3);v.add(blueprint('well','legacy',palette,0,3),29,27);
 v.add(streetDecoration('crook',palette),25,16);v.add(streetDecoration('bench',palette),7,25);v.add(streetDecoration('garden',palette),35,27);
 for(const [role,x,z] of [['farmer',21,10],['mayor',22,17],['explorer',20,24],['road_builder',25,24],['lumberjack',21,30],['arborist',35,23]])v.entities.push({kind:'resident',role,position:[x,1,z]});v.entities.push({kind:'builder',position:[24,1,29]},{kind:'caravan_llama',position:[29,1,23],cargo:2});yield v.finish();
 const u=scene('scene--infrastructure',26,17,t),tiers=pavingMaterials(palette);
 for(let x=0;x<26;x++)for(let z=0;z<17;z++)u.set(x,0,z,palette.local.ground);
 for(let i=0;i<tiers.length;i++)for(let x=i*6+1;x<i*6+4;x++)for(let z=1;z<9;z++)u.set(x,0,z,tiers[i]);
 u.set(2,1,5,'torch',{torch_facing_direction:'top'});u.add(lamp('crook',palette,1),7,10);u.add(lamp('crook',palette,2),17,10);u.entities.push({kind:'resident',role:'road_builder',position:[13,1,8]});yield u.finish();
 const q=scene('scene--quarry',17,15,t);
 for(let x=0;x<17;x++)for(let z=0;z<15;z++)for(let y=-4;y<=0;y++){if(x>=6&&x<=8&&z<=6&&y>=-3)continue;q.set(x,y,z,y===0?'grass_block':y>=-2?'dirt':'stone');}
 q.set(7,-4,5,'diamond_ore');q.set(8,-3,6,'coal_ore');
 for(let x=5;x<=9;x++)for(let z=3;z<=7;z++)if(x===5||x===9||z===3||z===7)q.set(x,1,z,x===5&&z===3?'living_villages:quarry':'living_villages:quarry_frame');q.set(3,1,4,'chest',{'minecraft:cardinal_direction':'north'});q.set(3,1,6,'chest',{'minecraft:cardinal_direction':'north'});q.entities.push({kind:'resident',role:'quarry_operator',position:[12,1,5]});yield q.finish();
 for(const raider of [false,true]){const c=scene(raider?'scene--pillager-caravan':'scene--caravan',15,30,raider?RENDER_THEMES[9]:t);for(let x=0;x<15;x++)for(let z=0;z<30;z++){c.set(x,-1,z,'dirt');c.set(x,0,z,x>=5&&x<=9?'cobblestone':raider?'red_sand':'grass_block');}for(const [role,x,z] of [['worker',6,4],['worker',9,8],['trader',6,11],['trader',9,13],['guard',6,19],['guard',9,24],['farmer',6,26],['blacksmith',9,27]])c.entities.push({kind:'caravan_crew',role,position:[x,1,z],raider});c.entities.push({kind:'caravan_llama',position:[7.5,1,8],cargo:3,raider},{kind:'caravan_llama',position:[7.5,1,17],cargo:2,raider});yield c.finish();}
 const tree=scene('tree',12,9,t);for(let x=0;x<12;x++)for(let z=0;z<9;z++)if(((x-5)/6)**2+((z-4)/5)**2<1){tree.set(x,0,z,'grass_block');tree.set(x,-1,z,'dirt');}for(let y=1;y<=5;y++)tree.set(3,y,4,'oak_log');for(let y=4;y<=7;y++)for(let x=1;x<=5;x++)for(let z=2;z<=6;z++)if(Math.abs(x-3)+Math.abs(z-4)+(y===7?2:0)<5&&!(x===3&&z===4&&y<=5))tree.set(x,y,z,'oak_leaves');tree.set(8,1,4,'living_villages:oak_stump');yield tree.finish();
}
