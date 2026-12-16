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
 for(const n of graph.nodes.filter(n=>['building','profession','special'].includes(n.kind))){assert(html.includes(`data-supply-profile="${n.id}"`),'Explain graph classification/planned service for '+n.id);assert(html.includes(`data-economic-group="${n.group}"`),'Label economic group '+n.id);}
 for(const [,group,body] of html.matchAll(/<article\b[^>]*data-supply-group="([^"]*)"[^>]*>([\s\S]*?)<\/article>/g))for(const [,kind,key] of body.matchAll(/data-(building|profession)="([^"]+)"/g)){const node=graph.nodes.find(n=>n.id===(kind==='building'?'building:':'role:')+key);assert.equal(group,node.group,'Put the actual profile in its economic chapter '+key);}
 assert(html.includes('scene--village.png'),'Preserve the cover artwork');
 for(const [,id] of html.matchAll(/data-supply-node="([^"]+)"/g))assert(graph.nodes.some(n=>n.id===id),'Unknown nested supply explanation '+id);
}
