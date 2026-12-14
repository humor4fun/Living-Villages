// Engine-independent rules. All progress belongs to the world, never a player.
import { blueprint, VARIANTS, DEFAULT_VARIANT } from "./blueprints.js";
import { contributionCost, resourceForItem } from "./economy.js";
import { validPending, expandSnapshot } from "./journal.js";
import { validateResidents } from "./housing.js";
import {validatePalette} from "./palettes.js";
export const SCHEMA = 4;
export const MAX_VILLAGES = 24;
export const MAX_BUILDINGS = 16;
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
  { id: "town_square", name: "Town square", residents: 0 }
].map(project=>({...project,variant:DEFAULT_VARIANT[project.id],variants:VARIANTS[project.id],needs:contributionCost(blueprint(project.id),project.special)}));
const DESIGN_NAMES={legacy:"Original",longhouse:"Longhouse",row:"Stall row",courtyard:"Dining inn",study:"Standalone study",stall:"Market stall",store:"Standalone store",shop_home:"Store with home",forge:"Standalone forge",forge_home:"Forge with home",workshop:"Standalone workshop",workshop_home:"Workshop with home",open:"Open well",covered:"Covered well",post:"Watch post",barracks:"Barracks",timber:"Timber tower",stone:"Stone battlements",palisade:"Timber palisade",gatehouse:"Gatehouse",compound:"Walled courtyard",storehouse:"Equipment store",reinforced:"Reinforced armory",bell:"Bell square",fountain:"Fountain square"};
export function buildingKey(b) {return `${b.id}:${b.variant ?? DEFAULT_VARIANT[b.id]}`;}
export function projectFor(id,variant=DEFAULT_VARIANT[id],palette=null) {
  const definition=PROJECTS.find(p=>p.id===id);
  if(!definition || !definition.variants.includes(variant)) throw new Error(`Unknown project ${id}:${variant}`);
  const plan=blueprint(id,variant,palette);
  const special=definition.special || (id==="armory" && variant==="reinforced");
  return {...definition,variant,palette,special,designName:id==="lookout" && variant==="stone" ? "Stone tower" : DESIGN_NAMES[variant],needs:contributionCost(plan,special),beds:plan.beds.length,workplaces:plan.workplaces.length};
}
export function availableProjects(village) {
  if(village.completed.length>=MAX_BUILDINGS || village.pending) return [];
  const built=new Set(village.completed.map(buildingKey));
  return PROJECTS.flatMap(p=>p.variants.map(variant=>projectFor(p.id,variant,village.palette))).filter(p=>!built.has(buildingKey(p)));
}
export function chooseProject(village,id,variant) {
  const project=availableProjects(village).find(p=>p.id===id && p.variant===variant);
  if(!project) return false;
  village.project={id,variant,palette:village.palette ?? null};village.blocked=false;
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
  if(village.project)return {...projectFor(village.project.id,village.project.variant,village.pending ? village.pending.palette : village.project.palette),site:village.project.site};
  const definition=PROJECTS.find(p=>!village.completed.some(b=>b.id===p.id));
  return definition ? projectFor(definition.id,definition.variant,village.palette) : undefined;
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
  const remaining = Object.fromEntries(Object.entries(project.needs).map(([id,n]) => [id, Math.max(0,n-(village.donations[id] ?? 0))]));
  const result = [];
  stacks.forEach((stack, slot) => {
    if (!stack || stack.protected) return;
    const resource=resourceForItem(stack.typeId,stack.tags);
    const amount = Math.min(stack.amount, remaining[resource] ?? 0);
    if (amount > 0) { result.push({slot, typeId: stack.typeId, resource, amount}); remaining[resource] -= amount; }
  });
  return result;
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
    state.schema=SCHEMA;
  }
  if (state.schema !== SCHEMA || !Array.isArray(state.villages) || state.villages.length > MAX_VILLAGES) throw new Error("Unsupported village save");
  const ids = new Set();
  for (const v of state.villages) {
    if (typeof v.id !== "string" || ids.has(v.id) || typeof v.name !== "string" ||
        !v.center || ![v.center.x,v.center.y,v.center.z].every(Number.isFinite) ||
        !Array.isArray(v.completed) || v.completed.length > MAX_BUILDINGS ||
        v.completed.some(b => !VARIANTS[b.id]?.includes(b.variant ?? DEFAULT_VARIANT[b.id]) || !b.origin || ![b.origin.x,b.origin.y,b.origin.z].every(Number.isInteger)) ||
        new Set(v.completed.map(buildingKey)).size!==v.completed.length ||
        !Array.isArray(v.residents) || v.residents.length>64 ||
        !v.donations || Object.values(v.donations).some(n => !Number.isInteger(n) || n < 0) ||
        !Number.isInteger(v.initialTarget) || v.initialTarget < 0 || v.initialTarget > 2 ||
        typeof v.initialized !== "boolean" || !Number.isInteger(v.lastVisitorDay) ||
        typeof v.blocked !== "boolean" || (v.builderId!==null && typeof v.builderId!=="string") || !validPending(v,nextProject(v)?.id)) {
      throw new Error("Invalid or interrupted village save; inspect before continuing");
    }
    if(v.project && (!VARIANTS[v.project.id]?.includes(v.project.variant) || v.completed.some(b=>buildingKey(b)===buildingKey(v.project)))) throw new Error("Invalid selected project");
    validateResidents(v.completed,v.residents);
    for(const item of [v,...v.completed,v.project,v.pending].filter(Boolean))if(item.palette)validatePalette(item.palette);
    if(!Array.isArray(v.groundTypes) || v.groundTypes.some(id=>typeof id!=="string" || id.length>160))throw new Error("Invalid local ground types");
    if(v.project?.site && ![v.project.site.x,v.project.site.y,v.project.site.z].every(Number.isInteger))throw new Error("Invalid prepared plot");
    if(v.pending && (v.pending.variant ?? DEFAULT_VARIANT[v.pending.id])!==nextProject(v)?.variant) throw new Error("Invalid pending variant");
    if(v.pending && v.pending.phase!=="walking") expandSnapshot(v.pending.terrain,blueprint(v.pending.id,v.pending.variant,v.pending.palette).blocks.length);
    ids.add(v.id);
  }
  return state;
}
export function remainingCredit(village,project=nextProject(village)) {
  return Object.fromEntries(Object.entries(village.donations).map(([id,n])=>[id,Math.max(0,n-(project.needs[id] ?? 0))]).filter(([,n])=>n>0));
}
