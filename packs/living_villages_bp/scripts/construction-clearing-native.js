// Native first-path producer. Production stays closed; uncertain recovery never replays.
import {canonical,clearingFaceImage} from './construction-clearing.js';
export const BEDROCK_CLEARING_VERIFIED=false;
// Stable 2.9 does not expose Block.isSolid. Admit only inspected full cubes;
// unknown, partial, falling, wet and inventory-bearing supports wait safely.
const standingFloors=new Set(['stone','granite','diorite','andesite','deepslate','tuff','calcite','dirt','coarse_dirt','rooted_dirt','grass_block','podzol','mycelium','oak_log'].map(s=>'minecraft:'+s));
export function clearingOccupiedSupport(dimension,at){
 demand(typeof dimension?.getEntities==='function','Load living occupants before clearing support');
 return dimension.getEntities({location:{x:at.x+.5,y:at.y+1,z:at.z+.5},maxDistance:3}).some(entity=>{
  if(!entity.isValid||!(entity.getComponent('minecraft:health')?.currentValue>0))return false;
  const p=entity.location;return Math.floor(p.x)===at.x&&Math.floor(p.z)===at.z&&Math.floor(p.y)===at.y+1;
 });
}
export function clearingStanding(actor,read,target){
 const p=actor.location;if(!p||![p.x,p.y,p.z].every(Number.isFinite))return false;
 const feet={x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)},floor={...feet,y:feet.y-1};
 const below=read(floor),body=read(feet),head=read({...feet,y:feet.y+1});
 const states=below?.states??below?.permutation?.getAllStates()??{};
 return !!(below&&standingFloors.has(below.typeId)&&!below.hasInventory&&!below.getComponent?.('minecraft:inventory')&&!below.waterlogged&&!below.isWaterlogged&&!below.liquid&&!below.isLiquid&&!states.waterlogged&&body?.typeId==='minecraft:air'&&head?.typeId==='minecraft:air'&&(!target||target.x!==floor.x||target.y!==floor.y||target.z!==floor.z));
}

// Keep the owning stack alive through component access: native component wrappers
// do not own an ItemStack returned as a temporary by Container.getItem().
export function clearingToolDamage(item,stage='native tool readback'){
 try{
  demand(item,'Missing original native tool');
  const durability=item.getComponent('minecraft:durability');
  demand(durability,'Original tool durability component missing');
  const damage=durability.damage;
  demand(Number.isFinite(damage),'Invalid original tool damage');
  // This native access after the component read retains its owner until readback.
  demand(typeof item.typeId==='string','Original native tool owner unavailable');
  return damage;
 }catch(error){throw Error(stage+': '+error.message);}
}
export const clearingItem=item=>item?canonical({type:item.typeId,amount:item.amount,name:item.nameTag??null,lore:item.getLore(),damage:item.getComponent('minecraft:durability')?.damage??null,properties:item.maxAmount===1?item.getDynamicPropertyIds().sort().map(k=>[k,item.getDynamicProperty(k)]):null,enchantments:(item.getComponent('minecraft:enchantable')?.getEnchantments()??[]).map(e=>[e.type.id,e.level]).sort()}):null;
const demand=(ok,why)=>{if(!ok)throw Error(why);};
const image=(b,cell)=>clearingFaceImage(b,cell.kind);
export function clearingToolAllowed(item,cell){
 if(!item?.typeId.endsWith('_'+cell.tool))return false;
 if(cell.tool!=='pickaxe')return true;
 const tier={wooden:0,golden:0,stone:1,iron:2,diamond:3,netherite:4}[item.typeId.replace('minecraft:','').replace('_pickaxe','')];
 const type=JSON.parse(cell.before).typeId;
 const minimum=/(?:diamond|emerald|redstone|gold)_ore$/.test(type)?2:/(?:iron|copper|lapis)_ore$/.test(type)?1:0;
 return tier!==undefined&&tier>=minimum;
}
export function createBedrockClearingBackend({world,entity,block,output,authorize,permit=()=>false,random=Math.random,commitImmediately=false}){
 const live=new Map(),key=id=>'living_villages:clearing_native_'+id;
 function write(p,phase){p.record.phase=phase;const raw=JSON.stringify(p.record);demand(raw.length<30000,'Clearing receipt too large');world.setDynamicProperty(key(p.id),raw);demand(world.getDynamicProperty(key(p.id))===raw,'Clearing journal readback differs');}
 function quarantine(p,why){if(p)write(p,'quarantined');return {settled:false,reason:'Quarantined native clearing: '+why+'; preserve original worker, slots, source and storage; no replacement or replay'};}
 function actor(p){const a=entity(p.record.worker);demand(a?.isValid&&a.getComponent('minecraft:health')?.currentValue>0,'Original living worker unavailable');demand(a.dimension.id===p.record.dimension,'Worker dimension changed');const inv=a.getComponent('minecraft:inventory')?.container;demand(inv&&p.pack.isValid!==false&&inv.size===p.pack.size,'Original live pack handle unavailable');return a;}
 function intact(p){actor(p);demand(clearingItem(p.pack.getItem(p.record.toolSlot))===p.record.tool,'Original real tool changed');for(let n=0;n<p.slots.length;n++)demand(clearingItem(p.pack.getItem(p.slots[n]))===p.loot[n],'Retained native loot changed or collected');}
 return {
  get verified(){return BEDROCK_CLEARING_VERIFIED||permit()===true;},
  reason:'Native clearing source/tool/reload verification pending; production remains closed',
  find(o){const id=o.id+'_'+(o.batch??0)+'_'+o.cursor;return world.getDynamicProperty(key(id))===undefined?null:{id};},
  settle(o){const result=this.step(o.operation.id,{cancel:o.cancel});return result.settled?{...result,id:o.operation.id,cursor:o.cursor,sourceReceipt:true,toolReceipt:true,outputReceipt:true}:result;},
  begin(o,cell){
   demand(this.verified,'Destructive clearing unqualified');const id=o.id+'_'+(o.batch??0)+'_'+o.cursor;
   demand(world.getDynamicProperty(key(id))===undefined&&!live.has(id),'Existing native intent must not be reissued');
   const a=entity(o.crew?.[cell.kind==='tree'?'lumberjack':'miner']??o.staff);demand(a?.isValid&&a.getComponent('minecraft:health')?.currentValue>0,'Living native staff missing');authorize(o,cell,a);
   const source=block(cell.at);demand(source&&image(source,cell)===cell.before&&!source.getComponent('minecraft:inventory'),'Original eligible face changed');
   const pack=a.getComponent('minecraft:inventory')?.container,endpoint=output(o,a),store=endpoint?.container;demand(pack&&store?.isValid!==false&&typeof pack.moveItem==='function','Native pack/store transfer unavailable');
   let slot=-1;for(let n=0;n<pack.size;n++){const item=pack.getItem(n),d=item?.getComponent('minecraft:durability');if(clearingToolAllowed(item,cell)&&(!d||d.damage<d.maxDurability)){slot=n;break;}}
   demand(slot>=0,'Supply intact real tool');const original=pack.getItem(slot),empty=[];for(let n=0;n<pack.size;n++)if(n!==slot&&clearingItem(pack.getItem(n))===clearingItem(original))throw Error('Duplicate real tool identity; preserve both');for(let n=0;n<pack.size;n++)if(!pack.getItem(n))empty.push(n);
   let capacity=0;for(let n=0;n<store.size;n++)if(!store.getItem(n))capacity++;
   demand(empty.length>0&&capacity>=empty.length,'Free real reserved output and pack slots before native evaluation');
   const p={id,o,cell,pack,store,source,slots:[],loot:[],worn:original.clone(),record:{schema:1,id,order:o.id,worker:a.id,dimension:a.dimension.id,source:{...cell.at},before:cell.before,toolSlot:slot,tool:clearingItem(original),emptySlots:empty,outputSize:store.size,outputAt:endpoint.at}};
   write(p,'prepared');live.set(id,p);
   try{
    const drops=world.getLootTableManager().generateLootFromBlock(source,original);demand(Array.isArray(drops),'Native tool cannot harvest this face');demand(drops.length<=empty.length,'Native result exceeds real pack reservation');
    const durability=p.worn.getComponent('minecraft:durability'),level=p.worn.getComponent('minecraft:enchantable')?.getEnchantment('unbreaking')?.level??0;
    if(durability&&!durability.unbreakable&&random()*100<durability.getDamageChance(Math.min(3,level))){const damage=durability.damage+1;if(damage>=durability.maxDurability)p.worn=undefined;else durability.damage=damage;}
    authorize(o,cell,a);demand(image(source,cell)===cell.before&&clearingItem(pack.getItem(slot))===p.record.tool,'Face/tool changed during native evaluation');
    for(let n=0;n<drops.length;n++){demand(!pack.getItem(empty[n]),'Escrow slot interference');pack.setItem(empty[n],drops[n]);p.slots.push(empty[n]);p.loot.push(clearingItem(drops[n]));demand(clearingItem(pack.getItem(empty[n]))===p.loot[n],'Native escrow readback differs');}
    p.record.escrowSlots=p.slots;p.record.loot=p.loot;p.record.worn=clearingItem(p.worn);write(p,'staged');if(commitImmediately){const result=this.step(id);if(!result.settled)quarantine(p,'Synchronous face did not settle: '+result.reason);}return {id};
   }catch(error){quarantine(p,error.message);throw error;}
  },
  step(id,{cancel=false}={}){
   const p=live.get(id);if(!p)return quarantine(null,'no original live custody participant for '+id);
   if(p.record.phase==='quarantined')return quarantine(p,'retained uncertain intent');
   try{
    if(p.record.phase==='staged'){
     intact(p);if(cancel)return quarantine(p,'cancelled staged native loot; source and original tool untouched');
     let free=0;for(let n=0;n<p.store.size;n++)if(!p.store.getItem(n))free++;if(free<p.slots.length)return {settled:false,reason:'Free real output before source removal; evaluated native loot held'};
     const a=actor(p);authorize(p.o,p.cell,a);demand(block(p.cell.at)===p.source||image(block(p.cell.at),p.cell)===p.record.before,'Source handle replaced');demand(image(p.source,p.cell)===p.record.before,'Foreign source edit');
     const eye=a.getHeadLocation(),target={x:p.cell.at.x+.5,y:p.cell.at.y+.5,z:p.cell.at.z+.5},distance=Math.hypot(target.x-eye.x,target.y-eye.y,target.z-eye.z);
     const hit=a.dimension.getBlockFromRay(eye,{x:(target.x-eye.x)/distance,y:(target.y-eye.y)/distance,z:(target.z-eye.z)/distance},{maxDistance:3.5,includeLiquidBlocks:true});demand(hit&&canonical(hit.block.location)===canonical(p.cell.at),'Reach exposed exact face with native line of sight');
     write(p,'source-attempted');p.source.setType('minecraft:air');demand(block(p.cell.at).typeId==='minecraft:air','Native source removal refused');
     p.pack.setItem(p.record.toolSlot,p.worn);p.toolAfter=clearingItem(p.worn);write(p,'accepted');
    }
    demand(['accepted','completed'].includes(p.record.phase),'Uncertain source transition');actor(p);demand(clearingItem(p.pack.getItem(p.record.toolSlot))===p.toolAfter,'Accepted tool changed');
    if(p.record.phase==='completed')return {settled:true,harvested:true};
    demand(p.store.isValid!==false,'Original native output incarnation unavailable');
    // Full output retains the actual native results; no new loot evaluation.
    for(let n=p.record.delivered??0;n<p.slots.length;n++){
     demand(clearingItem(p.pack.getItem(p.slots[n]))===p.loot[n],'Accepted physical loot missing; do not recredit');let target=-1;
     for(let k=0;k<p.store.size;k++)if(!p.store.getItem(k)){target=k;break;}
     if(target<0)return {settled:false,reason:'Full real output; native loot retained in original worker escrow slots'};
     write(p,'accepted');p.pack.moveItem(p.slots[n],target,p.store);demand(!p.pack.getItem(p.slots[n])&&clearingItem(p.store.getItem(target))===p.loot[n],'Native transfer outcome uncertain');p.record.delivered=n+1;write(p,'accepted');
    }
    write(p,'completed');return {settled:true,harvested:true};
   }catch(error){return quarantine(p,error.message);}
  }
 };
}
