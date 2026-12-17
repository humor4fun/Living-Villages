import test from 'node:test';
import assert from 'node:assert/strict';
import {loadFixtureArea,removeFixtureArea} from '../../tools/bedrock/templates/fixture-area.js';
const KEY='lv26:fixture_area';
function fixture(){
 const properties=new Map(),commands=[];let present=false,ticks=0;
 const world={getDynamicProperty:k=>properties.get(k),setDynamicProperty(k,v){if(v===undefined)properties.delete(k);else properties.set(k,v);}};
 const dimension={id:'minecraft:overworld',getBlock:()=>({typeId:'minecraft:air'}),runCommand(c){
  commands.push(c);
  if(c.startsWith('tickingarea add ')){if(present)throw Error('conflicting tickingarea name');present=true;}
  else if(c==='tickingarea remove lv26_probe'){if(!present)throw Error('missing tickingarea');present=false;}
  else if(c.startsWith('tickingarea preload ')){if(!present)throw Error('missing tickingarea');}
  else assert.fail('unexpected command '+c);
  return {successCount:1};
 }};
 const context={world,dimension,probe:'fixture-probe',stage:'custody-reload',idle:async n=>{ticks+=n;}};
 return {context,properties,commands,dimension,get ticks(){return ticks;},set present(v){present=v;}};
}
test('Initial creates exactly once; restart queries persisted named area and all16chunks without any allocation or SET',async()=>{
 const f=fixture(),initial=await loadFixtureArea({...f.context,phase:'initial'});
 assert.equal(f.commands.filter(c=>c.startsWith('tickingarea add ')).length,1);
 assert.equal(initial.queries.length,17);assert.equal(initial.loadedChunkSamples,16);
 const saved=f.properties.get(KEY);f.commands.length=0;
 const resumed=await loadFixtureArea({...f.context,phase:'restart'});
 assert.equal(resumed.creation,null);assert.deepEqual(resumed.definition,initial.definition);assert.equal(f.properties.get(KEY),saved);
 assert.deepEqual(f.commands,initial.queries.map(q=>q.command));
 assert.ok(f.commands.every(c=>/^tickingarea preload (lv26_probe|(?:8|24|40|56) 81 (?:8|24|40|56))$/.test(c)));
 assert.equal(new Set(f.commands).size,17);
 await assert.rejects(loadFixtureArea({...f.context,phase:'initial'}),/existing fixture identity/);
 assert.ok(!f.commands.some(c=>c.startsWith('tickingarea add ')));
});
test('Absent identity, wrong world/probe/stage/dimension/bounds/name/preload fail before restart commands',async()=>{
 for(const change of ['missing','probe','stage','dimension','bounds','name','preload']){
  const f=fixture();await loadFixtureArea({...f.context,phase:'initial'});f.commands.length=0;
  const row=JSON.parse(f.properties.get(KEY));
  if(change==='missing')f.properties.delete(KEY);
  else{if(change==='bounds')row.to=[31,95,63];else row[change]=change==='preload'?false:'WRONG';f.properties.set(KEY,JSON.stringify(row));}
  await assert.rejects(loadFixtureArea({...f.context,phase:'restart'}),/persisted fixture area identity/);
  assert.equal(f.commands.length,0);
 }
 const f=fixture();await loadFixtureArea({...f.context,phase:'initial'});f.commands.length=0;f.dimension.id='minecraft:nether';
 await assert.rejects(loadFixtureArea({...f.context,phase:'restart'}),/Wrong fixture dimension/);assert.equal(f.commands.length,0);
});
test('Missing persisted native area is not recreated; command exceptions propagate unchanged',async()=>{
 const f=fixture();await loadFixtureArea({...f.context,phase:'initial'});f.present=false;f.commands.length=0;
 await assert.rejects(loadFixtureArea({...f.context,phase:'restart'}),/missing tickingarea/);
 assert.deepEqual(f.commands,['tickingarea preload lv26_probe']);
 const g=fixture();g.present=true;
 await assert.rejects(loadFixtureArea({...g.context,phase:'initial'}),/conflicting tickingarea name/);
 assert.equal(g.properties.has(KEY),false);assert.equal(g.commands.length,1);
});
test('Zero/malformed preload result or wrong required chunk coverage fails without fallback allocation',async()=>{
 for(const result of [undefined,{}, {successCount:0},{successCount:2},{successCount:'1'}]){
  const f=fixture();await loadFixtureArea({...f.context,phase:'initial'});f.commands.length=0;
  f.dimension.runCommand=c=>{f.commands.push(c);return result;};
  await assert.rejects(loadFixtureArea({...f.context,phase:'restart'}),/did not confirm exactly one area/);
  assert.deepEqual(f.commands,['tickingarea preload lv26_probe']);
 }
 const f=fixture();await loadFixtureArea({...f.context,phase:'initial'});f.commands.length=0;
 const command=f.dimension.runCommand;f.dimension.runCommand=c=>c==='tickingarea preload 56 81 56'?{successCount:0}:command(c);
 await assert.rejects(loadFixtureArea({...f.context,phase:'restart'}),/56 81 56/);
 assert.ok(!f.commands.some(c=>c.startsWith('tickingarea add ')));
});
test('Loaded chunk polling is bounded and failed initial writeback cannot publish fixture identity success',async()=>{
 const f=fixture();f.dimension.getBlock=()=>undefined;
 await assert.rejects(loadFixtureArea({...f.context,phase:'initial'}),/within80ticks/);assert.equal(f.ticks,80);assert.equal(f.properties.has(KEY),false);
 const g=fixture();g.context.world.setDynamicProperty=()=>{};
 await assert.rejects(loadFixtureArea({...g.context,phase:'initial'}),/persisted fixture area identity/);
 const h=fixture();await loadFixtureArea({...h.context,phase:'initial'});h.dimension.getBlock=()=>{throw Error('native read error');};
 await assert.rejects(loadFixtureArea({...h.context,phase:'restart'}),/native read error/);
});
test('Only explicit native unload observation removes known area; later initial creation is explicit',async()=>{
 const f=fixture();await loadFixtureArea({...f.context,phase:'initial'});f.commands.length=0;
 removeFixtureArea(f.context);assert.equal(f.properties.has(KEY),false);
 assert.deepEqual(f.commands,['tickingarea preload lv26_probe','tickingarea remove lv26_probe']);
 await loadFixtureArea({...f.context,phase:'initial'});assert.ok(f.properties.has(KEY));
 const g=fixture();assert.throws(()=>removeFixtureArea(g.context),/persisted fixture area identity/);assert.equal(g.commands.length,0);
});
