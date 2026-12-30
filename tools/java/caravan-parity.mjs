import fs from 'node:fs';
import {PALETTES} from '../../packs/living_villages_bp/scripts/palettes.js';
import {LOGS,WOOL,MASONRY} from '../../packs/living_villages_bp/scripts/economy.js';
import {CARAVAN,ROSTER,seedFor,chestCount,cargoPool,cargoSlot} from '../../packs/living_villages_bp/scripts/caravans.js';
const trades=path=>JSON.parse(fs.readFileSync(new URL('../../packs/living_villages_bp/trading/'+path+'.json',import.meta.url))).tiers.flatMap(t=>t.trades);
export function caravanFixtures(){
 const recipeVectors=Object.entries(PALETTES).map(([name,palette],i)=>{
  const id=`merchant_${name}_${i}`,seed=seedFor(id),pool=cargoPool(palette);
  return {id,seed,palette,pool,bags:chestCount(seed),slots:[0,26,27,134].map(n=>({bag:Math.floor(n/27),slot:n%27,cargo:cargoSlot({version:1,seed,pool},Math.floor(n/27),n%27)}))};
 });
 return {limits:CARAVAN,roster:ROSTER,palettes:PALETTES,recipeVectors,logs:LOGS,wool:WOOL,masonry:MASONRY,
 appearances:['caravan_worker','caravan_trader','caravan_guard_crew','caravan_farmer','caravan_blacksmith'],
 trades:{trader:trades('caravan'),farmer:trades('jobs/farmer'),blacksmith:trades('jobs/blacksmith')}};}
