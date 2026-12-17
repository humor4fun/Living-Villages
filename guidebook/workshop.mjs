// Introduce objects before asking the reader to operate or craft them.
export const WORKSHOP_GROUPS=[
 {page:'toolkit',kind:'machinery',title:'Quarry machinery',subtitle:'Four parts of one digging and delivery setup.',objects:[
  ['quarry','Framed Quarry','The controller digs inside a complete frame using linked fuel and output stores.','quarry'],
  ['quarry_frame','Quarry Frame','Build the level outside boundary before starting the controller.','quarry'],
  ['item_pump','Directional Pump','Moves items from the store behind its arrow toward a destination.','fuel-and-pipes'],
  ['item_pipe','Straight Item Pipe','Only two opposite end ports connect; align them on one axis.','straight-pipes']
 ]},
 {page:'useful-objects',kind:'quality-of-life',title:'Useful village objects',subtitle:'Lighting, tree cutting, recovery and village markers.',objects:[
  ['light_paver','Village Light Paver','A full-height light block for floors, walls and ceilings.','village-lighting'],
  ['oak_stump','Tree Stump','Left by tree harvesting; cut it separately for two matching planks.','forestry'],
  ['gravestone','Gravestone','Keeps a fallen player’s belongings together for recovery.','gravestones'],
  ['pillager_standard','Pillager Standard','A decorative marker of pillager style, with no faction-changing power.','pillager-life'],
  ['construction_site','Construction Marker','The builder’s temporary destination, placed while working on a project.','first-village'],
  ['hostile_spawn_site','Hostile Spawn Site','World-only marker established by a hostile camp, not a crafting recipe. Strike its labeled marker in Bedrock or mine its marked block in Java to stop replacements.','hostile-sites',{art:'hostile-sites.svg',acquisition:'world-only',recipes:0}],
  ['victory_monument','Victory Monument','World-only achievement placed after permanent defeat for the credited player, not a crafting recipe or collectible trophy item. Placement waits for safe, clear, loaded ground.','hostile-sites',{art:'hostile-sites.svg',acquisition:'world-only',recipes:0}]
 ]}
];
export const workshopBlockTargets=Object.fromEntries(WORKSHOP_GROUPS.flatMap(group=>group.objects.map(([id])=>[id,{page:group.page,target:'object-'+id}])));
for(let tier=2;tier<=8;tier++)workshopBlockTargets['item_pump_tier'+tier]={page:'pump-tiers',target:'pump-tiers'};
for(const wood of ['oak','spruce','birch','jungle','acacia','dark_oak','mangrove','cherry','pale_oak'])workshopBlockTargets[wood+'_stump']=workshopBlockTargets.oak_stump;
export function workshopPages(F,U){
 const {h,icon,fig,callout}=U;
 return WORKSHOP_GROUPS.map(group=>({id:group.page,topic:'workshop',className:'workshop-directory',bookmarkTitle:group.kind==='machinery'?'Workshop objects / Quarry machinery':'Workshop objects / Quality of life',title:group.title,subtitle:group.subtitle,body:`
 <section class="workshop-group" data-object-group="${group.kind}" aria-label="${h(group.title)}"><h3 class="object-group-heading">${group.kind==='machinery'?'MACHINERY':'QUALITY OF LIFE'}</h3><div class="workshop-objects">${group.objects.map(([id,title,description,target,source])=>`<section class="workshop-object" id="object-${id}" data-object="${id}"${source?` data-acquisition="${h(source.acquisition)}" data-recipes="${source.recipes}"`:""}>${source?.art?fig(source.art,title):icon(id,title)}<h3>${h(title)}</h3><p>${h(description)}</p><a class="object-instructions" href="#${target}">Read the instructions →</a></section>`).join('')}</div></section>
 ${group.kind==='machinery'?callout('Start with the parts','These four objects work together. The framed-quarry and pipe chapters show setup, storage, fuel and direction. The recipe page lists the actual ingredients and output amounts.'):callout('Find it before crafting it','A Tree Stump is left by harvesting a tree; a Gravestone appears after a death; a Construction Marker is placed by the builder. These three objects are not crafting recipes. Hostile Spawn Sites and Victory Monuments also appear only in the world, with no crafting recipes or collectible trophy drops. Follow each object’s link to learn how to obtain and use it.')}
 <p class="workshop-next">${group.kind==='machinery'?'<a href="#machine-recipes">See workshop recipes →</a>':'<a href="#paver-orientation">Place light pavers on all six faces →</a>'}</p>`}));
}
export function machineRecipeCards(recipes,U){
 const {h,icon,ingredient}=U;
 const labels={quarry:'Framed quarry',quarry_frame:'Quarry frame',item_pipe:'Straight item pipe',item_pump:'Directional pump',upgrade_drill_bit:'Upgrade Drill Bit'};
 return recipes.map(r=>{const id=r.result.item.replace('living_villages:',''),count=r.result.count??1;return `<section class="recipe" data-recipe="${h(r.description.identifier)}"><h3>${h(labels[id])}</h3><div class="recipe-crafting"><div class="craft-grid" role="img" aria-label="${h(labels[id])} crafting pattern">${r.pattern.join('').split('').map(t=>`<span>${t===' '?'':ingredient(r.key[t].item)}</span>`).join('')}</div><span class="recipe-arrow" aria-hidden="true">→</span><div class="recipe-output" data-result="${h(r.result.item)}" data-result-count="${count}">${icon(id,labels[id])}<p class="recipe-result">Makes ${count}</p></div></div><p class="craft-keys">${Object.entries(r.key).map(([key,v])=>`${h(key)} = ${h(U.name(v.item))}`).join(' · ')}</p></section>`;}).join('');
}
