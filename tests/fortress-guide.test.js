import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {facts,buildingIllustrationModel,renderSourcePaths,sha} from '../tools/guidebook/data.mjs';
import {buildingIllustrations,illustrationSources,sourceTheme} from '../tools/guidebook/render-catalog.mjs';
import {themePalette} from '../tools/guidebook/render-themes.mjs';
import {blueprint} from '../packs/living_villages_bp/scripts/blueprints.js';
import {mechanics} from '../guidebook/content.mjs';
import {illustrationHelpers,verifyIllustrationBadges} from '../tools/guidebook/illustrations.mjs';
const F=facts(),sources=buildingIllustrations(F),site=sources.find(s=>s.key==='fortress--whole-site'),detail=sources.find(s=>s.key==='fortress--front-entrance');
const native=blueprint(site.family,site.variant,themePalette(sourceTheme(site.theme)),0,3);
const cells=blocks=>blocks.filter(b=>b.type!=='minecraft:air').map(b=>[b.x,b.y,b.z,b.type,b.states??{}]);
const inside=(b,crop)=>[b.x,b.y,b.z].every((n,i)=>n>=crop.min[i]&&n<=crop.max[i]);
test('Fortress guide: whole-site retains every real cell, both approaches and landscaping',()=>{
 const model=buildingIllustrationModel(site);
 assert.equal(site.variant,'garden_citadel');assert.equal(site.decorVersion,3);assert.equal(site.layoutSeed,0);
 assert.equal(site.biome,native.palette.source.biomeId);
 assert.deepEqual(model.blocks,cells(native.blocks));
 assert.equal(model.width,native.width);assert.equal(model.depth,native.depth);
 assert.equal(native.bridges.length,2);assert.equal(native.yards[0].kind,'moat_gardens');
 const keys=new Set(model.blocks.map(b=>b.slice(0,3).join(',')));
 for(const b of native.bridges)for(let z=b.z0;z<=b.z1;z++)assert(keys.has(`${native.entry.x},${b.y},${z}`));
 assert.deepEqual(site.render,{size:[1800,1200],padding:.08,crop:false});
 // High view retains a screen-space separation between rear wall and rear
 // outside ground even at wall height: (rear gap * elevation) > wall height * depth direction.
 const rear=native.bridges[1],wallZ=rear.z0+1;
 assert((rear.z1-wallZ)*site.camera[1] > 8*Math.abs(site.camera[2]));
});
test('Fortress guide: detail is exactly the labeled source crop, with real rails, deck, button and door',()=>{
 const before=sha(JSON.stringify(buildingIllustrationModel(site))),model=buildingIllustrationModel(detail);
 for(const field of ['family','variant','theme','biome','layoutSeed','decorVersion'])assert.deepEqual(detail[field],site[field]);
 assert.deepEqual(model.blocks,cells(native.blocks.filter(b=>inside(b,detail.cellCrop))));
 assert(model.blocks.length<buildingIllustrationModel(site).blocks.length);
 const bridge=native.bridges[0];
 assert(inside({x:bridge.x0-1,y:3,z:bridge.z0},detail.cellCrop));
 assert(inside({x:bridge.x1+1,y:3,z:bridge.z1},detail.cellCrop));
 const door=native.doorControls.find(d=>d.door.z===9);
 for(const c of door.controls)assert(inside(c,detail.cellCrop),'Both sides of real door control visible in exported crop');
 const types=new Set(model.blocks.map(b=>b[3]));
 for(const type of ['minecraft:iron_door','minecraft:stone_button','minecraft:water'])assert(types.has(type));
 assert([...types].some(t=>t.endsWith('_fence')));assert([...types].some(t=>t.endsWith('_planks')));
 assert.equal(sha(JSON.stringify(buildingIllustrationModel(site))),before,'Cropping must not mutate cached geometry');
});
test('Fortress page: dedicated print-width pair, truthful variant/crop/biome labels and entrance instructions',()=>{
 const h=s=>String(s),U=new Proxy({h,fig:illustrationHelpers(F,h).fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png'},{get:(t,k)=>t[k]??(()=>'')});
 const page=mechanics(F,U).find(p=>p.id==='moats-and-gardens');
 for(const key of [site.key,detail.key])assert(page.body.includes(`data-render-key="${key}"`));
 assert.equal((page.body.match(/class="biome-badge">Mangrove/g)??[]).length,2);
 for(const text of ['Garden Citadel','current layout v3, seed 0','cropped detail of the same site','rear approach','stone button','does not retrofit','dry ditch'])assert(page.body.includes(text),text);
 assert(!page.body.includes('landmark-panorama'));
 assert.doesNotMatch(page.body.replace(/<[^>]*>/g,''),/[{}]/,'No template delimiters or stray braces in visible moat-page text');
 const css=fs.readFileSync('guidebook/showcase.css','utf8');
 assert(css.includes('#moats-and-gardens .fortress-whole img{height:260px}'));
 assert(css.includes('#moats-and-gardens .fortress-detail img{height:170px}'));
});
test('Fortress inputs: camera, cell crop and raster framing are fingerprinted without changing legacy recipes',()=>{
 const paths=renderSourcePaths();for(const file of ['tools/guidebook/render-catalog.mjs','tools/guidebook/render_options.py'])assert(paths.includes(file));
 const original=sha(JSON.stringify(buildingIllustrationModel(detail)));
 for(const changed of [{...detail,camera:[2,3,-1]},{...detail,cellCrop:{...detail.cellCrop,max:[26,16,12]}},{...detail,render:{...detail.render,padding:.1}}])assert.notEqual(sha(JSON.stringify(buildingIllustrationModel(changed))),original);
 const legacy=sources.find(s=>s.key==='moated_fortress--garden_citadel');
 assert.equal(legacy.camera,undefined);assert.equal(legacy.render,undefined);assert.equal(legacy.cellCrop,undefined);
 assert.deepEqual(buildingIllustrationModel(legacy).blocks,cells(native.blocks));
});

test('Moat request schematic binds the real no-payment figure and rejects missing binding or a biome badge',()=>{
 const h=String,U=new Proxy({h,fig:illustrationHelpers(F,h).fig,building:id=>id+'--'+F.buildings.find(b=>b.id===id).variants[0].id+'.png',pillager:id=>id+'--pillager.png'},{get:(t,k)=>t[k]??(()=>'')});
 const page=mechanics(F,U).find(p=>p.id==='moats-and-gardens'),allSources=illustrationSources(F);
 const binding='data-diagram-key="moat-request-boundary"';
 const figure=page.body.match(/<figure\b[^>]*data-diagram-key="moat-request-boundary"[^>]*>[\s\S]*?<\/figure>/)?.[0];
 assert(figure,'Bind the actual player-facing schematic, not a disconnected helper example');
 assert.equal((page.body.match(/src="assets\/moat-request-boundary\.svg"/g)??[]).length,1);
 assert(figure.includes('items remain with the player. This is not an implemented paid fill.'));
 assert(!figure.includes('biome-badge'));
 verifyIllustrationBadges(F,page.body,allSources);
 assert.throws(()=>verifyIllustrationBadges(F,page.body.replace(binding,''),allSources),/Missing authored illustration source binding/);
 assert.throws(()=>verifyIllustrationBadges(F,page.body.replace(binding,'data-diagram-key="foreign"'),allSources),/Missing authored illustration source binding/);
 const badged=figure.replace('<img','<span class="biome-badge">Mangrove</span><img');
 assert.throws(()=>verifyIllustrationBadges(F,page.body.replace(figure,badged),allSources),/Do not badge authored schematics/);
 assert.throws(()=>verifyIllustrationBadges(F,page.body.replace('assets/moat-request-boundary.svg','assets/unregistered-moat.svg'),allSources),/Register guide illustration source/);
 assert.throws(()=>illustrationHelpers(F,h).fig('moat-request-boundary.png','Wrong file'),/registered authored illustration file/);
 assert(renderSourcePaths().includes('guidebook/assets/moat-request-boundary.svg'),'Fingerprint the authored SVG through the closed registry');
});
