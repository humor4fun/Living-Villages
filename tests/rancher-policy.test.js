import test from 'node:test';
import assert from 'node:assert/strict';
import {RANCH_SPECIES,validateHerd,insidePaddock,protectedAnimal,requireAuthorizedAnimal,proposeHerd,inspectPaddock,selectBreedingPair,selectFeed,planSpeciesFeed,matchesPaidPair} from '../packs/living_villages_bp/scripts/rancher-policy.js';

const herd=patch=>({version:1,id:'herd-a',world:'save-a',dimension:'minecraft:overworld',village:'village-a',staff:'staff-a',authorizedBy:'player-a',species:'cow',min:{x:2,y:64,z:2},max:{x:6,y:64,z:6},animals:['cow-a','cow-b'],limit:12,breedingReserve:2,feedReserve:0,...patch});
const animal=(id,patch={})=>({id,world:'save-a',dimension:'minecraft:overworld',species:'cow',position:{x:3,y:64,z:3},alive:true,loaded:true,name:'',ownershipKnown:true,tamed:false,owned:false,leashed:false,adult:true,nativeCanBreed:true,inLove:false,...patch});
const enclosure=(h=herd())=>p=>p.y===63?{loaded:true,solid:true,fluid:false}:p.x<h.min.x||p.x>h.max.x||p.z<h.min.z||p.z>h.max.z?{loaded:true,closedAnimalBarrier:true,fluid:false}:{loaded:true,passable:true,fluid:false};

test('Rancher policy: registration resolves explicit existing identities and returns an independent data-only proposal',()=>{
 const h=herd(),animals=[animal('cow-b'),animal('cow-a')],before=JSON.stringify([h,animals]);
 const p=proposeHerd(h,animals);assert.deepEqual(p,h);assert.equal(JSON.stringify([h,animals]),before);
 p.animals.push('later');p.min.x=4;assert.equal(h.animals.length,2);assert.equal(h.min.x,2);
 assert.throws(()=>proposeHerd(h,[animal('cow-a')]),/exactly one/);
 assert.throws(()=>proposeHerd(h,[animal('cow-a'),animal('cow-a'),animal('cow-b')]),/exactly one/);
});
for(const patch of [{name:'Bessie'},{tamed:true},{owned:true},{leashed:true},{ownershipKnown:false},{ownershipKnown:undefined},{owned:undefined},{tamed:undefined},{name:undefined},{leashed:undefined}])test('Rancher policy: excludes protected or unresolved animal '+JSON.stringify(patch),()=>{
 const a=animal('cow-a',patch);assert(protectedAnimal(a));assert.throws(()=>requireAuthorizedAnimal(herd(),a),/player-managed/);
});
for(const patch of [{id:'cow-c'},{world:'other'},{dimension:'minecraft:nether'},{species:'pig'},{loaded:false},{alive:false},{position:{x:8,y:64,z:3}},{position:{x:3,y:66,z:3}}])test('Rancher policy: revalidates animal identity, life and location '+JSON.stringify(patch),()=>{
 assert.throws(()=>requireAuthorizedAnimal(herd(),animal('cow-a',patch)),/original authorized/);
});
test('Rancher policy: a second worker or herd cannot adopt existing animal identities or overlap a paddock',()=>{
 const animals=[animal('cow-a'),animal('cow-b')];
 assert.throws(()=>proposeHerd(herd(),animals,[herd({id:'other',staff:'staff-b'})]),/already owns/);
 assert.throws(()=>proposeHerd(herd(),animals,[herd({id:'other',animals:['other-a']})]),/overlap/);
 const other=herd({id:'other',world:'different-save'});assert.doesNotThrow(()=>proposeHerd(herd(),animals,[other]));
});
test('Rancher policy: legacy or malformed records never acquire an implicit herd',()=>{
 for(const h of [undefined,{},herd({version:2}),herd({authorizedBy:''}),herd({animals:['a','a']}),herd({animals:Array.from({length:13},(_,n)=>'a'+n)}),herd({species:'wolf'}),herd({breedingReserve:1}),herd({feedReserve:-1}),herd({limit:13})])assert.throws(()=>validateHerd(h));
});
test('Rancher policy: bounded level interior and perimeter fit in one physical chunk including negative coordinates',()=>{
 for(const [min,max]of [[{x:14,y:64,z:2},{x:16,y:64,z:4}],[{x:2,y:64,z:2},{x:4,y:65,z:4}],[{x:2,y:64,z:2},{x:3,y:64,z:4}]])assert.throws(()=>validateHerd(herd({min,max})),/Paddock|paddock/);
 assert.doesNotThrow(()=>validateHerd(herd({min:{x:-14,y:64,z:-14},max:{x:-10,y:64,z:-10}})));
 assert.equal(insidePaddock(herd(),{x:6.9,y:65,z:6.9}),true);assert.equal(insidePaddock(herd(),{x:7,y:64,z:3}),false);
});
test('Rancher policy: every interior floor, head cell and perimeter cell is loaded and safe before work',()=>{
 const h=herd(),read=enclosure(h);assert(inspectPaddock(h,read));
 for(const [at,bad,pattern]of [
  [{x:4,y:63,z:4},undefined,/Load/],
  [{x:4,y:63,z:4},{loaded:true,solid:true,fluid:true},/flooring/],
  [{x:4,y:65,z:4},{loaded:true,passable:false,fluid:false},/clear dry/],
  [{x:1,y:64,z:4},{loaded:true,fluid:false,closedAnimalBarrier:false},/enclosure/],
  [{x:7,y:64,z:7},undefined,/Load/]
 ])assert.throws(()=>inspectPaddock(h,p=>JSON.stringify(p)===JSON.stringify(at)?bad:read(p)),pattern);
});
test('Rancher policy: two solid perimeter blocks work; open gates or one-block walls do not',()=>{
 const h=herd(),read=enclosure(h),wall=p=>p.x===1&&p.z===4?{loaded:true,solid:true,fluid:false}:read(p);
 assert(inspectPaddock(h,wall));assert.throws(()=>inspectPaddock(h,p=>p.x===1&&p.z===4&&p.y===65?{loaded:true,solid:false,fluid:false}:wall(p)),/enclosure/);
});
test('Rancher policy: native readiness, not timestamps, selects a deterministic nearby pair',()=>{
 const h=herd(),a=animal('cow-a'),b=animal('cow-b');assert.deepEqual(selectBreedingPair(h,[b,a]),['cow-a','cow-b']);
 for(const patch of [{adult:false},{nativeCanBreed:false},{nativeCanBreed:undefined},{inLove:true},{inLove:undefined},{name:'Bessie'}])assert.throws(()=>selectBreedingPair(h,[a,{...b,...patch}]),/eligible adult/);
 assert.throws(()=>selectBreedingPair(h,[a,{...b,position:{x:6.8,y:64,z:6.8}}]),/reach/);
});
test('Rancher policy: babies, protected stock, other species and pending births consume local headroom',()=>{
 const h=herd({limit:3}),pair=[animal('cow-a'),animal('cow-b')];
 for(const third of [animal('baby',{adult:false}),animal('pet',{name:'Pet'}),animal('pig',{species:'pig'})])assert.throws(()=>selectBreedingPair(h,[...pair,third]),/population limit/);
 assert.throws(()=>selectBreedingPair(h,pair,1),/population limit/);assert.deepEqual(selectBreedingPair(h,pair,0),['cow-a','cow-b']);
 assert.throws(()=>selectBreedingPair(h,[pair[0],pair[0]]),/unique/);assert.throws(()=>selectBreedingPair(h,[pair[0],{...pair[1],loaded:false}]),/loaded/);
});
test('Rancher policy: breeding-stock reserves do not authorize using unregistered adults',()=>{
 const pair=[animal('cow-a'),animal('cow-b')];assert.throws(()=>selectBreedingPair(herd({breedingReserve:3}),[...pair,animal('visitor')]),/breeding stock/);
 assert.throws(()=>selectBreedingPair(herd(),[pair[0],animal('visitor')]),/breeding stock/);
});
test('Rancher policy: real species feed planning respects export reserves and never debits stock',()=>{
 assert.deepEqual(selectFeed('pig',{wheat:64,potato:4},2),{potato:2});assert.deepEqual(selectFeed('chicken',{torchflower_seeds:2}),{torchflower_seeds:2});
 for(const species of Object.keys(RANCH_SPECIES))for(const feed of RANCH_SPECIES[species].feed){const stock={[feed]:26};assert.deepEqual(selectFeed(species,stock,24),{[feed]:2});assert.equal(stock[feed],26);assert.throws(()=>selectFeed(species,{[feed]:25},24),/Supply two/);}
 assert.throws(()=>selectFeed('cow',{carrot:64}),/species feed/);assert.throws(()=>selectFeed('pig',{potato:-1}),/real ordinary/);
 assert.throws(()=>selectFeed('cow',Object.create({wheat:64})),/Supply two/);
});

test("Rancher policy: a depleted saved herd is readable but empty registration is not authorized",()=>{assert.doesNotThrow(()=>validateHerd(herd({animals:[]})));assert.throws(()=>proposeHerd(herd({animals:[]}),[]),/existing living/);});

for(const reversed of [false,true])test('Rancher policy: paid mating identities reject unmanaged, foreign, wrong and partial pairs; reversed='+reversed,()=>{
 const args=(first='cow-a',second='cow-b',a='custody-a',b='custody-a',partial=false)=>reversed?[second,first,b,a,'custody-a','cow-a','cow-b',partial]:[first,second,a,b,'custody-a','cow-a','cow-b',partial];
 assert.equal(matchesPaidPair(...args()),true);
 for(const input of [args('outsider','cow-b',null,'custody-a'),args('cow-a','cow-b','foreign','custody-a'),args('cow-c','cow-b'),args('cow-a','cow-b','custody-a','custody-a',true),args('cow-a','cow-a')])assert.equal(matchesPaidPair(...input),false);
 assert.equal(matchesPaidPair(...args('cow-a','cow-b',null,null)),false);
 assert.equal(matchesPaidPair('cow-a','cow-b','custody-a','custody-a','custody-a',null,null,false),false);
});

test('Rancher policy: explicit native shear-cell barriers must actually be closed; the ordinary clear-interior rule remains strict',()=>{
 const h=herd(),base=enclosure(h),at={x:3,y:64,z:3},closed=p=>p.y>=64&&p.x===3&&p.z===3?{loaded:true,solid:false,passable:false,closedAnimalBarrier:true,fluid:false}:base(p);
 assert.throws(()=>inspectPaddock(h,closed),/clear dry/);assert.doesNotThrow(()=>inspectPaddock(h,closed,{interiorBarriers:[at]}));
 for(const lower of [{closedAnimalBarrier:false,solid:false,fluid:false},{closedAnimalBarrier:true,solid:false,fluid:true}])assert.throws(()=>inspectPaddock(h,p=>p.y>=64&&p.x===3&&p.z===3?{loaded:true,passable:false,...lower}:base(p),{interiorBarriers:[at]}),/closed shearing-cell/);
});

test('Rancher feed demand: mixed native species foods share one real reserve without debit',()=>{
 const counts={carrot:1,potato:3,stone:64};assert.deepEqual(planSpeciesFeed('pig',counts,2),['carrot','potato']);assert.deepEqual(counts,{carrot:1,potato:3,stone:64});assert.throws(()=>planSpeciesFeed('pig',{carrot:1,potato:2,stone:64},2),/feed reserve/);
});
test('Rancher feed demand: recheck only unpaid participants and exclude foreign feed',()=>{
 assert.deepEqual(planSpeciesFeed('pig',{potato:3},2,1),['potato']);assert.throws(()=>planSpeciesFeed('pig',{potato:2,stone:64},2,1),/feed reserve/);assert.throws(()=>planSpeciesFeed('cow',{carrot:64},0,1),/feed reserve/);
 for(const unpaid of [0,3,NaN])assert.throws(()=>planSpeciesFeed('cow',{wheat:64},2,unpaid),/real ordinary/);
});
test('Rancher feed demand: shared feed constants and bounded selection for all existing species',()=>{
 for(const [species,{feed}] of Object.entries(RANCH_SPECIES)){const counts=Object.fromEntries(feed.map(id=>[id,1]));if(feed.length===1)counts[feed[0]]=4;const plan=planSpeciesFeed(species,counts,0,2);assert.equal(plan.length,2);assert(plan.every(id=>feed.includes(id)));}
 assert.throws(()=>planSpeciesFeed('pig',{carrot:-1},0),/real ordinary/);
});

test('Rancher feed demand: inherited counts cannot become physical supplies',()=>{
 assert.throws(()=>planSpeciesFeed('cow',Object.create({wheat:64}),0,2),/feed reserve/);for(const counts of [[],()=>{}])assert.throws(()=>planSpeciesFeed('cow',counts,0,1),/real ordinary/);
 const owned=Object.create(null);owned.wheat=4;assert.deepEqual(planSpeciesFeed('cow',owned,2,2),['wheat','wheat']);
});
