import assert from 'node:assert/strict';
export function verifySupplyGuide(F,html,manifest){
 const graph=F.supplyGraph,groups=graph.groups.map(g=>g.id),rank=new Map(groups.map((g,i)=>[g,i]));
 assert.deepEqual(manifest.supply.groups,groups,'Use graph economic classifications for the actual guide chapters');
 const expected=kind=>graph.nodes.filter(n=>n.kind===kind).sort((a,b)=>rank.get(a.group)-rank.get(b.group)||a.order-b.order||a.name.localeCompare(b.name)).map(n=>n.key);
 assert.deepEqual(manifest.supply.buildingOrder,expected('building'),'Derive building order from the graph');
 assert.deepEqual(manifest.supply.professionOrder,expected('profession'),'Derive profession order from the graph');
 const profiles=kind=>[...html.matchAll(new RegExp(`data-${kind}="([^"]+)"`,'g'))].map(m=>m[1]);
 assert.deepEqual(profiles('building'),manifest.supply.buildingOrder,'Building profiles must follow the graph order, not only an appendix');
 assert.deepEqual(profiles('profession'),manifest.supply.professionOrder,'Profession profiles must follow the graph order');
 assert.equal(profiles('building').length,89);assert.equal(profiles('profession').length,41);
 const chapters=manifest.pages.filter(p=>p.economicChapter);assert.deepEqual(chapters.map(p=>p.supplyGroup),groups);
 let previous=-1;for(const p of manifest.pages.filter(p=>p.supplyGroup&&!p.appendix)){assert(rank.get(p.supplyGroup)>=previous,'Economic chapters must be contiguous');previous=rank.get(p.supplyGroup);assert(chapters.find(c=>c.supplyGroup===p.supplyGroup).number<=p.number,'Open each economic chapter before its profiles');}
 const profileRows=[...html.matchAll(/<div data-supply-profile="([^"]+)" data-economic-group="([^"]+)">([\s\S]*?)<\/div>/g)];
 for(const n of graph.nodes.filter(n=>['building','profession','special'].includes(n.kind))){
  const matches=profileRows.filter(([,id])=>id===n.id);assert.equal(matches.length,1,'Explain each economic owner exactly once: '+n.id);
  const [,id,group,body]=matches[0];assert.equal(group,n.group,'Label economic group '+id);
  const owned=graph.nodes.filter(service=>service.kind==='service'&&service.owner===id);
  const available=owned.length||n.kind!=='building'?owned:graph.nodes.filter(service=>service.kind==='service'&&service.building===n.key&&service.owner==='role:'+service.role&&n.services?.includes(service.id)&&service.staff?.includes(service.owner)&&['profession','special'].includes(graph.nodes.find(owner=>owner.id===service.owner)?.kind)&&graph.edges.some(e=>e.from===id&&e.to===service.id&&e.kind==='hosts'&&e.status==='implemented'));
  const services=[...body.matchAll(/data-supply-service="([^"]+)" data-supply-status="([^"]+)"/g)];
  if(n.economicServices===undefined)assert.equal(available.length,1,'Declare multiple owned economic services: '+id);
  else {assert(Array.isArray(n.economicServices)&&n.economicServices.length>0&&new Set(n.economicServices).size===n.economicServices.length,'Invalid economic service membership '+id);assert.deepEqual([...n.economicServices].sort(),available.map(service=>service.id).sort(),'Incomplete economic service membership '+id);}
  assert.deepEqual(services.map(([,service])=>service),n.economicServices??available.map(service=>service.id),'Explain every owned economic service exactly once: '+id);
  for(const [,service,status] of services){const expected=available.find(row=>row.id===service);assert(expected,'Unknown economic service '+service);assert.equal(typeof expected.planned,'boolean','Missing economic service classification '+service);assert.equal(status,expected.planned?'planned':'implemented','Classify economic service '+service);}
 }
 for(const [,group,body] of html.matchAll(/<article\b[^>]*data-supply-group="([^"]*)"[^>]*>([\s\S]*?)<\/article>/g))for(const [,kind,key] of body.matchAll(/data-(building|profession)="([^"]+)"/g)){const node=graph.nodes.find(n=>n.id===(kind==='building'?'building:':'role:')+key);assert.equal(group,node.group,'Put the actual profile in its economic chapter '+key);}
 assert(html.includes('scene--village.png'),'Preserve the cover artwork');
 for(const [,id] of html.matchAll(/data-supply-node="([^"]+)"/g))assert(graph.nodes.some(n=>n.id===id),'Unknown nested supply explanation '+id);
}
