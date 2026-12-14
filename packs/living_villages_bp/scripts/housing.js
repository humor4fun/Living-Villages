import {DEFAULT_VARIANT} from "./blueprints.js";
import {designMetadata} from "./design-metadata.js";
const key=b=>`${b.id}:${b.variant ?? DEFAULT_VARIANT[b.id]}`;
const address=a=>a ? `${a.building}:${a.bed}` : "";
export function housingSlots(buildings) {
  return buildings.flatMap(b=>designMetadata(b.id,b.variant,b.palette,b.layoutSeed ?? 0,b.decorVersion ?? 0).beds.map((bed,index)=>({building:key(b),bed:index,location:{x:b.origin.x+bed.x+0.5,y:b.origin.y+bed.y,z:b.origin.z+bed.z+0.5}})));
}
export function assignHomes(buildings,residents) {
  const slots=housingSlots(buildings);
  const occupied=new Set(residents.filter(r=>r.home).map(r=>address(r.home)));
  return residents.map(resident=>{
    if(resident.home) return {...resident};
    const slot=slots.find(s=>!occupied.has(address(s)));
    if(!slot) return {...resident};
    occupied.add(address(slot));
    return {...resident,home:{building:slot.building,bed:slot.bed}};
  });
}
export function planStaffing(buildings,residents) {
  const homes=housingSlots(buildings),result=[];
  const occupied=new Set(residents.filter(r=>r.home).map(r=>address(r.home)));
  const employed=new Set(residents.filter(r=>r.work).map(r=>`${r.work.building}:${r.work.slot}`));
  const available=residents.filter(r=>r.home && !r.work);
  for(const building of buildings) {
    const plan=designMetadata(building.id,building.variant,building.palette,building.layoutSeed ?? 0,building.decorVersion ?? 0),workKey=key(building);
    plan.workplaces.forEach((work,slot)=>{
      if(employed.has(`${workKey}:${slot}`)) return;
      // An attached home supports its shopkeeper first. Standalone workshops
      // employ an existing housed resident, or use a vacant bed elsewhere.
      let home=homes.find(h=>h.building===workKey && !occupied.has(address(h)));
      const existing=home || work.role==="trader" ? undefined : available.shift();
      if(existing) home=existing.home;
      if(!home) home=homes.find(h=>!occupied.has(address(h)));
      if(!home) return;
      occupied.add(address(home));
      employed.add(`${workKey}:${slot}`);
      result.push({id:existing?.id,role:work.role,profession:work.profession,home:{building:home.building,bed:home.bed},work:{building:workKey,slot},location:{x:building.origin.x+work.x+0.5,y:building.origin.y+work.y,z:building.origin.z+work.z+0.5}});
    });
  }
  return result;
}
export function validateResidents(buildings,residents) {
  const slots=new Set(housingSlots(buildings).map(address));
  const jobs=new Set(buildings.flatMap(b=>designMetadata(b.id,b.variant,b.palette,b.layoutSeed ?? 0,b.decorVersion ?? 0).workplaces.map((_,i)=>`${key(b)}:${i}`)));
  const ids=new Set(),homes=new Set(),work=new Set();
  for(const r of residents) {
    const h=address(r.home),w=r.work ? `${r.work.building}:${r.work.slot}` : "";
    if(typeof r.id!=="string" || ids.has(r.id) || typeof r.role!=="string" ||
       (r.home!==null && (!slots.has(h) || homes.has(h))) ||
       (r.work!==null && (!jobs.has(w) || work.has(w)))) throw new Error("Invalid resident address");
    ids.add(r.id);if(h)homes.add(h);if(w)work.add(w);
  }
}
