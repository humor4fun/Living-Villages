// Issue #50 authoring prerequisite. Pure policy only: this module does not
// authorize a native action, manufacture produce, or replace native eligibility.
export const RANCH_SPECIES=Object.freeze({
 cow:Object.freeze({feed:Object.freeze(['wheat']),products:Object.freeze(['milk']),limit:12}),
 sheep:Object.freeze({feed:Object.freeze(['wheat']),products:Object.freeze(['wool']),limit:12}),
 pig:Object.freeze({feed:Object.freeze(['carrot','potato','beetroot']),products:Object.freeze([]),limit:12}),
 chicken:Object.freeze({feed:Object.freeze(['wheat_seeds','beetroot_seeds','melon_seeds','pumpkin_seeds','torchflower_seeds','pitcher_pod']),products:Object.freeze(['eggs']),limit:16})
});
const text=s=>typeof s==='string'&&s.length>0&&s.length<=200;
const integer=(n,min,max)=>Number.isSafeInteger(n)&&n>=min&&n<=max;
const point=p=>p&&integer(p.x,-29999984,29999984)&&integer(p.y,-63,509)&&integer(p.z,-29999984,29999984);
const fail=message=>{throw Error(message);};
export function validateHerd(h){
 if(!h||h.version!==1||!['id','world','dimension','village','staff','authorizedBy'].every(k=>text(h[k]))||!Object.hasOwn(RANCH_SPECIES,h.species))fail('Invalid herd authorization; preserve saved record');
 if(!point(h.min)||!point(h.max)||h.min.y!==h.max.y||h.max.x-h.min.x<2||h.max.x-h.min.x>11||h.max.z-h.min.z<2||h.max.z-h.min.z>11)fail('Paddock interior must be level and 3–12 blocks wide and deep');
 // Includes the perimeter. A future durable action implementation must still
 // bind the actual entity save and inventory owners; this is no atomicity claim.
 if(Math.floor((h.min.x-1)/16)!==Math.floor((h.max.x+1)/16)||Math.floor((h.min.z-1)/16)!==Math.floor((h.max.z+1)/16))fail('Paddock and its perimeter must fit in one chunk');
 if(!integer(h.limit,2,RANCH_SPECIES[h.species].limit)||!integer(h.breedingReserve,2,h.limit)||!integer(h.feedReserve,0,64))fail('Invalid herd population or reserve limit');
 if(!Array.isArray(h.animals)||h.animals.length>h.limit||new Set(h.animals).size!==h.animals.length||h.animals.some(a=>!text(a)))fail('Authorize explicit unique existing animal identities');
 return h;
}
export function insidePaddock(h,p){return !!p&&Number.isFinite(p.x)&&Number.isFinite(p.y)&&Number.isFinite(p.z)&&p.x>=h.min.x&&p.x<h.max.x+1&&p.z>=h.min.z&&p.z<h.max.z+1&&p.y>=h.min.y&&p.y<h.min.y+2;}
export function protectedAnimal(a){
 // Facts must be positively resolved by an edition adapter. Unknown ownership
 // is never equivalent to unowned. Named animals remain player-managed even
 // when their name is changed after registration.
 return !a||a.ownershipKnown!==true||typeof a.name!=='string'||a.name.length>0||a.tamed!==false||a.owned!==false||a.leashed!==false;
}
export function requireAuthorizedAnimal(h,a){
 validateHerd(h);
 if(!a||!h.animals.includes(a.id)||a.world!==h.world||a.dimension!==h.dimension||a.species!==h.species||a.alive!==true||a.loaded!==true||!insidePaddock(h,a.position))fail('Load the original authorized living animal in its assigned paddock');
 if(protectedAnimal(a))fail('Named, tamed, owned, leashed or unresolved animals remain player-managed');
 return a;
}
export function proposeHerd(h,animals,existing=[]){
 validateHerd(h);
 if(!h.animals.length)fail('Authorize at least one existing living animal');
 if(!Array.isArray(animals)||!Array.isArray(existing))fail('Resolve current herd inventory before authorization');
 for(const other of existing){
  validateHerd(other);
  if(other.world!==h.world||other.dimension!==h.dimension)continue;
  if(other.id===h.id||other.animals.some(id=>h.animals.includes(id)))fail('An existing herd already owns this identity; explicit release is required');
  // Disjoint interiors with a shared fence still have distinct animal areas.
  if(other.min.x<=h.max.x&&other.max.x>=h.min.x&&other.min.z<=h.max.z&&other.max.z>=h.min.z&&other.min.y===h.min.y)fail('Assigned paddocks may not overlap');
 }
 for(const id of h.animals){const matches=animals.filter(a=>a?.id===id);if(matches.length!==1)fail('Resolve exactly one existing animal for every authorized identity');requireAuthorizedAnimal(h,matches[0]);}
 // Return a data-only independent proposal. Caller must authenticate the player
 // and persist/recheck it before any native action; proposals grant no authority.
 return {...h,min:{...h.min},max:{...h.max},animals:[...h.animals]};
}
export function inspectPaddock(h,read,{interiorBarriers=[]}={}){
 validateHerd(h);
 const block=p=>{const b=read(p);if(!b||b.loaded!==true)fail('Load the entire paddock and perimeter');return b;};
 const floorY=h.min.y-1;
 for(let x=h.min.x;x<=h.max.x;x++)for(let z=h.min.z;z<=h.max.z;z++){
  const floor=block({x,y:floorY,z});if(floor.solid!==true||floor.fluid!==false)fail('Restore safe solid paddock flooring');
  if(interiorBarriers.some(p=>p.x===x&&p.z===z&&p.y===h.min.y)){
   const lower=block({x,y:h.min.y,z}),upper=block({x,y:h.min.y+1,z});
   if(lower.fluid!==false||upper.fluid!==false||!(lower.closedAnimalBarrier===true||lower.solid===true&&upper.solid===true))fail('Restore the explicitly authorized closed shearing-cell barrier');
  }else for(const y of [h.min.y,h.min.y+1]){const air=block({x,y,z});if(air.passable!==true||air.fluid!==false)fail('Restore two clear dry blocks above the paddock floor');}
 }
 for(let x=h.min.x-1;x<=h.max.x+1;x++)for(let z=h.min.z-1;z<=h.max.z+1;z++){
  if(x!==h.min.x-1&&x!==h.max.x+1&&z!==h.min.z-1&&z!==h.max.z+1)continue;
  const lower=block({x,y:h.min.y,z});
  if(lower.fluid!==false)fail('Restore the paddock enclosure');
  // Native adapter resolves an intact closed fence/wall/gate or two solid
  // blocks. A textual block-ID suffix alone is not enclosure evidence.
  if(lower.closedAnimalBarrier===true)continue;
  const upper=block({x,y:h.min.y+1,z});if(lower.solid!==true||upper.solid!==true||upper.fluid!==false)fail('Close gates and restore the paddock enclosure');
 }
 return true;
}
export function selectBreedingPair(h,observed,pendingBirths=0){
 validateHerd(h);
 if(!Array.isArray(observed)||!integer(pendingBirths,0,h.limit))fail('Resolve local population and pending native births');
 // Count every observed living animal, including babies, protected animals and
 // unregistered animals. A native adapter must prove complete loaded coverage.
 if(observed.some(a=>!a||!text(a.id)||a.loaded!==true||a.alive!==true||a.world!==h.world||a.dimension!==h.dimension||!insidePaddock(h,a.position))||new Set(observed.map(a=>a.id)).size!==observed.length)fail('Resolve complete unique loaded paddock population');
 if(observed.length+pendingBirths>=h.limit)fail('Local population limit reached; move livestock or finish pending births');
 const candidates=observed.filter(a=>{
  if(!h.animals.includes(a.id)||protectedAnimal(a)||a.species!==h.species)return false;
  // No worker timer substitutes for the native age, love and cooldown checks.
  return a.adult===true&&a.nativeCanBreed===true&&a.inLove===false;
 }).sort((a,b)=>a.id<b.id?-1:a.id>b.id?1:0);
 if(candidates.length<h.breedingReserve)fail('Keep the configured number of eligible adult breeding stock');
 for(const first of candidates)for(const second of candidates){
  if(second.id<=first.id)continue;
  if(Math.hypot(first.position.x-second.position.x,first.position.y-second.position.y,first.position.z-second.position.z)<=3)return [first.id,second.id];
 }
 fail('Bring two eligible authorized adults within native working reach');
}
export function selectFeed(species,counts,reserve=0){
 if(!Object.hasOwn(RANCH_SPECIES,species)||!integer(reserve,0,64)||!counts||Object.entries(counts).some(([id,n])=>!text(id)||!integer(n,0,0x7fffffff)))fail('Resolve real ordinary species feed');
 // This is a stock plan, never a debit. Native custody must bind actual native
 // slots/components and revalidate before transferring the two real items.
 const feed=RANCH_SPECIES[species].feed.find(id=>Object.hasOwn(counts,id)&&counts[id]>=reserve+2);
 if(!feed)fail('Supply two species feed items above the configured feed reserve');
 return {[feed]:2};
}

// Pure identity proof only: neither this helper nor a mock can perform breeding.
export function matchesPaidPair(first,second,firstCustody,secondCustody,custody,paidFirst,paidSecond,partial){
 return partial===false&&text(first)&&text(second)&&first!==second&&text(custody)&&custody===firstCustody&&custody===secondCustody&&text(paidFirst)&&text(paidSecond)&&paidFirst!==paidSecond&&((first===paidFirst&&second===paidSecond)||(first===paidSecond&&second===paidFirst));
}

// Data-only unpaid demand. Mixed vanilla species foods share one physical reserve.
// Native adapters must recheck this immediately before each exact slot debit.
export function planSpeciesFeed(species,counts,reserve=0,unpaid=2){
 if(!Object.hasOwn(RANCH_SPECIES,species)||!integer(reserve,0,64)||!integer(unpaid,1,2)||!counts||typeof counts!=='object'||Array.isArray(counts)||Object.entries(counts).some(([id,n])=>!text(id)||!integer(n,0,0x7fffffff)))fail('Resolve real ordinary species feed');
 const foods=RANCH_SPECIES[species].feed,available=id=>Object.hasOwn(counts,id)?counts[id]:0;
 if(foods.reduce((n,id)=>n+available(id),0)<reserve+unpaid)fail('Supply species feed above the configured feed reserve for every unpaid parent');
 const result=[];for(const id of foods)for(let n=0;n<Math.min(available(id),unpaid)&&result.length<unpaid;n++)result.push(id);
 return result;
}
