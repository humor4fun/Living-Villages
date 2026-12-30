import {EXPLORER_OBJECTIVES,explorerKind} from './explorer-evidence.js';
export const EXPLORER_BOOK_ID='living_villages:explorer_report';
export const EXPLORER_PAYLOAD='living_villages:explorer_payload';
export const REPORT_BYTES=28000;
const directions=[[0,-1],[1,0],[0,1],[-1,0]],heights=[0,1,-1],alphabet='ABCDEFGHIJKL';
const fail=()=>{throw Error('Invalid or full physical Explorer report; preserve the original book and retained evidence');};
const integer=(n,max)=>Number.isSafeInteger(n)&&n>=0&&n<=max;
const coordinate=p=>Array.isArray(p)&&p.length===3&&p.every(Number.isSafeInteger)&&Math.abs(p[0])<=30000000&&Math.abs(p[2])<=30000000&&p[1]>=-64&&p[1]<=512;
const identity=s=>typeof s==='string'&&/^[-\w:./]{1,200}$/.test(s);
const keys=(value,names)=>{if(!value||typeof value!=='object'||Array.isArray(value)||Object.keys(value).sort().join('|')!==names.slice().sort().join('|'))fail();};
const plain=p=>[p.x,p.y,p.z];
const ascii=value=>JSON.stringify(value).replace(/[\u007f-\uffff]/g,c=>'\\u'+c.charCodeAt(0).toString(16).padStart(4,'0'));
export function reportPoints(report){
 const result=[report.walked.start.slice()];for(const code of report.walked.steps){const n=alphabet.indexOf(code);if(n<0)fail();const [x,z]=directions[Math.floor(n/3)],p=result.at(-1);const next=[p[0]+x,p[1]+heights[n%3],p[2]+z];if(!coordinate(next))fail();result.push(next);}return result;
}
export function validatePhysicalReport(r){
 keys(r,['version','kind','provenance','objective','phase','sequence','walked','observed','segments','pending','returnTarget','unknownBeyond','limited','note']);keys(r.provenance,['trail','settlement','staff','dimension']);keys(r.walked,['start','steps']);
 if(!r||r.version!==1||r.kind!=='living_villages:explorer'||!r.provenance||!['trail','settlement','staff','dimension'].every(k=>identity(r.provenance[k]))||!EXPLORER_OBJECTIVES.includes(r.objective)||!['preparing','outbound','returning','delivery','delivered'].includes(r.phase)||!integer(r.sequence,1000000)||!r.walked||!coordinate(r.walked.start)||typeof r.walked.steps!=='string'||r.walked.steps.length>1000||!Array.isArray(r.observed)||r.observed.length>64||!Array.isArray(r.segments)||r.segments.length>128||r.pending!==null&&!coordinate(r.pending)||r.unknownBeyond!==true||typeof r.limited!=='boolean'||typeof r.note!=='string'||r.note.length>240)fail();
 const points=reportPoints(r),seen=new Set();
 if(r.returnTarget!==null&&!integer(r.returnTarget,points.length-1))fail();
 for(const row of r.observed){keys(row,['type','at','samples']);if(typeof row.type!=='string')fail();const key=row.type+':'+row.at;if(!explorerKind(row.type)||!coordinate(row.at)||seen.has(key)||!Array.isArray(row.samples)||!row.samples.length||row.samples.length>128||new Set(row.samples).size!==row.samples.length)fail();seen.add(key);
  for(const i of row.samples){if(!integer(i,points.length-1))fail();const delta=points[i].map((v,k)=>Math.abs(v-row.at[k]));if(delta.filter(v=>v!==0).length!==1||Math.max(...delta)>2)fail();}
 }
 for(const s of r.segments){keys(s,['from','to','state']);if(!coordinate(s.from)||!coordinate(s.to)||!['blocked','unknown'].includes(s.state))fail();}
 if(ascii(r).length>REPORT_BYTES)fail();return r;
}
export function physicalReport(trail,dimension='minecraft:overworld'){
 const s=trail.survey,points=trail.points;if(!s||!points?.length||points.length>1001)fail();let steps='';
 for(let i=1;i<points.length;i++){const a=points[i-1],b=points[i],d=directions.findIndex(([x,z])=>b[0]-a[0]===x&&b[2]-a[2]===z),h=heights.indexOf(b[1]-a[1]);if(d<0||h<0)fail();steps+=alphabet[d*3+h];}
 return validatePhysicalReport({version:1,kind:'living_villages:explorer',provenance:{trail:trail.id,settlement:trail.from,staff:s.staff,dimension},objective:s.objective,phase:s.stage,sequence:s.reportRevision??0,walked:{start:points[0].slice(),steps},observed:s.observations.map(row=>({type:row.type,at:plain(row.at),samples:row.samples.slice()})),segments:s.segments.map(row=>({from:row.from.slice(),to:row.to.slice(),state:row.state})),pending:s.pending?.slice()??null,returnTarget:s.stage==='returning'?s.cursor:null,unknownBeyond:true,limited:!!s.incompleteSurvey,note:(s.reason??'').slice(0,240)});
}
export const encodePhysicalReport=report=>ascii(validatePhysicalReport(report));
export function decodePhysicalReport(raw){if(typeof raw!=='string'||raw.length>REPORT_BYTES||/[^\x20-\x7e]/.test(raw))fail();let report;try{report=JSON.parse(raw);}catch{fail();}return validatePhysicalReport(report);}
export function reportPages(raw){
 const r=decodePhysicalReport(raw),p=r.provenance,points=reportPoints(r);
 const lines=['Explorer field report',`Expedition ${p.trail}`,`Settlement ${p.settlement}`,`Explorer ${p.staff}`,`Dimension ${p.dimension}`,`Objective ${r.objective}; snapshot ${r.sequence}; phase ${r.phase}`,'Saved exposed observations, not current mining stock. Six rays, radius2; no unloaded inspection.','WALKED POINTS (pending targets excluded)',...points.map((p,i)=>`${i}: ${p.join(', ')}`),'OBSERVATIONS',...r.observed.map(o=>`${explorerKind(o.type)}: ${o.type} at ${o.at.join(', ')}; witnessed at walked samples ${o.samples.join(', ')}`),'BLOCKED / UNKNOWN SEGMENTS (historical)',...r.segments.map(s=>`${s.state}: ${s.from.join(', ')} -> ${s.to.join(', ')}`),`Planned only, not walked: ${r.pending?.join(', ')??'none'}`,`Return target only: ${r.returnTarget??'none'}`,'Beyond the last walked point is UNKNOWN. This report never certifies an unwalked connection.',r.limited?'Some survey rays were unknown; absence of a finding is not proof of absence.':'Observed facts only; no buried reserve or natural-origin claim.',r.note];
 const pages=[];let page='';for(const line of lines){if(page.length+line.length+1>1500){pages.push(page);page='';}page+=line+'\n';}if(page)pages.push(page);return pages;
}
export function itemReport(item){if(item?.typeId!=='minecraft:writable_book')throw Error('Hold the original Explorer report book');const raw=item.getDynamicProperty(EXPLORER_PAYLOAD),r=decodePhysicalReport(raw);if(item.getDynamicProperty(EXPLORER_BOOK_ID)!==r.provenance.trail)fail();return raw;}
// Native text is lossless and compact: runs describe every actual adjacent move.
export const EXPLORER_PAGE_START='living_villages:explorer_page_start';
export function nativeReportPages(raw){
 const r=decodePhysicalReport(raw),p=r.provenance,runs=[];
 for(let i=0;i<r.walked.steps.length;){const code=r.walked.steps[i],n=alphabet.indexOf(code);let end=i+1;while(r.walked.steps[end]===code)end++;runs.push(['N','E','S','W'][Math.floor(n/3)]+String(heights[n%3])+'x'+(end-i));i=end;}
 const lines=['EXPLORER REPORT',`Expedition: ${p.trail}`,`Settlement: ${p.settlement}`,`Explorer: ${p.staff}`,`Dimension: ${p.dimension}`,`${r.objective}; ${r.phase}; snapshot ${r.sequence}`,'Historical exposed blocks; six rays, radius2. Not mining stock or buried reserves.',`WALKED start sample0: ${r.walked.start.join(',')}`,`Moves (${r.walked.steps.length}): ${runs.join(' ')||'none'}`,'Move key: N/E/S/W, then height change, x repeat count. Each move adds one walked sample. Targets excluded.',...r.observed.map(o=>`${o.type} at ${o.at.join(',')}; samples ${o.samples.join(',')}`),'BLOCKED/UNKNOWN HISTORY',...r.segments.map(o=>`${o.state}: ${o.from.join(',')} -> ${o.to.join(',')}`),`Planned only: ${r.pending?.join(',')??'none'}`,`Return target sample only: ${r.returnTarget??'none'}`,'Beyond walked endpoint: UNKNOWN. No unwalked connection certified.',r.limited?'Some rays unknown. No absence claim.':'Observed facts only; no natural-origin claim.',r.note];
 const text=lines.join('\n'),pages=[];for(let i=0;i<text.length;i+=256)pages.push(text.slice(i,i+256));if(pages.length>50)throw Error('Native report page capacity exceeded; original book retained');return pages;
}
function bookComponent(item){const book=item.getComponent?.('minecraft:book');if(!book||book.isSigned||!integer(book.pageCount,50))throw Error('Original writable book page API unavailable or invalid; item retained');return book;}
function pageSnapshot(item){const book=bookComponent(item);return Array.from({length:book.pageCount},(_,i)=>{const text=book.getPageContent(i);if(text!==undefined)return text;const raw=book.getRawPageContent(i);if(raw===undefined)throw Error('Unsupported original native page; preserve it');return raw;});}
export function prepareItemReport(original,raw,unassigned=false){
 const report=decodePhysicalReport(raw),id=original?.getDynamicProperty?.(EXPLORER_BOOK_ID);
 if(original?.typeId!=='minecraft:writable_book'||original.amount!==1||original.maxAmount!==1||id!==report.provenance.trail&&!(unassigned&&id===undefined))fail();
 const previous=original.getDynamicProperty(EXPLORER_PAYLOAD),contents=pageSnapshot(original),pages=nativeReportPages(raw);let start=original.getDynamicProperty(EXPLORER_PAGE_START);
 if(previous!==undefined){const old=decodePhysicalReport(previous);if(old.provenance.trail!==report.provenance.trail||old.sequence>report.sequence||old.sequence===report.sequence&&previous!==raw)throw Error('Original report content is ahead or changed; preserve it without overwriting');}
 if(start!==undefined){if(previous===undefined||!integer(start,50))fail();const oldPages=nativeReportPages(previous);if(contents.length!==start+oldPages.length||oldPages.some((text,i)=>contents[start+i]!==text))throw Error('Report pages changed; preserve player text and reconcile original book');}else start=contents.length;
 if(start+pages.length+(['preparing','outbound'].includes(report.phase)?2:0)>50)throw Error('Insufficient native report page capacity; preserve player pages and all supplies');
 const next=original.clone(),book=bookComponent(next);while(book.pageCount>start)book.removePage(book.pageCount-1);pages.forEach((text,i)=>book.setPageContent(start+i,text));
 next.setDynamicProperty(EXPLORER_BOOK_ID,report.provenance.trail);next.setDynamicProperty(EXPLORER_PAYLOAD,raw);next.setDynamicProperty(EXPLORER_PAGE_START,start);
 if(JSON.stringify(pageSnapshot(next))!==JSON.stringify([...contents.slice(0,start),...pages]))throw Error('Native report page setter did not commit on clone; original retained');return next;
}
// Only the complete native original is cloned; no item constructor or metadata codec.
export function writeItemReport(container,slot,raw,unassigned=false){
 const original=container.getItem(slot),next=prepareItemReport(original,raw,unassigned),matches=item=>item?.typeId==='minecraft:writable_book'&&item.amount===1&&item.getDynamicProperty(EXPLORER_BOOK_ID)===next.getDynamicProperty(EXPLORER_BOOK_ID)&&item.getDynamicProperty(EXPLORER_PAYLOAD)===raw&&item.getDynamicProperty(EXPLORER_PAGE_START)===next.getDynamicProperty(EXPLORER_PAGE_START)&&JSON.stringify(pageSnapshot(item))===JSON.stringify(pageSnapshot(next));
 if(matches(original))return;
 try{container.setItem(slot,next);}catch(error){if(!matches(container.getItem(slot)))throw error;}
 if(!matches(container.getItem(slot)))throw Error('Native report write did not commit; original item retained');
}
export function installExplorerReportReader({world,system,ActionFormData,InputButton,ButtonState}){
 const open=new Set();
 async function show(player,raw){if(open.has(player.id))return;const pages=reportPages(raw);open.add(player.id);try{let page=0;while(player.isValid){const form=new ActionFormData().title(`Explorer report ${page+1}/${pages.length}`).body(pages[page]);if(page+1<pages.length)form.button('Next');if(page)form.button('Previous');form.button('Close');const result=await form.show(player);if(result.canceled)return;let n=0;if(page+1<pages.length&&result.selection===n++){page++;continue;}if(page&&result.selection===n++){page--;continue;}return;}}finally{open.delete(player.id);}}
 world.afterEvents.playerButtonInput.subscribe(event=>{if(event.button!==InputButton.Sneak||event.newButtonState!==ButtonState.Pressed)return;const player=event.player,item=player.getComponent('minecraft:inventory')?.container?.getItem(player.selectedSlotIndex);if(item?.getDynamicProperty(EXPLORER_PAYLOAD)===undefined)return;try{const raw=itemReport(item);system.run(()=>{show(player,raw).catch(e=>player.sendMessage(String(e.message??e)));});}catch(e){player.sendMessage(String(e.message??e));}});
 return {show};
}
