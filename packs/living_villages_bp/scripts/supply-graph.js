import {HERBAL_RECIPES} from './herbalist.js';
import {SUPPLY_PLANS,SUPPLY_HOSTS} from './supply-plans.js';
import {PROJECTS} from './domain.js';
import {JOBS} from './jobs.js';
import {ROLE_CATALOG} from './role-catalog.js';

export const SUPPLY_GROUPS=[
 {id:'food',name:'Food and farming',description:'Fields and grain → processing → meals and household pantries.'},
 {id:'materials',name:'Materials and construction',description:'Forests and mines → workshops and tools → construction and maintenance.'},
 {id:'textiles',name:'Textiles and equipment',description:'Animal fibres → cloth and clothing → equipped households and workers.'},
 {id:'care',name:'Care and hospitality',description:'Herbs, food and attended facilities → care, accommodation and animal services.'},
 {id:'logistics',name:'Storage, transport and government',description:'Real stores → local orders and routes → delivered goods and settlement coordination.'},
 {id:'civic',name:'Knowledge and community',description:'Paper, books and staff → learning, records and community services.'},
 {id:'defense',name:'Defence and refuge',description:'Tools, supplies and guards → patrols, maintained defences and safe refuges.'},
 {id:'landmarks',name:'Landmarks and visitors',description:'Construction, food and maintenance → planned visitor services at landmarks.'}
];
const groupMap={'Food and agriculture':'food','Crafts and manufacturing':'materials','Care and hospitality':'care','Knowledge and training':'civic','Logistics and government':'logistics','Exploration and construction':'materials',Defence:'defense',medicine:'care'};
const overrides={tailor:'textiles',arborist:'materials',builder:'materials',foreman:'defense',citizen:'food',caravan_crew:'logistics'};
const rank={farmer:10,rancher:15,arborist:10,lumberjack:20,miner:10,quarry_operator:15,miller:30,baker:40,cook:45,windmill:30,granary:20,greenhouse:10,bakery:40,cottage:60,house_farmhouse:15,sawmill:30,blacksmith:40,repair:50,carpenter:50};
const resource=(id)=>'resource:'+id;
const WOODS=['oak','spruce','birch','jungle','acacia','dark_oak','mangrove','cherry','pale_oak'];
const RESOURCE_GROUPS={'group:logs':{name:'Local timber',items:WOODS.map(w=>'minecraft:'+w+'_log')},'group:planks':{name:'Local planks',items:WOODS.map(w=>'minecraft:'+w+'_planks')},'group:saplings':{name:'Local saplings',items:WOODS.map(w=>'minecraft:'+w+(w==='mangrove'?'_propagule':'_sapling'))}};
const item=id=>id.includes(':')?id:'minecraft:'+id;
// These are explicit proposed material chains, not recipes or implemented processors.
// Exact recipe quantities belong to the corresponding service issue and transaction adapter.
const FLOWS={
 farmer:[['wheat_seeds','water_bucket'],['wheat','carrot','potato','beetroot']],miller:[['wheat'],['planned:flour']],baker:[['wheat','planned:flour','coal'],['bread']],cook:[['potato','coal'],['baked_potato']],
 gardener:[['wheat_seeds'],['bone_meal']],rancher:[['wheat','wheat_seeds'],['white_wool','leather']],arborist:[['group:saplings'],['group:logs']],lumberjack:[['iron_axe'],['group:logs']],
 miner:[['iron_pickaxe','torch'],['raw_iron','cobblestone','coal']],quarry_operator:[['living_villages:quarry','coal'],['raw_iron','cobblestone']],
 blacksmith:[['raw_iron','coal'],['iron_ingot','iron_pickaxe','iron_axe']],engineer:[['iron_ingot','redstone'],['living_villages:item_pipe','living_villages:quarry_frame']],carpenter:[['group:logs','group:planks'],['chest','barrel']],repairer:[['iron_ingot'],['iron_pickaxe','iron_axe']],
 tailor:[['white_wool','string'],['white_bed']],herbalist:[['brown_mushroom','red_mushroom'],['honey_bottle']],healer:[['honey_bottle'],['planned:advanced_care']],
 innkeeper:[['bread','baked_potato'],['planned:lodging']],bath_attendant:[['white_wool','water_bucket'],['planned:bathing']],stablehand:[['wheat','leather'],['lead']],petkeeper:[['bone','cod'],['planned:pet_care']],
 teacher:[['book','paper'],['planned:training']],librarian:[['paper'],['book']],archivist:[['paper','ink_sac'],['book']],astronomer:[['amethyst_shard','paper'],['planned:observations']],cleric:[['bread'],['planned:community_care']],
 courier:[['paper','lead'],['planned:delivery']],storekeeper:[['bread','chest'],['planned:stock_orders']],trader:[['emerald'],['planned:exchange']],clerk:[['paper','book'],['planned:records']],mayor:[['paper'],['planned:coordination']],quartermaster:[['iron_ingot','arrow'],['planned:equipment_orders']],
 explorer:[['bread','torch'],['planned:survey']],road_builder:[['cobblestone','group:planks'],['planned:roads']],pioneer:[['bread','group:logs','cobblestone'],['planned:outpost']],
 town_guard:[['iron_sword'],['planned:patrol']],caravan_guard:[['iron_sword','bread'],['planned:escort']],ranger:[['bow','arrow'],['planned:ranged_defence']],raider:[['iron_sword'],['planned:raids']],armorer:[['iron_ingot','coal'],['iron_helmet','shield']],fletcher:[['stick','flint'],['arrow','bow']],
 builder:[['group:logs','cobblestone'],['planned:maintenance']],foreman:[['cobblestone','iron_ingot'],['planned:military_construction']],citizen:[['bread'],['planned:household_help']],caravan_crew:[['bread','chest'],['planned:delivery']]
};
const BUILDING_FLOWS={windmill:FLOWS.miller,bakery:FLOWS.baker,sawmill:[['group:logs'],['group:planks']],granary:[['wheat'],['planned:grain_reserves']],greenhouse:[['wheat_seeds','water_bucket'],['planned:herbs']],doctor:FLOWS.healer,tailor:FLOWS.tailor,blacksmith:FLOWS.blacksmith,repair:FLOWS.repairer,fletcher:FLOWS.fletcher,restaurant:FLOWS.cook,tavern:FLOWS.innkeeper,school:FLOWS.teacher,library:FLOWS.archivist,post_office:FLOWS.courier,stable:FLOWS.stablehand,pet_store:FLOWS.petkeeper,kennel:FLOWS.petkeeper,bathhouse:FLOWS.bath_attendant,observatory:FLOWS.astronomer,town_hall:FLOWS.mayor};
export const SUPPLY_CYCLES=[{id:'renewal',explanation:'Food supports workers who grow food. Tools support miners and foresters who supply toolmakers. Buildings host workers who staff services in those buildings. These renewal loops can be started with player-supplied goods; they are informational relationships, never construction unlocks or a new food tax.'}];
const label=id=>id.replace(/^minecraft:|^living_villages:|^planned:/,'').replaceAll('_',' ').replace(/\b[a-z]/g,c=>c.toUpperCase());
const planGroup=p=>overrides[p.key.split(':')[1]]??groupMap[p.group]??p.group;
export const supplyGroup=(kind,id)=>SUPPLY_GRAPH.nodes.find(n=>n.id===(kind==='building'?'building:':'role:')+id)?.group;
export const supplyOrder=(kind,id)=>SUPPLY_GRAPH.nodes.find(n=>n.id===(kind==='building'?'building:':'role:')+id)?.order??9999;
export function createSupplyGraph(){
 const nodes=[],byId=new Map(),edges=[];
 const add=n=>{if(byId.has(n.id))return byId.get(n.id);nodes.push(n);byId.set(n.id,n);return n;};
 const link=(from,to,kind,status='planned')=>{if(!edges.some(e=>e.from===from&&e.to===to&&e.kind===kind))edges.push({from,to,kind,status,cycle:'renewal'});};
 const res=(raw,group)=>{const id=item(raw),spec=RESOURCE_GROUPS[id];return add({id:resource(id),kind:'resource',key:id,name:spec?.name??label(id),group,order:0,planned:id.startsWith('planned:'),items:spec?.items??(id.startsWith('planned:')?[]:[id])});};
 for(const p of SUPPLY_PLANS){
  const [kind,key]=p.key.split(':'),building=kind==='building',role=ROLE_CATALOG.roles.find(r=>r.id===key),group=planGroup(p);
  const id=(building?'building:':'role:')+key;
  add({id,key,kind:building?'building':role?.kind==='special'?'special':'profession',name:building?PROJECTS.find(b=>b.id===key)?.name:role?.name,group,order:rank[key]??50,plan:p.key,...(p.key==='profession:storekeeper'?{}:{issue:p.issue}),requirements:{inputs:p.inputs,outputs:p.outputs,staff:p.staff,equipment:p.equipment},edition:building?null:{bedrock:role?.bedrock.available,java:role?.java.available},services:[]});
 }
 for(const p of SUPPLY_PLANS){
  if(['profession:farmer','profession:gardener','profession:herbalist','profession:baker','building:bakery'].includes(p.key))continue; // Replaced below by the explicitly scoped implemented service profiles.
  const [kind,key]=p.key.split(':'),building=kind==='building',owner=(building?'building:':'role:')+key,group=byId.get(owner).group;
  const implemented=p.key==='profession:storekeeper';
  const service=add({id:implemented?'service:storekeeping':'service:planned:'+p.key,key:p.key,kind:'service',name:p.title.replace(/^\[[^\]]+\] /,''),group,order:byId.get(owner).order,planned:!implemented,...(implemented?{runtime:"storekeeping",role:"storekeeper",description:"Live native category sorting and public stock targets. Whole-stack transfers use only explicit links. Physical stock is separate from shop credits. Shortage and surplus orders reflect current native contents, and players can freely open linked stores."}:{issue:p.issue}),owner,requirements:byId.get(owner).requirements,inputs:[],outputs:[],staff:[],equipment:[]});
  byId.get(owner).services.push(service.id);link(owner,service.id,building?'hosts':'performs',implemented?'implemented':'planned');
  if(building)for(const r of SUPPLY_HOSTS[key]??[])link(owner,'role:'+r,'layout-dependent workplace','implemented');
  const roles=building?p.staff:[key];
  for(const r of roles){const id='role:'+r;if(!byId.has(id))throw Error('Unknown planned supply staff '+r);service.staff.push(id);link(id,service.id,'staff',implemented?'implemented':'planned');if(building)link(id,owner,'planned staffing');}
  for(const [i,text] of p.equipment.entries()){const n=add({id:'equipment:'+p.key+':'+i,kind:'equipment',name:text,group,order:90,planned:!implemented,owner});service.equipment.push(n.id);link(n.id,service.id,'equipment',implemented?'implemented':'planned');}
  const flow=implemented?[[],[]]:(building?BUILDING_FLOWS[key]:FLOWS[key])??[[],[]];
  for(const raw of flow[0]){const r=res(raw,group);service.inputs.push(r.id);link(r.id,service.id,'input');link(r.id,owner,'planned input');}
  for(const raw of flow[1]){const r=res(raw,group);service.outputs.push(r.id);link(service.id,r.id,'output');}
 }
 for(const [role,j] of Object.entries(JOBS))if(j.offers.length){
  const group=byId.get('role:'+role).group,id='service:trade:'+role;
  add({id,kind:'service',key:role,name:j.name+' native trades',group,order:45,planned:false,runtime:'trade',role,inputs:[],outputs:[],staff:['role:'+role],equipment:[],description:'Existing native shop offers. This is trade stock, not physically manufactured chest output. Stock, payment and restocking are checked in the native trade screen.'});
  byId.get('role:'+role).services.push(id);link('role:'+role,id,'staff','implemented');
  for(const offer of j.offers){const r=res(offer.item,group),money=res('emerald','logistics');link(offer.buy?r.id:money.id,id,'input','implemented');link(id,offer.buy?money.id:r.id,'output','implemented');}
 }
 for(const role of ['farmer','miner','arborist','lumberjack','rancher','explorer','road_builder','pioneer','quarry_operator','town_guard','caravan_guard','ranger','raider']){
  const id='service:work:'+role;add({id,kind:'service',key:role,name:JOBS[role].name+' current duty',group:byId.get('role:'+role).group,order:5,planned:false,runtime:'work',edition:{bedrock:true,java:!['explorer','road_builder','pioneer','quarry_operator'].includes(role)},role,inputs:[],outputs:[],staff:['role:'+role],equipment:[],description:'Existing field duty, separate from the proposed expanded service. Operational means a loaded worker has a recent working observation and verified usable supplies/equipment; native safety and output checks still govern each action.'});link('role:'+role,id,'staff','implemented');byId.get('role:'+role).services.push(id);
 }
 const farmerOrders=add({id:'service:farmer_orders',kind:'service',key:'profession:farmer',owner:'role:farmer',role:'farmer',name:'Farmer crop orders, rotation and seed reserves',group:byId.get('role:farmer').group,order:1,planned:false,runtime:'work',edition:{bedrock:true,java:true},inputs:[],outputs:[],staff:['role:farmer'],equipment:[],requirements:{inputs:['Native planting items; real hoe and water bucket'],outputs:['Native crop drops; retained replanting stock; crop-specific completed quotas'],staff:['Living housed Farmer at an assigned safe field'],equipment:['5 by 5 irrigated field and accessible output storage']},description:'Implemented Farmer orders: native produce quotas, configured harvest-cycle rotation and planting-item minima before export. Crops grow naturally. Java uses a same-chunk physical field store; Bedrock uses the carried pack. Shop credits are separate; Miller, Cook and expanded granary services remain planned.'});
 byId.get('role:farmer').services.push(farmerOrders.id);link('role:farmer',farmerOrders.id,'staff','implemented');
 for(const raw of ['wheat_seeds','carrot','potato','beetroot_seeds','water_bucket']){const r=res(raw,farmerOrders.group);farmerOrders.inputs.push(r.id);link(r.id,farmerOrders.id,'input','implemented');}
 for(const raw of ['wheat','carrot','potato','beetroot','wheat_seeds','beetroot_seeds']){const r=res(raw,farmerOrders.group);farmerOrders.outputs.push(r.id);link(farmerOrders.id,r.id,'output','implemented');}
 const garden=add({id:'service:gardener_orders',kind:'service',key:'profession:gardener',owner:'role:gardener',role:'gardener',name:'Public gardens and native planting stock',group:byId.get('role:gardener').group,order:1,planned:false,runtime:'work',edition:{bedrock:true,java:true},inputs:[],outputs:[],staff:['role:gardener'],equipment:[],requirements:{inputs:['Real berries, wheat seeds, flowers or oak saplings; replanting stock'],outputs:['Native mature plant drops; surplus ingredient and decoration deliveries'],staff:['Living housed Gardener assigned to an intact garden house or greenhouse station'],equipment:['Explicit empty suitable-soil cells, real hoe and accessible native storage']},description:'Register four empty corners of a 3 by 3 bed; native growth and drops only. Existing plants and edited cells stay. Oak nursery trees are preserved, never felled. Keep planting stock before Service orders export surplus to ingredient/food/decoration demand. Herbalist clinic recipes use separately requested paid native kits.'});
 byId.get('role:gardener').services.push(garden.id);link('role:gardener',garden.id,'staff','implemented');
 for(const raw of ['sweet_berries','wheat_seeds','poppy','dandelion','oak_sapling']){const r=res(raw,garden.group);garden.inputs.push(r.id);link(r.id,garden.id,'input','implemented');}
 for(const raw of ['sweet_berries','wheat','wheat_seeds','poppy','dandelion']){const r=res(raw,garden.group);garden.outputs.push(r.id);link(garden.id,r.id,'output','implemented');}
 // One catalog profile owns the implemented Herbalist scope; individual
 // recipe services remain explicit children with their own real native flows.
 const herbal=add({id:'service:herbalist_orders',kind:'service',key:'profession:herbalist',owner:'role:herbalist',role:'herbalist',name:'Herbalist attended flowers and clinic recipe kits',group:'care',order:1,planned:false,runtime:'herbalist',edition:{bedrock:true,java:true},inputs:[],outputs:[],staff:['role:herbalist'],equipment:[],services:[],requirements:{inputs:Object.values(HERBAL_RECIPES).map(r=>r.name+': '+Object.entries(r.inputs).map(([item,n])=>n+' real '+item).join(', ')),outputs:Object.values(HERBAL_RECIPES).map(r=>r.amount+' native '+r.output),staff:['Living housed Herbalist at intact herb room/greenhouse; living Healer at clinic output'],equipment:['Real reusable Bedrock bundle or Java shulker kit, clear attended preparation space, accessible input and public clinic output storage with capacity']},description:'Attended poppy/dandelion cultivation and explicit paid clinic recipe kits. Floral honey consumes 1 honey block, 4 glass bottles and 1 dandelion for 4 native honey bottles; poppy mushroom meals consume 1 each brown mushroom, red mushroom, bowl and poppy for 1 native mushroom stew. Native honey removes Poison only when a player drinks it; stew feeds a hungry survival player without instant healing or effect removal. Flowers do not multiply. Native kits retain metadata and unused contents through recoverable custody. Free basic clinic care stays free; expanded Healer treatment remains planned.'});
 byId.get('role:herbalist').services.push(herbal.id);link('role:herbalist',herbal.id,'performs','implemented');
 for(const [id,recipe]of Object.entries(HERBAL_RECIPES)){
  const service=add({id:'service:'+id,kind:'service',key:'profession:herbalist',owner:herbal.id,role:'herbalist',name:recipe.name,group:'care',order:1,planned:false,runtime:'herbalist',edition:{bedrock:true,java:true},inputs:[],outputs:[],staff:['role:herbalist'],equipment:[],requirements:{inputs:Object.entries(recipe.inputs).map(([item,n])=>n+' real '+item),outputs:[recipe.amount+' native '+recipe.output],staff:['Living housed Herbalist at intact herb room/greenhouse'],equipment:['Real reusable Bedrock bundle or Java shulker kit, clear attended preparation space and public clinic output store with living Healer']},description:'Explicit clinic supply request; complete recipe and native output capacity checked before debit. '+recipe.effect+' Flowers are attended native planting/replanting, not multiplied. No NPC cures or instant healing.'});
  herbal.services.push(service.id);link(herbal.id,service.id,'recipe','implemented');
  byId.get('role:herbalist').services.push(service.id);byId.get('building:doctor').services.push(service.id);
  link('role:herbalist',service.id,'staff','implemented');link('building:doctor',service.id,'clinic demand','implemented');
  for(const item of Object.keys(recipe.inputs)){const r=res(item,'care');service.inputs.push(r.id);if(!herbal.inputs.includes(r.id))herbal.inputs.push(r.id);link(r.id,service.id,'input','implemented');link(r.id,herbal.id,'input','implemented');}
  const r=res(recipe.output,'care');service.outputs.push(r.id);herbal.outputs.push(r.id);link(service.id,r.id,'output','implemented');link(herbal.id,r.id,'output','implemented');
 }
 const toolKinds={farmer:'hoe',miner:'mining_tool',lumberjack:'axe',town_guard:'sword',caravan_guard:'sword',raider:'sword',ranger:'bow'};
 for(const [role,tool] of Object.entries(toolKinds)){const n=add({id:'equipment:tool:'+tool,kind:'equipment',name:'Loaded workers with a usable '+(tool==='mining_tool'?'mining tool (pickaxe or shovel)':tool),group:byId.get('role:'+role).group,order:0,planned:false});const duty=byId.get('service:work:'+role);duty.equipment.push(n.id);link(n.id,duty.id,'equipment','implemented');}
 for(const [role,j] of Object.entries(JOBS))if(j.offers.length){const n=add({id:'equipment:workstation:'+role,kind:'equipment',name:j.name+' intact assigned workstation',group:byId.get('role:'+role).group,order:0,planned:false});byId.get('service:trade:'+role).equipment.push(n.id);link(n.id,'service:trade:'+role,'equipment','implemented');}
 add({id:'equipment:clinic_station',kind:'equipment',name:'Intact completed-clinic treatment station',group:'care',order:0,planned:false});
 const clinic=add({id:'service:clinic',kind:'service',name:'Free basic clinic treatment',group:'care',order:0,planned:false,runtime:'clinic',role:'healer',building:'doctor',inputs:[],outputs:[],staff:['role:healer'],equipment:['equipment:clinic_station'],description:'Implemented: restores up to four hearts at an attended intact clinic station, free, with a 30-second patient cooldown. No ingredient or payment requirement. Advanced treatment remains planned.'});
 link('equipment:clinic_station',clinic.id,'equipment','implemented');link('building:doctor',clinic.id,'hosts','implemented');link('role:healer',clinic.id,'staff','implemented');byId.get('building:doctor').services.push(clinic.id);byId.get('role:healer').services.push(clinic.id);
 for(const role of ['builder','foreman']){const id='service:construction:'+role;add({id,kind:'service',name:role==='builder'?'Current village construction':'Current foreman construction',group:byId.get('role:'+role).group,order:0,planned:false,runtime:'construction',role,inputs:[],outputs:[],staff:['role:'+role],equipment:[],description:'Existing commissioned construction. Normal funding, plot, path and recovery checks still apply; this graph never changes availability.'});link('role:'+role,id,'staff','implemented');byId.get('role:'+role).services.push(id);}
 const bread=add({id:'service:baker_bread',key:'profession:baker',owner:'role:baker',requirements:{inputs:['3 plain native wheat; Bedrock keeps the supplied reusable bundle'],outputs:['1 bread; all unused native ingredients retained'],staff:['Living housed Baker assigned to the completed bakery'],equipment:['Intact assigned composter workstation, clear standing space, separate accessible linked input/output stores within eight blocks; no fuel or tools']},kind:'service',name:'Ingredient-backed bread orders',group:'food',order:1,planned:false,runtime:'baker',role:'baker',building:'bakery',edition:{bedrock:true,java:true},inputs:[resource('minecraft:wheat')],outputs:[resource('minecraft:bread')],staff:['role:baker'],equipment:[],description:'Order one bread from exactly 3 plain wheat in the selected personal-store slot (inside a supplied reusable native bundle on Bedrock). Bedrock delivers that same bundle containing the bread and unused ingredients. A housed Baker attends an intact assigned bakery workstation, with separate accessible linked output storage. Direct crafting needs no fuel or tools. Shortages pause work. Flour, cakes and other baking recipes remain planned; shop stock is separate.'});
 byId.get('role:baker').services.push(bread.id);
 const bakery=add({...bread,id:'service:bakery_bread',key:'building:bakery',owner:'building:bakery'});byId.get('building:bakery').services.push(bakery.id);
 for(const role of SUPPLY_HOSTS.bakery??[])link('building:bakery','role:'+role,'layout-dependent workplace','implemented');
 link('building:bakery',bakery.id,'hosts','implemented');link('role:baker',bakery.id,'staff','implemented');for(const id of bakery.inputs)link(id,bakery.id,'input','implemented');for(const id of bakery.outputs)link(bakery.id,id,'output','implemented');
 for(const [from,to,kind] of [['role:baker',bread.id,'staff'],['building:bakery',bread.id,'hosts'],[resource('minecraft:wheat'),bread.id,'input'],[bread.id,resource('minecraft:bread'),'output']])link(from,to,kind,'implemented');
 return {version:1,groups:SUPPLY_GROUPS,cycles:SUPPLY_CYCLES,nodes,edges};
}
export function validateSupplyGraph(graph,{buildings=PROJECTS.map(b=>b.id),roles=ROLE_CATALOG.roles.map(r=>r.id)}={}){
 const fail=m=>{throw Error('Supply graph: '+m);},ids=new Set(),groups=new Set(graph.groups.map(g=>g.id));
 if(graph.version!==1||groups.size!==graph.groups.length)fail('invalid graph schema/groups');
 for(const n of graph.nodes){if(n.id.startsWith('service:planned:')&&n.planned!==true)fail('planned service cannot be marked implemented '+n.id);if(!n.name||!groups.has(n.group)||ids.has(n.id)||!/^[a-z][a-z0-9_:.-]*$/.test(n.id))fail('invalid or duplicate node '+n.id);ids.add(n.id);}
 const same=(actual,want,label)=>{if([...actual].sort().join('|')!==[...want].sort().join('|'))fail('incomplete '+label+' coverage');};
 same(graph.nodes.filter(n=>n.kind==='building').map(n=>n.key),buildings,'building');same(graph.nodes.filter(n=>['profession','special'].includes(n.kind)).map(n=>n.key),roles,'role');
 for(const n of graph.nodes){
  if(!['building','profession','special','service','resource','equipment'].includes(n.kind))fail('unknown node kind '+n.kind);
  if(n.kind==='resource'&&(!Array.isArray(n.items)||new Set(n.items).size!==n.items.length||n.items.some(id=>! /^[a-z0-9_]+:[a-z0-9_]+$/.test(id))||n.planned&&n.items.length))fail('invalid resource '+n.id);
  if(n.kind==='service'&&!n.planned&&!['trade','clinic','construction','work','baker','storekeeping','herbalist'].includes(n.runtime))fail('unknown runtime service '+n.id);
 }
 const explanations=new Set(graph.cycles.filter(c=>c.explanation?.length>30).map(c=>c.id));
 for(const e of graph.edges)if(!ids.has(e.from)||!ids.has(e.to))fail('dangling edge '+e.from+' -> '+e.to);
 for(const n of graph.nodes){if(n.owner&&!ids.has(n.owner))fail('dangling owner '+n.owner);if(['building','profession','special'].includes(n.kind)&&n.id!==(n.kind==='building'?'building:':'role:')+n.key)fail('unstable catalog identity '+n.id);}
 for(const n of graph.nodes)for(const field of ['inputs','outputs','staff','equipment','services'])for(const id of n[field]??[])if(!ids.has(id))fail('dangling '+field+' '+id);
 // Every edge participating in a cycle must name an authored explanation.
 const outgoing=id=>graph.edges.filter(e=>e.from===id),index=new Map(),low=new Map(),stack=[],active=new Set();let cursor=0;
 function visit(id){index.set(id,cursor);low.set(id,cursor++);stack.push(id);active.add(id);for(const e of outgoing(id)){if(!index.has(e.to)){visit(e.to);low.set(id,Math.min(low.get(id),low.get(e.to)));}else if(active.has(e.to))low.set(id,Math.min(low.get(id),index.get(e.to)));}if(low.get(id)===index.get(id)){const component=new Set();let v;do{v=stack.pop();active.delete(v);component.add(v);}while(v!==id);if(component.size>1||outgoing(id).some(e=>e.to===id))for(const e of graph.edges.filter(e=>component.has(e.from)&&component.has(e.to)))if(!explanations.has(e.cycle))fail('unexplained cycle '+e.from+' -> '+e.to);}}
 for(const id of ids)if(!index.has(id))visit(id);
 return graph;
}
const freeze=value=>{if(value&&typeof value==='object'&&!Object.isFrozen(value)){for(const child of Object.values(value))freeze(child);Object.freeze(value);}return value;};
export const SUPPLY_GRAPH=freeze(validateSupplyGraph(createSupplyGraph()));
export const supplyNode=id=>SUPPLY_GRAPH.nodes.find(n=>n.id===id);
export function supplyNeighbours(id,direction='upstream'){return SUPPLY_GRAPH.edges.filter(e=>direction==='upstream'?e.to===id:e.from===id).map(e=>({edge:e,node:supplyNode(direction==='upstream'?e.from:e.to)}));}
