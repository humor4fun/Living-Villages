import {availableProjects,chooseProject,nextProject,buildingKey,hash} from "./domain.js";
import {MEGAS} from "./mega-catalog.js";
import {housingSlots} from "./housing.js";
export const AUTONOMY={pulse:1200,normalMinimum:24000,megaMinimum:144000,retry:6000,maxDelta:200};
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
export function createAutonomy({save}) {
  const clocks=new Map();
  const pause=v=>clocks.delete(v.id);
  function step(v,now) {
    const previous=clocks.get(v.id);clocks.set(v.id,now);
    if(v.autonomy?.enabled===false || v.defeated || !v.initialized || v.pending)return false;
    const delta=previous===undefined || now<previous || now-previous>AUTONOMY.maxDelta ? 0 : now-previous;
    if(!delta)return false;
    const before={autonomy:v.autonomy && {...v.autonomy},project:v.project,donations:{...v.donations},blocked:v.blocked};
    try {
      const a=v.autonomy ??= {enabled:true,key:"",elapsed:0,pulse:0,blockedTicks:0};
      if(!v.project){const p=Object.values(v.donations).some(n=>n>0) ? nextProject(v) : autonomousChoice(v);if(p)chooseProject(v,p.id,p.variant);}
      const p=nextProject(v);if(!p)return false;
      const key=buildingKey(p);if(a.key!==key){a.key=key;a.elapsed=0;a.pulse=0;a.blockedTicks=0;a.cycle=0;}
      if(v.blocked){a.blockedTicks=Math.min(AUTONOMY.retry,a.blockedTicks+delta);if(a.blockedTicks>=AUTONOMY.retry){a.blockedTicks=0;v.blocked=false;}save();return true;}
      a.blockedTicks=0;a.elapsed=Math.min(MEGAS[p.id] ? AUTONOMY.megaMinimum : AUTONOMY.normalMinimum,a.elapsed+delta);a.pulse+=delta;
      if(a.pulse>=AUTONOMY.pulse) {
        a.pulse-=AUTONOMY.pulse;a.cycle=((a.cycle ?? 0)+1)%10;
        const funded={...v.donations};
        for(const [id,n] of Object.entries(p.needs)) {
          // Rare fittings need ten production pulses. These are abstract local
          // production allowances, not items taken from terrain/player storage.
          const rate=rates[id] ?? (a.cycle===0 ? 1 : 0);
          funded[id]=Math.max(v.donations[id] ?? 0,Math.min(n,(v.donations[id] ?? 0)+rate));
        }
        const minimum=MEGAS[p.id] ? AUTONOMY.megaMinimum : AUTONOMY.normalMinimum;
        // Hold back the last unit until enough local working time passes.
        // Players can deliver that last unit to accelerate any project.
        if(a.elapsed<minimum && Object.entries(p.needs).every(([id,n])=>funded[id]>=n)) {
          const last=Object.entries(p.needs).find(([id,n])=>(v.donations[id] ?? 0)<n);
          if(last)funded[last[0]]=last[1]-1;
        }
        v.donations=funded;
      }
      save();return true;
    } catch(error) {
      if(before.autonomy===undefined)delete v.autonomy;else v.autonomy=before.autonomy;
      v.project=before.project;v.donations=before.donations;v.blocked=before.blocked;clocks.set(v.id,previous);throw error;
    }
  }
  return {step,pause};
}
export function validateAutonomy(a) {
  if(a===undefined)return;
  if(a?.cycle!==undefined && (!Number.isInteger(a.cycle) || a.cycle<0 || a.cycle>9))throw new Error("Invalid production cycle");
  if(!a || typeof a.enabled!=="boolean" || typeof a.key!=="string" || a.key.length>160 || !Number.isInteger(a.elapsed) || a.elapsed<0 || a.elapsed>AUTONOMY.megaMinimum || !Number.isInteger(a.pulse) || a.pulse<0 || a.pulse>=AUTONOMY.pulse || !Number.isInteger(a.blockedTicks) || a.blockedTicks<0 || a.blockedTicks>AUTONOMY.retry)throw new Error("Invalid village autonomy record");
}
