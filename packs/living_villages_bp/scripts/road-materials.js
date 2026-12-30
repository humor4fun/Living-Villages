// Version-1 surface families are a save contract. Unknown source materials
// retain their declared full blocks; never invent another add-on's bricks.
const N='minecraft:';
const families=[
 ['stone cobblestone stone_bricks mossy_cobblestone mossy_stone_bricks smooth_stone',['cobblestone','smooth_stone','stone_bricks']],
 ['sandstone smooth_sandstone cut_sandstone',['sandstone','smooth_sandstone','cut_sandstone']],
 ['red_sandstone smooth_red_sandstone cut_red_sandstone',['red_sandstone','smooth_red_sandstone','cut_red_sandstone']],
 ['deepslate cobbled_deepslate polished_deepslate deepslate_bricks deepslate_tiles',['cobbled_deepslate','polished_deepslate','deepslate_bricks']],
 ['blackstone polished_blackstone polished_blackstone_bricks',['blackstone','polished_blackstone','polished_blackstone_bricks']],
 ['tuff polished_tuff tuff_bricks',['tuff','polished_tuff','tuff_bricks']],
 ['granite polished_granite',['granite','polished_granite']],['diorite polished_diorite',['diorite','polished_diorite']],['andesite polished_andesite',['andesite','polished_andesite']],['mud_bricks',['mud_bricks']]
];
export const LIGHT_PAVING='living_villages:light_paver';
export function pavingMaterials(p){
 const ground=p.local?.ground??(['desert','badlands'].includes(p.id)?p.base:N+'grass_block');
 const basic=['grass_block','dirt','coarse_dirt','podzol','rooted_dirt'].some(t=>ground===N+t)?N+'grass_path':ground;
 const family=families.find(([types])=>types.split(' ').some(t=>N+t===p.base));
 const finishes=family?family[1].map(t=>N+t):[p.base];if(!finishes.includes(p.base))finishes[0]=p.base;
 return [...new Set([basic,...finishes])];
}
export const pavingLevel=(r,index)=>r.paving?Number(r.paving.levels[index]??0):0;
export const pavingMaterial=(r,index)=>r.paving?r.paving.materials[pavingLevel(r,index)]:r.material;
export const acceptsPaving=(r,type)=>type===LIGHT_PAVING||type==='minecraft:grass_path'||type===r.material||!!r.palette&&pavingMaterials(r.palette).includes(type)||r.paving?.materials.includes(type);
export function initialPaving(r){
 const materials=pavingMaterials(r.palette),level=Math.max(0,materials.indexOf(r.material));
 return {version:1,materials,levels:String(level).repeat(r.started?r.path.length+1:0)};
}
export const appendPaving=(r,code,count=1)=>r.paving?{paving:{...r.paving,levels:r.paving.levels+String(code).repeat(count)}}:{};
export function stripPoints(points,index,r){
 // The first strip used east/west shoulders before the direction was known.
 const p=points[index],before=points[index-1],after=points[index+1];
 const dx=before?p.x-before.x:r?.lanes?0:after?after.x-p.x:0;
 return [{...p},... (dx?[{...p,z:p.z+1},{...p,z:p.z-1}]:[{...p,x:p.x+1},{...p,x:p.x-1}])];
}
export function repairLevel(r,points,index){
 if(!r.paving)return 0;const target=points[index];let level=pavingLevel(r,index);
 for(let i=0;i<points.length;i++)if(Math.abs(points[i].x-target.x)+Math.abs(points[i].z-target.z)<=1&&Math.abs(points[i].y-target.y)===0&&stripPoints(points,i,r).some(p=>p.x===target.x&&p.z===target.z))level=Math.max(level,pavingLevel(r,i));
 return level;
}
// One bit per strip cell. A skipped shoulder (cliff, inventory, existing path)
// never becomes a repair site just because a nearby player broke a block.
export function ownedLanes(r,index){
 return Number(r.lanes?.[index]??1);
}
export function appendLanes(r,point,writes){
 const lanes=r.lanes??'1'.repeat(r.started?r.path.length+1:0);
 let mask=0;
 for(const {at} of writes)mask|=at.x===point.x&&at.z===point.z?1:at.x>point.x||at.z>point.z?2:4;
 return lanes+mask;
}
export function validatePaving(r){
 if(r.lanes!==undefined&&(typeof r.lanes!=='string'||r.lanes.length!==(r.started?r.path.length+1:0)||/[^0-7]/.test(r.lanes)))throw Error('Invalid road work footprint');
 if(r.traffic!==undefined&&(!Number.isInteger(r.traffic)||r.traffic<0||r.traffic>255))throw Error('Invalid recorded road traffic');
 for(const name of ['inspections','damageReports']){
  if(r[name]!==undefined&&(!Number.isInteger(r[name])||r[name]<0||r[name]>65535))throw Error('Invalid road inspection counters');
 }

 if(r.progressive!==undefined&&typeof r.progressive!=='boolean')throw Error('Invalid road surface policy');
 const p=r.paving;if(!p)return;
 if(p.version!==1||!r.palette||!Array.isArray(p.materials)||!p.materials.length||p.materials.length>4||new Set(p.materials).size!==p.materials.length||p.materials.some(id=>!pavingMaterials(r.palette).includes(id))||!p.materials.includes(r.material)||typeof p.levels!=='string'||p.levels.length!==(r.started?r.path.length+1:0)||[...p.levels].some(c=>!/[0-3]/.test(c)||Number(c)>=p.materials.length))throw Error('Invalid saved road surface levels');
}
