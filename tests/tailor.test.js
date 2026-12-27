import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {commission,TEXTILE_COLORS,TEXTILE_PATTERNS,textileRecipe,textilePackage,tailorContext} from '../packs/living_villages_bp/scripts/tailor.js';
import {createServiceOrders} from '../packs/living_villages_bp/scripts/service-orders.js';
import {createNativeServiceAdapter} from '../packs/living_villages_bp/scripts/service-native.js';
import {workerFixture,SupplyItem} from './worker-fixtures.mjs';
import {housingSlots} from '../packs/living_villages_bp/scripts/housing.js';
import {workplacesFor} from '../packs/living_villages_bp/scripts/jobs.js';
import {waitForLoadedBlocks} from './native/loaded-blocks.js';
import {hasStandingSupport} from '../packs/living_villages_bp/scripts/block-support.js';

test('Stable native support checks the actual cell top under the whole standing footprint without beta properties',()=>{
 let top=1;const at={x:-2,y:100,z:4},calls=[],block={location:at,isAir:false,isLiquid:false,dimension:{getBlockFromRay(origin,direction,options){calls.push({origin,direction,options});return {block:{location:{...at}},face:'Up',faceLocation:{x:origin.x-at.x,y:top,z:origin.z-at.z}};}}};
 assert(hasStandingSupport(block));assert.equal(calls.length,5);assert.deepEqual(calls.map(c=>[c.origin.x-at.x,c.origin.z-at.z]),[[.5,.5],[.21,.21],[.21,.79],[.79,.21],[.79,.79]].map(([x,z])=>[at.x+x-at.x,at.z+z-at.z]));
 for(const c of calls){assert.equal(c.origin.y,101.25);assert.deepEqual(c.direction,{x:0,y:-1,z:0});assert.deepEqual(c.options,{maxDistance:2,includeLiquidBlocks:false,includePassableBlocks:false});}
 top=0;assert(hasStandingSupport(block),'Observed stable BDS integral top uses fractional Y=0');assert.equal(calls.length,10,'Both encodings still require all five footprint hits');
 Object.defineProperty(block,'isSolid',{get(){throw Error('Prerelease API unavailable');}});assert(hasStandingSupport(block));
});

test('Stable support rejects missing corners, partial tops, wrong cells, liquid and unavailable native geometry',()=>{
 const at={x:2,y:64,z:3},hit=()=>({block:{location:{...at}},face:'Up',faceLocation:{x:.5,y:1,z:.5}});
 const check=ray=>hasStandingSupport({location:at,isAir:false,isLiquid:false,dimension:{getBlockFromRay:ray}});
 for(const mutate of [h=>undefined,h=>({...h,face:'North'}),h=>({...h,faceLocation:{...h.faceLocation,y:.5}}),h=>({...h,faceLocation:{...h.faceLocation,y:2}}),h=>({...h,faceLocation:{...h.faceLocation,y:-1}}),h=>({...h,faceLocation:{...h.faceLocation,y:NaN}}),h=>({...h,block:{location:{...at,y:63}}}),h=>({...h,block:{location:{...at,x:3}}})])assert.equal(check(()=>mutate(hit())),false);
 let calls=0;assert.equal(check(()=>++calls===5?undefined:hit()),false);assert.equal(calls,5);
 assert.equal(check(()=>{throw Error('Chunk unloaded');}),false);assert.equal(hasStandingSupport({location:at}),false);
 for(const field of ['isAir','isLiquid'])assert.equal(hasStandingSupport({location:at,[field]:true,dimension:{getBlockFromRay(){assert.fail('Unsafe block must not become support');}}}),false);
});

test('Existing boolean solidity contracts keep their results without guessing native geometry',()=>{
 for(const value of [true,false])assert.equal(hasStandingSupport({isSolid:value,dimension:{getBlockFromRay(){assert.fail('Existing native boolean remains authoritative');}}}),value);
 assert.equal(hasStandingSupport(undefined),false);
 assert.equal(hasStandingSupport({typeId:'minecraft:stone'}),false,'A familiar block identifier alone does not certify support');
});

test('Native fixture loading waits for missing interior and negative-edge blocks despite loaded corners',async()=>{
 const positions=[{x:0,y:100,z:0},{x:60,y:100,z:30},{x:16,y:100,z:16},{x:-2,y:100,z:-5}],seen=[];let ticks=0;
 const dimension={getBlock:p=>{seen.push({...p});return p.x===16&&ticks<2||p.x<0&&ticks<3?undefined:{};}};
 await waitForLoadedBlocks(dimension,positions,async()=>{ticks++;},4);
 assert.equal(ticks,3);assert(positions.every(p=>seen.some(q=>q.x===p.x&&q.y===p.y&&q.z===p.z)));
 assert.equal(seen.filter(p=>p.x===16).length,3,'Missing interior is rechecked rather than skipped');
});

test('Native fixture loading has a finite wait and exact missing-block diagnostic',async()=>{
 const positions=[{x:0,y:100,z:0},{x:-2,y:101,z:-5}];let ticks=0;
 await assert.rejects(waitForLoadedBlocks({getBlock:p=>p.x<0?undefined:{}},positions,async()=>{ticks++;},3),/after 3 ticks: -2,101,-5/);
 assert.equal(ticks,3);await assert.rejects(waitForLoadedBlocks({},[],async()=>{},3),/Invalid native fixture/);
});

// Mock engine contract only. Real native layer/auxiliary decoding needs BDS/Java server evidence.
class Item extends SupplyItem {
 constructor(id,n=1,data={}){
  super(id,n);this.data=structuredClone(data);this.props={};this.maxAmount=id==='minecraft:bed'||id.endsWith('_bundle')||id==='minecraft:bundle'?1:id==='minecraft:banner'?16:64;
  this.getDynamicProperty=k=>this.props[k];this.getDynamicPropertyIds=()=>Object.keys(this.props);this.setDynamicProperty=(k,v)=>{this.props[k]=v;};
  this.isStackableWith=other=>other?.typeId===this.typeId&&this.maxAmount>1&&JSON.stringify(this.data)===JSON.stringify(other.data)&&!this.nameTag&&!other.nameTag&&!this.lore.length&&!other.lore.length&&!Object.keys(this.props).length&&!Object.keys(other.props).length;
  this.clone=()=>{const c=new Item(id,this.amount,this.data);c.nameTag=this.nameTag;c.lore=[...this.lore];c.props={...this.props};return c;};
 }
}
class Bundle extends Item {
 constructor(items,props={},typeId='minecraft:bundle'){
  super(typeId);this.maxAmount=1;this.items=items.map(x=>x?.clone());this.props={...props};
  this.getComponent=id=>id==='minecraft:inventory'?{container:{size:64,getItem:n=>this.items[n]?.clone(),setItem:(n,item)=>{this.items[n]=item?.clone();},addItem:item=>{
   const weight=this.items.filter(Boolean).reduce((n,i)=>n+i.amount/i.maxAmount,0)+item.amount/item.maxAmount;
   if(weight>1)return item.clone();const n=Array.from({length:64},(_,n)=>n).find(n=>!this.items[n]);if(n===undefined)return item.clone();this.items[n]=item.clone();
  }}}:undefined;
  this.clone=()=>{const c=new Bundle(this.items,this.props,typeId);c.nameTag=this.nameTag;c.lore=[...this.lore];return c;};
 }
}
const loot={getLootTable(path){return JSON.parse(fs.readFileSync('packs/living_villages_bp/loot_tables/'+path+'.json'));},generateLootFromTable(table){const e=table.pools[0].entries[0];return [new Item(e.name,1,e.functions[0])];}};
function fixture(c={kind:'banner',color:'red',pattern:'white_cross'},typeId='minecraft:bundle'){
 const f=workerFixture(),source={x:0,y:64,z:0},destination={x:4,y:64,z:0},from=f.chest(source),to=f.chest(destination),r=textileRecipe(c);
 const original=new Bundle(Object.entries(r.inputs).map(([id,n])=>new Item(id,n)),{'foreign:opaque':'retained'},typeId);original.nameTag='Commission bag';from.setItem(0,original);
 for(const p of [source,destination]){f.read({...p,x:p.x+1}).setType('minecraft:air');f.read({...p,x:p.x+1,y:63}).setType('minecraft:stone');}
 const records=new Map(),disk=new Map();let fault,reason='';
 const put=o=>{if(fault?.(o,'before'))throw Error('restart');records.set(o.id,o);disk.set(o.id,structuredClone(o));if(fault?.(o,'after'))throw Error('restart');return o;};
 const ready=()=>{if(reason)throw Error(reason);};
 const adapter=createNativeServiceAdapter({stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:Item,loot,tailorReady:ready});
 const engine=()=>createServiceOrders({records,put,adapter,ready});
 const request={id:'tailor:1',village:'town',staff:f.actor.id,role:'tailor',service:'tailor_commission',definition:1,source,destination,slot:0,commission:c};
 const reload=()=>{records.clear();for(const [id,o]of disk)records.set(id,structuredClone(o));return engine();};
 const run=s=>{for(let n=0;n<6;n++)s.step(request.id);};
 return {...f,from,to,records,request,adapter,engine,reload,run,setFault:v=>fault=v,block:v=>reason=v};
}
const inside=inv=>{const out=[];for(let n=0;n<inv.size;n++){const item=inv.getItem(n);if(item instanceof Bundle)out.push(...item.items.filter(Boolean));}return out;};
for(const color of TEXTILE_COLORS)for(const kind of ['textile','bed','banner'])for(const pattern of kind==='banner'?TEXTILE_PATTERNS:['plain'])test(`Tailor production ${kind}/${color}/${pattern} pays exact recipe and preserves native output facets in mock`,()=>{
 const f=fixture({kind,color,pattern}),s=f.engine();s.enqueue(f.request);f.run(s);
 assert.equal(f.records.get('tailor:1').state,'completed');assert.equal(f.from.getItem(0),undefined);const out=inside(f.to);assert.equal(out.length,1);
 const expected=textileRecipe(f.request.commission);assert.equal(out[0].typeId,expected.output);assert.equal(out[0].amount,1);
 if(kind==='banner')assert.deepEqual(out[0].data,{function:'set_banner_details',type:0,base_color:color==='light_gray'?'silver':color,patterns:pattern==='plain'?[]:[{color:pattern==='white_cross'?'white':'black',pattern:pattern==='white_cross'?'cross':'border'}]});
 if(kind==='bed')assert.equal(out[0].data.data,TEXTILE_COLORS.indexOf(color));
 assert.equal(f.to.getItem(0).nameTag,'Commission bag');assert.equal(f.to.getItem(0).getDynamicProperty('foreign:opaque'),'retained');
 f.run(f.reload());assert.equal(inside(f.to).length,1);
});
test('Bandages require documented real white wool and string and have no food/healing component',()=>{
 const f=fixture({kind:'bandage',color:'white',pattern:'plain'}),s=f.engine();s.enqueue(f.request);f.run(s);assert.equal(inside(f.to)[0].typeId,'living_villages:bandage');assert.equal(inside(f.to)[0].amount,2);assert.match(f.records.get('tailor:1').reason,/no healing/);
 const item=JSON.parse(fs.readFileSync('packs/living_villages_bp/items/bandage.json'))['minecraft:item'];assert.equal(item.description.identifier,'living_villages:bandage');assert.deepEqual(Object.keys(item.components).sort(),['minecraft:display_name','minecraft:icon','minecraft:max_stack_size']);
});
for(const bad of ['missing','named','opaque','wrong_color','wrong_wood','full'])test(`Tailor protects ${bad} supplies and output`,()=>{
 const f=fixture({kind:'bed',color:'red',pattern:'plain'}),s=f.engine();s.enqueue(f.request);
 if(bad==='full')for(let n=0;n<27;n++)f.to.setItem(n,new Item('minecraft:stone',64));
 else {const items=[new Item('minecraft:red_wool',3),new Item('minecraft:oak_planks',3)];if(bad==='missing')items[0].amount=2;if(bad==='named')items[0].nameTag='Heirloom';if(bad==='opaque')items[0].data={'foreign:unreadable':'protected'};if(bad==='wrong_color')items[0]=new Item('minecraft:blue_wool',3);if(bad==='wrong_wood')items[1]=new Item('minecraft:birch_planks',3);f.from.setItem(0,new Bundle(items));}
 const before=inside(f.from).map(i=>[i.typeId,i.amount,i.nameTag,i.data]);f.run(s);assert.equal(f.records.get('tailor:1').state,'waiting');assert.deepEqual(inside(f.from).map(i=>[i.typeId,i.amount,i.nameTag,i.data]),before);assert.equal(inside(f.to).length,0);
});
test('Bed refuses bundle overflow without destroying unrelated custom textiles',()=>{
 const f=fixture({kind:'bed',color:'red',pattern:'plain'}),s=f.engine();const items=f.from.getItem(0).items;items.push(new Item('minecraft:banner',1,{layers:['opaque']}));f.from.setItem(0,new Bundle(items));s.enqueue(f.request);f.run(s);assert.match(f.records.get('tailor:1').reason,/capacity/);assert.equal(inside(f.from).at(-1).data.layers[0],'opaque');
});
for(const phase of ['queued','working','prepared','completed'])for(const edge of ['before','after'])test(`Tailor restart ${phase}/${edge} keeps one paid native owner`,()=>{
 const f=fixture();let fired=false;f.setFault((o,e)=>{if(fired||o.state!==phase||e!==edge)return false;fired=true;return true;});try{const s=f.engine();s.enqueue(f.request);f.run(s);}catch{}assert(fired);f.setFault(null);f.run(f.reload());
 const items=[...inside(f.from),...inside(f.to)],banners=items.filter(x=>x.typeId==='minecraft:banner');assert(banners.length===1||items.some(i=>i.typeId==='minecraft:red_wool'&&i.amount===6));const before=items.map(i=>[i.typeId,i.amount,i.data]);f.run(f.reload());assert.deepEqual([...inside(f.from),...inside(f.to)].map(i=>[i.typeId,i.amount,i.data]),before);
});
for(const after of [false,true])test(`Tailor outer replacement throws ${after?'after':'before'} write`,()=>{
 const f=fixture(),s=f.engine();s.enqueue(f.request);const set=f.from.setItem.bind(f.from);f.from.setItem=(...a)=>{if(after)set(...a);throw Error('native replacement');};f.run(s);f.from.setItem=set;f.run(f.reload());assert.equal([...inside(f.from),...inside(f.to)].filter(x=>x.typeId==='minecraft:banner').length,after?1:0);
});
test('Paid textile survives full output, unload, cancellation and collection without duplication',()=>{
 for(const collect of [false,true]){
  const f=fixture(),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);let collected;
  f.from.moveItem=(...a)=>{if(collect){move(...a);collected=f.to.getItem(0);f.to.setItem(0,undefined);}throw Error('unloaded');};f.run(s);f.from.moveItem=move;
  if(!collect){f.block('Tailor unloaded');f.run(f.reload());assert.equal(inside(f.from)[0].typeId,'minecraft:banner');f.block('');for(let n=0;n<27;n++)f.to.setItem(n,new Item('minecraft:stone',64));f.run(f.reload());assert.equal(inside(f.from)[0].typeId,'minecraft:banner');f.reload().cancel('tailor:1');}
  f.run(f.reload());assert.equal(f.records.get('tailor:1').state,'cancelled');assert.equal(collect?collected.items.filter(Boolean).length:inside(f.from).length,1);assert.equal(inside(f.to).length,0);
 }
});
test('Fresh final recipe validation rejects edits and missing native generation before any debit',()=>{
 const f=fixture(),plan=f.adapter.prepare({...f.request,version:1});f.from.setItem(0,new Bundle([new Item('minecraft:blue_wool',6)]));assert.throws(()=>plan.commit(),/red wool/);assert.equal(inside(f.to).length,0);
 const g=fixture();assert.throws(()=>textilePackage(g.request,g.from.getItem(0),{ItemStack:Item,loot:{getLootTable:()=>undefined}}),/Native textile design unavailable/);assert.equal(inside(g.from)[0].amount,6);
 assert.throws(()=>commission({kind:'banner',color:'red',pattern:'receipt_only'}));
});
test('Actual legacy Tailor site requires housed attendance and an intact loom, walking instead of teleporting output',()=>{
 const f=workerFixture(),b={id:'tailor',variant:'workshop_home',origin:{x:30,y:64,z:30}},site=workplacesFor(b).find(s=>s.role==='tailor');assert(site);f.v.completed=[b];const home=housingSlots([b])[0];assert(home);
 const r={role:'tailor',home:{building:home.building,bed:home.bed},work:{building:'tailor:workshop_home',slot:String(site.slot)}};
 for(const z of [0,1])f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 const at={x:b.origin.x+site.station.x,y:b.origin.y+site.station.y,z:b.origin.z+site.station.z},stand={x:b.origin.x+site.x,y:b.origin.y+site.y,z:b.origin.z+site.z};f.read(at).setType('minecraft:loom');f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 const args={v:f.v,r,actor:f.actor,read:f.read,job:f.job,go:f.api.go,now:0};let destination;args.go=(j,a,p)=>{destination=p;};assert.throws(()=>tailorContext(args),/walking/);assert.deepEqual(destination,stand);assert.notDeepEqual(f.actor.location,stand);f.actor.location=stand;assert.deepEqual(tailorContext(args),at);f.read(at).setType('minecraft:air');assert.throws(()=>tailorContext(args),/assigned loom/);r.home=null;assert.throws(()=>tailorContext(args),/housed/);
});

test('Supply graph describes real commissions and keeps free clinic care independent',async()=>{
 const {SUPPLY_GRAPH}=await import('../packs/living_villages_bp/scripts/supply-graph.js');
 const tailor=SUPPLY_GRAPH.nodes.find(n=>n.id==='service:tailor_commission');assert(tailor&&!tailor.planned);assert.match(tailor.description,/no healing/);assert(!SUPPLY_GRAPH.nodes.some(n=>n.id==='service:planned:profession:tailor'));
 assert(!SUPPLY_GRAPH.edges.some(e=>e.from==='resource:living_villages:bandage'&&e.to==='service:clinic'));
});

test('Registered workforce tick processes a housed Tailor commission through the production loom and native store adapters',async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 for(const carrier of ['minecraft:bundle','living_villages:tailor_carrier']){
 const f=workerFixture(),b={id:'tailor',variant:'workshop_home',origin:{x:20,y:64,z:20}},site=workplacesFor(b).find(s=>s.role==='tailor');f.v.completed=[b];
 const stand={x:b.origin.x+site.x,y:b.origin.y+site.y,z:b.origin.z+site.z},at={x:b.origin.x+site.station.x,y:b.origin.y+site.station.y,z:b.origin.z+site.station.z};
 const home=housingSlots([b])[0];for(const z of [0,1])f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 f.read(at).setType('minecraft:loom');f.read(stand).setType('minecraft:air');f.read({...stand,y:stand.y+1}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');
 f.actor.location={x:stand.x+.5,y:stand.y,z:stand.z+.5};
 const resident={id:f.actor.id,kind:'custom',role:'tailor',home:{building:home.building,bed:home.bed},work:{building:'tailor:workshop_home',slot:String(site.slot)}};f.v.residents=[resident];
 const source={...stand,x:stand.x-2},destination={...stand,x:stand.x+2},c={kind:'banner',color:'blue',pattern:'black_border'};
 f.chest(source).setItem(0,new Bundle(Object.entries(textileRecipe(c).inputs).map(([id,n])=>new Item(id,n)),{},carrier));f.chest(destination);
 for(const p of [source,destination]){f.read({...p,z:p.z-1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y+1}).setType('minecraft:air');f.read({...p,z:p.z-1,y:p.y-1}).setType('minecraft:stone');}
 const world=Object.create(f.api.world);world.getLootTableManager=()=>loot;
 const w=createWorkforce({...f.api,world,ItemStack:Item,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false,public:[destination]});const job=w.getJob(f.v,resident);w.api.put({...job,store:source});
 w.services.enqueue({id:'runtime-tailor',village:f.v.id,staff:resident.id,role:'tailor',service:'tailor_commission',definition:1,source,destination,slot:0,commission:c});
 for(let n=0;n<3;n++)w.tick();
 assert.equal(w.services.records.get('runtime-tailor').state,'completed',JSON.stringify(w.services.records.get('runtime-tailor')));
 assert.equal(inside(f.stores.container(destination))[0].data.base_color,'blue');assert.deepEqual(inside(f.stores.container(destination))[0].data.patterns,[{color:'black',pattern:'border'}]);assert.equal(inside(f.stores.container(source)).length,0);assert.equal(f.stores.container(destination).getItem(0).typeId,carrier);
 }
});

for(const kind of ['textile','bed','banner','bandage'])test(`Crafted carrier runs real Tailor service and recovery for ${kind} without changing its item identity`,()=>{
 const c={kind,color:kind==='bandage'?'white':'blue',pattern:kind==='banner'?'black_border':'plain'},f=fixture(c,'living_villages:tailor_carrier'),s=f.engine();s.enqueue(f.request);
 const move=f.from.moveItem.bind(f.from);f.from.moveItem=()=>{throw Error('delivery interrupted');};f.run(s);
 const paid=f.from.getItem(0);assert.equal(paid.typeId,'living_villages:tailor_carrier');assert.equal(paid.getDynamicProperty('foreign:opaque'),'retained');assert.equal(paid.nameTag,'Commission bag');assert.equal(inside(f.from).length,1);
 f.from.moveItem=move;f.run(f.reload());assert.equal(f.records.get('tailor:1').state,'completed');assert.equal(f.to.getItem(0).typeId,'living_villages:tailor_carrier');assert.equal(inside(f.to)[0].typeId,textileRecipe(c).output);assert.equal(inside(f.to)[0].amount,kind==='bandage'?2:1);f.run(f.reload());assert.equal(inside(f.to).length,1);
});
test('Crafted carrier retains opaque unused native contents and refuses to spend special inputs',()=>{
 const f=fixture({kind:'textile',color:'blue',pattern:'plain'},'living_villages:tailor_carrier');
 const original=f.from.getItem(0),special=new Item('minecraft:string',7,{'foreign:opaque':['retain',73]});special.nameTag='Do not weave';original.items.push(special);f.from.setItem(0,original);
 const s=f.engine();s.enqueue(f.request);f.run(s);const retained=inside(f.to).find(i=>i.nameTag==='Do not weave');assert.deepEqual(retained.data,{'foreign:opaque':['retain',73]});assert.equal(retained.amount,7);
 const g=fixture({kind:'textile',color:'blue',pattern:'plain'},'living_villages:tailor_carrier'),input=g.from.getItem(0);input.items[0].data={unknown:true};g.from.setItem(0,input);const t=g.engine();t.enqueue(g.request);g.run(t);assert.equal(g.records.get('tailor:1').state,'waiting');assert.equal(inside(g.from)[0].amount,4);assert.equal(g.to.getItem(0),undefined);
});
for(const after of [false,true])test(`Crafted carrier replacement failure ${after?'after':'before'} preserves exact unpaid or paid batch`,()=>{
 const f=fixture(undefined,'living_villages:tailor_carrier'),s=f.engine();s.enqueue(f.request);const set=f.from.setItem.bind(f.from);
 f.from.setItem=(...a)=>{if(after)set(...a);throw Error('outer native write');};f.run(s);f.from.setItem=set;f.run(f.reload());const all=[...inside(f.from),...inside(f.to)];assert.equal(all.filter(i=>i.typeId==='minecraft:banner').length,after?1:0);assert.equal(all.filter(i=>i.typeId==='minecraft:red_wool').reduce((n,i)=>n+i.amount,0),after?0:6);
});
test('Crafted carrier paid cancellation and collected output never replay into a replacement carrier',()=>{
 for(const collect of [false,true]){
  const f=fixture(undefined,'living_villages:tailor_carrier'),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);let owned;
  f.from.moveItem=(...a)=>{if(collect){move(...a);owned=f.to.getItem(0);f.to.setItem(0,undefined);}throw Error('delivery failed');};f.run(s);f.from.moveItem=move;
  if(!collect){owned=f.from.getItem(0);s.cancel('tailor:1');}else f.from.setItem(0,new Bundle([new Item('minecraft:diamond',1)],{},'living_villages:tailor_carrier'));
  f.run(f.reload());assert.equal(f.records.get('tailor:1').state,'cancelled');assert.equal(owned.typeId,'living_villages:tailor_carrier');assert.equal(owned.items.filter(i=>i?.typeId==='minecraft:banner').length,1);assert.equal(f.to.getItem(0),undefined);
  if(collect)assert.equal(inside(f.from)[0].typeId,'minecraft:diamond');
 }
});
test('Native carrier definition, UI textures and actual Java asset adapter share a paid survival recipe',async()=>{
 const {tailorCarrierAssets}=await import('../tools/java/tailor-carrier-assets.mjs');
 const recipe=JSON.parse(fs.readFileSync('packs/living_villages_bp/recipes/tailor_carrier.json')),r=recipe['minecraft:recipe_shaped'];
 assert.deepEqual(r.pattern,['S S','L L']);assert.deepEqual(r.key,{S:{item:'minecraft:string'},L:{item:'minecraft:leather'}});assert.deepEqual(r.result,{item:'living_villages:tailor_carrier',count:1});assert.deepEqual(r.tags,['crafting_table']);
 const native=tailorCarrierAssets(recipe);assert.deepEqual(native['data/living_villages/recipe/tailor_carrier.json'],{type:'minecraft:crafting_shaped',category:'misc',pattern:r.pattern,key:r.key,result:{id:'living_villages:tailor_carrier',count:1}});assert.deepEqual(native['data/living_villages/advancement/recipes/tailor_carrier.json'].rewards,{recipes:['living_villages:tailor_carrier']});
 assert.throws(()=>tailorCarrierAssets({'minecraft:recipe_shaped':{...r,result:{item:r.result.item,count:2}}}),/Unsupported/);
 const item=JSON.parse(fs.readFileSync('packs/living_villages_bp/items/tailor_carrier.json'))['minecraft:item'];assert.equal(item.description.identifier,r.result.item);assert.equal(item.components['minecraft:max_stack_size'],1);assert.equal(item.components['minecraft:storage_item'].max_slots,64);assert.equal(item.components['minecraft:storage_weight_limit'].max_weight_limit,64);assert.equal(item.components['minecraft:storage_weight_modifier'].weight_in_storage_item,4);assert.equal(item.components['minecraft:bundle_interaction'].num_viewable_slots,12);
 assert.deepEqual(item.components['minecraft:icon'].textures,{default:'tailor_carrier',bundle_open_back:'tailor_carrier_open_back',bundle_open_front:'tailor_carrier_open_front'});
 const atlas=JSON.parse(fs.readFileSync('packs/living_villages_rp/textures/item_texture.json')),list=JSON.parse(fs.readFileSync('packs/living_villages_rp/textures/textures_list.json'));
 for(const name of ['tailor_carrier','tailor_carrier_open_front','tailor_carrier_open_back']){const path=atlas.texture_data[name].textures+'.png';assert(list.includes(path));const png=fs.readFileSync('packs/living_villages_rp/'+path);assert.equal(png.readUInt32BE(16),16);assert.equal(png.readUInt32BE(20),16);}
 const source=fs.readFileSync('tools/java/assets.mjs','utf8');assert.match(source,/Object.entries\(tailorCarrierAssets/);assert.match(source,/textures\/item\/tailor_carrier.png/);const build=fs.readFileSync('java/build.gradle','utf8');for(const input of ['packs/living_villages_bp/recipes/tailor_carrier.json','packs/living_villages_rp/textures/items/tailor_carrier.png'])assert(build.includes("file('../"+input+"')"),'Native asset task binds '+input);
});

test('Crafted carrier waits intact for full output and unloaded staff before paid cancellation',()=>{
 const f=fixture(undefined,'living_villages:tailor_carrier'),s=f.engine();s.enqueue(f.request);const move=f.from.moveItem.bind(f.from);f.from.moveItem=()=>{throw Error('output unloaded');};f.run(s);f.from.moveItem=move;
 const paid=f.from.getItem(0);assert.equal(paid.typeId,'living_villages:tailor_carrier');f.block('Tailor unloaded');f.run(f.reload());assert.equal(f.records.get('tailor:1').state,'prepared');
 f.block('');for(let n=0;n<27;n++)f.to.setItem(n,new Item('minecraft:stone',64));f.run(f.reload());assert.match(f.records.get('tailor:1').reason,/clear an output slot/);assert.equal(f.from.getItem(0).getDynamicProperty('foreign:opaque'),'retained');assert.deepEqual(inside(f.from)[0].data,paid.items.filter(Boolean)[0].data);
 f.reload().cancel('tailor:1');f.run(f.reload());assert.equal(f.records.get('tailor:1').state,'cancelled');assert.equal(inside(f.from)[0].typeId,'minecraft:banner');assert.equal(inside(f.to).length,0);
});

test('Authored Tailor module, carrier recipe and profession references declare their real reader-facing coverage',async()=>{
 const {TOPIC_SOURCES,RECIPE_TOPICS}=await import('../guidebook/coverage.mjs');
 const {BUILDING_NOTES,PROFESSION_NOTES}=await import('../guidebook/reference.mjs');
 assert.deepEqual(Object.entries(TOPIC_SOURCES).filter(([,modules])=>modules.includes('tailor')).map(([topic])=>topic),['people']);assert.equal(RECIPE_TOPICS.tailor_carrier,'people');
 const authored=fs.readFileSync('guidebook/content.mjs','utf8'),start=authored.indexOf("{id:'tailor-commissions'"),end=authored.indexOf("{id:'clinic-treatment'",start),page=authored.slice(start,end);
 assert(page.includes('data-recipe="living_villages:tailor_carrier"'));assert(page.includes('string / empty / string'));assert(page.includes('leather / empty / leather'));assert(page.includes('one empty reusable Tailor Carrier'));
 assert.match(BUILDING_NOTES.tailor.rule,/Tailor Carrier/);assert.match(PROFESSION_NOTES.tailor.machines,/tailororder/);assert(!PROFESSION_NOTES.tailor.machines.includes('textile processing remain player tasks'));
});

test('Reading Tailor role and building profiles preserves one real paid commission and native cargo',async()=>{
 const {supplyProfile}=await import('../guidebook/supply.mjs');const {SERVICE_DEFINITIONS}=await import('../packs/living_villages_bp/scripts/service-orders.js');const {SUPPLY_GRAPH}=await import('../packs/living_villages_bp/scripts/supply-graph.js');
 assert.deepEqual(Object.keys(SERVICE_DEFINITIONS).filter(id=>id.startsWith('tailor')),['tailor_commission']);assert.equal(SUPPLY_GRAPH.nodes.filter(n=>n.kind==='service'&&n.runtime==='tailor').length,1);
 const f=fixture(undefined,'living_villages:tailor_carrier'),s=f.engine();
 for(const kind of ['profession','building'])assert(supplyProfile(kind,'tailor',{}).includes('data-supply-service="service:tailor_commission"'));
 assert.equal(f.records.size,0);assert.equal(inside(f.from)[0].amount,6);assert.equal(f.to.getItem(0),undefined);
 s.enqueue(f.request);f.run(s);assert.equal(f.records.get('tailor:1').state,'completed');const paid=f.to.getItem(0);
 for(let n=0;n<4;n++)for(const kind of ['profession','building'])supplyProfile(kind,'tailor',{});
 f.run(f.reload());assert.equal(inside(f.from).length,0);assert.equal(inside(f.to).length,1);assert.equal(inside(f.to)[0].typeId,'minecraft:banner');assert.deepEqual(inside(f.to)[0].data,paid.items.filter(Boolean)[0].data);assert.equal(f.to.getItem(0).getDynamicProperty('foreign:opaque'),'retained');assert.equal(f.records.size,1);
});

// Physical movement is observed separately from service ticks: production route
// callbacks request walking and cannot move the actor or remotely admit its cargo.
const mockNativeCargo=b=>b.items.filter(Boolean).map(i=>({typeId:i.typeId,amount:i.amount,data:i.data,props:i.props,nameTag:i.nameTag,lore:i.lore,damage:i.damage,maxAmount:i.maxAmount}));
function deliveryFixture(kind='commission'){
 const f=fixture({kind:'banner',color:'blue',pattern:'black_border'},'living_villages:tailor_carrier');
 f.v.completed=[{id:kind==='clinic'?'doctor':'tailor',variant:kind==='clinic'?'clinic':'workshop_home',origin:{x:40,y:64,z:0},decorVersion:3}];
 const target=tailorDestinations(f.v).find(d=>d.kind===kind);assert(target,'real catalog destination');
 const to=f.chest(target.at);to.isValid=true;for(const [x,z]of [[1,0],[-1,0],[0,1],[0,-1]]){f.read({...target.at,x:target.at.x+x,z:target.at.z+z}).setType('minecraft:air');f.read({...target.at,x:target.at.x+x,z:target.at.z+z,y:target.at.y-1}).setType('minecraft:stone');f.read({...target.at,x:target.at.x+x,z:target.at.z+z,y:target.at.y+1}).setType('minecraft:air');}
 to.setItem(26,new Bundle([],{'foreign:seal':'kept'},'living_villages:tailor_carrier'));
 const seal=sealTailorDestination(to,26,'seal:route');f.request.destination=target.at;f.request.delivery={...target,seal};
 const bag=f.actor.inventory;bag.moveItem=(from,slot,destination)=>{const item=bag.getItem(from);if(!item||destination.getItem(slot))throw Error('Native move refused');destination.setItem(slot,item);bag.setItem(from,undefined);};
 let walking,loom=true;const disk=new Map();
 const adapter=()=>createNativeServiceAdapter({stores:f.stores,read:f.read,entity:()=>f.actor,ItemStack:Item,loot,tailorReady:()=>{if(!loom)throw Error('Loom broken');},tailorTarget:o=>resolveTailorDelivery(f.v,o),tailorTravel:(o,at)=>tailorTravel({actor:f.actor,at,read:f.read,go:p=>{walking=p;}})});
 const engine=()=>createServiceOrders({records:f.records,put:o=>{f.records.set(o.id,o);disk.set(o.id,structuredClone(o));return o;},adapter:adapter(),ready:()=>{if(!f.actor.isValid)throw Error('Tailor unloaded');}});
 let service=engine();service.enqueue(f.request);service.approveDelivery(f.request.id);
 const step=(n=1)=>{for(let i=0;i<n;i++)service.step(f.request.id);};
 const reload=()=>{f.records.clear();for(const [id,o]of disk)f.records.set(id,structuredClone(o));service=engine();};
 return {...f,to,bag,step,reload,order:()=>f.records.get(f.request.id),approve:()=>service.approveDelivery(f.request.id),cancel:()=>service.cancel(f.request.id),walking:()=>walking,arrive:()=>{assert(walking);f.actor.location={x:walking.x+.5,y:walking.y,z:walking.z+.5};},breakLoom:()=>{loom=false;}};
}
import {tailorDestinations,sealTailorDestination,resolveTailorDelivery,tailorTravel,TAILOR_SEAL} from '../packs/living_villages_bp/scripts/tailor-delivery.js';
test('Tailor access uses an already reachable safe face and otherwise walks to the nearest standing center',()=>{
 const f=workerFixture();f.r.terrain=p=>p.y<64?'minecraft:stone':'minecraft:air';const at={x:2,y:64,z:2},moves=[];f.actor.location={x:.5,y:64,z:2.5};
 tailorTravel({actor:f.actor,at,read:f.read,go:p=>moves.push(p)});assert.deepEqual(moves,[],'Standing west of the store must not force a walk around to its east face');
 f.actor.location={x:-5.5,y:64,z:2.5};const before={...f.actor.location};assert.throws(()=>tailorTravel({actor:f.actor,at,read:f.read,go:p=>moves.push(p)}),/carrying/);assert.deepEqual(moves,[{x:1,y:64,z:2}]);assert.deepEqual(f.actor.location,before,'Only native navigation may move the worker');
});
test('Tailor nearest approach still rejects blocked, unsupported and unloaded standing cells',()=>{
 const f=workerFixture();f.r.terrain=p=>p.y<64?'minecraft:stone':'minecraft:air';const at={x:2,y:64,z:2},moves=[];f.actor.location={x:-5.5,y:64,z:2.5};f.read({x:1,y:64,z:2}).setType('minecraft:stone');
 assert.throws(()=>tailorTravel({actor:f.actor,at,read:f.read,go:p=>moves.push(p)}),/carrying/);assert.deepEqual(moves,[{x:2,y:64,z:3}]);moves.length=0;
 for(const [x,z]of [[1,0],[-1,0],[0,1],[0,-1]])f.read({x:at.x+x,y:63,z:at.z+z}).setType('minecraft:air');
 assert.throws(()=>tailorTravel({actor:f.actor,at,read:f.read,go:p=>moves.push(p)}),/loaded clear standing space/);assert.deepEqual(moves,[]);
 assert.throws(()=>tailorTravel({actor:f.actor,at,read:()=>undefined,go:()=>assert.fail('Unloaded access cannot dispatch')}),/loaded clear standing space/);
});
for(const kind of ['housing','clinic','commission'])test(`Selected ${kind} destination requires actual pickup, walking and sealed native admission`,()=>{
 const f=deliveryFixture(kind);f.step(7);assert.equal(f.order().state,'prepared');assert.equal(f.from.getItem(0),undefined);assert(f.bag.getItem(0));assert.equal(f.to.getItem(0),undefined);assert(f.walking());
 const original=f.bag.getItem(0);assert.equal(original.getDynamicProperty('foreign:opaque'),'retained');assert.equal(original.nameTag,'Commission bag');f.breakLoom();f.step(3);assert.equal(f.to.getItem(0),undefined,'ticks alone cannot teleport cargo');
 f.arrive();f.step();assert.equal(f.order().state,'completed');assert.equal(f.bag.getItem(0),undefined);assert.deepEqual(mockNativeCargo(f.to.getItem(0)),mockNativeCargo(original));assert.deepEqual(inside(f.to)[0].data,{function:'set_banner_details',type:0,base_color:'blue',patterns:[{color:'black',pattern:'border'}]});
 assert.equal(f.to.getItem(26).getDynamicProperty('foreign:seal'),'kept');assert.equal(f.to.getItem(26).getDynamicProperty(TAILOR_SEAL),'seal:route');
 const collected=f.to.getItem(0);f.to.setItem(0,undefined);f.reload();f.step(5);assert.equal(f.to.getItem(0),undefined);assert.equal(collected.getDynamicProperty('foreign:opaque'),'retained');
});
test('Transit reload needs explicit endpoint reapproval; full, replaced, changed and unsealed endpoints preserve the paid batch',()=>{
 const f=deliveryFixture();f.step(7);const paid=f.bag.getItem(0);f.reload();f.step();assert.match(f.order().reason,/Reapprove/);f.approve();
 const seal=f.to.getItem(26);f.to.setItem(26,undefined);f.step();assert.match(f.order().reason,/seal/);assert.deepEqual(mockNativeCargo(f.bag.getItem(0)),mockNativeCargo(paid));f.to.setItem(26,seal);
 f.v.completed[0].origin.x++;f.step();assert.match(f.order().reason,/destination changed/);f.v.completed[0].origin.x--;
 f.to.isValid=false;f.step();assert.match(f.order().reason,/Reapprove/);f.to.isValid=true;f.approve();f.step();f.arrive();
 for(let n=0;n<26;n++)f.to.setItem(n,new Item('minecraft:stone',64));f.step();assert.match(f.order().reason,/full/);assert.deepEqual(mockNativeCargo(f.bag.getItem(0)),mockNativeCargo(paid));
 f.to.setItem(0,undefined);f.step();assert.equal(f.order().state,'completed');
});
test('Cancellation during native transit walks the paid unchanged carrier back, waits for capacity and never refunds ingredients',()=>{
 const f=deliveryFixture();f.step(7);f.step();f.arrive();f.cancel();f.step();assert.equal(f.order().state,'prepared');assert.equal(f.from.getItem(0),undefined);f.arrive();
 for(let n=0;n<27;n++)f.from.setItem(n,new Item('minecraft:stone',64));f.step();assert.match(f.order().reason,/full/);assert(f.bag.getItem(0));
 f.from.setItem(0,undefined);f.step();assert.equal(f.order().state,'cancelled');assert.equal(f.bag.getItem(0),undefined);assert.equal(inside(f.from)[0].typeId,'minecraft:banner');assert.equal(inside(f.from)[0].amount,1);f.reload();f.step(5);assert.equal(inside(f.from).length,1);
});
test('Native route authority rejects redirection and detects interrupted pickup/admission without replay',()=>{
 for(const stage of ['pickup','admission']){
  const f=deliveryFixture();const inv=stage==='pickup'?f.from:f.bag,move=inv.moveItem.bind(inv);let failed=false;
  inv.moveItem=(...args)=>{move(...args);if(!failed){failed=true;throw Error('Interrupted after native '+stage);}};
  f.step(7);if(stage==='admission'){f.arrive();f.step();}assert(failed);inv.moveItem=move;
  f.reload();f.approve();f.step();if(f.order().state!=='completed'){f.arrive();f.step();}assert.equal(f.order().state,'completed');assert.equal(inside(f.to).length,1);assert.equal(inside(f.from).length,0);
 }
 const f=deliveryFixture();f.step(7);f.records.get(f.request.id).delivery.kind='housing';f.approve();f.step();assert.match(f.order().reason,/authority changed/);assert(f.bag.getItem(0));assert.equal(f.to.getItem(0),undefined);
});
test('Destination seal setup spends no phantom stock and refuses nonempty/paid carriers while preserving original metadata',()=>{
 const f=deliveryFixture();const existing=f.to.getItem(26);assert.equal(sealTailorDestination(f.to,26,'different'),existing.getDynamicProperty(TAILOR_SEAL));
 f.to.setItem(25,new Bundle([new Item('minecraft:diamond',1)],{'foreign:opaque':'keep'},'living_villages:tailor_carrier'));assert.throws(()=>sealTailorDestination(f.to,25,'new'),/empty crafted/);assert.equal(f.to.getItem(25).items[0].typeId,'minecraft:diamond');
});
test('Linked native bins inside legacy building footprints qualify without adding containers or changing layouts',()=>{
 const v={completed:[{id:'tailor',variant:'workshop_home',origin:{x:20,y:64,z:20}}]},bin={x:22,y:64,z:22};
 assert.equal(tailorDestinations(v).length,0);const targets=tailorDestinations(v,[bin]);assert(targets.some(t=>t.kind==='housing'));assert(targets.some(t=>t.kind==='commission'));
 const d={...targets[0],seal:'seal:old'};resolveTailorDelivery(v,{delivery:d,destination:bin},[bin]);assert.throws(()=>resolveTailorDelivery(v,{delivery:d,destination:bin},[]),/destination changed/);assert.equal(v.completed[0].decorVersion,undefined);
});
test('Moving the portable seal into a replacement container never silently renews its approval, and absent staff retain native custody',()=>{
 const f=deliveryFixture();f.step(7);const original=f.bag.getItem(0),seal=f.to.getItem(26),at=f.request.destination;
 f.to.isValid=false;f.read(at).setType('minecraft:air');const replacement=f.chest(at);replacement.isValid=true;replacement.setItem(26,seal);f.step();assert.match(f.order().reason,/Reapprove/);assert.equal(replacement.getItem(0),undefined);
 f.approve();f.actor.isValid=false;f.step();assert.match(f.order().reason,/unloaded/);assert.deepEqual(mockNativeCargo(f.bag.getItem(0)),mockNativeCargo(original));
 f.actor.isValid=true;f.step();f.arrive();f.step();assert.equal(f.order().state,'completed');assert.equal(replacement.getItem(0).getDynamicProperty('foreign:opaque'),'retained');
});
test('Actual workforce service scheduling retains walking guides across another queued order and admits only after incremental movement',async()=>{
 const {createWorkforce}=await import('../packs/living_villages_bp/scripts/workforce-runtime.js');
 const f=workerFixture(),b={id:'tailor',variant:'workshop_home',origin:{x:20,y:64,z:20}},clinic={id:'doctor',variant:'clinic',decorVersion:3,origin:{x:45,y:64,z:20}};f.v.completed=[b,clinic];
 const site=workplacesFor(b).find(s=>s.role==='tailor'),stand={x:b.origin.x+site.x,y:b.origin.y+site.y,z:b.origin.z+site.z},loom={x:b.origin.x+site.station.x,y:b.origin.y+site.station.y,z:b.origin.z+site.station.z};
 const home=housingSlots([b])[0];for(let z=0;z<2;z++)f.read({x:Math.floor(home.location.x),y:home.location.y,z:Math.floor(home.location.z)+z}).setType('minecraft:bed');
 f.read(loom).setType('minecraft:loom');for(const dy of [0,1])f.read({...stand,y:stand.y+dy}).setType('minecraft:air');f.read({...stand,y:stand.y-1}).setType('minecraft:stone');f.actor.location={x:stand.x+.5,y:stand.y,z:stand.z+.5};
 const source={...stand,x:stand.x-2},target=tailorDestinations(f.v).find(d=>d.kind==='clinic'),c={kind:'banner',color:'blue',pattern:'black_border'};
 const from=f.chest(source),to=f.chest(target.at);to.isValid=true;from.setItem(0,new Bundle(Object.entries(textileRecipe(c).inputs).map(([id,n])=>new Item(id,n)),{'foreign:opaque':'runtime'},'living_villages:tailor_carrier'));to.setItem(26,new Bundle([],{},'living_villages:tailor_carrier'));
 for(const p of [source,target.at])for(const [x,z]of [[1,0],[-1,0],[0,1],[0,-1]]){f.read({...p,x:p.x+x,z:p.z+z}).setType('minecraft:air');f.read({...p,x:p.x+x,z:p.z+z,y:p.y+1}).setType('minecraft:air');f.read({...p,x:p.x+x,z:p.z+z,y:p.y-1}).setType('minecraft:stone');}
 const resident={id:f.actor.id,kind:'custom',role:'tailor',manualRole:true,home:{building:home.building,bed:home.bed},work:{building:'tailor:workshop_home',slot:String(site.slot)}};f.v.residents=[resident];
 const bag=f.actor.inventory;bag.moveItem=(n,slot,dest)=>{const item=bag.getItem(n);assert(!dest.getItem(slot));dest.setItem(slot,item);bag.setItem(n,undefined);};
 const world=Object.create(f.api.world);world.getLootTableManager=()=>loot;
 const w=createWorkforce({...f.api,world,ItemStack:Item,roads:{all:()=>[]},save:()=>{}});w.init();w.configure(f.v,{enabled:true,automatic:false});w.api.put({...w.getJob(f.v,resident),store:source});
 const seal=sealTailorDestination(to,26,'seal:runtime-route');w.services.enqueue({id:'runtime-route',village:f.v.id,staff:resident.id,role:'tailor',service:'tailor_commission',definition:1,source,destination:target.at,slot:0,commission:c,delivery:{...target,seal}});w.services.approveDelivery('runtime-route');
 w.services.enqueue({id:'unloaded-other-order',village:f.v.id,staff:'unloaded-other-staff',role:'farmer',service:'native_delivery',definition:1,source,destination:target.at,slot:0});
 let steps=0,observedGuide=false,priorGuide;
 for(let n=0;n<80;n++){
  f.r.absoluteTime=100000+n*20;
  const before={...f.actor.location};w.tick();assert.deepEqual(f.actor.location,before,'Production service must never teleport actor');
  if(w.services.records.get('runtime-route').state==='completed')break;
  const guide=f.r.entities.find(e=>e.isValid&&e.typeId==='living_villages:worker_guide');if(!guide)continue;if(priorGuide)assert.equal(guide,priorGuide,'Actual workforce ticks must retain the native guide, not recreate its follow target');priorGuide=guide;observedGuide=true;assert(f.actor.events.some(e=>e.startsWith('living_villages:worker_nav_')));
  // Mock engine integrates a small AI walking step AFTER the real runtime tick.
  const dx=guide.location.x-before.x,dz=guide.location.z-before.z,distance=Math.hypot(dx,dz),delta=Math.min(1.5,distance);if(distance){f.actor.location={x:before.x+dx/distance*delta,y:guide.location.y,z:before.z+dz/distance*delta};steps++;}
 }
 assert(observedGuide,'A retained live native guide must exist after service scheduling');assert(steps>5,'No instant hop to remote endpoint');assert.equal(w.services.records.get('runtime-route').state,'completed');assert.equal(from.getItem(0),undefined);assert.equal(to.getItem(0).getDynamicProperty('foreign:opaque'),'runtime');assert.deepEqual(inside(to)[0].data.patterns,[{color:'black',pattern:'border'}]);for(let n=0;n<4;n++){f.r.absoluteTime+=20;w.tick();}assert.equal(resident.role,'tailor','An explicitly assigned Tailor remains available for the next commission');assert.deepEqual(resident.work,{building:'tailor:workshop_home',slot:String(site.slot)});
});
test('A full or edited Tailor inventory after payment retains its source batch until real native pickup can fit',()=>{
 const f=deliveryFixture();f.step(3);assert(f.from.getItem(0).getDynamicProperty('living_villages:tailor_batch'));
 for(let n=0;n<f.bag.size;n++)f.bag.setItem(n,new Item('minecraft:diamond',64));f.step();assert.match(f.order().reason,/full/);assert.equal(f.from.getItem(0).getDynamicProperty('foreign:opaque'),'retained');assert.equal(f.to.getItem(0),undefined);
 f.bag.setItem(0,undefined);f.step(2);assert.equal(f.from.getItem(0),undefined);assert.equal(f.bag.getItem(1).typeId,'minecraft:diamond');f.arrive();f.step();assert.equal(f.order().state,'completed');assert.equal(inside(f.to).length,1);
});
test('Script restart cancellation can reconcile loaded native participants and return without renewing target publication authority',()=>{
 const f=deliveryFixture();f.step(7);f.step();f.arrive();f.reload();f.cancel();f.step();assert.equal(f.order().state,'prepared');f.arrive();f.step();assert.equal(f.order().state,'cancelled');assert.equal(inside(f.from).length,1);assert.equal(f.to.getItem(0),undefined);
});
test('Routed native batch preserves unused special matching wool and opaque inner metadata through pickup, reload and destination admission',()=>{
 const f=deliveryFixture(),carrier=f.from.getItem(0),keepsake=new Item('minecraft:blue_wool',2);keepsake.nameTag='Personal wool';keepsake.setDynamicProperty('foreign:inner','untouched');carrier.items.push(keepsake);f.from.setItem(0,carrier);
 f.step(7);f.reload();f.approve();f.step();f.arrive();f.step();assert.equal(f.order().state,'completed');const goods=inside(f.to);assert.equal(goods.find(i=>i.typeId==='minecraft:banner').amount,1);const retained=goods.find(i=>i.nameTag==='Personal wool');assert.equal(retained.amount,2);assert.equal(retained.getDynamicProperty('foreign:inner'),'untouched');assert.equal(f.to.getItem(0).getDynamicProperty('foreign:opaque'),'retained');
});
test('Unavailable native endpoint identity and changed container topology cannot certify delivery',()=>{
 const f=deliveryFixture();f.to.isValid=undefined;assert.throws(()=>f.approve(),/identity unavailable/);f.step();assert.match(f.order().reason,/Reapprove/);assert.equal(f.from.getItem(0).getDynamicProperty('living_villages:tailor_batch'),undefined);
 f.to.isValid=true;f.approve();const size=f.to.size;f.to.size=size+1;f.step();assert.match(f.order().reason,/Reapprove/);f.to.size=size;f.approve();f.step(7);f.arrive();f.step();assert.equal(f.order().state,'completed');
});
