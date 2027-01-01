// Serializable planning/control state. Physical custody belongs to the edition adapter.
// A backend must positively settle a native source/tool/output operation before advance.
export const CLEARING_LIMIT=4096;
export const CLEARING_STATES=new Set(['review','approved','pending','working','settling','clear','cancelled']);
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const point=p=>p&&['x','y','z'].every(k=>Number.isSafeInteger(p[k]));
const key=p=>`${p.x},${p.y},${p.z}`;
export function canonical(value){
 if(value===null||typeof value!=='object')return JSON.stringify(value);
 if(Array.isArray(value))return '['+value.map(v=>canonical(v)??'null').join(',')+']';
 return '{'+Object.keys(value).filter(k=>value[k]!==undefined).sort().map(k=>JSON.stringify(k)+':'+canonical(value[k])).join(',')+'}';
}
// Recognized natural-tree leaves alone have an engine neighbor-update flag.
// Persistent/player leaves, type identity and all other states remain exact.
export function clearingFaceImage(block,kind){
 const states={...(block.states??block.permutation?.getAllStates()??{})};
 if(kind==='tree'&&/^minecraft:(?:(?:oak|birch|spruce|jungle|acacia|dark_oak|mangrove|cherry|pale_oak|azalea)_leaves|azalea_leaves_flowered)$/.test(block.typeId)&&states.persistent_bit===false&&typeof states.update_bit==='boolean')delete states.update_bit;
 return canonical({typeId:block.typeId,states});
}
// Portable SHA-256: the Bedrock runtime has no Node crypto/TextEncoder dependency.
// Hashes bind plans; native issuance and physical receipts still establish custody.
export function sha256(value){
 const k=[0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2];
 const h=[0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19],bytes=new Uint8Array(value.length*3+72);let length=0;
 for(const character of value){let cp=character.codePointAt(0);if(cp>=0xd800&&cp<=0xdfff)cp=0xfffd;if(cp<128)bytes[length++]=cp;else if(cp<2048){bytes[length++]=192|(cp>>>6);bytes[length++]=128|(cp&63);}else if(cp<65536){bytes[length++]=224|(cp>>>12);bytes[length++]=128|((cp>>>6)&63);bytes[length++]=128|(cp&63);}else{bytes[length++]=240|(cp>>>18);bytes[length++]=128|((cp>>>12)&63);bytes[length++]=128|((cp>>>6)&63);bytes[length++]=128|(cp&63);}}
 const bits=length*8;bytes[length++]=128;while(length%64!==56)length++;
 const high=Math.floor(bits/4294967296),low=bits>>>0;
 for(let n=3;n>=0;n--)bytes[length++]=(high>>>(n*8))&255;
 for(let n=3;n>=0;n--)bytes[length++]=(low>>>(n*8))&255;
 const w=new Int32Array(64),rot=(x,n)=>(x>>>n)|(x<<(32-n));
 for(let offset=0;offset<length;offset+=64){
  for(let i=0;i<16;i++){const p=offset+i*4;w[i]=(bytes[p]<<24)|(bytes[p+1]<<16)|(bytes[p+2]<<8)|bytes[p+3];}
  for(let i=16;i<64;i++){const a=w[i-15],b=w[i-2];w[i]=(w[i-16]+(rot(a,7)^rot(a,18)^(a>>>3))+w[i-7]+(rot(b,17)^rot(b,19)^(b>>>10)))|0;}
  let [a,b,c,d,e,f,g,z]=h;
  for(let i=0;i<64;i++){const t=(z+(rot(e,6)^rot(e,11)^rot(e,25))+((e&f)^(~e&g))+k[i]+w[i])|0,q=((rot(a,2)^rot(a,13)^rot(a,22))+((a&b)^(a&c)^(b&c)))|0;z=g;g=f;f=e;e=(d+t)|0;d=c;c=b;b=a;a=(t+q)|0;}
  for(const [i,v]of [a,b,c,d,e,f,g,z].entries())h[i]=(h[i]+v)|0;
 }
 return h.map(n=>(n>>>0).toString(16).padStart(8,'0')).join('');
}
export function clearingBinding(project,plan,origin){
 if(!point(origin)||!plan||!Array.isArray(plan.blocks))throw Error('A completed frozen survey is required');
 return 'sha256:'+sha256(canonical({project,origin,blocks:plan.blocks,exits:plan.exits??[],width:plan.width,height:plan.height,depth:plan.depth}));
}
export function validateClearing(o){
 if(!o||o.schema!==1||!uuid.test(o.id)||typeof o.village!=='string'||!o.village||
  typeof o.binding!=='string'||!o.binding||o.binding.length>16000000||!point(o.origin)||
  !Array.isArray(o.cells)||o.cells.length>CLEARING_LIMIT||!CLEARING_STATES.has(o.state)||
  !Number.isSafeInteger(o.cursor)||o.cursor<0||o.cursor>o.cells.length||
  typeof o.cancel!=='boolean'||typeof o.reason!=='string'||
  ![null,'miner','lumberjack'].includes(o.role)||!(o.staff===null||typeof o.staff==='string'))throw Error('Unsupported clearing order; preserve record');
 if(o.naturalConfirmations!==undefined&&(!o.naturalConfirmations||typeof o.naturalConfirmations!=='object'||Array.isArray(o.naturalConfirmations)||Object.entries(o.naturalConfirmations).some(([k,a])=>!a||a.order!==o.id||a.binding!==o.binding||a.batch!==(o.batch??0)||typeof a.player!=='string'||!a.player||!o.cells.some(c=>key(c.at)===k&&c.before===a.before))))throw Error('Invalid exact-source natural confirmation; preserve order');
 const seen=new Set();
 if(o.crew!==undefined&&(!o.crew||typeof o.crew!=='object'||Array.isArray(o.crew)||Object.entries(o.crew).some(([k,v])=>!['miner','lumberjack'].includes(k)||!(v===null||typeof v==='string'))))throw Error('Invalid clearing crew');
 if(o.batches!==undefined&&(!Array.isArray(o.batches)||o.batches.some(b=>!Array.isArray(b)||!b.length||b.length>CLEARING_LIMIT)))throw Error('Invalid bounded clearing batches');
 if(o.batch!==undefined&&(!Number.isSafeInteger(o.batch)||o.batch<0))throw Error('Invalid native batch projection');
 for(const c of [o.cells,...(o.batches??[])].flat()){
  if(!point(c.at)||!['terrain','tree'].includes(c.kind)||typeof c.before!=='string'||!c.before||
   c.before.length>2048||!['pickaxe','shovel','axe'].includes(c.tool)||seen.has(key(c.at)))throw Error('Invalid frozen clearing cells');
  seen.add(key(c.at));
 }
 if(o.operation!==null&&(!o.operation||typeof o.operation!=='object'||typeof o.operation.id!=='string'||o.operation.cursor!==o.cursor))throw Error('Invalid clearing custody projection');
 if(o.state==='clear'&&(o.cursor!==o.cells.length||o.operation!==null||o.batches?.length))throw Error('Unsettled plot cannot be clear');
 return o;
}
export function newClearing({id,village,binding,origin,cells}){
 const copied=cells.map(c=>({...c,at:{...c.at}})),batches=[];
 for(let offset=CLEARING_LIMIT;offset<copied.length;offset+=CLEARING_LIMIT)batches.push(copied.slice(offset,offset+CLEARING_LIMIT));
 return validateClearing({schema:1,id,village,binding,origin:{...origin},cells:copied.slice(0,CLEARING_LIMIT),batches,batch:0,state:'review',cursor:0,staff:null,role:null,cancel:false,operation:null,reason:'Review the frozen cells before approval'});
}
export function clearingStep(order,{binding,backend,ready,clear,put}){
 validateClearing(order);
 const write=patch=>{const next=validateClearing({...order,...patch});put(next);return next;};
 const existing=!order.operation&&backend?.find?.(order);
 if(existing)return write({operation:{id:existing.id,cursor:order.cursor},state:'settling',reason:'Recovering native operation independently of order save'});
 if(['review','clear','cancelled'].includes(order.state))return order;
 // An existing native operation always reconciles, even after cancellation/design change.
 if(order.operation){
  const outcome=backend?.settle?.(order);
  if(!outcome?.settled)return write({state:'settling',reason:outcome?.reason??'Native harvest settlement pending; keep storage loaded'});
  if(outcome.id!==order.operation.id||outcome.cursor!==order.cursor||!outcome.sourceReceipt||!outcome.toolReceipt||!outcome.outputReceipt)throw Error('Backend did not prove all physical harvest obligations');
  const harvested=outcome.harvested!==false;
  return write({operation:null,cursor:order.cursor+(harvested?1:0),state:order.cancel||!harvested?'cancelled':'approved',reason:order.cancel||!harvested?'Cancelled after settling the accepted tool/harvest':'Harvest settled; rechecking frozen plot'});
 }
 if(order.cancel)return write({state:'cancelled',reason:'Cancelled before another harvest; commissioned design retained'});
 if(binding!==order.binding)return write({state:'pending',reason:'Commissioned design or survey changed; cancel this order and review the current plot'});
 if(order.cursor===order.cells.length){
  if(order.batches?.length){
   // Advancing JSON alone cannot discard a batch's native used-cell tombstones.
   const next=backend?.nextBatch?.(order,order.batches[0]);
   if(!next?.settled)return write({state:'settling',reason:next?.reason??'Native batch checkpoint pending; original design retained'});
   if(next.batch!==(order.batch??0)+1||next.binding!==order.binding)throw Error('Native batch does not match frozen continuation');
   return write({naturalConfirmations:{},cells:order.batches[0],batches:order.batches.slice(1),batch:next.batch,cursor:0,state:'approved',reason:'Checked batch complete; continuing the same frozen survey'});
  }
  const inspected=clear(order);
  if(inspected===undefined)return write({state:'settling',reason:'Checking the full frozen plot in bounded work turns; construction remains paused'});
  if(!inspected)return write({state:'pending',reason:'Plot or safe approaches changed; construction remains paused'});
  return write({state:'clear',reason:'Approved plot clear; original commissioned design may resume'});
 }
 try{
  ready(order,order.cells[order.cursor]);
  if(!backend?.verified)return write({state:'pending',reason:backend?.reason??'Destructive clearing backend pending native verification; no blocks or tools changed'});
  const operation=backend.begin(order,order.cells[order.cursor]);
  if(!operation||typeof operation.id!=='string')throw Error('Native harvest did not issue custody authority');
  return write({state:'working',operation:{id:operation.id,cursor:order.cursor},reason:'Native harvest accepted; awaiting checked source/tool/output receipts'});
 }catch(error){return write({state:'pending',reason:String(error.message??error)});}
}
export function approveClearing(order,staff,role){
 validateClearing(order);
 if(!['review','pending','approved'].includes(order.state)||order.operation||!staff||!['miner','lumberjack'].includes(role))throw Error('Review an idle order and choose a miner or lumberjack');
 return validateClearing({...order,staff,role,crew:{...order.crew,[role]:staff},state:'approved',reason:'Approved; waiting for equipped, loaded staff and real storage capacity'});
}
export const cancelClearing=order=>validateClearing({...validateClearing(order),cancel:true,state:order.operation?'settling':'cancelled',reason:order.operation?'Cancellation requested; accepted native harvest must settle':'Cancelled; commissioned design and existing harvest retained'});
export const clearingBlocksConstruction=order=>!!order&&!['clear','cancelled'].includes(validateClearing(order).state);
