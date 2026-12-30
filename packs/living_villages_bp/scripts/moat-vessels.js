import {moatCost} from './moat-claims.js';

// Native ItemStacks remain opaque. JSON observations are never a refund payload.
// This component prepares PRIVATE per-vessel custody; no public debit, credit or
// fluid mutation occurs here. The checked source/world/refund barriers must own
// subsequent publication. A successful stage alone is NOT payment authority.
export function surveyMoatVessels(source,mode,cells){
 const cost=moatCost(mode,cells);
 if(mode==='dry')return {mode,cells,cost,available:0,slots:[],shortage:0};
 if(!source||source.isValid===false||!Number.isSafeInteger(source.size)||source.size<1||source.size>256||typeof source.getItem!=='function')
  throw Error('Load a supported native supply inventory');
 const slots=[];
 for(let slot=0;slot<source.size;slot++){
  const item=source.getItem(slot);
  if(item?.typeId===`minecraft:${mode}_bucket`&&item.amount===1&&item.maxAmount===1)slots.push(slot);
 }
 return {mode,cells,cost,available:slots.length,slots:slots.slice(0,cost),shortage:Math.max(0,cost-slots.length)};
}

export function stageMoatVessels(source,mode,cells,makeStorage){
 const survey=surveyMoatVessels(source,mode,cells);
 if(survey.shortage)throw Error(`Supply needs ${survey.cost} filled ${mode} buckets; found ${survey.available}`);
 if(mode==='dry')return {...survey,vessels:[]};
 if(typeof makeStorage!=='function')throw Error('Native per-vessel storage factory required');
 const vessels=[];
 for(const slot of survey.slots){
  const input=source.getItem(slot);
  if(input?.typeId!==`minecraft:${mode}_bucket`||input.amount!==1||input.maxAmount!==1||typeof input.clone!=='function')
   throw Error('Supply changed during native vessel staging; refresh controls');
  const exact=input.clone(),storage=makeStorage(),container=storage?.getComponent?.('minecraft:inventory')?.container;
  if(!container||container.isValid===false||!Number.isSafeInteger(container.size)||container.size<1||container.size>256||typeof container.addItem!=='function'||typeof container.getItem!=='function')
   throw Error('Native storage-item inventory unavailable; preserve source vessels');
  for(let i=0;i<container.size;i++)if(container.getItem(i))throw Error('Private native vessel storage must start empty');
  // Filled buckets may consume the entire native weight allowance. Never put
  // two unstackable filled vessels in one bundle or rebuild an ItemStack JSON.
  const remainder=container.addItem(exact);
  if(remainder)throw Error('One filled native vessel does not fit independent storage; source unchanged');
  const stored=[];for(let i=0;i<container.size;i++){const item=container.getItem(i);if(item)stored.push({slot:i,item});}
  if(stored.length!==1||stored[0].item.typeId!==input.typeId||stored[0].item.amount!==1)
   throw Error('Native per-vessel storage admission differs; preserve source');
  vessels.push({sourceSlot:slot,storage,slot:stored[0].slot});
 }
 return {...survey,vessels};
}
