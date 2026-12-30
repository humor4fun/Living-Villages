import {validateGarden} from './gardener.js';
import {validateExplorerSurvey} from './explorer-evidence.js';
import {validateCropPlan} from './farmer-plan.js';
import {validateStockRules} from "./storekeeper.js";
import {JOBS} from "./jobs.js";
import {WORKER,CROP,LIVESTOCK} from "./worker-catalog.js";
import {validatePalette} from "./palettes.js";
import {decodeTreeJob} from "./trees.js";
import {validateInfrastructure} from './infrastructure.js';
const fail=()=>{throw Error("Invalid workforce save; saved contents preserved");};
const text=s=>typeof s==="string"&&s.length>0&&s.length<=200;
const integer=(n,max=0x7fffffff)=>Number.isSafeInteger(n)&&n>=0&&n<=max;
export const workerPosition=p=>!!p&&[p.x,p.y,p.z].every(Number.isInteger)&&Math.abs(p.x)<=30000000&&Math.abs(p.z)<=30000000&&p.y>=-64&&p.y<=512;
const coords=p=>Array.isArray(p)&&p.length===3&&workerPosition({x:p[0],y:p[1],z:p[2]});
const address=p=>p&&((text(p.entity)&&Object.keys(p).length===1)||workerPosition(p));
const item=i=>i===null||i&&text(i.typeId)&&integer(i.amount,64)&&i.amount>0&&(i.damage===undefined||integer(i.damage,65535));
const block=b=>b&&text(b.type)&&b.states&&typeof b.states==="object"&&!Array.isArray(b.states)&&Object.values(b.states).every(s=>typeof s==="string"||typeof s==="boolean"||Number.isInteger(s));
export function validateWorker(r){
 if(r?.roadCredit!=null&&(!text(r.roadCredit.route)||typeof r.roadCredit.stamp!=='string'||!r.roadCredit.stamp||r.roadCredit.stamp.length>512))fail();
 if(r?.surveyDelivery&&!text(r.surveyDelivery.trail))fail();
 if(r?.surveyActive!==undefined&&typeof r.surveyActive!=='boolean')fail();
 if(r?.surveyUpdate){if(!text(r.surveyUpdate.trail))fail();validateExplorerSurvey(r.surveyUpdate.survey);}
 if(r?.garden)validateGarden(r.garden);
 if(r?.cropPlan)validateCropPlan(r.cropPlan);
 if(r?.farmOwner!==undefined&&!text(r.farmOwner)||r?.farmReceipt!==undefined&&!integer(r.farmReceipt))fail();
 if(!r||r.version!==1||!text(r.id)||!text(r.village)||!Object.hasOwn(JOBS,r.role)||r.index!==undefined&&!integer(r.index,128)||r.store!=null&&!workerPosition(r.store))fail();
 for(const k of ["expeditions","search","nextBreed","roadTurn","attackCursor"])if(r[k]!==undefined&&!integer(r[k]))fail();
 if(r.crop!==undefined&&!CROP[r.crop]||r.animal!==undefined&&!LIVESTOCK[r.animal]||r.pattern!==undefined&&!["branch","gallery","straight"].includes(r.pattern))fail();
 if(r.nav&&(!r.nav.at||![r.nav.at.x,r.nav.at.y,r.nav.at.z].every(Number.isFinite)||!text(r.nav.target)||!integer(r.nav.since)))fail();
 if(r.pending){const p=r.pending;if(p.nativeFarmer&&(!text(p.nativeFarmer.owner)||!integer(p.nativeFarmer.sequence)||p.nativeFarmer.sequence<1))fail();if(p.conservative!==undefined&&(p.conservative!==true||p.applying!==true))fail();if(!Array.isArray(p.slots)||p.slots.length>128||!Array.isArray(p.blocks)||p.blocks.length>(p.nativeFarmer&&r.role==="lumberjack"&&r.task?.kind==="tree"&&r.task.assigned===true?80:16)||!p.next||typeof p.next!=="object"||["id","role","village","version","pending"].some(k=>Object.hasOwn(p.next,k)))fail();
  if(p.blocks.length>16){
   const entries=decodeTreeJob(r.task.tree);
   if(entries.length!==p.blocks.length||p.next.task!==null||!p.next.timberDelivery||!p.next.renewal)fail();
   for(let n=0;n<entries.length;n++){
    const expected=entries[n],actual=p.blocks[n];
    if(!actual?.at||actual.before?.type!==expected.typeId||
       JSON.stringify(actual.before.states)!==JSON.stringify(expected.states)||
       ["x","y","z"].some(axis=>actual.at[axis]!==expected.location[axis]))fail();
   }
  }
  const seen=new Set();for(const c of p.slots){if(!address(c.at)||!integer(c.slot,255)||!item(c.before)||!item(c.after))fail();const key=JSON.stringify(c.at)+":"+c.slot;if(seen.has(key))fail();seen.add(key);}
  for(const e of p.blocks)if(!workerPosition(e.at)||!block(e.before)||!block(e.after))fail();validateWorker({...r,...p.next,pending:null});
 }
 if(r.task?.kind==="tree"&&r.task.assigned!==undefined&&(r.role!=="lumberjack"||r.task.assigned!==true||r.task.cursor!==0||decodeTreeJob(r.task.tree).length>80))fail();
 if(r.timberDelivery!=null&&(!Array.isArray(r.timberDelivery)||r.timberDelivery.length>27||!r.timberDelivery.every(text)))fail();
 if(r.renewal!=null&&(!workerPosition(r.renewal.root)||!["oak","birch","spruce","jungle","acacia","cherry"].includes(r.renewal.species)))fail();
 const t=r.task;if(t){if(!["farm","mine","forest","tree","explore","quarry"].includes(t.kind))fail();if(["farm","mine","forest","quarry"].includes(t.kind)&&(!workerPosition(t.site)||!integer(t.cursor)))fail();
  if(t.kind==="farm"&&(t.draining!==undefined&&typeof t.draining!=="boolean"||!CROP[t.crop]||typeof t.irrigated!=="boolean"||t.cursor>23))fail();
  if(t.kind==="mine"&&(!Array.isArray(t.path)||t.path.length>128||t.path.some(p=>!coords(p))||t.cursor>t.path.length||!Number.isInteger(t.lit)||t.lit< -1||t.lit>t.path.length))fail();
  if(t.kind==="mine"&&(t.excavation!==undefined&&(!text(t.excavation)||t.path.length!==1||t.path[0][0]!==t.site.x+1||t.path[0][1]!==t.site.y||t.path[0][2]!==t.site.z)
   ||t.braced!==undefined&&typeof t.braced!=='boolean'||t.finding!==undefined&&!text(t.finding)
   ||t.mined!==undefined&&!integer(t.mined,384)||t.ores!==undefined&&!integer(t.ores,t.mined??0)))fail();
  if(t.kind==="tree"&&(!workerPosition(t.root)||!workerPosition(t.stand)||!integer(t.cursor,decodeTreeJob(t.tree).length)||!text(t.species)))fail();
  if(t.kind==="explore"&&!text(t.trail))fail();
 }
 if(r.trailAppend&&(!text(r.trailAppend.id)||!coords(r.trailAppend.point)))fail();
 if(r.signPending&&(!workerPosition(r.signPending.at)||!Array.isArray(r.signPending.lines)||r.signPending.lines.length>4||r.signPending.lines.some(s=>typeof s!=="string"||s.length>100)||!["site","intersection"].includes(r.signPending.kind)))fail();
 if(r.signs&&(!Array.isArray(r.signs)||r.signs.length>128||r.signs.some(s=>!text(s))))fail();
 if(r.birth&&(!LIVESTOCK[r.birth.kind]||!workerPosition(r.birth.at)||!text(r.birth.token)||!["reserved","spawning"].includes(r.birth.phase)||!Array.isArray(r.birth.parents)||r.birth.parents.length!==2||r.birth.parents.some(s=>!text(s))))fail();
 if(r.colony){const c=r.colony;if(!text(c.site)||!text(c.token)||!text(c.wood)||!["forming","travelling","founding"].includes(c.stage)||!integer(c.cursor,WORKER.trailLength)||!Array.isArray(c.members)||c.members.length>4||new Set(c.members).size!==c.members.length||c.members.some(s=>!text(s))||c.depot&&!workerPosition(c.depot))fail();}
 validateInfrastructure(r);return r;
}
export function validateWorkforce(s){if(s?.busyRoads!==undefined&&typeof s.busyRoads!=="boolean")fail();if(s?.stockRules)validateStockRules(s.stockRules);if(s?.upgrades!==undefined&&typeof s.upgrades!=="boolean")fail();if(!s||s.version!==1||!text(s.village)||typeof s.enabled!=="boolean"||typeof s.automatic!=="boolean"||typeof s.quarryLicense!=="boolean"||!Array.isArray(s.public)||s.public.length>8||s.public.some(p=>!workerPosition(p))||s.nextAssignment!==undefined&&!integer(s.nextAssignment))fail();return s;}
export function validateTrail(t){if(!t||t.version!==1||!text(t.id)||!text(t.from)||t.to!==null&&!text(t.to)||!integer(t.direction,3)||!coords(t.goal)||typeof t.complete!=="boolean"||!Array.isArray(t.points)||!t.points.length||t.points.length>WORKER.trailLength||t.points.some(p=>!coords(p))||t.road!==null&&!text(t.road))fail();for(let i=1;i<t.points.length;i++){const a=t.points[i-1],b=t.points[i];if(Math.abs(a[0]-b[0])+Math.abs(a[2]-b[2])!==1||Math.abs(a[1]-b[1])>1)fail();}if(t.survey)validateExplorerSurvey(t.survey,t.points);return t;}
export function validateFoundingSite(s){if(!s||s.version!==1||!text(s.id)||!text(s.from)||!coords(s.at)||!text(s.trail)||typeof s.marked!=="boolean"||s.claimed!==null&&!text(s.claimed)||s.marker&&!workerPosition(s.marker))fail();validatePalette(s.palette);return s;}
