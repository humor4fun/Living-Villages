import {tailorDestinations,sealTailorDestination} from './tailor-delivery.js';
import {TEXTILE_COLORS,TEXTILE_PATTERNS,textileRecipe} from './tailor.js';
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
 async function editWorker(player,v,r){
  r=v.residents.find(current=>current.id===r.id);if(!r)return;
  const job=workforce.records.get(r.id),actor=world.getEntity(r.id),counts=actor?.isValid?workforce.stores.counts([{entity:r.id}]):{},summary=Object.entries(counts).map(([id,n])=>`${n} ${id.replace("minecraft:","")}`).join(", ");
  const upgrade=job?.upgradePlan,upgradeSummary=upgrade?`\nUpgrade: ${upgrade.kind.replaceAll("_"," ")}\nSupplies: ${Object.entries(upgrade.inputs).map(([id,n])=>`${n} ${id.replace("minecraft:","").replaceAll("_"," ")}`).join(", ")}`:"";
  const result=await new ActionFormData().title(r.name??roleLabel(r.role)).body(`${roleLabel(r.role)}\n${workforce.statuses.get(r.id)??"Waiting for a loaded work area"}\nCarried pack: ${summary||"empty / unloaded"}${upgradeSummary}\n${cropSummary(job?.cropPlan)}\nPersonal store: ${job?.store?workerKey(job.store):"automatic / communal"}\n\nOriginal vanilla villagers keep their native profession and trades. Managed custom residents can change roles without replacing their entity.`).button("Change profession").button("Link personal chest/barrel").button("Choose crop").button("Choose mine pattern").button("Choose livestock").button("Clear current work order").button("Cancel settlement expedition").button("Farmer crop orders / rotation / seed reserve").button("Register public garden at my feet").show(player);
  if(result.canceled||!context(player,v))return;r=v.residents.find(current=>current.id===r.id);if(!r)return;
  if(result.selection===0){const role=await select(player,"Choose profession",mayorRoleIds(),id=>roleLabel(id)+(id==="quarry_operator"&&!workforce.config(v).quarryLicense?" (license locked)":""));if(role&&context(player,v)&&v.residents.some(current=>current.id===r.id))workforce.assign(v,r,role);}
  else if(result.selection===1){if(r.role==="citizen")throw Error("Assign a profession before linking its store");bind(player,v,r);}
  else if(result.selection===8){await gardenOrders(player,v,r);}
  else if(result.selection===7||(result.selection===2&&r.role==="farmer")){await cropOrders(player,v,r);}
  else if([2,3,4].includes(result.selection)){
   const field=result.selection===2?"crop":result.selection===3?"pattern":"animal",values=field==="crop"?Object.keys(CROP):field==="pattern"?["branch","gallery","straight"]:Object.keys(LIVESTOCK),choice=await select(player,"Choose "+field,values,id=>id);
   if(choice){r=v.residents.find(current=>current.id===r.id);if(!r)return;if(r.role==="citizen")throw Error("Assign a profession before setting a work order");if(!context(player,v)||!v.residents.some(current=>current.id===r.id))return;const current=workforce.getJob(v,r);if(current.pending||current.infraReceipt||current.birth||current.colony)throw Error("Finish pending work before changing its assignment");if(current.task)throw Error("Clear this work order first; its old plot or tunnels stay in the world");workforce.api.put({...current,[field]:choice});}
  }else if(result.selection===5){if(r.role==="citizen")throw Error("This citizen has no work order");const current=workforce.getJob(v,r);if(current.garden)throw Error("Registered gardens keep their plot and native journal");if(current.cropPlan)throw Error("Configured farmer fields retain their journal and plot; change Crop orders instead");if(current.pending||current.infraReceipt||current.birth||current.colony)throw Error("Finish pending work before clearing the order");workforce.api.put({...current,task:null,nav:null,upgradePlan:null});say(player,"Work order cleared. Existing fields, tunnels, machines and stored items stay in the world.");}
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
  const choice=await select(player,"Service orders",[null,...orders],o=>o?`${o.id}: ${o.state} — ${o.reason}`:"New delivery, bread or Tailor commission");
  if(!context(player,v)||choice===undefined)return;
  if(choice){
   const current=workforce.services.records.get(choice.id);if(!current)return;
   const finished=["completed","cancelled"].includes(current.state),inspect=current.service==='storekeeper_sort'&&current.state==='paused';
   const form=new ActionFormData().title(current.service==="tailor_commission"?"Tailor commission":current.service==="baker_bread"?"Bread food order":"Depot delivery").body(`${current.id}\n${current.state}: ${current.reason}\nProgress ${current.progress}/2\nSource ${workerKey(current.source)}, slot ${current.slot+1}\nOutput ${workerKey(current.destination)}${current.delivery?` — ${current.delivery.kind}: ${current.delivery.building}`:""}${current.reservation?`, reserved slot ${current.reservation.slot+1}`:""}\n\nUncertain handoffs never replay. Inspect both native stores; no replacement items are created.`).button(inspect?"I inspected both stores — acknowledge without replay":finished?"Archive finished order":current.delivery&&current.state==="prepared"?"Cancel delivery and return retained carrier":"Cancel before handoff");
   if(current.delivery&&!finished)form.button("I inspected the selected destination and seal — reapprove endpoint");
   const result=await form.show(player);
   if(!result.canceled&&context(player,v)){if(result.selection===1&&current.delivery&&!finished)workforce.services.approveDelivery(current.id);else if(inspect)workforce.services.acknowledge(current.id);else if(finished)workforce.services.archive(current.id);else workforce.services.cancel(current.id);}return;
  }
  const service=await select(player,"Choose service",["native_delivery","baker_bread","tailor_commission"],s=>s==="tailor_commission"?"Tailor: supplied textiles, beds, banners or bandages":s==="baker_bread"?"Food order: 3 wheat in a reusable bundle → 1 bread":"Whole-stack depot delivery");
  if(!service||!context(player,v))return;
  let commission;
  if(service==='tailor_commission'){
   const kind=await select(player,'Commission',['textile','bed','banner','bandage'],x=>x);if(!kind||!context(player,v))return;
   const color=kind==='bandage'?'white':await select(player,'Wool / finished color',TEXTILE_COLORS,x=>x);if(!color||!context(player,v))return;
   const pattern=kind==='banner'?await select(player,'Native banner design',TEXTILE_PATTERNS,x=>x):'plain';if(!pattern||!context(player,v))return;
   commission={kind,color,pattern};say(player,'Craft a reusable Tailor Carrier with 2 leather + 2 string, or use a vanilla bundle. Put these plain inputs inside: '+Object.entries(textileRecipe(commission).inputs).map(([id,n])=>n+' '+id.replace('minecraft:','').replaceAll('_',' ')).join(', ')+'. Bandages are material only; no healing.');
  }
  const selected=await select(player,"Assigned staff",v.residents.filter(r=>r.kind==="custom"&&r.role!=="citizen"&&(service!=="baker_bread"||r.role==="baker")&&(service!=="tailor_commission"||r.role==="tailor")),r=>r.name??r.id);if(!selected||!context(player,v))return;
  const r=v.residents.find(r=>r.id===selected.id);if(!r)return;
  const job=workforce.getJob(v,r),source=job.store;let destination=workforce.publicStores(v)[0],delivery,sealSlot;
  if(service==='tailor_commission'){
   delivery=await select(player,'Deliver to housing, clinic or commission container',tailorDestinations(v,workforce.publicStores(v)),t=>`${t.kind}: ${t.building}, container ${t.index+1}`);if(!delivery||!context(player,v))return;
   destination=delivery.at;workforce.refreshBudget();const target=workforce.stores.container(destination);
   sealSlot=await select(player,'Destination seal: separate empty crafted Tailor Carrier',Array.from({length:target.size},(_,n)=>n).filter(n=>target.getItem(n)?.typeId==='living_villages:tailor_carrier'),n=>`Seal slot ${n+1}`);if(sealSlot===undefined||!context(player,v))return;
  }
  if(!source||!destination)throw Error("Link a personal store and a separate communal output store first");
  workforce.refreshBudget();const inv=workforce.stores.container(source),slots=Array.from({length:inv.size},(_,n)=>n).filter(n=>inv.getItem(n));
  const slot=await select(player,service==="tailor_commission"?"Tailor Carrier or vanilla bundle slot":service==="baker_bread"?"Ingredient bundle slot: 3 plain wheat inside":"Move one whole native stack",slots,n=>{const item=inv.getItem(n);return `Slot ${n+1}: ${item?.amount??0} ${item?.nameTag||item?.typeId||"empty"}`;});
  if(slot===undefined||!context(player,v))return;
  const sequenceKey="living_villages:serviceSequence";let sequence=world.getDynamicProperty(sequenceKey)??0,id;
  do{if(!Number.isSafeInteger(sequence)||sequence>=Number.MAX_SAFE_INTEGER)throw Error("Service identity counter is unavailable; original stores preserved");id="delivery:"+(++sequence);}while(world.getDynamicProperty("living_villages:service_"+id)!==undefined);
  world.setDynamicProperty(sequenceKey,sequence);
  if(delivery){workforce.refreshBudget();delivery={...delivery,seal:sealTailorDestination(workforce.stores.container(destination),sealSlot,'seal:'+id)};}
  workforce.services.enqueue({id,village:v.id,staff:r.id,role:r.role,service,...(commission?{commission,delivery}:{}),definition:1,source:{...source},destination:{...destination},slot});
  if(delivery)workforce.services.approveDelivery(id);
  say(player,(service==="tailor_commission"?"Tailor commission queued; Tailor picks up your paid native carrier and walks to the selected sealed destination. Clear a walking route; bandages remain material only. ":service==="baker_bread"?"Bread order queued: 3 real wheat → 1 bread in your reusable bundle. Unused ingredients stay inside; the whole bundle goes to output. ":"Depot delivery queued. ")+(service==="tailor_commission"?" Keep the ingredient store within eight blocks of the loom, and the selected destination loaded with a clear walking route and output slot.":" Keep staff within eight blocks of both accessible stores.")+" The selected service uses slot contents at handoff. Trades and free clinic care stay separate.");
 }
 async function menu(player,v){if(forms.has(player.id)||!context(player,v))return;forms.add(player.id);workforce.refreshBudget();
  try{
   const s=workforce.config(v),result=await new ActionFormData().title(v.name+" — Mayor").body(`Working professions: ${s.enabled?"enabled":"paused"}\nAutomatic job assignments: ${s.automatic?"on":"off"}\nInfrastructure upgrades: ${s.upgrades===false?"paused":"on"}\nQuarry Operator license: ${s.quarryLicense?"unlocked":"locked"}\n\nWorkers use real carried packs and native chest/barrel contents. Missing tools, seeds, fuel or room for output pauses work. Players may contribute or take supplies without a theft or reputation penalty. Terrain work and travel require loaded areas.`).button("Workers and professions").button("Link communal chest/barrel").button("Unlock Quarry Operators").button("Send a settlement team").button("Order an attack on an enemy settlement").button(s.automatic?"Disable automatic job assignment":"Enable automatic job assignment").button(s.enabled?"Pause working professions":"Enable working professions").button(s.upgrades===false?"Enable automatic upgrades":"Pause automatic upgrades").button("Read role catalog").button("Service orders").button("Storekeeper public stock / categories / targets").show(player);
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
