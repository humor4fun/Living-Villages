// Engine-independent rules. All progress belongs to the world, never a player.
export const SCHEMA = 1;
export const MAX_VILLAGES = 24;
export const PROJECTS = [
  { id: "cottage", name: "Family cottage", needs: { "minecraft:oak_log": 24, "minecraft:cobblestone": 32 }, residents: 2 },
  { id: "market", name: "Market stalls", needs: { "minecraft:oak_log": 20, "minecraft:white_wool": 12 }, residents: 1 },
  { id: "inn", name: "Village inn", needs: { "minecraft:oak_log": 48, "minecraft:cobblestone": 64, "minecraft:white_wool": 16 }, residents: 2 }
];
export const STAGES = ["Hamlet", "Growing village", "Established village", "Thriving village"];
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
    lastVisitorDay: -1, pending: null, blocked: false };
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
    const amount = Math.min(stack.amount, remaining[stack.typeId] ?? 0);
    if (amount > 0) { result.push({slot, typeId: stack.typeId, amount}); remaining[stack.typeId] -= amount; }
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
        typeof v.blocked !== "boolean" || v.pending !== null) {
      // Interrupted builds must be inspected rather than automatically repeated.
      throw new Error("Invalid or interrupted village save; inspect before continuing");
    }
    ids.add(v.id);
  }
  return state;
}
