import {MAX_BUILDINGS,MAX_VILLAGES,distance2} from "./domain.js";
import {roadId} from "./roads.js";
import {CARAVAN} from "./caravans.js";
import {AUTONOMY} from "./autonomy.js";
const PREFIX="living_villages:supply_";
const active=v=>v?.initialized && !v.defeated && v.autonomy?.enabled!==false;
const faction=v=>v.faction==="pillager" ? "pillager" : "friendly";
const full=v=>v.completed.length>=MAX_BUILDINGS;
const counter=n=>Number.isSafeInteger(n) && n>=0;
function counters(map){if(!map || typeof map!=="object" || Array.isArray(map) || Object.keys(map).length>MAX_VILLAGES || Object.entries(map).some(([id,n])=>!/^[-\d]+_[-\d]+$/.test(id) || !counter(n)))throw new Error("Invalid supply counters");}
export function validateSupply(r){
 if(!r || r.version!==1 || typeof r.id!=="string" || !/^[-\d]+_[-\d]+$/.test(r.id) || r.target!==null && (typeof r.target!=="string" || r.target===r.id || !/^[-\d]+_[-\d]+$/.test(r.target)) || r.road!==null && typeof r.road!=="string" || !counter(r.lastTick) || !counter(r.bank) || r.bank>AUTONOMY.maxAway || ![0,1].includes(r.fraction))throw new Error("Invalid supply record");
 if(r.target===null ? r.road!==null : r.road!==roadId(r.id,r.target))throw new Error("Mismatched supply route");
 if(r.shipment!==undefined && r.shipment!==null && (!r.shipment || typeof r.shipment.id!=="string" || !/^[a-z0-9_-]{1,100}$/.test(r.shipment.id) || !counter(r.shipment.amount) || r.shipment.amount>CARAVAN.maxShipment || typeof r.shipment.target!=="string" || !Array.isArray(r.shipment.legs) || !r.shipment.legs.length || r.shipment.legs.length>MAX_VILLAGES || !counter(r.shipment.now)))throw new Error("Invalid caravan shipment");
 if(r.shipmentCounter!==undefined && !counter(r.shipmentCounter))throw new Error("Invalid shipment counter");
 if(r.retiredShipment!==undefined && r.retiredShipment!==null && (typeof r.retiredShipment!=="string" || !/^[a-z0-9_-]{1,100}$/.test(r.retiredShipment)))throw new Error("Invalid retired shipment");
 counters(r.grants);counters(r.forwardReceived);return r;
}
// An outbox debit and its cumulative grant are one native property write. The
// recipient saves its receipt alongside construction credit in its own record.
export function createNetworks({world,getVillages,roads,transport}) {
 const records=new Map();let disabled=false;
 const put=r=>{validateSupply(r);world.setDynamicProperty(PREFIX+r.id,JSON.stringify(r));records.set(r.id,r);return r;};
 function init(){roads.init();try{for(const id of world.getDynamicPropertyIds().filter(k=>k.startsWith(PREFIX))){const r=validateSupply(JSON.parse(world.getDynamicProperty(id)));if(id!==PREFIX+r.id || records.size>=MAX_VILLAGES)throw new Error("Invalid supply key/count");records.set(r.id,r);}}catch(e){disabled=true;console.error("[Living Villages] Supply data paused: "+e);}}
 const acknowledged=(v,origin)=>Math.max(v.autonomy?.supportReceived?.[origin] ?? 0,records.get(v.id)?.forwardReceived[origin] ?? 0);
 function getSupport(v){if(disabled || roads.isDisabled() || !active(v) || full(v))return [];return [...records.values()].map(r=>({origin:r.id,total:r.grants[v.id] ?? 0})).filter(g=>g.total>acknowledged(v,g.origin));}
 function destination(r,byId,withLegs=false){const seen=new Set([r.id]),legs=[];let link=r;
  while(link?.target){const target=byId.get(link.target);if(!active(target) || faction(target)!==faction(byId.get(r.id)) || seen.has(target.id))return;seen.add(target.id);
   const road=roads.get(link.road);if(!road?.ready || road.dirty || road.pending)return;
   legs.push(link.road);if(!full(target))return withLegs ? {target,legs} : target;link=records.get(target.id);
  }
 }
 function tick(now){if(disabled || roads.isDisabled())return [];if(!counter(now))throw new Error("Invalid supply time");const villages=getVillages() ?? [],byId=new Map(villages.map(v=>[v.id,v])),needed=[];
  for(const v of villages.filter(v=>active(v) && full(v))){let r=records.get(v.id);
   if(!r)r=put({version:1,id:v.id,target:null,road:null,lastTick:now,bank:0,fraction:0,grants:{},forwardReceived:{}});
   let target=byId.get(r.target);
   if(!target || target.defeated || faction(target)!==faction(v)) {
    target=villages.filter(t=>t.id!==v.id && active(t) && !full(t) && faction(t)===faction(v)).sort((a,b)=>distance2(v.center,a.center)-distance2(v.center,b.center) || a.id.localeCompare(b.id))[0];
    if(target){const road=roads.ensure(v,target,now);if(road)r=put({...r,target:target.id,road:road.id});}
   }
   const elapsed=now>=r.lastTick ? Math.min(AUTONOMY.maxAway,now-r.lastTick) : 0,total=elapsed+r.fraction;
   r=put({...r,lastTick:now,bank:Math.min(AUTONOMY.maxAway,r.bank+Math.floor(total/2)),fraction:total%2});
   if(active(target))needed.push(r.road);
  }
  // Paused donors advance their checkpoint, without accumulating paused time.
  for(const r of records.values())if(!active(byId.get(r.id)))put({...r,lastTick:now});
  for(const v of villages.filter(v=>active(v) && full(v))){let r=records.get(v.id);if(!r)continue;
   for(const source of records.values()){const ack=acknowledged(v,source.id),due=(source.grants[v.id] ?? 0)-ack,n=Math.min(Math.max(0,due),AUTONOMY.maxAway-r.bank);if(n)r=put({...r,bank:r.bank+n,forwardReceived:{...r.forwardReceived,[source.id]:ack+n}});}
   if(transport){
    if(r.retiredShipment){transport.ack(r.retiredShipment);r=put({...r,retiredShipment:null});}
    if(r.shipment){const status=transport.status(r.shipment.id);if((status==="delivered" || status==="lost") && transport.canAck(r.shipment.id)) {const id=r.shipment.id;r=put({...r,shipment:null,retiredShipment:id});transport.ack(id);r=put({...r,retiredShipment:null});}
     else transport.request({...r.shipment,origin:r.id,supply:true});
     continue;
    }
    const route=destination(r,byId,true);if(!route || r.bank<CARAVAN.shipmentMinimum || !transport.canDispatch(route.legs[0],now))continue;
    const sequence=(r.shipmentCounter ?? 0)+1,amount=Math.min(r.bank,CARAVAN.maxShipment),shipment={id:`s_${r.id}_${sequence}`,target:route.target.id,legs:route.legs,amount,now};
    // Reserve the source's production before any physical cargo can be minted.
    r=put({...r,bank:r.bank-amount,shipmentCounter:sequence,shipment});transport.request({...shipment,origin:r.id,supply:true});continue;
   }
   const to=destination(r,byId);if(!to || !r.bank)continue;
   const total=r.grants[to.id] ?? 0,pending=Math.max(0,total-acknowledged(to,r.id)),n=Math.min(r.bank,AUTONOMY.maxAway-pending,Number.MAX_SAFE_INTEGER-total);
   if(n>0)put({...r,bank:r.bank-n,grants:{...r.grants,[to.id]:total+n}});
  }
  return needed.filter(Boolean);
 }
 function describe(v){if(disabled || roads.isDisabled())return "Roads and supplies paused: inspect the content log and saved network data.";
  const r=records.get(v.id),villages=getVillages() ?? [],byId=new Map(villages.map(v=>[v.id,v]));
  const incoming=[...records.values()].filter(s=>(s.grants[v.id] ?? 0)>0).map(s=>`${byId.get(s.id)?.name ?? s.id}: ${Math.floor(Math.max(0,s.grants[v.id]-acknowledged(v,s.id))/1200)} min awaiting builder credit`);
  const route=r?.target ? `${byId.get(r.target)?.name ?? r.target}\n${roads.status(r.road) ?? (roads.get(r.road)?.ready ? "Road connected" : "Road planned; waiting for safe, loaded terrain")}\nSupporting: ${destination(r,byId)?.name ?? "waiting for a complete route to a growing settlement"}` : full(v) ? "Waiting for a discovered, unfinished settlement of the same faction." : `Unlocks at ${MAX_BUILDINGS} completed additions (${v.completed.length}/${MAX_BUILDINGS}).`;
  return `${route}${transport ? "\n\nPhysical caravans carry new supplies. They wait for loaded roads, crews and storage, and lost shipments do not reach their destination.\n"+transport.describe() : ""}\n\n${incoming.join("\n") || "No incoming supplies yet."}\n\nFull settlements produce support at half the normal autonomous rate. Supplies fund builder requests; player chests are untouched. Finished recipients extend the route onward. Pausing autonomous growth pauses participation. Roads wait for loaded terrain; legacy connected routes can send saved credit while players explore elsewhere.`;
 }
 return {init,tick,getSupport,describe,records:()=>[...records.values()],acknowledged,isDisabled:()=>disabled};
}
