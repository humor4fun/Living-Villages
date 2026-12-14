// Keep historical plan states readable across Bedrock's directional-state
// transition. Never discard unrelated states or hide an unknown block error.
const CARDINAL="minecraft:cardinal_direction";
const door=["east","south","west","north"],gate=["south","west","north","east"],facing={north:2,south:3,west:4,east:5};
export function directionalStates(type,states={}) {
  const table=type.endsWith("_door") ? door : type==="minecraft:fence_gate" || type.endsWith("_fence_gate") ? gate : undefined;
  if(table && Number.isInteger(states.direction) && states.direction>=0 && states.direction<=3) {
    const result={...states,[CARDINAL]:table[states.direction]};delete result.direction;return result;
  }
  return states;
}
export function createBlockResolver(BlockPermutation) {
  return (type,states={})=>{
    try {return BlockPermutation.resolve(type,states);}catch(error) {
      let alternate=directionalStates(type,states);
      if(alternate===states && Object.hasOwn(states,CARDINAL)) {
        const table=type.endsWith("_door") ? door : type==="minecraft:fence_gate" || type.endsWith("_fence_gate") ? gate : undefined;
        if(table && table.includes(states[CARDINAL])){alternate={...states,direction:table.indexOf(states[CARDINAL])};delete alternate[CARDINAL];}
        else if(type==="minecraft:chest" && Object.hasOwn(facing,states[CARDINAL])){alternate={...states,facing_direction:facing[states[CARDINAL]]};delete alternate[CARDINAL];}
      }
      if(alternate===states)throw error;
      return BlockPermutation.resolve(type,alternate);
    }
  };
}
