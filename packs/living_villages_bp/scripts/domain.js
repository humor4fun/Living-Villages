// Engine-independent rules. All progress belongs to the world, never a player.
import { blueprint } from "./blueprints.js";
import { contributionCost, resourceForItem } from "./economy.js";
import { validPending, expandSnapshot } from "./journal.js";
export const SCHEMA = 2;
export const MAX_VILLAGES = 24;
export const PROJECTS = [
  { id: "cottage", name: "Family cottage", residents: 2 },
  { id: "market", name: "Market stalls", residents: 1 },
  { id: "inn", name: "Village inn", residents: 2 },
  { id: "enchanter", name: "Enchanter's lodge", residents: 1, special: true }
].map(project=>({...project,needs:contributionCost(blueprint(project.id),project.special)}));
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
    lastVisitorDay: -1, pending: null, blocked: false, builderId: null };
}
export function nextProject(village) { return PROJECTS[village.completed.length]; }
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
    const resource=resourceForItem(stack.typeId);
    const amount = Math.min(stack.amount, remaining[resource] ?? 0);
    if (amount > 0) { result.push({slot, typeId: stack.typeId, resource, amount}); remaining[resource] -= amount; }
  });
  return result;
}
export function visitorDue(village, day, time) {
  return village.initialized && village.completed.length >= 2 && !village.pending &&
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
    state.schema=SCHEMA;
  }
  if (state.schema !== SCHEMA || !Array.isArray(state.villages) || state.villages.length > MAX_VILLAGES) throw new Error("Unsupported village save");
  const ids = new Set();
  for (const v of state.villages) {
    if (typeof v.id !== "string" || ids.has(v.id) || typeof v.name !== "string" ||
        !v.center || ![v.center.x,v.center.y,v.center.z].every(Number.isFinite) ||
        !Array.isArray(v.completed) || v.completed.length > PROJECTS.length ||
        v.completed.some((b,i) => b.id !== PROJECTS[i].id || !b.origin || ![b.origin.x,b.origin.y,b.origin.z].every(Number.isFinite)) ||
        !v.donations || Object.values(v.donations).some(n => !Number.isInteger(n) || n < 0) ||
        !Number.isInteger(v.initialTarget) || v.initialTarget < 0 || v.initialTarget > 2 ||
        typeof v.initialized !== "boolean" || !Number.isInteger(v.lastVisitorDay) ||
        typeof v.blocked !== "boolean" || (v.builderId!==null && typeof v.builderId!=="string") || !validPending(v,nextProject(v)?.id)) {
      throw new Error("Invalid or interrupted village save; inspect before continuing");
    }
    if(v.pending && v.pending.phase!=="walking") expandSnapshot(v.pending.terrain,blueprint(v.pending.id).blocks.length);
    ids.add(v.id);
  }
  return state;
}
export function remainingCredit(village,project=nextProject(village)) {
  return Object.fromEntries(Object.entries(village.donations).map(([id,n])=>[id,Math.max(0,n-(project.needs[id] ?? 0))]).filter(([,n])=>n>0));
}
