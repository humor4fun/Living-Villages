import test from 'node:test';
import assert from 'node:assert/strict';
import {resetRuntime,world,system,ActionFormData} from './fixtures.mjs';
import {createClinic,CLINIC} from '../packs/living_villages_bp/scripts/clinic.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {roomLoot,lootProfile} from '../packs/living_villages_bp/scripts/room-loot.js';
import {PALETTES} from '../packs/living_villages_bp/scripts/palettes.js';
import {PROJECTS} from '../packs/living_villages_bp/scripts/domain.js';
import {DESIGN_LABELS} from '../packs/living_villages_bp/scripts/architecture-catalog.js';
import {ROOM_TYPES} from '../packs/living_villages_bp/scripts/room-catalog.js';
function fixture(){
 const r=resetRuntime(),building={id:'doctor',variant:'clinic',layoutSeed:0,decorVersion:3,origin:{x:0,y:63,z:0}},slot=workplacesFor(building).find(s=>s.role==='healer'),at={x:slot.station.x,y:63+slot.station.y,z:slot.station.z};
 r.dimension.getBlock(at).setType(slot.stationType);const healer=r.dimension.spawnEntity('living_villages:resident',{...at,x:at.x+1});
 const v={id:'clinic-town',completed:[building],residents:[{id:healer.id,role:'healer'}]},clinic=createClinic({world,system,ActionFormData,getVillages:()=>[v],read:p=>r.dimension.getBlock(p)});
 const patient=(id='parent',current=9,max=20)=>{const p=r.player(id,[['minecraft:diamond',3]]);p.location={...at,x:at.x+2};p.health={currentValue:current,effectiveMax:max,setCurrentValue(n){this.currentValue=n;return true;}};const get=p.getComponent;p.getComponent=name=>name==='minecraft:health'?p.health:get(name);return p;};
 return {r,v,healer,at,slot,clinic,patient};
}
test('Clinic: attended treatment restores four hearts, preserves inventory and shares cooldown across healers',()=>{
 const {clinic,patient,healer,r,v}=fixture(),p=patient();assert.equal(clinic.treat(p,healer.id),8);assert.equal(p.health.currentValue,17);assert.equal(p.inventory.getItem(0).amount,3);
 const other=r.dimension.spawnEntity('living_villages:resident',{...healer.location});v.residents.push({id:other.id,role:'healer'});assert.throws(()=>clinic.treat(p,other.id),/Rest for/);assert.equal(p.health.currentValue,17);
 r.absoluteTime=world.getAbsoluteTime()+CLINIC.cooldown;assert.equal(clinic.treat(p,other.id),3);assert.equal(p.health.currentValue,20);
});
test('Clinic: each patient has a separate cooldown and custom maximum health is respected',()=>{
 const {clinic,patient,healer}=fixture(),a=patient('a',29,40),b=patient('b',19);clinic.treat(a,healer.id);clinic.treat(b,healer.id);assert.equal(a.health.currentValue,37);assert.equal(b.health.currentValue,20);
});
test('Clinic: full or dead patients do not start cooldowns',()=>{
 const {clinic,patient,healer}=fixture();for(const health of [20,0]){const p=patient('p'+health,health);assert.throws(()=>clinic.treat(p,healer.id));assert.equal(p.getDynamicProperty('living_villages:clinic_until'),undefined);}
});
test('Clinic: destroyed/unloaded stations, absent healers, distant patients and hostile towns cannot heal',()=>{
 for(const change of [f=>f.r.unloaded=new Set([`${f.at.x},${f.at.y},${f.at.z}`]),f=>f.r.dimension.getBlock(f.at).setType('minecraft:air'),f=>f.healer.isValid=false,f=>f.healer.getComponent=()=>({currentValue:0}),f=>f.p.location.x+=50,f=>f.v.faction='pillager']){
  const f=fixture();f.p=f.patient();change(f);assert.throws(()=>f.clinic.treat(f.p,f.healer.id));assert.equal(f.p.health.currentValue,9);
 }
});
test('Clinic: a treatment form rechecks the live clinic before applying healing',async()=>{
 const {clinic,patient,healer,r,at}=fixture(),p=patient();r.formResponses.push({canceled:false,selection:0});const e={player:p,target:healer};assert(clinic.entityInteraction(e));assert(e.cancel);r.dimension.getBlock(at).setType('minecraft:air');await r.flush();assert.equal(p.health.currentValue,9);
 p.isSneaking=false;assert.equal(clinic.entityInteraction({player:p,target:healer}),false);
});
test('Refreshments: current player-facing labels use juice while legacy layout keys remain valid',()=>{
 assert.equal(ROOM_TYPES.wine_cellar.name,'Juice cellar');assert.match(PROJECTS.find(p=>p.id==='tavern').name,/Juice/);
 for(const id of ['taproom','beer_garden','roadside'])assert(!/wine|beer|taproom|alcohol/i.test(DESIGN_LABELS[id]));
});

test('Refreshments: juice rooms stock fruit, honey and bottles without refilling existing inventories',()=>{
 for(const room of ['wine_cellar','taproom']){assert.equal(lootProfile('tavern',room),'refreshments');const goods=new Set(['minecraft:apple','minecraft:melon_slice','minecraft:sweet_berries','minecraft:honey_bottle','minecraft:glass_bottle']);for(let seed=0;seed<10;seed++){const items=roomLoot({id:'tavern',variant:'taproom',palette:PALETTES.plains,layoutSeed:seed},{room,key:'juice'},'town');assert(items.length>=4);for(const item of items.slice(0,-1))assert(goods.has(item.typeId));}}
});

test('Clinic: a refused native health write does not start a cooldown',()=>{const {clinic,patient,healer}=fixture(),p=patient();p.health.setCurrentValue=()=>false;assert.throws(()=>clinic.treat(p,healer.id),/could not/);assert.equal(p.health.currentValue,9);assert.equal(p.getDynamicProperty('living_villages:clinic_until'),undefined);});
