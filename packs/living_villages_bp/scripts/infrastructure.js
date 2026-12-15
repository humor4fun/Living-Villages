import {streetDecoration,streetSeed} from './streetscape.js';
import {validatePalette} from './palettes.js';
import {constructionOrder} from './blueprints.js';
import {architecturalMaterial} from './architectural-materials.js';
export const UPGRADE={version:1,posts:256,postStyles:['crook','twins','pennant','pagoda','beacon','garden'],cooldown:100,scan:8};
export const PAVER='living_villages:light_paver';
export const infrastructureId=(v,p)=>streetSeed(`${v}:${p.x},${p.y},${p.z}`).toString(36)+'_'+streetSeed(`${p.z}:${p.y}:${p.x}:${v}`).toString(36);
export function postBlocks(r){
 const p=streetDecoration(r.design,r.palette,r.rotation);
 let blocks=p.blocks;
 // Compact worker-built versions fit one existing 16-edit transaction. Older
 // streetDecoration v1 compositions remain unchanged in saved worlds.
 if(r.design==='pagoda'){
  blocks=blocks.filter(b=>b.y===0||b.y===3&&b.x===3&&b.z===3||b.y===4&&b.x>=2&&b.x<=4&&b.z>=2&&b.z<=4);
  const stem=architecturalMaterial('minecraft:spruce_fence',r.palette,{});for(const y of [1,2])blocks.push({x:3,y,z:3,...stem});
 }
 if(r.design==='beacon')blocks=blocks.filter(b=>b.y!==3||b.x===3&&b.z===3);
 blocks=blocks.filter(b=>r.level===2||b.type!==PAVER||b.y!==0&&b.y!==6);
 return constructionOrder(blocks.map(b=>b.type===PAVER&&r.level===1?{...b,type:r.palette.base,states:{}}:b)).map(b=>({at:{x:r.origin.x+b.x,y:r.origin.y+b.y,z:r.origin.z+b.z},type:b.type,states:b.states??{},...(r.design==='garden'&&(b.x!==3||b.z!==3)&&[1,2].includes(b.y)?{landscape:true}:{})}));
}
const pos=p=>p&&[p.x,p.y,p.z].every(Number.isInteger)&&Math.abs(p.x)<=30000000&&Math.abs(p.z)<=30000000&&p.y>=-64&&p.y<320;
const id=s=>typeof s==='string'&&/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(s);
const integer=(n,max=0x7fffffff)=>Number.isSafeInteger(n)&&n>=0&&n<=max;
const permutation=b=>b&&id(b.type)&&b.states&&typeof b.states==='object'&&!Array.isArray(b.states)&&Object.values(b.states).every(v=>typeof v==='string'||typeof v==='boolean'||Number.isInteger(v));
export function validatePost(r){
 if(!r||r.version!==1||typeof r.village!=='string'||!pos(r.origin)||r.origin.y>312||r.id!==infrastructureId(r.village,r.origin)||!UPGRADE.postStyles.includes(r.design)||![1,2].includes(r.level)||!integer(r.rotation,3))throw Error('Invalid saved lightpost');validatePalette(r.palette);if(r.palette.source){const p=r.palette.source.at,o=r.origin;if(p.x<o.x||p.x>=o.x+7||p.z<o.z||p.z>=o.z+7||p.y<o.y||p.y>=o.y+7)throw Error('Lightpost source is outside its site');}return r;
}
export function validateInfrastructure(job){
 const p=job.upgradePlan;if(p){
  if(!['road','post','post_light','paver'].includes(p.kind)||!pos(p.stand)||!Array.isArray(p.blocks)||!p.blocks.length||p.blocks.length>16||p.blocks.some(b=>!pos(b.at)||!permutation(b.before)||!permutation(b.after))||new Set(p.blocks.map(b=>`${b.at.x},${b.at.y},${b.at.z}`)).size!==p.blocks.length||!p.inputs||typeof p.inputs!=='object'||Array.isArray(p.inputs)||Object.keys(p.inputs).length>16||Object.entries(p.inputs).some(([k,n])=>!id(k)||!integer(n,64)||!n)||!Array.isArray(p.outputs)||p.outputs.length>16||p.outputs.some(i=>!id(i.typeId)||!integer(i.amount,64)||!i.amount))throw Error('Invalid worker upgrade plan');
  if(p.kind==='road'&&(typeof p.route!=='string'||!integer(p.index,8192)||!id(p.material)))throw Error('Invalid road upgrade');
  if(p.kind==='post'||p.kind==='post_light')validatePost(p.post);
 }
 const r=job.infraReceipt;if(r){if(!['road','post'].includes(r.kind))throw Error('Invalid infrastructure receipt');if(r.kind==='post')validatePost(r.post);else if(typeof r.route!=='string'||!integer(r.index,8192)||!id(r.material))throw Error('Invalid paving receipt');}
 for(const k of ['upgradeTurn','upgradeCursor','upgradeCheck','upgradeAfter'])if(job[k]!==undefined&&!integer(job[k]))throw Error('Invalid upgrade scheduling');
}
// Native on-site carpentry uses whole crafting batches. Extra fences, sticks,
// planks, torches and nuggets return to the worker's real carried inventory.
export function postSupplies(blocks,available){
 const counts={},inputs={},outputs=[],wood=new Map();let lanterns=0;
 const add=(id,n)=>{if(n)inputs[id]=(inputs[id]??0)+n;},out=(id,n)=>{if(n)outputs.push({typeId:id,amount:n});};
 for(const b of blocks)if(!b.landscape)counts[b.type]=(counts[b.type]??0)+1;
 for(const [type,n] of Object.entries(counts)){
  if((available[type]??0)>=n){add(type,n);continue;}
  const m=/^minecraft:(stripped_)?(oak|spruce|birch|jungle|acacia|dark_oak|mangrove|cherry|pale_oak)_(log|planks|fence|slab|stairs)$/.exec(type);
  if(m){const w=m[2],s=wood.get(w)??{logs:0,planks:0,sticks:0};wood.set(w,s);if(m[3]==='log')s.logs+=n;else if(m[3]==='planks')s.planks+=n;else if(m[3]==='fence'){const batches=Math.ceil(n/3);s.planks+=batches*4;s.sticks+=batches*2;out(type,batches*3-n);}else{const batch=m[3]==='slab'?6:4,batches=Math.ceil(n/batch);s.planks+=batches*(m[3]==='slab'?3:6);out(type,batches*batch-n);}continue;}
  if(type==='minecraft:lantern'){lanterns+=n;continue;}
  const shape=/^minecraft:(.+)_(wall|slab|stairs)$/.exec(type),stone={stone_brick:'stone_bricks',deepslate_brick:'deepslate_bricks',polished_blackstone_brick:'polished_blackstone_bricks',mud_brick:'mud_bricks',tuff_brick:'tuff_bricks'};
  if(shape){const base=stone[shape[1]]??shape[1],batch=shape[2]==='stairs'?4:6,batches=Math.ceil(n/batch);add('minecraft:'+base,batches*(shape[2]==='slab'?3:6));out(type,batches*batch-n);continue;}
  // Other fixtures and unknown custom blocks require their real items.
  add(type,n);
 }
 if(lanterns){const w=wood.keys().next().value??'oak',s=wood.get(w)??{logs:0,planks:0,sticks:0};wood.set(w,s);const batches=Math.ceil(lanterns/4),iron=Math.ceil(lanterns*8/9),fuel=(available['minecraft:charcoal']??0)>=batches?'minecraft:charcoal':'minecraft:coal';add('minecraft:iron_ingot',iron);add(fuel,batches);s.sticks+=batches;out('minecraft:torch',batches*4-lanterns);out('minecraft:iron_nugget',iron*9-lanterns*8);}
 for(const [w,s] of wood){const stickBatches=Math.ceil(s.sticks/4);s.planks+=stickBatches*2;out('minecraft:stick',stickBatches*4-s.sticks);const logs=Math.ceil(s.planks/4);add('minecraft:'+w+'_log',s.logs+logs);out('minecraft:'+w+'_planks',logs*4-s.planks);}
 return {inputs,outputs};
}
