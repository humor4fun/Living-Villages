import crypto from 'node:crypto';
import {nativeTemplate} from './template.mjs';
import {PALETTES} from '../../packs/living_villages_bp/scripts/palettes.js';

export function parityFixtures(){
 return [
  {id:'cottage',variant:'parlor',layoutSeed:0},
  {id:'cottage',variant:'parlor',layoutSeed:4294967295,palette:PALETTES.desert},
  {id:'house_chalet',variant:'cellar',layoutSeed:42,palette:PALETTES.taiga},
  {id:'doctor',variant:'clinic',layoutSeed:123,palette:PALETTES.cherry},
  {id:'castle',variant:'spiral_palace_fort',layoutSeed:4294967295,palette:PALETTES.badlands},
  {id:'mega_stadium',variant:'mega_stadium_grand',layoutSeed:17,special:true},
  {id:'mega_chichen',variant:'mega_chichen_terraces',layoutSeed:4294967295,special:true},
  {id:'cottage',variant:'parlor',layoutSeed:123,observations:{biomeId:'example:crystal_forest',at:{x:24,y:65,z:0},samples:[{typeId:'minecraft:granite',surface:true,isSolid:true,hasInventory:false},{typeId:'minecraft:birch_log'}]}}
 ].map(input=>{
  input=JSON.stringify({...input,decorVersion:3,villageId:'parity-fixture'});
  return {input,sha256:crypto.createHash('sha256').update(nativeTemplate(input)).digest('hex')};
 });
}

// Exact historical faction requests: keep omitted decorVersion/villageId defaults identical in Node/Graal.
export function factionParityFixtures(){
 return [
  '{"id":"cottage","variant":"parlor","layoutSeed":42,"faction":"pillager"}',
  '{"id":"cottage","variant":"parlor","layoutSeed":42,"faction":"friendly"}'
 ].map(input=>{
  const output=nativeTemplate(input),{reinforcement,...canonicalBuilding}=JSON.parse(output);
  const hash=value=>crypto.createHash('sha256').update(value).digest('hex');
  return {input,output,sha256:hash(output),canonicalBuildingSha256:hash(JSON.stringify(canonicalBuilding)),reinforcement};
 });
}
