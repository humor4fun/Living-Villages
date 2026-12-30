export let runtime;
function subscribe(name,fn){const handlers=(runtime.handlers ??= {});(handlers[name] ??= []).push(fn);runtime[name]=event=>handlers[name].forEach(handler=>handler(event));}
export const InputButton={Sneak:"Sneak",Jump:"Jump"};
export const ButtonState={Pressed:"Pressed",Released:"Released"};
export const SignSide={Front:"Front",Back:"Back"};
const isSign=id=>id==="minecraft:standing_sign" || id.endsWith("_standing_sign");
export function resetRuntime(saved) {
  const r={saved,blocks:new Map(),entities:[],players:[],messages:[],jobs:[],deferred:[],formResponses:[],timers:[],tick:0,canNavigate:true,edits:0,failEditAt:-1,spawnCount:0,failSpawnAt:-1,scan:null,interact:null,scriptEvent:null};
  r.props=new Map();if(saved!==undefined)r.props.set("living_villages:state",saved);
  r.extraIntervals=[];
  r.scriptHandlers=[];r.forms=[];r.signs=new Map();r.inventories=new Map();r.containerWrites=0;r.failContainerAt=-1;
  // Tests inspect an assembled save; the engine adapter below still exposes
  // actual individual properties to the production storage implementation.
  Object.defineProperty(r,"saved",{get(){
    const raw=r.props.get("living_villages:state");if(raw===undefined)return raw;
    const index=JSON.parse(raw);
    return index.villageIds ? JSON.stringify({schema:index.schema,villages:index.villageIds.map(id=>{
      let v=JSON.parse(r.props.get('living_villages:v_'+id));if(v.record){let data='';for(let i=0;i<v.record.count;i++)data+=r.props.get('living_villages:record_'+id+'__'+v.record.id+'_'+i);v=JSON.parse(data);}const ref=v.pending?.terrain?.external;
      if(ref){let data='';for(let i=0;i<ref.count;i++)data+=r.props.get('living_villages:terrain_'+id+'__'+ref.id+'_'+i);v.pending.terrain=JSON.parse(data);}return v;
    })}) : raw;
  },set(value){r.props.set("living_villages:state",value);}});
  const key=p=>`${p.x},${p.y},${p.z}`;
  const base=p=>permutation(r.terrain?.(p) ?? (p.y===63 ? "minecraft:grass_block" : p.y<63 ? "minecraft:dirt" : "minecraft:air"));
  r.dimension={id:"minecraft:overworld",
    getBiome(p){return {id:r.biomeId ?? "minecraft:plains",getTags(){return r.biomeTags ?? [];}};},
    playSound(){},
    spawnParticle(id,location){(r.particles??=[]).push({id,location:{...location}});},
    spawnItem(item,location){const entity=this.spawnEntity("minecraft:item",location);entity.itemStack=item;return entity;},
    getBlock(p) {
      if(r.unloaded?.has(key(p)))return undefined;
      const get=()=>r.blocks.get(key(p)) ?? base(p);
      return {
        dimension:r.dimension,location:{...p},isWaterlogged:false,getTags(){return r.blockTags?.get(get().typeId) ?? [];},getComponent(name){
          if(name==="minecraft:sign" && isSign(get().typeId)) {
            const id=key(p);if(!r.signs.has(id))r.signs.set(id,{texts:{},isWaxed:false,getText(side=SignSide.Front){if(!Object.values(SignSide).includes(side))throw new Error("Invalid SignSide");return this.texts[side];},setText(text,side=SignSide.Front){if(!Object.values(SignSide).includes(side))throw new Error("Invalid SignSide");this.texts[side]=text;},setWaxed(value){this.isWaxed=value;}});
            return r.signs.get(id);
          }
          if(name!=="minecraft:inventory" || !["minecraft:chest","minecraft:barrel","minecraft:trapped_chest"].includes(get().typeId))return undefined;
          const id=key(p);if(!r.inventories.has(id)) {
            const slots=[];r.inventories.set(id,{size:27,getItem(i){return slots[i]?.clone();},setItem(i,item){if(++r.containerWrites===r.failContainerAt)throw new Error("Injected chest write failure");slots[i]=item?.clone();},moveItem(i,j,target){if(r.failTransfer)throw new Error("Injected native move failure");const item=slots[i];if(!item)return;if(target.getItem(j))throw new Error("Occupied native custody");target.setItem(j,item);slots[i]=undefined;},transferItem(i,target){
              if(r.failTransfer)throw new Error("Injected native transfer failure");
              const item=slots[i];if(!item)return;let left=item.amount;
              for(const empty of [false,true])for(let j=0;j<target.size && left;j++) {
                const old=target.getItem(j);if(empty ? !!old : !old || !old.isStackableWith(item))continue;
                const n=Math.min(left,item.maxAmount-(old?.amount ?? 0));if(n<=0)continue;
                const next=old ?? item.clone();next.amount=(old?.amount ?? 0)+n;target.setItem(j,next);left-=n;
              }
              if(left){slots[i]=item.clone();slots[i].amount=left;return slots[i].clone();}slots[i]=undefined;
            }});
          }
          return {container:r.inventories.get(id)};
        },
        get typeId(){return get().typeId;},get permutation(){return get();},
        get isSolid(){return get().typeId!=="minecraft:air";},get isAir(){return get().typeId==="minecraft:air";},
        setPermutation(value) {
          r.edits++;
          if(r.edits===r.failEditAt) throw new Error("Injected block write failure");
          if(r.enforceLadderSupport && value.typeId==="minecraft:ladder") {
            const dz=value.states.facing_direction===2 ? 1 : -1;
            const backing=r.blocks.get(key({...p,z:p.z+dz})) ?? base({...p,z:p.z+dz});
            if(backing.typeId==="minecraft:air")throw new Error("Ladder placed before its support");
          }
          if(get().typeId==="minecraft:chest" && value.typeId!=="minecraft:chest")r.inventories.delete(key(p));
          if(isSign(get().typeId) && !isSign(value.typeId))r.signs.delete(key(p));
          r.blocks.set(key(p),value);
        },setType(typeId){this.setPermutation(permutation(typeId));}
      };
    },
    getEntities(query) {return r.entities.filter(e=>e.isValid && !r.unloadedEntities?.has(e.id) && (!query.type || e.typeId===query.type) && (!query.tags || query.tags.every(t=>e.tags.has(t))) && (!query.location || (e.location.x-query.location.x)**2+(e.location.z-query.location.z)**2 <= query.maxDistance**2));},
    spawnEntity(typeId,location) {
      if(++r.spawnCount===r.failSpawnAt) throw new Error("Injected resident spawn failure");
      const e={id:`entity-${r.entities.length}`,typeId,location,isValid:true,tags:new Set(),props:{},mode:"idle",events:[],addTag(t){this.tags.add(t);},remove(){this.isValid=false;},getDynamicProperty(k){return this.props[k];},setDynamicProperty(k,v){this.props[k]=v;},triggerEvent(event){this.events.push(event);this.mode=event.split(":")[1];}};
      e.dimension=r.dimension;e.removeTag=t=>e.tags.delete(t);e.setProperty=(k,v)=>{(e.properties ??= {})[k]=v;};e.getProperty=k=>e.properties?.[k];e.teleport=p=>{e.location={...p};};
      if(["living_villages:grave_inventory","living_villages:pump_packet","living_villages:farmer_custody"].includes(typeId)){
        const slots=new Map();e.inventory={size:typeId==="living_villages:pump_packet"?2:54,getItem(i){return slots.get(i)?.clone();},setItem(i,item){if(++r.containerWrites===r.failContainerAt)throw new Error("Injected cargo write failure");if(item)slots.set(i,item.clone());else slots.delete(i);},moveItem(i,j,target){if(r.failTransfer)throw new Error("Injected cargo move failure");const item=slots.get(i);if(!item)return;if(target.getItem(j))throw new Error("Occupied cargo destination");target.setItem(j,item);slots.delete(i);},transferItem(i,target){if(r.failTransfer)throw new Error("Injected native custody transfer failure");const item=slots.get(i);if(!item)return;let left=item.amount;for(const empty of [false,true])for(let j=0;j<target.size&&left;j++){const old=target.getItem(j);if(empty?!!old:!old||!old.isStackableWith(item))continue;const n=Math.min(left,item.maxAmount-(old?.amount??0));if(n<=0)continue;const next=old??item.clone();next.amount=(old?.amount??0)+n;target.setItem(j,next);left-=n;}if(left){const rest=item.clone();rest.amount=left;slots.set(i,rest);return rest.clone();}slots.delete(i);}};
        e.getComponent=name=>name==="minecraft:inventory" ? {container:e.inventory} : undefined;
      }
      r.entities.push(e);return e;
    }
  };
  r.player=(id="parent",items=[])=>{
    const slots=items.map(e=>e ? stack(...e) : undefined);
    const inventory={size:slots.length,getItem(i){return slots[i]?.clone();},setItem(i,s){slots[i]=s?.clone();}};
    const player={id,typeId:"minecraft:player",location:{x:0,y:64,z:0},dimension:r.dimension,name:id,getViewDirection(){return {x:0,y:0,z:1};},isValid:true,isSneaking:true,selectedSlotIndex:0,isOnGround:true,isInWater:false,getGameMode(){return "Survival";},getEffect(){return undefined;},onScreenDisplay:{setActionBar(m){r.messages.push(m);}},sendMessage(m){r.messages.push(m);},getComponent(){return {container:inventory};},inventory};
    const tags=new Set();player.addTag=t=>tags.add(t);player.removeTag=t=>tags.delete(t);
    const props=new Map();player.getDynamicProperty=k=>props.get(k);player.setDynamicProperty=(k,v)=>props.set(k,v);
    r.players.push(player); return player;
  };
  r.flush=async()=>{
    while(r.deferred.length) r.deferred.shift()();
    for(let i=0;i<8;i++) await Promise.resolve();
  };
  r.finishJobs=()=>{
    while(r.jobs.length) {
      const iterator=r.jobs.shift();let iterations=0;
      while(!iterator.next().done) {if(++iterations>10000) throw new Error("Unbounded job");}
    }
  };
  r.advance=async(ticks=10)=>{
    r.tick+=ticks;
    if(r.canNavigate) {
      const marker=[...r.blocks].find(([,b])=>b.typeId==="living_villages:construction_site");
      if(marker) {
        const [x,y,z]=marker[0].split(",").map(Number);
        for(const e of r.entities.filter(e=>e.isValid && e.mode==="travel")) {
          const dx=x+0.5-e.location.x,dz=z+0.5-e.location.z;
          const distance=Math.hypot(dx,dz), step=Math.min(3,distance);
          if(distance>0) e.location={x:e.location.x+dx/distance*step,y:y+1,z:e.location.z+dz/distance*step};
        }
      }
    }
    const due=r.timers.filter(t=>t.at<=r.tick);r.timers=r.timers.filter(t=>t.at>r.tick);
    for(const timer of due) timer.fn();
    await r.flush();
    r.finishJobs();await r.flush();
  };
  r.drain=async()=>{
    r.finishJobs();await r.flush();
    for(let i=0;r.timers.length || r.jobs.length || r.deferred.length;i++) {
      if(i>500) throw new Error("Unbounded asynchronous construction");
      await r.advance();
    }
  };
  runtime=r;
  return r;
}
export function stack(typeId,amount,nameTag) {
  return {typeId,amount,nameTag,maxAmount:typeId.endsWith("_pickaxe") || typeId.endsWith("_sword") ? 1 : 64,lore:[],enchantments:[],getLore(){return [...this.lore];},getComponent(){return undefined;},
    isStackableWith(other){const data=v=>Object.fromEntries(Object.entries(v).filter(([k,x])=>k!=="amount"&&typeof x!=="function"));return !this.components?.nonmergeable&&!other?.components?.nonmergeable&&this.maxAmount>1&&other?.maxAmount>1&&JSON.stringify(data(this))===JSON.stringify(data(other));},
    clone(){const item=stack(this.typeId,this.amount,this.nameTag);for(const [k,v]of Object.entries(this))if(typeof v!=="function")item[k]=structuredClone(v);return item;}};
}
export const world={
  getDimension(){return runtime.dimension;}, getAllPlayers(){return runtime.players;},
  getDynamicPropertyIds(){return [...runtime.props].filter(([,v])=>v!==undefined).map(([k])=>k);},
  getDynamicProperty(k){return runtime.props.get(k);},setDynamicProperty(k,v){runtime.props.set(k,v);},
  getEntity(id){return runtime.unloadedEntities?.has(id) ? undefined : runtime.entities.find(e=>e.id===id && e.isValid);},
  getAbsoluteTime(){return runtime.absoluteTime ?? 4*24000+2000;},getTimeOfDay(){return runtime.timeOfDay ?? 2000;},
  gameRules:{doTileDrops:true},
  getLootTableManager(){return {generateLootFromBlockPermutation(p,tool){return runtime.loot ? runtime.loot(p,tool) : [];},generateLootFromBlock(b,tool){return runtime.loot ? runtime.loot(b.permutation,tool) : [];}};},
  beforeEvents:{playerInteractWithBlock:{subscribe(fn){subscribe("blockInteract",fn);}},explosion:{subscribe(fn){subscribe("explosion",fn);}},playerInteractWithEntity:{subscribe(fn){subscribe("interact",fn);}},playerBreakBlock:{subscribe(fn){subscribe("treeBefore",fn);}}},
  afterEvents:{playerButtonInput:{subscribe(fn){subscribe("playerButtonInput",fn);}},projectileHitEntity:{subscribe(fn){subscribe("projectileHitEntity",fn);}},entityHitEntity:{subscribe(fn){subscribe("entityHitEntity",fn);}},entityHurt:{subscribe(fn){subscribe("entityHurt",fn);}},entityDie:{subscribe(fn){subscribe("entityDie",fn);}},
    playerSpawn:{subscribe(fn){subscribe("playerSpawn",fn);}},
    playerStartBreakingBlock:{subscribe(fn){subscribe("treeStart",fn);}},
    playerCancelBreakingBlock:{subscribe(fn){subscribe("treeCancel",fn);}},
    playerBreakBlock:{subscribe(fn){subscribe("treeAfter",fn);runtime.playerBreakBlock=event=>runtime.treeAfter(event);}},
    playerPlaceBlock:{subscribe(fn){subscribe("treePlace",fn);}},
    playerLeave:{subscribe(fn){subscribe("treeLeave",fn);}}
  }
};
export const system={
  beforeEvents:{startup:{subscribe(fn){subscribe('startup',fn);}}},
  get currentTick(){return runtime.tick;},runTimeout(fn,ticks){runtime.timers.push({fn,at:runtime.tick+ticks});},
  run(fn){runtime.deferred.push(fn);},runJob(job){runtime.jobs.push(job);},runInterval(fn){if(!runtime.scan)runtime.scan=fn;else runtime.extraIntervals.push(fn);},
  afterEvents:{scriptEventReceive:{subscribe(fn){runtime.scriptHandlers.push(fn);runtime.scriptEvent=event=>runtime.scriptHandlers.forEach(handler=>handler(event));}}}
};
export function permutation(typeId,states={}) {
  return {typeId,states,type:{id:typeId},getState(key){return states[key];},getAllStates(){return states;},matches(type,wanted){return typeId===type && JSON.stringify(states)===JSON.stringify(wanted);}};
}
export const BlockPermutation={resolve:permutation};
export class ItemStack {
  constructor(typeId,amount=1){Object.assign(this,stack(typeId,amount));this.maxAmount=64;}
}
export class ActionFormData {
  constructor(){this.data={title:"",body:"",buttons:[]};}
  title(value){this.data.title=value;return this;}body(value){this.data.body=value;return this;}button(value){this.data.buttons.push(value);return this;}
  show(){runtime.forms.push(this.data);return Promise.resolve(runtime.formResponses.shift() ?? {canceled:true});}
}

// server-ui 2.0.0: options objects, ordered controls and asynchronous responses.
// Values come from the test's queued user response, never invented defaults.
export class ModalFormData {
  constructor(){this.data={type:"modal",title:"",fields:[]};}
  title(value){this.data.title=value;return this;}
  dropdown(label,items,options={}){this.data.fields.push({type:"dropdown",label,items:[...items],options:{...options}});return this;}
  textField(label,placeholderText,options={}){this.data.fields.push({type:"textField",label,placeholderText,options:{...options}});return this;}
  slider(label,minimumValue,maximumValue,options={}){this.data.fields.push({type:"slider",label,minimumValue,maximumValue,options:{...options}});return this;}
  toggle(label,options={}){this.data.fields.push({type:"toggle",label,options:{...options}});return this;}
  divider(){this.data.fields.push({type:"divider"});return this;}
  header(text){this.data.fields.push({type:"header",text});return this;}
  label(text){this.data.fields.push({type:"label",text});return this;}
  submitButton(text){this.data.submitButton=text;return this;}
  show(player){runtime.forms.push({...structuredClone(this.data),playerId:player.id});return Promise.resolve(runtime.formResponses.shift() ?? {canceled:true});}
}
