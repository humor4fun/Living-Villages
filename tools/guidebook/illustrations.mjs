import assert from 'node:assert/strict';
import {illustrationSources,sourceTheme} from './render-catalog.mjs';
const generic=key=>/^(?:person--|llama(?:--|$)|block--|paver--|ingredient--|room--|layout--)/.test(key);
// Authored schematic sources are exact files, not biome render recipes. Keep
// this registry closed: adding SVG support must not exempt arbitrary diagrams.
export const authoredIllustrations=Object.freeze([
 Object.freeze({key:'hostile-sites',file:'hostile-sites.svg',source:'guidebook/assets/hostile-sites.svg',kind:'schematic'}),
 Object.freeze({key:'bath-recovery',file:'bath-recovery.svg',source:'guidebook/assets/bath-recovery.svg',kind:'schematic'}),
 Object.freeze({key:'gardener-plot',file:'gardener-plot.svg',source:'guidebook/assets/gardener-plot.svg',kind:'schematic'}),
 Object.freeze({key:'miller-flow',file:'miller-flow.svg',source:'guidebook/assets/miller-flow.svg',kind:'schematic'}),
 Object.freeze({key:'herbalist-orders',file:'herbalist-orders.svg',source:'guidebook/assets/herbalist-orders.svg',kind:'schematic'}),
 Object.freeze({key:'moat-request-boundary',file:'moat-request-boundary.svg',source:'guidebook/assets/moat-request-boundary.svg',kind:'schematic'})
]);
const diagrams=new Map(authoredIllustrations.map(s=>[s.key,s]));
const keyOf=file=>file.replace(/^assets\//,'').replace(/\.(?:png|svg)$/,'');
const renderedFile=(file,key)=>assert.equal(file,key+'.png','Use the registered rendered illustration file');
const diagramFor=file=>{const source=diagrams.get(keyOf(file));if(source)assert.equal(file,source.file,'Use the registered authored illustration file');return source;};
export function illustrationHelpers(data,h){
 const sources=new Map(illustrationSources(data).map(s=>[s.key,s]));
 const fig=(file,alt,cls='',after='')=>{
  const key=keyOf(file),source=sources.get(key),diagram=diagramFor(file);if(source)renderedFile(file,key);assert(source||diagram||generic(key),'Register guide illustration source '+key);
  const attrs=source?` data-render-key="${h(key)}" data-biome="${h(source.theme)}" data-source-biome="${h(source.biome)}"`:diagram?` data-diagram-key="${h(key)}"`:'';
  const badge=source?`<span class="biome-badge">${h(sourceTheme(source.theme).name)}</span>`:'';
  return `<figure class="${h(cls)}"${attrs}>${badge}<img src="assets/${h(file)}" alt="${h(alt)}" loading="lazy">${after}</figure>`;
 };
 return {fig,sourceFor:file=>sources.get(keyOf(file))};
}
export function verifyIllustrationBadges(data,html,manifestSources){
 const expected=illustrationSources(data);assert.deepEqual(manifestSources,expected,'Keep illustration source metadata synchronized with model recipes');
 const sources=new Map(expected.map(s=>[s.key,s])),seen=new Map(),all=new Map(),diagramSeen=new Map(),diagramAll=new Map();
 const attrs=tag=>Object.fromEntries([...tag.matchAll(/([\w-]+)="([^"]*)"/g)].map(m=>[m[1],m[2]]));
 for(const [,file] of html.matchAll(/<img\b[^>]*src="assets\/([^"/]+\.(?:png|svg))"/g)){const key=keyOf(file),diagram=diagramFor(file);if(sources.has(key))renderedFile(file,key);assert(sources.has(key)||diagram||generic(key),'Register guide illustration source '+key);if(sources.has(key))all.set(key,(all.get(key)??0)+1);if(diagram)diagramAll.set(key,(diagramAll.get(key)??0)+1);}
 let badges=0;
 for(const [,tag,body] of html.matchAll(/<figure\b([^>]*)>([\s\S]*?)<\/figure>/g)){
  const images=[...body.matchAll(/<img\b[^>]*src="assets\/([^"/]+\.(?:png|svg))"/g)],labels=[...body.matchAll(/<span class="biome-badge">([^<]+)<\/span>/g)];
  for(const [,file] of images){const diagram=diagramFor(file);if(!diagram)continue;assert.equal(attrs(tag)['data-diagram-key'],diagram.key,'Missing authored illustration source binding');assert.equal(labels.length,0,'Do not badge authored schematics');diagramSeen.set(diagram.key,(diagramSeen.get(diagram.key)??0)+1);}
  const themed=images.map(([,file])=>sources.get(keyOf(file))).filter(Boolean);
  if(!themed.length){assert.equal(labels.length,0,'Do not badge generic blocks or portraits');continue;}
  assert.equal(themed.length,1,'Give each biome-specific illustration its own source badge');
  const s=themed[0],a=attrs(tag);assert.equal(a['data-render-key'],s.key,'Missing illustration source binding '+s.key);assert.equal(a['data-biome'],s.theme,'Wrong illustration theme '+s.key);assert.equal(a['data-source-biome'],s.biome,'Wrong saved source biome '+s.key);
  assert.deepEqual(labels.map(m=>m[1]),[sourceTheme(s.theme).name],'Missing or incorrect visible biome badge '+s.key);
  seen.set(s.key,(seen.get(s.key)??0)+1);badges+=labels.length;
 }
 assert.deepEqual([...diagramSeen].sort(),[...diagramAll].sort(),'Bind every authored illustration occurrence to its registered source');
 assert.deepEqual([...seen].sort(),[...all].sort(),'Badge every occurrence of biome-specific art, including cover, sites and appendices');
 assert.equal([...html.matchAll(/class="biome-badge"/g)].length,badges,'Biome badges must belong to a registered illustration');
 return {images:[...all.values()].reduce((a,b)=>a+b,0),sources:expected.length};
}

export function verifyBiomeComparison(data,html,pages){
 assert.deepEqual(pages.filter(p=>p.topic==='biomes').map(p=>p.id),['local-materials'],'Keep the twelve-palette comparison on one authored page');
 const page=html.match(/<article\b[^>]*id="local-materials"[^>]*>([\s\S]*?)<\/article>/)?.[1];assert(page,'Missing biome comparison page');
 const palettes=[...page.matchAll(/data-render-key="biome--([^" ]+)"/g)].map(m=>m[1]);
 assert.deepEqual(palettes.sort(),data.renderThemes.map(t=>t.id).sort(),'Show each of the twelve source palettes once');
 const sources=illustrationSources(data),friendly=sources.find(s=>s.key==='cottage--parlor'),hostile=sources.find(s=>s.key==='cottage--pillager');
 assert(friendly&&hostile,'Export both comparison models');
 for(const field of ['family','variant','theme','biome'])assert.equal(hostile[field],friendly[field],'Compare the same underlying cottage source '+field);
 assert.equal(hostile.faction,'pillager');assert(page.includes('data-render-key="'+hostile.key+'"'),'Use the textured pillager model in the comparison');
}

export function verifyArchitectureComparison(data,html){
 const page=html.match(/<article\b[^>]*id="building-character"[^>]*>([\s\S]*?)<\/article>/)?.[1];assert(page,'Missing architectural character comparison');
 const sources=illustrationSources(data);
 for(const family of ['house_timber','house_modern']){
  const key='character--'+family,s=sources.find(s=>s.key===key);
  assert(s&&s.family===family&&s.variant==='low','Keep contrasting real blueprint recipes');
  assert(page.includes('src="assets/'+key+'.png"'),'Use dedicated character views '+key);
 }
 assert.deepEqual(sources.find(s=>s.key==='character--house_timber').camera,[0,0,-1],'Keep the front elevation perpendicular');
 assert(page.includes('Perpendicular front elevation:')&&page.includes('Oblique view:'),'Describe both camera views');
 assert.equal([...page.matchAll(/<figcaption>/g)].length,2,'Caption both architecture examples');
}
