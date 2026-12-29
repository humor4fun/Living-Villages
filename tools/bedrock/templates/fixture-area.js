// Command-created areas persist across ordinary saves. Never re-add on restart.
// CommandResult exposes successCount, not native bounding-box/readback text.
// Identity/bounds are therefore bound by this marker + fixed creation command +
// the runner's unchanged WHOLE-world checkpoint, not inferred from loaded blocks.
const PROPERTY='lv26:fixture_area';
const ADD='tickingarea add 0 70 0 63 95 63 lv26_probe true';
const NAME_QUERY='tickingarea preload lv26_probe';
const POINTS=Object.freeze([8,24,40,56].flatMap(x=>[8,24,40,56].map(z=>Object.freeze({x,y:81,z}))));
function expected(probe,stage){
 if(typeof probe!=='string'||!probe||typeof stage!=='string'||!stage)throw Error('Fixture identity required');
 return {version:1,probe,stage,dimension:'minecraft:overworld',name:'lv26_probe',from:[0,70,0],to:[63,95,63],preload:true};
}
function checked(dimension,command){
 const result=dimension.runCommand(command);
 if(result?.successCount!==1)throw Error('Fixture area command did not confirm exactly one area: '+command+' result='+String(result?.successCount));
 return {command,successCount:result.successCount};
}
function identity(world,dimension,probe,stage){
 const value=expected(probe,stage),raw=world.getDynamicProperty(PROPERTY);
 if(dimension.id!==value.dimension)throw Error('Wrong fixture dimension');
 // Marker JSON is an identity receipt, never an inventory payload or a way to
 // recover a missing area. It must be byte-identical to our authored definition.
 if(raw!==JSON.stringify(value))throw Error('Missing or wrong persisted fixture area identity');
 return value;
}
export async function loadFixtureArea({world,dimension,probe,stage,phase,idle}){
 const value=expected(probe,stage);let creation;
 if(dimension.id!==value.dimension)throw Error('Wrong fixture dimension');
 if(phase==='initial'){
  if(world.getDynamicProperty(PROPERTY)!==undefined)throw Error('Refusing initial creation over existing fixture identity');
  creation=checked(dimension,ADD); // Duplicate/conflicting names propagate.
 }else if(phase==='restart')identity(world,dimension,probe,stage);
 else throw Error('Explicit initial/restart fixture phase required');
 const queries=[checked(dimension,NAME_QUERY)]; // Query only: no preload SET.
 for(const p of POINTS)queries.push(checked(dimension,`tickingarea preload ${p.x} ${p.y} ${p.z}`));
 for(let tick=0;tick<80;tick++){
  if(POINTS.every(p=>dimension.getBlock(p))){
   if(phase==='initial'){
    world.setDynamicProperty(PROPERTY,JSON.stringify(value));
    identity(world,dimension,probe,stage); // Do not proceed after failed writeback.
   }
   return {definition:value,phase,creation:creation??null,queries,loadedChunkSamples:POINTS.length,
    scope:'Fixed command creation and persisted identity; no native geometry readback or paid-world authority'};
  }
  await idle(1);
 }
 throw Error('Required stable fixture area did not fully load within80ticks');
}
export function removeFixtureArea({world,dimension,probe,stage}){
 identity(world,dimension,probe,stage);
 checked(dimension,NAME_QUERY);
 checked(dimension,'tickingarea remove lv26_probe');
 world.setDynamicProperty(PROPERTY,undefined);
 if(world.getDynamicProperty(PROPERTY)!==undefined)throw Error('Explicit fixture removal identity writeback failed');
}
