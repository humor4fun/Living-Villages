// Tier is captured at extraction. Replacing a controller never rewrites in-flight custody.
export const PUMP_SPEEDS=Object.freeze([1,2,3,5,6,8,10,15]);
export const PUMP_MATERIALS=Object.freeze(["iron_block","redstone_block","lapis_block","gold_block","emerald_block","diamond_block","obsidian","netherite_block"]);
export const pumpId=tier=>"living_villages:item_pump"+(tier===1?"":"_tier"+tier);
export const PUMP_IDS=Object.freeze(PUMP_SPEEDS.map((_,i)=>pumpId(i+1)));
export const pumpTier=id=>PUMP_IDS.indexOf(id)+1;
export const pumpSpeed=tier=>{if(!Number.isInteger(tier)||tier<1||tier>8)throw Error("Invalid pump tier; preserve custody");return PUMP_SPEEDS[tier-1];};
export const pumpRecipes=PUMP_SPEEDS.map((_,i)=>{
 const tier=i+1,prior=pumpId(tier-1),material=[null,"iron_ingot","iron_block","gold_ingot","gold_block","diamond","diamond_block"][i];
 return {tier,id:pumpId(tier),pattern:tier===1?["IRI","IPI","IRI"]:tier===8?["PP","PP"]:tier%2===0?["MRM","RPR","MRM"]:["MMM","MPM","MMM"],
 key:tier===1?{I:"minecraft:iron_ingot",R:"minecraft:redstone",P:"minecraft:piston"}:tier===8?{P:prior}:{M:"minecraft:"+material,...(tier%2===0?{R:"minecraft:redstone"}:{}),P:prior}};
});
