import test from 'node:test';
import assert from 'node:assert/strict';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {createMoatClaim,validateMoatClaim,moatCost,previewMoat,moatCellKey} from '../packs/living_villages_bp/scripts/moat-claims.js';
import {createMoatJournal} from '../packs/living_villages_bp/scripts/moat-journal.js';
import {nativeTemplate} from '../tools/java/template.mjs';
const copy=x=>structuredClone(x);
const fixture=()=>({version:1,id:'moat:1',origin:{x:0,y:0,z:0},cells:Array.from({length:40},(_,x)=>({x,y:1,z:0})),fillableCount:40,migration:'legacy-uncredited',revision:0});

test('Moat exact prices and legacy migration never infer paid credit',()=>{
 for(const n of [1,19,20,21,39,40,41,16384]){
  assert.equal(moatCost('dry',n),0);assert.equal(moatCost('water',n),2);assert.equal(moatCost('lava',n),Math.ceil(n/20));
 }
 for(const n of [0,-1,1.5,NaN,Infinity,16385])assert.throws(()=>moatCost('lava',n));
 const c=fixture(),before=copy(c),p=previewMoat(c,'lava',()=>({type:'minecraft:water'}));
 assert.equal(p.cost,2);assert.equal(p.problems.length,40);assert(p.problems.every(p=>p.kind==='foreign-fluid'));
 assert.deepEqual(c,before);assert.equal(c.paid,undefined);
});

for(const variant of ['water_ring_hall','garden_citadel','twin_bridge_refuge'])for(const decor of [0,2,3])test(`Claim uses final authored fluid cells without changing ${variant} v${decor}`,()=>{
 const p=blueprint('moated_fortress',variant,null,79,decor),before=JSON.stringify(p),o={x:-700,y:40,z:80};
 const c=createMoatClaim('moat:shape',o,p);
 assert.equal(JSON.stringify(p),before);
 const fluid=new Set(p.blocks.filter(b=>b.type==='minecraft:water').map(moatCellKey));
 assert.equal(c.fillableCount,fluid.size);
 for(const at of c.cells)assert(fluid.has(moatCellKey({x:at.x-o.x,y:at.y-o.y,z:at.z-o.z})));
 assert.equal(c.migration,'legacy-uncredited');assert.equal(c.revision,0);
});

test('Preview rejects unloaded cells, obstructions, foreign fluid and ABA ownership',()=>{
 const c=fixture(),owned=new Map([['0,1,0',{revision:9,state:'source'}],['1,1,0',{revision:9,state:'source'}]]);
 const p=previewMoat(c,'water',p=>p.x===0?{type:'minecraft:water',revision:9,state:'source'}:
  p.x===1?{type:'minecraft:water',revision:11,state:'source'}:
  p.x===2?undefined:p.x===3?{type:'minecraft:chest'}:{type:'minecraft:air'},owned);
 assert.deepEqual(p.problems.map(p=>p.kind),['foreign-fluid','unloaded','blocked']);
 const invalid=copy(c);invalid.cells[1]=invalid.cells[0];assert.throws(()=>validateMoatClaim(invalid));
 invalid.version=2;assert.throws(()=>validateMoatClaim(invalid));
});

// Separate mock source/world/collector snapshots. This tests the orchestration
// contract, not Bedrock or Java native serialization/admission correctness.
function rig(stop){
 let wal=new Map(),serial=0,stopped=false;
 let source={buckets:[{native:'opaque A'},{native:'opaque B'}],debit:false};
 let world={filled:false,drained:false,foreign:'player diamond block',outside:'player lava'};
 let collector={buckets:[],receipt:false};
 const disk={};
 const boundary=(name,fn)=>{if(stop===name+':before'&&!stopped){stopped=true;throw Error('power loss');}fn();if(stop===name+':after'&&!stopped){stopped=true;throw Error('power loss');}};
 const put=(name,x)=>boundary(name,()=>{disk[name]=copy(x);});
 put('source',source);put('world',world);put('collector',collector);
 let payload;
 const adapter={inspect(){assert.equal(source.buckets.length,2);},reserve(){payload=copy(source.buckets);disk.payload=copy(payload);},
  debit(){if(!source.debit){source={buckets:[],debit:true};put('debit',source);disk.source=copy(source);}return true;},
  fill(){assert(source.debit);world.filled=true;put('fill',world);disk.world=copy(world);return true;},
  drain(){world.filled=false;world.drained=true;put('drain',world);disk.world=copy(world);return true;},
  refund(){assert(world.drained);if(!collector.receipt){collector={buckets:copy(payload),receipt:true};put('refund',collector);disk.collector=copy(collector);}return true;}};
 const open=()=>createMoatJournal({records:wal,issue:()=>`issued:${++serial}`,write:o=>boundary('wal:'+o.phase,()=>wal.set(o.id,copy(o))),adapter});
 return {open,adapter,disk,reload(){source=copy(disk.debit??disk.source);world=copy(disk.drain??disk.fill??disk.world);collector=copy(disk.refund??disk.collector);payload=copy(disk.payload);},get:()=>({source,world,collector,wal,stopped})};
}

test('Protocol charges two native vessels, retains empty-vessel custody and refunds once for forty lava cells',()=>{
 const r=rig(),j=r.open(),o=j.begin(fixture(),'lava','source','collector');
 j.step(o.id);j.step(o.id);assert.equal(r.get().source.buckets.length,0);
 assert.equal(r.get().world.filled,true);assert.equal(o.cost,2);
 j.dry(o.id);j.step(o.id);j.step(o.id);
 r.get().collector.buckets.length=0; // player consumes the proven refund
 for(let n=0;n<5;n++)j.step(o.id);
 assert.equal(r.get().collector.buckets.length,0);assert.equal(r.get().world.outside,'player lava');assert.equal(r.get().world.foreign,'player diamond block');
});

test('Journal faults poison the writer, reloaded receipt adapters reconcile without duplicate refund',()=>{
 for(const phase of ['debit','fill','paid','drain','refund','done'])for(const side of ['before','after']){
  const r=rig(`wal:${phase}:${side}`);let j=r.open(),id;
  try{const o=j.begin(fixture(),'water','source','collector');id=o.id;j.step(id);j.step(id);j.dry(id);j.step(id);j.step(id);}catch(e){assert.equal(e.message,'power loss');}
  assert(r.get().stopped);
  // A pre-intent failure has no extraction; no replay admission is guessed.
  if(!id)continue;
  assert.throws(()=>j.step(id),/uncertain/);
  r.reload();j=r.open();
  for(let n=0;n<8;n++){if(r.get().wal.get(id).phase==='paid')j.dry(id);j.step(id);}
  assert.equal(r.get().collector.buckets.length,2);
  assert.deepEqual(r.get().collector.buckets,[{native:'opaque A'},{native:'opaque B'}]);
  assert.equal(r.get().source.buckets.length,0);
 }
});

test('Same-claim multiplayer requests and reentrant native callbacks cannot start a second debit',()=>{
 const r=rig(),j=r.open(),c=fixture();let calls=0;
 r.adapter.inspect=()=>{calls++;assert.throws(()=>j.begin(c,'water','source','collector'),/in progress/);};
 const o=j.begin(c,'water','source','collector');assert.equal(calls,1);
 assert.throws(()=>j.begin(c,'lava','source','collector'),/existing/);
 assert.throws(()=>j.dry(o.id),/pending fill/);
 assert.equal(r.get().source.buckets.length,2);
});

test('Only explicitly new Java commissions start dry; saved legacy generator inputs retain exact wet cells and fixtures',()=>{
 const input={id:'moated_fortress',variant:'water_ring_hall',layoutSeed:79,decorVersion:3};
 const legacy=JSON.parse(nativeTemplate(JSON.stringify(input)));
 const managed=JSON.parse(nativeTemplate(JSON.stringify({...input,moatControlsVersion:1})));
 const keys=new Set(managed.moatBasin.cells.map(([x,y,z])=>`${x},${y},${z}`));
 assert.equal(managed.moatBasin.migration,'commissioned-dry');assert.equal(legacy.moatBasin.migration,'legacy-uncredited');
 assert.equal(managed.blocks.length,legacy.blocks.length);assert.equal(managed.moatBasin.fillableCount,keys.size);
 const state=(p,c)=>p.palette[c[3]],map=new Map(legacy.blocks.map(c=>[c.slice(0,3).join(','),state(legacy,c)]));
 for(const c of managed.blocks){const k=c.slice(0,3).join(',');assert.equal(state(managed,c),keys.has(k)?'minecraft:air':map.get(k));}
 assert.equal(legacy.blocks.filter(c=>state(legacy,c).startsWith('minecraft:water')).length,keys.size);
 assert.throws(()=>nativeTemplate(JSON.stringify({...input,moatControlsVersion:2})),/Unsupported/);
});
