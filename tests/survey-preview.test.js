import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {surveyFrame,createSurveyPreviews} from '../packs/living_villages_bp/scripts/survey-preview.js';
import {createVillage,SCHEMA,parseState,PROJECTS,MAX_BUILDINGS} from '../packs/living_villages_bp/scripts/domain.js';
import {resetRuntime} from './fixtures.mjs';
import {createClearingControls} from '../packs/living_villages_bp/scripts/construction-clearing-runtime.js';

test('Clearing controls preserve an old pending construction journal and never adopt it automatically',()=>{
 const v=createVillage({x:0,y:64,z:0});v.project={id:'cottage',variant:'legacy',layoutSeed:917,decorVersion:0};
 const plan=blueprint('cottage','legacy',null,917,0);
 v.pending={id:'cottage',variant:'legacy',layoutSeed:917,decorVersion:0,origin:{x:24,y:63,z:24},phase:'initial',terrain:{palette:[['minecraft:air',{}]],runs:[[0,plan.blocks.length]]},foreignJournalField:{retained:'exact'}};
 const old=structuredClone(v.pending),state=parseState(JSON.stringify({schema:SCHEMA,villages:[v]}));
 const fresh=state.villages[0];assert.deepEqual(fresh.pending,old);assert.equal(fresh.clearing,undefined);
 const controls=createClearingControls({world:{},save(){throw Error('Must not write');},read(){throw Error('Must not scan');}});
 assert.throws(()=>controls.review(fresh,{...fresh.project,site:fresh.pending.origin},plan).next(),/Existing|frozen plot|survey/);
 assert.deepEqual(fresh.pending,old);assert.equal(fresh.clearing,undefined);
});

for(const [id,variant] of [['cottage','parlor'],['castle','citadel'],['house_hillside','cellar'],['bunker','deep_command_bunker'],['moated_fortress','twin_bridge_refuge']])test(`Survey geometry consumes actual frozen ${id} plan, including exits and every placed cell`,()=>{
 const plan=blueprint(id,variant,null,917,3),o={x:-42,y:18,z:71},frame=surveyFrame(plan,o);
 assert.deepEqual(frame.min,o);assert.deepEqual(frame.max,{x:o.x+plan.width,y:o.y+plan.height,z:o.z+plan.depth});
 for(const cell of plan.blocks){assert(cell.x>=0&&cell.x<frame.width);assert(cell.y>=0&&cell.y<frame.height);assert(cell.z>=0&&cell.z<frame.depth);}
 for(const e of plan.exits??[]){const dx=e.side==='west'?-1:e.side==='east'?1:0,dz=e.side==='front'?-1:e.side==='rear'?1:0;for(const n of [1,2])assert(frame.approaches.some(p=>p.x===o.x+e.x+dx*n&&p.y===o.y+e.y&&p.z===o.z+e.z+dz*n));}
 assert(frame.points.length<256);
});
test('Survey lifecycle is bounded/shared, clears on cancel, expiry, selection, pending work and unloading; reload starts empty',()=>{
 let now=0,binding={},loaded=true,viewers=true;const emitted=[];
 const api={tick:()=>now,current:()=>binding,loaded:()=>loaded,viewers:()=>viewers,emit:p=>emitted.push(p)},preview=createSurveyPreviews(api),plan={width:10,depth:12,height:9,entry:{x:5,y:1,z:0}};
 preview.show('town',binding,plan,{x:0,y:63,z:0});preview.step();assert(emitted.length>0);assert(emitted.length<=256);
 assert.equal(createSurveyPreviews(api).has('town'),false);
 for(const cancel of [()=>preview.hide('town'),()=>{now+=2400;},()=>{binding={};},()=>{binding=undefined;},()=>{loaded=false;},()=>{viewers=false;}]){loaded=true;viewers=true;binding={};preview.show('town',binding,plan,{x:0,y:63,z:0});cancel();emitted.length=0;preview.step();assert.equal(preview.has('town'),false);assert.equal(emitted.length,0);}
});
let instance=0;
async function load(r){r.scan=null;r.extraIntervals=[];r.scriptHandlers=[];r.handlers={};const entry=new URL('../packs/living_villages_bp/scripts/main.js',import.meta.url);let text=fs.readFileSync(entry,'utf8').replace(/(["'])@minecraft\/server(?:-ui)?\1/g,JSON.stringify(new URL('./fixtures.mjs',import.meta.url).href)).replace(/from\s+(["'])(\.[^"']+)\1/g,(_,q,p)=>'from '+JSON.stringify(new URL(p,entry).href));await import(`data:text/javascript;base64,${Buffer.from(text+'\n// survey test '+instance++).toString('base64')}`);await r.flush();}
async function preview(r,p){r.formResponses.push({selection:11,canceled:false});r.scriptEvent({id:'living_villages:status',sourceEntity:p});await r.flush();for(let i=0;i<8;i++){r.finishJobs();await r.flush();}}
test('Bedrock real menu freezes one shared plot, without block/inventory/pending changes; hide/reload/interference preserve it',async()=>{
 const r=resetRuntime(),v=createVillage({x:0,y:64,z:0});v.initialized=true;v.initialTarget=0;v.project={id:'cottage',variant:'legacy',decorVersion:0,layoutSeed:917};v.donations={};const builder=r.dimension.spawnEntity('living_villages:builder',{x:0,y:64,z:0});v.builderId=builder.id;r.saved=JSON.stringify({schema:SCHEMA,villages:[v]});const a=r.player('a',[['minecraft:diamond',3]]),b=r.player('b');await load(r);
 const edits=r.edits,writes=r.containerWrites,spawned=r.spawnCount;await preview(r,a);let saved=parseState(r.saved).villages[0];assert(saved.project.site);const site={...saved.project.site};assert.equal(saved.pending,null);assert.deepEqual(saved.donations,{});assert.equal(r.edits,edits);assert.equal(r.containerWrites,writes);assert.equal(r.spawnCount,spawned);assert.equal(a.inventory.getItem(0).amount,3);
 for(const fn of r.extraIntervals)fn();assert(r.particles.length>0);
 await preview(r,b);const count=r.particles.length;for(const fn of r.extraIntervals)fn();assert.equal(r.particles.length,count);assert.deepEqual(parseState(r.saved).villages[0].project.site,site);
 await load(r);for(const fn of r.extraIntervals)fn();assert.equal(r.particles.length,count);await preview(r,a);assert.deepEqual(parseState(r.saved).villages[0].project.site,site);
 const at={x:site.x,y:site.y+1,z:site.z};r.dimension.getBlock(at).setType('minecraft:chest');await preview(r,b);await preview(r,a);assert(r.messages.some(m=>m.includes('minecraft:chest')));assert.equal(r.dimension.getBlock(at).typeId,'minecraft:chest');assert.equal(parseState(r.saved).villages[0].pending,null);
});

test('Survey emission has one shared global budget and rotates fairly across villages',()=>{
 const rows=Array.from({length:8},()=>({})),counts=new Map();let currentId=0;
 const p=createSurveyPreviews({tick:()=>0,current:id=>rows[id],loaded:()=>true,viewers:id=>{currentId=id;return true;},emit:()=>counts.set(currentId,(counts.get(currentId)??0)+1)});
 for(let id=0;id<rows.length;id++)p.show(id,rows[id],{width:300,depth:300,height:160,entry:{x:150,y:1,z:0}},{x:0,y:0,z:0});
 for(let i=0;i<8;i++){const before=[...counts.values()].reduce((a,b)=>a+b,0);p.step();assert([...counts.values()].reduce((a,b)=>a+b,0)-before<=256);}
 assert.equal(counts.size,8);
 const effect=JSON.parse(fs.readFileSync(new URL('../packs/living_villages_rp/particles/survey_point.json',import.meta.url)));
 assert.equal(effect.particle_effect.description.identifier,'living_villages:survey_point');assert.equal(effect.particle_effect.components['minecraft:emitter_rate_instant'].num_particles,1);assert(effect.particle_effect.components['minecraft:particle_lifetime_expression'].max_lifetime<2);
});

for(const hasProject of [true,false])test(`Bedrock real Builder menu routes Supply graph, Close and Survey safely (${hasProject?'project':'no project'})`,async()=>{
 const r=resetRuntime(),v=createVillage({x:0,y:64,z:0});v.initialized=true;v.initialTarget=0;
 if(hasProject)v.project={id:'cottage',variant:'legacy',decorVersion:0,layoutSeed:917};
 else v.completed=PROJECTS.slice(0,MAX_BUILDINGS).map((p,i)=>({id:p.id,origin:{x:i*100,y:64,z:0}}));
 const builder=r.dimension.spawnEntity('living_villages:builder',{x:0,y:64,z:0});v.builderId=builder.id;
 r.saved=JSON.stringify({schema:SCHEMA,villages:[v]});parseState(r.saved);const player=r.player('menu-reader',[['minecraft:diamond',3]]);await load(r);
 const choose=async(index,...following)=>{r.formResponses.push({selection:index,canceled:false},...following);r.scriptEvent({id:'living_villages:status',sourceEntity:player});await r.flush();for(let i=0;i<8;i++){r.finishJobs();await r.flush();}};
 // Let the first menu apply existing legacy name/palette migrations before measuring actions.
 await choose(-1);r.forms.length=0;
 const before=r.saved,edits=r.edits,writes=r.containerWrites,spawned=r.spawnCount;
 await choose(hasProject?10:8);
 let menu=r.forms.at(-1);assert.equal(menu.buttons[hasProject?9:7],'Supply graph (read only)');assert.equal(menu.buttons[hasProject?10:8],'Close');
 assert.equal(menu.buttons.length,hasProject?13:9);assert.equal(menu.buttons.some(b=>b.includes('Survey')),hasProject);
 if(hasProject)assert.equal(menu.buttons[12],'Clearing order / status');
 assert.equal(r.saved,before,'Close must not prepare or change a plot');assert.equal(r.forms.length,1,'Close must not open another form');
 for(const fn of r.extraIntervals)fn();assert.equal((r.particles??[]).length,0,'Close must not launch Survey');
 await choose(hasProject?9:7,{canceled:true});assert.equal(r.forms.at(-1).title,'Settlement supply graph');assert.equal(r.saved,before,'Supply graph must remain read only');
 if(hasProject){
  await choose(11);assert.equal(r.forms.at(-1).buttons[11],'Survey plot / dimensions');assert(parseState(r.saved).villages[0].project.site);
  for(const fn of r.extraIntervals)fn();assert(r.particles.length>0,'Survey must launch the frame');
  const surveyed=r.saved;await choose(10);assert.equal(r.forms.at(-1).buttons[11],'Hide survey frame');assert.equal(r.saved,surveyed);
  const count=r.particles.length;for(const fn of r.extraIntervals)fn();assert(r.particles.length>count,'Close must leave the active frame alone');
  const original=parseState(r.saved).villages[0].project;
  await choose(12,{canceled:true});
  let review=parseState(r.saved).villages[0];assert.equal(review.clearing.state,'review');assert.equal(review.clearing.cursor,0);assert.deepEqual(review.project,original);assert.equal(review.pending,null);
  await choose(12,{selection:0,canceled:false});
  review=parseState(r.saved).villages[0];assert.equal(review.clearing.state,'cancelled');assert.deepEqual(review.project,original);assert.equal(review.pending,null);
 }
 assert.equal(r.edits,edits);assert.equal(r.containerWrites,writes);assert.equal(r.spawnCount,spawned);assert.equal(player.inventory.getItem(0).amount,3);
});
