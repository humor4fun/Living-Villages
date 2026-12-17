// Explicit oven batches. Legacy #41 direct bread orders retain their original definition.
export const BAKERY_RECIPES=Object.freeze({
 bakery_bread:{name:'Oven bread',inputs:[['wheat',3]],output:['bread',1]},
 bakery_cookies:{name:'Cookies',inputs:[['wheat',2],['cocoa_beans',1]],output:['cookie',8]},
 bakery_pie:{name:'Pumpkin pie',inputs:[['pumpkin',1],['sugar',1],['egg',1]],output:['pumpkin_pie',1]},
 bakery_cake:{name:'Cake',inputs:[['wheat',3],['sugar',2],['egg',1]],output:['cake',1],milk:3}
});
export const bakeryBatch=id=>Object.hasOwn(BAKERY_RECIPES,id);
export const bakerOrder=id=>id==='baker_bread'||bakeryBatch(id);
export const bakeryDescription=id=>{const r=BAKERY_RECIPES[id];return r?`${r.name}: ${r.inputs.map(([id,n])=>`${n} ${id}`).join(' + ')} + 1 coal${r.milk?' + 3 milk buckets (three following bundle slots)':''} → ${r.output[1]} ${r.output[0]}${r.milk?' + 3 returned buckets':''}`:'3 wheat → 1 bread (legacy direct recipe)';};
export const BAKERY_SERVICES=Object.fromEntries(Object.entries(BAKERY_RECIPES).map(([id,r])=>[id,Object.freeze({id,version:1,name:r.name,steps:2,inputs:[...r.inputs,['coal',1],...(r.milk?[['milk_bucket',3]]:[])].map(([item,count])=>({item:'minecraft:'+item,count})),outputs:[r.output,...(r.milk?[['bucket',3]]:[])].map(([item,count])=>({item:'minecraft:'+item,count})),equipment:[{kind:'assigned_bakery_station',accessible:true},{kind:'minecraft:smoker',intact:true},{kind:'native_batch_package',reusable:true}],heat:true})]));
