import {UPGRADE,PAVER,infrastructureId,postBlocks,postSupplies,validatePost} from './infrastructure.js';
import {pavingMaterials,stripPoints,ownedLanes} from './road-materials.js';
import {roadPoints} from './roads.js';
import {streetCandidates} from './streetscape-runtime.js';
import {streetSeed} from './streetscape.js';
import {paletteForFaction} from './pillager-style.js';
import {isBuildableGround} from './blueprints.js';
import {lightingBounds} from './settlement-lighting.js';
const PREFIX='living_villages:improvement_',key=p=>`${p.x},${p.y},${p.z}`,snap=b=>({type:b.typeId,states:b.permutation.getAllStates()});
const matches=(b,p)=>!!b&&b.permutation.matches(p.type,p.states),affordable=(inputs,counts)=>Object.entries(inputs).every(([id,n])=>(counts[id]??0)>=n);
export function createWorkerUpgrades(api){
 const {world,read,put,stores,getVillages,roads,sourceAddresses,supplyAddresses,go,stepBudget}=api,posts=new Map();
 const records=()=>[...(api.records?.values()??[])];
 const reserved=(at,job)=>api.protect(at,job.id)||records().some(j=>j.id!==job.id&&j.upgradePlan?.blocks.some(b=>key(b.at)===key(at)));
 const edit=(at,type,states={})=>{const b=read(at);if(!b||b.getComponent?.('minecraft:inventory'))throw Error('Upgrade site or inventory is unavailable');return {at:{...at},before:snap(b),after:{type,states}};};
 const savePost=r=>{validatePost(r);const old=posts.get(r.id);if(!old&&posts.size>=UPGRADE.posts)throw Error('Lightpost registry is full');if(old&&(old.village!==r.village||key(old.origin)!==key(r.origin)))throw Error('Lightpost identity collision');world.setDynamicProperty(PREFIX+r.id,JSON.stringify(r));posts.set(r.id,r);};
 function init(){for(const id of world.getDynamicPropertyIds().filter(id=>id.startsWith(PREFIX))){const r=validatePost(JSON.parse(world.getDynamicProperty(id)));if(id!==PREFIX+r.id||posts.size>=UPGRADE.posts)throw Error('Invalid lightpost registry');posts.set(r.id,r);}}
 function finish(job){
  const r=job.infraReceipt;if(!r)return job;
  if(r.kind==='road'){roads.recordSurface(r.route,r.index,r.material);if(!roads.get(r.route)?.crewVillage)roads.assignCrew?.(r.route,job.village,null);}
  else{const old=posts.get(r.post.id);if(!old||old.level<r.post.level)savePost(r.post);}
  return put({...job,infraReceipt:null});
 }
 function road(job,v,counts){
  const routes=(roads?.all?.()??[]).filter(r=>(r.crewVillage??r.from)===v.id&&r.ready&&!r.dirty&&!r.pending&&!r.activeBridge),cursor=job.upgradeCursor??0;
  if(!routes.length)return null;
  for(let n=0;n<UPGRADE.scan;n++){
   const r=routes[(cursor+n)%routes.length],points=[...roadPoints(r)],index=Math.floor((cursor+n)/routes.length)%points.length;
   if(!r.palette||roads.surfaceLocked?.(r.id)||roads.bridges?.().some(b=>b.road===r.id&&b.length!==null&&index>=b.pathStart&&index<=b.pathStart+b.length))continue;
   if(records().some(j=>j.id!==job.id&&j.upgradePlan?.kind==='road'&&j.upgradePlan.route===r.id&&j.upgradePlan.index===index))continue;
   const materials=r.paving?.materials??pavingMaterials(r.palette),cells=[];let current=r.paving?Number(r.paving.levels[index]):materials.indexOf(r.material),valid=true;
   for(const [lane,p] of stripPoints(points,index,r).entries()){
    const at={...p,y:p.y-1},b=read(at),foot=read(p),head=read({...p,y:p.y+1});
    if(!b||!foot?.isAir||!head?.isAir||b.isWaterlogged||b.getComponent?.('minecraft:inventory')||roads.isReserved?.(p)||api.protectedAt?.(p,job.id)){valid=false;break;}
    if(b.typeId===PAVER)continue;
    const level=materials.indexOf(b.typeId);
    if(!(ownedLanes(r,index)&(1<<lane))||level<0||level<Number(r.paving?.levels[index]??0)){
     valid=false;
     break;
    }
    current=Math.max(current,level);cells.push({at,type:b.typeId});
   }
   if(!valid||!cells.length)continue;
   for(let level=materials.length-1;level>=Math.max(1,current);level--){const material=materials[level],changed=cells.filter(c=>c.type!==material);if(!changed.length)continue;const inputs={[material]:changed.length};if(!affordable(inputs,counts))continue;
    return {kind:'road',route:r.id,index,material,stand:points[index],inputs,outputs:[],blocks:changed.map(c=>edit(c.at,material))};
   }
  }
  return null;
 }
 function postLight(job,v,counts){
  if(!(counts[PAVER]>0))return null;
  for(const r of posts.values())if(r.village===v.id&&r.level===1){
   const old=postBlocks(r),next={...r,level:2},desired=postBlocks(next);if(old.some(e=>!matches(read(e.at),e)))continue;
   const blocks=[];let valid=true;
   for(const e of desired){const before=old.find(b=>key(b.at)===key(e.at)),b=read(e.at);if(before&&before.type===e.type&&JSON.stringify(before.states)===JSON.stringify(e.states))continue;
    if(reserved(e.at,job)||!b||b.getComponent?.('minecraft:inventory')||(before?!matches(b,before):e.at.y===r.origin.y?!isBuildableGround(b,v.groundTypes):!b.isAir)){valid=false;break;}
    blocks.push(edit(e.at,e.type,e.states));
   }
   if(valid&&blocks.length&&blocks.length<=16&&counts[PAVER]>=blocks.length)return {kind:'post_light',post:next,stand:{x:r.origin.x+3,y:r.origin.y+1,z:r.origin.z},inputs:{[PAVER]:blocks.length},outputs:[],blocks};
  }
  return null;
 }
 function post(job,v,counts){
  const claims=new Map();for(const j of records()){const r=j.upgradePlan?.kind==='post'?j.upgradePlan.post:(j.infraReceipt??j.pending?.next?.infraReceipt)?.kind==='post'?(j.infraReceipt??j.pending.next.infraReceipt).post:null;if(r&&!posts.has(r.id))claims.set(r.id,r);}
  if(posts.size+claims.size>=UPGRADE.posts||!api.sourcePalette)return null;
  const candidates=streetCandidates(v).filter(c=>c.kind==='lamp'),cursor=job.upgradeCursor??0;if(!candidates.length)return null;
  for(let n=0;n<Math.min(UPGRADE.scan,candidates.length);n++){
   const c=candidates[(cursor+n)%candidates.length];let floor;
   try{floor=world.getDimension('overworld').getTopmostBlock?.({x:c.x,z:c.z});}catch{continue;}
   if(!floor)floor=read({x:c.x,y:v.center.y-1,z:c.z});if(!floor||!isBuildableGround(floor,v.groundTypes)||floor.typeId===PAVER)continue;
   const origin={x:c.x-3,y:floor.location.y,z:c.z-3},id=infrastructureId(v.id,origin);if(posts.has(id)||claims.has(id))continue;
   let clear=true;
   for(let x=0;x<7&&clear;x++)for(let z=0;z<7&&clear;z++){
    const at={x:origin.x+x,y:origin.y,z:origin.z+z},ground=read(at),under=read({...at,y:at.y-1});if(reserved(at,job)||!isBuildableGround(ground,v.groundTypes)||ground.getComponent?.('minecraft:inventory')||!under?.isSolid||under.getComponent?.('minecraft:inventory')){clear=false;break;}
    for(let y=1;y<8;y++){const p={...at,y:at.y+y},b=read(p);if(!b||reserved(p,job)||!b.isAir&&b.typeId!=='minecraft:torch'){clear=false;break;}}
   }
   if(!clear)continue;
   const palette=paletteForFaction(api.sourcePalette({x:c.x,y:origin.y+1,z:c.z}).palette,v.faction),seed=streetSeed(id),styles=UPGRADE.postStyles;
   for(let s=0;s<styles.length;s++){
    const record={version:1,id,village:v.id,origin,design:styles[(seed+s)%styles.length],rotation:(seed>>>8)%4,palette,level:1},desired=postBlocks(record);if(desired.length>16)continue;
    if(desired.some(e=>reserved(e.at,job)||(e.at.y===origin.y?!isBuildableGround(read(e.at),v.groundTypes):!read(e.at)?.isAir)))continue;
    const supplies=postSupplies(desired,counts);if(!affordable(supplies.inputs,counts))continue;
    return {kind:'post',post:record,stand:{x:c.x,y:origin.y+1,z:origin.z},...supplies,blocks:desired.map(e=>edit(e.at,e.type,e.states))};
   }
  }
  return null;
 }
 function paver(job,v,counts){
  if(!(counts[PAVER]>0))return null;const b=lightingBounds(v),width=b.x1-b.x0+1,depth=b.z1-b.z0+1,cursor=job.upgradeCursor??0;
  for(let n=0;n<UPGRADE.scan;n++){
   const index=(cursor+n)%(width*depth),x=b.x0+index%width,z=b.z0+Math.floor(index/width),ys=[];
   try{const top=world.getDimension('overworld').getTopmostBlock?.({x,z});if(top?.typeId==='minecraft:torch')ys.push(top.location.y);}catch{continue;}
   for(let dy=6;dy>=-6;dy--)ys.push(v.center.y+dy);
   for(const y of [...new Set(ys)]){
    const at={x,y,z},torch=read(at),floorAt={x,y:y-1,z},floor=read(floorAt);if(torch?.typeId!=='minecraft:torch'||torch.permutation.getAllStates().torch_facing_direction!=='top'||!floor||floor.typeId===PAVER||floor.getComponent?.('minecraft:inventory')||floor.isWaterlogged||reserved(at,job)||reserved(floorAt,job))continue;
    const plain=isBuildableGround(floor,v.groundTypes)||/^minecraft:(.+_planks|cobblestone|stone_bricks|smooth_stone|sandstone|red_sandstone|mud_bricks|deepslate_bricks|grass_path)$/.test(floor.typeId);if(!plain)continue;
    // A level-15 paver below this air cell supplies the same level 14 that
    // its old floor torch supplied. Removing the torch cannot darken the area.
    return {kind:'paver',stand:at,inputs:{[PAVER]:1},outputs:[{typeId:'minecraft:torch',amount:1}],blocks:[edit(floorAt,PAVER),edit(at,'minecraft:air')]};
   }
  }
  return null;
 }
 function prepare(job,v,now){
  if(job.role!=='road_builder'||job.infraReceipt)return job;
  const urgent=(roads?.all?.()??[]).some(r=>(r.crewVillage??r.from)===v.id&&(!r.ready||r.dirty||r.pending||r.activeBridge));
  if(job.upgradePlan){if(urgent||api.config?.(v)?.upgrades===false||!affordable(job.upgradePlan.inputs,stores.counts(sourceAddresses(job))))return put({...job,upgradePlan:null,upgradeCheck:now+20});return job;}
  if(now<(job.upgradeAfter??0)||now<(job.upgradeCheck??0)||api.config?.(v)?.upgrades===false)return job;
  if(urgent)return job;
  const counts=stores.counts(sourceAddresses(job)),builders=[()=>road(job,v,counts),()=>postLight(job,v,counts)??post(job,v,counts),()=>paver(job,v,counts)];let plan;
  for(let i=0;i<builders.length&&!plan;i++)plan=builders[((job.upgradeTurn??0)+i)%builders.length]();
  return put({...job,upgradePlan:plan??null,upgradeCheck:now+100,upgradeCursor:(job.upgradeCursor??0)+UPGRADE.scan});
 }
 function step(job,v,actor,now){
  const p=job.upgradePlan;if(!p)return false;
  const cancel=()=>put({...job,upgradePlan:null,upgradeTurn:(job.upgradeTurn??0)+1,upgradeAfter:now+UPGRADE.cooldown});
  if(api.config?.(v)?.upgrades===false){cancel();return true;}
  if(p.kind==='road'){const r=roads.get(p.route);if(!r?.ready||r.dirty||r.pending||r.activeBridge){cancel();return true;}}
  for(const e of p.blocks)if(!matches(read(e.at),e.before)||read(e.at)?.getComponent?.('minecraft:inventory')){cancel();return true;}
  if(!go(job,actor,p.stand,now))return true;
  if(p.blocks.some(e=>!matches(read(e.at),e.before)||read(e.at)?.getComponent?.('minecraft:inventory'))){cancel();return true;}
  if(p.kind==='post'){const entities=world.getDimension('overworld').getEntities?.({location:{x:p.post.origin.x+3.5,y:p.post.origin.y+2,z:p.post.origin.z+3.5},maxDistance:6})??[];if(entities.some(e=>e.id!==job.id&&e.isValid)){cancel();return true;}}
  if(p.blocks.some(e=>p.kind==='road'?roads.isReserved?.({...e.at,y:e.at.y+1})||api.protectedAt?.(e.at,job.id):reserved(e.at,job))){cancel();return true;}
  const receipt=p.kind==='road'?{kind:'road',route:p.route,index:p.index,material:p.material}:p.post?{kind:'post',post:p.post}:null;
  stepBudget();const native=stores.plan(supplyAddresses(job),p.inputs,p.outputs);
  stores.commit(job,{slots:native.slots,blocks:p.blocks,next:{upgradePlan:null,infraReceipt:receipt,upgradeTurn:(job.upgradeTurn??0)+1,upgradeAfter:now+UPGRADE.cooldown}});return true;
 }
 const surfaceLocked=id=>records().some(j=>(j.infraReceipt??j.pending?.next?.infraReceipt)?.kind==='road'&&(j.infraReceipt??j.pending.next.infraReceipt).route===id);
 return {init,prepare,step,finish,posts,surfaceLocked,road,post,postLight,paver};
}
