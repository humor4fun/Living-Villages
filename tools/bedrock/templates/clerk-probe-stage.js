// Keep native failures fatal and preserve their original stack/cause. The generic
// driver emits String(error), so stage and stack must survive in that string.
// This adds no API substitute, retry, fallback, mutation or success condition.
export async function clerkProbeStages(run){
 let stage='starting';
 try{return await run(label=>{stage=label;});}
 catch(error){
  const failure=new Error('Clerk native probe at '+stage+': '+String(error)+(error?.stack?'\n'+String(error.stack):''));
  failure.cause=error;
  throw failure;
 }
}
