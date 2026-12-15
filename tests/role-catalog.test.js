import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {JOBS,JOB_ORDER} from '../packs/living_villages_bp/scripts/jobs.js';
import {ROLE_CATALOG,SPECIAL_ROLES,roleInfo,mayorRoleIds,mayorAssignable} from '../packs/living_villages_bp/scripts/role-catalog.js';
import {createWorkforce} from '../packs/living_villages_bp/scripts/workforce-runtime.js';
import {createWorkforceUI} from '../packs/living_villages_bp/scripts/workforce-ui.js';
import {workerFixture,SupplyItem,world,system} from './worker-fixtures.mjs';
import {specialRolePages} from '../guidebook/special-roles.mjs';

const savedOrder=['baker','miller','carpenter','gardener','herbalist','healer','cook','innkeeper','teacher','archivist','courier','stablehand','astronomer','miner','engineer','clerk','petkeeper','bath_attendant','quartermaster','storekeeper','blacksmith','repairer','fletcher','tailor','librarian','farmer','cleric','armorer','trader','mayor','explorer','road_builder','pioneer','rancher','lumberjack','arborist','quarry_operator','town_guard','caravan_guard','ranger','raider'];
test('Role catalog: 45 unique identities preserve all 41 saved profession appearance indices',()=>{
 assert.equal(ROLE_CATALOG.version,1);assert.equal(ROLE_CATALOG.roles.length,45);assert.equal(new Set(ROLE_CATALOG.roles.map(role=>role.id)).size,45);
 assert.deepEqual(JOB_ORDER,savedOrder);assert.equal(Object.keys(JOBS).length,41);
 const entity=JSON.parse(fs.readFileSync('packs/living_villages_bp/entities/resident.json'))['minecraft:entity'];
 for(const [index,id] of savedOrder.entries()){
  const role=roleInfo(id);assert.equal(role.kind,'profession');assert.equal(role.residentVariant,index+1);
  assert.equal(entity.component_groups['living_villages:job_'+id]['minecraft:variant'].value,role.residentVariant);
 }
 assert.deepEqual(SPECIAL_ROLES.map(role=>role.id),['builder','foreman','citizen','caravan_crew']);
 assert.deepEqual(mayorRoleIds(),['citizen',...savedOrder]);assert.equal(roleInfo('citizen').residentVariant,0);
 for(const role of SPECIAL_ROLES)assert.equal(Object.hasOwn(JOBS,role.id),false);
});
test('Role catalog: special roles retain separate entity and membership identities with honest Java availability',()=>{
 assert.deepEqual(roleInfo('builder').bedrock.entityTypes,['living_villages:builder']);
 assert.deepEqual(roleInfo('foreman').bedrock.entityTypes,['living_villages:pillager_builder']);
 assert.deepEqual(roleInfo('caravan_crew').bedrock.entityTypes,['living_villages:caravan_crew']);
 for(const id of ['foreman','caravan_crew']){assert.equal(roleInfo(id).java.available,false);assert.deepEqual(roleInfo(id).java.entityTypes,[]);}
 assert.equal(roleInfo('builder').java.runtimeRole,'builder');assert.equal(roleInfo('builder').java.entityTypes[0],'living_villages:resident');
 for(const id of ['builder','foreman','caravan_crew','unknown'])assert.equal(mayorAssignable(id),false);
 assert.equal(mayorAssignable('citizen'),true);
});
test('Role catalog: forbidden special assignments preserve a resident record, outfit and native carried goods',()=>{
 const s=workerFixture(),resident={id:s.actor.id,kind:'custom',role:'farmer',name:'Existing worker',home:{building:'cottage:parlor',bed:0},work:null};s.v.residents=[resident];
 const item=new SupplyItem('minecraft:diamond_axe');item.nameTag='Family axe';s.actor.inventory.setItem(0,item);
 const workforce=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{throw Error('Forbidden assignment must not save');}});workforce.init();
 const before=JSON.stringify(resident),events=[...s.actor.events];
 for(const id of ['builder','foreman','caravan_crew']){
  assert.throws(()=>workforce.assign(s.v,resident,id),/Only managed custom workers/);
  assert.equal(JSON.stringify(resident),before);assert.deepEqual(s.actor.events,events);assert.equal(s.actor.inventory.getItem(0).nameTag,'Family axe');
 }
});
test('Guide role directory: each special identity has a stable target and Java gaps are visible',()=>{
 const pages=specialRolePages({specialRoles:SPECIAL_ROLES},{person:(id,label)=>`<figure class="person">${label}</figure>`,callout:(title,text)=>title+text,table:(head,rows)=>JSON.stringify([head,...rows])});
 assert.equal(pages.length,1);assert.equal(pages[0].id,'special-roles');
 for(const role of SPECIAL_ROLES)assert(pages[0].body.includes(`id="role-${role.id}"`));
 assert(pages[0].body.includes('Not available'));assert(pages[0].body.includes('not assignable professions'));
});

test('Mayor role catalog: inspecting a special identity is read-only and never changes assignments',async()=>{
 const s=workerFixture(),resident={id:s.actor.id,kind:'custom',role:'farmer',name:'Existing worker',home:null,work:null};s.v.residents=[resident];
 const workforce=createWorkforce({...s.api,roads:{all:()=>[]},save:()=>{throw Error('Reading a catalog must not save');}});workforce.init();
 const forms=[],decisions=[{selection:8},{selection:1},{canceled:true}];
 class Form {title(t){this.heading=t;return this;}body(t){this.description=t;return this;}button(){return this;}show(){forms.push(this);return Promise.resolve(decisions.shift());}}
 const ui=createWorkforceUI({world,system,ActionFormData:Form,workforce,getVillages:()=>[s.v]});
 const before=JSON.stringify(resident),events=[...s.actor.events];await ui.menu(s.r.player(),s.v);
 assert.equal(forms[1].heading,'Role catalog — read only');assert.equal(forms[2].heading,'Pillager Foreman');
 assert(forms[2].description.includes('not implemented in the Java preview'));
 assert.equal(JSON.stringify(resident),before);assert.deepEqual(s.actor.events,events);assert.equal(decisions.length,0);
});
