import {reinforcementInfo} from "./reinforcement.js";

const COLORS=["Amber","Azure","Coral","Gold","Green","Grey","Ivory","Jade","Misty","Ochre","Pearl","Red","Rose","Ruby","Silver","White"];
const TREES=["Ash","Beech","Birch","Cedar","Elm","Fern","Fir","Hazel","Holly","Iris","Ivy","Maple","Moss","Oak","Pine","Reed"];
const ROLES={bakery:"Bakery",granary:"Grain",windmill:"Mill",sawmill:"Saw",greenhouse:"Garden",bathhouse:"Baths",town_hall:"Hall",post_office:"Post",stable:"Stable",observatory:"Stars",market:"Market",inn:"Inn",enchanter:"Lodge",trader:"Store",blacksmith:"Forge",repair:"Works",fletcher:"Bows",tailor:"Cloth",well:"Well",guard_station:"Post",lookout:"Tower",wall:"Wall",armory:"Arms",town_square:"Square",church:"Chapel",cathedral:"Abbey",castle:"Keep",spire:"Spire",apartment:"Flats",school:"School",tavern:"Tavern",restaurant:"Diner",library:"Books",pet_store:"Pets",kennel:"Kennel",doctor:"Clinic",hut:"Hut",shed:"Shed",mini_mansion:"Manor",mansion:"Palace"};
function seed(text) {let n=2166136261;for(const c of text)n=Math.imul(n^c.charCodeAt(0),16777619);return n>>>0;}
// Names are world-wide unique among tracked buildings, saved once, and short
// enough to split over two sign lines. Linear probing also handles hash collisions.
export function ensureBuildingNames(villages) {
  const used=new Set(villages.flatMap(v=>v.completed.map(b=>b.name).filter(Boolean)));
  let changed=false;
  for(const v of villages)for(const b of v.completed)if(!b.name) {
    const start=seed(`${v.id}:${b.id}:${b.variant}:${b.origin.x},${b.origin.y},${b.origin.z}`),role=ROLES[b.id] ?? "Home";
    for(let i=0;i<COLORS.length*TREES.length*99;i++) {
      const n=(start+i)%(COLORS.length*TREES.length*99);
      const name=`${COLORS[Math.floor(n/99)%COLORS.length]} ${TREES[Math.floor(n/(99*COLORS.length))]} ${role} ${n%99+1}`;
      if(used.has(name))continue;
      b.name=name;used.add(name);changed=true;break;
    }
    if(!b.name)throw new Error("Building name space exhausted");
  }
  return changed;
}
export function validateBuildingIdentity(b,used) {
  if(b.name!==undefined) {
    if(typeof b.name!=="string" || b.name.length>64 || !/^(?:[A-Za-z]+|\d{1,2})(?: (?:[A-Za-z]+|\d{1,2})){2,5}$/.test(b.name) || used.has(b.name))throw new Error("Invalid or duplicate building name");
    used.add(b.name);
  }
  if(b.plaque!==undefined && (!b.name || !b.plaque || ![b.plaque.x,b.plaque.y,b.plaque.z].every(Number.isInteger) || Math.abs(b.plaque.x-b.origin.x)>200 || Math.abs(b.plaque.z-b.origin.z)>200 || Math.abs(b.plaque.y-b.origin.y)>100))throw new Error("Invalid building plaque");
}
export function remainingReinforcement(b) {
  const r=reinforcementInfo(b);
  return Object.fromEntries(Object.entries(r.needs).map(([id,n])=>[id,Math.max(0,n-(r.donations[id] ?? 0))]));
}
function short(n) {
  for(const [size,suffix] of [[1e12,"t"],[1e9,"b"],[1e6,"m"],[1e3,"k"]])if(n>=size)return `${Math.floor(n/size)}${suffix}`;
  return String(n);
}
export function plaqueText(b) {
  const words=b.name.split(" "),r=reinforcementInfo(b),needs=remainingReinforcement(b);
  const logs=needs.logs ?? 0,stone=needs["minecraft:cobblestone"] ?? 0;
  const health=r.maxDurability ? `B${Math.floor(r.durability/r.maxDurability*100)}%` : "No armor";
  return {front:`${words.slice(0,2).join(" ")}\n${words.slice(2).join(" ")}\nR${short(r.level)} ${health}\nL${short(logs)} M${short(stone)} Tap`,back:`Next reinforce\nLogs: ${short(logs)}\nMasonry: ${short(stone)}\nTap for details`};
}
