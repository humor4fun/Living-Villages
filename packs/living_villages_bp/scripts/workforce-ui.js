import {excavation,mineReport} from './miner.js';
import {REPORT_PRIORITIES,reportPriorityLabel} from './clerk-reports.js';
import {GARDEN_PLANTS} from './gardener.js';
import {ledgerPage,ledgerRows} from './clerk-ledger.js';
import {HERBAL_RECIPES,herbalService,clinicDestination} from './herbalist.js';
import {EXPLORER_OBJECTIVES} from './explorer-evidence.js';
import {tailorDestinations,sealTailorDestination} from './tailor-delivery.js';
import {TEXTILE_COLORS,TEXTILE_PATTERNS,textileRecipe} from './tailor.js';
import {BAKERY_RECIPES,bakerOrder,bakeryDescription} from './bakery-recipes.js';
import {PANTRY_FOOD,pantryHome} from './household-pantry.js';

import {cropPlan,requestCropPlan,cropSummary} from './farmer-plan.js';
import {STORE_CATEGORIES,validateStockRules} from "./storekeeper.js";
import {ROLE_CATALOG,mayorRoleIds} from "./role-catalog.js";
import {JOBS,roleLabel} from "./jobs.js";
import {WORKER,CROP,LIVESTOCK,workerKey} from "./worker-catalog.js";
import {COLONY_SUPPLIES} from "./worker-colonies.js";
import {hostile} from "./factions.js";
export function createWorkforceUI({world,system,ActionFormData,ModalFormData,workforce,getVillages}){
 const forms=new Set(),bindings=new Map(),say=(p,t)=>p.sendMessage("§6[Living Villages]§r "+t);
 const context=(p,v)=>!!v&&p?.isValid&&p.dimension.id==="minecraft:overworld"&&!hostile(v)&&!v.defeated&&!workforce.isDisabled();
 async function select(player,title,items,label){let page=0;while(player.isValid){const shown=items.slice(page*10,page*10+10),form=new ActionFormData().title(title).body(`Page ${page+1}/${Math.max(1,Math.ceil(items.length/10))}`);for(const item of shown)form.button(label(item));if((page+1)*10<items.length)form.button("Next page");if(page>0)form.button("Previous page");const result=await form.show(player);if(result.canceled)return;const i=result.selection;if(i<shown.length)return shown[i];if(i===shown.length&&(page+1)*10<items.length)page++;else page--;}}
 function bind(player,v,worker){bindings.set(player.id,{village:v.id,worker:worker?.id??null,expires:world.getAbsoluteTime()+2400});say(player,"Sneak and interact with the chest/barrel you want to use. This links its real contents; players may freely add or remove items.");}
 async function cropNumber(player,v,title,min,max){
  let value=24;
  while(context(player,v)){
   const deltas=[1,8,64,512,-1,-8,-64,-512];
   const form=new ActionFormData().title(title).body(`Value ${value}; range ${min}–${max}`).button('Use '+value);
   for(const n of deltas)form.button((n>0?'+':'')+n);
   const result=await form.show(player);if(result.canceled||!context(player,v))return;
   if(result.selection===0)return value;
   const delta=deltas[result.selection-1];if(delta===undefined)return;value=Math.max(min,Math.min(max,value+delta));
  }
 }
 async function cropOrders(player,v,r){
  if(r.role!=="farmer")throw Error("Assign a Farmer first");
  const chosen=await select(player,'First crop',Object.keys(CROP),c=>c);if(!chosen||!context(player,v))return;
  const mode=await select(player,'Harvest-cycle rotation',['single','pair','four'],m=>({single:'Only this crop',pair:'Choose a second crop',four:'All four crops in order'})[m]);if(!mode||!context(player,v))return;
  let crops=[chosen];if(mode==='pair'){const second=await select(player,'Next crop',Object.keys(CROP).filter(c=>c!==chosen),c=>c);if(!second)return;crops.push(second);}else if(mode==='four'){while(crops.length<4){const next=await select(player,'Next crop in rotation',Object.keys(CROP).filter(c=>!crops.includes(c)),c=>c);if(!next||!context(player,v))return;crops.push(next);}}
  let quota=await select(player,'Native produce per crop order',[24,64,128,256,'custom'],String);if(quota==='custom')quota=await cropNumber(player,v,'Produce quota',1,4096);if(quota===undefined||!context(player,v))return;
  let reserve=await select(player,'Keep planting items before export',[24,32,64,16,0,'custom'],String);if(reserve==='custom')reserve=await cropNumber(player,v,'Planting-item export reserve',0,64);if(reserve===undefined||!context(player,v))return;
  const repeat=await select(player,'After the last crop',['once','repeat'],String);if(!repeat||!context(player,v))return;
  const resident=v.residents.find(current=>current.id===r.id);if(!resident||resident.role!=='farmer')throw Error('Farmer assignment changed');
  const job=workforce.getJob(v,resident);workforce.api.put(requestCropPlan(job,cropPlan(crops,quota,reserve,repeat==='repeat')));
  say(player,'Crop order saved. Mature old crops are harvested before rotation; immature and player crops stay. Supply a hoe, water bucket, planting stock and accessible storage. '+cropSummary(workforce.records.get(r.id).cropPlan));
 }
 async function gardenOrders(player,v,r){
  if(!['gardener','herbalist'].includes(r.role))throw Error('Assign a Gardener or Herbalist first');
  const plant=await select(player,'Public garden planting',Object.keys(GARDEN_PLANTS).filter(p=>r.role!=='herbalist'||['poppy','dandelion'].includes(p)),String);if(!plant||!context(player,v))return;
  const reserve=await select(player,'Keep planting stock before export',[8,16,32,64],String);if(!reserve||!context(player,v))return;
  const resident=v.residents.find(t=>t.id===r.id);if(!resident)throw Error('Resident changed');
  workforce.refreshBudget();const p=player.location;
  workforce.production.registerGarden(workforce.getJob(v,resident),v,{x:Math.floor(p.x),y:Math.floor(p.y),z:Math.floor(p.z)},plant,reserve);
  say(player,'Registered the four empty corners of a 3 by 3 bed starting at your feet toward +X/+Z. Supply ordinary hoe and planting stock. Player edits retire a cell. Use Service orders for surplus ingredient/decoration deliveries.');
 }
 function ranchPoint(raw){const values=String(raw).trim().split(/[ ,]+/).map(Number);if(values.length!==3||values.some(n=>!Number.isSafeInteger(n)))throw Error('Use three integer coordinates: x y z');return {x:values[0],y:values[1],z:values[2]};}
 async function rancherOrders(player,v,resident,authority){
  if(!authority&&resident.role!=='rancher')throw Error('Assign a Rancher first');
  const current=authority??workforce.rancher.forStaff(resident.id),items=current?['order','cancel','recipient','staff','settle','retire']:['register'];
  const choice=await select(player,'Rancher livestock orders',items,k=>({register:'Authorize existing herd and paddock',order:'Wool / naturally laid egg order',cancel:'Cancel new production; keep real cargo',recipient:'Bind an existing replacement produce cart',staff:'Assign living housed replacement Rancher',settle:'Release external/missing drop claims without replacement',retire:'Retire only settled native custody'})[k]);if(!choice||!context(player,v))return;
  workforce.refreshBudget();
  if(choice==='register'){
   const species=await select(player,'Existing livestock species',Object.keys(LIVESTOCK),String);if(!species||!context(player,v))return;
   const answer=await new ModalFormData().title('Authorize existing herd').textField('Interior minimum: x y z','2 64 2').textField('Interior maximum: x y z','8 64 8').textField('Existing hay/cauldron/barrel station: x y z','1 64 10').textField('Population limit','12',{defaultValue:species==='chicken'?'16':'12'}).textField('Adult breeding reserve','2',{defaultValue:'2'}).textField('Feed reserve','2',{defaultValue:'2'}).textField('Optional existing shear dispenser: x y z','1 64 3').textField('Optional empty power cell behind dispenser: x y z','0 64 3').show(player);
   if(answer.canceled||!context(player,v))return;const [min,max,station,limit,stock,feed,dispenser,power]=answer.formValues;
   const r=v.residents.find(x=>x.id===resident.id);if(!r||r.role!=='rancher')throw Error('Rancher assignment changed');workforce.refreshBudget();
   const id=workforce.rancher.register(player,v,r,{species,min:ranchPoint(min),max:ranchPoint(max),station:ranchPoint(station),limit:Number(limit),breedingReserve:Number(stock),feedReserve:Number(feed),shear:String(dispenser).trim()?{dispenser:ranchPoint(dispenser),power:ranchPoint(power)}:null});
   say(player,'Authorized existing native identities: '+id+'. Home/station and enclosed level paddock are required. The original chest minecart is the real supply/output recipient. Milk and breeding orders are not available yet. Livestock keeps its natural behavior.');return;
  }
  if(choice==='order'){const action=await select(player,'Native produce',['wool','eggs'],String);if(!action||!context(player,v))return;const count=await cropNumber(player,v,'Actual native produce quota',1,4096);if(count===undefined||!context(player,v))return;workforce.refreshBudget();workforce.rancher.order(player,current.herd.id,action,count);}
  else if(choice==='cancel')workforce.rancher.cancel(player,current.herd.id);
  else if(choice==='recipient')workforce.rancher.bindRecipient(player,current.herd.id);
  else if(choice==='settle')workforce.rancher.settleDrops(player,current.herd.id);
  else if(choice==='retire')workforce.rancher.retire(player,current.herd.id);
  else if(choice==='staff'){const r=await select(player,'Existing replacement Rancher',v.residents.filter(r=>r.role==='rancher'&&r.id!==resident.id),r=>r.name??r.id);if(r&&context(player,v)){workforce.refreshBudget();workforce.rancher.reassign(player,current.herd.id,v,r);}}
  say(player,workforce.rancher.status(workforce.rancher.records.get(current.herd.id)?.herd.staff??resident.id));
 }
 async function herdRecovery(player,v){
  const owned=[...workforce.rancher.records.values()].filter(r=>r.herd.village===v.id&&r.herd.authorizedBy===player.id&&r.state!=='retired');
  const chosen=await select(player,'Original Rancher herds / retained cargo',owned,r=>`${r.herd.id}: ${r.herd.species} — ${r.reason||r.action}`);if(!chosen||!context(player,v))return;
  // Authority remains reachable even when entityDie removed the old staff
  // from the living roster. Each mutation still authenticates the original owner.
  await rancherOrders(player,v,{id:chosen.herd.staff,role:'rancher'},chosen);
 }
 async function explorerOrders(player,v,r){
  if(r.role!=='explorer')throw Error('Assign an Explorer first');
  const objective=await select(player,'Expedition objective',EXPLORER_OBJECTIVES,String);if(!objective||!context(player,v))return;
  const direction=await select(player,'Loaded-world bearing',[0,1,2,3],i=>['North','East','South','West'][i]);if(direction===undefined||!context(player,v))return;
  const budget=await select(player,'Maximum outward steps',[64,256,1000],n=>n+' steps: '+(1+2*Math.floor(n/16))+' bread, '+(1+Math.floor(n/16))+' torches');if(!budget||!context(player,v))return;
  const current=v.residents.find(t=>t.id===r.id);if(!current||current.role!=='explorer')throw Error('Explorer assignment changed');
  workforce.refreshBudget();const job=workforce.getJob(v,current),actor=world.getEntity(r.id);
  workforce.exploration.expeditions.configure(job,v,actor,objective,direction,budget);
  say(player,'Expedition queued: carry ordinary shovel, compass, writable book, 9 bread, 5 torches, 1 paper and 1 ink sac. Link an accessible recovery/archive store; departure must be within eight blocks. A housed Explorer walks the selected bounded outward budget and retraces them. The real book goes to the archive; read delivered evidence in supply orders.');
 }
 async function editWorker(player,v,r){
  r=v.residents.find(current=>current.id===r.id);if(!r)return;
  const job=workforce.records.get(r.id),actor=world.getEntity(r.id),counts=actor?.isValid?workforce.stores.counts([{entity:r.id}]):{},summary=Object.entries(counts).map(([id,n])=>`${n} ${id.replace("minecraft:","")}`).join(", ");
  const upgrade=job?.upgradePlan,upgradeSummary=upgrade?`\nUpgrade: ${upgrade.kind.replaceAll("_"," ")}\nSupplies: ${Object.entries(upgrade.inputs).map(([id,n])=>`${n} ${id.replace("minecraft:","").replaceAll("_"," ")}`).join(", ")}`:"";
  const form=new ActionFormData().title(r.name??roleLabel(r.role)).body(`${roleLabel(r.role)}\n${workforce.statuses.get(r.id)??"Waiting for a loaded work area"}\nCarried pack: ${summary||"empty / unloaded"}${upgradeSummary}\n${cropSummary(job?.cropPlan)}\n${r.role==='rancher'?workforce.rancher.status(r.id):''}\n${mineReport(job?.task)}\nPersonal store: ${job?.store?workerKey(job.store):"automatic / communal"}\n\nOriginal vanilla villagers keep their native profession and trades. Managed custom residents can change roles without replacing their entity.`).button("Change profession").button("Link personal chest/barrel").button("Choose crop").button("Choose mine pattern").button("Rancher herd / native produce / custody").button("Clear current work order").button("Cancel settlement expedition").button("Farmer crop orders / rotation / seed reserve").button("Register public garden at my feet").button("Explorer expedition objective / bearing").button("Read Explorer archive findings");
  const shownRole=r.role;
  if(shownRole==='lumberjack')form.button("Assign forest tree • Lumberjack");
  if(shownRole==='miner')form.button("Miner: excavate one block east of my feet");
  const result=await form.show(player);
  if(result.canceled||!context(player,v))return;r=v.residents.find(current=>current.id===r.id);if(!r)return;
  if(result.selection===11&&r.role!==shownRole)throw Error('Worker profession changed; reopen the work order');
  if(result.selection===11&&shownRole==='lumberjack'){
   bindings.set(player.id,{village:v.id,timber:r.id,expires:world.getAbsoluteTime()+2400});
   say(player,"Sneak and interact with the lowest log of one isolated tree. Give the worker an axe, bed and timber store.");
  }
  else if(result.selection===11){
   if(player.dimension.id!=='minecraft:overworld'||r.role!=='miner')throw Error('Choose an Overworld Miner');
   const site={x:Math.floor(player.location.x),y:Math.floor(player.location.y),z:Math.floor(player.location.z)};
   if(Math.hypot(site.x-v.center.x,site.z-v.center.z)>64)throw Error('Commission within 64 blocks of town');
   const current=workforce.getJob(v,r);
   if(workforce.api.protect({...site,x:site.x+1},r.id)||workforce.api.placedAt({...site,x:site.x+1}))
    throw Error('Choose an unclaimed natural block outside player edits');
   workforce.api.put(excavation(current,site,workforce.read));
   say(player,'One east face commissioned. Keep the entrance clear for a torch and overhead oak brace.');
  }else if(result.selection===9){await explorerOrders(player,v,r);}
  else if(result.selection===10){say(player,JSON.stringify(workforce.exploration.expeditions.reports(workforce.exploration.trailsFor(v.id))));}
  else if(result.selection===0){const role=await select(player,"Choose profession",mayorRoleIds(),id=>roleLabel(id)+(id==="quarry_operator"&&!workforce.config(v).quarryLicense?" (license locked)":""));if(role&&context(player,v)&&v.residents.some(current=>current.id===r.id))workforce.assign(v,r,role);}
  else if(result.selection===1){if(r.role==="citizen")throw Error("Assign a profession before linking its store");bind(player,v,r);}
  else if(result.selection===8){await gardenOrders(player,v,r);}
  else if(result.selection===4){await rancherOrders(player,v,r);}
  else if(result.selection===7||(result.selection===2&&r.role==="farmer")){await cropOrders(player,v,r);}
  else if([2,3,4].includes(result.selection)){
   const field=result.selection===2?"crop":result.selection===3?"pattern":"animal",values=field==="crop"?Object.keys(CROP):field==="pattern"?["branch","gallery","straight"]:Object.keys(LIVESTOCK),choice=await select(player,"Choose "+field,values,id=>id);
   if(choice){r=v.residents.find(current=>current.id===r.id);if(!r)return;if(r.role==="citizen")throw Error("Assign a profession before setting a work order");if(!context(player,v)||!v.residents.some(current=>current.id===r.id))return;const current=workforce.getJob(v,r);if(current.pending||current.infraReceipt||current.birth||current.colony)throw Error("Finish pending work before changing its assignment");if(current.task)throw Error("Clear this work order first; its old plot or tunnels stay in the world");workforce.api.put({...current,[field]:choice});}
  }else if(result.selection===5){if(r.role==="citizen")throw Error("This citizen has no work order");const current=workforce.getJob(v,r);if(current.timberDelivery||current.pending)throw Error("Finish native work and cargo delivery before clearing");if(current.surveyActive){const trail=workforce.exploration.getTrail(current.task?.trail);if(trail?.survey?.stage!=="delivered")throw Error("Return and deliver retained findings before clearing the expedition");workforce.api.put({...current,task:null,surveyActive:false,clerkCancelWork:"task"});return;}if(workforce.rancher.forStaff(r.id))throw Error('Registered Rancher custody persists; use Rancher cancel or retire controls');if(current.garden)throw Error("Registered gardens keep their plot and native journal");if(current.cropPlan)throw Error("Configured farmer fields retain their journal and plot; change Crop orders instead");if(current.pending||current.infraReceipt||current.birth||current.colony)throw Error("Finish pending work before clearing the order");workforce.api.put({...current,task:null,nav:null,upgradePlan:null,...(current.role==="lumberjack"?{renewal:null}:{}),clerkCancelWork:"task"});say(player,"Work order cleared. Existing fields, tunnels, machines and stored items stay in the world.");}

  else if(result.selection===6)workforce.api.colonies.cancel(workforce.getJob(v,r),v);
 }
 async function stockMenu(player,v){
  workforce.refreshBudget();const report=workforce.stock(v);
  const lines=report.map((s,i)=>`${i+1}. ${workerKey(s.at)} · ${s.rule.category}\n${s.error??Object.entries(s.counts).map(([id,n])=>n+' '+id).join(', ')}\n`+s.orders.map(o=>`${o.item}: observed ${o.observed??'unknown'}, shortage ${o.shortage??'unknown'}, surplus ${o.surplus??'unknown'} (target ${o.min}–${o.max})`).join('\n')).join('\n\n');
  say(player,lines||'Explicitly link public stores first.');
  const selected=await select(player,'Public stock orders — live, no shop credit',report,s=>workerKey(s.at)+' · '+s.rule.category);
  if(!selected||!context(player,v))return;
  const form=await new ModalFormData().title('Storekeeper public stock').dropdown('Category',STORE_CATEGORIES,{defaultValueIndex:STORE_CATEGORIES.indexOf(selected.rule.category)}).textField('Native item ID (blank changes category only)','minecraft:wheat').textField('Minimum stock','0',{defaultValue:'16'}).textField('Maximum reserve / surplus threshold','0',{defaultValue:'64'}).show(player);
  if(form.canceled||!context(player,v))return;
  const [categoryIndex,raw,minText,maxText]=form.formValues,item=String(raw).trim(),min=Number(minText),max=Number(maxText),s=workforce.config(v),store=workerKey(selected.at);
  const rules=(s.stockRules??[]).map(r=>({...r,targets:r.targets.map(t=>({...t}))})),rule=rules.find(r=>r.store===store)??{store,category:'all',targets:[]};
  rule.category=STORE_CATEGORIES[categoryIndex];if(item){new workforce.api.ItemStack(item,1);rule.targets=rule.targets.filter(t=>t.item!==item);if(max!==0)rule.targets.push({item,min,max});else if(min!==0)throw Error('Minimum must be zero when removing a target');}
  if(!rules.includes(rule))rules.push(rule);validateStockRules(rules);workforce.configure(v,{stockRules:rules});say(player,'Stock rules saved. Zero/zero removes an item target. Whole stacks stay put when the target cannot accept all items.');
 }
 async function clerkMenu(player,v){
  workforce.refreshBudget();const report=workforce.clerk.report(v);say(player,report.text);
  const pages=Array.from({length:Math.max(1,ledgerRows(report.ledger).length)},(_,n)=>n);
  const page=await select(player,"Town Clerk records — report priority order",pages,n=>{const row=ledgerRows(report.ledger)[n];return (row?reportPriorityLabel(row.priority)+" · "+row.id:"Empty ledger");});if(page===undefined||!context(player,v))return;
  const text=ledgerPage(report.ledger,page),result=await new ActionFormData().title("Town Clerk ledger").body(text+"\n\nOne copy costs 1 paper, 1 book and 1 ink sac inside a reusable bundle. Leave an empty output slot. No supplies are needed just to read status.").button("Request a supplied physical copy").button("Set report priority (reports only)").button("Close").show(player);
  if(!result.canceled&&result.selection===0&&context(player,v))await serviceMenu(player,v,"clerk_copy",text);
  else if(!result.canceled&&result.selection===1&&context(player,v)){const row=ledgerRows(report.ledger)[page];if(!row)throw Error("Choose a retained record");const priority=await select(player,"Clerk report priority — never worker dispatch",REPORT_PRIORITIES,reportPriorityLabel);if(priority&&context(player,v)){workforce.clerk.priority(v,row.id,priority);say(player,"Report priority saved. Town reports and copy choices use it; worker dispatch and supplies are unchanged.");}}
 }
 async function pantryMenu(player,v){
  const rows=workforce.pantries.stock(v);
  const selected=await select(player,'Household pantries',[null,...rows],p=>p?`${p.home}: ${p.reason}\n${p.error??p.orders.map(t=>`${t.item} ${t.observed??'?'} / ${t.count}, shortage ${t.shortage??'?'}, reserved ${t.reserved}`).join('; ')}`:'Assign a household chest/barrel (explicit approval)');
  if(selected===undefined||!context(player,v))return;
  if(selected===null){const resident=await select(player,'Choose housed household',v.residents.filter(r=>r.home),r=>`${r.name??r.id} — ${pantryHome(v,r)}`);if(!resident||!context(player,v))return;bindings.set(player.id,{village:v.id,pantry:resident.id,expires:world.getAbsoluteTime()+2400});say(player,'You authorize this household pantry only: sneak/interact with a separate single chest or barrel within 32 blocks of its home. Set food targets afterward. Players retain free access.');return;}
  const action=await select(player,'Pantry controls',['target','confirm','retire','inspect','release'],s=>({target:'Set food target (0 removes)',confirm:'Reapprove saved pantry container after reload',retire:'Retire pantry and return all food',inspect:'I inspected custody / clear retired unavailable-staff intent',release:'Release drained retired assignment'})[s]);if(!action||!context(player,v))return;
  if(action==='confirm'){bindings.set(player.id,{village:v.id,pantryConfirm:selected.id,expires:world.getAbsoluteTime()+2400});say(player,'Inspect the original saved pantry, then sneak/interact with that exact chest/barrel to reapprove it. Saved household identity and food targets stay unchanged.');return;}
  if(action==='target'){const item=await select(player,'Approved food',PANTRY_FOOD,String);if(!item||!context(player,v))return;const result=await new ModalFormData().title('Household food target').textField('Target (0 removes; increases share 27 slots)','16',{defaultValue:String(selected.targets.find(t=>t.item===item)?.count??16)}).show(player);if(result.canceled||!context(player,v))return;workforce.pantries.target(selected.id,item,Number(result.formValues[0]));}
  else if(action==='inspect')workforce.pantries.inspect(selected.id,player.id);
  else workforce.pantries[action](selected.id);
  say(player,'Pantry instruction saved. Only real native food moves; no automatic meal consumption. Whole stacks must fit targets; surplus stacks return intact. Load original staff and endpoints to resume.');
 }
 async function serviceMenu(player,v,chosenService,clerkText){
  if(workforce.services.errors.length)say(player,"Unsupported saved service records are paused and preserved. No original items will be recreated or moved.");
  const orders=[...workforce.services.records.values()].filter(o=>o.village===v.id);
  const choice=chosenService?null:await select(player,"Service orders",[null,...orders],o=>o?`${o.id}: ${o.state} — ${o.reason}`:"New delivery, milling, baking or Tailor commission");

  if(!context(player,v)||choice===undefined)return;
  if(choice){
   const current=workforce.services.records.get(choice.id);if(!current)return;
   const finished=["completed","cancelled"].includes(current.state),inspect=current.service==='storekeeper_sort'&&current.state==='paused';
   const form=new ActionFormData().title(current.service==="tailor_commission"?"Tailor commission":HERBAL_RECIPES[current.service]?.name??(current.service==='miller_flour'?"Milling order":bakerOrder(current.service)?"Bakery food order":current.service==='baker_flour'?"Flour bread":"Depot delivery")).body(`${current.id}\n${['miller_flour','baker_flour','baker_bread'].includes(current.service)?workforce.processingReport(current)+'\n':''}Customer: ${current.customer??"legacy order"}\n${bakerOrder(current.service)?bakeryDescription(current.service):"Whole native stack delivery"}\n${current.state}: ${current.reason}\nProgress ${current.progress}/2\nSource ${workerKey(current.source)}, slot ${current.slot+1}\nOutput ${workerKey(current.destination)}${current.delivery?` — ${current.delivery.kind}: ${current.delivery.building}`:""}${current.reservation?`, reserved slot(s) ${(current.reservation.slots??[current.reservation.slot]).map(n=>n+1).join(", ")}`:""}\n\nUncertain handoffs never replay. Inspect both native stores; no replacement items are created.`).button(inspect?"I inspected both stores — acknowledge without replay":finished?"Archive finished order":current.delivery&&current.state==="prepared"?"Cancel delivery and return retained carrier":"Cancel before handoff");
   if(current.delivery&&!finished)form.button("I inspected the selected destination and seal — reapprove endpoint");
   const result=await form.show(player);
   if(!result.canceled&&context(player,v)){if(result.selection===1&&current.delivery&&!finished)workforce.services.approveDelivery(current.id);else if(inspect)workforce.services.acknowledge(current.id);else if(finished)workforce.services.archive(current.id);else workforce.services.cancel(current.id);}return;
  }
  const service=chosenService??await select(player,"Choose service",["tailor_commission","native_delivery","baker_bread","baker_flour","miller_flour",...Object.keys(BAKERY_RECIPES),...Object.keys(HERBAL_RECIPES)],s=>s==='tailor_commission'?"Tailor: supplied textiles, beds, banners or bandages":HERBAL_RECIPES[s]?.name??(s==='miller_flour'?"Mill: 3 wheat → 3 flour (native bundle)":s==='baker_flour'?"Bake: 3 flour → 1 bread (native bundle)":s==="native_delivery"?"Whole-stack depot delivery":bakeryDescription(s)));
  if(!service||!context(player,v))return;
  if(herbalService(service))say(player,HERBAL_RECIPES[service].name+": "+Object.entries(HERBAL_RECIPES[service].inputs).map(([id,n])=>n+" "+id).join(", ")+". Supply one complete reusable recipe bundle with internal output capacity.");
  let commission;
  if(service==='tailor_commission'){
   const kind=await select(player,'Commission',['textile','bed','banner','bandage'],x=>x);if(!kind||!context(player,v))return;
   const color=kind==='bandage'?'white':await select(player,'Wool / finished color',TEXTILE_COLORS,x=>x);if(!color||!context(player,v))return;
   const pattern=kind==='banner'?await select(player,'Native banner design',TEXTILE_PATTERNS,x=>x):'plain';if(!pattern||!context(player,v))return;
   commission={kind,color,pattern};say(player,'Craft a reusable Tailor Carrier with 2 leather + 2 string, or use a vanilla bundle. Put these plain inputs inside: '+Object.entries(textileRecipe(commission).inputs).map(([id,n])=>n+' '+id.replace('minecraft:','').replaceAll('_',' ')).join(', ')+'. Bandages are material only; no healing.');
  }
  const selected=await select(player,"Assigned staff",v.residents.filter(r=>r.kind==="custom"&&r.role!=="citizen"&&(!(bakerOrder(service)||service==='baker_flour')||r.role==="baker")&&(service!=='miller_flour'||r.role==='miller')&&(!herbalService(service)||r.role==='herbalist')&&(service!=='tailor_commission'||r.role==='tailor')&&(service!=='clerk_copy'||r.role==='clerk')),r=>r.name??r.id);if(!selected||!context(player,v))return;

  const r=v.residents.find(r=>r.id===selected.id);if(!r)return;
  const job=workforce.getJob(v,r),source=job.store;let delivery,sealSlot;
   const destinations=workforce.publicStores(v).filter(at=>{if(!herbalService(service))return true;try{clinicDestination(v,at,workforce.read,id=>world.getEntity(id));return true;}catch{return false;}});
   if(herbalService(service)&&!destinations.length)throw Error('Link a public clinic chest near an intact treatment station attended by a living Healer');
   let destination=herbalService(service)?await select(player,'Clinic demand: deliver to this public store',destinations,workerKey):destinations[0];
   if(!context(player,v))return;
  if(service==='tailor_commission'){
   delivery=await select(player,'Deliver to housing, clinic or commission container',tailorDestinations(v,workforce.publicStores(v)),t=>`${t.kind}: ${t.building}, container ${t.index+1}`);if(!delivery||!context(player,v))return;
   destination=delivery.at;workforce.refreshBudget();const target=workforce.stores.container(destination);
   sealSlot=await select(player,'Destination seal: separate empty crafted Tailor Carrier',Array.from({length:target.size},(_,n)=>n).filter(n=>target.getItem(n)?.typeId==='living_villages:tailor_carrier'),n=>`Seal slot ${n+1}`);if(sealSlot===undefined||!context(player,v))return;
  }
  if(!source||!destination)throw Error("Link a personal store and a separate communal output store first");
  workforce.refreshBudget();const inv=workforce.stores.container(source),slots=Array.from({length:inv.size},(_,n)=>n).filter(n=>inv.getItem(n));
  const slot=await select(player,service==='clerk_copy'?"Bundle or Tailor Carrier: 1 paper, 1 book, 1 ink sac":service==='tailor_commission'?"Tailor Carrier or vanilla bundle slot":herbalService(service)?"Complete Herbalist recipe bundle slot":["miller_flour","baker_flour"].includes(service)?"Ingredient bundle slot: three plain recipe ingredients":bakerOrder(service)?"Main ingredient bundle slot (cake: next 3 slots hold milk bundles)":"Move one whole native stack",slots,n=>{const item=inv.getItem(n);return `Slot ${n+1}: ${item?.amount??0} ${item?.nameTag||item?.typeId||"empty"}`;});

  if(slot===undefined||!context(player,v))return;
  const sequenceKey="living_villages:serviceSequence";let sequence=world.getDynamicProperty(sequenceKey)??0,id;
  do{if(!Number.isSafeInteger(sequence)||sequence>=Number.MAX_SAFE_INTEGER)throw Error("Service identity counter is unavailable; original stores preserved");id="delivery:"+(++sequence);}while(world.getDynamicProperty("living_villages:service_"+id)!==undefined);
  world.setDynamicProperty(sequenceKey,sequence);
  let policy={};
  if(service==='miller_flour'){
   const result=await new ModalFormData().title('Miller reserves and flour target').textField('Retain wheat seeds in grain store (0–3456)','16',{defaultValue:'16'}).textField('Emergency wheat after milling (0–3456)','16',{defaultValue:'16'}).textField('Flour stock target across linked stores (0–3456)','64',{defaultValue:'64'}).show(player);
   if(result.canceled||!context(player,v))return;
   const values=result.formValues.map(Number);if(values.some(n=>!Number.isInteger(n)||n<0||n>3456))throw Error('Use whole reserve/target counts 0–3456');
   policy={seedReserve:values[0],grainReserve:values[1],flourTarget:values[2]};
  }
  if(delivery){workforce.refreshBudget();delivery={...delivery,seal:sealTailorDestination(workforce.stores.container(destination),sealSlot,'seal:'+id)};}
  workforce.services.enqueue({...policy,id,village:v.id,staff:r.id,role:r.role,customer:player.name,service,...(service==="clerk_copy"?{clerkText}:{}),...(commission?{commission,delivery}:{}),definition:1,source:{...source},destination:{...destination},slot});
  if(delivery)workforce.services.approveDelivery(id);
  say(player,(service==='clerk_copy'?"Ledger copy requested. Writing supplies stay native until paid; collect the supplied bundle from output. ":service==='tailor_commission'?"Tailor commission queued; Tailor picks up your paid native carrier and walks to the selected sealed destination. Clear a walking route; bandages remain material only. ":herbalService(service)?"Clinic demand queued. "+HERBAL_RECIPES[service].effect+" ":bakeryBatch(service)?bakeryDescription(service)+' queued. Food and returned buckets travel in reusable bundles. ':service==='miller_flour'?'Milling order queued: 3 wheat → 3 flour, with configured reserves and target. ':service==='baker_flour'?'Flour bread queued: 3 flour → 1 bread. ':service==="baker_bread"?"Bread order queued: 3 real wheat → 1 bread in your reusable bundle. Unused ingredients stay inside; the whole bundle goes to output. ":"Depot delivery queued. ")+(service==='tailor_commission'?" Keep the ingredient store within eight blocks of the loom, and the selected destination loaded with a clear walking route and output slot.":" Keep staff within eight blocks of both accessible stores.")+" The selected service uses slot contents at handoff. Trades and free clinic care stay separate.");
 }
 async function menu(player,v){if(forms.has(player.id)||!context(player,v))return;forms.add(player.id);workforce.refreshBudget();
  try{
   const s=workforce.config(v),result=await new ActionFormData().title(v.name+" — Mayor").body(`Working professions: ${s.enabled?"enabled":"paused"}\nAutomatic job assignments: ${s.automatic?"on":"off"}\nInfrastructure upgrades: ${s.upgrades===false?"paused":"on"}\nQuarry Operator license: ${s.quarryLicense?"unlocked":"locked"}\n\nWorkers use real carried packs and native chest/barrel contents. Missing tools, seeds, fuel or room for output pauses work. Players may contribute or take supplies without a theft or reputation penalty. Terrain work and travel require loaded areas.`).button("Workers and professions").button("Link communal chest/barrel").button("Unlock Quarry Operators").button("Send a settlement team").button("Order an attack on an enemy settlement").button(s.automatic?"Disable automatic job assignment":"Enable automatic job assignment").button(s.enabled?"Pause working professions":"Enable working professions").button(s.upgrades===false?"Enable automatic upgrades":"Pause automatic upgrades").button("Read role catalog").button("Service orders").button("Storekeeper public stock / categories / targets").button("Household pantries / food orders").button("Town Clerk ledger and shortages").button("Rancher herds / recovery after staff loss").button("Road inspections and priority").show(player);

   if(result.canceled||!context(player,v))return;
   if(result.selection===0){const r=await select(player,"Settlement workers",v.residents.filter(r=>r.kind==="custom"),r=>`${r.name??r.id} — ${roleLabel(r.role)}`);if(r)await editWorker(player,v,r);}
   else if(result.selection===1)bind(player,v,null);
   else if(result.selection===2){
    if(workforce.config(v).quarryLicense){say(player,"Quarry Operators are already unlocked.");return;}
    const gate=WORKER.advanced;if(v.completed.length<gate.buildings||v.residents.filter(r=>r.home).length<gate.residents)throw Error("Requires 10 completed additions and 24 housed managed residents, plus 32 emeralds and 32 iron ingots");
    const mayor=v.residents.find(r=>r.role==="mayor");if(!mayor)throw Error("A resident Mayor is needed");const job=workforce.getJob(v,mayor);if(job.pending||job.licensePending)throw Error("The previous license payment is recovering");
    const slots=workforce.stores.plan([{entity:player.id},...workforce.publicStores(v)],gate.cost).slots;
    workforce.stores.commit(job,{slots,next:{licensePending:true}});workforce.configure(v,{quarryLicense:true});workforce.api.put({...workforce.records.get(job.id),licensePending:false});say(player,"Quarry Operator license unlocked. Assign a worker and supply a quarry controller, frame blocks, two chests and fuel.");
   }else if(result.selection===3){
    const sites=workforce.exploration.sites().filter(s=>s.from===v.id&&s.marked&&!s.claimed),site=await select(player,"Marked settlement sites",sites,s=>`${s.id}: ${s.at.join(", ")}`);if(!site)return;
    const r=await select(player,"Choose an idle Pioneer",v.residents.filter(r=>r.role==="pioneer"),r=>r.name??r.id);if(!r)return;
    const cost={...COLONY_SUPPLIES};delete cost.oak_log;cost[(v.palette?.wood??"oak")+"_log"]=64;
    const confirm=await new ActionFormData().title("Settlement team supplies").body(Object.entries(cost).map(([id,n])=>`${n} ${id.replaceAll("_"," ")}`).join("\n")+"\n\nThe Pioneer carries these real supplies. Four settlers assemble and walk the narrow trail. Unloaded or blocked routes pause the journey. Two small houses and a market start the new settlement; tools and seeds remain in its starter depot.").button("Load supplies and send team").show(player);
    if(!confirm.canceled&&context(player,v)&&v.residents.some(current=>current.id===r.id)&&r.role==="pioneer")workforce.api.colonies.send(workforce.getJob(v,v.residents.find(current=>current.id===r.id)),v,site);
   }else if(result.selection===4){const r=await select(player,"Choose a Raider",v.residents.filter(r=>r.role==="raider"),r=>r.name??r.id);if(!r)return;const target=await select(player,"Enemy settlement",getVillages().filter(t=>hostile(t)&&!t.defeated),t=>t.name);if(target){const job=workforce.getJob(v,r);workforce.api.put({...job,attackTarget:target.id,attackCursor:0});say(player,"Attack ordered. The Raider needs a surveyed walking connection and loaded terrain.");}}
   else if(result.selection===5)workforce.configure(v,{automatic:!s.automatic});
   else if(result.selection===6)workforce.configure(v,{enabled:!s.enabled});
   else if(result.selection===7)workforce.configure(v,{upgrades:s.upgrades===false});
   else if(result.selection===8){const role=await select(player,"Role catalog — read only",[...ROLE_CATALOG.roles.filter(role=>role.kind==="special"),...ROLE_CATALOG.roles.filter(role=>role.kind==="profession")],role=>role.name+(role.kind==="special"?" — special role":" — profession"));if(role&&context(player,v))await new ActionFormData().title(role.name).body(`${role.assignment}\n\n${role.bedrock.description}\n\nJava preview: ${role.java.description}`).button("Close").show(player);}
   else if(result.selection===9)await serviceMenu(player,v);
   else if(result.selection===10)await stockMenu(player,v);
   else if(result.selection===11)await pantryMenu(player,v);
   else if(result.selection===12)await clerkMenu(player,v);

   else if(result.selection===13)await herdRecovery(player,v);
   else if(result.selection===14){
    const reports=workforce.exploration.roadsFor(v).map(r=>
     `${r.from} → ${r.to} · ${r.dirty?'Damage reported':r.ready?'Open':'Building'} · ${r.traffic??0} recent passes · ${r.inspections??0} visits · ${r.damageReports??0} damage reports`);
    const answer=await new ActionFormData().title("Road inspections").body(
     "Priority: "+(s.busyRoads===false?"Rotating":"Busy roads first")+"\n"+(reports.join("\n")||"Waiting for a surveyed connection")
    ).button(s.busyRoads===false?"Prioritize busy roads":"Rotate evenly").show(player);
    if(!answer.canceled&&context(player,v))workforce.configure(v,{busyRoads:s.busyRoads===false});
   }
  }catch(error){say(player,String(error.message??error));}finally{forms.delete(player.id);}
 }
 function entityInteraction(event){const villages=getVillages();if(!villages)return false;const v=villages.find(v=>v.residents.some(r=>r.id===event.target.id));if(!v)return false;const r=v.residents.find(r=>r.id===event.target.id);
  if(!context(event.player,v))return false;
  if(r.role==="mayor"&&!event.player.isSneaking){event.cancel=true;system.run(()=>menu(event.player,v));return true;}
  if(JOBS[r.role]?.offers.length===0&&!event.player.isSneaking){event.cancel=true;system.run(async()=>{if(forms.has(event.player.id))return;forms.add(event.player.id);try{workforce.refreshBudget();await editWorker(event.player,v,r);}catch(error){say(event.player,String(error.message??error));}finally{forms.delete(event.player.id);}});return true;}
  return false;
 }
 function blockInteraction(event){const binding=bindings.get(event.player.id);if(!binding||!event.player.isSneaking)return false;event.cancel=true;
  const at={...event.block.location},player=event.player,dimension=event.block.dimension.id;system.run(()=>{try{
   bindings.delete(player.id);if(world.getAbsoluteTime()>binding.expires)throw Error("Supply link expired; speak to the Mayor again");const v=getVillages().find(v=>v.id===binding.village);if(!context(player,v)||!v||Math.hypot(at.x-v.center.x,at.z-v.center.z)>192)throw Error("Choose a store near this settlement");
   workforce.refreshBudget();
   if(binding.timber){
    if(player.dimension.id!=="minecraft:overworld"||player.dimension.id!==dimension)
     throw Error("Mark a tree in the Overworld");
    const r=v.residents.find(r=>r.id===binding.timber&&r.role==="lumberjack");
    if(!r)throw Error("Lumberjack assignment changed");
    workforce.production.assignTree(workforce.getJob(v,r),v,at);
    say(player,"One renewable tree marked. Leave the area loaded. An Arborist can replant once you remove the stump.");
    return;
   }
   workforce.stores.container(at);if(!binding.pantry&&!binding.pantryConfirm&&workforce.pantries.isPantry(at))throw Error("Assigned pantry: choose a separate supply store");
   if(binding.pantryConfirm){workforce.pantries.confirm(binding.pantryConfirm,at,player.id);}
   else if(binding.pantry){const r=v.residents.find(r=>r.id===binding.pantry);if(!r)throw Error('Household resident moved');workforce.pantries.assign(v,r,at,player.id);}
   else if(binding.worker){const r=v.residents.find(r=>r.id===binding.worker);if(!r)throw Error("Worker no longer belongs to this settlement");const job=workforce.getJob(v,r);if(job.pending||job.garden)throw Error("Registered gardens retain the original recovery store; finish pending custody first");workforce.api.put({...job,store:at});}
   else{const list=workforce.publicStores(v);if(!list.some(p=>workerKey(p)===workerKey(at)))list.push(at);workforce.configure(v,{public:list});}
   say(player,"Supply store linked. Its native contents remain freely accessible.");
  }catch(error){say(player,String(error.message??error));}});return true;
 }
 return {menu,services:serviceMenu,entityInteraction,blockInteraction};
}
