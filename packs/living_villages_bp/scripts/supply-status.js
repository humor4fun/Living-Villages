import {SUPPLY_GRAPH,supplyNode,supplyNeighbours} from './supply-graph.js';
const count=(map,id)=>Math.max(0,Number.isSafeInteger(map?.[id])?map[id]:0);
// Normalized observations contain only the selected settlement. No journals or
// inventories are written, and construction credit is deliberately not an input.
export function settlementSupply(snapshot,graph=SUPPLY_GRAPH){
 if(!snapshot?.id)throw Error('Supply inspection needs a settlement identity');
 const buildings={},roles={},loaded={},pending={},seenBuildings=new Set(),seenPeople=new Set(),buildingKeys=new Map(),loadedMembers=new Map();
 for(const b of snapshot.completed??[]){if(b.settlement&&b.settlement!==snapshot.id||b.completed===false)continue;const key=b.key??b.id+':'+b.variant;if(seenBuildings.has(key))continue;seenBuildings.add(key);buildings[b.id]=(buildings[b.id]??0)+1;if(!buildingKeys.has(b.id))buildingKeys.set(b.id,new Set());buildingKeys.get(b.id).add(key);}
 for(const b of snapshot.unfinished??[])pending[b.id]=(pending[b.id]??0)+1;
 for(const r of snapshot.roster??[]){if(r.settlement!==snapshot.id||r.dead||seenPeople.has(r.id))continue;seenPeople.add(r.id);roles[r.role]=(roles[r.role]??0)+1;if(r.loaded){loaded[r.role]=(loaded[r.role]??0)+1;if(!loadedMembers.has(r.role))loadedMembers.set(r.role,new Set());loadedMembers.get(r.role).add(r.id);}}
 const states={},serviceNodes=graph.nodes.filter(n=>n.kind==='service');
 for(const n of serviceNodes){const owner=n.owner&&graph.nodes.find(x=>x.id===n.owner),amount=owner?.kind==='building'?count(buildings,owner.key):count(roles,n.role??owner?.key);let operational=0,members=[],operatingBuildings=[];const shortages=[];
  if(n.planned)shortages.push('Planned service — not implemented.');
  else{
   const edition=n.edition??graph.nodes.find(x=>x.id==='role:'+n.role)?.edition;if(edition?.[snapshot.edition]===false)shortages.push('This duty is not implemented in '+snapshot.edition+'.');
   if(n.building&&!count(buildings,n.building))shortages.push('Needs a completed '+n.building.replaceAll('_',' ')+' in this settlement.');
   if(!amount)shortages.push('No '+(n.role??owner?.key??'required')+' in this settlement roster.');
   const observed=snapshot.services?.[n.id];
   if(!shortages.length){members=[...new Set(observed?.members??[])].filter(id=>loadedMembers.get(n.role)?.has(id));operatingBuildings=[...new Set(observed?.buildings??[])].filter(id=>n.building&&buildingKeys.get(n.building)?.has(id));if(n.building&&!operatingBuildings.length)members=[];operational=members.length;}
   if(!operational&&amount)shortages.push(...(observed?.shortages?.length?observed.shortages:['Not verified ready: inspect loaded staff, intact equipment and real supplies.']));
  }
  states[n.id]={count:amount,loaded:n.role?count(loaded,n.role):0,operational,members,buildings:operatingBuildings,state:operational?'operational':amount?'present':'absent',planned:!!n.planned,shortages};
 }
 for(const n of graph.nodes){if(states[n.id])continue;let amount=0,ready=0,loadedCount=0;const shortages=[];
  if(n.kind==='building'){amount=count(buildings,n.key);ready=new Set((n.services??[]).flatMap(id=>states[id]?.buildings??[]).filter(id=>buildingKeys.get(n.key)?.has(id))).size;if(!amount)shortages.push('No completed '+n.name+' here.'+(count(pending,n.key)?' '+pending[n.key]+' unfinished project(s) do not count as capacity.':''));}
  else if(['profession','special'].includes(n.kind)){amount=count(roles,n.key);loadedCount=count(loaded,n.key);ready=new Set((n.services??[]).flatMap(id=>states[id]?.members??[]).filter(id=>loadedMembers.get(n.key)?.has(id))).size;if(n.edition?.[snapshot.edition]===false)shortages.push('This role is not implemented in '+snapshot.edition+'.');else if(!amount)shortages.push('No assigned '+n.name+' in this settlement.');else if(loadedCount<amount)shortages.push((amount-loadedCount)+' recorded member(s) are unloaded; readiness is not assumed.');}
  else if(n.kind==='resource'){amount=(n.items??[]).reduce((sum,id)=>sum+count(snapshot.resources,id),0);ready=n.planned?0:amount;if(!amount)shortages.push(n.planned?'Planned output; no implemented producer.':'None observed in this settlement’s linked stores or managed packs. Construction credit and native shop stock are separate.');if(snapshot.resourceSurveyLimited)shortages.push('Supply survey is incomplete; displayed counts are verified lower bounds.');}
  else if(n.kind==='equipment'){amount=count(snapshot.equipment,n.id);ready=n.planned?0:amount;if(n.planned||!amount)shortages.push(n.planned?'Planned equipment specification, not an implemented service.':'No verified usable equipment observation in this settlement.');}
  states[n.id]={count:amount,loaded:loadedCount,operational:ready,state:ready?'operational':amount?'present':'absent',planned:!!n.planned,shortages};
 }
 return {explorerReports:snapshot.explorerReports??[],id:snapshot.id,name:snapshot.name,edition:snapshot.edition,states,buildings,roles,loaded,unfinished:pending,resourceSurveyLimited:!!snapshot.resourceSurveyLimited};
}
export function supplyDetail(report,id){
 const n=supplyNode(id);if(!n)throw Error('Unknown supply node');const s=report.states[id];
 const lines=[n.name,(s.planned?'PLANNED · ':'')+s.state.toUpperCase()+' · '+s.count+' recorded/observed · '+s.operational+' operational',`Settlement: ${report.name??report.id}`];
 if(['profession','special'].includes(n.kind))lines.push(s.loaded+' loaded members; saved unloaded assignments stay separate.');
 if(id==='role:explorer'||id==='service:work:explorer'||id==='service:explorer_surveys'){lines.push('Delivered Explorer reports are observations, not available mining stock. Mining orders and Archivist processing remain separate services.');for(const r of report.explorerReports??[])lines.push(r.type+' at '+Object.values(r.at).join(', ')+': '+r.evidence.length+' retained expedition witnesses; walked sample identities '+r.evidence.map(e=>e.trail+':'+e.samples.map(s=>s.index).join(',')).join('; '));}
 if(n.description)lines.push(n.description);if(n.issue)lines.push('Proposed service; presence does not implement it.');
 for(const [label,values] of Object.entries(n.requirements??{}))lines.push(label[0].toUpperCase()+label.slice(1)+': '+values.join('; '));
 lines.push(...s.shortages);
 for(const direction of ['upstream','downstream']){const neighbours=supplyNeighbours(id,direction);lines.push(direction.toUpperCase()+': '+(neighbours.map(({node,edge})=>node.name+' ('+edge.kind+', '+(edge.status==='planned'?'planned':'existing')+')').join('; ')||'No direct links.'));}
 lines.push('Read only. No construction unlocks, food tax, item reservations or store restrictions. Planned input links are not implemented recipes.');
 return lines.join('\n\n');
}
export const supplyMark=s=>s.operational?'[+]':s.count?'[~]':'[-]';
