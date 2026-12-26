import {SUPPLY_GRAPH,SUPPLY_GROUPS,supplyNode,supplyNeighbours,supplyGroup,supplyOrder} from '../packs/living_villages_bp/scripts/supply-graph.js';
export const ECONOMIC_CHAPTERS=SUPPLY_GROUPS;
const topicGroups={villages:'logistics',supplies:'logistics',reinforcement:'materials',interiors:'civic',defences:'defense',biomes:'materials',people:'civic',factions:'defense',forestry:'materials',machinery:'materials',roads:'logistics',caravans:'logistics',gravestones:'care',autonomy:'logistics',rooms:'civic',buildings:'landmarks'};
const pageGroups={'clinic-treatment':'care','field-and-forest':'food','worker-stores':'logistics','founding-teams':'logistics','defensive-professions':'defense','mining-crews':'materials','special-roles':'civic'};
const chains={food:[['role:farmer','role:miller','role:baker','building:cottage'],['role:rancher','role:cook','building:restaurant']],materials:[['role:miner','role:blacksmith','role:carpenter','role:builder'],['role:arborist','role:lumberjack','building:sawmill','building:house_timber']],textiles:[['role:rancher','role:tailor','building:tailor']],care:[['role:herbalist','building:doctor','role:healer'],['role:stablehand','building:stable','role:petkeeper']],logistics:[['role:storekeeper','building:market','role:courier','role:caravan_crew']],civic:[['role:librarian','role:teacher','building:school'],['role:archivist','building:library','building:town_hall']],defense:[['role:quartermaster','building:armory','role:town_guard','building:bunker']],landmarks:[['role:builder','building:mega_empire','building:mega_stadium']]};
export function supplyAnchor(node){return node.kind==='building'?'building-'+node.key:['profession'].includes(node.kind)?'profession-'+node.key:node.kind==='special'?'role-'+node.key:'supply-graph';}
export function supplyProfile(kind,id,U){
 const h=U.h??(s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])));
 const node=supplyNode((kind==='building'?'building:':'role:')+id);if(!node)throw Error('Missing economic profile '+id);
 const owned=SUPPLY_GRAPH.nodes.filter(n=>n.owner===node.id&&n.kind==='service');
 // A building may explicitly host the profession's one physical service. The
 // role retains ownership; the building needs BOTH a catalog reference and host
 // edge, matching workplace and owning staff. Existing owned profiles stay exact.
 const hosted=owned.length||node.kind!=='building'?owned:SUPPLY_GRAPH.nodes.filter(n=>
  n.kind==='service'&&n.building===node.key&&n.owner==='role:'+n.role&&node.services?.includes(n.id)&&n.staff?.includes(n.owner)&&
  ['profession','special'].includes(SUPPLY_GRAPH.nodes.find(owner=>owner.id===n.owner)?.kind)&&
  SUPPLY_GRAPH.edges.some(e=>e.from===node.id&&e.to===n.id&&e.kind==='hosts'&&e.status==='implemented'));
 // A single service remains the default contract. Multiple recipes require explicit,
 // complete membership on their owner; never silently pick the first owned service.
 const declared=node.economicServices;
 const available=owned.length?owned:hosted;
 if(declared===undefined&&available.length!==1)throw Error('Expected exactly one owned economic service or explicit building-host reference for '+node.id);
 if(declared!==undefined&&(!Array.isArray(declared)||!declared.length||declared.some(id=>typeof id!=='string'||!id.trim())||new Set(declared).size!==declared.length||available.length!==declared.length||declared.some(id=>available.filter(s=>s.id===id).length!==1)))throw Error('Expected complete declared owned economic services for '+node.id);
 const services=declared===undefined?available:declared.map(id=>available.find(s=>s.id===id));
 const group=SUPPLY_GROUPS.find(g=>g.id===node.group);
 if(!group||typeof group.name!=='string'||!group.name.trim())throw Error('Missing economic service classification for '+node.id);
 const links=supplyNeighbours(node.id,'upstream').filter(({node:n})=>['building','profession','special'].includes(n.kind)).slice(0,3);
 const profiles=services.map(service=>{
  if(typeof service.id!=='string'||!service.id.trim()||typeof service.planned!=='boolean'||typeof service.name!=='string'||!service.name.trim())throw Error('Missing economic service classification for '+node.id);
  const status=service.planned?'planned':'implemented';
  const description=service.planned?(service.name.split(': ').slice(1).join(': ')||service.name):service.description;
  if(typeof description!=='string'||!description.trim())throw Error('Missing '+status+' economic service description for '+node.id);
  return `<p class="supply-profile" data-supply-service="${h(service.id)}" data-supply-status="${status}"><a href="#economy-${h(node.group)}">${h(group.name)}</a> · <strong>${service.planned?'Planned':'Implemented'}:</strong> ${h(description)}${description.endsWith('.')?'':'.'}${links.length?' Linked to '+links.map(({node:n})=>`<a href="#${supplyAnchor(n)}">${h(n.name)}</a>`).join(', ')+'.':''}</p>`;
 }).join('');
 return `<div data-supply-profile="${h(node.id)}" data-economic-group="${h(node.group)}">${profiles}</div>`;
}
export function supplyPages(F,U){
 const {h,table,callout}=U;
 return [{id:'supply-graph',topic:'supplies',title:'Follow a settlement’s supply chain',subtitle:'What exists here, what can work now, and what is still planned.',body:`
 ${table(['Mark','What it means'],[['[−] Absent','No completed building, recorded role or observed linked stock for this node. An unfinished commission is not completed capacity.'],['[~] Present','Completed buildings or saved roster entries exist. Unloaded members remain recorded; their readiness is not assumed.'],['[+] Operational','A native observer verified an existing duty or service, its loaded staff and relevant intact equipment. Native work/trade/patient checks still apply.'],['Planned','A proposed service from its tracked issue. Building it or assigning staff does not implement processing or visitor services.']])}
 ${callout('Browse your own settlement','In Bedrock, open the Village Builder and choose Supply graph (read only), including while construction is unfinished. Hostile foremen offer a read-only graph. In Java, click Supply graph in the Builder controls or use /livingvillages supply. Choose economic groups and node kinds, then follow upstream/downstream links and shortage explanations. Reopening a page refreshes its observations.')}
 <nav class="supply-chapter-links" aria-label="Economic chapters">${SUPPLY_GROUPS.map(g=>`<a href="#economy-${g.id}">${h(g.name)}</a>`).join('')}</nav>
 ${callout('Real stock and honest limits','Counts inspect only the selected settlement’s linked stores and managed packs; they do not spend or reserve items, inspect unrelated player chests or turn construction credit into ingredients. Protected personal items are excluded. Limited/unloaded surveys show lower bounds. Native trade stock is separate; Bedrock asks you to inspect its trade screen instead of inventing a stock count. Players can continue opening stores freely.')}
 ${callout('A graph is not a lock','Every building family remains selectable. These pages organize buildings, professions and instructions by the same economic classifications used in the in-game graph. Planned links show relationships, not implemented recipes or quantities. The current free basic clinic stays free.')}`},
 ...SUPPLY_GROUPS.map(group=>({id:'economy-'+group.id,topic:'buildings',supplyGroup:group.id,economicChapter:true,title:group.name,subtitle:group.description,body:`
 <div class="supply-chains" data-supply-chapter="${group.id}">${chains[group.id].map(chain=>`<section><h3>A linked chain</h3><ol>${chain.map(id=>{const n=supplyNode(id);return `<li data-supply-node="${id}"><a href="#${supplyAnchor(n)}">${h(n.name)}</a><small>${n.kind==='building'?'Building':'Role'} · proposed service relationships</small></li>`;}).join('')}</ol></section>`).join('')}</div>
 ${callout('Read current duties separately from proposed services','The profiles in this chapter use the live catalog and stable role IDs. Their existing instructions describe what works now. Planned profile notes identify the separate service issue; furnishing, initial chest loot and ordinary shop trades do not fulfill that future service.')}
 ${callout('Renewal, not hidden progression',SUPPLY_GRAPH.cycles[0].explanation)}
 <p><a href="#supply-graph">Return to the supply graph legend</a> · <a href="#index-1">Find a building</a> · <a href="#profession-index">Find a profession or special role</a></p>`}))];
}
export function organizeSupplyPages(pages){
 const frontIds=new Set(['cover','contents','player-controls','first-village','growth','builder','population','professions-intro','atlas','supply-graph']);
 const front=[],back=[],grouped=new Map(SUPPLY_GROUPS.map(g=>[g.id,[]]));
 for(const p of pages){if(p.appendix||p.id==='edition-notes'){back.push(p);continue;}if(frontIds.has(p.id)||p.topic==='welcome'||p.topic==='workshop'){front.push(p);continue;}
  const group=p.supplyGroup??pageGroups[p.id]??topicGroups[p.topic];if(!group)throw Error('Classify guide page '+p.id);p.supplyGroup=group;grouped.get(group).push(p);
 }
 const result=[...front];for(const g of SUPPLY_GROUPS){const rows=grouped.get(g.id);result.push(...rows.filter(p=>p.economicChapter),...rows.filter(p=>!p.economicChapter));}result.push(...back);
 if(new Set(result.map(p=>p.id)).size!==pages.length)throw Error('Economic ordering must preserve each guide page once');
 return result;
}
export const economicGroup=supplyGroup;
export const economicOrder=supplyOrder;
