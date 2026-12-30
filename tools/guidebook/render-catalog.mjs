// Lightweight source recipes shared by model export and guide badges. No rendering.
import {RENDER_THEMES,themeFor} from './render-themes.mjs';
export function sourceTheme(id){const t=RENDER_THEMES.find(t=>t.id===id);if(!t)throw Error('Unknown illustration source theme '+id);return t;}
const source=(key,theme,extra={})=>({key,theme,biome:'minecraft:'+sourceTheme(theme).biome,...extra});
export function buildingIllustrations(data){
 const out=[];
 for(const b of data.buildings){
  // The public-works appendix uses the actual reinforced armory, alongside its atlas view.
  const variants=b.id==='moated_fortress'?b.variants:b.id==='armory'?b.variants.filter(v=>v.id===b.variants[0].id||v.id==='reinforced'):[b.variants[0]];
  for(const v of variants)out.push(source(`${b.id}--${v.id}`,b.exampleTheme.id,{kind:'building',family:b.id,variant:v.id,faction:'friendly'}));
  if(['cottage','market','castle'].includes(b.id))out.push(source(`${b.id}--pillager`,b.exampleTheme.id,{kind:'building',family:b.id,variant:b.variants[0].id,faction:'pillager'}));
 }
 // Dedicated views of one current saved-layout recipe; never a synthetic retrofit.
 const fortress=data.buildings.find(b=>b.id==='moated_fortress');
 const site={kind:'building',family:'moated_fortress',variant:'garden_citadel',faction:'friendly',layoutSeed:0,decorVersion:3};
 out.push(source('fortress--whole-site',fortress.exampleTheme.id,{...site,camera:[1,4,-1.8],render:{size:[1800,1200],padding:0.08,crop:false}}));
 out.push(source('fortress--front-entrance',fortress.exampleTheme.id,{...site,camera:[1,1.25,-2],cellCrop:{min:[15,0,0],max:[25,16,12]},render:{size:[1400,900],padding:0.08,crop:false}}));
 for(const id of ['bunker','survival_vault']){const b=data.buildings.find(b=>b.id===id);out.push(source('buried--'+id,b.exampleTheme.id,{kind:'building',family:id,variant:b.variants[0].id,faction:'friendly',cutaway:'buried'}));}
 out.push(source('estate--cutaway',themeFor('mansion',3).id,{kind:'building',family:'mansion',variant:'grand_estate',faction:'friendly',cutaway:'estate'}));
 // Dedicated views keep the atlas and every existing illustration camera intact.
 for(const [family,camera] of [['house_timber',[0,0,-1]],['house_modern',[1,.85,-1.35]]]){
  const b=data.buildings.find(b=>b.id===family);
  out.push(source('character--'+family,b.exampleTheme.id,{kind:'building',family,variant:'low',faction:'friendly',camera}));
 }
 return out;
}
export function sceneIllustrations(streetDesigns){
 return [
  ...RENDER_THEMES.map(t=>source('biome--'+t.id,t.id,{kind:'palette',family:'cottage',variant:'parlor',faction:'friendly'})),
  ...streetDesigns.map((d,i)=>source('streetscape--'+d.id,RENDER_THEMES[i%RENDER_THEMES.length].id,{kind:'furnishing'})),
  ...['scene--explorer-trail','scene--builder-road'].map(key=>source(key,'plains',{kind:'scene',camera:[.55,1.3,-1.8],render:{size:[1400,1000],padding:.05,crop:false}})),
  ...Object.entries({'streetscape--pillager':'dark_forest','scene--supply-flow':'plains','scene--village':'plains','scene--infrastructure':'plains','scene--quarry':'plains','scene--caravan':'plains','scene--pillager-caravan':'badlands',tree:'plains','bridge--ocean':'plains','bridge--ravine':'plains','bridge--pillager':'desert'}).map(([key,theme])=>source(key,theme,{kind:'scene'}))
 ];
}
export function illustrationSources(data){return [...buildingIllustrations(data),...sceneIllustrations(data.streetDesigns)];}
