import {availableProjects,chooseProject,nextProject,buildingKey,hash,ready,MAX_BUILDINGS,MAX_VILLAGES} from "./domain.js";
import {MEGAS} from "./mega-catalog.js";
import {housingSlots} from "./housing.js";
export const AUTONOMY={pulse:1200,normalMinimum:24000,megaMinimum:144000,retry:6000,maxDelta:200,maxAway:576000,catchUpMinimum:1200};
const rates={logs:4,"minecraft:cobblestone":8,wool:2,"minecraft:sand":4};
export function autonomousChoice(v) {
  const options=availableProjects(v);if(!options.length)return;
  const beds=housingSlots(v.completed).length;
  const score=p=>Object.values(p.needs).reduce((a,b)=>a+b,0)/Math.max(1,p.beds);
  if(beds<v.residents.length+4) {
    const houses=options.filter(p=>p.beds>=2 && !MEGAS[p.id]).sort((a,b)=>score(a)-score(b));
    if(houses.length)return houses[0];
  }
  if(v.completed.length%4===2) {
    const monuments=options.filter(p=>MEGAS[p.id]);if(monuments.length)return monuments[hash(v.id+":"+v.completed.length)%monuments.length];
  }
  const jobs=options.filter(p=>p.workplaces && !MEGAS[p.id] && !v.completed.some(b=>b.id===p.id));
  if(jobs.length)return jobs[hash(v.id+":"+v.completed.length)%jobs.length];
  const ordinary=options.filter(p=>!MEGAS[p.id]);return ordinary[hash(v.id+":"+v.completed.length)%ordinary.length] ?? options[0];
}
const newProgress=()=>({enabled:true,key:"",elapsed:0,pulse:0,blockedTicks:0});
// Consume exactly the time required to fund this commission. Excess away time
// stays in the ledger for subsequent projects after a physical completion.
function produce(v,p,ticks,away) {
  const a=v.autonomy,minimum=MEGAS[p.id] ? AUTONOMY.megaMinimum : AUTONOMY.normalMinimum;
  let used=0;
  while(ticks>0 && !ready(v)) {
    const n=Math.min(ticks,AUTONOMY.pulse-a.pulse);ticks-=n;used+=n;
    a.elapsed=Math.min(minimum,a.elapsed+n);a.pulse+=n;
    if(away)a.returnWork=Math.min(AUTONOMY.maxAway,(a.returnWork ?? 0)+n);
    if(a.pulse<AUTONOMY.pulse)continue;
    a.pulse=0;a.cycle=((a.cycle ?? 0)+1)%10;
    const funded={...v.donations};
    for(const [id,need] of Object.entries(p.needs)) {
      const rate=rates[id] ?? (a.cycle===0 ? 1 : 0);
      funded[id]=Math.max(v.donations[id] ?? 0,Math.min(need,(v.donations[id] ?? 0)+rate));
    }
    // Players can supply this final unit to accelerate the local timetable.
    if(a.elapsed<minimum && Object.entries(p.needs).every(([id,need])=>funded[id]>=need)) {
      const last=Object.entries(p.needs).find(([id,need])=>(v.donations[id] ?? 0)<need);
      if(last)funded[last[0]]=last[1]-1;
    }
    v.donations=funded;
  }
  return used;
}
export function createAutonomy({save,getSupport=()=>[]}) {
  const catchUpDue=v=>v.autonomy?.enabled!==false && !v.defeated && !v.pending && !v.blocked && (v.autonomy?.returnWork ?? 0)>=AUTONOMY.catchUpMinimum && ready(v) && v.autonomy.key===buildingKey(nextProject(v));
  function step(v,now,{away=false,suspended=false}={}) {
    if(!Number.isSafeInteger(now) || now<0)throw new Error("Invalid village simulation time");
    const before={autonomy:v.autonomy && {...v.autonomy},project:v.project,donations:{...v.donations},blocked:v.blocked};
    const previous=v.autonomy?.lastTick;
    try {
      const a=v.autonomy ??= newProgress();a.lastTick=now;
      const delta=previous===undefined || now<previous ? 0 : Math.min(AUTONOMY.maxAway,now-previous);
      if(a.enabled===false || v.defeated || !v.initialized || suspended){save();return false;}
      // A large gap includes unloaded time, a world reload or time advancement.
      // Never touch actors, blocks, inventories or POIs from this branch.
      const absent=away || delta>AUTONOMY.maxDelta;
      if(absent && delta)a.awayTicks=Math.min(AUTONOMY.maxAway,(a.awayTicks ?? 0)+delta);
      if(v.completed.length<MAX_BUILDINGS)for(const {origin,total} of getSupport(v)) {
        const receipt=a.supportReceived?.[origin] ?? 0;
        if(!Number.isSafeInteger(total) || total<receipt)throw new Error("Invalid supply grant");
        const amount=Math.min(total-receipt,AUTONOMY.maxAway-(a.awayTicks ?? 0));
        if(amount>0){a.awayTicks=(a.awayTicks ?? 0)+amount;a.supportReceived={...a.supportReceived,[origin]:receipt+amount};}
      }
      if(away || v.pending){save();return delta>0;}
      const live=absent ? 0 : delta;
      if(!live && !(a.awayTicks>0)){save();return false;}
      if(!v.project){const p=Object.values(v.donations).some(n=>n>0) ? nextProject(v) : autonomousChoice(v);if(p)chooseProject(v,p.id,p.variant);}
      const p=nextProject(v);if(!p){a.awayTicks=0;save();return false;}
      const key=buildingKey(p);
      if(a.key!==key){a.key=key;a.elapsed=0;a.pulse=0;a.blockedTicks=0;a.cycle=0;a.returnWork=0;}
      // Ineligible commissions keep their supplies and budget until population
      // recovers. A blocked plot needs actual nearby retry time or player help.
      if(p.megaRequirement && !readyPopulation(v,p)){save();return false;}
      if(v.blocked){a.blockedTicks=Math.min(AUTONOMY.retry,a.blockedTicks+live);if(a.blockedTicks>=AUTONOMY.retry){a.blockedTicks=0;v.blocked=false;}save();return live>0;}
      a.blockedTicks=0;
      if(a.awayTicks>0) {
        a.awayTicks-=produce(v,p,a.awayTicks,true);
        if(ready(v)) {
          const needed=Math.max(0,AUTONOMY.catchUpMinimum-(a.returnWork ?? 0)),n=Math.min(needed,a.awayTicks);
          a.awayTicks-=n;a.returnWork=(a.returnWork ?? 0)+n;
        }
      }
      if(!ready(v))produce(v,p,live,false);
      save();return true;
    } catch(error) {
      if(before.autonomy===undefined)delete v.autonomy;else v.autonomy=before.autonomy;
      v.project=before.project;v.donations=before.donations;v.blocked=before.blocked;
      throw error;
    }
  }
  const completed=(v,now)=>{if(v.autonomy)Object.assign(v.autonomy,{key:"",elapsed:0,pulse:0,cycle:0,blockedTicks:0,returnWork:0,lastTick:now});};
  return {step,catchUpDue,completed};
}
function readyPopulation(v,p){return v.completed.length>=p.megaRequirement.buildings && v.residents.filter(r=>r.home).length>=p.megaRequirement.residents;}
export function validateAutonomy(a) {
  if(a===undefined)return;
  if(a?.supportReceived!==undefined){const r=a.supportReceived;if(!r || typeof r!=="object" || Array.isArray(r) || Object.keys(r).length>MAX_VILLAGES || Object.entries(r).some(([id,n])=>!/^[-\d]+_[-\d]+$/.test(id) || !Number.isSafeInteger(n) || n<0))throw new Error("Invalid village supply receipts");}
  for(const field of ["lastTick","awayTicks","returnWork"])if(a?.[field]!==undefined && (!Number.isSafeInteger(a[field]) || a[field]<0 || field!=="lastTick" && a[field]>AUTONOMY.maxAway))throw new Error("Invalid village away-time ledger");
  if(a?.cycle!==undefined && (!Number.isInteger(a.cycle) || a.cycle<0 || a.cycle>9))throw new Error("Invalid production cycle");
  if(!a || typeof a.enabled!=="boolean" || typeof a.key!=="string" || a.key.length>160 || !Number.isInteger(a.elapsed) || a.elapsed<0 || a.elapsed>AUTONOMY.megaMinimum || !Number.isInteger(a.pulse) || a.pulse<0 || a.pulse>=AUTONOMY.pulse || !Number.isInteger(a.blockedTicks) || a.blockedTicks<0 || a.blockedTicks>AUTONOMY.retry)throw new Error("Invalid village autonomy record");
}
