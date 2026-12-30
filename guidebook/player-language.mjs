// Player vocabulary and controls; no runtime behavior is changed here.
export const GUIDE_TERMS=[
 {id:'interact',name:'Normal interaction',matches:['normal interaction'],meaning:'Face a person or block and use Interact/Use without sneaking. This opens its usual trades or controls.'},
 {id:'sneak',name:'Sneak and interact',matches:['sneak and interact','sneak-interact'],meaning:'Turn on Sneak/Crouch, then use Interact/Use. Turn Sneak off again for normal trades. The person or block determines the special action.'},
 {id:'builder',name:'Village Builder',matches:['Village Builder'],meaning:'The friendly settlement’s construction contact. Interact normally to choose projects, deliver building materials and manage growth.'},
 {id:'project',name:'Project menu',matches:['project menu'],meaning:'The Village Builder’s shared controls for choosing a building, reading its material request and making deliveries.'},
 {id:'request',name:'Material request',matches:['material request'],meaning:'The building supplies still needed for the selected project. Deliver what the menu requests; partial deliveries count.'},
 {id:'credit',name:'Material credit',matches:['material credit'],meaning:'Building supplies already credited to the settlement. Unused credit can help with later projects; it is separate from items in worker packs and chests.'},
 {id:'plot',name:'Plot',matches:['plot'],meaning:'The ground and space needed for a building, including its entrances and approach. Clear obstacles and leave enough supported ground.'},
 {id:'layout',name:'Layout',matches:['layout'],meaning:'A selectable arrangement of a building’s rooms and floors. Check the Builder’s preview before choosing; workplace and bed counts can differ.'},
 {id:'biome',name:'Source biome',matches:['source biome'],meaning:'The one biome chosen for a building or road’s local materials. Its wood, stone and planting give the whole design a consistent style.'},
 {id:'mayor',name:'Mayor',matches:['Mayor'],meaning:'The resident who opens workforce controls in Bedrock. Interact normally to assign jobs, choose work orders and link supply stores.'},
 {id:'citizen',name:'Citizen',matches:['Ordinary Resident'],meaning:'A housed resident without a profession. In the job controls this choice is called Ordinary Resident; the Mayor can assign a profession later.'},
 {id:'workstation',name:'Workstation',matches:['workstation'],meaning:'The block or fitting assigned to a worker’s job. Keep it accessible and intact. A workstation does not by itself turn stored ingredients into products.'},
 {id:'communal',name:'Communal store',matches:['communal store','communal depot'],meaning:'A chest or barrel linked for the settlement’s workers to share. Players can still open it, add supplies and take items.'},
 {id:'personal',name:'Personal store',matches:['personal store'],meaning:'A linked chest or barrel used by one worker. Its contents remain accessible to players.'},
 {id:'pack',name:'Worker pack',matches:['worker pack'],meaning:'The items a worker carries to a job. Tools, planting supplies and ammunition must be available for the duties that use them.'},
 {id:'growth',name:'Autonomous growth',matches:['autonomous growth'],meaning:'The settlement’s automatic planning and gradual funding of projects while the world runs. Pause or resume it at the Village Builder.'},
 {id:'reinforcement',name:'Reinforcement',matches:['reinforcement'],meaning:'Extra explosion protection bought for an existing building through the Village Builder. It does not rebuild missing blocks or prevent normal player mining.'},
 {id:'durability',name:'Blast durability',matches:['blast durability'],meaning:'The explosion protection remaining on a reinforced building. Read its plaque for the current amount.'},
 {id:'paver',name:'Village Light Paver',matches:['Village Light Paver'],meaning:'A walkable block that gives off light. Four stone bricks around one glowstone craft sixteen pavers.'},
 {id:'healer',name:'Healer',matches:['Healer'],meaning:'A resident who offers trades and free clinic treatment. Sneak and interact to ask for care; use normal interaction for trades.'},
 {id:'foreman',name:'Pillager Foreman',matches:['Pillager Foreman'],meaning:'The construction leader of a hostile settlement. You cannot fund or direct that settlement’s projects.'},
 {id:'profession',name:'Profession',matches:['profession'],meaning:'A resident’s assigned job. A job title can offer trades, field duties or both; read its profile for what it actually does.'},
 {id:'quarry',name:'Framed Quarry',matches:['Framed Quarry'],meaning:'A digging machine inside a complete frame. Use its controls to set up fuel and output storage, choose the depth and start work.'},
 {id:'frame',name:'Quarry Frame',matches:['Quarry Frame'],meaning:'The crafted frame blocks marking the outside edge of a quarry’s digging area.'},
 {id:'pump',name:'Directional Pump',matches:['Directional Pump'],meaning:'An item-moving block. Its arrow points away from the source chest and toward the pipes and destination.'},
 {id:'pipe',name:'Item Pipe',matches:['Item Pipe'],meaning:'A crafted connection used by a pump to move items toward a reachable store with room.'},
 {id:'gravestone',name:'Gravestone',matches:['Gravestone'],meaning:'The stone marking a fallen player’s belongings. Read its owner’s name, return to it and mine it to release the items.'}
];
export const escapePlayerText=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
// Page bodies are already HTML. Strip real tags before decoding one layer of
// the guide's text entities, so a literal <worker> remains searchable.
const textEntities={'&lt;':'<','&gt;':'>','&quot;':'"','&#39;':"'",'&amp;':'&','&nbsp;':' '};
export function guideSearchText(title,body){
 const text=body.replace(/<[^>]+>/g,' ').replace(/&(?:lt|gt|quot|#39|amp|nbsp);/g,entity=>textEntities[entity]);
 return (title+' '+text).replace(/\s+/g,' ').trim().toLowerCase();
}
const entries=GUIDE_TERMS.flatMap(t=>t.matches.map(text=>({text,id:t.id}))).sort((a,b)=>b.text.length-a.text.length);
const pattern=new RegExp('\\b('+entries.map(e=>e.text.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')).join('|')+')\\b','gi');
const ids=new Map(entries.map(e=>[e.text.toLowerCase(),e.id]));
export function guideTerm(id,label){const t=GUIDE_TERMS.find(t=>t.id===id);if(!t)throw Error('Unknown guide term '+id);return `<a class="guide-term" href="#glossary-${id}">${escapePlayerText(label??t.name)}</a>`;}
// Annotate text nodes only. Keep existing links, commands, attributes and labels intact.
export function linkGuideTerms(html){
 const skip=new Set(['a','code','pre','script','style','h1','h2','h3','h4']);const open=[];
 return html.split(/(<[^>]+>)/g).map(part=>{
  if(part.startsWith('<')){const tag=part.match(/^<\s*(\/?)\s*([a-z][\w-]*)/i);if(tag&&skip.has(tag[2].toLowerCase())){const name=tag[2].toLowerCase();if(tag[1]){const i=open.lastIndexOf(name);if(i>=0)open.splice(i,1);}else if(!part.endsWith('/>'))open.push(name);}return part;}
  return open.length?part:part.replace(pattern,text=>guideTerm(ids.get(text.toLowerCase()),text));
 }).join('');
}
export function interactionPages(F,U){
 const {table,callout}=U;
 return [{id:'player-controls',topic:'welcome',title:'Interact, trade and ask for help',subtitle:'Learn these two actions before you visit your first Village Builder.',body:`
 <p><strong>Normal interaction:</strong> face the person or block, then use <strong>Interact/Use</strong> without sneaking. This is different from attacking or mining.</p>
 <p><strong>Sneak and interact:</strong> turn on <strong>Sneak/Crouch</strong>, then use <strong>Interact/Use</strong>. Stand up again when you want normal trades.</p>
 ${table(['Your controls','Normal interaction','Sneak and interact'],[
 ['Keyboard and mouse','Aim at the target and use your Interact/Use key or mouse button.','Hold or toggle your Sneak key first, then use Interact/Use.'],
 ['Touch screen (Bedrock)','Aim at the target and use the on-screen interaction action.','Turn on the on-screen Sneak/Crouch control first, then interact. Turn it off for normal trades.'],
 ['Controller (Bedrock)','Aim at the target and use the displayed Interact/Use prompt.','Use your mapped Sneak/Crouch button first, then Interact/Use. Stand up for normal trades.']
 ])}
 <p>Buttons can be remapped. Check your game’s Controls settings and use the prompt shown on your device.</p>
 ${callout('Keep ordinary trading simple','Use normal interaction for trades. Sneak and interact only when the instructions ask for a special action. The next page explains the Builder, Mayor and Healer exceptions.')}
 <p><a href="#village-interactions">Choose the right village interaction →</a></p>`},
 {id:'village-interactions',topic:'welcome',title:'The right person. The right action.',subtitle:'The same controls open different services around town.',body:`
 ${table(['In Bedrock, visit…','Normal interaction','Sneak and interact'],[
 ['Village Builder','Open the project menu.','Use normal interaction for project controls; this extra action is not needed.'],
 ['Mayor','Open workforce and supply-store controls.','Open the village project menu.'],
 ['Healer','Open the Healer’s trades.','Open Clinic treatment, then choose Request treatment.'],
 ['Other village residents','Open trades, or worker information for a non-trading worker.','Open the village project menu.']
 ])}
 ${callout('Java has its own extra actions','Normal interaction opens the Builder’s controls or a resident’s trades/information. For a resident worker, sneak with a held stack to give that stack as supplies. Hold only what you mean to give. Sneak with an empty hand to open a worker pack; a Healer offers treatment instead. See the Java appendix for commands and supported features.')}
 <p>Forgotten a word? Use the <a href="#glossary-1">glossary</a>. Linked terms throughout the guide lead to their definitions.</p>`}];
}
export function glossaryPages(F,U){
 const pages=[],terms=[...GUIDE_TERMS].sort((a,b)=>a.name.localeCompare(b.name));
 for(let start=0;start<terms.length;start+=10){const group=terms.slice(start,start+10);pages.push({id:'glossary-'+(start/10+1),topic:'index',indexKind:'glossary',className:'glossary-appendix',appendix:true,title:'Village words, explained',subtitle:'Glossary · Select a linked term anywhere in the guide to return to its meaning.',body:`<dl class="guide-glossary">${group.map(t=>`<div id="glossary-${t.id}"><dt>${escapePlayerText(t.name)}</dt><dd>${escapePlayerText(t.meaning)}</dd></div>`).join('')}</dl><p><a href="#player-controls">Review normal interaction and sneak-and-interact controls</a> · <a href="#contents">Back to contents</a></p>`});}
 return pages;
}
