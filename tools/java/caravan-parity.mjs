import fs from 'node:fs';
import {CARAVAN,ROSTER} from '../../packs/living_villages_bp/scripts/caravans.js';
const trades=path=>JSON.parse(fs.readFileSync(new URL('../../packs/living_villages_bp/trading/'+path+'.json',import.meta.url))).tiers.flatMap(t=>t.trades);
export function caravanFixtures(){return {limits:CARAVAN,roster:ROSTER,
 appearances:['caravan_worker','caravan_trader','caravan_guard_crew','caravan_farmer','caravan_blacksmith'],
 trades:{trader:trades('caravan'),farmer:trades('jobs/farmer'),blacksmith:trades('jobs/blacksmith')}};}
