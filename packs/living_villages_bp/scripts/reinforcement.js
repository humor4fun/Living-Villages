// Extra building durability is independent of construction credit and native
// block hardness. One point prevents one authored block's blast destruction.
import {designMetadata} from "./design-metadata.js";
import {blueprint} from "./blueprints.js";
import {billOfMaterials,planSupplies} from "./economy.js";
export const REINFORCEMENT_RATE=0.10;
export const newReinforcement=()=>({level:0,durability:0,donations:{}});
export const protectedMaterial=type=>!["minecraft:air","minecraft:water","minecraft:flowing_water"].includes(type);
const plans=new WeakMap();
export function reinforcementPlan(building) {
  const blueprintPlan=designMetadata(building.id,building.variant,building.palette,building.layoutSeed ?? 0,building.decorVersion ?? 0);
  if(!plans.has(blueprintPlan)) {
    let blocks;
    const points=blueprintPlan.blocks.filter(b=>protectedMaterial(b.type)).reduce((n,b)=>n+b.amount,0);
    const bill=billOfMaterials(blueprintPlan);
    const needs=Object.fromEntries(["logs","minecraft:cobblestone"].map(id=>[id,Math.floor((bill[id] ?? 0)*REINFORCEMENT_RATE+1e-8)]).filter(([,n])=>n>0));
    if(!points || !Object.keys(needs).length)throw new Error("Building cannot be reinforced");
    plans.set(blueprintPlan,{get blocks(){return blocks ??= new Map(blueprint(building.id,building.variant,building.palette,building.layoutSeed ?? 0,building.decorVersion ?? 0).blocks.filter(b=>protectedMaterial(b.type)).map(b=>[`${b.x},${b.y},${b.z}`,b.type]));},points,needs,width:blueprintPlan.width,depth:blueprintPlan.depth});
  }
  return plans.get(blueprintPlan);
}
export function reinforcementInfo(building) {
  const r=building.reinforcement ?? newReinforcement(),plan=reinforcementPlan(building);
  return {...r,needs:plan.needs,points:plan.points,maxDurability:r.level*plan.points,
    canUpgrade:Number.isSafeInteger((r.level+1)*plan.points)};
}
export function validateReinforcement(building) {
  const r=building.reinforcement;
  if(r===undefined)return;
  const plan=reinforcementPlan(building);
  if(!r || !Number.isSafeInteger(r.level) || r.level<0 || !Number.isSafeInteger(r.level*plan.points) || !Number.isSafeInteger(r.durability) || r.durability<0 || r.durability>r.level*plan.points || !r.donations || typeof r.donations!=="object" || Array.isArray(r.donations) || Object.entries(r.donations).some(([id,n])=>!Object.hasOwn(plan.needs,id) || !Number.isInteger(n) || n<0 || n>plan.needs[id]))throw new Error("Invalid building reinforcement");
  // A fully paid layer is applied synchronously, never left pending in a save.
  if(Object.entries(plan.needs).every(([id,n])=>(r.donations[id] ?? 0)>=n))throw new Error("Unapplied building reinforcement");
}
export function reinforcementDonationPlan(building,stacks) {
  const info=reinforcementInfo(building);
  return info.canUpgrade ? planSupplies(info.needs,info.donations,stacks) : [];
}
export function addReinforcementSupplies(building,delivery) {
  const info=reinforcementInfo(building);
  if(!info.canUpgrade)throw new Error("Reinforcement limit reached");
  const r={level:info.level,durability:info.durability,donations:{...info.donations}};
  for(const entry of delivery) {
    if(!Number.isInteger(entry.amount) || entry.amount<=0 || !Object.hasOwn(info.needs,entry.resource))throw new Error("Invalid reinforcement delivery");
    const n=(r.donations[entry.resource] ?? 0)+entry.amount;
    if(n>info.needs[entry.resource])throw new Error("Reinforcement delivery exceeds request");
    r.donations[entry.resource]=n;
  }
  const upgraded=Object.entries(info.needs).every(([id,n])=>(r.donations[id] ?? 0)>=n);
  if(upgraded) {r.level++;r.durability+=info.points;r.donations={};}
  building.reinforcement=r;
  return upgraded;
}
export function isBuildingBlock(building,block) {
  const o=building.origin,p=block.location;
  const type=reinforcementPlan(building).blocks.get(`${p.x-o.x},${p.y-o.y},${p.z-o.z}`);
  return type!==undefined && type===block.typeId;
}
