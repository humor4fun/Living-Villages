import {GARDEN_PLANTS} from './gardener.js';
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
  if(r.role!=='gardener')throw Error('Assign a Gardener first');
  const plant=await select(player,'Public garden planting',Object.keys(GARDEN_PLANTS),String);if(!plant||!context(player,v))return;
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
 async function editWorker(player,v,r){
  r=v.residents.find(current=>current.id===r.id);if(!r)return;
  const job=workforce.records.get(r.id),actor=world.getEntity(r.id),counts=actor?.isValid?workforce.stores.counts([{entity:r.id}]):{},summary=Object.entries(counts).map(([id,n])=>`${n} ${id.replace("minecraft:","")}`).join(", ");
  const upgrade=job?.upgradePlan,upgradeSummary=upgrade?`\nUpgrade: ${upgrade.kind.replaceAll("_"," ")}\nSupplies: ${Object.entries(upgrade.inputs).map(([id,n])=>`${n} ${id.replace("minecraft:","").replaceAll("_"," ")}`).join(", ")}`:"";
  const result=await new ActionFormData().title(r.name??roleLabel(r.role)).body(`${roleLabel(r.role)}\n${workforce.statuses.get(r.id)??"Waiting for a loaded work area"}\nCarried pack: ${summary||"empty / unloaded"}${upgradeSummary}\n${cropSummary(job?.cropPlan)}\n${r.role==='rancher'?workforce.rancher.status(r.id):''}\nPersonal store: ${job?.store?workerKey(job.store):"automatic / communal"}\n\nOriginal vanilla villagers keep their native profession and trades. Managed custom residents can change roles without replacing their entity.`).button("Change profession").button("Link personal chest/barrel").button("Choose crop").button("Choose mine pattern").button("Rancher herd / native produce / custody").button("Clear current work order").button("Cancel settlement expedition").button("Farmer crop orders / rotation / seed reserve").button("Register public garden at my feet").show(player);
  if(result.canceled||!context(player,v))return;r=v.residents.find(current=>current.id===r.id);if(!r)return;
  if(result.selection===0){const role=await select(player,"Choose profession",mayorRoleIds(),id=>roleLabel(id)+(id==="quarry_operator"&&!workforce.config(v).quarryLicense?" (license locked)":""));if(role&&context(player,v)&&v.residents.some(current=>current.id===r.id))workforce.assign(v,r,role);}
  else if(result.selection===1){if(r.role==="citizen")throw Error("Assign a profession before linking its store");bind(player,v,r);}
  else if(result.selection===8){await gardenOrders(player,v,r);}
  else if(result.selection===4){await rancherOrders(player,v,r);}
  else if(result.selection===7||(result.selection===2&&r.role==="farmer")){await cropOrders(player,v,r);}
  else if([2,3,4].includes(result.selection)){
   const field=result.selection===2?"crop":result.selection===3?"pattern":"animal",values=field==="crop"?Object.keys(CROP):field==="pattern"?["branch","gallery","straight"]:Object.keys(LIVESTOCK),choice=await select(player,"Choose "+field,values,id=>id);
   if(choice){r=v.residents.find(current=>current.id===r.id);if(!r)return;if(r.role==="citizen")throw Error("Assign a profession before setting a work order");if(!context(player,v)||!v.residents.some(current=>current.id===r.id))return;const current=workforce.getJob(v,r);if(current.pending||current.infraReceipt||current.birth||current.colony)throw Error("Finish pending work before changing its assignment");if(current.task)throw Error("Clear this work order first; its old plot or tunnels stay in the world");workforce.api.put({...current,[field]:choice});}
  }else if(result.selection===5){if(r.role==="citizen")throw Error("This citizen has no work order");const current=workforce.getJob(v,r);if(current.garden)throw Error("Registered gardens keep their plot and native journal");if(workforce.rancher.forStaff(r.id))throw Error("Registered Rancher custody persists; use Rancher cancel or retire controls");if(current.cropPlan)throw Error("Configured farmer fields retain their journal and plot; change Crop orders instead");if(current.pending||current.infraReceipt||current.birth||current.colony)throw Error("Finish pending work before clearing the order");workforce.api.put({...current,task:null,nav:null,upgradePlan:null});say(player,"Work order cleared. Existing fields, tunnels, machines and stored items stay in the world.");}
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
 async function serviceMenu(player,v){
  if(workforce.services.errors.length)say(player,"Unsupported saved service records are paused and preserved. No original items will be recreated or moved.");
  const orders=[...workforce.services.records.values()].filter(o=>o.village===v.id);
  const choice=await select(player,"Service orders",[null,...orders],o=>o?`${o.id}: ${o.state} — ${o.reason}`:"New depot delivery or bread food order");
  if(!context(player,v)||choice===undefined)return;
  if(choice){
   const current=workforce.services.records.get(choice.id);if(!current)return;
   const finished=["completed","cancelled"].includes(current.state),inspect=current.service==='storekeeper_sort'&&current.state==='paused';
   const result=await new ActionFormData().title(current.service==="baker_bread"?"Bread food order":"Depot delivery").body(`${current.id}\n${current.state}: ${current.reason}\nProgress ${current.progress}/2\nSource ${workerKey(current.source)}, slot ${current.slot+1}\nOutput ${workerKey(current.destination)}${current.reservation?`, reserved slot ${current.reservation.slot+1}`:""}\n\nUncertain handoffs never replay. Inspect both native stores; no replacement items are created.`).button(inspect?"I inspected both stores — acknowledge without replay":finished?"Archive finished order":"Cancel before handoff").show(player);
   if(!result.canceled&&context(player,v)){if(inspect)workforce.services.acknowledge(current.id);else if(finished)workforce.services.archive(current.id);else workforce.services.cancel(current.id);}return;
  }
  const service=await select(player,"Choose service",["native_delivery","baker_bread"],s=>s==="baker_bread"?"Food order: 3 wheat in a reusable bundle → 1 bread":"Whole-stack depot delivery");
  if(!service||!context(player,v))return;
  const selected=await select(player,"Assigned staff",v.residents.filter(r=>r.kind==="custom"&&r.role!=="citizen"&&(service!=="baker_bread"||r.role==="baker")),r=>r.name??r.id);if(!selected||!context(player,v))return;
  const r=v.residents.find(r=>r.id===selected.id);if(!r)return;
  const job=workforce.getJob(v,r),source=job.store,destination=workforce.publicStores(v)[0];
  if(!source||!destination)throw Error("Link a personal store and a separate communal output store first");
  workforce.refreshBudget();const inv=workforce.stores.container(source),slots=Array.from({length:inv.size},(_,n)=>n).filter(n=>inv.getItem(n));
  const slot=await select(player,service==="baker_bread"?"Ingredient bundle slot: 3 plain wheat inside":"Move one whole native stack",slots,n=>{const item=inv.getItem(n);return `Slot ${n+1}: ${item?.amount??0} ${item?.nameTag||item?.typeId||"empty"}`;});
  if(slot===undefined||!context(player,v))return;
  const sequenceKey="living_villages:serviceSequence";let sequence=world.getDynamicProperty(sequenceKey)??0,id;
  do{if(!Number.isSafeInteger(sequence)||sequence>=Number.MAX_SAFE_INTEGER)throw Error("Service identity counter is unavailable; original stores preserved");id="delivery:"+(++sequence);}while(world.getDynamicProperty("living_villages:service_"+id)!==undefined);
  world.setDynamicProperty(sequenceKey,sequence);
  workforce.services.enqueue({id,village:v.id,staff:r.id,role:r.role,service,definition:1,source:{...source},destination:{...destination},slot});
  say(player,(service==="baker_bread"?"Bread order queued: 3 real wheat → 1 bread in your reusable bundle. Unused ingredients stay inside; the whole bundle goes to output. ":"Depot delivery queued. ")+" Keep staff within eight blocks of both accessible stores. The selected service uses slot contents at handoff. Trades and free clinic care stay separate.");
 }
 async function menu(player,v){if(forms.has(player.id)||!context(player,v))return;forms.add(player.id);workforce.refreshBudget();
  try{
   const s=workforce.config(v),result=await new ActionFormData().title(v.name+" — Mayor").body(`Working professions: ${s.enabled?"enabled":"paused"}\nAutomatic job assignments: ${s.automatic?"on":"off"}\nInfrastructure upgrades: ${s.upgrades===false?"paused":"on"}\nQuarry Operator license: ${s.quarryLicense?"unlocked":"locked"}\n\nWorkers use real carried packs and native chest/barrel contents. Missing tools, seeds, fuel or room for output pauses work. Players may contribute or take supplies without a theft or reputation penalty. Terrain work and travel require loaded areas.`).button("Workers and professions").button("Link communal chest/barrel").button("Unlock Quarry Operators").button("Send a settlement team").button("Order an attack on an enemy settlement").button(s.automatic?"Disable automatic job assignment":"Enable automatic job assignment").button(s.enabled?"Pause working professions":"Enable working professions").button(s.upgrades===false?"Enable automatic upgrades":"Pause automatic upgrades").button("Read role catalog").button("Service orders").button("Storekeeper public stock / categories / targets").button("Rancher herds / recovery after staff loss").show(player);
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
   else if(result.selection===11)await herdRecovery(player,v);
  }catch(error){say(player,String(error.message??error));}finally{forms.delete(player.id);}
 }
 function entityInteraction(event){const villages=getVillages();if(!villages)return false;const v=villages.find(v=>v.residents.some(r=>r.id===event.target.id));if(!v)return false;const r=v.residents.find(r=>r.id===event.target.id);
  if(!context(event.player,v))return false;
  if(r.role==="mayor"&&!event.player.isSneaking){event.cancel=true;system.run(()=>menu(event.player,v));return true;}
  if(JOBS[r.role]?.offers.length===0&&!event.player.isSneaking){event.cancel=true;system.run(async()=>{if(forms.has(event.player.id))return;forms.add(event.player.id);try{workforce.refreshBudget();await editWorker(event.player,v,r);}catch(error){say(event.player,String(error.message??error));}finally{forms.delete(event.player.id);}});return true;}
  return false;
 }
 function blockInteraction(event){const binding=bindings.get(event.player.id);if(!binding||!event.player.isSneaking)return false;event.cancel=true;
  const at={...event.block.location},player=event.player;system.run(()=>{try{
   bindings.delete(player.id);if(world.getAbsoluteTime()>binding.expires)throw Error("Supply link expired; speak to the Mayor again");const v=getVillages().find(v=>v.id===binding.village);if(!context(player,v)||!v||Math.hypot(at.x-v.center.x,at.z-v.center.z)>192)throw Error("Choose a store near this settlement");
   workforce.refreshBudget();workforce.stores.container(at);
   if(binding.worker){const r=v.residents.find(r=>r.id===binding.worker);if(!r)throw Error("Worker no longer belongs to this settlement");const job=workforce.getJob(v,r);if(job.pending||job.garden)throw Error("Registered gardens retain the original recovery store; finish pending custody first");workforce.api.put({...job,store:at});}
   else{const list=workforce.publicStores(v);if(!list.some(p=>workerKey(p)===workerKey(at)))list.push(at);workforce.configure(v,{public:list});}
   say(player,"Supply store linked. Its native contents remain freely accessible.");
  }catch(error){say(player,String(error.message??error));}});return true;
 }
 return {menu,entityInteraction,blockInteraction};
}
