// Disposable native-fixture helper only; not imported by the production pack.
// Every added stack is an exact native clone in a new PRIVATE scratch item.
// No scratch item is published, debited, refunded, serialized as item JSON or
// treated as authoritative inventory/world persistence.
export function observeVessel(item){
 if(!item)return null;
 return {typeId:item.typeId,amount:item.amount,maxAmount:item.maxAmount,weight:item.weight,
  nameTag:item.nameTag??null,lore:item.getLore(),dynamicProperties:Object.fromEntries(item.getDynamicPropertyIds().map(k=>[k,item.getDynamicProperty(k)]))};
}
export function probeNativeVesselCapacity(samples,makeStorage){
 const before=samples.map(observeVessel);
 function attempt(items){
  const storage=makeStorage(),component=storage.getComponent('minecraft:inventory');
  if(!component?.container)return {available:false,reason:'Native storage item has no inventory component'};
  const container=component.container,attempts=[];
  const rules=container.containerRules;
  const report={available:true,size:container.size,weightBefore:container.weight,
   weightLimit:rules?.weightLimit??null,allowedItems:rules?.allowedItems??[],bannedItems:rules?.bannedItems??[],attempts};
  for(const item of items){
   try{const remainder=container.addItem(item.clone());attempts.push({accepted:!remainder,remainder:observeVessel(remainder),weightAfter:container.weight});}
   catch(error){attempts.push({accepted:false,error:String(error),weightAfter:container.weight});}
  }
  report.contents=[];for(let i=0;i<container.size;i++){const item=container.getItem(i);if(item)report.contents.push({slot:i,observable:observeVessel(item)});}
  return report;
 }
 return {scope:'Unpublished native scratch-item capacity/observable metadata only; not custody or world authority',
  inputObservations:before,sameStorage:attempt(samples),independentPerVessel:samples.map(item=>attempt([item])),
  sourceObservationsAfter:samples.map(observeVessel)};
}
