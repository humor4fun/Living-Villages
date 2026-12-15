// Processing limits never decide who may live in a settlement. Advance before
// calling work so a blocked/unloaded record or exhausted budget cannot starve
// the next settlement. Cursors are transient; saved identities/homes stay intact.
export function createRosterScheduler() {
  let town=0;
  const residents=new Map();
  return function* schedule(villages,budget) {
    const total=villages.reduce((n,v)=>n+v.residents.length,0),seen=new Set();
    for(let n=0;n<Math.min(budget,total);n++) {
      let v;
      for(let i=0;i<villages.length;i++) {
        const candidate=villages[town++%villages.length];
        if(candidate.residents.length){v=candidate;break;}
      }
      if(!v)return;
      const index=(residents.get(v.id)??0)%v.residents.length,r=v.residents[index];
      residents.set(v.id,index+1);
      if(seen.has(r.id))continue;
      seen.add(r.id);yield {v,r};
    }
  };
}
