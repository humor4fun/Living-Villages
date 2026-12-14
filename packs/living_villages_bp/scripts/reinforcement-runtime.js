import {isBuildingBlock} from "./reinforcement.js";
import {designMetadata} from "./design-metadata.js";
const chunk=p=>`${Math.floor(p.x/16)},${Math.floor(p.z/16)}`;
export function installReinforcement({world,system,getVillages,save,onChange=()=>{}}) {
  const pending=new Map();let queued=false,dirty=false;
  function flush() {
    queued=false;
    for(const [building,points] of pending) {
      const r=building.reinforcement;
      building.reinforcement={...r,durability:Math.max(0,r.durability-points)};
      dirty=true;
    }
    pending.clear();
    if(!dirty)return;
    try {save();dirty=false;onChange();}
    catch(error) {console.warn("[Living Villages] Reinforcement damage save will retry: "+error);}
  }
  world.beforeEvents.explosion.subscribe(event=>{
    if(event.cancel || event.dimension.id!=="minecraft:overworld")return;
    const villages=getVillages();if(!villages)return;
    try {
      const impacted=event.getImpactedBlocks();if(!impacted.length)return;
      const touched=new Set(impacted.map(block=>chunk(block.location)));
      // Use cached canonical bounds first. Resolve themed materials only for
      // buildings actually reached by this blast, avoiding distant-town work.
      const candidates=new Map();
      for(const v of villages)for(const building of v.completed) {
        const available=(building.reinforcement?.durability ?? 0)-(pending.get(building) ?? 0);
        if(available<=0)continue;
        const plan=designMetadata(building.id,building.variant,null,building.layoutSeed ?? 0,building.decorVersion ?? 0),o=building.origin;
        // A chunk index avoids checking every town for each impacted block.
        for(let x=Math.floor(o.x/16);x<=Math.floor((o.x+plan.width-1)/16);x++) {
          for(let z=Math.floor(o.z/16);z<=Math.floor((o.z+plan.depth-1)/16);z++) {
            const id=`${x},${z}`;
            if(!touched.has(id))continue;
            if(!candidates.has(id))candidates.set(id,[]);
            candidates.get(id).push({building,available});
          }
        }
      }
      if(!candidates.size)return;
      const kept=[],spent=new Map(),decisions=new Map();
      for(const block of impacted) {
        const p=block.location,id=`${p.x},${p.y},${p.z}`;
        if(decisions.has(id)) {if(!decisions.get(id))kept.push(block);continue;}
        const match=(candidates.get(chunk(p)) ?? []).find(({building,available})=>available>(spent.get(building) ?? 0) && isBuildingBlock(building,block));
        decisions.set(id,!!match);
        if(match)spent.set(match.building,(spent.get(match.building) ?? 0)+1);
        else kept.push(block);
      }
      if(!spent.size)return;
      // Only edit the impacted list. Entity damage and surrounding blocks keep
      // Minecraft's normal explosion behavior. Never consume on setter failure.
      event.setImpactedBlocks(kept);
      for(const [building,points] of spent)pending.set(building,(pending.get(building) ?? 0)+points);
      if(!queued) {queued=true;system.run(flush);}
    } catch(error) {console.warn("[Living Villages] Reinforcement blast check: "+error);}
  });
  // A transient save failure must not restore already-spent in-memory armor.
  system.runInterval(()=>{if(dirty || pending.size)flush();},100);
}
