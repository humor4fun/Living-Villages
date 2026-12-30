import {validateMoatClaim} from "./moat-claims.js";
import {constructionRequest} from './clerk-sources.js';
import {EXTERIOR_VERSION} from "./architectural-details.js";
import {validateClearing} from './construction-clearing.js';
import {paletteForFaction} from "./pillager-style.js";
import {validateFaction} from "./factions.js";
import {validateAutonomy} from "./autonomy.js";
// Engine-independent rules. All progress belongs to the world, never a player.
import { blueprint, VARIANTS, DEFAULT_VARIANT,CATALOG_VARIANTS } from "./blueprints.js";
import { contributionCost, resourceForItem,planSupplies } from "./economy.js";
import { validPending, expandSnapshot } from "./journal.js";
import { validateResidents } from "./housing.js";
import {validatePalette} from "./palettes.js";
import {newReinforcement,validateReinforcement} from "./reinforcement.js";
import {NEW_TYPES,DESIGN_LABELS} from "./architecture-catalog.js";
import {designMetadata} from "./design-metadata.js";
import {POPULATION} from "./jobs.js";
import {validateBuildingIdentity} from "./building-info.js";
export const SCHEMA = 6;
export const MAX_VILLAGES = 24;
export const MAX_BUILDINGS = 64;
export const PROJECTS = [
  { id: "cottage", name: "Family cottage", residents: 2 },
  { id: "market", name: "Market stalls", residents: 1 },
  { id: "inn", name: "Village inn", residents: 2 },
  { id: "enchanter", name: "Enchanter's lodge", residents: 1, special: true },
  { id: "trader", name: "Trader", residents: 1 },
  { id: "blacksmith", name: "Blacksmith", residents: 1 },
  { id: "repair", name: "Repair shop", residents: 1 },
  { id: "fletcher", name: "Fletcher", residents: 1 },
  { id: "tailor", name: "Tailor", residents: 1 },
  { id: "well", name: "Village well", residents: 0 },
  { id: "guard_station", name: "Guard station", residents: 0 },
  { id: "lookout", name: "Lookout tower", residents: 0 },
  { id: "wall", name: "Defensive wall", residents: 0 },
  { id: "armory", name: "Armory", residents: 1 },
  { id: "town_square", name: "Town square", residents: 0 },
  ...Object.entries(NEW_TYPES).map(([id,name])=>({id,name,residents:0}))
].map(project=>({...project,variant:CATALOG_VARIANTS[project.id][0],variants:CATALOG_VARIANTS[project.id],needs:contributionCost(designMetadata(project.id,CATALOG_VARIANTS[project.id][0],null,0,1),project.special)}));
const DESIGN_NAMES={legacy:"Original",longhouse:"Longhouse",row:"Stall row",courtyard:"Dining inn",study:"Standalone study",stall:"Market stall",store:"Standalone store",shop_home:"Store with home",forge:"Standalone forge",forge_home:"Forge with home",workshop:"Standalone workshop",workshop_home:"Workshop with home",open:"Open well",covered:"Covered well",post:"Watch post",barracks:"Barracks",timber:"Timber tower",stone:"Stone battlements",palisade:"Timber palisade",gatehouse:"Gatehouse",compound:"Walled courtyard",storehouse:"Equipment store",reinforced:"Reinforced armory",bell:"Bell square",fountain:"Fountain square"};
export function buildingKey(b) {return `${b.id}:${b.variant ?? DEFAULT_VARIANT[b.id]}`;}
export function projectFor(id,variant=DEFAULT_VARIANT[id],palette=null,layoutSeed=0,decorVersion=0) {
  const definition=PROJECTS.find(p=>p.id===id);
  if(!definition || !VARIANTS[id].includes(variant)) throw new Error(`Unknown project ${id}:${variant}`);
  const plan=designMetadata(id,variant,palette,layoutSeed,decorVersion);
  const special=definition.special || (id==="armory" && variant==="reinforced");
  return {...definition,variant,palette,layoutSeed,decorVersion,special,floors:plan.floors,rooms:plan.roomCount,roomDesigns:plan.roomDesigns ?? [],suites:plan.suites ?? [],exits:plan.exits ?? [],terrainMode:plan.terrainMode,designName:DESIGN_LABELS[variant] ?? (id==="lookout" && variant==="stone" ? "Stone tower" : DESIGN_NAMES[variant]),needs:contributionCost(plan,special),beds:plan.beds.length,workplaces:plan.workplaces.length};
}
export function availableProjects(village) {
  if(village.completed.length>=MAX_BUILDINGS || village.pending) return [];
  const built=new Set(village.completed.map(buildingKey));
  return PROJECTS.flatMap(p=>p.variants.map(variant=>projectFor(p.id,variant,paletteForFaction(village.palette,village.faction),0,EXTERIOR_VERSION))).filter(p=>!built.has(buildingKey(p)));
}
export function chooseProject(village,id,variant) {
  const project=availableProjects(village).find(p=>p.id===id && p.variant===variant);
  if(!project) return false;
  if(village.project?.id===id && village.project?.variant===variant && village.project?.decorVersion===EXTERIOR_VERSION)return true;
  try{const old=constructionRequest(village);if(old){village.clerkConstructionLast={...old,state:'cancelled',reason:'Player or planner replaced this saved request before construction'};village.clerkConstruction.closed=true;}}catch{/* Advisory identities never gate project selection. */}
  village.project={id,variant,palette:paletteForFaction(village.palette,village.faction) ?? null,layoutSeed:Math.floor(Math.random()*0x100000000),decorVersion:EXTERIOR_VERSION};village.blocked=false;
  return true;
}
export const STAGES = ["Hamlet", "Growing village", "Established village", "Thriving village"];
export function stage(village) { return STAGES[Math.min(village.completed.length,STAGES.length-1)]; }
export function hash(text) {
  let h = 2166136261;
  for (const ch of text) h = Math.imul(h ^ ch.charCodeAt(0), 16777619);
  return h >>> 0;
}
export function distance2(a, b) { return (a.x-b.x)**2 + (a.z-b.z)**2; }
export function closestVillage(villages, at, radius = 96) {
  return villages.filter(v => distance2(v.center, at) <= radius**2)
    .sort((a,b) => distance2(a.center, at)-distance2(b.center, at))[0];
}
export function createVillage(center) {
  const id = `${Math.floor(center.x)}_${Math.floor(center.z)}`;
  const seed = hash(id);
  const first = ["Oak", "Moss", "Sun", "Willow", "Amber", "Fern"];
  const last = ["brook", "field", "haven", "meadow", "vale", "ridge"];
  return { id, name: first[seed % first.length] + last[Math.floor(seed / 6) % last.length],
    center: {x: Math.floor(center.x), y: Math.floor(center.y), z: Math.floor(center.z)},
    completed: [], donations: {}, initialTarget: seed % 3, initialized: false,
    lastVisitorDay: -1, pending: null, blocked: false, builderId: null, project:null, residents:[],palette:null,groundTypes:[] };
}
export function nextProject(village) {
  if(village.completed.length>=MAX_BUILDINGS) return undefined;
  if(village.project)return {...projectFor(village.project.id,village.project.variant,village.pending ? village.pending.palette : village.project.palette,village.project.layoutSeed ?? 0,village.project.decorVersion ?? 0),site:village.project.site,...(village.project.moatControlsVersion===undefined?{}:{moatControlsVersion:village.project.moatControlsVersion})};
  if(!village.initialized&&village.founding){const p=village.founding.queue[village.completed.length];if(p)return projectFor(p.id,p.variant,paletteForFaction(village.palette,village.faction),0,EXTERIOR_VERSION);}
  const definition=PROJECTS.find(p=>!village.completed.some(b=>b.id===p.id));
  return definition ? projectFor(definition.id,definition.variant,paletteForFaction(village.palette,village.faction),0,1) : undefined;
}
export function ready(village) {
  const project = nextProject(village);
  return !!project && Object.entries(project.needs).every(([id, n]) => (village.donations[id] ?? 0) >= n);
}
// Returns a slot-level plan, without mutating either inventory or progress.
// Named/enchanted stacks are deliberately excluded to avoid consuming keepsakes.
export function donationPlan(village, stacks) {
  const project = nextProject(village);
  if (!project) return [];
  return planSupplies(project.needs,village.donations,stacks);
}
export function visitorDue(village, day, time) {
  return village.initialized && village.completed.some(b=>b.id==="market" || b.id==="trader") && !village.pending &&
    day > village.lastVisitorDay && time >= 1000 && time < 11000;
}
export function parseState(raw) {
  if (raw === undefined) return {schema: SCHEMA, villages: []};
  const state = JSON.parse(raw);
  if(state.schema===1 && Array.isArray(state.villages)) {
    // Keep old contributions, including any amount over the new cheaper goal.
    // Carry that village credit into later projects instead of discarding it.
    for(const v of state.villages) {
      const credit={};
      for(const [id,n] of Object.entries(v.donations ?? {})) {
        const resource=resourceForItem(id);
        credit[resource]=(credit[resource] ?? 0)+n;
      }
      v.donations=credit;
      v.builderId=null;
    }
    state.schema=2;
  }
  if(state.schema===2 && Array.isArray(state.villages)) {
    for(const v of state.villages) {
      v.project=null;v.residents=[];
      for(const b of v.completed ?? []) b.variant=DEFAULT_VARIANT[b.id];
      if(v.pending) v.pending.variant=DEFAULT_VARIANT[v.pending.id];
    }
    state.schema=3;
  }
  if(state.schema===3 && Array.isArray(state.villages)) {
    for(const v of state.villages) {
      v.palette=null;v.groundTypes=[];
      for(const building of v.completed)building.palette=null;
      if(v.project)v.project.palette=null;
      if(v.pending)v.pending.palette=null;
    }
    state.schema=4;
  }
  if(state.schema===4 && Array.isArray(state.villages)) {
    for(const v of state.villages)for(const building of v.completed ?? [])building.reinforcement=newReinforcement();
    state.schema=5;
  }
  if(state.schema===5 && Array.isArray(state.villages)) {
    for(const v of state.villages) {
      if(!v.project && v.completed.length<MAX_BUILDINGS) {
        const old=PROJECTS.slice(0,15).find(p=>!v.completed.some(b=>b.id===p.id));
        if(old)v.project={id:old.id,variant:DEFAULT_VARIANT[old.id],palette:v.palette ?? null};
      }
      for(const b of [...v.completed,v.project,v.pending].filter(Boolean)){b.layoutSeed=0;b.decorVersion=0;}
    }
    state.schema=SCHEMA;
  }
  if (state.schema !== SCHEMA || !Array.isArray(state.villages) || state.villages.length > MAX_VILLAGES) throw new Error("Unsupported village save");
  const ids = new Set(),buildingNames=new Set();
  for (const v of state.villages) {
    if (typeof v.id !== "string" || ids.has(v.id) || typeof v.name !== "string" ||
        !v.center || ![v.center.x,v.center.y,v.center.z].every(Number.isFinite) ||
        !Array.isArray(v.completed) || v.completed.length > MAX_BUILDINGS ||
        v.completed.some(b => !VARIANTS[b.id]?.includes(b.variant ?? DEFAULT_VARIANT[b.id]) || !b.origin || ![b.origin.x,b.origin.y,b.origin.z].every(Number.isInteger)) ||
        new Set(v.completed.map(buildingKey)).size!==v.completed.length ||
        !Array.isArray(v.residents) || v.residents.length>POPULATION.max ||
        !v.donations || Object.values(v.donations).some(n => !Number.isInteger(n) || n < 0) ||
        !Number.isInteger(v.initialTarget) || v.initialTarget < 0 || v.initialTarget > (v.founding?3:2) ||
        typeof v.initialized !== "boolean" || !Number.isInteger(v.lastVisitorDay) ||
        typeof v.blocked !== "boolean" || (v.builderId!==null && typeof v.builderId!=="string") || !validPending(v,nextProject(v)?.id)) {
      throw new Error("Invalid or interrupted village save; inspect before continuing");
    }
    for(const record of [...v.completed,v.project,v.pending].filter(Boolean)){
      if(record.moatControlsVersion!==undefined&&![0,1].includes(record.moatControlsVersion))throw Error('Unsupported moat commission version; preserve village save');
    }
    if(v.workforceEnabled!==undefined&&typeof v.workforceEnabled!=="boolean")throw Error("Invalid workforce flag");
    if(v.founding&&(v.founding.version!==1||typeof v.founding.token!=="string"||v.founding.token.length>200||typeof v.founding.from!=="string"||!Array.isArray(v.founding.queue)||v.founding.queue.length!==3||JSON.stringify(v.founding.queue)!==JSON.stringify([{id:"cottage",variant:"parlor"},{id:"cottage",variant:"gable"},{id:"market",variant:"row"}])))throw Error("Invalid founding plan");
    if(v.project && (!VARIANTS[v.project.id]?.includes(v.project.variant) || v.completed.some(b=>buildingKey(b)===buildingKey(v.project)))) throw new Error("Invalid selected project");
    if(v.caravanReceived!==undefined && (!v.caravanReceived || typeof v.caravanReceived!=="object" || Array.isArray(v.caravanReceived) || Object.keys(v.caravanReceived).length>276 || Object.entries(v.caravanReceived).some(([id,n])=>!/^[-a-z0-9_]{1,100}$/.test(id) || !Number.isSafeInteger(n) || n<1)))throw new Error("Invalid caravan resource receipts");
    if(v.populationLimit!==undefined && !POPULATION.targets.includes(v.populationLimit))throw new Error("Invalid population limit");
    if(v.lastResidentArrival!==undefined && (!Number.isSafeInteger(v.lastResidentArrival) || v.lastResidentArrival<0))throw new Error("Invalid resident arrival time");
    validateFaction(v);
    validateAutonomy(v.autonomy);
    validateResidents(v.completed,v.residents);
    v.completed.forEach(validateReinforcement);
    for(const b of v.completed)if(b.moatClaim){validateMoatClaim(b.moatClaim);if(["x","y","z"].some(k=>b.origin[k]!==b.moatClaim.origin[k]))throw new Error("Moat claim origin mismatch");}
    v.completed.forEach(b=>validateBuildingIdentity(b,buildingNames));
    for(const b of [...v.completed,v.project,v.pending].filter(Boolean))if(b.layoutSeed!==undefined && (!Number.isInteger(b.layoutSeed) || b.layoutSeed<0 || b.layoutSeed>0xffffffff))throw new Error("Invalid layout seed");
    for(const item of [v,...v.completed,v.project,v.pending].filter(Boolean))if(item.palette)validatePalette(item.palette);
    for(const b of [...v.completed,v.project,v.pending].filter(Boolean))if(b.palette?.source && (b.origin || b.site)) {
      const a=b.origin ?? b.site,p=b.palette.source.at,m=designMetadata(b.id,b.variant,null,b.layoutSeed ?? 0,b.decorVersion ?? 0);
      if(p.x<a.x || p.x>=a.x+m.width || p.y<a.y || p.y>=a.y+m.height || p.z<a.z || p.z>=a.z+m.depth)throw new Error("Source biome point is outside building footprint");
    }
    if(!Array.isArray(v.groundTypes) || v.groundTypes.some(id=>typeof id!=="string" || id.length>160))throw new Error("Invalid local ground types");
    for(const b of [...v.completed,v.project,v.pending].filter(Boolean))if(b.decorVersion!==undefined && ![0,1,2,3].includes(b.decorVersion))throw new Error("Invalid decoration version");
    for(const b of v.completed)if(b.stocked!==undefined && (!Array.isArray(b.stocked) || b.stocked.length>100 || new Set(b.stocked).size!==b.stocked.length || b.stocked.some(id=>typeof id!=="string" || !/^\d+_\d+_\d+$/.test(id))))throw new Error("Invalid stocked chest record");
    if(v.project?.site && ![v.project.site.x,v.project.site.y,v.project.site.z].every(Number.isInteger))throw new Error("Invalid prepared plot");
    if(v.clearing)validateClearing(v.clearing);
    if(v.pending && (v.pending.variant ?? DEFAULT_VARIANT[v.pending.id])!==nextProject(v)?.variant) throw new Error("Invalid pending variant");
    if(v.pending && v.pending.phase!=="walking") expandSnapshot(v.pending.terrain,designMetadata(v.pending.id,v.pending.variant,v.pending.palette,v.pending.layoutSeed ?? 0,v.pending.decorVersion ?? 0).cellCount);
    ids.add(v.id);
  }
  return state;
}
export function remainingCredit(village,project=nextProject(village)) {
  return Object.fromEntries(Object.entries(village.donations).map(([id,n])=>[id,Math.max(0,n-(project.needs[id] ?? 0))]).filter(([,n])=>n>0));
}
