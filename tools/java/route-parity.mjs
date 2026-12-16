import {WORKER} from '../../packs/living_villages_bp/scripts/worker-catalog.js';
import {COLONY_SUPPLIES} from '../../packs/living_villages_bp/scripts/worker-colonies.js';
import {ROAD} from '../../packs/living_villages_bp/scripts/roads.js';
import {BRIDGE,bridgePoint} from '../../packs/living_villages_bp/scripts/bridge-geometry.js';
import {stripPoints} from '../../packs/living_villages_bp/scripts/road-materials.js';
// Derive fixtures from executable Bedrock geometry and costs, never a second handwritten table.
export function routeFixtures(){
 return {trailLength:WORKER.trailLength,trails:WORKER.trails,sites:WORKER.candidates,
  sitesPerTown:WORKER.sitesPerVillage,bridgeRecords:BRIDGE.maxRecords,roads:ROAD.maxRoutes,roadLength:ROAD.maxSteps,bridgeLength:BRIDGE.maxLength,teams:2,
  kit:COLONY_SUPPLIES,roadCost:{cobblestone:3},bridgeCost:{cobblestone:8,oak_log:2},
  strip:stripPoints([{x:0,y:64,z:0},{x:1,y:64,z:0}],1),
  bridges:[{from:{x:0,y:64,z:0},to:{x:16,y:64,z:0},direction:1,length:16},
   {from:{x:0,y:64,z:0},to:{x:8,y:66,z:0},direction:1,length:8}]
   .map(b=>({from:b.from.y,to:b.to.y,length:b.length,heights:Array.from({length:b.length+1},(_,n)=>bridgePoint(b,n).y)}))};
}
