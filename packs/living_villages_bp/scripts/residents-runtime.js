import {hostile,residentType,customResident} from "./factions.js";
import {utf8Bytes} from "./storage.js";
import {DEFAULT_VARIANT} from "./blueprints.js";
import {housingSlots,assignHomes,planStaffing} from "./housing.js";
import {JOBS,POPULATION,populationLimit,roleLabel,workplacesFor,residentPhase,biomeMark} from "./jobs.js";
const key=b=>`${b.id}:${b.variant ?? DEFAULT_VARIANT[b.id]}`;
const address=(a,field)=>a ? `${a.building}:${a[field]}` : "";
export function createResidents({world,save,getState,hostileSites,serviceAssigned=()=>false}) {
  let settlementTurn=0;const activityTurns=new Map();
  const dim=()=>world.getDimension("overworld");
  const entity=id=>{try{return world.getEntity(id);}catch{return undefined;}};
  const block=p=>{try{return dim().getBlock(p);}catch{return undefined;}};
  const foot=p=>({x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)});
  const free=b=>b && (b.isAir || b.typeId.endsWith("_carpet"));
  const loadedCount=()=>getState().villages.reduce((n,v)=>n+v.residents.filter(r=>entity(r.id)?.isValid).length,0);
  function canAdd(v){return v.residents.length<populationLimit(v) && v.residents.length<POPULATION.max && utf8Bytes(JSON.stringify(v))<POPULATION.recordAdmissionBytes;}
  function safePoint(preferred) {
    const p=foot(preferred);
    for(const [dx,dz] of [[0,0],[1,0],[-1,0],[0,1],[0,-1],[1,1],[-1,-1],[2,0],[-2,0]]) {
      const at={x:p.x+dx,y:p.y,z:p.z+dz};
      if(!free(block(at)) || !block({...at,y:at.y+1})?.isAir || !block({...at,y:at.y-1})?.isSolid)continue;
      const center={x:at.x+.5,y:at.y,z:at.z+.5};
      if(dim().getEntities({location:center,maxDistance:.7}).some(e=>e.isValid && e.typeId!=="minecraft:item" && Math.hypot(e.location.x-center.x,e.location.y-center.y,e.location.z-center.z)<.7))continue;
      return center;
    }
  }
  function validHome(v,home) {
    const slot=housingSlots(v.completed).find(h=>address(h,"bed")===address(home,"bed"));if(!slot)return;
    const at=foot(slot.location);
    if(block(at)?.typeId!=="minecraft:bed" || block({...at,z:at.z+1})?.typeId!=="minecraft:bed")return;
    return slot;
  }
  function setIdentity(e,v,role,home,work) {
    e.addTag(`lv_home:${v.id}`);
    e.setDynamicProperty("living_villages:home",JSON.stringify(home));
    e.setDynamicProperty("living_villages:work",JSON.stringify(work));
    if(!customResident(e))return;
    const previous=e.getDynamicProperty("living_villages:role");
    if(previous!==role){e.triggerEvent("living_villages:job_"+role);e.setDynamicProperty("living_villages:role",role);}
    if(!e.getDynamicProperty("living_villages:given_name")) {
      let hash=0;for(const c of e.id+v.id)hash=(Math.imul(hash,31)+c.charCodeAt(0))>>>0;
      e.setDynamicProperty("living_villages:given_name",["Rowan","Mira","Ash","Piper","Theo","Hazel","Finn","Ivy","Robin","Jasper","Wren","Sage","Ada","Orin","Luna","Bram"][hash%16]);
    }
    const old=e.getDynamicProperty("living_villages:generated_name"),name=e.getDynamicProperty("living_villages:given_name")+" the "+roleLabel(role);
    if(!e.nameTag || e.nameTag===old){e.nameTag=name;e.setDynamicProperty("living_villages:generated_name",name);}
  }
  function style(e,v,home,work) {
    if(!customResident(e))return;
    const b=v.completed.find(b=>key(b)===(work?.building ?? home?.building));
    const mark=biomeMark(b?.palette ?? v.palette);
    if(e.getDynamicProperty("living_villages:style")!==mark){e.triggerEvent("living_villages:style_"+mark);e.setDynamicProperty("living_villages:style",mark);}
  }
  function adopt(v) {
    let changed=false;
    const homes=new Set(v.residents.map(r=>address(r.home,"bed"))),jobs=new Set(v.residents.map(r=>address(r.work,"slot")));
    const slots=new Set(housingSlots(v.completed).map(h=>address(h,"bed")));
    const workplaces=new Map(v.completed.flatMap(b=>workplacesFor(b).map(j=>[`${key(b)}:${j.slot}`,j.role])));
    for(const e of dim().getEntities({type:residentType(v),tags:[`lv_home:${v.id}`]})) {
      if(v.residents.some(r=>r.id===e.id) || v.residents.length>=POPULATION.max)continue;
      let home,work;try{home=JSON.parse(e.getDynamicProperty("living_villages:home") ?? "null");work=JSON.parse(e.getDynamicProperty("living_villages:work") ?? "null");}catch{continue;}
      const role=e.getDynamicProperty("living_villages:role") ?? "citizen";if(role!=="citizen" && !Object.hasOwn(JOBS,role))continue;
      if(!slots.has(address(home,"bed")) || homes.has(address(home,"bed")))home=null;
      if(!home || workplaces.get(address(work,"slot"))!==role || jobs.has(address(work,"slot")))work=null;
      v.residents.push({id:e.id,role,kind:"custom",name:String(e.nameTag ?? roleLabel(role)).slice(0,80),home,work});homes.add(address(home,"bed"));jobs.add(address(work,"slot"));changed=true;
    }
    return changed;
  }
  function reconcile(v) {
    if(v.pending || v.defeated)return;
    const before=v.residents;
    v.residents=before.map(r=>({...r}));
    try {
      adopt(v);
      for(const b of v.completed)for(const tag of [`lv_project:${v.id}:${key(b)}`,...(b.variant==="legacy" ? [`lv_project:${v.id}:${b.id}`] : [])])for(const e of dim().getEntities({tags:[tag]})) {
        if(!["minecraft:villager_v2","minecraft:villager"].includes(e.typeId) || v.residents.some(r=>r.id===e.id) || v.residents.length>=POPULATION.max)continue;
        v.residents.push({id:e.id,role:"resident",home:null,work:null});
      }
      v.residents=assignHomes(v.completed,v.residents);
      if(JSON.stringify(before)!==JSON.stringify(v.residents))save();
    } catch(error){v.residents=before;throw error;}
    // Saved records are authoritative if a prior promotion committed just before
    // an entity component update failed. Reapply only missing native setup.
    for(const r of v.residents)if(r.kind==="custom") {
      const e=entity(r.id);if(e?.isValid){setIdentity(e,v,r.role,r.home,r.work);style(e,v,r.home,r.work);}
    }
    const assignments=planStaffing(v.completed,v.residents,{workplaces:workplacesFor,canEmploy:(r,j)=>r.kind==="custom" ? (r.role==="citizen"&&!r.manualRole || r.role===j.role) && !!JOBS[j.role] : !j.custom});
    let hires=0;
    for(const a of assignments) {
      if(hires>=2)break;
      if(!validHome(v,a.home))continue;
      let e=a.id ? entity(a.id) : undefined;if(a.id && !e?.isValid)continue;
      const building=v.completed.find(b=>key(b)===a.work.building),job=workplacesFor(building).find(j=>String(j.slot)===String(a.work.slot)),station=block({x:building.origin.x+job.station.x,y:building.origin.y+job.station.y,z:building.origin.z+job.station.z});
      if(!station || station.isAir || job.stationType && station.typeId!==job.stationType)continue;
      const isNew=!a.id;if(isNew && !canAdd(v))continue;
      if(isNew&&hostile(v)){
        e=hostileSites?.admit(v,{type:residentType(v),record:{role:a.role,home:a.home,work:a.work}});
        if(e){const r=v.residents.find(r=>r.id===e.id);setIdentity(e,v,r.role,r.home,r.work);style(e,v,r.home,r.work);save();hires++;}continue;
      }
      const custom=customResident(e) || a.custom || hostile(v);
      const old=v.residents,oldArrival=v.lastResidentArrival;let spawned=false,committed=false;
      try {
        if(isNew){const at=safePoint(a.location);if(!at)continue;e=dim().spawnEntity(custom ? residentType(v) : a.role==="trader" ? "living_villages:merchant" : "minecraft:villager_v2",at);spawned=true;}
        if(isNew && !custom && a.profession)e.triggerEvent(`minecraft:become_${a.profession}`);
        if(!custom && !e.nameTag)e.nameTag=roleLabel(a.role);
        if(isNew){setIdentity(e,v,a.role,a.home,a.work);style(e,v,a.home,a.work);}
        const record={...(v.residents.find(r=>r.id===e.id)??{}),id:e.id,role:a.role,home:a.home,work:a.work,...(custom ? {kind:"custom",name:String(e.nameTag===e.getDynamicProperty("living_villages:generated_name") ? e.getDynamicProperty("living_villages:given_name")+" the "+roleLabel(a.role) : e.nameTag).slice(0,80)} : {})};
        v.residents=isNew ? [...v.residents,record] : v.residents.map(r=>r.id===e.id ? record : r);
        if(isNew)v.lastResidentArrival=world.getAbsoluteTime();save();committed=true;hires++;
        if(!isNew){setIdentity(e,v,a.role,a.home,a.work);style(e,v,a.home,a.work);}
      } catch(error){if(committed)throw error;v.residents=old;if(oldArrival===undefined)delete v.lastResidentArrival;else v.lastResidentArrival=oldArrival;if(spawned && e?.isValid)e.remove();throw error;}
    }
  }
  function immigrate(v) {
    const now=world.getAbsoluteTime();
    if(v.pending || v.defeated || !v.initialized || !canAdd(v) || now-(v.lastResidentArrival ?? -POPULATION.arrivalInterval)<POPULATION.arrivalInterval)return false;
    const occupied=new Set(v.residents.map(r=>address(r.home,"bed")));
    for(const home of housingSlots(v.completed)) {
      if(occupied.has(address(home,"bed")) || !validHome(v,home))continue;
      if(hostile(v)){
        const e=hostileSites?.admit(v,{type:residentType(v),record:{role:'citizen',home:{building:home.building,bed:home.bed},work:null}});
        if(e){const r=v.residents.find(r=>r.id===e.id);setIdentity(e,v,r.role,r.home,r.work);style(e,v,r.home,r.work);save();return true;}continue;
      }
      const at=safePoint(home.location);if(!at)continue;
      let e;const before=v.residents,previous=v.lastResidentArrival;
      try {
        e=dim().spawnEntity(residentType(v),at);const address={building:home.building,bed:home.bed};setIdentity(e,v,"citizen",address,null);style(e,v,address,null);
        v.residents=[...before,{id:e.id,role:"citizen",kind:"custom",name:String(e.nameTag).slice(0,80),home:address,work:null}];v.lastResidentArrival=now;save();return true;
      } catch(error){v.residents=before;if(previous===undefined)delete v.lastResidentArrival;else v.lastResidentArrival=previous;if(e?.isValid)e.remove();throw error;}
    }
    return false;
  }
  function activities(v,budget=POPULATION.activitiesPerScan) {
    const phase=residentPhase(world.getTimeOfDay()),day=Math.floor(world.getAbsoluteTime()/24000);
    for(let n=0;n<Math.min(budget,v.residents.length);n++) {
      const index=(activityTurns.get(v.id)??0)%v.residents.length,r=v.residents[index];activityTurns.set(v.id,index+1);
      if(r.kind!=="custom")continue;const e=entity(r.id);if(!e?.isValid)continue;
      if(serviceAssigned(r.id))continue;
      const mode=phase==="work" && r.work ? "work" : phase==="home" ? "home" : "gather";
      const event=mode==="work" ? "work_"+r.role : mode;
      if(e.getDynamicProperty("living_villages:phase")!==event){e.triggerEvent("living_villages:"+event);e.setDynamicProperty("living_villages:phase",event);}
      if(mode!=="work" || e.getDynamicProperty("living_villages:restock_day")===day)continue;
      const b=v.completed.find(b=>key(b)===r.work.building),j=b && workplacesFor(b).find(j=>String(j.slot)===String(r.work.slot));if(!j)continue;
      const station={x:b.origin.x+j.station.x,y:b.origin.y+j.station.y,z:b.origin.z+j.station.z};
      if(block(station)?.isAir!==false || j.stationType && block(station).typeId!==j.stationType)continue;
      // Mark first so reloading never deliberately grants repeated daily restocks.
      e.setDynamicProperty("living_villages:restock_day",day);e.triggerEvent("living_villages:prepare_resupply");e.triggerEvent("living_villages:resupply");
    }
  }
  function select(villages) {
    const batch=[];
    for(let n=0;n<Math.min(POPULATION.settlementsPerScan,villages.length);n++)batch.push(villages[settlementTurn++%villages.length]);
    return batch;
  }
  function tick(villages) {
    for(const v of select(villages)){reconcile(v);immigrate(v);activities(v);}
  }
  return {reconcile,immigrate,activities,select,tick,canAdd,loadedCount,safePoint};
}
