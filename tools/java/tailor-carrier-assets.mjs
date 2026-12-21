// Pure source adapter; assets.mjs writes these through the existing generated-output owner.
// Both editions derive the exact recipe from the one authored Bedrock recipe.
export function tailorCarrierAssets(recipe){
 const r=recipe['minecraft:recipe_shaped'];
 if(r?.description?.identifier!=='living_villages:tailor_carrier'||r.result?.item!=='living_villages:tailor_carrier'||r.result.count!==1)throw Error('Unsupported Tailor Carrier recipe');
 return {
  'data/living_villages/recipe/tailor_carrier.json':{type:'minecraft:crafting_shaped',category:'misc',pattern:r.pattern,key:r.key,result:{id:r.result.item,count:r.result.count}},
  'data/living_villages/advancement/recipes/tailor_carrier.json':{parent:'minecraft:recipes/root',criteria:{has_leather:{trigger:'minecraft:inventory_changed',conditions:{items:[{items:['minecraft:leather']}]}}},requirements:[['has_leather']],rewards:{recipes:['living_villages:tailor_carrier']}},
  'assets/living_villages/models/item/tailor_carrier.json':{parent:'minecraft:item/generated',textures:{layer0:'living_villages:item/tailor_carrier'}}
 };
}
