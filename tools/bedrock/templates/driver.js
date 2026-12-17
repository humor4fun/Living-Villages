import {system,world} from '@minecraft/server';
import {CONFIG} from './run-config.js';
export function install(run) {
 let phase='initial',active=false,finished=false,origin=system.currentTick;
 const emit=(kind,data={})=>console.warn('[LV26] '+JSON.stringify({...CONFIG.identity,phase,tick:system.currentTick-origin,kind,...data}));
 const fatal=error=>{if(!finished){emit('FATAL',{error:String(error)});finished=true;}};
 const watchdog=system.runInterval(()=>{if(system.currentTick-origin>CONFIG.max_ticks)fatal('probe tick timeout');},1);
 system.afterEvents.scriptEventReceive.subscribe(async event=>{
  if(event.id!=='lv_probe:driver')return;
  try {
   if(active||finished||event.sourceEntity||event.sourceBlock||!['initial','restart'].includes(event.message))throw Error('invalid/duplicate/actor driver');
   if(event.message!==phase)throw Error('wrong driver phase');
   active=true;origin=system.currentTick;
   const expected=phase==='restart'?CONFIG.restart_cases:CONFIG.cases;
   const seen=new Set();
   await run({phase,identity:CONFIG.identity,case:async(name,fn)=>{
    if(!expected.includes(name)||seen.has(name))throw Error('unexpected/duplicate case');
    seen.add(name);emit('CASE_START',{case:name});
    const observation=await fn();emit('CASE_END',{case:name,status:'observed',observation});
   }});
   if(seen.size!==expected.length)throw Error('missing cases');
   if(phase==='initial'&&CONFIG.restart_cases.length)world.setDynamicProperty('lv_probe:restart',CONFIG.identity.probe_uuid);
   emit('END',{status:'observed'});finished=true;system.clearRun(watchdog);
  }catch(error){fatal(error);}
 });
 system.run(()=>{phase=world.getDynamicProperty('lv_probe:restart')===CONFIG.identity.probe_uuid?'restart':'initial';emit('READY');});
}
