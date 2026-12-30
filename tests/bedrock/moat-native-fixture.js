// Real mock implementations used by the custody probe loader, not spare exports.
import assert from 'node:assert/strict';
export const MOAT_NATIVE_ORIGINAL=Symbol('actual mock-native vessel');
const opaque=MOAT_NATIVE_ORIGINAL;
export function createMoatNativeFixture(){
 const properties=new Map(),blocks=new Map();let buckets=0;
 function inventory(size){const items=[];return {size,isValid:true,getItem:n=>items[n],setItem(n,item){items[n]=item;},moveItem(from,to,target){assert.equal(target.getItem(to),undefined);target.setItem(to,items[from]);items[from]=undefined;}};}
 class Native {
  constructor(type,amount=1){this.typeId=type;this.amount=amount;this.maxAmount=type.endsWith('_bucket')?1:64;this.weight=64;this.nameTag='';this.props=new Map();this.lore=[];
   if(type.endsWith('_bucket')){buckets++;this[opaque]={original:buckets};}if(type==='minecraft:bundle')this.bag=inventory(64);
  }
  setLore(v){this.lore=[...v];}getLore(){return this.lore.slice();}setDynamicProperty(k,v){this.props.set(k,v);}getDynamicProperty(k){return this.props.get(k);}getDynamicPropertyIds(){return [...this.props.keys()];}
  getComponent(k){return k==='minecraft:inventory'&&this.bag?{container:this.bag}:undefined;}
 }
 function block(p){const k=JSON.stringify(p);if(!blocks.has(k))blocks.set(k,{typeId:'minecraft:air',permutation:{getAllStates:()=>({})},setPermutation(s){this.typeId=s.type;if(s.type==='minecraft:barrel')this.inv=inventory(27);},getComponent(k){return k==='minecraft:inventory'?{container:this.inv}:undefined;}});return blocks.get(k);}
 const world={getDimension:()=>({getBlock:block}),getDynamicProperty:k=>properties.get(k),setDynamicProperty:(k,v)=>properties.set(k,v)};
 return {native:{world,system:{runTimeout:f=>f()},ItemStack:Native,BlockPermutation:{resolve:type=>({type})}},properties,block,
  get buckets(){return buckets;},source:()=>block({x:8,y:84,z:48}).inv,escrow:()=>block({x:40,y:84,z:48}).inv,collector:()=>block({x:8,y:84,z:8}).inv};
}
// Fail when the actual template adds an API that this fixture does not implement.
// No default stubs, ignored native imports or extra unused native exports.
export function bindMoatNativeImports(source,native){
 const imports=[...source.matchAll(/import\s*\{([^}]+)\}\s*from\s*(['"])(@minecraft\/server(?:-ui)?)\2\s*;/g)];
 assert.equal(imports.length,1,'Expected one explicit native server import');
 const [header,list,,module]=imports[0];assert.equal(module,'@minecraft/server','Unsupported native fixture module');
 const names=list.split(',').map(name=>name.trim());
 assert(names.every(name=>/^[A-Za-z_$][\w$]*$/.test(name)),'Unsupported native import alias or expression');
 assert.deepEqual([...names].sort(),Object.keys(native).sort(),'Every actual native import needs exactly one real fixture export');
 const types={world:'object',system:'object',ItemStack:'function',BlockPermutation:'object'};
 for(const name of names){assert(native[name]!=null,name);assert.equal(typeof native[name],types[name],name);}
 for(const name of ['getDimension','getDynamicProperty','setDynamicProperty'])assert.equal(typeof native.world[name],'function',name);
 assert.equal(typeof native.system.runTimeout,'function');assert.equal(typeof native.BlockPermutation.resolve,'function');
 for(const name of ['getComponent','setLore','getLore','setDynamicProperty','getDynamicProperty','getDynamicPropertyIds'])assert.equal(typeof native.ItemStack.prototype[name],'function',name);
 const bound=source.replace(header,`const {${names.join(',')}}=globalThis.__lv26_native_probe;`);
 assert(!/\bfrom\s*(['"])@minecraft\/server(?:-ui)?\1/.test(bound),'Unmapped native fixture import');
 return bound;
}
